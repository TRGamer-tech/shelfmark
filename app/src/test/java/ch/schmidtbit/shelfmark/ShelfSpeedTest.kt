package ch.schmidtbit.shelfmark

import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.graphics.RenderNode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import ch.schmidtbit.shelfmark.data.db.AppDatabase
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.BookFormat
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.remote.BookLookup
import ch.schmidtbit.shelfmark.data.remote.ImageProbe
import ch.schmidtbit.shelfmark.data.repo.SortOrder
import ch.schmidtbit.shelfmark.data.repo.ViewMode
import ch.schmidtbit.shelfmark.data.share.ShareCodec
import ch.schmidtbit.shelfmark.ui.components.Burst
import ch.schmidtbit.shelfmark.ui.components.LightCabinet
import ch.schmidtbit.shelfmark.ui.components.LightOrder
import ch.schmidtbit.shelfmark.ui.components.LightRoom
import ch.schmidtbit.shelfmark.ui.components.LightWorkshop
import ch.schmidtbit.shelfmark.ui.components.OrnamentPictures
import ch.schmidtbit.shelfmark.ui.components.ShelfItem
import ch.schmidtbit.shelfmark.ui.components.ShelfStats
import ch.schmidtbit.shelfmark.ui.components.ShelfThing
import ch.schmidtbit.shelfmark.ui.components.Shell
import ch.schmidtbit.shelfmark.ui.components.SpineFace
import ch.schmidtbit.shelfmark.ui.components.SpineWords
import ch.schmidtbit.shelfmark.ui.components.WallTiles
import ch.schmidtbit.shelfmark.ui.components.bookColor
import ch.schmidtbit.shelfmark.ui.components.letPicturesGo
import ch.schmidtbit.shelfmark.ui.components.litRow
import ch.schmidtbit.shelfmark.ui.components.setWords
import ch.schmidtbit.shelfmark.ui.components.spineHeight
import ch.schmidtbit.shelfmark.ui.components.spineLook
import ch.schmidtbit.shelfmark.ui.components.spineStyleOf
import ch.schmidtbit.shelfmark.ui.components.spineWidth
import ch.schmidtbit.shelfmark.ui.components.surnameOf
import ch.schmidtbit.shelfmark.ui.paper.Pieces
import ch.schmidtbit.shelfmark.ui.theme.Sans
import ch.schmidtbit.shelfmark.ui.theme.Serif
import ch.schmidtbit.shelfmark.ui.theme.Wall
import ch.schmidtbit.shelfmark.ui.theme.WallKind
import java.io.File
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * The shelf may look like a photograph, but it must cost next to nothing: light is worked out once
 * for a shelf and its lights, and a frame only puts finished pictures together. These tests count what
 * is done again while a candle burns, while the shelves scroll and while fireworks burst.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w411dp-h914dp-420dpi")
class ShelfSpeedTest {
    @get:Rule val compose = appRule()
    @get:Rule val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var app: ShelfmarkApp
    private lateinit var container: AppContainer
    private var scenario: ActivityScenario<MainActivity>? = null
    private var day = LocalDate.of(2026, 7, 1)

    @Before fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        container = AppContainer(
            context = app,
            database = AppDatabase.inMemory(app),
            lookupOverride = BookLookup(emptyList()),
            settingsStore = PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "speed.preferences_pb") },
            coverProbeOverride = ImageProbe { false },
            serverConfig = null,
            calendar = { day },
        )
        app.container = container
        compose.mainClock.autoAdvance = false
        // A test before this one may have ended while a light was being worked out, which then nobody counted off.
        ShelfStats.working.set(0)
        letPicturesGo(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        WallTiles.keep(0)
    }

    @After fun tearDown() {
        scenario?.close()
        container.scope.cancel()
        container.database.close()
        scope.cancel()
    }

    private fun <T> appDoes(block: suspend () -> T): T {
        val work = scope.async { block() }
        while (!work.isCompleted) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(1)
        }
        return runBlocking { work.await() }
    }

    private val screen = RenderNode("screen")

    /**
     * Frames of sixteen milliseconds, for so many of them, each of them drawn the way a phone draws it:
     * into the display lists of its layers, where only what has changed is drawn again.
     */
    private fun play(ms: Long) = repeat((ms / 16).toInt()) {
        compose.turnClock(16)
        scenario?.onActivity { activity ->
            val view = activity.window.decorView
            if (view.width == 0) return@onActivity
            screen.setPosition(0, 0, view.width, view.height)
            val canvas = screen.beginRecording(view.width, view.height)
            assertTrue(canvas.isHardwareAccelerated)
            view.draw(canvas)
            screen.endRecording()
        }
    }

    private fun waitFor(condition: () -> Boolean) = compose.waitUntil(60_000) {
        play(48)
        condition()
    }

    private fun open(festive: Boolean = false) {
        val vault = ShareCodec.decodeVault(Json.parseToJsonElement(File("../tools/render/reference/showcase-vault.json").readText()))!!
        appDoes {
            container.backup.restore(vault)
            container.settings.applyPrefs(vault.prefs!!.copy(festive = festive))
            container.settings.setOnboarded()
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor { compose.onAllNodesWithTag("spineShelf").fetchSemanticsNodes().isNotEmpty() }
        // Until the books stand, the lights are worked out and have come up.
        play(2000)
        waitFor { ShelfStats.working.get() == 0 }
        play(800)
        waitFor { ShelfStats.working.get() == 0 }
    }

    private class Counts {
        private val composed = ShelfStats.composed
        private val worked = ShelfStats.worked.get()
        private val drawn = ShelfStats.lightsDrawn
        private val set = ShelfStats.strengthsSet
        private val ticks = ShelfStats.ticks

        val composedSince: Int get() = ShelfStats.composed - composed
        val workedSince: Int get() = ShelfStats.worked.get() - worked
        val drawnSince: Int get() = ShelfStats.lightsDrawn - drawn
        val setSince: Int get() = ShelfStats.strengthsSet - set
        val ticksSince: Int get() = ShelfStats.ticks - ticks
    }

    @Test fun whileACandleBurnsNothingIsComposedWorkedOutOrDrawnAgain() {
        open()
        val before = Counts()
        play(5000)
        println("SPEED candle, 5 s: composed ${before.composedSince}, worked out ${before.workedSince}, light drawn ${before.drawnSince}, strength set ${before.setSince}")
        assertEquals("composed", 0, before.composedSince)
        assertEquals("worked out", 0, before.workedSince)
        assertEquals("light drawn", 0, before.drawnSince)
        // It does flicker: the strength of its light, and of what it does to the ornaments beside it, follows the flame, twelve times a second. Dust drifts at
        // twenty. There are sixty frames or more in one, and the shelf asks for no other: what is not asked for is not drawn, all over the screen, for hours.
        assertTrue("${before.ticksSince}", before.ticksSince in 90..125)
        assertTrue("${before.setSince}", before.setSince in 80..160)
    }

    @Test fun theClockOfTheShelfGoesAsFastAsWhatMovesThere() {
        day = LocalDate.of(2026, 12, 14)
        open(festive = true)
        // Snow falls faster than dust drifts: thirty times a second.
        val snow = Counts()
        play(5000)
        println("SPEED snow, 5 s: ${snow.ticksSince} ticks, composed ${snow.composedSince}")
        assertTrue("${snow.ticksSince}", snow.ticksSince in 110..170)
        assertEquals("composed", 0, snow.composedSince)
        // After the season it is as calm as ever.
        appDoes { container.settings.setFestive(false) }
        play(640)
        val dust = Counts()
        play(5000)
        assertTrue("${dust.ticksSince}", dust.ticksSince in 90..125)
        // To wait for the next tick is not to be slow: nothing was taken from the light for it, or it would have been worked out again.
        assertEquals("worked out", 0, dust.workedSince)
    }

    @Test fun whileTheShelvesScrollNothingIsComposedOrWorkedOutAgain() {
        open()
        fun scroll(px: Float) {
            compose.onNodeWithTag("spineShelf").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, px) }
            play(640)
        }
        // The compartments that come in with it are composed and lit once.
        scroll(400f)
        scroll(60f)
        waitFor { ShelfStats.working.get() == 0 }
        play(400)
        val before = Counts()
        repeat(4) {
            scroll(-60f)
            scroll(60f)
        }
        println("SPEED scrolling, ${4 * 2 * 60} px: composed ${before.composedSince}, worked out ${before.workedSince}, light drawn ${before.drawnSince}, strength set ${before.setSince}")
        assertEquals("worked out", 0, before.workedSince)
        assertEquals("composed", 0, before.composedSince)
        // It is seen from another place, so its pictures are put in perspective again.
        assertTrue("light drawn ${before.drawnSince}", before.drawnSince > 10)
        // What it takes to scroll back is still there, and there is never more of it than it may be.
        assertTrue("${LightCabinet.bytes}", LightCabinet.bytes in 1..LightCabinet.KEEP_BYTES)
    }

    @Test fun whatIsWrittenDownAboutTheServerComposesNothing() {
        open()
        val before = Counts()
        repeat(5) { i ->
            appDoes { container.settings.setLooked(1_000L + i, "$i") }
            play(160)
        }
        assertEquals("composed", 0, before.composedSince)
    }

    @Test fun noWallIsReadWhereFramesAreDrawn() {
        ShelfStats.wallsOnMain = 0
        open()
        assertEquals(setOf(Wall.COCOA.face.picture), WallTiles.kept)
        // Another page with the same wall has it at once, and a new wall comes up when it is there.
        tap("tabLists")
        tap("tabLibrary")
        waitFor { compose.onAllNodesWithTag("spineShelf").fetchSemanticsNodes().isNotEmpty() }
        appDoes { container.settings.setWall("night_sky") }
        play(640)
        waitFor { ShelfStats.working.get() == 0 }
        assertTrue(WallKind.NIGHT_SKY.face(Wall.SAGE).picture in WallTiles.kept)
        assertEquals(0, ShelfStats.wallsOnMain)
    }

    @Suppress("DEPRECATION")
    @Test fun whatIsOnlyKeptToBeQuickGoesWhenNobodyLooks() {
        open()
        appDoes { container.settings.setWall("brick") }
        play(640)
        waitFor { ShelfStats.working.get() == 0 }
        play(640)
        assertTrue(LightCabinet.bytes > 0 && Pieces.bytes > 0 && WallTiles.kept.size == 2)
        // While the app is there nothing goes.
        app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
        assertTrue(LightCabinet.bytes > 0 && WallTiles.kept.size == 2)
        app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        assertEquals(0, LightCabinet.bytes)
        assertEquals(setOf(WallKind.BRICK.face(Wall.SAGE).picture), WallTiles.kept)
        assertTrue(Pieces.bytes > 0)
        app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        assertEquals(0, Pieces.bytes)
        // Who comes back finds everything that was on the screen: nothing of it is made again.
        val back = Counts()
        play(1600)
        assertEquals("composed", 0, back.composedSince)
        assertEquals("worked out", 0, back.workedSince)
        // And what comes into sight then gets its light as ever.
        compose.onNodeWithTag("spineShelf").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 900f) }
        play(640)
        waitFor { ShelfStats.working.get() == 0 }
        assertTrue(back.composedSince > 0)
    }

    @Test fun aBurstIsWorkedOutOnceBeforeItBegins() {
        day = LocalDate.of(2026, 12, 31)
        ShelfStats.lineCalls = 0
        val shelves = Counts()
        open(festive = true)
        val rooms = compose.onAllNodesWithTag("wallShelf").fetchSemanticsNodes().size
        // The first burst has been announced by now, and its light is there before it is.
        assertTrue(shelves.workedSince > 0)
        val before = Counts()
        play(9000)
        waitFor { ShelfStats.working.get() == 0 }
        println("SPEED fireworks, 9 s, $rooms compartments: composed ${before.composedSince}, worked out ${before.workedSince}, light drawn ${before.drawnSince}, strength set ${before.setSince}, line calls ${ShelfStats.lineCalls}")
        assertEquals("composed", 0, before.composedSince)
        // About five bursts, each worked out once for every compartment that is there and near enough, never again while it burns.
        assertTrue("${before.workedSince}", before.workedSince in 3..(7 * rooms))
        // Its light is drawn once on the compartment and once on each ornament there, not once a frame: nine seconds are more than five hundred.
        assertTrue("${before.drawnSince} for ${before.workedSince}", before.drawnSince <= 7 * before.workedSince)
        assertTrue("${ShelfStats.lineCalls}", ShelfStats.lineCalls in 6..36)
        // Stars fly fast: for them the clock goes with every frame.
        assertTrue("${before.ticksSince}", before.ticksSince >= 9000 / 16 - 2)
    }

    private fun tap(tag: String) {
        waitFor { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithTag(tag).onFirst().performClick()
        play(640)
    }

    @Test fun openingTheViewToDecorateWorksOutNothing() {
        open()
        val walls = WallTiles.kept
        val before = Counts()
        tap("tabLibrary")
        tap("menuDecorate")
        waitFor { compose.onAllNodesWithTag("wallPicture", useUnmergedTree = true).fetchSemanticsNodes().size == 22 }
        listOf("decorateTab_MOOD", "decorateTab_WALL", "decorateClose").forEach { tap(it) }
        play(640)
        println("SPEED the view opened, turned and closed: composed ${before.composedSince}, worked out ${before.workedSince}")
        assertEquals("worked out", 0, before.workedSince)
        // The walls to choose from are small pictures: not one of the large ones was read for them.
        assertEquals(walls, WallTiles.kept)
    }

    @Test fun choosingABookTouchesThatBookAlone() {
        open()
        tap("tabLibrary")
        val begins = Counts()
        tap("menuSelect")
        play(640)
        println("SPEED choosing begins: composed ${begins.composedSince}, worked out ${begins.workedSince}, light drawn ${begins.drawnSince}")
        // The shelves stay where they are, and so does all light on them.
        assertEquals("worked out", 0, begins.workedSince)
        assertEquals("light drawn", 0, begins.drawnSince)

        fun choose(title: String): Counts {
            val before = Counts()
            compose.onNodeWithContentDescription(title).performClick()
            play(640)
            println("SPEED $title chosen: composed ${before.composedSince}, worked out ${before.workedSince}, light drawn ${before.drawnSince}")
            assertEquals("worked out for $title", 0, before.workedSince)
            // While it comes out, which takes ten frames, the one light on its shelf goes with it. The lamp on the shelf below has nothing to do with that.
            assertTrue("light drawn for $title: ${before.drawnSince}", before.drawnSince <= 12)
            // The book itself gives way under the finger, and the title of a cover makes room for the mark. No other one is composed.
            assertTrue("composed for $title: ${before.composedSince}", before.composedSince <= 2)
            return before
        }
        // Chosen, let go and chosen again.
        listOf("Middlemarch", "Middlemarch", "Middlemarch", "Der Vorleser", "Dune").forEach { choose(it) }
        appDoes { container.settings.setViewMode(ViewMode.COVERS) }
        waitFor { compose.onAllNodesWithTag("coverShelf").fetchSemanticsNodes().isNotEmpty() }
        play(2000)
        waitFor { ShelfStats.working.get() == 0 }
        choose("Middlemarch")
        // All of them at once: each cover in sight once, and not a shelf.
        val covers = compose.onAllNodes(isSelectable()).fetchSemanticsNodes().size
        val all = Counts()
        tap("selectAll")
        println("SPEED all chosen, $covers covers: composed ${all.composedSince}, worked out ${all.workedSince}")
        assertEquals("worked out", 0, all.workedSince)
        assertTrue("${all.composedSince} for $covers", all.composedSince in 1..covers)
    }

    @Test fun aNewWallIsLitOnceAndNotOnTheMainThread() {
        ShelfStats.workedOnMain = 0
        val opened = Counts()
        open()
        val lights = opened.workedSince
        assertTrue("$lights", lights > 0)
        val before = Counts()
        appDoes { container.settings.setWall("brick") }
        play(640)
        waitFor { ShelfStats.working.get() == 0 }
        play(2000)
        println("SPEED another wall, $lights lights in sight: worked out ${before.workedSince}, light drawn ${before.drawnSince}")
        // Each light once, against the new relief, and none of it where frames are drawn.
        assertTrue("${before.workedSince} for $lights", before.workedSince in 1..lights)
        assertEquals(0, ShelfStats.workedOnMain)
        assertEquals(setOf(WallKind.BRICK.face(Wall.SAGE).picture), WallTiles.kept - Wall.COCOA.face.picture)
        // Back to the wall before it nothing is worked out at all.
        val again = Counts()
        appDoes { container.settings.setWall("willow") }
        play(1200)
        assertEquals(0, again.workedSince)
        // Nothing in front of the sky lights it, but the wood and the books are lit as before.
        appDoes { container.settings.setWall("night_sky") }
        play(640)
        waitFor { ShelfStats.working.get() == 0 }
        assertTrue("${again.workedSince}", again.workedSince in 1..lights)
    }

    @Test fun onlyTheOrnamentsOnTheShelfAreDecoded() {
        open()
        val decoded = OrnamentPictures.decoded.map { it.first }.toSet()
        val there = setOf(OrnamentKind.CANDLE, OrnamentKind.GLOBE, OrnamentKind.LAMP, OrnamentKind.CAT, OrnamentKind.CLOCK, OrnamentKind.COMPUTER, OrnamentKind.VASE, OrnamentKind.HOURGLASS, OrnamentKind.CRYSTAL, OrnamentKind.CRANE)
        assertTrue("$decoded", there.containsAll(decoded))
        // The pictures lit from behind are for the New Year.
        assertTrue(OrnamentPictures.decoded.none { it.second == ch.schmidtbit.shelfmark.ui.components.Pass.BACK })
    }

    @Test fun theLightOfACompartmentIsWorkedOutQuickly() {
        val titles = listOf("Middlemarch", "Emma", "Momo", "Babel", "Krabat", "Solaris", "Faust")
        val things = titles.take(3).map { ShelfThing.Spine(ShelfItem(1, it, "Jane Austen", null, 300)) } +
            ShelfThing.Deco(OrnamentKind.CANDLE) + titles.drop(3).map { ShelfThing.Spine(ShelfItem(1, it, "Michael Ende", null, 300)) }
        val row = litRow(things, null, 411f, 2.625f)
        val workshop = LightWorkshop(app.resources, createFontFamilyResolver(app))
        fun order(floor: Float, burst: Boolean) = LightOrder(
            row, 411f, floor, Wall.COCOA.face, 100f, 1,
            if (burst) Burst(Shell.WILLOW, 300f, 200f, 5, 0f).lights(LightRoom(411f, floor, 100f)) else listOf(row.lamp(3, floor, 1f)), 2.625f,
        )
        fun measure(burst: Boolean): Long {
            // Warm first, then the middle of nine.
            repeat(4) { runBlocking(Dispatchers.Default) { workshop.make(order(230f, burst)) } }
            return (0 until 9).map {
                val start = System.nanoTime()
                runBlocking(Dispatchers.Default) { workshop.make(order(230f + it * 0.01f, burst)) }
                System.nanoTime() - start
            }.sorted()[4] / 1_000_000
        }
        val candle = measure(burst = false)
        val burst = measure(burst = true)
        val bytes = runBlocking(Dispatchers.Default) { workshop.make(order(230f, false)) }.bytes
        println("SPEED one compartment with seven books: a candle $candle ms, a burst $burst ms, ${bytes / 1024} kB")
        // Away from the main thread; on this machine with room to spare, a phone takes a few times as long.
        assertTrue("$candle ms", candle < 400)
        assertTrue("$burst ms", burst < 800)
        assertTrue("$bytes", bytes < 2 * 1024 * 1024)
    }

    // ---- the words of the spines ----

    /** Titles as they stand on shelves everywhere: most are too long for the largest letters. */
    private val known = listOf(
        "Der Vorleser" to "Bernhard Schlink", "Harry Potter und der Stein der Weisen" to "J.K. Rowling", "Harry Potter und der Gefangene von Askaban" to "J.K. Rowling",
        "Die Verwandlung" to "Franz Kafka", "The Hitchhiker's Guide to the Galaxy" to "Douglas Adams", "Dune" to "Frank Herbert", "One Hundred Years of Solitude" to "Gabriel García Márquez",
        "Der Herr der Ringe: Die Gefährten" to "J.R.R. Tolkien", "To Kill a Mockingbird" to "Harper Lee", "Das Parfum: Die Geschichte eines Mörders" to "Patrick Süskind",
        "1984" to "George Orwell", "Die unendliche Geschichte" to "Michael Ende", "A Court of Thorns and Roses" to "Sarah J. Maas", "Fourth Wing" to "Rebecca Yarros",
        "The Seven Husbands of Evelyn Hugo" to "Taylor Jenkins Reid", "Der Besuch der alten Dame" to "Friedrich Dürrenmatt", "It Ends with Us" to "Colleen Hoover",
        "Die Känguru-Chroniken" to "Marc-Uwe Kling", "Sapiens: A Brief History of Humankind" to "Yuval Noah Harari", "Der Hundertjährige, der aus dem Fenster stieg und verschwand" to "Jonas Jonasson",
        "Pride and Prejudice" to "Jane Austen", "The Song of Achilles" to "Madeline Miller", "Tintenherz" to "Cornelia Funke", "Tribute von Panem: Tödliche Spiele" to "Suzanne Collins",
        "The Midnight Library" to "Matt Haig", "Die Physiker" to "Friedrich Dürrenmatt", "Der Schatten des Windes" to "Carlos Ruiz Zafón", "Verity" to "Colleen Hoover",
        "Where the Crawdads Sing" to "Delia Owens", "Die Bücherdiebin" to "Markus Zusak", "The Name of the Wind" to "Patrick Rothfuss", "Atomic Habits" to "James Clear",
        "Der kleine Prinz" to "Antoine de Saint-Exupéry", "Project Hail Mary" to "Andy Weir", "Die Säulen der Erde" to "Ken Follett", "Momo" to "Michael Ende",
        "Crime and Punishment" to "Fyodor Dostoevsky", "Die Tribute von Panem: Flammender Zorn" to "Suzanne Collins", "The Picture of Dorian Gray" to "Oscar Wilde", "Middlemarch" to "George Eliot",
    )

    private class Words(val spines: Int, val layouts: Int, val onMain: Int)

    /** How many spines had their words set during [block], and how often text was laid out for it. */
    private fun words(what: String, block: () -> Unit): Words {
        val spines = ShelfStats.wordsSet.get()
        val layouts = ShelfStats.wordsLaid.get()
        val onMain = ShelfStats.wordsOnMain
        block()
        return Words(ShelfStats.wordsSet.get() - spines, ShelfStats.wordsLaid.get() - layouts, ShelfStats.wordsOnMain - onMain)
            .also { println("SPEED words, $what: ${it.spines} spines set, ${it.layouts} layouts, ${it.onMain} of them on the main thread") }
    }

    @Test fun aTitleIsSetWithAFewLooksAndNotAgainWhenItComesBack() {
        appDoes {
            repeat(300) { i ->
                val (title, author) = known[i % known.size]
                container.database.books().insert(
                    Book(
                        id = 1_000L + i, title = if (i < known.size) title else "$title ${i / known.size + 1}", authors = author, pageCount = 120 + i * 37 % 700,
                        format = BookFormat.entries[i % 4], status = ReadingStatus.entries[i % 5], addedAt = 1_700_000_000_000L + i, updatedAt = 1_700_000_000_000L + i,
                    ),
                )
            }
            container.settings.setViewMode(ViewMode.SPINES)
            container.settings.setSort(SortOrder.TITLE)
            container.settings.setOnboarded()
        }
        val opening = words("300 books, the shelf opens") {
            scenario = ActivityScenario.launch(MainActivity::class.java)
            waitFor { compose.onAllNodesWithTag("spineShelf").fetchSemanticsNodes().isNotEmpty() }
            play(1500)
        }
        fun scroll(px: Float) {
            compose.onNodeWithTag("spineShelf").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, px) }
            play(640)
        }
        val down = words("6000 px down") { repeat(12) { scroll(500f) } }
        val shaded = ShelfStats.shaded.get()
        val up = words("and back up") { repeat(12) { scroll(-500f) } }
        // The soft shades of a compartment are kept as well, and those of the ones further down were ready before they came.
        assertEquals("shades on the way back", 0, ShelfStats.shaded.get() - shaded)
        scroll(900f)
        val book = words("into a book and back") {
            compose.onAllNodes(hasContentDescription("D", substring = true) and hasClickAction()).onFirst().performSemanticsAction(SemanticsActions.OnClick)
            waitFor { compose.onAllNodesWithTag("spineShelf").fetchSemanticsNodes().isEmpty() }
            play(640)
            scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            waitFor { compose.onAllNodesWithTag("spineShelf").fetchSemanticsNodes().isNotEmpty() }
            play(1500)
        }
        tap("tabLibrary")
        val search = words("four letters in the search") {
            listOf("d", "de", "der", "de").forEach { text ->
                compose.onNodeWithTag("librarySearch").performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString(text)) }
                play(320)
            }
        }
        listOf(opening, down, up, book, search).let { all -> println("SPEED words, all of it: ${all.sumOf { it.layouts }} layouts, ${all.sumOf { it.onMain }} of them on the main thread") }
        // The surname, the largest size, the size that should fit and the one above it: with that most titles are set, and those that fit at once need less.
        val fresh = listOf(opening, down, search)
        assertTrue("${down.spines}", opening.spines > 10 && down.spines > 40)
        assertTrue("${fresh.sumOf { it.layouts }} for ${fresh.sumOf { it.spines }}", fresh.sumOf { it.layouts } <= 4 * fresh.sumOf { it.spines })
        // And most of what comes into sight while the shelves scroll was set before, beside the main thread.
        assertTrue("${down.onMain} of ${down.layouts}", down.onMain < down.layouts / 2)
        // What was there a moment ago has its words already.
        assertEquals("back up", 0, up.layouts)
        assertEquals("back from a book", 0, book.layouts)
    }

    /**
     * The words of a spine as they used to be searched for, which decides what they look like: from the largest size down in
     * steps of half a dp, first above the surname, then without it.
     */
    private fun stepByStep(measurer: TextMeasurer, density: Density, face: SpineFace, width: Float, height: Float): SpineWords = with(density) {
        fun titleOf(size: Float) = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Bold, letterSpacing = 0.sp, fontSize = size.dp.toSp(), lineHeight = (size * 1.2f).dp.toSp())
        fun long(laid: TextLayoutResult?) = laid?.size?.width?.toDp()?.value ?: 0f
        val name = surnameOf(face.authors)?.takeIf { width >= 18f }?.let {
            measurer.measure(it, TextStyle(fontFamily = Sans, fontSize = minOf(8.5f, width * 0.3f).dp.toSp(), letterSpacing = 0.sp), maxLines = 1, softWrap = false)
        }
        fun fitting(room: Float): TextLayoutResult? {
            var size = minOf(13.5f, width * 0.42f)
            while (true) {
                val laid = measurer.measure(face.title, titleOf(size), maxLines = 1, softWrap = false)
                if (long(laid) <= room) return laid
                if (size <= 9f) return null
                size = maxOf(9f, size - 0.5f)
            }
        }
        fun put(title: TextLayoutResult, name: TextLayoutResult?) = SpineWords(title, 18f + (height - 54f - long(name)) / 2f, name, height - 20f - long(name) / 2f, gold = false)
        name?.let { n -> fitting(height - 54f - long(n))?.let { return put(it, n) } }
        fitting(height - 54f)?.let { return put(it, null) }
        val lines = if (width >= 44f) 2 else 1
        val kept = name?.takeIf { height - 54f - long(it) > 27f }
        val cut = measurer.measure(
            face.title, titleOf(9f), overflow = TextOverflow.Ellipsis, maxLines = lines, softWrap = lines > 1,
            constraints = Constraints(maxWidth = (height - 54f - long(kept)).coerceAtLeast(0f).dp.roundToPx(), maxHeight = width.dp.roundToPx()),
        )
        put(cut, kept)
    }

    /** Everything of the words of a spine that can be seen. */
    private fun seen(words: SpineWords) = listOf(
        words.title.size, words.title.layoutInput.style.fontSize, words.title.lineCount, (0 until words.title.lineCount).map { words.title.getLineEnd(it, visibleEnd = true) }, words.titleMiddle,
        words.name?.size, words.nameMiddle,
    )

    @Test fun everyTitleIsAsLargeAndWhereItIsWhenItsSizeIsSearchedStepByStep() {
        val dice = Random(7)
        val parts = "Haus Nacht Licht Wasser Winter Garten Brief Reise Meer Feuer Schatten Stadt Insel Mutter Bruder letzte kleine dunkle stille ferne alte neue einer verschwundenen zwischen hinter unter".split(' ')
        val odd = listOf(
            "" to "", "W" to "X", "i".repeat(37) to "Li", "W".repeat(15) to "Wittgenstein", "Война и мир" to "Лев Толстой", "百年の孤独" to "ガルシア", "AVAVAVAVAVAVAVAVAVAVAV" to "AV",
            "1Q84" to "Haruki Murakami", "💔 Herzschmerz und andere Kleinigkeiten" to "", "Ein Titel ohne jemanden, der ihn geschrieben hat" to "", "Kurz" to "Eine, die sehr viel länger heisst",
        )
        val made = List(320) {
            val (title, author) = known[it % known.size]
            "$title ${List(1 + dice.nextInt(4)) { parts[dice.nextInt(parts.size)] }.joinToString(" ")}".take(4 + dice.nextInt(50)) to author
        }
        val all = known + odd + made
        for ((density, letters) in listOf(2.625f to 1f, 3.5f to 1.3f, 1.5f to 2f)) {
            // The letters of a phone do not simply grow with the size that is set: what is large already grows less.
            val here = Density(app.createConfigurationContext(Configuration(app.resources.configuration).apply { fontScale = letters; densityDpi = (density * 160).roundToInt() }))
            assertEquals(density, here.density)
            val measurer = TextMeasurer(createFontFamilyResolver(app), here, LayoutDirection.Ltr, cacheSize = 0)
            var spines = 0
            val layouts = ShelfStats.wordsLaid.get()
            all.forEachIndexed { i, (title, author) ->
                for (format in listOf(BookFormat.PAPERBACK, BookFormat.HARDCOVER)) {
                    val face = SpineFace(title, author, spineStyleOf(title))
                    val width = spineWidth(PAGES[(i + format.ordinal) % PAGES.size])
                    val height = spineHeight(title, format)
                    val set = setWords(measurer, here, face, spineLook(bookColor(title), face.style), width, height)
                    assertEquals("$title, $width by $height at $density, letters $letters", seen(stepByStep(measurer, here, face, width, height)), seen(set))
                    spines++
                }
            }
            println("SPEED words at $density, letters $letters: $spines spines, ${ShelfStats.wordsLaid.get() - layouts} layouts")
        }
        // What that takes, in turns, each with titles nobody has set before: Android knows every line again that it has laid out.
        val here = Density(2.625f)
        val measurer = TextMeasurer(createFontFamilyResolver(app), here, LayoutDirection.Ltr, cacheSize = 0)
        var number = 0
        fun time(set: (SpineFace, Float, Float) -> Unit): Float {
            number++
            val faces = known.map { (title, author) -> SpineFace("$title $number", "$author$number", spineStyleOf(title)) }
            val start = System.nanoTime()
            faces.forEachIndexed { i, face -> set(face, spineWidth(PAGES[i % PAGES.size]), spineHeight(face.title, BookFormat.PAPERBACK)) }
            return (System.nanoTime() - start) / 1_000_000f
        }
        val times = List(41) {
            time { face, width, height -> stepByStep(measurer, here, face, width, height) } to
                time { face, width, height -> setWords(measurer, here, face, spineLook(bookColor(face.title), face.style), width, height) }
        }
        println("SPEED words of ${known.size} new spines: step by step ${times.map { it.first }.sorted()[20]} ms, set ${times.map { it.second }.sorted()[20]} ms")
    }

    private companion object {
        /** From a booklet to a brick, and a book of which nobody knows how thick it is. */
        val PAGES = listOf(0, 90, 180, 350, 520, 800)
    }
}
