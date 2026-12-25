package ch.schmidtbit.shelfmark

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import ch.schmidtbit.shelfmark.data.db.AppDatabase
import ch.schmidtbit.shelfmark.data.model.Ornament
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import ch.schmidtbit.shelfmark.data.remote.BookLookup
import ch.schmidtbit.shelfmark.data.remote.ImageProbe
import ch.schmidtbit.shelfmark.data.repo.TimerState
import ch.schmidtbit.shelfmark.data.share.ShareCodec
import ch.schmidtbit.shelfmark.ui.components.FireworkShow
import ch.schmidtbit.shelfmark.ui.components.ShelfStats
import ch.schmidtbit.shelfmark.ui.components.Shell
import ch.schmidtbit.shelfmark.ui.components.StagedBurst
import ch.schmidtbit.shelfmark.ui.components.clockTime
import ch.schmidtbit.shelfmark.ui.components.frozen
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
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
 * One library that the app and the website both show (tools/render/reference/showcase-vault.json),
 * in the same size and at the same moment, so that the two can be laid over each other: they must
 * look the same. And the shelf as the owner looks at it, with everything on it that gives light.
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w411dp-h914dp-320dpi")
class ShowcaseTest {
    @get:Rule val compose = createEmptyComposeRule()
    @get:Rule val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var container: AppContainer
    private var scenario: ActivityScenario<MainActivity>? = null
    private var day = LocalDate.of(2026, 12, 14)

    @Before fun setUp() {
        val app = ApplicationProvider.getApplicationContext<ShelfmarkApp>()
        container = AppContainer(
            context = app,
            database = AppDatabase.inMemory(app),
            lookupOverride = BookLookup(emptyList()),
            settingsStore = PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "showcase.preferences_pb") },
            coverProbeOverride = ImageProbe { false },
            serverConfig = null,
            calendar = { day },
        )
        app.container = container
        compose.mainClock.autoAdvance = false
        frozen = 0f
        clockTime = LocalTime.of(10, 8, 30)
    }

    @After fun tearDown() {
        scenario?.close()
        container.scope.cancel()
        container.database.close()
        scope.cancel()
        frozen = null
        clockTime = null
        FireworkShow.staged = null
    }

    private fun <T> appDoes(block: suspend () -> T): T {
        val work = scope.async { block() }
        while (!work.isCompleted) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(1)
        }
        return runBlocking { work.await() }
    }

    private fun turn(times: Int = 1) = repeat(times) {
        ShadowLooper.idleMainLooper(50, TimeUnit.MILLISECONDS)
        compose.mainClock.advanceTimeBy(50)
    }

    private fun waitFor(condition: () -> Boolean) = compose.waitUntil(60_000) {
        turn()
        condition()
    }

    /** Until every light is worked out and has come up. */
    private fun lit() {
        turn(30)
        waitFor { ShelfStats.working.get() == 0 }
        turn(20)
        waitFor { ShelfStats.working.get() == 0 }
        turn(10)
    }

    private fun shot(name: String) = captureScreenRoboImage("build/outputs/roborazzi/$name.png")

    private fun open(theme: String, festive: Boolean = false, change: suspend () -> Unit = {}) {
        val vault = ShareCodec.decodeVault(Json.parseToJsonElement(File("../tools/render/reference/showcase-vault.json").readText()))!!
        appDoes {
            container.backup.restore(vault)
            container.settings.applyPrefs(vault.prefs!!.copy(theme = theme, festive = festive))
            container.settings.setOnboarded()
            change()
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor { compose.onAllNodesWithTag("spineShelf").fetchSemanticsNodes().isNotEmpty() }
        lit()
    }

    private fun scrollBy(dp: Float) {
        compose.onNodeWithTag("spineShelf").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, dp * 2f) }
        lit()
    }

    private fun same(theme: String) {
        open(theme)
        shot("same-$theme-top")
        scrollBy(700f)
        shot("same-$theme-scrolled")
    }

    @Test fun theSameInEmber() = same("ember")

    @Test fun theSameInPaper() = same("paper")

    @Test fun theSameAtTheNewYear() {
        day = LocalDate.of(2026, 12, 31)
        FireworkShow.staged = StagedBurst(Shell.WILLOW, x = 0.7f, y = 0.45f * 914f, age = 0.75f)
        open("ember", festive = true)
        shot("same-newyear")
    }

    // ---- the shelf as the owner looks at it ----

    /** Everything on one shelf, among books: what gives light and what takes it. */
    private suspend fun decorate(key: String, vararg kinds: OrnamentKind) {
        kinds.forEachIndexed { i, kind -> container.library.addOrnament(key, kind, 1 + i) }
    }

    private fun lookAt(theme: String, name: String) {
        open(theme) {
            container.database.ornaments().clear()
            decorate("READING", OrnamentKind.CANDLE, OrnamentKind.GLOBE)
            decorate("NONE", OrnamentKind.LAMP, OrnamentKind.CAT, OrnamentKind.CLOCK, OrnamentKind.PLANT, OrnamentKind.MUG)
            decorate("READ", OrnamentKind.COMPUTER, OrnamentKind.HOURGLASS, OrnamentKind.CARDBOX, OrnamentKind.CRANE, OrnamentKind.CRYSTAL, OrnamentKind.GLASSES)
            // Somebody is reading: the sand runs.
            container.settings.setTimer(TimerState(1, runningSince = System.currentTimeMillis(), accumulatedSeconds = 0, startedAt = 1, startPage = 1))
        }
        shot("140_lights_$name")
        scrollBy(380f)
        shot("141_lights_${name}_lower")
        scrollBy(420f)
        shot("142_new_things_$name")
    }

    @Test fun everythingThatGivesLightInEmber() = lookAt("ember", "ember")

    @Test fun everythingThatGivesLightInPaper() = lookAt("paper", "paper")

    @Test fun fairyLightsInEmber() {
        day = LocalDate.of(2026, 12, 16)
        open("ember", festive = true)
        shot("143_fairy_lights_ember")
        scrollBy(420f)
        shot("144_fairy_lights_ember_lower")
    }

    /** The same moment with the burst and before it. */
    private fun newYear(theme: String) {
        day = LocalDate.of(2026, 12, 31)
        FireworkShow.staged = StagedBurst(Shell.WILLOW, x = 0.72f, y = 420f, age = 1.5f)
        open(theme, festive = true)
        shot("145_willow_$theme")
        scenario?.close()
        FireworkShow.staged = StagedBurst(Shell.PEONY, x = 0.70f, y = 420f, age = 0.5f, seed = 9)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor { compose.onAllNodesWithTag("spineShelf").fetchSemanticsNodes().isNotEmpty() }
        lit()
        shot("146_peony_$theme")
        val during = compose.onRoot().captureToImage().toPixelMap()
        scenario?.close()
        FireworkShow.staged = StagedBurst(Shell.PEONY, x = 0.70f, y = 420f, age = -1f, seed = 9)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor { compose.onAllNodesWithTag("spineShelf").fetchSemanticsNodes().isNotEmpty() }
        lit()
        shot("147_before_the_burst_$theme")
        burstLightsEverything(compose.onRoot().captureToImage().toPixelMap(), during)
    }

    /** How light a piece of the screen is on average, from 0 to 1, measured as light and not as a number of a colour. */
    private fun PixelMap.light(place: Rect): Double {
        var sum = 0.0
        val across = place.left.toInt()..place.right.toInt()
        val down = place.top.toInt()..place.bottom.toInt()
        for (y in down) for (x in across) sum += this[x, y].luminance()
        return sum / (across.count() * down.count())
    }

    /** The fireworks are a lamp: what is near them gets lighter, and what stands in their way throws a shadow. */
    private fun burstLightsEverything(before: PixelMap, during: PixelMap) {
        fun bounds(name: String) = compose.onAllNodesWithContentDescription(name).onFirst().fetchSemanticsNode().boundsInRoot
        val room = compose.onAllNodesWithTag("wallShelf").onFirst().fetchSemanticsNode().boundsInRoot
        val board = room.bottom - 2f * 16f
        val globe = bounds("Globus")
        val places = mapOf(
            "wall" to Rect(640f, board - 100f, 710f, board - 62f),
            "side" to Rect(740f, board - 250f, 770f, board - 80f),
            "floor" to Rect(640f, board - 30f, 720f, board - 10f),
            "front of the board" to Rect(500f, board + 6f, 760f, board + 24f),
            "a book" to bounds("Middlemarch"),
            "a book beside it" to bounds("Der Vorleser"),
            "an ornament" to globe,
        )
        places.forEach { (name, place) ->
            val more = during.light(place) / before.light(place)
            println("LIGHT of a burst on $name: $more times as light")
            assertTrue("$name $more", more > 1.08)
        }
        // On the board left of the globe, between it and the books, it is darker than as far away on its free side.
        val shadow = Rect(globe.left - 4f, board - 14f, globe.left + 8f, board - 4f)
        val free = shadow.translate(2f * (globe.center.x - shadow.center.x) + 40f, 0f)
        val (inShadow, inLight) = listOf(shadow, free).map { during.light(it) - before.light(it) }
        println("SHADOW light added $inShadow in the shadow, $inLight beside it")
        assertTrue("$inShadow $inLight", inShadow < inLight * 0.7)
    }

    @Test fun theWoodMeetsAtEveryScrollPosition() {
        open("paper")
        val strip = Bitmap.createBitmap(8 * 200, 2 * 330, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(strip)
        repeat(8) { step ->
            scrollBy(if (step == 0) 330f else 23f)
            val image = compose.onRoot().captureToImage()
            val pixels = image.toPixelMap()
            val list = compose.onNodeWithTag("spineShelf").fetchSemanticsNode().boundsInRoot
            // The front of the side panels is wood from top to bottom, whatever compartment it belongs to.
            for (x in listOf(20, 28, pixels.width - 28, pixels.width - 20)) for (y in list.top.toInt() + 2 until list.bottom.toInt() - 2) {
                assertTrue("$step: side at $x, $y", pixels[x, y].let { it.red - it.blue } > 0.08f)
            }
            // The front of every board is wood from one panel to the other, and nothing shows between them.
            val boards = compose.onAllNodesWithTag("wallShelf").fetchSemanticsNodes().map { it.boundsInRoot.bottom }.filter { it > list.top + 40f && it < list.bottom - 160f }
            assertTrue(boards.isNotEmpty())
            boards.forEach { bottom ->
                for (x in 16 until pixels.width - 16) for (y in listOf(bottom - 24f, bottom - 10f)) {
                    assertTrue("$step: board at $x, $y", pixels[x, y.toInt()].let { it.red - it.blue } > 0.08f)
                }
            }
            val y = (boards.first() - 100f).toInt()
            val bitmap = image.asAndroidBitmap()
            canvas.drawBitmap(bitmap, android.graphics.Rect(0, y, 100, y + 165), android.graphics.Rect(step * 200, 0, step * 200 + 198, 328), null)
            canvas.drawBitmap(bitmap, android.graphics.Rect(bitmap.width - 100, y, bitmap.width, y + 165), android.graphics.Rect(step * 200, 330, step * 200 + 198, 658), null)
        }
        File("build/outputs/roborazzi/151_wood_corners.png").outputStream().use { strip.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun theNewYearInEmber() = newYear("ember")

    @Test fun theNewYearInPaper() = newYear("paper")

    @Test fun theNewYearStandsStill() {
        day = LocalDate.of(2026, 12, 31)
        open("ember", festive = true) { container.settings.setMotion(false) }
        shot("148_new_year_still_ember")
        scrollBy(500f)
        shot("149_new_year_still_ember_lower")
    }

    @Config(sdk = [35], qualifiers = "de-w411dp-h914dp-320dpi")
    @Test fun theThingsToChooseFrom() {
        open("paper")
        compose.onAllNodesWithTag("decorate_READING")[0].performClick()
        waitFor { compose.onAllNodesWithTag("addOrnament_CRYSTAL").fetchSemanticsNodes().isNotEmpty() }
        turn(20)
        shot("150_ornament_picker")
    }
}
