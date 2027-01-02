package ch.schmidtbit.shelfmark.ui.library

import androidx.compose.runtime.Composable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import ch.schmidtbit.shelfmark.AppContainer
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.BookShelf
import ch.schmidtbit.shelfmark.data.model.Ornament
import ch.schmidtbit.shelfmark.data.model.Ownership
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.model.Shelf
import ch.schmidtbit.shelfmark.data.repo.Settings
import ch.schmidtbit.shelfmark.data.repo.SortOrder
import ch.schmidtbit.shelfmark.data.repo.ViewMode
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.components.LookAt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

data class LibraryState(
    val loading: Boolean = true,
    val all: List<Book> = emptyList(),
    val visible: List<Book> = emptyList(),
    val shelves: List<Shelf> = emptyList(),
    val links: List<BookShelf> = emptyList(),
    val ornaments: List<Ornament> = emptyList(),
    val settings: Settings = Settings(),
    val filter: LibraryFilter = LibraryFilter.All,
    val query: String = "",
) {
    fun count(status: ReadingStatus): Int = all.count { it.status == status }
    fun count(shelf: Shelf): Int = links.count { it.shelfId == shelf.id }
    val lentOut: Int get() = all.count { it.lentTo.isNotBlank() }
    val borrowed: Int get() = all.count { it.ownership == Ownership.BORROWED }
}

private data class LibraryData(val books: BookOrder.Sorted, val shelves: List<Shelf>, val links: List<BookShelf>, val ornaments: List<Ornament>)

/** These settings without what the app writes down about the server by itself, once a minute while it is open: nothing on the shelf has to do with that. */
private fun Settings.withoutTheServer(): Settings = copy(
    accessToken = "", refreshToken = "", tokenExpiresAt = 0, helloName = null, publishedHash = "", vaultRevision = 0, vaultHash = "", lastSyncAt = 0,
    loansSeen = false, reports = 0, lastPingDay = 0,
)

/**
 * Shared by the library tab and the lists tab, so picking a list there filters the shelf here. What is shown and which books are chosen is in [saved]: it is there
 * again when somebody comes back to the app after Android has ended it in the background.
 */
class LibraryViewModel(private val container: AppContainer, private val saved: SavedStateHandle = SavedStateHandle()) : ViewModel() {
    private val filter = MutableStateFlow(filterOf(saved[FILTER]))
    private val asked = MutableStateFlow(saved.get<String>(QUERY).orEmpty())

    /** What is looked for. The field it is typed into reads it here: in [state] it comes a little later, and a letter typed meanwhile would be lost. */
    val query: StateFlow<String> = asked.asStateFlow()

    private val settings = container.settings.settings.distinctUntilChanged { old, new -> old.withoutTheServer() == new.withoutTheServer() }

    // To sort is the dearest thing here. It is done away from the main thread, and only when a book or the order has
    // changed: a list and a letter of the search only pick from what is sorted.
    private val order = BookOrder()
    private val sorted = combine(container.library.books, settings.map { it.sort }.distinctUntilChanged()) { books, by -> order.sort(books, by) }.flowOn(Dispatchers.Default)

    private val data = combine(sorted, container.library.shelves, container.library.links, container.library.ornaments) { books, shelves, links, ornaments ->
        LibraryData(books, shelves, links, ornaments)
    }

    val state: StateFlow<LibraryState> = combine(data, settings, filter, asked) { (books, shelves, links, ornaments), settings, filter, query ->
        // A list that was deleted while selected falls back to everything.
        val safeFilter = if (filter is LibraryFilter.OnShelf && shelves.none { it.id == filter.shelfId }) LibraryFilter.All else filter
        LibraryState(
            loading = false,
            all = books.all,
            visible = books.pick(links, safeFilter, query),
            shelves = shelves,
            links = links,
            ornaments = ornaments,
            settings = settings,
            filter = safeFilter,
            query = query,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryState())

    /** Shows the books of [value], all of them: what was looked for before is let go. With [search] it goes on, among these books alone. */
    fun setFilter(value: LibraryFilter, search: Boolean = false) {
        if (!search) setQuery("")
        saved[FILTER] = value.key
        filter.value = value
    }

    fun setQuery(value: String) {
        saved[QUERY] = value
        asked.value = value
    }

    // By the app and not in the scope of this: a phone without room for it is told about there (AppContainer.problems), and here it would close the app.
    fun setViewMode(value: ViewMode) { container.launch { container.settings.setViewMode(value) } }
    fun setSort(value: SortOrder) { container.launch { container.settings.setSort(value) } }

    // ---- several books at once ----

    private val picked = MutableStateFlow(saved.get<LongArray>(CHOSEN)?.toSet())

    /** The books that are chosen while several are being chosen, by their ids, or null. They stay chosen while others are shown. */
    val chosen: StateFlow<Set<Long>?> = picked.asStateFlow()

    /** Begins choosing, with [book] chosen if one is given. Decorating the shelf ends with it. */
    fun beginChoosing(book: Long? = null) {
        open.value = null
        pick { setOfNotNull(book) }
    }

    private inline fun pick(change: (Set<Long>?) -> Set<Long>?) {
        picked.update(change)
        saved[CHOSEN] = picked.value?.toLongArray()
    }

    /** Chooses a book, or lets it go. */
    fun choose(book: Long) = pick { chosen -> chosen?.let { if (book in it) it - book else it + book } }

    /** Chooses everything that is [visible], and once all of that is chosen lets it go. What is out of sight stays as it is. */
    fun chooseAll(visible: Collection<Long>) = pick { chosen -> chosen?.let { if (it.containsAll(visible)) it - visible.toSet() else it + visible } }

    fun endChoosing() = pick { null }

    // ---- the view to decorate the shelf ----

    private val open = MutableStateFlow<Decorating?>(null)

    /** The view to decorate the shelf while it is open, or null. */
    val decorating: StateFlow<Decorating?> = open.asStateFlow()

    /** The tab it was last at, for as long as the app is open. It begins with the wall. */
    private var lastTab = DecorateTab.WALL
    private var looks = 0

    /** Opens the view, or turns it to another [tab]; without one it is at the tab it was last at. */
    fun decorate(tab: DecorateTab = lastTab) {
        lastTab = tab
        endChoosing()
        open.update { it?.copy(tab = tab) ?: Decorating(tab) }
    }

    /** Opens the view for the things on the shelf with this [key], or goes on with that shelf, and looks at it. */
    fun decorateShelf(key: String) {
        lastTab = DecorateTab.SHELF
        // A shelf that is not on the screen is only found among all of them.
        if (!state.value.shows(key)) setFilter(LibraryFilter.All)
        open.value = Decorating(DecorateTab.SHELF, key, LookAt(key, 0, ++looks))
    }

    /** Looks at the place behind so many [books] of a shelf, where something changes. */
    fun lookAt(key: String, books: Int) = open.update { it?.copy(looking = LookAt(key, books, ++looks)) }

    fun closeDecorate() { open.value = null }

    private companion object {
        /** What is kept of it, by these names. */
        const val FILTER = "filter"
        const val QUERY = "query"
        const val CHOSEN = "chosen"
    }
}

/** The one of the app. */
@Composable
fun libraryViewModel(): LibraryViewModel {
    val container = LocalContainer.current
    return viewModel { LibraryViewModel(container, createSavedStateHandle()) }
}
