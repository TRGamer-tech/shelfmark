package ch.schmidtbit.shelfmark

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import ch.schmidtbit.shelfmark.data.repo.TimerState
import ch.schmidtbit.shelfmark.ui.detail.TimerScreen
import ch.schmidtbit.shelfmark.ui.quotes.LinePicker
import ch.schmidtbit.shelfmark.ui.quotes.QuoteEditScreen
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pages without a picture of their own that belong to a book: the timer and the form for a quote (tools/render/reference/PAGES.md, section 7). */
class FormsPageTest : PaperPageTest() {
    private var went = ""

    // ---- the timer ----

    private fun timer(title: String, night: Boolean = false, letters: Float = 1f) {
        val id = book(title).id
        show(night, letters = letters) { TimerScreen(id, onBack = { went = "back" }) }
        waitForTag("timerClock")
        rest()
    }

    private fun hasRun(title: String, seconds: Long) {
        val id = book(title).id
        appDoes { container.settings.setTimer(TimerState(id, runningSince = null, accumulatedSeconds = seconds, startedAt = moment(2026, 12, 26), startPage = 301)) }
    }

    @Test fun theTimerByDay() { hasRun("Dune", 1487); timer("Dune"); waitForText("00:24:47"); shot("paper_timer_day") }

    @Test fun theTimerAtNight() { hasRun("Dune", 1487); timer("Dune", night = true); waitForText("00:24:47"); shot("paper_timer_night") }

    @Test fun theTimerInLargeLetters() { hasRun("Dune", 45296); timer("Dune", letters = 2f); waitForText("12:34:56"); shot("paper_timer_large_day") }

    @Test fun aTimerIsStartedStoppedAndThrownAway() {
        timer("Dune")
        waitForText("00:00:00")
        compose.onNodeWithTag("timerStop").assertIsNotEnabled()
        waitForText("Start")
        tap("timerToggle")
        waitForText("Pause")
        assertTrue(appDoes { container.settings.settings.first().timer }!!.running)
        tap("timerToggle")
        waitForText("Start")
        compose.onNodeWithTag("timerDiscard").assertIsEnabled()
        tap("timerDiscard")
        waitFor { appDoes { container.settings.settings.first().timer } == null }
    }

    @Test fun whatWasTimedIsWrittenDownWithItsMinutes() {
        hasRun("Dune", 1487)
        timer("Dune")
        waitForText("00:24:47")
        tap("timerStop")
        waitForTag("sessionMinutes")
        assertTrue(wordsOf("sessionMinutes"), "25" in compose.onNodeWithTag("sessionMinutes").fetchSemanticsNode().config.toString())
        shot("paper_session_day")
    }

    @Test fun theTimeOfAnotherBookIsNotDroppedWithoutAsking() {
        hasRun("Dune", 1487)
        timer("Emma")
        waitForText("00:00:00")
        tap("timerToggle")
        waitForText("Neuen Timer starten?")
        shot("paper_timer_other_day")
        tap("confirmDeleteNo")
        assertEquals(1487L, appDoes { container.settings.settings.first().timer }!!.accumulatedSeconds)
        tap("timerToggle")
        tap("confirmDeleteYes")
        waitFor { appDoes { container.settings.settings.first().timer }?.bookId == book("Emma").id }
    }

    // ---- a quote ----

    private fun form(quote: Long = 0, night: Boolean = false, letters: Float = 1f) {
        val dune = book("Dune").id
        show(night, letters = letters) { QuoteEditScreen(quote, if (quote == 0L) dune else 0, onBack = { went = "back" }) }
        waitForTag("quoteText")
        rest()
    }

    private fun firstQuote() = appDoes { container.library.quotes.first() }.first().quote

    @Test fun theFormOfAQuoteByDay() { form(firstQuote().id); waitForTag("deleteQuote"); shot("paper_quote_form_day") }

    @Test fun theFormOfAQuoteAtNight() { form(firstQuote().id, night = true); waitForTag("deleteQuote"); shot("paper_quote_form_night") }

    @Test fun theFormInLargeLetters() { form(firstQuote().id, letters = 2f); shot("paper_quote_form_large_day") }

    @Test fun aNewQuoteNeedsItsTextAndKeepsItsPage() {
        form()
        waitForText("Dune")
        compose.onNodeWithTag("saveQuote").assertIsNotEnabled()
        type("quoteText", "Wer das Gewürz beherrscht, beherrscht das Universum.")
        type("quotePage", "212")
        type("quoteNote", "Merken")
        tap("saveQuote")
        assertEquals("back", went)
        waitFor { appDoes { container.library.quotes.first() }.any { it.quote.page == 212 } }
        val kept = appDoes { container.library.quotes.first() }.first { it.quote.page == 212 }
        assertEquals("Merken", kept.quote.note)
        assertEquals("Dune", kept.bookTitle)
    }

    @Test fun aBookIsPickedFromAList() {
        form()
        tap("pickBook")
        val emma = book("Emma").id
        type("pickBookSearch", "emma")
        waitForTag("pick_book_$emma")
        shot("paper_pick_book_day")
        tap("pick_book_$emma")
        waitFor { "Emma" in wordsOf("pickBook") }
    }

    @Test fun whatWasWrittenIsNotLostByAccidentAndAQuoteIsNotDeletedByOne() {
        val quote = firstQuote()
        form(quote.id)
        waitForTag("deleteQuote")
        scrollIntoView("deleteQuote")
        tap("deleteQuote")
        waitForTag("confirmDeleteNo")
        tap("confirmDeleteNo")
        assertNotNull(appDoes { container.library.getQuote(quote.id) })
        type("quoteNote", "Noch ein Wort")
        scrollIntoView("deleteQuote")
        tap("deleteQuote")
        tap("confirmDeleteYes")
        waitFor { appDoes { container.library.getQuote(quote.id) } == null }
        assertNull(appDoes { container.library.getQuote(quote.id) })
    }

    @Test fun theLinesOfAPageAreTicked() {
        var chosen = ""
        show { LinePicker(listOf("Ich darf mich nicht fürchten.", "Die Furcht tötet das Bewusst-", "sein. Die Furcht ist der kleine Tod."), onDismiss = { }) { chosen = it } }
        waitForTag("ocrLines")
        compose.onNodeWithTag("useLines").assertIsNotEnabled()
        tapText("Die Furcht tötet das Bewusst-")
        tapText("sein. Die Furcht ist der kleine Tod.")
        shot("paper_pick_lines_day")
        tap("useLines")
        assertEquals("Die Furcht tötet das Bewusstsein. Die Furcht ist der kleine Tod.", chosen)
    }
}
