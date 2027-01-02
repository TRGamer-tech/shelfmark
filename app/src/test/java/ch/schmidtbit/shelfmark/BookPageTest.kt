package ch.schmidtbit.shelfmark

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.BookFormat
import ch.schmidtbit.shelfmark.data.model.Ownership
import ch.schmidtbit.shelfmark.data.model.Quote
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.ui.detail.BookScreen
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** The page of a book: the book itself, open on the desk (tools/render/reference/PAGES.md, "Book"). */
class BookPageTest : PaperPageTest() {
    private var went = ""

    private fun open(id: Long, night: Boolean = false, letters: Float = 1f, tab: String? = null) {
        show(night, letters = letters) { BookScreen(id, onBack = { went = "back" }, onEdit = { went = "edit" }, onAddQuote = { went = "add quote" }, onEditQuote = { went = "quote $it" }, onTimer = { went = "timer" }) }
        waitForTag("bookOverview")
        rest()
        if (tab != null) tap(tab)
    }

    private fun open(title: String, night: Boolean = false, letters: Float = 1f, tab: String? = null) = open(book(title).id, night, letters, tab)

    private fun passages() = appDoes {
        container.library.saveQuote(Quote(bookId = 2, text = "Ich darf mich nicht fürchten. Die Furcht tötet das Bewusstsein.", page = 17, note = "Vor der Prüfung nochmals lesen", createdAt = moment(2026, 12, 6)))
        container.library.saveQuote(Quote(bookId = 2, text = "Das Geheimnis des Lebens ist kein Problem, das man lösen müsste, sondern eine Wirklichkeit, die man erfahren muss.", page = 58, createdAt = moment(2026, 12, 8)))
    }

    // ---- as in the pictures ----

    @Test fun theBookByDay() {
        open("Dune")
        shot("paper_book_day")
        scrollBy("bookOverview", 560f)
        shot("paper_book_day_2")
        scrollBy("bookOverview", 560f)
        shot("paper_book_day_3")
    }

    @Test fun theBookAtNight() {
        open("Dune", night = true)
        shot("paper_book_night")
        scrollBy("bookOverview", 560f)
        shot("paper_book_night_2")
    }

    @Test fun howItWasReadByDay() { open("Dune", tab = "bookTabReading"); shot("paper_book_reading_day") }
    @Test fun howItWasReadAtNight() { open("Dune", night = true, tab = "bookTabReading"); shot("paper_book_reading_night") }
    @Test fun thePassagesByDay() { passages(); open("Dune", tab = "bookTabQuotes"); shot("paper_book_quotes_day") }
    @Test fun thePassagesAtNight() { passages(); open("Dune", night = true, tab = "bookTabQuotes"); shot("paper_book_quotes_night") }
    @Test fun theNotesByDay() { open("Dune", tab = "bookTabNotes"); shot("paper_book_notes_day") }
    @Test fun theNotesAtNight() { open("Dune", night = true, tab = "bookTabNotes"); shot("paper_book_notes_night") }

    // ---- nothing is cut off ----

    private fun longBook(): Long = appDoes {
        container.library.addBook(
            Book(
                title = "Der Hundertjährige, der aus dem Fenster stieg und verschwand", subtitle = "Roman aus dem Schwedischen", authors = "Jonas Jonasson, Wibke Kuhn", publisher = "Carl's Books", publishedYear = "2011",
                pageCount = 412, format = BookFormat.PAPERBACK, status = ReadingStatus.READING, currentPage = 399, rating = 3.5f, startedOn = today - 40, language = "de",
            ),
        )
    }

    @Test @Config(qualifiers = "+w320dp-h640dp") fun aLongTitleOnANarrowPhone() { open(longBook()); shot("paper_book_narrow_day") }

    @Test fun aBookInLettersTwiceAsLarge() {
        open(longBook(), letters = 2f)
        shot("paper_book_large_day")
        scrollBy("bookOverview", 640f)
        shot("paper_book_large_day_2")
        scrollBy("bookOverview", 1500f)
        shot("paper_book_large_day_3")
    }

    @Test fun sittingsInLettersTwiceAsLarge() { open("Dune", letters = 2f, tab = "bookTabReading"); shot("paper_book_reading_large_day") }

    @Test @Config(qualifiers = "+w320dp-h640dp") fun sittingsOnANarrowPhone() { open("Dune", tab = "bookTabReading"); shot("paper_book_reading_narrow_day") }

    // ---- tabs ----

    @Test fun theTabsSayWhatIsBehindThemAndHowMuch() {
        open("Dune")
        val tabs = listOf("bookTabOverview", "bookTabReading", "bookTabQuotes", "bookTabNotes")
        assertEquals(listOf("Übersicht", "Lesen", "Zitate", "Notizen | 2"), tabs.map(::wordsOf))
        tabs.forEach { assertEquals(Role.Tab, node(it).config.getOrNull(SemanticsProperties.Role)) }
        assertEquals(listOf(true, false, false, false), tabs.map { node(it).config[SemanticsProperties.Selected] })
        tap("bookTabNotes")
        assertEquals(listOf(false, false, false, true), tabs.map { node(it).config[SemanticsProperties.Selected] })
        // On the pages behind the first one stands which book it is.
        assertTrue(says("Dune · Frank Herbert"))
        assertFalse(has("bookOverview"))
    }

    @Test fun eachPageHasWhatItIsThereForAtItsLowerRight() {
        open("Dune")
        assertFalse(has("addQuote"))
        tap("bookTabQuotes")
        waitForText("Noch keine Zitate aus diesem Buch.")
        tap("addQuote")
        assertEquals("add quote", went)
        tap("bookTabReading")
        assertFalse(has("addQuote"))
        tap("openTimer")
        assertEquals("timer", went)
        tap("logSession")
        waitForTag("sessionTo")
    }

    // ---- the first page ----

    @Test fun aBlurbThatIsCutSaysSoHoweverLongItIs() {
        // Not quite 260 letters: more than six lines on a phone, and few enough that counting them never noticed.
        val text = "Auf dem Wüstenplaneten Arrakis wächst das Gewürz, ohne das niemand zwischen den Sternen reisen kann. Paul Atreides folgt seinem Vater dorthin, " +
            "verliert in einer Nacht alles, was er hatte, und findet bei den Fremen ein Volk, das schon lange auf jemanden wartet."
        val cut = appDoes { container.library.addBook(Book(title = "Der Wüstenplanet", authors = "Frank Herbert", description = text, language = "de")) }
        val short = appDoes { container.library.addBook(Book(title = "Heidi", authors = "Johanna Spyri", description = "Ein Kind kommt auf die Alp.", language = "de")) }
        var id by mutableLongStateOf(cut)
        show { key(id) { BookScreen(id, onBack = {}, onEdit = {}, onAddQuote = {}, onEditQuote = {}, onTimer = {}) } }
        waitForTag("bookOverview")
        rest()
        scrollTo("bookOverview", "blurb")
        tap("blurbMore")
        assertFalse(has("blurbMore"))
        id = short
        waitForText("Johanna Spyri")
        rest()
        scrollTo("bookOverview", "blurb")
        assertTrue(says("Ein Kind kommt auf die Alp."))
        assertFalse(has("blurbMore"))
    }

    @Test fun aTapOnTheBarOfPagesWritesDownASession() {
        open("Dune")
        tap("logSession")
        waitForTag("sessionTo")
        shot("paper_log_session_day")
        compose.onNodeWithTag("sessionSave").assertIsNotEnabled()
        type("sessionTo", "340")
        type("sessionMinutes", "45")
        compose.onNodeWithTag("sessionSave").assertIsEnabled()
        tap("sessionSave")
        waitFor { book("Dune").currentPage == 340 }
        waitForText("Seite 340 von 896")
    }

    @Test fun starsAndChilliesFollowAFinger() {
        open("Dune")
        val star = 30f * 3f
        // From the second star to the middle of the fourth: until the finger lets go nothing is kept.
        compose.onNodeWithTag("ratingBar").performTouchInput { down(Offset(star * 1.2f, 40f)); moveBy(Offset(star * 1.2f, 0f)); moveTo(Offset(star * 3.3f, 40f)) }
        rest()
        assertEquals(4f, book("Dune").rating)
        assertEquals(3.5f, node("ratingBar").config[SemanticsProperties.ProgressBarRangeInfo].current)
        compose.onNodeWithTag("ratingBar").performTouchInput { up() }
        waitFor { book("Dune").rating == 3.5f }
        // Beyond the last one there is no more than five.
        compose.onNodeWithTag("spiceBar").performTouchInput { down(Offset(20f, 20f)); moveBy(Offset(120f, 0f)); moveTo(Offset(900f, 20f)); up() }
        waitFor { book("Dune").spice == 5 }
    }

    @Test fun theDaysAreStampsAndSaidAsDays() {
        open("Dune")
        scrollTo("bookOverview", "startedOn")
        assertEquals("Begonnen | 05.12.2026", wordsOf("startedOn"))
        // While a book is being read there is no end to speak of, also not that of the time before, and later there is.
        assertFalse(has("finishedOn"))
        appDoes { container.library.modify(2) { it.copy(readCount = 1, finishedOn = today - 400, startedOn = today - 3) } }
        waitFor { wordsOf("startedOn") == "Begonnen | 23.12.2026" }
        assertFalse(has("finishedOn"))
        appDoes { container.library.modify(2) { it.copy(status = ReadingStatus.READ, finishedOn = today) } }
        waitFor { has("finishedOn") }
        assertEquals("Beendet | 26.12.2026", wordsOf("finishedOn"))
        tap("startedOn")
        shot("paper_day_picker_day")
    }

    @Test fun theStampCarriesTheNameOfTheReaderAndIsNotThereWithoutOne() {
        open("Dune")
        waitForTag("exLibris")
        appDoes { container.settings.setProfileName("Annamarie-Charlotte von Hohenlohe") }
        rest()
        shot("paper_ex_libris_long_day")
        appDoes { container.settings.setProfileName("") }
        waitFor { !has("exLibris") }
    }

    @Test fun whereACoverShowsIsTickedForEachShelf() {
        open("Dune")
        scrollTo("bookOverview", "faceOut")
        val lists = appDoes { container.library.linksOf(2).first() }
        assertEquals(ToggleableState.On, node("faceOut").config[SemanticsProperties.ToggleableState])
        lists.forEach { assertTrue(has("faceOutOn_${it.shelfId}")) }
        tap("faceOut")
        waitFor { node("faceOut").config[SemanticsProperties.ToggleableState] == ToggleableState.Off }
        val first = lists.first { it.faceOut != true }.shelfId
        tap("faceOutOn_$first")
        waitFor { appDoes { container.library.linksOf(2).first() }.first { it.shelfId == first }.faceOut == true }
    }

    @Test fun aBookThatIsLentSaysSoWithItsLoan() {
        signIn()
        val babel = book("Babel").id
        appDoes {
            container.library.modify(babel) { it.copy(ownership = Ownership.OWNED, lentTo = "Anna", lentSince = today - 23, loanId = "babel") }
            container.database.social().upsertLoans(listOf(loan("babel", "Babel", "R. F. Kuang", lender = true, anna, "Anna", due = LocalDate.of(2027, 1, 14)).copy(bookId = babel)))
        }
        open(babel)
        assertTrue(wordsOf("bookAway"), wordsOf("bookAway").startsWith("Verliehen an Anna"))
        shot("paper_book_lent_day")
        scrollTo("bookOverview", "bookLoan")
        waitForText("Verliehen an Anna seit 03.12.2026.")
        assertTrue(has("loan_close") && has("loan_set_due"))
        // What is looked after by the loan is not looked after by hand as well.
        assertFalse(has("gotItBack") || has("lendable"))
        shot("paper_book_loan_day")
    }

    @Test fun aBookIsOnlyDeletedAfterAQuestionAndNotWhileItIsLent() {
        signIn()
        val babel = book("Babel").id
        open(babel)
        tap("bookMenu")
        tap("bookMenuDelete")
        waitForTag("deleteBook")
        shot("paper_delete_book_day")
        appDoes { container.database.social().upsertLoans(listOf(loan("babel", "Babel", "R. F. Kuang", lender = true, anna, "Anna", due = null).copy(bookId = babel))) }
        waitForTag("deleteRefused")
        assertFalse(has("deleteBookYes"))
    }

    @Test fun aBookThatIsGoneLeavesTheWayBack() {
        show { BookScreen(4711, onBack = { went = "back" }, onEdit = { }, onAddQuote = { }, onEditQuote = { }, onTimer = { }) }
        rest()
        assertFalse(has("bookOverview"))
        // It goes back by itself: nobody is left standing at an empty desk.
        assertEquals("back", went)
    }

    @Test fun aBookThatIsDeletedElsewhereWhileItLiesOpenLeadsBack() {
        open("Emma")
        assertEquals("", went)
        val emma = book("Emma").id
        appDoes { container.library.deleteBook(emma) }
        waitFor { went == "back" }
    }

    @Test fun theShareThatIsReadIsNotRoundedDownTwice() {
        val id = appDoes { container.library.addBook(Book(title = "Heidi", authors = "Johanna Spyri", pageCount = 100, currentPage = 53, status = ReadingStatus.READING)) }
        open(id)
        waitForText("53 %")
    }

    @Test @Config(qualifiers = "+w1280dp-h800dp") fun onATabletTheTabsStandOverTheText() {
        open("Dune")
        val tabs = listOf("bookTabOverview", "bookTabNotes").map { node(it).boundsInRoot }
        val text = node("status_READING").boundsInRoot
        shot("paper_book_tablet_day")
        assertTrue("$tabs", (tabs.last().right - tabs.first().left) / 3f < 580f)
        assertTrue("$tabs $text", text.left > tabs.first().left - 30f * 3f)
    }

    // ---- notes and purchases ----

    @Test fun aNoteIsWrittenOnASlipOfPaper() {
        open("Dune", tab = "bookTabNotes")
        tap("addNote")
        waitForTag("noteText")
        compose.onNodeWithTag("noteSave").assertIsNotEnabled()
        type("noteTitle", "Fremen")
        type("noteText", "Leben in der Wüste, haben blaue Augen vom Gewürz.")
        shot("paper_note_day")
        tap("noteSave")
        waitForText("Leben in der Wüste, haben blaue Augen vom Gewürz.")
        assertEquals("Notizen | 3", wordsOf("bookTabNotes"))
    }

    @Test fun aPurchaseIsAFormOfRuledLines() {
        open("Dune")
        scrollTo("bookOverview", "addPurchase")
        tap("addPurchase")
        waitForTag("purchasePrice")
        type("purchasePrice", "19.90")
        shot("paper_purchase_day")
        tap("purchaseSave")
        waitFor { appDoes { container.library.purchasesOf(2).first() }.any { it.price == 19.9 } }
        // A second sign that sets cents apart is refused, and with the thousands set apart it is the number the reader means.
        fun paid(vararg keys: String): Double {
            tap("addPurchase")
            waitForTag("purchasePrice")
            keys.forEach { type("purchasePrice", it) }
            val before = appDoes { container.library.purchasesOf(2).first() }.map { it.id }
            tap("purchaseSave")
            waitFor { appDoes { container.library.purchasesOf(2).first() }.size == before.size + 1 }
            return appDoes { container.library.purchasesOf(2).first() }.single { it.id !in before }.price
        }
        assertEquals(12.9, paid("12,", ",", "90"), 0.0)
        assertEquals(1299.0, paid("1.299", ",00"), 0.0)
        // Out of the mail of a shop it comes with its currency.
        assertEquals(14.9, paid("14.90 CHF"), 0.0)
    }

    @Test fun aSessionIsOnlyDeletedAfterAQuestion() {
        open("Dune", tab = "bookTabReading")
        val before = appDoes { container.library.sessionsOf(2).first() }.size
        tap("deleteSession")
        waitForTag("confirmDeleteNo")
        shot("paper_delete_session_day")
        tap("confirmDeleteNo")
        assertEquals(before, appDoes { container.library.sessionsOf(2).first() }.size)
        tap("deleteSession")
        tap("confirmDeleteYes")
        waitFor { appDoes { container.library.sessionsOf(2).first() }.size == before - 1 }
    }
}
