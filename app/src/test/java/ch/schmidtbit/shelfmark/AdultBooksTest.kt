package ch.schmidtbit.shelfmark

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import ch.schmidtbit.shelfmark.data.remote.AdultBooks
import ch.schmidtbit.shelfmark.data.remote.BookLookup
import ch.schmidtbit.shelfmark.data.remote.BookSource
import ch.schmidtbit.shelfmark.data.remote.CoverFinder
import ch.schmidtbit.shelfmark.data.remote.Found
import ch.schmidtbit.shelfmark.data.remote.GoogleBooksApi
import ch.schmidtbit.shelfmark.data.remote.HttpFetcher
import ch.schmidtbit.shelfmark.data.remote.ITunesApi
import ch.schmidtbit.shelfmark.data.remote.ImageProbe
import ch.schmidtbit.shelfmark.data.remote.LobidApi
import ch.schmidtbit.shelfmark.data.remote.MarcXml
import ch.schmidtbit.shelfmark.data.remote.OpenLibraryApi
import ch.schmidtbit.shelfmark.data.remote.RemoteBook
import ch.schmidtbit.shelfmark.data.remote.parseObject
import ch.schmidtbit.shelfmark.data.repo.SettingsRepository
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Which books are meant for adults, and what becomes of them in a search. The website is held against the same cases (web/test/adult.test.ts). */
class AdultBooksTest {
    @get:Rule val folder = TemporaryFolder()

    private val file = File("../tools/render/reference/adult-cases.json")
    private val cases = Json.parseToJsonElement(file.readText()).jsonObject

    private fun list(key: String) = cases.getValue(key).jsonArray.map { it.jsonObject }
    private fun JsonObject.text(key: String) = this[key]?.jsonPrimitive?.content.orEmpty()
    private fun JsonObject.texts(key: String) = this[key]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
    private fun JsonElement.yes(key: String) = jsonObject.getValue(key).jsonPrimitive.boolean

    @Test fun theWebsiteIsHeldAgainstTheSameCases() {
        val theirs = File("../web/test/fixtures/adult-cases.json").takeIf { it.exists() } ?: return
        assertEquals(theirs.readText(), file.readText())
    }

    @Test fun theExpressionsAreThoseTheWebsiteHas() {
        val here = mapOf(
            "AGE" to AdultBooks.AGE, "CLASSIC" to AdultBooks.CLASSIC, "CERTAIN" to AdultBooks.CERTAIN, "GENRE" to AdultBooks.GENRE, "ABOUT" to AdultBooks.ABOUT,
            "TITLE" to AdultBooks.TITLE, "BLURB" to AdultBooks.BLURB, "EIGHTEEN_PLUS" to AdultBooks.EIGHTEEN_PLUS,
        )
        val there = cases.getValue("expressions").jsonObject
        assertEquals(here.keys, there.keys)
        for ((name, expression) in here) assertEquals(name, there.getValue(name).jsonPrimitive.content, expression.pattern)
    }

    @Test fun aBookIsForAdultsWhenACatalogueItsTitleOrItsBlurbSaysSo() {
        fun adult(book: JsonObject) = AdultBooks.isAdult(book.text("title"), book.text("subtitle"), book.text("description"), book.texts("terms"))
        for (book in list("adults")) assertTrue("${book.text("title")}: ${book.text("why")}", adult(book))
        // Never because it is about the subject.
        for (book in list("everybody")) assertFalse("${book.text("title")}: ${book.text("why")}", adult(book))
        assertTrue(list("adults").size >= 35 && list("everybody").size >= 30)
    }

    @Test fun oneWordInACrowdSaysNothingTwoDo() {
        val crowd = List(11) { "Word $it" }
        assertTrue(AdultBooks.byTerms(crowd + "Erotik"))
        assertFalse(AdultBooks.byTerms(crowd + "Erotik" + "One more"))
        assertTrue(AdultBooks.byTerms(crowd + "Erotik" + "Erotische Geschichten" + "One more"))
        assertFalse(AdultBooks.byTerms(emptyList()))
    }

    @Test fun everyCataloguePassesOnWhatItKnows() {
        val nowhere = HttpFetcher { null }
        fun google(info: String) = GoogleBooksApi(nowhere).parseVolumes("""{"items":[{"volumeInfo":{"title":"Nights"$info}}]}""").single().adult
        assertEquals(
            listOf(false, false, true, true, true),
            listOf("", ""","maturityRating":"NOT_MATURE"""", ""","maturityRating":"MATURE"""", ""","categories":["Fiction / Erotica / General"]""", ""","description":"<b>Adults only</b>"""").map(::google),
        )
        val open = OpenLibraryApi(nowhere)
        fun work(more: String) = open.parseSearch("""{"docs":[{"title":"Nights"$more}]}""").single().adult
        assertEquals(listOf(false, false, true), listOf("", ""","subject":["Night"]""", ""","subject":["Erotic fiction"]""").map(::work))
        assertTrue(open.parseData("""{"ISBN:1":{"title":"Nights","subjects":[{"name":"Erotic stories"}]}}""", "1")!!.adult)
        assertTrue(open.parseEdition(parseObject("""{"title":"Nights","subjects":["Fiction, erotica"]}""")!!, "1")!!.adult)
        fun apple(more: String) = ITunesApi(nowhere).parse("""{"results":[{"trackName":"Nights"$more}]}""").single().adult
        assertEquals(listOf(false, true, true), listOf(""","genres":["Romance","Books"]""", ""","genres":["Erotica","Books"]""", ""","description":"Contains explicit content."""").map(::apple))
        assertTrue(LobidApi(nowhere).parse("""{"member":[{"title":"Nights","otherTitleInformation":["Erotische Geschichten"]}]}""").single().adult)
        fun field(tag: String, text: String) = """<datafield tag="$tag"><subfield code="a">$text</subfield></datafield>"""
        fun marc(fields: String) = MarcXml.parse("<r><record>${field("245", "Nights")}$fields</record></r>", "dnb").single().adult
        assertEquals(listOf(false, true, true, true), listOf("", field("653", "Erotik"), field("655", "Erotische Literatur"), field("520", "Nur für Erwachsene.")).map(::marc))
        // A subject heading says what a book is about, and that is no reason.
        assertFalse(marc(field("650", "Erotik") + field("689", "Erotik")))
    }

    @Test fun theBlurbOfTheWorkCountsAsWell() = runBlocking {
        // Open Library keeps the blurb and most subjects with the work, not with the edition that was asked for.
        val open = OpenLibraryApi { url ->
            when {
                "/isbn/" in url -> """{"title":"Nights","works":[{"key":"/works/OL1W"}]}"""
                "/works/OL1W" in url -> """{"description":"A novel.","subjects":["Erotic stories"]}"""
                else -> "{}"
            }
        }
        val book = open.byIsbn("9783257229530", "en")!!
        assertEquals("A novel." to true, book.description to book.adult)
    }

    @Test fun whatOneCatalogueKnowsHoldsForTheBookTheOthersFound() {
        val known = RemoteBook("Nights", adult = true)
        val unknown = RemoteBook("Nights", isbn = "9783257229530")
        assertTrue(unknown.fillFrom(known).adult)
        assertTrue(known.fillFrom(unknown).adult)
        assertFalse(unknown.fillFrom(unknown).adult)
    }

    @Test fun whatOneEditionOfABookIsTheOthersAre() {
        for (case in list("editions")) {
            val found = case.getValue("found").jsonArray
            val books = found.map { RemoteBook(it.jsonObject.text("title"), authors = it.jsonObject.texts("authors"), adult = it.yes("adult")) }
            assertEquals(case.text("why"), found.map { it.yes("becomes") }, BookLookup.sameForAll(books).map { it.adult })
        }
    }

    @Test fun oneOddEditionDoesNotDecideForABookThatSeveralCataloguesKnow() {
        fun editions(vararg marks: Boolean) = BookLookup.merge(marks.map { listOf(RemoteBook("Traumnovelle", authors = listOf("Arthur Schnitzler"), adult = it)) }).single().adult
        assertFalse(editions(false, false, true, false, false))
        assertTrue(editions(false, true, false, false))
        assertTrue(editions(true))
    }

    /** A catalogue with one book for everybody and two editions of one for adults, the second of which it does not mark. */
    private val shelf = object : BookSource {
        override val name = "test"
        override suspend fun search(query: String, limit: Int, lang: String, partial: Boolean) = listOf(
            RemoteBook("Nights in Ghent", authors = listOf("Ada Moor"), coverUrl = "https://example.org/ghent.jpg"),
            RemoteBook("Nights", authors = listOf("Nora Vale"), coverUrl = "https://example.org/nights.jpg", adult = true),
            RemoteBook("Nights - the whole story", authors = listOf("Nora Vale"), coverUrl = "https://example.org/whole.jpg"),
        )

        override suspend fun byIsbn(isbn: String, lang: String) =
            RemoteBook("Nights", isbn = isbn, coverUrl = "https://example.org/nights.jpg", adult = true).takeIf { isbn == "9783257229530" }
    }

    @Test fun aSearchLeavesThemOutAndSaysHowMany() = runBlocking {
        val lookup = BookLookup(listOf(shelf))
        val everybody = lookup.find("nights", 20, "en", partial = false, adults = false)
        assertEquals(listOf("Nights in Ghent") to 2, everybody.books.map { it.title } to everybody.hidden)
        assertEquals(listOf("Nights in Ghent"), lookup.search("nights").map { it.title })
        val all = lookup.find("nights", 20, "en", partial = false, adults = true)
        assertEquals(3 to 0, all.books.size to all.hidden)
        // They are counted before the list is cut, and they do not take the place of others.
        assertEquals(Found(everybody.books, hidden = 2), lookup.find("nights", 1, "en", partial = false, adults = false))
        assertEquals(Found(emptyList()), lookup.find("  ", 20, "en", partial = false, adults = false))
        // One book is always said to be there: whoever asks looks at what it is.
        assertTrue(lookup.byIsbn("9783257229530")!!.adult)
    }

    @Test fun aBookForAdultsGetsNoCoverUnlessTheyAreWanted() = runBlocking {
        val finder = CoverFinder(BookLookup(listOf(shelf)), ImageProbe { true })
        assertEquals(emptyList<String>(), finder.candidates("Nights", "Nora Vale", "9783257229530"))
        assertNull(finder.best("Nights - the whole story", "Nora Vale", ""))
        val all = finder.candidates("Nights", "Nora Vale", "9783257229530", adults = true)
        assertTrue("$all", "https://example.org/nights.jpg" in all && "https://example.org/whole.jpg" in all && all.any { "9783257229530" in it })
    }

    @Test fun signingOutTakesTheAnswerBack() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val settings = SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "adults.preferences_pb") })
        assertFalse(settings.current().adultBooks)
        settings.setAdultBooks(true)
        assertTrue(settings.current().adultBooks)
        // Signing in changes nothing: the same person has the phone in hand. Another reader may follow after signing out.
        settings.setSession("access", "refresh", 0, "reader@example.org", userId = "reader")
        assertTrue(settings.current().adultBooks)
        settings.clearSession()
        assertFalse(settings.current().adultBooks)
        settings.setAdultBooks(true)
        settings.setAdultBooks(false)
        assertFalse(settings.current().adultBooks)
        scope.cancel()
    }
}
