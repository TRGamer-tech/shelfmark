package ch.schmidtbit.shelfmark

import android.graphics.RenderNode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import ch.schmidtbit.shelfmark.data.db.AppDatabase
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import ch.schmidtbit.shelfmark.data.remote.BookLookup
import ch.schmidtbit.shelfmark.data.remote.ImageProbe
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
import ch.schmidtbit.shelfmark.ui.components.WallTiles
import ch.schmidtbit.shelfmark.ui.components.litRow
import ch.schmidtbit.shelfmark.ui.theme.Wall
import ch.schmidtbit.shelfmark.ui.theme.WallKind
import java.io.File
import java.time.LocalDate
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
        LightCabinet.clear()
        OrnamentPictures.forget()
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

        val composedSince: Int get() = ShelfStats.composed - composed
        val workedSince: Int get() = ShelfStats.worked.get() - worked
        val drawnSince: Int get() = ShelfStats.lightsDrawn - drawn
        val setSince: Int get() = ShelfStats.strengthsSet - set
    }

    @Test fun whileACandleBurnsNothingIsComposedWorkedOutOrDrawnAgain() {
        open()
        val before = Counts()
        play(5000)
        println("SPEED candle, 5 s: composed ${before.composedSince}, worked out ${before.workedSince}, light drawn ${before.drawnSince}, strength set ${before.setSince}")
        assertEquals("composed", 0, before.composedSince)
        assertEquals("worked out", 0, before.workedSince)
        assertEquals("light drawn", 0, before.drawnSince)
        // It does flicker: the strength of its light, and of what it does to the ornaments beside it, follows the flame.
        assertTrue("${before.setSince}", before.setSince > 300)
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
        compose.onNodeWithContentDescription("Ansicht und Sortierung").performClick()
        // The menu unfolds from its upper edge. Its last entry comes a long way down, and can be tapped once it is there.
        play(320)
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
        compose.onNodeWithContentDescription("Ansicht und Sortierung").performClick()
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
}
