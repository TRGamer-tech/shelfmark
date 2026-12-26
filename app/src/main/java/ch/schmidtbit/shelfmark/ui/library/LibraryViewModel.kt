package ch.schmidtbit.shelfmark.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
import ch.schmidtbit.shelfmark.ui.components.LookAt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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

private data class LibraryData(val books: List<Book>, val shelves: List<Shelf>, val links: List<BookShelf>, val ornaments: List<Ornament>)

/** Shared by the library tab and the lists tab, so picking a list there filters the shelf here. */
class LibraryViewModel(private val container: AppContainer) : ViewModel() {
    private val filter = MutableStateFlow<LibraryFilter>(LibraryFilter.All)
    private val query = MutableStateFlow("")

    private val data = combine(container.library.books, container.library.shelves, container.library.links, container.library.ornaments) { books, shelves, links, ornaments ->
        LibraryData(books, shelves, links, ornaments)
    }

    val state: StateFlow<LibraryState> = combine(data, container.settings.settings, filter, query) { (books, shelves, links, ornaments), settings, filter, query ->
        // A list that was deleted while selected falls back to everything.
        val safeFilter = if (filter is LibraryFilter.OnShelf && shelves.none { it.id == filter.shelfId }) LibraryFilter.All else filter
        LibraryState(
            loading = false,
            all = books,
            visible = LibraryLogic.apply(books, links, safeFilter, query, settings.sort),
            shelves = shelves,
            links = links,
            ornaments = ornaments,
            settings = settings,
            filter = safeFilter,
            query = query,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryState())

    fun setFilter(value: LibraryFilter) { filter.value = value }
    fun setQuery(value: String) { query.value = value }
    fun setViewMode(value: ViewMode) { viewModelScope.launch { container.settings.setViewMode(value) } }
    fun setSort(value: SortOrder) { viewModelScope.launch { container.settings.setSort(value) } }

    // ---- several books at once ----

    private val picked = MutableStateFlow<Set<Long>?>(null)

    /** The books that are chosen while several are being chosen, by their ids, or null. They stay chosen while others are shown. */
    val chosen: StateFlow<Set<Long>?> = picked.asStateFlow()

    /** Begins choosing, with [book] chosen if one is given. Decorating the shelf ends with it. */
    fun beginChoosing(book: Long? = null) {
        open.value = null
        picked.value = setOfNotNull(book)
    }

    /** Chooses a book, or lets it go. */
    fun choose(book: Long) = picked.update { chosen -> chosen?.let { if (book in it) it - book else it + book } }

    /** Chooses everything that is [visible], and once all of that is chosen lets it go. What is out of sight stays as it is. */
    fun chooseAll(visible: Collection<Long>) = picked.update { chosen -> chosen?.let { if (it.containsAll(visible)) it - visible.toSet() else it + visible } }

    fun endChoosing() { picked.value = null }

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
        if (!state.value.shows(key)) {
            query.value = ""
            filter.value = LibraryFilter.All
        }
        open.value = Decorating(DecorateTab.SHELF, key, LookAt(key, 0, ++looks))
    }

    /** Looks at the place behind so many [books] of a shelf, where something changes. */
    fun lookAt(key: String, books: Int) = open.update { it?.copy(looking = LookAt(key, books, ++looks)) }

    fun closeDecorate() { open.value = null }
}
