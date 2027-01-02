package ch.schmidtbit.shelfmark.ui.detail

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.model.tiedDown
import ch.schmidtbit.shelfmark.data.model.withStatus
import ch.schmidtbit.shelfmark.data.model.withStatusOf
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.labelRes
import ch.schmidtbit.shelfmark.ui.paper.DeskPage
import ch.schmidtbit.shelfmark.ui.paper.FollowsList
import ch.schmidtbit.shelfmark.ui.paper.LeatherButton
import ch.schmidtbit.shelfmark.ui.paper.MarkerButton
import ch.schmidtbit.shelfmark.ui.paper.Paper
import ch.schmidtbit.shelfmark.ui.paper.PaperDialog
import ch.schmidtbit.shelfmark.ui.paper.PaperTheme
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.util.Dates
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The four pages behind the tabs. */
private const val OVERVIEW = 0
private const val READING = 1
private const val QUOTES = 2

/** What the library says to the question for a book. Until it has said anything there is no answer; an answer without a [book] is that there is none, or none any more. */
internal data class Answer(val book: Book?)

/**
 * The page of a book: the book itself, open on the desk. Four paper tabs behind its page lead to what there is about it, to how it was read, to the passages
 * that were kept and to the notes stuck into it.
 */
@Composable
fun BookScreen(
    bookId: Long,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onAddQuote: () -> Unit,
    onEditQuote: (Long) -> Unit,
    onTimer: () -> Unit,
) {
    val container = LocalContainer.current
    val library = container.library
    val answer by remember(bookId) { library.book(bookId).map(::Answer) }.collectAsStateWithLifecycle(initialValue = null)
    val shelves by library.shelves.collectAsStateWithLifecycle(initialValue = null)
    val links by remember(bookId) { library.linksOf(bookId) }.collectAsStateWithLifecycle(initialValue = null)
    val quotes by remember(bookId) { library.quotesOf(bookId) }.collectAsStateWithLifecycle(initialValue = null)
    val sessions by remember(bookId) { library.sessionsOf(bookId) }.collectAsStateWithLifecycle(initialValue = null)
    val notes by remember(bookId) { library.notesOf(bookId) }.collectAsStateWithLifecycle(initialValue = null)
    val purchases by remember(bookId) { library.purchasesOf(bookId) }.collectAsStateWithLifecycle(initialValue = null)
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
    val loans by container.social.loans.collectAsStateWithLifecycle(initialValue = emptyList())

    val book = answer?.book
    var tab by rememberSaveable { mutableIntStateOf(OVERVIEW) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var logging by rememberSaveable { mutableStateOf(false) }

    // Deleted on another device while it lies open here: back to where the reader came from, as the form of a book that is gone does.
    val gone = answer != null && book == null
    LaunchedEffect(gone) { if (gone) onBack() }

    // Edits are applied to the stored book, not to the copy on screen, which may lag a moment behind.
    fun change(edit: (Book) -> Book) { container.launch { library.modify(bookId, edit) } }

    // One tap on a list restarts a read or counts another one. For a few seconds it can be taken back.
    val snackbar = remember { SnackbarHostState() }
    val screen = rememberCoroutineScope()
    val context = LocalContext.current
    fun move(status: ReadingStatus) {
        container.launch {
            val before = library.getBook(bookId)?.takeIf { it.status != status } ?: return@launch
            library.modify(bookId) { it.withStatus(status, Dates.today()) }
            screen.launch {
                // A second move while the first can still be taken back: the offer is for the latest one.
                snackbar.currentSnackbarData?.dismiss()
                val answer = snackbar.showSnackbar(
                    message = context.getString(R.string.book_status_changed, context.getString(status.labelRes())),
                    actionLabel = context.getString(R.string.action_undo),
                    // Long enough to see what happened, short enough not to lie over the page for long.
                    duration = SnackbarDuration.Short,
                )
                if (answer == SnackbarResult.ActionPerformed) container.launch { library.modify(bookId) { it.withStatusOf(before) } }
            }
        }
    }

    // The offer belongs to this page. When a swipe from the edge starts to take the page away,
    // it is put away: it must not stay behind where the page was.
    val backEvents = LocalNavigationEventDispatcherOwner.current?.navigationEventDispatcher
    LaunchedEffect(backEvents) {
        backEvents?.transitionState?.collect { if (it is NavigationEventTransitionState.InProgress) snackbar.currentSnackbarData?.dismiss() }
    }

    // What a page is mainly there for hangs at its lower right: writing down what was read, and marking a passage.
    val action: (@Composable () -> Unit)? = when {
        book == null -> null
        tab == READING -> ({ LeatherButton(onClick = { logging = true }, modifier = Modifier.testTag("logSession")) { Text(stringResource(R.string.session_log)) } })
        tab == QUOTES -> ({ MarkerButton(text = { Text(stringResource(R.string.quote_add)) }, onClick = onAddQuote, modifier = Modifier.testTag("addQuote")) })
        else -> null
    }
    val note = rememberNoteWriting(bookId)
    var unlogging by rememberSaveable { mutableStateOf<Long?>(null) }
    val dialogs = rememberOverviewDialogs()
    val state = rememberLazyListState()

    DeskPage(title = book?.title.orEmpty(), back = onBack, action = action, messages = snackbar, titled = book != null) { covered ->
        // The page is laid out once all that belongs on it is there. Laid out with less it would forget the place the reader comes back to.
        val there = when (tab) {
            OVERVIEW -> shelves != null && links != null && purchases != null
            READING -> sessions != null
            QUOTES -> quotes != null
            else -> notes != null
        }
        if (book == null || !there) return@DeskPage
        FollowsList(state)
        // While somebody writes on the page it ends at the keyboard, so that the line that is written on is always in sight. A dialog has a window of its own: what is written there
        // moves nothing here.
        var writing by remember { mutableStateOf(false) }
        val keyboard = if (writing) WindowInsets.ime.asPaddingValues().calculateBottomPadding() else 0.dp
        PaperTheme(Paper.BOOK) {
            OpenBook(state, covered.calculateTopPadding())
            LazyColumn(Modifier.fillMaxSize().padding(bottom = keyboard).onFocusChanged { writing = it.hasFocus }.testTag(if (tab == OVERVIEW) "bookOverview" else "bookPage"), state) {
                item(key = "top") {
                    BookTop(
                        under = covered.calculateTopPadding(),
                        tabs = listOf(
                            stringResource(R.string.book_tab_overview) to 0,
                            stringResource(R.string.book_tab_reading) to 0,
                            stringResource(R.string.book_tab_quotes) to quotes.orEmpty().size,
                            stringResource(R.string.book_tab_notes) to notes.orEmpty().size,
                        ),
                        open = tab,
                        onOpen = { tab = it },
                    ) {
                        if (tab == OVERVIEW) TitleBlock(book, onFavourite = { change { it.copy(favorite = !it.favorite) } }, onEdit = onEdit, onDelete = { confirmDelete = true })
                        else RunningTitle(book.title, book.authors)
                    }
                }
                when (tab) {
                    OVERVIEW -> overview(
                        OverviewOf(book, shelves.orEmpty(), links.orEmpty(), purchases.orEmpty(), loans, faceOutReading = settings?.faceOutReading ?: false, reader = settings?.profileName.orEmpty()),
                        dialogs, onChange = ::change, onMove = ::move, onLog = { logging = true },
                    )
                    READING -> reading(book, sessions.orEmpty(), settings?.minutesPerPage ?: 1.5f, onTimer = onTimer, onDelete = { unlogging = it.id })
                    QUOTES -> passages(book, quotes.orEmpty(), onEditQuote)
                    else -> notes(notes.orEmpty(), note)
                }
                item(key = "foot") { PageFoot((covered.calculateBottomPadding() - keyboard).coerceAtLeast(0.dp)) }
            }
        }
    }

    if (book == null) return
    OverviewDialogs(book, dialogs, ::change)
    NoteDialogs(note)
    sessions.orEmpty().firstOrNull { it.id == unlogging }?.let { session -> DeleteSession(session, onDone = { unlogging = null }) }
    if (logging) {
        LogSessionDialog(
            book = book,
            presetMinutes = null,
            onDismiss = { logging = false },
            onSave = { session ->
                logging = false
                container.launch { library.logSession(session) }
            },
        )
    }
    if (confirmDelete) DeleteBook(book, tiedDown = book.tiedDown(loans), onDismiss = { confirmDelete = false }) {
        confirmDelete = false
        container.launch { library.deleteBook(book.id) }
        onBack()
    }
}

/** Asks before a book is deleted, or says why it cannot be: a book that belongs to a loan stays until that is over. */
@Composable
private fun DeleteBook(book: Book, tiedDown: Boolean, onDismiss: () -> Unit, onDelete: () -> Unit) {
    if (tiedDown) {
        PaperDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.book_delete)) },
            text = { Text(stringResource(R.string.book_delete_loan)) },
            confirmButton = { Word(onClick = onDismiss) { Text(stringResource(R.string.action_ok)) } },
            modifier = Modifier.testTag("deleteRefused"),
        )
        return
    }
    PaperDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.book_delete_title)) },
        text = { Text(stringResource(R.string.book_delete_text, book.title)) },
        confirmButton = { Word(onClick = onDelete, modifier = Modifier.testTag("deleteBookYes")) { Text(stringResource(R.string.action_delete)) } },
        dismissButton = { Word(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
        modifier = Modifier.testTag("deleteBook"),
    )
}
