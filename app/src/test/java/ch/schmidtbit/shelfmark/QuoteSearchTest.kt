package ch.schmidtbit.shelfmark

import ch.schmidtbit.shelfmark.data.model.Quote
import ch.schmidtbit.shelfmark.data.model.QuoteWithBook
import ch.schmidtbit.shelfmark.data.remote.oneSign
import ch.schmidtbit.shelfmark.ui.quotes.Sought
import ch.schmidtbit.shelfmark.ui.quotes.wordsOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a search among the quotes finds. Each quote is made ready for it once, which must not change what is found. */
class QuoteSearchTest {
    private fun quote(text: String, note: String = "", title: String = "", authors: String = "") = QuoteWithBook(Quote(bookId = 1, text = text, note = note), title, authors, "de")

    /** How it was done for every letter: each of the four texts by itself, every sign without regard to case. */
    private fun asBefore(item: QuoteWithBook, wanted: String): Boolean = wanted.split(' ').filter { it.isNotBlank() }.all { word ->
        listOf(item.quote.text, item.quote.note, item.bookTitle, item.bookAuthors).any { oneSign(it).contains(oneSign(word), ignoreCase = true) }
    }

    private val odd = listOf(
        quote("Die Stra\u00DFe f\u00FChrt ans MEER", "sp\u00E4ter lesen", "Momo", "Michael Ende"),
        quote("Die STRASSE fu\u0308hrt ans Meer", "", "MOMO", "Michael Ende, Anna Alt"),
        quote("\u1E9E gro\u00DF, \u0130stanbul, \u0131l\u0131k und I", "", "Stanbul", "Orhan Pamuk"),
        quote("\u039F\u0394\u039F\u03A3 \u03BF\u03B4\u03BF\u03C2 \u03A3\u03C3\u03C2", "", "\u039F\u0394\u039F\u03A3\u0391", "Giorgos"),
        quote("ends with one", "note begins", "title", "author"),
        quote("\uD83D\uDE00 a smile \uFB01n \u01C5 \u01C6", "Caf\u00E9 cafe\u0301 CAFE\u0301", "", ""),
        quote(""),
    )

    @Test fun theSameQuotesAreFoundAsWhenEveryTextWasLookedThroughForEachLetter() {
        val asked = listOf(
            "", " ", "meer", "MEER momo", "stra\u00DFe", "STRASSE", "strasse", "F\u00DCHRT", "fu\u0308hrt", "ende anna", "\u1E9E", "\u00DF", "i", "I", "\u0130", "\u0131", "istanbul", "\u0130STANBUL",
            "\u03BF\u03B4\u03BF\u03C3", "\u039F\u0394\u039F\u03A3", "\u03C2", "\u03C3\u03C2", "one note", "onenote", "one\nnote", "begins title", "caf\u00E9", "CAFE\u0301", "cafe", "\uD83D\uDE00", "\uDE00", "\uFB01", "fi", "\u01C4", "\u01C6", "author  title", "zzz",
        )
        val ready = odd.map(::Sought)
        var found = 0
        for (wanted in asked) odd.forEachIndexed { i, item ->
            val now = ready[i].has(wordsOf(wanted))
            assertEquals("\"$wanted\" in quote $i", asBefore(item, wanted), now)
            if (now) found++
        }
        assertTrue("$found found, so the questions say something", found in 40..200)
    }
}
