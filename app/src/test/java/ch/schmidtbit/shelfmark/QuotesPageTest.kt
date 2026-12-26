package ch.schmidtbit.shelfmark

import ch.schmidtbit.shelfmark.ui.quotes.QuotesScreen
import org.junit.Test

/** The page of the quotes: cuttings on a desk (tools/render/reference/PAGES.md, "Quotes"). */
class QuotesPageTest : PaperPageTest() {
    private var opened: Long? = null

    private fun quotes(night: Boolean = false) {
        show(night, tab = 3) { QuotesScreen(onAdd = { opened = 0 }, onEdit = { opened = it }) }
        waitForTag("quoteCard")
    }

    @Test fun theQuotesByDay() { quotes(); shot("paper_quotes_day") }

    @Test fun theQuotesAtNight() { quotes(night = true); shot("paper_quotes_night") }
}
