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
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.BookFormat
import ch.schmidtbit.shelfmark.data.repo.TimerState
import ch.schmidtbit.shelfmark.data.repo.ViewMode
import ch.schmidtbit.shelfmark.ui.components.BookColors
import ch.schmidtbit.shelfmark.ui.components.bookColor
import ch.schmidtbit.shelfmark.ui.components.coverTitle
import ch.schmidtbit.shelfmark.ui.components.initialOf
import ch.schmidtbit.shelfmark.ui.components.partsAWord
import ch.schmidtbit.shelfmark.ui.components.spineHeight
import ch.schmidtbit.shelfmark.ui.components.syllables
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The way around the app is a card index at the lower edge, and nothing else frames a page: the shelves go on to the
 * edges of the screen, and what is behind the index or the status bar comes out when somebody turns to it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w360dp-h780dp-480dpi")
class CardIndexTest : PageScreenTest() {
    override val showsAround = true

    private fun book(title: String): SemanticsNode = compose.onAllNodesWithContentDescription(title).onFirst().fetchSemanticsNode()

    /** All of its place, also what is off the screen. */
    private fun SemanticsNode.place() = Rect(positionInRoot, Size(size.width.toFloat(), size.height.toFloat()))
    private fun screen(): PixelMap = compose.onRoot().captureToImage().toPixelMap()

    private fun scroll(tag: String, dp: Float) {
        compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, dp * px) }
        lit()
    }

    private fun tapAt(x: Float, y: Float) {
        compose.onRoot().performTouchInput { click(Offset(x * px, y * px)) }
        turn(12)
    }

    /** Without movement, and without a card that looks out by itself: for tests that measure. */
    private fun still(change: suspend () -> Unit = {}) = start(night = false) {
        container.settings.setMotion(false)
        change()
    }

    /** Whether wood is seen here: much more red than blue, unlike the light wall behind it. */
    private fun PixelMap.wood(x: Int, y: Int): Boolean = this[x, y].let { it.red - it.blue > 0.12f }

    // ---- the page fills the screen ----

    @Test fun theBookcaseGoesOnToTheEdgesOfTheScreen() {
        still()
        val rest = screen()
        // The note hangs 24 below the status bar, and the crown of the bookcase 44 below the note.
        val crown = bounds("bookcaseCrown").top / px
        assertEquals(28f + 24f + 15f, bounds("greeting").top / px, 4f)
        assertTrue("$crown", crown in 270f..300f)
        // The front of the left side of the bookcase is 6 to 20 from the edge. By a shelf past the crown it is there from the status bar down to the index.
        val side = (9 * px).toInt()
        scroll("spineShelf", crown + 150f)
        val scrolled = screen()
        val index = bounds("tabLibrary")
        for (y in (50 * px).toInt() until (index.top - 8 * px).toInt()) assertTrue("$y ${scrolled[side, y]}", scrolled.wood(side, y))
        // At rest there is no shade under the status bar. It comes with the shelves that pass below it, and goes with them.
        scroll("spineShelf", -9_000f)
        val back = screen()
        for (x in 10 until rest.width step 40) for (y in 2 until (28 * px).toInt() step 9) {
            val (a, b) = rest[x, y] to back[x, y]
            assertTrue("$x $y $a $b", abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue) < 0.02f)
        }
    }

    @Test fun theLastShelfCanBeScrolledFreeOfTheIndexAndOfTheButton() {
        still()
        scroll("spineShelf", 90_000f)
        // The button is 66 high with its shadow.
        assertTrue(bounds("bookcasePlinth").bottom <= bounds("addBook").top + 8f * px)
        view(ViewMode.LIST)
        scroll("bookList", 90_000f)
        val last = compose.onAllNodesWithText("Der Vorleser").fetchSemanticsNodes().map { it.boundsInRoot }.maxBy { it.bottom }
        assertTrue("$last", last.bottom < bounds("addBook").top)
    }

    @Test fun aBookThatGetsTheFocusOfAKeyboardComesOutFromBehindWhatLiesOverTheEnds() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        still()
        val free = bounds("tabLibrary").top
        // Partly behind the index.
        scroll("spineShelf", (book("Stiller").place().bottom - 760f * px) / px)
        assertTrue(book("Stiller").place().bottom > free + 40f * px)
        compose.onAllNodesWithContentDescription("Stiller").onFirst().requestFocus()
        turn(30)
        assertTrue("${book("Stiller").place()} $free", book("Stiller").place().bottom <= free + 1f)
        // Partly under the status bar.
        scroll("spineShelf", book("Stiller").place().top / px - 5f)
        assertTrue(book("Stiller").place().top < 28f * px)
        compose.onAllNodesWithContentDescription("Schachnovelle").onFirst().requestFocus()
        turn(30)
        assertTrue("${book("Schachnovelle").place()}", book("Schachnovelle").place().top >= 28f * px - 1f)
    }

    /** What a screen reader does when it turns to a thing that it takes to be hidden. */
    private fun showOnScreen(node: SemanticsNode) = scenario!!.onActivity { activity ->
        fun find(view: View): View? = if (view is ViewRootForTest) view else (view as? ViewGroup)?.let { group -> (0 until group.childCount).firstNotNullOfOrNull { find(group.getChildAt(it)) } }
        assertTrue(find(activity.window.decorView)!!.accessibilityNodeProvider!!.performAction(node.id, android.R.id.accessibilityActionShowOnScreen, null))
    }

    @Test fun aBookThatAScreenReaderTurnsToComesOutToo() {
        still()
        val free = bounds("tabLibrary").top
        scroll("spineShelf", (book("Stiller").place().bottom - 760f * px) / px)
        showOnScreen(book("Stiller"))
        turn(30)
        assertEquals(free, book("Stiller").place().bottom, 1f)
        scroll("spineShelf", book("Stiller").place().top / px - 5f)
        showOnScreen(book("Stiller"))
        turn(30)
        assertEquals(28f * px, book("Stiller").place().top, 1f)
    }

    // ---- the card of the shelf ----

    @Test fun whatIsShownIsChosenOnTheCardAndSaidOnTheNote() {
        still()
        scroll("spineShelf", 500f)
        pullCard()
        assertEquals(listOf("Ungelesen", "8"), texts("filter_NONE"))
        assertEquals(true, node("filter_ALL").config[SemanticsProperties.Selected])
        tap("filter_NONE")
        // The card goes back into its box, and the shelf begins at its top, where the note says what is shown.
        waitFor { !has("pulledCard") && has("shownNote") }
        lit()
        assertTrue(bounds("shownNote").top > 28f * px)
        assertEquals(1, compose.onAllNodesWithText("8 Bücher").fetchSemanticsNodes().size)
        assertTrue(!has("greeting"))
        // Words that are looked for as well. The search key shows what was found.
        pullCard()
        compose.onNodeWithTag("librarySearch").performTextInput("stiller")
        turn(12)
        assertTrue(has("pulledCard"))
        compose.onNodeWithTag("librarySearch").performImeAction()
        waitFor { !has("pulledCard") }
        waitFor { compose.onAllNodesWithText("1 Buch").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(compose.onAllNodesWithText("stiller").fetchSemanticsNodes().isNotEmpty())
        // Nothing is found: the note says that too, and its cross shows all books again.
        pullCard()
        compose.onNodeWithTag("librarySearch").performTextInput(" und niemand")
        turn(12)
        back()
        waitFor { !has("pulledCard") }
        waitFor { compose.onAllNodesWithText("Hier sind keine Bücher.").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(!has("wallShelf"))
        tap("showAll")
        waitFor { has("greeting") && !has("shownNote") }
    }

    @Test fun viewsAndSortingAreOnTheCard() {
        still()
        pullCard()
        tap("view_LIST")
        waitFor { has("bookList") && !has("pulledCard") }
        pullCard()
        tap("sort_TITLE")
        waitFor { !has("pulledCard") && compose.onAllNodesWithText("Darkmouth").fetchSemanticsNodes().isNotEmpty() }
        lit()
        fun line(title: String) = compose.onAllNodesWithText(title).onFirst().fetchSemanticsNode().boundsInRoot
        // Each on its own line of the sheet, one below the other, 64 high.
        assertEquals(64f, (line("Darkmouth").top - line("Carmilla").top) / px, 1f)
    }

    @Test fun theOtherTabsLeadToTheirPagesAndPagesBehindThemHaveTheRibbon() {
        still { container.cart.change { it.put(Book(title = "Piranesi")).put(Book(title = "Babel")) } }
        // What waits on a page is on a flag at its tab, and is heard with its name.
        assertEquals(listOf("2"), compose.onNodeWithTag("cartBadge", useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text })
        tap("tabStats")
        waitFor { node("tabStats").config[SemanticsProperties.Selected] }
        assertTrue(!node("tabLibrary").config[SemanticsProperties.Selected])
        assertEquals(listOf("Regal, 2"), node("tabLibrary").config[SemanticsProperties.ContentDescription])
        tap("tabLibrary")
        waitFor { has("spineShelf") }
        pullCard()
        tap("openSettings")
        waitFor { has("openDecorate") && !has("tabLibrary") }
        compose.onAllNodesWithContentDescription("Zurück").onFirst().performClick()
        waitFor { has("spineShelf") && has("tabLibrary") && !has("openDecorate") }
        // The card has not waited for the reader to come back.
        turn(12)
        assertTrue(!has("pulledCard"))
    }

    @Test fun aTapBesideTheCardPushesItBackAndOpensNothing() {
        still()
        pullCard()
        assertTrue(!bounds("pulledCard").contains(Offset(300f, 40f) * px))
        tapAt(300f, 40f)
        waitFor { !has("pulledCard") }
        assertTrue(has("spineShelf") && has("greeting"))
    }

    @Test fun theRibbonWindsItselfUpWhereWordsPassBelowIt() {
        still()
        pullCard()
        tap("openSettings")
        waitFor { has("openDecorate") }
        turn(12)
        fun ribbon() = compose.onAllNodesWithContentDescription("Zurück").onFirst().fetchSemanticsNode().size.height / px
        assertEquals(76f, ribbon(), 1f)
        val rest = screen()
        compose.bringInSight("importCsv") { turn(12) }
        // What it does not cover any more can be tapped, and still it is large enough for a finger.
        assertEquals(48f, ribbon(), 1f)
        assertTrue(screen()[(20 * px).toInt(), ((28 + 60) * px).toInt()] != rest[(20 * px).toInt(), ((28 + 60) * px).toInt()])
        // Back at the top it hangs down as before.
        val page = generateSequence(node("lang_de").parent) { it.parent }.first { SemanticsActions.ScrollBy in it.config }
        page.config[SemanticsActions.ScrollBy].action!!(0f, -90_000f)
        turn(12)
        assertEquals(76f, ribbon(), 1f)
    }

    // ---- a book that is being timed ----

    @Test fun aTimedBookLooksOutBehindTheTabsAndAtTheEdgeOfOtherPages() {
        still {
            val dune = container.library.allBooks().first { it.title == "Dune" }.id
            container.settings.setTimer(TimerState(dune, runningSince = null, accumulatedSeconds = 1264, startedAt = 1, startPage = 1))
        }
        waitFor { "Dune" in texts("timerStrip") }
        assertEquals(listOf("Dune", "00:21:04"), texts("timerStrip"))
        // It looks out above the tabs, 86 above the lower edge, and the button hangs above it.
        assertEquals(780f - 86f, bounds("timerStrip").top / px, 1f)
        assertTrue(bounds("addBook").bottom <= bounds("timerStrip").top + 8f * px)
        // On a page behind the main ones it is at the lower edge.
        pullCard()
        tap("openSettings")
        waitFor { has("openDecorate") && !has("tabLibrary") }
        turn(12)
        assertEquals(780f - 34f, bounds("timerStrip").top / px, 1f)
        tap("timerStrip")
        waitFor { has("timerClock") }
        turn(12)
        assertTrue(!has("timerStrip"))
    }

    // ---- the first times ----

    @Test fun theCardLooksOutTheFirstTwoTimesOnly() {
        /** How far the tab of the shelf rises out of its box in the first seconds after the app came up, in dp. By then it has looked out [times] times in all. */
        fun highest(times: Int): Float {
            scenario!!.close()
            scenario = ActivityScenario.launch(MainActivity::class.java)
            waitFor { has("spineShelf") }
            var most = 0f
            fun look() { if (has("pulledCard")) most = maxOf(most, 780f - 16f - bounds("tabLibrary").bottom / px) }
            // How often it did is read on another thread, which does not wait for the clock of the test.
            waitFor { look(); appDoes { container.settings.current().cardPeeks } == times }
            repeat(100) {
                turn()
                look()
            }
            return most
        }
        open("paper", library = "showcase-pages")
        // The first time went by while the shelf was lit.
        waitFor { appDoes { container.settings.current().cardPeeks } == 1 }
        assertEquals(40f, highest(2), 1.5f)
        waitFor { !has("pulledCard") }
        assertEquals(2, appDoes { container.settings.current().cardPeeks })
        assertEquals(0f, highest(2), 1.5f)
        assertEquals(2, appDoes { container.settings.current().cardPeeks })
    }

    @Test fun withoutGentleMovementNothingLooksOut() {
        still()
        repeat(80) {
            turn()
            assertTrue(!has("pulledCard"))
        }
        assertEquals(0, appDoes { container.settings.current().cardPeeks })
    }

    // ---- the titles of drawn covers ----

    @Test fun noWordOnACoverBreaksWithoutAHyphen() {
        // Every letter is half as wide as the type is high, which is near enough to try the rule.
        fun print(title: String, room: Float, largest: Float = 12f) = coverTitle(title, room, largest) { word, size -> word.length * size * 0.5f }
        assertEquals("Dune" to 12f, print("Dune", 40f))
        // A long word makes the type smaller, as little as needed.
        assertEquals("Der Vorleser" to 10f, print("Der Vorleser", 40f))
        // One that does not fit even at 7 is parted near its middle, and the type begins anew at its largest.
        assertEquals("Middle-\nmarch" to 9.5f, print("Middlemarch", 34f, largest = 9.5f))
        assertEquals("Das Vorle-\nserecht" to 9.5f, print("Das Vorleserecht", 35f, largest = 9.5f))
        // A hyphen that is there already is as good as one of ours, and a dash between words stays where it is.
        assertEquals("Moby-Dick" to 12f, print("Moby-Dick", 30f))
        assertEquals("Dune - Der Wüsten-\nplanet" to 9.5f, print("Dune - Der Wüstenplanet", 36f, largest = 9.5f))
        // Japanese, Chinese and Thai write no spaces: a line ends where it is full, in letters as large as they can be, and there are no hyphens.
        for (title in listOf("ハリー・ポッターと賢者の石", "百年の孤独", "แฮร์รี่ พอตเตอร์กับศิลาอาถรรพ์")) {
            assertEquals(title to 12f, print(title, 60f))
            for (at in title.indices) assertTrue("$title $at", !partsAWord(title, at))
        }
        // A word in our letters among them is parted as ever, and only that.
        assertEquals("Middle-\nmarchの物語" to 9.5f, print("Middlemarchの物語", 34f, largest = 9.5f))
        assertTrue(partsAWord("Middlemarch", 3) && !partsAWord("Das Buch", 3) && !partsAWord("Das Buch", 4) && !partsAWord("Moby-Dick", 5))
        // Letters without a vowel are cut where they have to be, and still get their hyphen.
        assertEquals("Hmmmmmmm-\nmmmm" to 7f, print("Hmmmmmmmmmmm", 32f))
    }

    @Test fun aSmallCoverShowsTheFirstLetterOfItsTitle() {
        for ((title, sign) in listOf("Dune" to "D", "»Faust«" to "F", "'s Hertogenbosch" to "S", "💔 Herzschmerz" to "H", "  élan" to "É", "1984" to "1", "❤️‍🔥" to "❤️‍🔥", "!?" to "!", "" to "", " " to "", "百年" to "百")) {
            assertEquals(title, sign, initialOf(title))
        }
    }

    @Test fun aBookWithTheSmallestHashOfAllHasAColourAndAHeightToo() {
        val title = "polygenelubricants"
        assertEquals(Int.MIN_VALUE, title.hashCode())
        // The same as on the website, which counts in larger numbers anyway.
        assertEquals(BookColors[8], bookColor(title))
        assertEquals(146f + 3 * 6f, spineHeight(title, BookFormat.PAPERBACK))
        for (letter in 'a'..'z') assertTrue(bookColor("$letter") in BookColors)
    }

    @Test fun aWordIsPartedAsOneSpeaksIt() {
        fun parts(word: String) = (listOf(0) + syllables(word) + word.length).zipWithNext { from, to -> word.substring(from, to) }
        assertEquals(listOf("Midd", "le", "march"), parts("Middlemarch"))
        assertEquals(listOf("Ver", "wand", "lung"), parts("Verwandlung"))
        assertEquals(listOf("Men", "schen", "kind"), parts("Menschenkind"))
        assertEquals(listOf("Zau", "ber", "berg"), parts("Zauberberg"))
        assertEquals(listOf("Ulys", "ses"), parts("Ulysses"))
        // What is spoken together stays together.
        assertEquals(listOf("Wüs", "ten", "pla", "net"), parts("Wüstenplanet"))
    }
}
