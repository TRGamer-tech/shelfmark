package ch.schmidtbit.shelfmark

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import ch.schmidtbit.shelfmark.data.repo.ViewMode
import ch.schmidtbit.shelfmark.ui.components.frozen
import ch.schmidtbit.shelfmark.ui.theme.ThemePresets
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What choosing several books looks like: they come out of their shelf and carry a mark, on a shelf that otherwise stays as it is. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w411dp-h914dp-320dpi")
class ChoosingTest : ShelfScreenTest() {
    /** Pixels to the dp. */
    private val px = 2f

    @Before fun standStill() {
        frozen = 0f
    }

    private fun has(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun bounds(tag: String): Rect = compose.onAllNodesWithTag(tag).onFirst().fetchSemanticsNode().boundsInRoot
    private fun book(title: String): SemanticsNode = compose.onAllNodesWithContentDescription(title).onFirst().fetchSemanticsNode()
    private fun place(node: SemanticsNode) = Rect(node.positionInRoot, Size(node.size.width.toFloat(), node.size.height.toFloat()))
    private fun marks(title: String): List<Rect> = compose.onAllNodesWithTag("chosen_${idOf(title)}", useUnmergedTree = true).fetchSemanticsNodes().map { place(it) }
    private fun screen(): PixelMap = compose.onRoot().captureToImage().toPixelMap()

    private val ids by lazy { appDoes { container.library.allBooks().associate { it.title to it.id } } }
    private fun idOf(title: String): Long = ids.getValue(title)

    private fun tap(title: String) = compose.onAllNodesWithContentDescription(title).onFirst().performClick()

    /** Scrolls a list by so many dp. */
    private fun scroll(tag: String, dp: Float) {
        compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, dp * px) }
        lit()
    }

    private fun beginChoosing() {
        compose.onNodeWithContentDescription("Ansicht und Sortierung").performClick()
        waitFor { has("menuSelect") }
        compose.onNodeWithTag("menuSelect").performClick()
        waitFor { has("selectBar") }
        turn(12)
    }

    private fun Color.isNear(other: Color, by: Float = 0.03f) = abs(red - other.red) < by && abs(green - other.green) < by && abs(blue - other.blue) < by

    @Test fun aChosenBookComesOutOfItsShelfByAFingersWidth() {
        open("paper")
        val before = place(book("Emma"))
        val beside = place(book("Solaris"))
        val shelf = bounds("spineShelf")
        beginChoosing()
        // Nothing else has moved: the bar lies over the shelves, and the eye is where it was.
        assertEquals(before, place(book("Emma")))
        assertEquals(shelf.top, bounds("spineShelf").top)

        tap("Emma")
        compose.turnClock(16)
        // On its way after a moment, and out in 150 ms.
        compose.turnClock(75)
        val half = before.top - place(book("Emma")).top
        assertTrue("$half", half in 2f..(10f * px - 2f))
        compose.turnClock(110)
        assertEquals(before.top - 10f * px, place(book("Emma")).top, 0.6f)
        assertEquals(before.left, place(book("Emma")).left)
        assertEquals(beside, place(book("Solaris")))

        // The mark: 22 dp of the accent colour and a ring of 2 dp of the page's, at the middle of the upper edge and within the book.
        val mark = marks("Emma").single()
        assertEquals(26f * px, mark.width, 0.6f)
        assertEquals(before.center.x, mark.center.x, 1f)
        assertEquals(before.top - 10f * px + 11f * px, mark.center.y, 1f)
        val paper = ThemePresets.first { it.key == "paper" }
        val seen = screen()
        val (x, y) = mark.center.x.toInt() to mark.center.y.toInt()
        assertTrue("${seen[x, (mark.top + 1f).toInt()]}", seen[x, (mark.top + 1.6f).toInt()].isNear(paper.background, 0.06f))
        assertTrue("${seen[x, (mark.top + 4f * px).toInt()]}", seen[x, (mark.top + 4f * px).toInt()].isNear(Color(0xFFB05C27), 0.05f))
        // The check in it is seen: its ink is far from the accent colour.
        assertTrue((-6..6).any { dx -> (-6..6).any { dy -> !seen[x + dx, y + dy].isNear(Color(0xFFB05C27), 0.3f) } })

        // Let go, it goes back in, and its mark is gone.
        tap("Emma")
        turn(6)
        assertEquals(before, place(book("Emma")))
        assertTrue(marks("Emma").isEmpty())
        assertTrue(has("selectBar"))
    }

    @Test fun withoutGentleMovementItIsOutAtOnce() {
        open("paper") { container.settings.setMotion(false) }
        beginChoosing()
        val before = place(book("Emma"))
        tap("Emma")
        compose.turnClock(16)
        compose.turnClock(16)
        assertEquals(before.top - 10f * px, place(book("Emma")).top, 0.6f)
    }

    @Test fun aBookOnTwoShelvesIsMarkedOnBothAndStaysSoOutOfSight() {
        open("paper") {
            val books = container.library.allBooks().associateBy { it.title }
            val list = container.library.createShelf("Fantasy")
            listOf("Middlemarch", "Emma", "Dune").forEach { container.library.setOnShelf(books.getValue(it).id, list, true) }
        }
        beginChoosing()
        tap("Middlemarch")
        turn(6)
        assertEquals(1, marks("Middlemarch").size)
        // Far down, where the list is, it is out as well, although nobody saw it come out.
        scroll("spineShelf", 9_000f)
        val there = marks("Middlemarch").single()
        val copy = place(book("Middlemarch"))
        assertEquals(copy.top + 11f * px, there.center.y, 1f)
        assertEquals(true, book("Middlemarch").config.getOrNull(SemanticsProperties.Selected))
        assertEquals(false, book("Emma").config.getOrNull(SemanticsProperties.Selected))
        // Chosen here, it is chosen up there.
        tap("Emma")
        turn(6)
        scroll("spineShelf", -9_000f)
        assertEquals(1, marks("Middlemarch").size)
        assertEquals(1, marks("Emma").size)
        // The bar at the foot does not cover the last shelf: scrolled to its end, the plinth is above it.
        scroll("spineShelf", 9_000f)
        assertTrue(bounds("bookcasePlinth").bottom <= bounds("selectBar").top)
    }

    private fun theWholeOfIt(theme: String, name: String) {
        open(theme)
        beginChoosing()
        shot("190_choosing_begins_$name")
        // Up to the crown, so that two whole shelves are in sight above the bar.
        scroll("spineShelf", 184f)
        listOf("Middlemarch", "Dune", "Emma", "Krabat").forEach(::tap)
        lit()
        shot("191_choosing_spines_$name")
        appDoes { container.settings.setViewMode(ViewMode.COVERS) }
        waitFor { has("coverShelf") }
        lit()
        scroll("coverShelf", 184f)
        shot("192_choosing_covers_$name")
        appDoes { container.settings.setViewMode(ViewMode.LIST) }
        waitFor { has("bookList") }
        // In the list a book is read by its words.
        listOf("Medea", "King of Greed").forEach { compose.onAllNodesWithText(it).onFirst().performClick() }
        lit()
        shot("193_choosing_list_$name")
        compose.onNodeWithTag("selectList").performClick()
        waitFor { has("selectSheet") }
        lit()
        shot("194_choosing_lists_$name")
    }

    @Test fun choosingLooksLikeThisInTheLight() = theWholeOfIt("paper", "light")

    @Test fun choosingLooksLikeThisInTheDark() = theWholeOfIt("ember", "dark")
}
