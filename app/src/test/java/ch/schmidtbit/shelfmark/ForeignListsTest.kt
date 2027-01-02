package ch.schmidtbit.shelfmark

import ch.schmidtbit.shelfmark.data.importer.Csv
import ch.schmidtbit.shelfmark.data.importer.CsvImporter
import ch.schmidtbit.shelfmark.data.importer.decodeText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.charset.Charset
import java.time.LocalDate
import java.time.ZoneOffset

/** How a list from another app is read, letter by letter, and which of its books are the same ones. The website reads it the same way. */
class ForeignListsTest {
    private fun day(text: String) = LocalDate.parse(text).toEpochDay()
    private fun parse(csv: String) = CsvImporter.parse(csv, ZoneOffset.UTC)!!

    // ---- letters ----

    @Test fun umlautsArriveHoweverTheFileWasSaved() {
        val list = "Titel;Autor;Verlag\nAnsichten eines Clowns;Heinrich Böll;Köln\nCafé «Mühle»;Zoë;12 €"
        val windows = Charset.forName("windows-1252")
        assertEquals(list, decodeText(list.toByteArray()))
        assertEquals(list, decodeText(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + list.toByteArray()))
        assertEquals(list, decodeText(list.toByteArray(windows)))
        // What a spreadsheet calls "Unicode text", and the same from a computer that writes the large half first.
        assertEquals(list, decodeText(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + list.toByteArray(Charsets.UTF_16LE)))
        assertEquals(list, decodeText(byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + list.toByteArray(Charsets.UTF_16BE)))
        assertEquals("", decodeText(ByteArray(0)))
    }

    // ---- quotation marks ----

    @Test fun aQuotationMarkInTheMiddleOfAFieldIsALetter() {
        val rows = Csv.parse("title,author,status\nDas 12\" Buch,Autor A,read\nMomo,Michael Ende,read\nEmma,Jane Austen,read")
        assertEquals(listOf("title", "Das 12\" Buch", "Momo", "Emma"), rows.map { it.first() })
        // Tables with tabs hardly ever quote.
        assertEquals(3, Csv.parse("title\treview\nDune\tWas für ein \"Buch\nMomo\tJa").size)
        // At the beginning it opens a field, also after a blank, and there everything is as it was.
        assertEquals(listOf("a", "b, c", "say \"hi\"", "x\ny"), Csv.parse("a, \"b, c\",\"say \"\"hi\"\"\",\"x\ny\"").single().map { it.trim() })
        // What follows a field that was closed belongs to it.
        assertEquals(listOf(listOf("Das Parfum\" und ich\"", "Süskind"), listOf("Momo", "Ende")), Csv.parse("\"Das \"Parfum\" und ich\",Süskind\nMomo,Ende"))
        // As Goodreads wraps its numbers, with and without quotes around them.
        val goodreads = parse("Title,Author,ISBN,ISBN13,Exclusive Shelf\nDune,Frank Herbert,=\"0441172717\",=\"9780441172719\",read\nMomo,Michael Ende,=\"\",\"=\"\"9783522202558\"\"\",to-read")
        assertEquals(listOf("9780441172719", "9783522202558"), goodreads.books.map { it.book.isbn })
    }

    // ---- dates ----

    @Test fun datesAreReadTheWayPeopleWriteThem() {
        for (text in listOf("2024-01-05", "2024-1-5", "2024/01/05", "2024/1/5 08:00:00", "2024-01-05T10:00:00Z", "5.1.2024", "05.01.2024", "5.1.2024 12:30", "1/5/2024", "01/05/2024 7:15 PM")) {
            assertEquals(text, day("2024-01-05"), CsvImporter.day(text))
        }
        // Only one way of reading these makes sense.
        assertEquals(day("2023-12-25"), CsvImporter.day("25/12/2023"))
        assertEquals(day("2023-12-25"), CsvImporter.day("12/25/2023", dayFirst = true))
        // February has no 31st: its last day.
        assertEquals(day("2024-02-29"), CsvImporter.day("31.02.2024"))
        for (text in listOf("", "soon", "2024", "5 January 2024", "13.13.2024", "2024-13-01", "0000-01-01", "1/5/24", "1/5/20245")) assertNull(text, CsvImporter.day(text))
    }

    @Test fun oneDateThatBeginsWithItsDayDecidesForTheWholeFile() {
        fun finished(vararg dates: String) = parse("title,status,finished,added\n" + dates.withIndex().joinToString("\n") { (n, date) -> "Buch $n,read,$date,1/2/2024" })
        // An American spreadsheet.
        assertEquals(listOf(day("2024-01-05"), day("2024-12-25")), finished("1/5/2024", "12/25/2024").books.map { it.book.finishedOn })
        // A British one: the third row says so for the first, and for the day the books were added.
        val british = finished("1/5/2024", "3/4/2024", "25/12/2023")
        assertEquals(listOf(day("2024-05-01"), day("2024-04-03"), day("2023-12-25")), british.books.map { it.book.finishedOn })
        assertEquals(day("2024-02-01"), british.books.first().book.addedAt / 86_400_000)
        assertEquals(0, british.unreadDates)
    }

    @Test fun datesThatCannotBeReadAreCounted() {
        val plan = parse("title,status,started,finished,added\nDune,read,im Mai,5 January 2024,2024-01-06\nMomo,read,,2024-02-01,gestern\nEmma,read,,,")
        assertEquals(3, plan.unreadDates)
        assertEquals(listOf(null, day("2024-02-01"), null), plan.books.map { it.book.finishedOn })
        assertEquals(0, parse("title,finished\nDune,2024-01-05\nMomo,").unreadDates)
    }
}
