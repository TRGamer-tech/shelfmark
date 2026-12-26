package ch.schmidtbit.shelfmark

import android.content.Intent
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.core.app.ApplicationProvider
import ch.schmidtbit.shelfmark.data.model.Quote
import ch.schmidtbit.shelfmark.ui.quotes.QuotesScreen
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The page of the quotes: cuttings on a desk (tools/render/reference/PAGES.md, "Quotes"). */
class QuotesPageTest : PaperPageTest() {
    private var went = ""

    private fun quotes(night: Boolean = false, letters: Float = 1f) {
        show(night, tab = 3, letters = letters) { QuotesScreen(onAdd = { went = "add" }, onEdit = { went = "edit $it" }, onSettings = { went = "settings" }, onOpenBook = { went = "book $it" }) }
        waitForTag("quotes")
        rest()
    }

    private fun kept() = appDoes { container.library.quotes.first() }

    @Test fun theQuotesByDay() { quotes(); shot("paper_quotes_day") }

    @Test fun theQuotesAtNight() { quotes(night = true); shot("paper_quotes_night") }

    @Test @Config(qualifiers = "+w320dp-h640dp") fun largeLettersOnANarrowPhone() { quotes(letters = 2f); shot("paper_quotes_large_day") }

    @Test fun withoutQuotesThePageSaysWhatGoesHere() {
        appDoes { container.library.quotes.first().forEach { container.library.deleteQuote(it.quote.id) } }
        quotes()
        waitForText("Noch keine Zitate.")
        shot("paper_quotes_none_day")
        // There is nothing to look for either.
        tap("tabQuotes")
        waitForTag("cardNewQuote")
        assertFalse(has("quoteSearch"))
    }

    @Test fun aCuttingIsTappedToEditAndItsMenuKnowsMore() {
        quotes()
        val first = kept().first()
        val said = wordsOf("quoteCard")
        assertTrue(said, first.quote.text in said)
        tap("quoteCard")
        assertEquals("edit ${first.quote.id}", went)
        tap("quoteMenu")
        waitForTag("quoteDelete")
        shot("paper_quote_menu_day")
        tap("quoteOpenBook")
        assertEquals("book ${first.quote.bookId}", went)
        tap("quoteMenu")
        tap("quoteEdit")
        assertEquals("edit ${first.quote.id}", went)
        tap("quoteMenu")
        tap("quoteShare")
        val chooser = shadowOf(ApplicationProvider.getApplicationContext<ShelfmarkApp>()).nextStartedActivity
        val sent = chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals("„${first.quote.text}“\n${first.bookAuthors}, ${first.bookTitle}", sent.getStringExtra(Intent.EXTRA_TEXT))
        tap("quoteMenu")
        tap("quoteDelete")
        waitForTag("confirmDeleteYes")
        tap("confirmDeleteYes")
        waitFor { kept().none { it.quote.id == first.quote.id } }
    }

    @Test fun theSearchIsOnTheCardAndSaidOnThePage() {
        appDoes { container.library.saveQuote(Quote(bookId = 2, text = "Die Furcht tötet das Bewusstsein.", note = "Vor der Prüfung", createdAt = moment(2026, 12, 6))) }
        quotes()
        val all = compose.onAllNodesWithTag("quoteCard").fetchSemanticsNodes().size
        assertFalse(has("quotesWanted"))
        tap("tabQuotes")
        shot("paper_quotes_card_day")
        // Every word counts, wherever it stands: here in the passage, beside it and in the name of its author.
        type("quoteSearch", "furcht prüfung herbert")
        waitFor { compose.onAllNodesWithTag("quoteCard").fetchSemanticsNodes().size == 1 }
        tap("tabQuotes")
        waitForTag("quotesWanted")
        assertEquals("furcht prüfung herbert | 1 Zitat", wordsOf("quotesWanted"))
        shot("paper_quotes_wanted_day")
        tap("quoteSearchClear")
        waitFor { !has("quotesWanted") }
        assertEquals(all, compose.onAllNodesWithTag("quoteCard").fetchSemanticsNodes().size)
        tap("tabQuotes")
        type("quoteSearch", "gibt es nicht")
        waitForTag("quotesWanted")
        assertTrue(says("Nichts gefunden"))
    }

    @Test fun theCardLeadsToANewQuoteAndToTheSettings() {
        quotes()
        tap("newQuote")
        assertEquals("add", went)
        went = ""
        tap("tabQuotes")
        tap("cardNewQuote")
        assertEquals("add", went)
        // The card went back into its box, and comes out again.
        assertFalse(has("cardNewQuote"))
        tap("tabQuotes")
        tap("cardSettings")
        assertEquals("settings", went)
    }
}
