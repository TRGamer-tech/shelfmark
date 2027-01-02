package ch.schmidtbit.shelfmark

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.remote.BookSource
import ch.schmidtbit.shelfmark.data.remote.RemoteBook
import ch.schmidtbit.shelfmark.ui.add.CartNote
import ch.schmidtbit.shelfmark.ui.add.ScanState
import ch.schmidtbit.shelfmark.ui.add.ScanViewModel
import ch.schmidtbit.shelfmark.ui.add.SearchViewModel
import ch.schmidtbit.shelfmark.ui.camera.Ocr
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

/** Books and quotes on their way into the library: scanned, searched for, typed in and photographed, by people in a hurry. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w360dp-h780dp-480dpi")
class AddingBooksTest : PageScreenTest() {
    private val app get() = ApplicationProvider.getApplicationContext<ShelfmarkApp>()

    /** A catalogue that knows a few books and answers when it is told to. */
    private class Catalogue(override val name: String, val books: List<RemoteBook>) : BookSource {
        val gate = CompletableDeferred<Unit>()
        val asked = java.util.Collections.synchronizedList(mutableListOf<String>())
        var slow = false
        override suspend fun search(query: String, limit: Int, lang: String, partial: Boolean): List<RemoteBook> { asked += query; if (slow) gate.await(); return books }
        override suspend fun byIsbn(isbn: String, lang: String): RemoteBook? { asked += isbn; if (slow) gate.await(); return books.firstOrNull { it.isbn == isbn } }
    }

    private val momo = RemoteBook("Momo", authors = listOf("Michael Ende"), isbn = "9783522202558")
    private val emma = RemoteBook("Emma", authors = listOf("Jane Austen"), isbn = "9780141439587")
    private val grown = listOf("9783453000018", "9783453000025").mapIndexed { i, isbn -> RemoteBook("Nacht $i", isbn = isbn, adult = true) }
    private val first = Catalogue("first", listOf(momo, emma) + grown)
    private val second = Catalogue("second", listOf(RemoteBook("Momo", authors = listOf("Michael Ende"), pageCount = 304), RemoteBook("Momos Welt", authors = listOf("Michael Ende"), coverUrl = "https://covers.example/m.jpg")))
    override val catalogues: List<BookSource> = listOf(first, second)

    @After fun noStage() { Ocr.staged = null }

    private fun begin() {
        appDoes { container.settings.setMotion(false); container.settings.setOnboarded() }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor { has("addBook") }
    }

    private fun write(tag: String, text: String) {
        waitFor { has(tag) }
        compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString(text)) }
        turn(6)
    }

    private fun typed(tag: String) = node(tag).config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()
    private fun isOff(tag: String) = SemanticsProperties.Disabled in node(tag).config

    private fun tapAtOnce(tag: String, times: Int = 2) {
        waitFor { has(tag) && !isOff(tag) }
        val click = node(tag).config[SemanticsActions.OnClick].action!!
        scenario!!.onActivity { repeat(times) { click() } }
        turn(12)
    }

    private fun books() = appDoes { container.library.allBooks() }

    // ---- typed in ----

    @Test fun aDoubleTapOnSaveIsOneBookAndOneQuote() {
        begin()
        tap("addBook")
        tap("addManual")
        write("fieldTitle", "Die Wand")
        tapAtOnce("saveBook")
        waitFor { has("bookOverview") }
        assertEquals(listOf("Die Wand"), books().map { it.title })
        tap("bookTabQuotes")
        tap("addQuote")
        write("quoteText", "Heute, am fünften November, beginne ich mit meinem Bericht.")
        waitFor { !isOff("saveQuote") }
        tapAtOnce("saveQuote")
        waitFor { appDoes { container.library.quotes.first() }.isNotEmpty() }
        turn(20)
        assertEquals(1, appDoes { container.library.quotes.first() }.size)
        // The second tap took nothing away: below the form is the book.
        assertTrue(has("bookPage"))
    }

    @Test fun aNumberThatEndsInAnXCanBeTypedAndAWrongOneIsCalledWrong() {
        begin()
        tap("addBook")
        tap("addScan")
        write("isbnField", "0-8044-2957")
        assertTrue(isOff("isbnLookup"))
        tapAtOnce("isbnX", times = 1)
        assertEquals("0-8044-2957X", typed("isbnField"))
        assertFalse(isOff("isbnLookup"))
        write("isbnField", "9783522202559")
        waitFor { compose.onAllNodesWithText("Das ist keine gültige ISBN.", substring = true).fetchSemanticsNodes().isNotEmpty() }
        // And one that was copied with words around it is found in them.
        write("isbnField", "ISBN-13: 978-3-522-20255-8")
        assertFalse(isOff("isbnLookup"))
    }

    @Test fun theListThatWasChosenGoesAlongToTheForm() {
        begin()
        tap("addBook")
        tap("addScan")
        write("isbnField", momo.isbn)
        tapAtOnce("isbnLookup", times = 1)
        waitFor { has("previewSheet") }
        tapAtOnce("pick_READING", times = 1)
        compose.onAllNodes(hasText("Zuerst anpassen")).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        waitFor { has("fieldTitle") }
        assertEquals(true, node("pick_READING").config[SemanticsProperties.Selected])
        tapAtOnce("saveBook")
        waitFor { books().isNotEmpty() }
        assertEquals(ReadingStatus.READING, books().single().status)
        assertNotNull(books().single().startedOn)
    }

    // ---- scanned ----

    @Test fun aBookThatStaysInFrontOfTheCameraIsOneScan() {
        appDoes { container.cart.setStraight(true) }
        val scanner = ScanViewModel(container)
        fun titles() = container.cart.cart.value.items.map { it.book.title }
        repeat(5) { scanner.onSeen(momo.isbn); turn() }
        // It lies there while it is looked up, however long that takes.
        waitFor { scanner.onSeen(momo.isbn); titles() == listOf("Momo") && scanner.looking.isEmpty() }
        repeat(20) { scanner.onSeen(momo.isbn); turn() }
        assertEquals(CartNote.Kind.PUT, scanner.cartNote!!.kind)
        // Another one beside it, and back: still the same pile.
        scanner.onSeen(emma.isbn)
        scanner.onSeen(momo.isbn)
        waitFor { titles() == listOf("Momo", "Emma") && scanner.looking.isEmpty() }
        turn(4)
        assertEquals(CartNote.Kind.PUT, scanner.cartNote!!.kind)
        // Taken away and shown once more it is a new scan.
        turn(40)
        assertTrue(scanner.onSeen(momo.isbn))
        waitFor { scanner.cartNote!!.kind == CartNote.Kind.TWICE }
        assertEquals(listOf("Momo", "Emma"), titles())
    }

    @Test fun theScannerDoesNotWaitForTheCatalogues() {
        appDoes { container.cart.setStraight(true) }
        first.slow = true
        second.slow = true
        val scanner = ScanViewModel(container)
        listOf(momo.isbn, emma.isbn, "9783257229530").forEach { assertTrue(scanner.onSeen(it)); turn() }
        assertEquals(3, scanner.looking.size)
        assertEquals(ScanState.Scanning, scanner.state)
        first.gate.complete(Unit)
        second.gate.complete(Unit)
        waitFor { scanner.looking.isEmpty() }
        assertEquals(setOf("Momo", "Emma"), container.cart.cart.value.items.map { it.book.title }.toSet())
        // What nobody knows is asked about once all of them are through.
        waitFor { scanner.state == ScanState.NotFound("9783257229530") }
        scanner.resume()
        assertEquals(ScanState.Scanning, scanner.state)
    }

    @Test fun aPileGoesOnAfterOneOfItsBooksWasTypedIn() {
        val unknown = listOf("9783551354013", "9783551354020")
        appDoes { container.cart.setStraight(true) }
        first.slow = true
        second.slow = true
        begin()
        tap("addBook")
        tap("addScan")
        unknown.forEach { isbn ->
            write("isbnField", isbn)
            tapAtOnce("isbnLookup", times = 1)
            assertEquals("", typed("isbnField"))
        }
        // The beginning of the next number. It stays when the answers for the others come.
        write("isbnField", "97835")
        first.gate.complete(Unit)
        second.gate.complete(Unit)
        fun asks(isbn: String) = compose.onAllNodesWithText("Kein Katalog kennt die ISBN $isbn", substring = true).fetchSemanticsNodes().isNotEmpty()
        waitFor { asks(unknown[0]) }
        assertEquals("97835", typed("isbnField"))
        compose.onAllNodesWithText("Manuell erfassen").onFirst().performSemanticsAction(SemanticsActions.OnClick)
        waitFor { has("fieldTitle") }
        write("fieldTitle", "Ein altes Buch")
        tapAtOnce("saveBook")
        // Back at the scanner, which still has the other one to ask about.
        waitFor { asks(unknown[1]) }
        assertEquals(listOf("Ein altes Buch" to unknown[0]), books().map { it.title to it.isbn })
    }

    @Test fun whoLeavesTheScannerHearsWhichBooksAreNotOnTheCart() {
        appDoes { container.cart.setStraight(true) }
        val said = mutableListOf<List<String>>()
        fun scanner(page: ViewModelStore) = ScanViewModel(container).also { page.put("scanner", it); it.onLeft = { isbns -> said += isbns } }
        // Two are still to be asked about when the page goes, the one in front of the reader and the one behind it: that is one message.
        val page = ViewModelStore()
        val scanner = scanner(page)
        val unknown = listOf("9783551354013", "9783551354020")
        unknown.forEach { scanner.onIsbn(it) }
        waitFor { scanner.looking.isEmpty() && scanner.state is ScanState.NotFound }
        page.clear()
        assertEquals(listOf(unknown.toSet()), said.map { it.toSet() })
        // One that is still looked up is told about once that is known.
        said.clear()
        first.slow = true
        second.slow = true
        val other = ViewModelStore()
        scanner(other).onIsbn("9783551354037")
        other.clear()
        assertEquals(emptyList<List<String>>(), said)
        first.gate.complete(Unit)
        second.gate.complete(Unit)
        waitFor { said == listOf(listOf("9783551354037")) }
    }

    @Test fun oneYesHoldsForTheWholePile() {
        appDoes { container.cart.setStraight(true) }
        val scanner = ScanViewModel(container)
        grown.forEach { scanner.onIsbn(it.isbn) }
        waitFor { scanner.looking.isEmpty() && scanner.state is ScanState.ForAdults }
        scanner.grownUp((scanner.state as ScanState.ForAdults).isbn)
        waitFor { container.cart.cart.value.items.size == 2 }
        turn(10)
        assertEquals(ScanState.Scanning, scanner.state)
    }

    @Test fun anotherEditionCanBeAdded() {
        appDoes { container.library.addBook(Book(title = "Momo", authors = "Michael Ende", isbn = "9783551354037")) }
        val scanner = ScanViewModel(container)
        scanner.onIsbn(momo.isbn)
        waitFor { scanner.state is ScanState.Found }
        assertNull((scanner.state as ScanState.Found).existingId)
    }

    @Test fun aBookThatStandsThereWithoutItsNumberIsRecognised() {
        val mine = appDoes { container.library.addBook(Book(title = "Momo", authors = "Michael Ende")) }
        val scanner = ScanViewModel(container)
        scanner.onIsbn(momo.isbn)
        waitFor { scanner.state is ScanState.Found }
        assertEquals(mine, (scanner.state as ScanState.Found).existingId)
        scanner.resume()
        scanner.onIsbn(emma.isbn)
        waitFor { (scanner.state as? ScanState.Found)?.book?.title == "Emma" }
        assertNull((scanner.state as ScanState.Found).existingId)
        // Two taps on the button of its preview are one book.
        repeat(2) { scanner.add(emma, ReadingStatus.NONE) }
        waitFor { scanner.lastAdded != null }
        turn(10)
        assertEquals(1, books().count { it.title == "Emma" })
    }

    // ---- searched for ----

    @Test fun theFirstHitsAreShownAndKeepTheirPlacesWhileTheOthersCome() {
        second.slow = true
        val search = SearchViewModel(container, "momo")
        waitFor { search.state.results.isNotEmpty() }
        assertEquals(listOf("Momo", "Emma"), search.state.results.map { it.title })
        assertTrue(search.state.loading)
        assertFalse(search.state.searched)
        val answer = search.state.answer
        // The reader has hold of the list: what comes now goes below, and what is known of the others is filled in.
        search.takeHold()
        second.gate.complete(Unit)
        waitFor { !search.state.loading }
        assertEquals(listOf("Momo", "Emma", "Momos Welt"), search.state.results.map { it.title })
        assertEquals(304, search.state.results.first().pageCount)
        assertEquals(answer, search.state.answer)
        // Nobody touched it the next time: the best of all stand first.
        search.submit()
        waitFor { search.state.answer == answer + 1 && !search.state.loading }
        assertEquals(listOf("Momo", "Momos Welt", "Emma"), search.state.results.map { it.title })
    }

    @Test fun theHitsAreNotCoveredByTheKeyboardOnTheWayBackToThem() {
        begin()
        tap("addBook")
        tap("addSearch")
        waitFor { has("searchField") && node("searchField").config.getOrNull(SemanticsProperties.Focused) == true }
        write("searchField", "momo")
        waitFor { has("manualEntry") && compose.onAllNodesWithText("Momos Welt").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("searchResults").performSemanticsAction(SemanticsActions.ScrollToIndex) { it(2) }
        tapAtOnce("manualEntry", times = 1)
        waitFor { has("fieldTitle") }
        back()
        if (has("discardDialog")) tap("discardYes")
        waitFor { has("searchField") }
        assertEquals("momo", typed("searchField"))
        assertFalse(node("searchField").config.getOrNull(SemanticsProperties.Focused) == true)
    }

    @Test fun whatBecameOfASearchIsSaid() {
        begin()
        tap("addBook")
        tap("addSearch")
        waitFor { has("searchSaid") }
        assertEquals(listOf(""), texts("searchSaid"))
        second.slow = true
        write("searchField", "momo")
        waitFor { texts("searchSaid") == listOf("Die Kataloge werden durchsucht...") }
        second.gate.complete(Unit)
        waitFor { texts("searchSaid").single().endsWith(" Vorschläge") }
    }

    @Test fun theCoversToChooseFromHaveNames() {
        begin()
        tap("addBook")
        tap("addManual")
        write("fieldTitle", "Momos Welt")
        tapAtOnce("searchCover", times = 1)
        waitFor { compose.layOutDialog(); has("coverCandidate0") }
        assertEquals(listOf("Cover 1 von 1"), node("coverCandidate0").config.getOrNull(SemanticsProperties.ContentDescription))
    }

    // ---- shelved ----

    @Test fun aCartThatCannotBeShelvedSaysSoAndCanBeTriedAgain() {
        appDoes { container.cart.change { it.put(momo.toBook()) } }
        begin()
        container.database.openHelper.writableDatabase.execSQL("CREATE TRIGGER no_room BEFORE INSERT ON books BEGIN SELECT RAISE(ABORT, 'no room'); END")
        tap("addBook")
        tap("addCart")
        tapAtOnce("shelveCart", times = 1)
        waitFor { ShadowToast.getTextOfLatestToast() == "Das liess sich nicht speichern. Ist der Speicher dieses Geräts voll?" }
        waitFor { !isOff("shelveCart") }
        container.database.openHelper.writableDatabase.execSQL("DROP TRIGGER no_room")
        tapAtOnce("shelveCart")
        waitFor { books().map { it.title } == listOf("Momo") }
        waitFor { has("addBook") }
        assertEquals("1 Buch eingeräumt", ShadowToast.getTextOfLatestToast())
    }

    // ---- photographed ----

    @Test fun aPageThatIsReadWhileThePhoneIsTurnedIsStillRead() {
        begin()
        // A quote belongs to a book: without one the page leads to adding it.
        appDoes { container.library.addBook(Book(title = "Die Wand", authors = "Marlen Haushofer")) }
        fun says(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        fun pick(picture: Uri) {
            tapAtOnce("quoteImage", times = 1)
            scenario!!.onActivity { shadowOf(it).receiveResult(shadowOf(it).nextStartedActivityForResult.intent, Activity.RESULT_OK, Intent().setData(picture)) }
        }
        val read = CompletableDeferred<Ocr.Reading>()
        Ocr.staged = { read.await() }
        val page = Uri.parse("content://pictures/1")
        val png = ByteArrayOutputStream().also { Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        shadowOf(app.contentResolver).registerInputStreamSupplier(page) { ByteArrayInputStream(png) }
        tap("tabQuotes")
        pullCard("tabQuotes")
        tapAtOnce("cardNewQuote", times = 1)
        waitFor { has("quoteImage") }
        // A picture that cannot be opened has no light to be blamed for it.
        val gone = Uri.parse("content://pictures/gone")
        shadowOf(app.contentResolver).registerInputStreamSupplier(gone) { ByteArrayInputStream(ByteArray(0)) }
        pick(gone)
        waitFor { says("Das Bild liess sich nicht öffnen.") }
        pick(page)
        waitFor { says("Text wird erkannt") }
        scenario!!.recreate()
        waitFor { says("Text wird erkannt") }
        read.complete(Ocr.Reading(listOf("Heute, am fünften November,", "beginne ich mit meinem Bericht."), blurry = false))
        waitFor { compose.layOutDialog(); has("ocrLines") }
        compose.onAllNodesWithText("Heute, am fünften November,").onFirst().performSemanticsAction(SemanticsActions.OnClick)
        turn(4)
        scenario!!.recreate()
        waitFor { compose.layOutDialog(); has("ocrLines") }
        assertEquals(listOf(ToggleableState.On, ToggleableState.Off), compose.onAllNodes(androidx.compose.ui.test.isToggleable()).fetchSemanticsNodes().map { it.config[SemanticsProperties.ToggleableState] })
        compose.onAllNodesWithTag("useLines").onFirst().performSemanticsAction(SemanticsActions.OnClick)
        waitFor { has("quoteText") && typed("quoteText") == "Heute, am fünften November," }
    }
}
