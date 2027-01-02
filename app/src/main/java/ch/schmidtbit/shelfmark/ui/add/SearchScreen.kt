@file:OptIn(ExperimentalMaterial3Api::class)

package ch.schmidtbit.shelfmark.ui.add

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import ch.schmidtbit.shelfmark.AppContainer
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.cart.Cart
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.model.withDefaultsFor
import ch.schmidtbit.shelfmark.data.remote.BookLookup
import ch.schmidtbit.shelfmark.data.remote.Found
import ch.schmidtbit.shelfmark.data.remote.RemoteBook
import ch.schmidtbit.shelfmark.ui.components.BookCover
import ch.schmidtbit.shelfmark.ui.containerViewModel
import ch.schmidtbit.shelfmark.ui.paper.CardOver
import ch.schmidtbit.shelfmark.ui.paper.DeskPage
import ch.schmidtbit.shelfmark.ui.paper.FieldIcon
import ch.schmidtbit.shelfmark.ui.paper.Paper
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.RuledField
import ch.schmidtbit.shelfmark.ui.paper.Slip
import ch.schmidtbit.shelfmark.ui.paper.SmallHeading
import ch.schmidtbit.shelfmark.ui.paper.TurningPages
import ch.schmidtbit.shelfmark.ui.paper.Typed
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.util.Dates
import ch.schmidtbit.shelfmark.util.Isbn
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class SearchUiState(
    val query: String = "",
    val results: List<RemoteBook> = emptyList(),
    /** Counts the searches that brought something. Hits that come later belong to the same answer. */
    val answer: Int = 0,
    val loading: Boolean = false,
    /** True while the list holds quick suggestions for a half-typed query. */
    val suggestions: Boolean = false,
    val failed: Boolean = false,
    /** True once a search has finished, so "nothing found" is only shown after really looking. */
    val searched: Boolean = false,
    val preview: RemoteBook? = null,
    /** How many books for adults the search left out. */
    val hidden: Int = 0,
    /** The age is asked for: because of what was left out, or because of one book, [askedFor]. */
    val asking: Boolean = false,
    val askedFor: RemoteBook? = null,
)

class SearchViewModel(private val container: AppContainer, initialQuery: String) : ViewModel() {
    var state by mutableStateOf(SearchUiState(query = initialQuery))
        private set
    private var job: Job? = null
    /** Whether the reader took hold of the list. Then nothing in it changes its place any more. */
    private var touched = false
    private var adding = false
    private var enrichJob: Job? = null
    private val lang: String get() = Locale.getDefault().language.ifBlank { "en" }

    init {
        if (initialQuery.isNotBlank()) submit()
    }

    /** Called on every keystroke: after a short pause the catalogues are asked for suggestions. */
    fun onQueryChange(text: String) {
        state = state.copy(query = text, failed = false)
        job?.cancel()
        if (text.trim().length < MIN_CHARS) {
            state = state.copy(results = emptyList(), hidden = 0, loading = false, searched = false)
            return
        }
        job = viewModelScope.launch {
            delay(TYPING_PAUSE_MS)
            run(partial = true, limit = FEW)
        }
    }

    /** The full search, when the user presses the search key. */
    fun submit() {
        job?.cancel()
        if (state.query.isBlank()) return
        job = viewModelScope.launch { run(partial = false, limit = MANY) }
    }

    /** The reader has scrolled or tapped: from now on the hits stay where they are. */
    fun takeHold() { touched = true }

    private suspend fun run(partial: Boolean, limit: Int) {
        val query = state.query.trim()
        state = state.copy(loading = true, failed = false)
        try {
            val isbn = Isbn.to13(query)
            val adults = container.settings.current().adultBooks
            // The first hits are there in a third of a second and are shown then. What the slower catalogues add goes below them, and the best order of all comes with the
            // last answer, unless somebody is reading the list already.
            var begun = false
            fun show(found: Found, last: Boolean) {
                if (!begun && !last && found.books.isEmpty()) return
                val first = !begun
                if (first) touched = false
                begun = true
                state = state.copy(
                    results = if (first || (last && !touched)) found.books else BookLookup.below(state.results, found, limit),
                    answer = if (first) state.answer + 1 else state.answer,
                    hidden = found.hidden, loading = !last, suggestions = partial && isbn == null, searched = last,
                )
            }
            val found = if (isbn == null) container.lookup.find(query, limit, lang, partial, adults) { show(it, last = false) } else {
                val book = container.lookup.byIsbn(isbn, lang)
                if (book != null && book.adult && !adults) Found(emptyList(), hidden = 1) else Found(listOfNotNull(book))
            }
            show(found, last = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            state = state.copy(loading = false, failed = true, searched = true)
        }
    }

    /** Opens the preview and quietly fetches the blurb and binding the result list did not carry. */
    fun preview(book: RemoteBook?) {
        enrichJob?.cancel()
        if (book != null) takeHold()
        state = state.copy(preview = book)
        if (book == null || book.isbn.isBlank() || book.description.isNotBlank()) return
        enrichJob = viewModelScope.launch {
            val detail = runCatching { withTimeoutOrNull(8_000) { container.lookup.byIsbn(book.isbn, lang) } }.getOrNull() ?: return@launch
            if (state.preview?.isbn != book.isbn) return@launch
            state = if (detail.adult && !container.settings.current().adultBooks) {
                // The other catalogues know more than the search did: it is a book for adults.
                state.copy(preview = null, results = state.results - book, hidden = state.hidden + 1, asking = true, askedFor = book)
            } else {
                // The title and authors the user picked stay, only the gaps are filled.
                state.copy(preview = state.preview?.fillFrom(detail.copy(coverUrl = "")))
            }
        }
    }

    /** Asks for the age, to show the books that were left out. */
    fun askAge() {
        state = state.copy(asking = true, askedFor = null)
    }

    fun notAsked() {
        state = state.copy(asking = false, askedFor = null)
    }

    /** Somebody who is 18 sees them from now on: the search is done again, and the book that was asked about is opened. */
    fun grownUp() {
        val book = state.askedFor
        notAsked()
        job?.cancel()
        job = viewModelScope.launch {
            container.launch { container.settings.setAdultBooks(true) }.join()
            if (book != null) preview(book)
            if (state.query.trim().length >= MIN_CHARS) run(state.suggestions, if (state.suggestions) FEW else MANY)
        }
    }

    fun libraryFlow() = container.library.books

    /** The book of the [library] that this hit is. All of them are looked at, a few thousand in a large library, so the thread that draws does not do it. */
    suspend fun existing(book: RemoteBook, library: List<Book>): Long? = withContext(Dispatchers.Default) {
        val title = RemoteBook.normalise(book.title)
        val author = RemoteBook.normalise(book.authors.firstOrNull().orEmpty())
        library.firstOrNull { owned ->
            (book.isbn.isNotBlank() && owned.isbn == book.isbn) ||
                (RemoteBook.normalise(owned.title) == title && RemoteBook.normalise(owned.authors.substringBefore(',')) == author)
        }?.id
    }

    fun add(book: RemoteBook, status: ReadingStatus, onAdded: (Long) -> Unit) {
        // A second tap before the first is through is not a second book.
        if (adding) return
        adding = true
        container.launch {
            try {
                val id = container.library.addBook(book.toBook().withDefaultsFor(status, Dates.today()))
                container.findCoverLater(id)
                onAdded(id)
            } finally {
                adding = false
            }
        }
    }

    fun cart() = container.cart.cart

    /**
     * The button of a result and of the preview: onto the book cart, or off it again. A list
     * chosen in the preview is the book's own, for it and not for the others on the cart.
     */
    fun toggleCart(book: RemoteBook, status: ReadingStatus = ReadingStatus.NONE) {
        takeHold()
        container.launch { container.cart.change { it.toggle(book.toBook(), status) } }
    }

    companion object {
        const val MIN_CHARS = 3
        /** How many hits are asked for: while somebody is typing, and when they want to see them all. */
        const val FEW = 8
        const val MANY = 30
        const val TYPING_PAUSE_MS = 450L
    }
}

@Composable
fun SearchScreen(
    initialQuery: String,
    onBack: () -> Unit,
    onOpenBook: (Long) -> Unit,
    onManual: (Book) -> Unit,
    onScan: () -> Unit,
    onOpenCart: () -> Unit = {},
) {
    // What was typed is there again after Android ended the app behind the reader's back, and it is looked for once more.
    var kept by rememberSaveable { mutableStateOf(initialQuery) }
    val viewModel = containerViewModel { SearchViewModel(it, kept) }
    val state = viewModel.state
    SideEffect { kept = state.query }
    val library by remember { viewModel.libraryFlow() }.collectAsStateWithLifecycle(initialValue = emptyList())
    val cart by remember { viewModel.cart() }.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // Ready to type, and not in the way of the hits when the reader comes back to them.
    LaunchedEffect(Unit) { if (state.query.isBlank()) focus.requestFocus() }

    val title = stringResource(R.string.search_title)
    DeskPage(title, back = onBack) { padding ->
        // A new answer is read from its first book. Without this the list would keep the place of
        // whatever stood at its top before, the hint for instance, and the best hits would lie above the screen.
        // Only for an answer that is new, not for the hits that are added to it, nor for the same one after the phone was turned.
        val list = rememberLazyListState()
        var answered by rememberSaveable { mutableIntStateOf(state.answer) }
        LaunchedEffect(state.answer) {
            if (state.answer != answered) {
                answered = state.answer
                list.scrollToItem(0)
            }
        }
        LaunchedEffect(list) { list.interactionSource.interactions.collect { if (it is DragInteraction.Start) viewModel.takeHold() } }
        // The hits go under the card with the search line, which stays where it is.
        CardOver(
            padding,
            card = {
                RuledField(
                    value = state.query,
                    onValueChange = viewModel::onQueryChange,
                    placeholder = stringResource(R.string.search_hint),
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (state.query.isNotEmpty()) FieldIcon(Icons.Rounded.Close, stringResource(R.string.action_clear)) { viewModel.onQueryChange("") }
                        else FieldIcon(Icons.Rounded.QrCodeScanner, stringResource(R.string.add_scan), onScan)
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); viewModel.submit() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("searchField"),
                )
                Said(
                    when {
                        state.loading -> stringResource(R.string.search_running)
                        state.failed -> stringResource(R.string.search_failed)
                        state.results.isNotEmpty() -> state.results.size.let { pluralStringResource(if (state.suggestions) R.plurals.search_hits_suggested else R.plurals.search_hits, it, it) }
                        state.hidden > 0 -> pluralStringResource(R.plurals.adult_hidden, state.hidden, state.hidden)
                        state.searched -> stringResource(R.string.search_nothing)
                        else -> ""
                    },
                )
                // What the list below it is, and whether more of it is being looked for. It has a place of its own, so that nothing jumps.
                Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (state.results.isNotEmpty()) SmallHeading(stringResource(if (state.suggestions) R.string.search_suggestions else R.string.search_results))
                    Spacer(Modifier.weight(1f))
                    if (state.loading) TurningPages(Modifier.padding(end = 8.dp), wide = 32.dp)
                    if (state.results.isNotEmpty() && state.suggestions) {
                        Word(onClick = { keyboard?.hide(); viewModel.submit() }, modifier = Modifier.offset(x = 8.dp).testTag("searchAll")) { Text(stringResource(R.string.search_show_all)) }
                    }
                }
            },
        ) { above, below ->
            LazyColumn(
                Modifier.fillMaxSize().testTag("searchResults"), list,
                // The bar of the cart lies over the lower end.
                PaddingValues(top = above + 10.dp, bottom = below + if (cart.count > 0) 84.dp else 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                itemsIndexed(state.results, key = { index, book -> "$index-${book.title}-${book.isbn}" }) { _, book ->
                    val owned = library.any { it.isbn.isNotBlank() && it.isbn == book.isbn }
                    val onCart = cart.entryOf(book.toBook()) != null
                    ResultCard(book, owned, onCart, onToggleCart = { viewModel.toggleCart(book) }) { keyboard?.hide(); viewModel.preview(book) }
                }
                item(key = "footer") {
                    Slip(Modifier.padding(horizontal = 14.dp).widthIn(max = 520.dp).fillMaxWidth(), padding = PaddingValues(start = 18.dp, top = 16.dp, end = 18.dp, bottom = 6.dp), toRead = true) {
                        Column(Modifier.fillMaxWidth()) {
                            val inks = inks()
                            when {
                                state.failed -> Text(stringResource(R.string.search_failed), color = inks.red, style = MaterialTheme.typography.bodyLarge)
                                // Books for adults are never left out without a word.
                                state.hidden > 0 -> Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(pluralStringResource(R.plurals.adult_hidden, state.hidden, state.hidden), Modifier.weight(1f).testTag("adultsHidden"), style = MaterialTheme.typography.bodyLarge, color = inks.soft)
                                    Word(onClick = { keyboard?.hide(); viewModel.askAge() }, modifier = Modifier.offset(x = 8.dp).testTag("adultsShow")) { Text(stringResource(R.string.library_show)) }
                                }
                                state.searched && state.results.isEmpty() && !state.loading -> Text(stringResource(R.string.search_nothing), style = MaterialTheme.typography.bodyLarge)
                                state.results.isEmpty() -> Text(stringResource(R.string.search_intro), style = MaterialTheme.typography.bodyLarge, color = inks.soft)
                            }
                            // Old editions without a catalogue entry can always be typed in.
                            Word(
                                onClick = { onManual(Book(title = state.query.trim().takeIf { Isbn.to13(it) == null }.orEmpty(), isbn = Isbn.to13(state.query).orEmpty())) },
                                modifier = Modifier.align(Alignment.End).offset(x = 8.dp).testTag("manualEntry"),
                            ) { Text(stringResource(R.string.search_manual)) }
                        }
                    }
                }
            }
        }
        CartBar(onOpenCart, Modifier.align(Alignment.BottomCenter).padding(bottom = padding.calculateBottomPadding()))
    }

    if (state.asking) AgeQuestion(onYes = viewModel::grownUp, onDismiss = viewModel::notAsked, found = state.askedFor != null)

    state.preview?.let { book ->
        var existingId by remember(book.title, book.isbn) { mutableStateOf<Long?>(null) }
        LaunchedEffect(book.title, book.isbn, library) { existingId = viewModel.existing(book, library) }
        PreviewSheet(
            book = book,
            existingId = existingId,
            onDismiss = { viewModel.preview(null) },
            onAdd = { status -> viewModel.add(book, status) { id -> viewModel.preview(null); onOpenBook(id) } },
            onEditFirst = { status -> viewModel.preview(null); onManual(book.toBook().copy(status = status)) },
            onOpenExisting = { id -> viewModel.preview(null); onOpenBook(id) },
            onCart = cart.entryOf(book.toBook()) != null,
            onToggleCart = { status -> viewModel.toggleCart(book, status); viewModel.preview(null) },
        )
    }
}

/** What became of the search, in a word, for whoever hears the page instead of seeing it. The list itself would be read out from end to end, over what is being typed. */
@Composable
private fun Said(words: String) = Spacer(
    Modifier.size(1.dp).semantics {
        liveRegion = LiveRegionMode.Polite
        text = AnnotatedString(words)
    }.testTag("searchSaid"),
)

/** A hit as a card of a catalogue: what it is, whether it is on the shelf already, and a plus in red pencil that puts it on the cart. */
@Composable
private fun ResultCard(book: RemoteBook, owned: Boolean, onCart: Boolean, onToggleCart: () -> Unit, onClick: () -> Unit) {
    val inks = inks()
    Slip(Modifier.padding(horizontal = 14.dp).widthIn(max = 520.dp).fillMaxWidth(), Paper.CARD, corner = 5.dp, toRead = true) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 12.dp, top = 11.dp, end = 4.dp, bottom = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            // Result lists load the medium sized cover, the large one is kept for the library.
            BookCover(book.title, "", book.coverUrl.replace("-L.jpg", "-M.jpg").ifBlank { null }, Modifier.width(44.dp), cornerRadius = 2.dp, elevation = 2.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(book.title, color = inks.ink, style = Print(17f, 20f, weight = 600), maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (book.authors.isNotEmpty()) Text(book.authorLine, color = inks.soft, style = Print(15f, 18f, italic = true), maxLines = 1, overflow = TextOverflow.Ellipsis)
                val meta = book.metaLine()
                if (meta.isNotBlank()) Text(meta, Modifier.padding(top = 2.dp), color = inks.soft, style = Typed(11.5f, 15f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (owned) Text(stringResource(R.string.add_already_in_library), Modifier.padding(top = 2.dp), color = inks.green, style = Print(14f, 17f, weight = 600))
            }
            // Several books of one search, one tap each: a series is found once and put on the cart volume by volume.
            CartToggle(onCart, onToggleCart, Modifier.testTag("cartToggle_" + Cart.keyOf(book.toBook())))
        }
    }
}
