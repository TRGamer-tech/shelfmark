package ch.schmidtbit.shelfmark

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import ch.schmidtbit.shelfmark.data.db.AppDatabase
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.BookShelf
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.model.Shelf
import ch.schmidtbit.shelfmark.data.remote.BookLookup
import ch.schmidtbit.shelfmark.data.remote.ImageProbe
import ch.schmidtbit.shelfmark.data.repo.SortOrder
import ch.schmidtbit.shelfmark.ui.library.BookOrder
import ch.schmidtbit.shelfmark.ui.library.LibraryFilter
import ch.schmidtbit.shelfmark.ui.library.LibraryViewModel
import ch.schmidtbit.shelfmark.ui.library.filterOf
import ch.schmidtbit.shelfmark.ui.library.key
import ch.schmidtbit.shelfmark.util.SortKeys
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** What the shelf is told to show: in which order, what it costs to say so, and what of it is there again after Android has ended the app in the background. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LibraryModelTest {
    @get:Rule val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val models = mutableListOf<LibraryViewModel>()
    private lateinit var container: AppContainer

    @Before fun setUp() {
        val app = ApplicationProvider.getApplicationContext<ShelfmarkApp>()
        container = AppContainer(
            context = app, database = AppDatabase.inMemory(app), lookupOverride = BookLookup(emptyList()),
            settingsStore = PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "model.preferences_pb") },
            coverProbeOverride = ImageProbe { false }, serverConfig = null,
        )
    }

    @After fun tearDown() {
        models.forEach { it.viewModelScope.cancel() }
        container.scope.cancel()
        container.database.close()
        scope.cancel()
    }

    private fun <T> appDoes(block: suspend () -> T): T {
        val work = scope.async { block() }
        while (!work.isCompleted) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(1)
        }
        return runBlocking { work.await() }
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        repeat(5_000) {
            ShadowLooper.idleMainLooper()
            if (condition()) return
            Thread.sleep(2)
        }
        throw AssertionError("never: $what")
    }

    /** Lets everything come that is on its way. */
    private fun rest() = repeat(40) {
        ShadowLooper.idleMainLooper()
        Thread.sleep(3)
    }

    private var states = 0

    /** The one of the app, with somebody who looks at it. */
    private fun model(saved: SavedStateHandle = SavedStateHandle()) = LibraryViewModel(container, saved).also { model ->
        models += model
        model.viewModelScope.launch { model.state.collect { states++ } }
    }

    private fun fill(many: Int) = appDoes {
        repeat(many) { i ->
            container.database.books().insert(
                Book(id = i + 1L, title = if (i % 10 == 0) "Harry Potter $i" else "Band $i", authors = "Anna Muster", status = if (i % 2 == 0) ReadingStatus.READ else ReadingStatus.NONE, addedAt = 1_000L + i),
            )
        }
        container.settings.setSort(SortOrder.TITLE)
    }

    private fun order(order: SortOrder, vararg books: Book) = BookOrder().sort(books.toList(), order).pick(emptyList(), LibraryFilter.All, "")

    @Test fun titlesAndNamesStandAsInACatalogue() {
        fun titles(vararg titles: String) = order(SortOrder.TITLE, *titles.mapIndexed { i, title -> Book(id = i + 1L, title = title) }.toTypedArray()).map { it.title }
        assertEquals(
            listOf("1984", "Ähnlich", "Angst", "Émile", "Emma", "Öl!", "Oskar", "Über Menschen", "Ulysses", "Zorn", "Война и мир", "百年の孤独"),
            titles("百年の孤独", "Zorn", "Ulysses", "Über Menschen", "Oskar", "Öl!", "Emma", "Émile", "Angst", "Ähnlich", "Война и мир", "1984"),
        )
        // Figures one after the other, as always, and a word before one that goes on. Articles and capitals do not count.
        assertEquals(listOf("10 Dinge", "9 Tage"), titles("9 Tage", "10 Dinge"))
        assertEquals(listOf("Der Mann", "Ein Mann ohne Eigenschaften", "The Mannequin", "mannomann"), titles("mannomann", "The Mannequin", "Ein Mann ohne Eigenschaften", "Der Mann"))
        assertEquals(listOf("Der Herr der Ringe", "The Hobbit", "eine Insel", "Das Jahr"), titles("Das Jahr", "eine Insel", "The Hobbit", "Der Herr der Ringe"))
        fun authors(vararg authors: String) = order(SortOrder.AUTHOR, *authors.mapIndexed { i, author -> Book(id = i + 1L, title = "T", authors = author) }.toTypedArray()).map { it.authors }
        assertEquals(
            listOf("Jo Ägerter", "Max Frisch, Jo Ägerter", "Stanisław Łem", "Jo Nesbø", "Fatma Öztürk", "Émile Zola", "Лев Толстой", ""),
            authors("", "Лев Толстой", "Émile Zola", "Fatma Öztürk", "Jo Nesbø", "Stanisław Łem", "Max Frisch, Jo Ägerter", "Jo Ägerter"),
        )
        // By stars, and among as many by title.
        assertEquals(listOf("Zorn", "Ära", "Bär"), order(SortOrder.RATING, Book(id = 1, title = "Bär", rating = 3f), Book(id = 2, title = "Zorn", rating = 5f), Book(id = 3, title = "Ära", rating = 3f)).map { it.title })
    }

    @Test fun anUmlautOfTwoSignsIsOneToo() {
        // The German National Library sends the letter and its dots one after the other.
        val books = listOf(Book(id = 1, title = "Das Parfum", authors = "Patrick Su\u0308skind"), Book(id = 2, title = "A\u0308hnlich"), Book(id = 3, title = "Angst", authors = "Stefan Zweig"), Book(id = 4, title = "Zorn"))
        val sorted = BookOrder().sort(books, SortOrder.TITLE)
        assertEquals(listOf(1L), sorted.pick(emptyList(), LibraryFilter.All, "Süskind").map { it.id })
        assertEquals(listOf(1L), sorted.pick(emptyList(), LibraryFilter.All, "SU\u0308SKIND parf").map { it.id })
        assertEquals(listOf(2L), sorted.pick(emptyList(), LibraryFilter.All, "ähn").map { it.id })
        assertEquals(listOf(2L, 3L, 1L, 4L), sorted.pick(emptyList(), LibraryFilter.All, "").map { it.id })
    }

    @Test fun aLetterIsFoundWithAndWithoutItsMarkAndAnIsbnAsItIsPrinted() {
        val books = listOf(
            Book(id = 1, title = "Hundert Jahre Einsamkeit", authors = "Gabriel García Márquez", isbn = "9783462050219"), Book(id = 2, title = "\u0130nce Memed", authors = "Ya\u015Far Kemal"),
            Book(id = 3, title = "Ähren", isbn = "9783257229530"), Book(id = 4, title = "1984", isbn = "9780451524935"),
        )
        val sorted = BookOrder().sort(books, SortOrder.TITLE)
        fun found(query: String) = sorted.pick(emptyList(), LibraryFilter.All, query).map { it.id }
        assertEquals(listOf(1L), found("marquez garcía"))
        assertEquals(listOf(2L), found("ince yasar"))
        assertEquals(listOf(3L), found("ahren"))
        assertEquals(listOf(3L), found("978-3-257-22953-0"))
        assertEquals(listOf(3L), found("3-257-22953-4"))
        assertEquals(listOf(4L), found("1984"))
        assertEquals(listOf(4L), found("451524935"))
    }

    @Test fun whatABookIsSortedByIsWorkedOutOnce() {
        fill(300)
        val before = SortKeys.made.get()
        val model = model()
        waitFor("300 books") { model.state.value.all.size == 300 }
        rest()
        assertEquals("Band 1", model.state.value.visible.first().title)
        assertEquals(300, SortKeys.made.get() - before)
        val books = model.state.value.all
        // Letters, a list and a look at the server sort nothing, and of the last nobody hears at all.
        listOf("h", "ha", "har").forEach { model.setQuery(it) }
        waitFor("what was looked for") { model.state.value.visible.size == 30 }
        model.setFilter(LibraryFilter.Status(ReadingStatus.NONE))
        waitFor("a list") { model.state.value.visible.size == 150 }
        rest()
        val heard = states
        repeat(5) { i -> appDoes { container.settings.setLooked(1_000L + i, "$i") } }
        rest()
        assertEquals("heard of the server", heard, states)
        assertEquals(300, SortKeys.made.get() - before)
        // One book more or less is one key, and all the others stay the very objects they were.
        appDoes { container.library.modify(2) { it.copy(title = "Zorn") } }
        waitFor("the new title") { model.state.value.visible.last().title == "Zorn" }
        assertEquals(301, SortKeys.made.get() - before)
        assertSame(books.first { it.id == 7L }, model.state.value.all.first { it.id == 7L })
        // A setting the shelf does show is heard.
        appDoes { container.settings.setProfileName("Anna") }
        waitFor("the name") { model.state.value.settings.profileName == "Anna" }
    }

    @Test fun sortingDoesNotWaitForTheMainThread() {
        fill(20)
        val model = model()
        waitFor("20 books") { model.state.value.all.size == 20 }
        rest()
        val before = SortKeys.made.get()
        scope.launch { container.library.modify(3) { it.copy(title = "Aal") } }
        // Nothing runs on the main thread now: it is this one, and it sleeps.
        repeat(1_000) { if (SortKeys.made.get() == before) Thread.sleep(5) }
        assertEquals(1, SortKeys.made.get() - before)
        waitFor("the new title") { model.state.value.visible.first().title == "Aal" }
    }

    @Test fun aListOpensWithAllOfItsBooks() {
        fill(40)
        val model = model()
        model.setQuery("harry")
        waitFor("what was looked for") { model.state.value.visible.size == 4 }
        // A drawer of the lists says how many books there are, and so many come.
        model.setFilter(LibraryFilter.Status(ReadingStatus.READ))
        assertEquals("", model.query.value)
        waitFor("the list") { model.state.value.visible.size == 20 }
        // On the card of the shelf a list and a word go together.
        model.setQuery("harry")
        model.setFilter(LibraryFilter.Status(ReadingStatus.NONE), search = true)
        assertEquals("harry", model.query.value)
        waitFor("both") { model.state.value.visible.isEmpty() && model.state.value.query == "harry" }
    }

    @Test fun whatWasShownAndChosenIsThereAgain() {
        fill(10)
        appDoes {
            container.database.shelves().insert(Shelf(id = 5, name = "Ferien", position = 0))
            container.database.shelves().link(BookShelf(1, 5))
        }
        val saved = SavedStateHandle()
        val model = model(saved)
        model.setFilter(LibraryFilter.OnShelf(5))
        model.setQuery("har")
        model.beginChoosing(1)
        model.choose(4)
        // What Android keeps of it is words and numbers, so that they can be handed over, and a new model is made from that.
        val kept = saved.keys().associateWith { saved.get<Any?>(it) }
        assertTrue("$kept", kept.values.all { it is String || it is LongArray })
        val again = model(SavedStateHandle(kept))
        assertEquals("har", again.query.value)
        assertEquals(setOf(1L, 4L), again.chosen.value)
        waitFor("the list") { again.state.value.filter == LibraryFilter.OnShelf(5) && again.state.value.visible.map { it.id } == listOf(1L) }
        // Without the list it is everything, and once nobody is chosen any more that is kept too.
        appDoes { container.database.shelves().delete(5) }
        waitFor("everything") { again.state.value.filter == LibraryFilter.All }
        model.endChoosing()
        assertNull(model(SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) })).chosen.value)
        listOf(LibraryFilter.All, LibraryFilter.LentOut, LibraryFilter.Borrowed, LibraryFilter.OnShelf(7), LibraryFilter.Status(ReadingStatus.ABANDONED)).forEach { assertEquals(it, filterOf(it.key)) }
        assertEquals(LibraryFilter.All, filterOf("something newer"))
        assertEquals(LibraryFilter.All, filterOf(null))
    }
}
