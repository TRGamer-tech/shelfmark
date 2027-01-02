package ch.schmidtbit.shelfmark.ui.add

import android.os.SystemClock
import android.widget.Toast
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import ch.schmidtbit.shelfmark.AppContainer
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.cart.ShelfCheck
import ch.schmidtbit.shelfmark.data.importer.CsvImporter
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.model.withDefaultsFor
import ch.schmidtbit.shelfmark.data.remote.RemoteBook
import ch.schmidtbit.shelfmark.ui.camera.CameraPreview
import ch.schmidtbit.shelfmark.ui.camera.IsbnAnalyzer
import ch.schmidtbit.shelfmark.ui.camera.LightSwitch
import ch.schmidtbit.shelfmark.ui.camera.PicturePage
import ch.schmidtbit.shelfmark.ui.containerViewModel
import ch.schmidtbit.shelfmark.ui.edit.IsbnField
import ch.schmidtbit.shelfmark.ui.paper.PaperDialog
import ch.schmidtbit.shelfmark.ui.paper.Slip
import ch.schmidtbit.shelfmark.ui.paper.TickLine
import ch.schmidtbit.shelfmark.ui.paper.TurningPages
import ch.schmidtbit.shelfmark.ui.paper.Typed
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.util.Dates
import ch.schmidtbit.shelfmark.util.Isbn
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

sealed interface ScanState {
    data object Scanning : ScanState
    data class Looking(val isbn: String) : ScanState
    data class Found(val book: RemoteBook, val existingId: Long?) : ScanState
    data class NotFound(val isbn: String) : ScanState
    /** A book for adults, and nobody has said yet to be 18. */
    data class ForAdults(val isbn: String) : ScanState
    data class Failed(val isbn: String) : ScanState
}

/**
 * What the scanner did with a book while it puts every book straight onto the cart. Each
 * scan is a note of its own, also the same one twice: [at] tells them apart.
 */
data class CartNote(val kind: Kind, val title: String, val at: Long = System.nanoTime()) {
    enum class Kind { PUT, TWICE, HERE }
}

class ScanViewModel(private val container: AppContainer) : ViewModel() {
    var state by mutableStateOf<ScanState>(ScanState.Scanning)
        private set

    /** Id and title of the book that was just added, for the confirmation bar. */
    var lastAdded by mutableStateOf<Pair<Long, String>?>(null)
        private set

    /** What happened to the last book scanned straight onto the cart. */
    var cartNote by mutableStateOf<CartNote?>(null)
        private set

    val straight = container.cart.straight
    val cart = container.cart.cart

    /** The numbers that are being looked up while a pile of books is scanned. The scanner does not wait for them. */
    val looking = mutableStateListOf<String>()
    private val turn = Semaphore(AT_ONCE)

    /** What has to be asked about a pile: books that no catalogue knows, and those for adults. It waits until nothing is being looked up. */
    private val questions = ArrayDeque<ScanState>()

    /** When each number was in front of the camera last. */
    private val seen = HashMap<String, Long>()
    private var adding = false

    /** Told which books of a pile did not get onto the cart without anybody having been asked about them, because the scanner was left before. */
    var onLeft: (isbns: List<String>) -> Unit = {}
    private val missed = ArrayList<String>()
    private var left = false

    fun setStraight(on: Boolean) {
        container.launch { container.cart.setStraight(on) }
    }

    /**
     * Called for every barcode the camera sees, which is many times a second for as long as a book is held there. That is one scan: the same number counts again only
     * once it was out of sight for a moment. Says whether this is a new one.
     */
    fun onSeen(raw: String): Boolean {
        val isbn = Isbn.to13(raw) ?: return false
        val now = SystemClock.elapsedRealtime()
        val last = seen[isbn]
        if (last != null && now - last < OUT_OF_SIGHT_MS) {
            seen[isbn] = now
            return false
        }
        if (state != ScanState.Scanning) return false
        seen[isbn] = now
        onIsbn(isbn)
        return true
    }

    /** One number, from the camera or typed. Ignored while a result is open. */
    fun onIsbn(raw: String) {
        if (state != ScanState.Scanning) return
        val isbn = Isbn.to13(raw) ?: return
        if (straight.value) {
            ontoThePile(isbn)
            return
        }
        state = ScanState.Looking(isbn)
        viewModelScope.launch {
            val owned = container.library.findByIsbn(isbn)
            if (owned != null) {
                state = ScanState.Found(owned.toRemote(), owned.id)
                return@launch
            }
            state = try {
                val found = container.lookup.byIsbn(isbn, Locale.getDefault().language.ifBlank { "en" })
                when {
                    found == null -> ScanState.NotFound(isbn)
                    leftOut(found) -> ScanState.ForAdults(isbn)
                    // It may stand on the shelf without its number, as from a list of another app. One with another number is another edition, which can be added.
                    else -> ScanState.Found(
                        found, container.library.allBooks().let { books -> books.getOrNull(CsvImporter.Index(books).find(found.toBook())) }?.takeIf { it.isbn.isBlank() || it.isbn == isbn }?.id,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ScanState.Failed(isbn)
            }
        }
    }

    /**
     * A pile of books, one after the other. The number goes on a list and is looked up behind the scanner, which is ready for the next book at once. That goes on also when
     * the scanner is left with the last book of the pile.
     */
    private fun ontoThePile(isbn: String) {
        if (isbn in looking) return
        looking += isbn
        container.launch {
            val question = try {
                turn.withPermit { ontoTheCart(isbn) }
            } finally {
                looking -= isbn
            }
            if (question != null) {
                if (left) missed += isbn else questions += question
            }
            if (left) sayWhatIsMissing() else askNext()
        }
    }

    private fun sayWhatIsMissing() {
        if (looking.isNotEmpty() || missed.isEmpty()) return
        onLeft(missed.toList())
        missed.clear()
    }

    private fun askNext() {
        if (looking.isEmpty() && state == ScanState.Scanning) questions.removeFirstOrNull()?.let { state = it }
    }

    /**
     * The book that was found goes onto the cart. One that is on the shelf or on the cart already is not put there twice, and the reader is told. What has to be asked
     * about comes back.
     */
    private suspend fun ontoTheCart(isbn: String): ScanState? {
        val owned = container.library.findByIsbn(isbn)
        val waiting = cart.value.items.firstOrNull { it.book.isbn == isbn }
        if (owned != null || waiting != null) {
            cartNote = if (owned != null) CartNote(CartNote.Kind.HERE, owned.title) else CartNote(CartNote.Kind.TWICE, waiting!!.book.title)
            return null
        }
        val found = try {
            container.lookup.byIsbn(isbn, Locale.getDefault().language.ifBlank { "en" })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return ScanState.Failed(isbn)
        } ?: return ScanState.NotFound(isbn)
        if (leftOut(found)) return ScanState.ForAdults(isbn)
        val book = found.toBook()
        cartNote = when {
            // Another edition of it, or the same title by the same author, as the cart itself counts.
            ShelfCheck(container.library.allBooks()).alreadyHere(book) -> CartNote(CartNote.Kind.HERE, found.title)
            cart.value.entryOf(book) != null -> CartNote(CartNote.Kind.TWICE, found.title)
            else -> {
                container.cart.change { it.put(book) }
                CartNote(CartNote.Kind.PUT, found.title)
            }
        }
        return null
    }

    override fun onCleared() {
        left = true
        // The one that is asked about now as well: with the cart in front of the scanner nobody has seen it.
        val asked = if (straight.value) listOf(state) + questions else questions.toList()
        asked.mapNotNullTo(missed) { question ->
            when (question) {
                is ScanState.NotFound -> question.isbn
                is ScanState.Failed -> question.isbn
                is ScanState.ForAdults -> question.isbn
                else -> null
            }
        }
        sayWhatIsMissing()
    }

    private suspend fun leftOut(book: RemoteBook) = book.adult && !container.settings.current().adultBooks

    /** Whoever scans it is 18: books for adults are shown from now on, and this one is looked up again. */
    fun grownUp(isbn: String) {
        viewModelScope.launch {
            container.launch { container.settings.setAdultBooks(true) }.join()
            // That is an answer for all of the pile.
            val others = questions.filterIsInstance<ScanState.ForAdults>()
            questions.removeAll(others)
            retry(isbn)
            others.forEach { onIsbn(it.isbn) }
        }
    }

    /** The button of the preview: onto the cart with the list chosen there, or off it again. Then the next book. */
    fun toggleCart(book: RemoteBook, status: ReadingStatus) {
        container.launch { container.cart.change { it.toggle(book.toBook(), status) } }
        resume()
    }

    fun retry(isbn: String) {
        state = ScanState.Scanning
        onIsbn(isbn)
        if (!straight.value) return
        // Without a connection every book of the pile failed, not this one alone.
        val others = questions.filterIsInstance<ScanState.Failed>()
        questions.removeAll(others)
        others.forEach { onIsbn(it.isbn) }
    }

    /** The scanner goes on, unless there is something else to ask about. */
    fun resume() {
        state = ScanState.Scanning
        askNext()
    }

    fun add(book: RemoteBook, status: ReadingStatus) {
        // A second tap before the first is through is not a second book.
        if (adding) return
        adding = true
        container.launch {
            try {
                val id = container.library.addBook(book.toBook().withDefaultsFor(status, Dates.today()))
                container.findCoverLater(id)
                lastAdded = id to book.title
                resume()
            } finally {
                adding = false
            }
        }
    }

    private fun Book.toRemote() = RemoteBook(
        title = title,
        subtitle = subtitle,
        authors = authors.split(',').map { it.trim() }.filter { it.isNotEmpty() },
        isbn = isbn,
        publisher = publisher,
        year = publishedYear,
        pageCount = pageCount,
        description = description,
        coverUrl = coverUrl,
        language = language,
        format = format,
    )

    private companion object {
        /** A barcode that was not seen for so long was taken away. */
        const val OUT_OF_SIGHT_MS = 1_500L

        /** So many numbers of a pile are looked up at the same time. */
        const val AT_ONCE = 3
    }
}

/** Point the camera at the barcode on the back of a book. Several books can be scanned in a row. */
@Composable
fun ScanScreen(onBack: () -> Unit, onOpenBook: (Long) -> Unit, onManual: (Book) -> Unit, onOpenCart: () -> Unit = {}) {
    val viewModel = containerViewModel { ScanViewModel(it) }
    val haptics = LocalHapticFeedback.current
    var torch by rememberSaveable { mutableStateOf(false) }
    var lit by rememberSaveable { mutableStateOf(true) }
    var typed by rememberSaveable { mutableStateOf("") }
    val straight by viewModel.straight.collectAsStateWithLifecycle()
    val cart by viewModel.cart.collectAsStateWithLifecycle()
    val analyzer = remember {
        // Felt at once: the number is read, and the next book may come. What became of it the phone says once that is known (below).
        IsbnAnalyzer { isbn -> if (viewModel.onSeen(isbn)) haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
    }
    val app = LocalContext.current.applicationContext
    SideEffect { viewModel.onLeft = { isbns -> Toast.makeText(app, app.getString(R.string.scan_left, isbns.joinToString()), Toast.LENGTH_LONG).show() } }
    // Felt as well as seen, so that the eyes can stay on the next book: a short yes, or a no.
    // Once for each book, also when the screen is turned.
    var felt by rememberSaveable { mutableLongStateOf(0L) }
    LaunchedEffect(viewModel.cartNote) {
        val note = viewModel.cartNote ?: return@LaunchedEffect
        if (note.at == felt) return@LaunchedEffect
        felt = note.at
        haptics.performHapticFeedback(if (note.kind == CartNote.Kind.PUT) HapticFeedbackType.Confirm else HapticFeedbackType.Reject)
    }
    // A typed number that goes onto the pile is done with: the field is ready for the next one, and what is typed meanwhile stays when the answer comes.
    val lookUp = {
        viewModel.onIsbn(typed)
        if (straight && Isbn.to13(typed) != null) typed = ""
    }

    // What the camera sees fills the screen. Only the ribbon and slips of paper lie on it.
    PicturePage(
        stringResource(R.string.scan_hint), onBack,
        beside = if (lit) ({ LightSwitch(torch) { torch = it } }) else null,
        picture = {
            CameraPreview(Modifier.fillMaxSize(), torch = torch, analyzer = analyzer, onLight = { lit = it })
            // Aiming frame, shaped like a barcode.
            Box(Modifier.align(Alignment.Center).padding(bottom = 120.dp).size(width = 290.dp, height = 150.dp).border(3.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(6.dp)))
        },
    ) {
        viewModel.cartNote?.takeIf { straight }?.let { note ->
            Slip(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }.testTag("cartNote")) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                    val inks = inks()
                    val put = note.kind == CartNote.Kind.PUT
                    Icon(if (put) Icons.Rounded.Check else Icons.Rounded.Info, contentDescription = null, tint = if (put) inks.green else inks.stampRed, modifier = Modifier.size(20.dp))
                    Text(
                        stringResource(
                            when (note.kind) {
                                CartNote.Kind.PUT -> R.string.cart_put_done
                                CartNote.Kind.TWICE -> R.string.cart_put_twice
                                CartNote.Kind.HERE -> R.string.cart_put_here
                            },
                            note.title,
                        ),
                        Modifier.padding(start = 12.dp), style = Typed(13f, 17f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        viewModel.lastAdded?.takeIf { !straight }?.let { (id, title) ->
            Slip(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }.testTag("scanAdded")) {
                Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.scan_added, title), Modifier.weight(1f), style = Typed(13f, 17f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Word(onClick = { onOpenBook(id) }) { Text(stringResource(R.string.action_open)) }
                }
            }
        }
        Slip(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 12.dp)) {
                TickLine(stringResource(R.string.cart_scan_straight), stringResource(R.string.cart_scan_straight_hint), straight, "cartStraight", onChange = viewModel::setStraight)
                if (viewModel.looking.isNotEmpty()) Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).testTag("scanPile"), verticalAlignment = Alignment.CenterVertically) {
                    TurningPages(wide = 32.dp)
                    Text(pluralStringResource(R.plurals.scan_looking_up, viewModel.looking.size, viewModel.looking.size), Modifier.padding(start = 14.dp), style = Typed(13f, 17f))
                }
                val looking = viewModel.state as? ScanState.Looking
                if (looking != null) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                        TurningPages()
                        Text(stringResource(R.string.scan_looking, looking.isbn), Modifier.padding(start = 14.dp), style = Typed(13f, 17f))
                    }
                } else {
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IsbnField(
                            typed, { typed = it }, stringResource(R.string.scan_type_isbn), Modifier.weight(1f), "isbnField",
                            KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Search), KeyboardActions(onSearch = { lookUp() }),
                        )
                        Word(onClick = lookUp, enabled = Isbn.to13(typed) != null, modifier = Modifier.offset(y = 10.dp).testTag("isbnLookup")) { Text(stringResource(R.string.scan_lookup)) }
                    }
                }
            }
        }
        if (cart.count > 0) CartBar(onOpenCart, Modifier.offset(y = 0.dp))
    }

    when (val state = viewModel.state) {
        is ScanState.Found -> PreviewSheet(
            book = state.book,
            existingId = state.existingId,
            onDismiss = viewModel::resume,
            onAdd = { status -> typed = ""; viewModel.add(state.book, status) },
            onEditFirst = { status -> viewModel.resume(); onManual(state.book.toBook().copy(status = status)) },
            onOpenExisting = { id -> viewModel.resume(); onOpenBook(id) },
            onCart = cart.entryOf(state.book.toBook()) != null,
            onToggleCart = { status -> typed = ""; viewModel.toggleCart(state.book, status) },
        )
        is ScanState.NotFound -> PaperDialog(
            onDismissRequest = viewModel::resume,
            title = { Text(stringResource(R.string.scan_not_found_title)) },
            text = { Text(stringResource(R.string.scan_not_found_text, state.isbn)) },
            confirmButton = {
                Word(onClick = { viewModel.resume(); onManual(Book(title = "", isbn = state.isbn)) }) { Text(stringResource(R.string.search_manual)) }
            },
            dismissButton = { Word(onClick = viewModel::resume) { Text(stringResource(R.string.scan_continue)) } },
        )
        is ScanState.ForAdults -> AgeQuestion(onYes = { viewModel.grownUp(state.isbn) }, onDismiss = viewModel::resume, found = true)
        is ScanState.Failed -> PaperDialog(
            onDismissRequest = viewModel::resume,
            title = { Text(stringResource(R.string.scan_failed_title)) },
            text = { Text(stringResource(R.string.search_failed)) },
            confirmButton = { Word(onClick = { viewModel.retry(state.isbn) }) { Text(stringResource(R.string.action_retry)) } },
            dismissButton = {
                Word(onClick = { viewModel.resume(); onManual(Book(title = "", isbn = state.isbn)) }) { Text(stringResource(R.string.search_manual)) }
            },
        )
        else -> Unit
    }
}
