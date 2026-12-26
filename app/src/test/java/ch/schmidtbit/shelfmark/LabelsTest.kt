package ch.schmidtbit.shelfmark

import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipe
import androidx.test.platform.app.InstrumentationRegistry
import ch.schmidtbit.shelfmark.data.repo.ViewMode
import ch.schmidtbit.shelfmark.data.share.Envelope
import ch.schmidtbit.shelfmark.data.share.ShareCodec
import ch.schmidtbit.shelfmark.ui.components.frozen
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The labels hang in front of the bookcase, which goes on behind them up to the title bar: no strip
 * of wallpaper that cuts the shelves off. What falls between them gets to the shelf behind.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w411dp-h914dp-320dpi")
class LabelsTest : ShelfScreenTest() {
    /** Pixels to the dp. */
    private val px = 2f

    @Before fun standStill() {
        frozen = 0f
    }

    private fun has(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun bounds(tag: String): Rect = compose.onAllNodesWithTag(tag).onFirst().fetchSemanticsNode().boundsInRoot
    private fun label(text: String): SemanticsNode = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().first { it.boundsInRoot.overlaps(bounds("labels")) }
    private fun book(title: String): SemanticsNode = compose.onAllNodesWithContentDescription(title).onFirst().fetchSemanticsNode()

    /** All of its place, also what is off the screen. */
    private fun SemanticsNode.place() = Rect(positionInRoot, Size(size.width.toFloat(), size.height.toFloat()))
    private fun screen(): PixelMap = compose.onRoot().captureToImage().toPixelMap()

    private fun view(mode: ViewMode, tag: String) {
        appDoes { container.settings.setViewMode(mode) }
        waitFor { has(tag) }
        lit()
    }

    /** Scrolls the shelves by so many dp. */
    private fun scroll(tag: String, dp: Float) {
        compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, dp * px) }
        lit()
    }

    private fun tapAt(x: Float, y: Float) {
        compose.onRoot().performTouchInput { click(Offset(x, y)) }
        turn(12)
    }

    private fun drag(from: Offset, by: Offset) {
        // Slowly, so that it hardly flings on.
        compose.onRoot().performTouchInput { swipe(from, from + by, durationMillis = 900) }
        turn(20)
    }

    /** The middle of the gap between two labels that follow each other. */
    private fun between(first: String, second: String): Offset {
        val (left, right) = label(first).boundsInRoot to label(second).boundsInRoot
        assertTrue("$left $right", right.left - left.right > 4f)
        return Offset((left.right + right.left) / 2f, bounds("labels").center.y)
    }

    /** How different two pictures are at a place, from 0 to 1. */
    private fun change(before: PixelMap, after: PixelMap, x: Int, y: Int): Float =
        listOf(before[x, y].red - after[x, y].red, before[x, y].green - after[x, y].green, before[x, y].blue - after[x, y].blue).maxOf { abs(it) }

    /** Whether wood is seen here: much more red than blue, unlike the light wall behind it. */
    private fun PixelMap.wood(x: Int, y: Int): Boolean = this[x, y].let { it.red - it.blue > 0.15f }

    // ---- what is seen ----

    /** Beside the labels, on the edge of the screen, and between them: at rest the wall, and further down the bookcase. */
    private fun goesOnBehindTheLabels(tag: String, name: String) {
        val strip = bounds("labels")
        val rest = screen()
        // At rest everything is where it was when the shelves ended below the labels: the greeting 4 dp under them, the bookcase below its card.
        assertEquals(strip.bottom, bounds(tag).top, 0.5f)
        assertEquals(strip.bottom + (4f + 10f) * px, bounds("greeting").top, 1f)
        assertTrue(bounds("bookcaseCrown").top > bounds("continueReading").bottom)
        // The front of the left side of the bookcase is 6 to 20 dp from the edge, left of the first label.
        val side = (9 * px).toInt()
        val gap = between("Alle", "Am Lesen")
        val column = strip.top.toInt() + 1 until strip.bottom.toInt() - 1
        assertTrue(column.count { rest.wood(side, it) } < column.count() / 10)

        // By half a shelf past the crown, so that the side of the bookcase is behind the labels, and its inside between two of them.
        scroll(tag, (bounds("bookcaseCrown").top - strip.top) / px + 120f)
        val scrolled = screen()
        column.forEach { assertTrue("$it: ${scrolled[side, it]}", scrolled.wood(side, it)) }
        assertTrue(column.count { change(rest, scrolled, gap.x.toInt(), it) > 0.05f } > column.count() / 2)
        // No edge where the labels end: the side goes on as one piece of timber.
        val edge = strip.bottom.toInt()
        assertTrue((edge - 3..edge + 3).all { scrolled.wood(side, it) })
        // The labels themselves are as they were: nothing shows through them.
        val on = label("Am Lesen").boundsInRoot
        for (x in listOf(on.left + 6f, on.right - 6f)) assertEquals(rest[x.toInt(), on.center.y.toInt()], scrolled[x.toInt(), on.center.y.toInt()])
        shot(name)
    }

    @Test fun theBookcaseGoesOnBehindTheLabels() {
        open("paper")
        goesOnBehindTheLabels("spineShelf", "180_labels_spines_light")
        view(ViewMode.COVERS, "coverShelf")
        goesOnBehindTheLabels("coverShelf", "181_labels_covers_light")
    }

    @Test fun inTheDarkAsWell() {
        open("ember")
        scroll("spineShelf", 390f)
        shot("182_labels_spines_dark")
        view(ViewMode.COVERS, "coverShelf")
        scroll("coverShelf", 390f)
        shot("183_labels_covers_dark")
    }

    @Test fun inTheListNothingShowsBetweenTheLabels() {
        open("paper")
        view(ViewMode.LIST, "bookList")
        val strip = bounds("labels")
        // The list has no wall and no bookcase: it ends at the labels, and they have the page behind them.
        assertEquals(strip.bottom, bounds("bookList").top, 0.5f)
        val rest = screen()
        scroll("bookList", 230f)
        val scrolled = screen()
        for (y in strip.top.toInt() until strip.bottom.toInt()) for (x in 0 until rest.width) assertEquals("$x, $y", rest[x, y], scrolled[x, y])
        shot("184_labels_list_light")
    }

    @Test fun aFriendsBookcaseGoesOnBehindTheLabelsToo() {
        open("paper") {
            val library = ShareCodec.buildLibrary("friend-1", "Ben", container.library.allBooks(), emptyList(), emptyList(), includeStatus = true, includeRatings = true)
            container.social.import(Envelope(type = Envelope.TYPE_LIBRARY, library = library))
        }
        compose.onNodeWithTag("tabFriends").performClick()
        waitFor { has("friendCard") }
        compose.onNodeWithTag("friendCard").performClick()
        waitFor { has("coverShelf") }
        turn(12)
        val strip = bounds("labels")
        assertEquals(strip.bottom, bounds("coverShelf").top, 0.5f)
        assertEquals(strip.bottom + 4f * px, bounds("bookcaseCrown").top, 1f)
        scroll("coverShelf", 130f)
        val scrolled = screen()
        (strip.top.toInt() + 1 until strip.bottom.toInt() + 40).forEach { assertTrue("$it", scrolled.wood((9 * px).toInt(), it)) }
        shot("185_labels_friend_light")
        // A tap between two labels opens the book behind them.
        val gap = between("Alle", "Besitzt")
        scroll("coverShelf", (book("Dracula").place().center.y - gap.y) / px)
        assertTrue("${book("Dracula").place()} $gap", book("Dracula").place().contains(gap))
        tapAt(gap.x, gap.y)
        waitFor { has("friendBookSheet") }
    }

    // ---- what is touched ----

    /** Scrolls the covers so that the first of them is behind the labels, and returns its title. */
    private fun coverBehindTheLabels(): String {
        val title = "Middlemarch"
        scroll("coverShelf", (book(title).place().center.y - bounds("labels").center.y) / px)
        assertTrue(book(title).place().contains(between("Alle", "Am Lesen")))
        return title
    }

    @Test fun aTapBetweenTheLabelsGetsToTheBookBehindThem() {
        open("paper")
        view(ViewMode.COVERS, "coverShelf")
        val title = coverBehindTheLabels()
        // On a label it is about the label, and no book opens behind it.
        val label = label("Alle").boundsInRoot
        tapAt(label.right - 6f, label.center.y)
        assertTrue(!has("bookOverview"))
        assertEquals(true, label("Alle").config.getOrNull(SemanticsProperties.Selected))
        // Between two of them it opens the book that is seen there.
        between("Alle", "Am Lesen").let { tapAt(it.x, it.y) }
        waitFor { has("bookOverview") }
        waitFor { compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun aLabelIsTappedWhereAShelfIsBehindIt() {
        open("paper")
        view(ViewMode.COVERS, "coverShelf")
        coverBehindTheLabels()
        label("Am Lesen").boundsInRoot.center.let { tapAt(it.x, it.y) }
        waitFor { label("Am Lesen").config.getOrNull(SemanticsProperties.Selected) == true }
        assertTrue(!has("bookOverview"))
        waitFor { compose.onAllNodesWithText("3 Bücher").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun aSwipeThatBeginsAtTheLabelsMovesThemSidewaysAndTheShelvesUpAndDown() {
        open("paper")
        view(ViewMode.COVERS, "coverShelf")
        coverBehindTheLabels()
        val on = label("Am Lesen").boundsInRoot.center
        val gap = between("Alle", "Am Lesen")
        for ((where, from) in listOf("on a label" to on, "between two" to gap)) {
            val labels = label("Am Lesen").boundsInRoot.left
            val shelf = book("Dune").positionInRoot.y
            // Sideways: the labels go with the finger, the shelves stand still.
            drag(from, Offset(-150f, 0f))
            val moved = label("Am Lesen").boundsInRoot.left - labels
            assertTrue("$where: $moved", moved < -80f)
            assertEquals(where, shelf, book("Dune").positionInRoot.y, 0.5f)
            drag(from, Offset(300f, 0f))
            assertEquals(where, labels, label("Am Lesen").boundsInRoot.left, 1f)
            // Up: the shelves go with it, and the labels hang where they hung.
            drag(from, Offset(0f, -100f))
            val risen = book("Dune").positionInRoot.y - shelf
            assertTrue("$where: $risen", risen < -50f)
            assertEquals(where, labels, label("Am Lesen").boundsInRoot.left, 1f)
            // And down again, past where they were.
            drag(from, Offset(0f, 220f))
            assertTrue(where, book("Dune").positionInRoot.y > shelf + 20f)
            coverBehindTheLabels()
        }
        // Nothing was opened or chosen by any of it.
        assertTrue(!has("bookOverview"))
        assertEquals(true, label("Alle").config.getOrNull(SemanticsProperties.Selected))
    }

    // ---- what is brought into view ----

    /** Puts the shelf "Ungelesen" where its upper part is behind the labels. */
    private fun shelfHalfBehindTheLabels(tag: String): Float {
        compose.mainClock.autoAdvance = true
        compose.onNodeWithTag(tag).performScrollToKey("heading_NONE")
        compose.mainClock.autoAdvance = false
        lit()
        val strip = bounds("labels")
        // Scrolled to, a shelf is below the labels, and 4 dp free of them.
        val shelf = compose.onAllNodesWithTag("wallShelf").fetchSemanticsNodes().first { it.positionInRoot.y >= strip.bottom - 1f }.positionInRoot.y
        assertEquals(strip.bottom + 4f * px, shelf, 1f)
        return strip.bottom
    }

    @Test fun aBookThatGetsTheFocusOfAKeyboardComesOutFromBehindTheLabels() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        // Scrolling to a shelf by its name waits for the screen to stand still, which a candle never does.
        open("paper") { container.settings.setMotion(false) }
        val free = shelfHalfBehindTheLabels("spineShelf")
        val top = book("Emma").positionInRoot.y
        scroll("spineShelf", (top - free) / px + 60f)
        assertTrue(book("Emma").positionInRoot.y < free - 50f)
        compose.onAllNodesWithContentDescription("Emma").onFirst().requestFocus()
        turn(30)
        assertTrue("${book("Emma").positionInRoot.y} $free", book("Emma").positionInRoot.y >= free - 1f)
        // One that is free of them already stays where it is.
        val there = book("Solaris").positionInRoot.y
        compose.onAllNodesWithContentDescription("Solaris").onFirst().requestFocus()
        turn(30)
        assertEquals(there, book("Solaris").positionInRoot.y, 0.5f)
    }

    /** What a screen reader does when it turns to a thing that it takes to be hidden. */
    private fun showOnScreen(node: SemanticsNode) = scenario!!.onActivity { activity ->
        fun find(view: View): View? = if (view is ViewRootForTest) view else (view as? ViewGroup)?.let { group -> (0 until group.childCount).firstNotNullOfOrNull { find(group.getChildAt(it)) } }
        assertTrue(find(activity.window.decorView)!!.accessibilityNodeProvider!!.performAction(node.id, android.R.id.accessibilityActionShowOnScreen, null))
    }

    @Test fun aBookThatAScreenReaderTurnsToComesOutFromBehindTheLabels() {
        open("paper") { container.settings.setMotion(false) }
        val free = shelfHalfBehindTheLabels("spineShelf")
        // Partly behind the labels: for the list that runs on there it is on the screen.
        scroll("spineShelf", (book("Emma").positionInRoot.y - free) / px + 20f)
        assertTrue(book("Emma").positionInRoot.y < free - 30f)
        showOnScreen(book("Emma"))
        turn(30)
        assertEquals(free, book("Emma").positionInRoot.y, 1f)
        // Further up, partly beyond the title bar.
        scroll("spineShelf", 70f)
        assertTrue(book("Emma").positionInRoot.y < bounds("labels").top)
        showOnScreen(book("Emma"))
        turn(30)
        assertEquals(free, book("Emma").positionInRoot.y, 1f)
        // Partly below the lower edge of the screen it comes up from there, as before.
        val bottom = bounds("spineShelf").bottom
        scroll("spineShelf", (book("Emma").place().bottom - bottom) / px - 40f)
        assertTrue("${book("Emma").place()} $bottom", book("Emma").place().bottom > bottom + 30f * px)
        showOnScreen(book("Emma"))
        turn(30)
        assertEquals(bottom, book("Emma").place().bottom, 1f)
    }
}
