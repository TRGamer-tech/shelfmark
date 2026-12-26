package ch.schmidtbit.shelfmark

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipe
import androidx.test.platform.app.InstrumentationRegistry
import ch.schmidtbit.shelfmark.data.model.Ornament
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import ch.schmidtbit.shelfmark.data.repo.Settings
import ch.schmidtbit.shelfmark.data.repo.ViewMode
import ch.schmidtbit.shelfmark.ui.components.ShelfStats
import ch.schmidtbit.shelfmark.ui.components.WallTiles
import ch.schmidtbit.shelfmark.ui.components.frozen
import ch.schmidtbit.shelfmark.ui.theme.Wall
import ch.schmidtbit.shelfmark.ui.theme.WallFace
import ch.schmidtbit.shelfmark.ui.theme.WallKind
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** "Regal einrichten": the one place for everything that changes how the shelf looks, with the shelf in view (tools/render/reference/DECORATE.md). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w411dp-h914dp-320dpi")
class DecorateTest : ShelfScreenTest() {
    @Before fun standStill() {
        frozen = 0f
    }

    private fun has(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun waitForTag(tag: String) = waitFor { has(tag) }
    private fun bounds(tag: String) = compose.onAllNodesWithTag(tag).onFirst().fetchSemanticsNode().boundsInRoot
    private fun config(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().config
    /** What a screen reader says of a button. */
    private fun described(tag: String): String = compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
    private fun selected(tag: String) = config(tag)[SemanticsProperties.Selected]

    private fun tap(tag: String) {
        reach(tag)
        compose.onAllNodesWithTag(tag).onFirst().performClick()
        turn(12)
    }

    private fun reach(tag: String) {
        waitForTag(tag)
        compose.bringInSight(tag) { turn(12) }
    }

    private fun back() {
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        turn(12)
    }

    private fun settings(): Settings = runBlocking { container.settings.settings.first() }
    private fun ornaments(): List<Ornament> = runBlocking { container.library.ornaments.first() }

    /** Until this wall hangs, whatever its picture took to be read. */
    private fun waitForWall(face: WallFace) {
        waitFor { WallTiles.kept.lastOrNull() == face.picture }
        lit()
    }

    private fun openFromTheCard() {
        pullCard()
        tap("menuDecorate")
        waitForTag("decorateView")
    }

    private fun closed() = waitFor { !has("decorateView") }

    @Test fun aThingIsPutOnAShelfMovedAndPutAwayWithTheShelfInView() {
        open("paper") { container.database.ornaments().clear() }
        val books = 6
        tap("decorate_NONE")
        waitForTag("decorateView")
        // At the first tab, for that shelf, which is scrolled to where the sheet does not cover it. The button is out of the way.
        assertTrue(selected("decorateTab_SHELF"))
        assertTrue(selected("decorateShelf_NONE") && !selected("decorateShelf_READING"))
        waitFor { ShelfStats.working.get() == 0 }
        val sheet = bounds("decorateView")
        assertEquals(0.46f * 1828f, sheet.height, 2f)
        val shelf = compose.onAllNodesWithTag("wallShelf").fetchSemanticsNodes().map { it.boundsInRoot }.single { it.contains(bounds("shelf_NONE").center) }
        assertTrue("$shelf over $sheet", shelf.top >= bounds("spineShelf").top - 1f && shelf.bottom <= sheet.top)
        assertTrue(!has("addBook"))
        assertTrue(compose.onAllNodesWithTag("ornamentRow").fetchSemanticsNodes().isEmpty())

        tap("addOrnament_CAT")
        waitFor { ornaments().size == 1 }
        assertEquals(listOf(Triple("NONE", OrnamentKind.CAT, books)), ornaments().map { Triple(it.shelfKey, it.kind, it.position) })
        waitForTag("ornamentRow")
        lit()
        // It is seen to stand there: on the shelf, above the sheet.
        fun cats() = compose.onAllNodesWithContentDescription("Schlafende Katze").fetchSemanticsNodes().map { it.boundsInRoot }.filter { it.bottom <= bounds("decorateView").top && it.height > 0f }
        assertEquals(1, cats().size)
        reach("decorateShelf_NONE")
        shot("170_decorate_shelf")

        val before = cats().single().left
        assertEquals("Schlafende Katze: Nach links", described("moveLeft"))
        tap("moveLeft")
        waitFor { ornaments().single().position == books - 1 }
        lit()
        waitFor { cats().singleOrNull()?.let { it.left != before } == true }
        // At the end of the shelf there is no further right, at its beginning no further left.
        assertEquals("Schlafende Katze: Nach rechts", described("moveRight"))
        tap("moveRight")
        waitFor { ornaments().single().position == books }
        waitFor { SemanticsProperties.Disabled in config("moveRight") }

        assertEquals("Schlafende Katze: Löschen", described("removeOrnament"))
        tap("removeOrnament")
        waitFor { ornaments().isEmpty() }
        waitFor { !has("ornamentRow") }

        // Another shelf, further down: it is scrolled into the free part, and gets the next thing.
        tap("decorateShelf_READ")
        waitFor { has("shelf_READ") && bounds("shelf_READ").bottom < bounds("decorateView").top }
        assertTrue(selected("decorateShelf_READ"))
        tap("addOrnament_GLOBE")
        waitFor { ornaments().singleOrNull()?.shelfKey == "READ" }

        // Back closes the view, not the shelf, and the button is there again.
        back()
        closed()
        assertTrue(has("spineShelf") && has("addBook"))
    }

    @Test fun aShelfThatIsNotOnTheScreenIsShownAmongAllOfThem() {
        open("paper")
        tap("decorate_READING")
        // Only one list is on the screen, as after a tap on its name.
        back()
        closed()
        compose.onNodeWithTag("shelf_READING").performClick()
        turn(12)
        waitFor { !has("shelf_NONE") }
        tap("decorate_READING")
        tap("decorateShelf_NONE")
        waitForTag("shelf_NONE")
        waitFor { bounds("shelf_NONE").bottom < bounds("decorateView").top }
    }

    @Test fun aWallIsChosenAndHangsAtOnceAndAfterARestart() {
        open("ember")
        fun free() = compose.onRoot().captureToImage().toPixelMap().let { map -> (640..700).map { map[it, 900] } }
        val willow = free()
        openFromTheCard()
        assertTrue(selected("decorateTab_WALL"))
        // Eleven walls, each a radio button with its name, the willow chosen, and the colours of a wallpaper below.
        val kinds = listOf("willow" to "Weidenzweige", "marble" to "Marmorpapier", "stripes" to "Satinstreifen", "forest_floor" to "Waldboden", "panelling_oak" to "Eichentäfelung", "panelling_walnut" to "Nussbaumtäfelung", "brick" to "Backstein", "brick_white" to "Weisser Backstein", "cubes" to "Pixelbretter", "pages" to "Buchseiten", "night_sky" to "Nachthimmel")
        kinds.forEach { (key, name) ->
            assertEquals(listOf(name), config("wall_$key")[SemanticsProperties.ContentDescription])
            assertEquals(Role.RadioButton, config("wall_$key")[SemanticsProperties.Role])
            assertEquals(key == "willow", selected("wall_$key"))
            assertTrue(key, compose.onNodeWithTag("wall_$key").fetchSemanticsNode().size.run { width >= 2 * 76 && height >= 2 * 76 })
        }
        assertTrue(has("wallpaperRow"))
        lit()
        shot("171_decorate_wall")

        tap("wall_cubes")
        waitFor { settings().wall == "cubes" }
        waitForWall(WallKind.CUBES.face(Wall.COCOA))
        val cubes = free()
        assertTrue(willow != cubes)
        // Pixel planks have one look: there is no colour to choose.
        assertTrue(selected("wall_cubes") && !has("wallpaperRow"))

        tap("wall_marble")
        waitFor { settings().wall == "marble" }
        tap("wallpaper_plum")
        waitFor { settings().wallpaper == "plum" }
        waitForWall(WallKind.MARBLE.face(Wall.PLUM))
        val marble = free()
        assertTrue(marble != cubes && marble != willow)
        // Both are what the account keeps.
        assertEquals("marble" to "plum", settings().vaultPrefs().run { wall to wallpaper })
        reach("wallpaper_theme")
        assertTrue(!selected("wallpaper_theme"))

        tap("decorateClose")
        closed()
        scenario!!.recreate()
        waitFor { has("spineShelf") }
        lit()
        assertEquals(marble, free())
    }

    @Test fun aWallFromANewerAppIsShownAsTheWillowAndKept() {
        open("ember") { container.settings.setWall("aquarium") }
        openFromTheCard()
        assertTrue(selected("wall_willow"))
        tap("wallpaper_plum")
        waitFor { settings().wallpaper == "plum" }
        assertEquals("aquarium", settings().vaultPrefs().wall)
    }

    @Test fun theMoodIsChosenWhereItIsSeen() {
        day = LocalDate.of(2026, 7, 1)
        open("ember")
        openFromTheCard()
        tap("decorateTab_MOOD")
        // Out of season there is nothing festive to switch.
        assertTrue(!has("festive"))
        assertTrue(selected("mood_ember") && !selected("mood_paper"))
        assertEquals(listOf("Paper"), config("mood_paper")[SemanticsProperties.ContentDescription])
        shot("172_decorate_mood")
        tap("mood_paper")
        waitFor { settings().theme == "paper" }
        turn(6)
        assertEquals("Paper", config("moodTheme")[SemanticsProperties.Text].single().text)
        reach("motion")
        assertEquals(Role.Switch, config("motion")[SemanticsProperties.Role])
        tap("motion")
        waitFor { !settings().motion }
        tap("faceOutReading")
        waitFor { settings().faceOutReading }
        // What is being read shows its cover at once, up on the shelf.
        waitFor { compose.onAllNodes(SemanticsMatcher("face out") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("faceOut_") == true }).fetchSemanticsNodes().size == 3 }
    }

    @Test fun theSettingsLeadToTheShelfAndTheLastTabIsRemembered() {
        open("ember")
        openFromTheCard()
        tap("decorateTab_MOOD")
        waitForTag("festive")
        tap("festive")
        waitFor { settings().festive }
        tap("decorateClose")
        closed()

        pullCard()
        tap("openSettings")
        waitForTag("openDecorate")
        // Nothing exists twice: the switches and the walls are gone from the settings, the themes stay.
        listOf("motion", "festive", "faceOutReading", "wallpaperRow").forEach { assertTrue(it, !has(it)) }
        assertTrue(has("theme_ember") && has("newTheme"))
        reach("openDecorate")
        shot("173_settings_decorate")
        tap("openDecorate")
        waitForTag("decorateView")
        waitForTag("spineShelf")
        assertTrue(selected("decorateTab_MOOD"))
    }

    @Test fun theViewWorksWithoutTheBookcase() {
        open("ember")
        appDoes { container.settings.setViewMode(ViewMode.LIST) }
        waitForTag("bookList")
        openFromTheCard()
        tap("wall_brick")
        waitFor { settings().wall == "brick" }
        assertTrue(!has("wall"))
        appDoes { container.settings.setViewMode(ViewMode.COVERS) }
        waitForTag("coverShelf")
        assertTrue(has("wall") && has("decorateView"))
    }

    @Test fun theSheetIsPulledUpAndDown() {
        open("ember")
        openFromTheCard()
        fun pull(by: Float) {
            compose.onNodeWithTag("decorateHandle").performTouchInput { swipe(Offset(centerX, 20f), Offset(centerX, 20f + by), durationMillis = 900) }
            turn(12)
        }
        pull(-620f)
        assertEquals(0.88f * 1828f, bounds("decorateView").height, 3f)
        pull(600f)
        assertEquals(0.46f * 1828f, bounds("decorateView").height, 3f)
        // The same for who does not pull: at its title.
        val title = compose.onAllNodes(SemanticsMatcher("can be made larger") { SemanticsActions.Expand in it.config }).onFirst().fetchSemanticsNode()
        assertEquals("Regal einrichten", title.config[SemanticsProperties.Text].single().text)
        title.config[SemanticsActions.Expand].action!!()
        turn(12)
        assertEquals(0.88f * 1828f, bounds("decorateView").height, 3f)
        pull(600f)
        pull(500f)
        closed()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun itWorksWithAKeyboard() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        open("ember")
        openFromTheCard()
        fun press(tag: String, key: Key) {
            compose.onNodeWithTag(tag).requestFocus()
            turn(2)
            compose.onNodeWithTag(tag).performKeyInput { pressKey(key) }
            turn(6)
        }
        fun focused(tag: String) = config(tag).getOrNull(SemanticsProperties.Focused) == true
        // From tab to tab and from wall to wall with the arrows, chosen with Enter.
        press("decorateTab_WALL", Key.DirectionRight)
        assertTrue(focused("decorateTab_MOOD"))
        press("decorateTab_MOOD", Key.DirectionLeft)
        assertTrue(focused("decorateTab_WALL"))
        press("wall_willow", Key.DirectionRight)
        assertTrue(focused("wall_marble"))
        press("wall_marble", Key.Enter)
        waitFor { settings().wall == "marble" }
        press("wall_marble", Key.Escape)
        closed()
    }

    @Config(sdk = [35], qualifiers = "de-w1280dp-h800dp-320dpi")
    @Test fun onAWideScreenItIsAPanelBesideTheBookcase() {
        open("ember")
        val wide = bounds("spineShelf")
        tap("decorate_READING")
        waitForTag("decorateView")
        lit()
        val panel = bounds("decorateView")
        // A card that stands 6 dp from the edge, in a place of 380.
        assertEquals(2 * 374f, panel.width, 1f)
        assertEquals(2 * 790f, panel.height, 1f)
        assertEquals(2 * 1274f, panel.right, 1f)
        // The bookcase makes room.
        assertEquals(wide.right, 2 * 1280f, 1f)
        assertEquals(panel.left, bounds("spineShelf").right, 1f)
        shot("174_decorate_wide")
        back()
        closed()
        turn(4)
        assertEquals(wide.right, bounds("spineShelf").right, 1f)
    }
}
