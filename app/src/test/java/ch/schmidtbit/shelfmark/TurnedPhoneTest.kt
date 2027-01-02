package ch.schmidtbit.shelfmark

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import androidx.test.core.app.ActivityScenario
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.repo.CustomTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The phone is turned, or it gets dark and the colours change: Android makes the page anew. What was typed and what was open is still there.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w360dp-h780dp-480dpi")
class TurnedPhoneTest : PageScreenTest() {
    private var dune = 0L

    private fun begin(before: suspend () -> Unit = {}) {
        appDoes {
            container.settings.setMotion(false)
            dune = container.library.addBook(Book(title = "Dune", authors = "Frank Herbert", pageCount = 600, currentPage = 100, status = ReadingStatus.READING))
            before()
            container.settings.setOnboarded()
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor { has("addBook") }
        lit()
    }

    private fun openTheBook() {
        val dune = compose.onAllNodes(hasContentDescription("Dune") and hasClickAction())
        waitFor { dune.fetchSemanticsNodes().isNotEmpty() }
        dune.onFirst().performSemanticsAction(SemanticsActions.OnClick)
        waitFor { has("bookOverview") }
        turn(12)
    }

    /** Types into a field of a dialog, which is laid out again only when somebody asks for it. */
    private fun write(tag: String, text: String) {
        waitFor { compose.layOutDialog(); has(tag) }
        compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString(text)) }
        turn(4)
        compose.layOutDialog()
    }

    private fun typed(tag: String): String {
        waitFor { compose.layOutDialog(); has(tag) }
        return node(tag).config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()
    }

    private fun turnThePhone() {
        scenario!!.recreate()
        turn(20)
        compose.layOutDialog()
    }

    private fun press(tag: String) = compose.onAllNodesWithTag(tag).onFirst().performSemanticsAction(SemanticsActions.OnClick).also { turn(12); compose.layOutDialog() }

    @Test fun aNoteHalfWritten() {
        begin()
        openTheBook()
        tap("bookTabNotes")
        tap("addNote")
        write("noteTitle", "Fremen")
        write("noteText", "Wer ist Duncan?")
        turnThePhone()
        assertEquals("Fremen", typed("noteTitle"))
        assertEquals("Wer ist Duncan?", typed("noteText"))
        press("noteSave")
        waitFor { appDoes { container.database.notes().all() }.any { it.text == "Wer ist Duncan?" && it.bookId == dune } }
        waitFor { !has("noteText") }
        // And one that is changed is that one, not a second.
        press("bookNote")
        write("noteText", "Wer ist Duncan Idaho?")
        turnThePhone()
        assertEquals("Wer ist Duncan Idaho?", typed("noteText"))
        press("noteSave")
        waitFor { appDoes { container.database.notes().all() }.map { it.text } == listOf("Wer ist Duncan Idaho?") }
    }

    @Test fun aNoteHalfWrittenWhenAnotherPageComesInFront() {
        begin()
        openTheBook()
        tap("bookTabNotes")
        tap("addNote")
        write("noteText", "Wer ist Duncan?")
        // A passage is shared from the reader for e-books, and becomes a quote.
        scenario!!.onActivity { it.deliver(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Die Furcht tötet das Bewusstsein.")) }
        waitFor { has("quoteText") }
        back()
        waitFor { compose.layOutDialog(); has("discardYes") }
        press("discardYes")
        assertEquals("Wer ist Duncan?", typed("noteText"))
    }

    @Test fun aPurchaseHalfWritten() {
        begin()
        openTheBook()
        compose.onNodeWithTag("bookOverview").performSemanticsAction(SemanticsActions.ScrollToIndex) { it(8) }
        waitFor { has("addPurchase") }
        press("addPurchase")
        write("purchasePrice", "14,90")
        write("purchaseStore", "Orell Füssli")
        turnThePhone()
        assertEquals("14,90", typed("purchasePrice"))
        assertEquals("Orell Füssli", typed("purchaseStore"))
        press("purchaseSave")
        waitFor { appDoes { container.database.purchases().all() }.any { it.price == 14.9 && it.store == "Orell Füssli" } }
    }

    @Test fun aSessionHalfWritten() {
        begin()
        openTheBook()
        press("logSession")
        write("sessionTo", "140")
        turnThePhone()
        assertEquals("140", typed("sessionTo"))
        assertEquals("100", typed("sessionFrom"))
    }

    @Test fun theNameOfAList() {
        begin { container.library.createShelf("Ferien") }
        val list = appDoes { container.database.shelves().all() }.single()
        tap("tabLists")
        waitFor { has("listMenu_${list.id}") }
        press("listMenu_${list.id}")
        waitFor { compose.onAllNodesWithText("Umbenennen").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText("Umbenennen").onFirst().performSemanticsAction(SemanticsActions.OnClick)
        write("nameField", "Ferien am Meer")
        turnThePhone()
        assertEquals("Ferien am Meer", typed("nameField"))
    }

    @Test fun aThemeOfOnesOwn() {
        val own = CustomTheme("t1", "Abend", 0xFF101010.toInt(), 0xFF202020.toInt(), 0xFFE5873F.toInt(), 0xFFF0EAE4.toInt())
        begin { container.settings.saveCustomTheme(own) }
        pullCard()
        press("openSettings")
        waitFor { has("newTheme") }
        // The way to change one is there while it is the one that is chosen.
        assertFalse(has("editTheme"))
        appDoes { container.settings.setTheme(own.key) }
        waitFor { has("editTheme") }
        press("editTheme")
        write("themeName", "Abendrot")
        press("colourAccent")
        write("colourHex", "#AA3322")
        // Each slider says what it is for.
        assertEquals(listOf("Farbton"), node("sliderHue").config.getOrNull(SemanticsProperties.ContentDescription))
        turnThePhone()
        assertEquals("#AA3322", typed("colourHex"))
        press("colourOk")
        assertEquals("Abendrot", typed("themeName"))
        press("themeSave")
        waitFor { appDoes { container.settings.current() }.customThemes == listOf(own.copy(name = "Abendrot", accent = 0xFFAA3322.toInt())) }
    }

    @Test fun theLineThatIsWrittenOnStaysAboveTheKeyboard() {
        begin()
        openTheBook()
        bars(gestures = 24)
        assertTrue("${bounds("review")}", bounds("review").bottom > (780 - 300) * px)
        compose.onNodeWithTag("review").performSemanticsAction(SemanticsActions.RequestFocus)
        turn(4)
        bars(gestures = 24, keyboard = 300)
        turn(20)
        assertTrue("${bounds("review")}", bounds("review").bottom <= (780 - 300) * px + 1f)
        // And with the keyboard gone the page is as long as the screen again.
        bars(gestures = 24)
        turn(12)
        assertEquals(780 * px, bounds("bookOverview").bottom, 1f)
    }

    @Test fun whereTheReaderWasOnThePage() {
        begin { repeat(30) { container.library.saveQuote(ch.schmidtbit.shelfmark.data.model.Quote(bookId = dune, text = "Satz ${it + 1}.", createdAt = it + 1L)) } }
        openTheBook()
        tap("bookTabQuotes")
        compose.onNodeWithTag("bookPage").performSemanticsAction(SemanticsActions.ScrollToIndex) { it(20) }
        turn(12)
        val there = bounds("bookQuote")
        val words = compose.onAllNodesWithTag("bookQuote").onFirst().fetchSemanticsNode().config.toString()
        turnThePhone()
        waitFor { has("bookQuote") }
        assertEquals(there, bounds("bookQuote"))
        assertEquals(words.substringAfter("Satz").take(6), compose.onAllNodesWithTag("bookQuote").onFirst().fetchSemanticsNode().config.toString().substringAfter("Satz").take(6))
    }
}
