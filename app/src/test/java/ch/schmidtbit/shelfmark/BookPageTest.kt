package ch.schmidtbit.shelfmark

import ch.schmidtbit.shelfmark.data.model.Quote
import ch.schmidtbit.shelfmark.ui.detail.BookScreen
import org.junit.Test

/** The page of a book: the book itself, open on the desk (tools/render/reference/PAGES.md, "Book"). */
class BookPageTest : PaperPageTest() {
    private var went = ""

    private fun open(title: String, night: Boolean = false, tab: String? = null) {
        val id = book(title).id
        show(night) { BookScreen(id, onBack = { went = "back" }, onEdit = { went = "edit" }, onAddQuote = { went = "add quote" }, onEditQuote = { went = "quote $it" }, onTimer = { went = "timer" }) }
        waitForTag("bookOverview")
        rest()
        if (tab != null) tap(tab)
    }

    @Test fun theBookByDay() {
        open("Dune")
        shot("paper_book_day")
        scrollBy("bookOverview", 560f)
        shot("paper_book_day_2")
        scrollBy("bookOverview", 560f)
        shot("paper_book_day_3")
    }

    @Test fun theBookAtNight() { open("Dune", night = true); shot("paper_book_night") }

    @Test fun howItWasReadByDay() { open("Dune", tab = "bookTabReading"); shot("paper_book_reading_day") }

    @Test fun thePassagesByDay() {
        appDoes {
            container.library.saveQuote(Quote(bookId = 2, text = "Ich darf mich nicht fürchten. Die Furcht tötet das Bewusstsein.", page = 17, note = "Vor der Prüfung nochmals lesen", createdAt = moment(2026, 12, 6)))
            container.library.saveQuote(Quote(bookId = 2, text = "Das Geheimnis des Lebens ist kein Problem, das man lösen müsste, sondern eine Wirklichkeit, die man erfahren muss.", page = 58, createdAt = moment(2026, 12, 8)))
        }
        open("Dune", tab = "bookTabQuotes")
        shot("paper_book_quotes_day")
    }

    @Test fun theNotesByDay() { open("Dune", tab = "bookTabNotes"); shot("paper_book_notes_day") }
}
