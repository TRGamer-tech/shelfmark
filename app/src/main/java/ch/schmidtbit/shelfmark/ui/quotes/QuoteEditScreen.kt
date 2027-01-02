package ch.schmidtbit.shelfmark.ui.quotes

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.Quote
import ch.schmidtbit.shelfmark.data.remote.oneSign
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.camera.Ocr
import ch.schmidtbit.shelfmark.ui.camera.PhotoCapture
import ch.schmidtbit.shelfmark.ui.components.ConfirmDelete
import ch.schmidtbit.shelfmark.ui.components.DiscardDialog
import ch.schmidtbit.shelfmark.ui.containerViewModel
import ch.schmidtbit.shelfmark.ui.detail.NumberField
import ch.schmidtbit.shelfmark.ui.launchOrSay
import ch.schmidtbit.shelfmark.ui.paper.DeskPage
import ch.schmidtbit.shelfmark.ui.paper.LeatherButton
import ch.schmidtbit.shelfmark.ui.paper.PaperDialog
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.RuledField
import ch.schmidtbit.shelfmark.ui.paper.RuledLine
import ch.schmidtbit.shelfmark.ui.paper.SlipColumn
import ch.schmidtbit.shelfmark.ui.paper.SlipSection
import ch.schmidtbit.shelfmark.ui.paper.TickBox
import ch.schmidtbit.shelfmark.ui.paper.TitleSlip
import ch.schmidtbit.shelfmark.ui.paper.TurningPages
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.paper.ledgerRow
import ch.schmidtbit.shelfmark.util.OcrText
import ch.schmidtbit.shelfmark.util.Pictures
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A photo of a page on its way to the form of a quote. Reading it takes some seconds, and just then the phone is lifted from the table and turns: the form is
 * made anew, and this is what stays. [app] is the context of the whole app.
 */
private class PageReader(private val app: Context) : ViewModel() {
    var recognising by mutableStateOf(false)
        private set

    /** Why there is nothing to choose from, in words, or null. */
    var problem by mutableStateOf<Int?>(null)
        private set

    var reading by mutableStateOf<Ocr.Reading?>(null)
        private set

    fun read(photo: suspend () -> Bitmap?) {
        recognising = true
        problem = null
        viewModelScope.launch {
            val picture = runCatching { photo() }.getOrNull()
            val found = picture?.let { runCatching { Ocr.read(app, it) }.getOrNull() }
            recognising = false
            when {
                picture == null -> problem = R.string.quote_picture_failed
                found == null || found.rows.isEmpty() -> problem = R.string.quote_ocr_failed
                else -> reading = found
            }
        }
    }

    fun done() {
        reading = null
    }
}

/**
 * Create or edit a quote. The text can be typed, pasted from the clipboard (handy for
 * e-books), or read from a photo of the page with on-device text recognition.
 */
@Composable
fun QuoteEditScreen(quoteId: Long, presetBookId: Long, onAddBook: () -> Unit = {}, onBack: () -> Unit) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val photo = containerViewModel { PageReader(context.applicationContext) }
    val books by container.library.books.collectAsStateWithLifecycle(initialValue = emptyList())

    var loaded by rememberSaveable { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("") }
    var page by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var bookId by rememberSaveable { mutableStateOf(presetBookId) }
    var fromOcr by rememberSaveable { mutableStateOf(false) }
    var createdAt by rememberSaveable { mutableStateOf(0L) }
    // The quote as it was found here: what is stored, or nothing at all for a new one.
    var found by rememberSaveable { mutableStateOf(listOf("", "", "", presetBookId.toString())) }
    var askDiscard by rememberSaveable { mutableStateOf(false) }
    var askDelete by rememberSaveable { mutableStateOf(false) }
    // The form is still there for a moment while the page changes. A second tap on the button is not a second quote.
    var saving by remember { mutableStateOf(false) }

    var pickingBook by rememberSaveable { mutableStateOf(false) }
    // A text from another app can come before the first book. Whoever goes to add one comes back here, and it is the one the text is from.
    var awaitingBook by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(books, awaitingBook) {
        if (awaitingBook) books.maxByOrNull { it.id }?.let {
            bookId = it.id
            awaitingBook = false
        }
    }
    var takingPhoto by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(quoteId) {
        if (!loaded) {
            if (quoteId != 0L) {
                container.library.getQuote(quoteId)?.let { q ->
                    text = q.text
                    page = q.page.takeIf { it > 0 }?.toString().orEmpty()
                    note = q.note
                    bookId = q.bookId
                    fromOcr = q.fromOcr
                    createdAt = q.createdAt
                    found = listOf(text, page, note, bookId.toString())
                }
            } else {
                // Text another app shared with Shelfmark arrives here.
                container.pendingQuoteText?.let { text = it.trim() }
                container.pendingQuoteText = null
            }
            loaded = true
        }
    }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) photo.read { withContext(Dispatchers.IO) { Pictures.decode(context, uri, PHOTO_EDGE) } }
    }

    if (takingPhoto) {
        BackHandler { takingPhoto = false }
        PhotoCapture(
            hint = stringResource(R.string.quote_photo_hint),
            onCaptured = { bitmap ->
                takingPhoto = false
                photo.read { bitmap }
            },
            onClose = { takingPhoto = false },
        )
        return
    }

    val selectedBook = books.firstOrNull { it.id == bookId }
    val canSave = text.isNotBlank() && selectedBook != null
    // Text that another app handed over counts as typed: it is nowhere else in Shelfmark yet.
    val changed = loaded && listOf(text, page, note, bookId.toString()) != found
    val leave = { if (changed) askDiscard = true else onBack() }
    BackHandler(enabled = changed) { askDiscard = true }
    if (askDiscard) DiscardDialog(onKeep = { askDiscard = false }) { askDiscard = false; onBack() }
    if (askDelete) {
        ConfirmDelete(stringResource(R.string.delete_quote_title), onDismiss = { askDelete = false }) {
            askDelete = false
            container.launch { container.library.deleteQuote(quoteId) }
            onBack()
        }
    }

    fun save() {
        if (saving) return
        saving = true
        val quote = Quote(
            id = quoteId,
            bookId = bookId,
            text = text.trim().trim('„', '“', '”', '"'),
            page = page.toIntOrNull() ?: 0,
            note = note.trim(),
            fromOcr = fromOcr,
            createdAt = if (createdAt > 0) createdAt else System.currentTimeMillis(),
        )
        container.launch { container.library.saveQuote(quote) }
        onBack()
    }

    val heading = stringResource(if (quoteId == 0L) R.string.quote_add else R.string.quote_edit)
    DeskPage(
        heading,
        back = leave,
        action = { LeatherButton(onClick = ::save, enabled = canSave && !saving, modifier = Modifier.testTag("saveQuote")) { Text(stringResource(R.string.action_save)) } },
        titled = true,
    ) { covered ->
        SlipColumn(covered) {
            TitleSlip(heading) {
                RuledLine(
                    stringResource(R.string.quote_book),
                    selectedBook?.title ?: stringResource(if (books.isEmpty()) R.string.quote_no_books else R.string.quote_choose_book),
                    filled = selectedBook != null, onClick = {
                        if (books.isEmpty()) {
                            awaitingBook = true
                            onAddBook()
                        } else pickingBook = true
                    }, modifier = Modifier.padding(top = 4.dp).testTag("pickBook"),
                )
            }
            SlipSection(null) {
                FlowRow(Modifier.offset(x = (-8).dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Source(Icons.Rounded.CameraAlt, stringResource(R.string.quote_from_camera), "quoteCamera") { takingPhoto = true }
                    Source(Icons.Rounded.PhotoLibrary, stringResource(R.string.quote_from_image), "quoteImage") {
                        pickImage.launchOrSay(context, PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                    Source(Icons.Rounded.ContentPaste, stringResource(R.string.quote_paste), "quotePaste") {
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        val pasted = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        if (pasted.isNotBlank()) text = if (text.isBlank()) pasted.trim() else text.trimEnd() + " " + pasted.trim()
                    }
                }
                if (photo.recognising) {
                    Row(Modifier.padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        TurningPages(wide = 34.dp)
                        Text(stringResource(R.string.quote_recognising), color = inks().ink, style = Print(16f, 21f))
                    }
                }
                photo.problem?.let { why ->
                    Text(
                        stringResource(why), Modifier.padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        color = inks().red, style = Print(15f, 19f, weight = 600),
                    )
                }
                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    // A passage out of a book is printed there, it is no handwriting.
                    RuledField(
                        value = text,
                        onValueChange = { text = it },
                        label = stringResource(R.string.quote_text),
                        minLines = 5,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth().testTag("quoteText"),
                    )
                    NumberField(page, { page = it }, stringResource(R.string.field_page), Modifier.widthIn(max = 130.dp), "quotePage")
                    // The reader's own words are.
                    RuledField(
                        value = note,
                        onValueChange = { note = it },
                        label = stringResource(R.string.quote_note),
                        byHand = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth().testTag("quoteNote"),
                    )
                }
                if (quoteId != 0L) Word(onClick = { askDelete = true }, modifier = Modifier.offset(x = (-8).dp).padding(top = 10.dp).testTag("deleteQuote")) {
                    Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(19.dp))
                    Text(stringResource(R.string.action_delete))
                }
            }
        }
    }

    if (pickingBook) {
        BookPicker(books, onDismiss = { pickingBook = false }) { picked ->
            bookId = picked.id
            pickingBook = false
        }
    }
    photo.reading?.let { found ->
        val again = { photo.done(); takingPhoto = true }
        LinePicker(found.rows, onDismiss = photo::done, onAgain = again.takeIf { found.blurry }) { chosen ->
            photo.done()
            if (chosen.isNotBlank()) {
                text = if (text.isBlank()) chosen else text.trimEnd() + " " + chosen
                fromOcr = true
            }
        }
    }
}

/** A way to a text that need not be typed. */
@Composable
private fun Source(icon: ImageVector, text: String, tag: String, onClick: () -> Unit) = Word(onClick, Modifier.testTag(tag)) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(19.dp))
    Text(text)
}

/** A picture from the phone is read at this size at most, about as large as a photo of a good camera. */
private const val PHOTO_EDGE = 4000

/** With more books than this there is a line to search them. */
private const val FEW_BOOKS = 6

@Composable
private fun BookPicker(books: List<Book>, onDismiss: () -> Unit, onPick: (Book) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val visible = remember(books, query) {
        if (query.isBlank()) books else books.filter { book -> listOf(book.title, book.authors).any { oneSign(it).contains(oneSign(query.trim()), ignoreCase = true) } }
    }
    val inks = inks()
    PaperDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.quote_choose_book)) },
        text = {
            Column {
                if (books.size > FEW_BOOKS) {
                    RuledField(
                        query, { query = it }, Modifier.fillMaxWidth().padding(bottom = 6.dp).testTag("pickBookSearch"), placeholder = stringResource(R.string.library_search_hint),
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) }, singleLine = true,
                    )
                }
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(visible, key = { it.id }) { book ->
                        Column(Modifier.fillMaxWidth().ledgerRow().clickable(role = Role.Button) { onPick(book) }.heightIn(min = 48.dp).padding(vertical = 7.dp).testTag("pick_book_${book.id}"), verticalArrangement = Arrangement.Center) {
                            Text(book.title, color = inks.ink, style = Print(17f, 21f, weight = 600), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (book.authors.isNotBlank()) Text(book.authors, color = inks.soft, style = Print(14.5f, 18f, italic = true), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { Word(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Shows the recognised lines so the user can tick the ones that belong to the quote. After a blurry photo [onAgain] offers to take it once more. */
@Composable
internal fun LinePicker(lines: List<String>, onDismiss: () -> Unit, onAgain: (() -> Unit)? = null, onConfirm: (String) -> Unit) {
    // The ticks say which lines they belong to. When Android ends the app it keeps them, but not the lines: the next photo has others, and maybe more of them.
    val ticks = listSaver<SnapshotStateList<Boolean>, Any>(
        save = { listOf<Any>(lines.hashCode()) + it },
        restore = { kept -> if (kept.first() == lines.hashCode()) kept.drop(1).map { it as Boolean }.toMutableStateList() else null },
    )
    val selected = rememberSaveable(lines, saver = ticks) { List(lines.size) { false }.toMutableStateList() }
    val chosen = lines.filterIndexed { index, _ -> selected[index] }
    val inks = inks()
    PaperDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.quote_pick_lines)) },
        text = {
            Column {
                if (onAgain != null) {
                    Text(stringResource(R.string.quote_blurry), color = inks.red, style = Print(15f, 19f, weight = 600))
                    Word(onClick = onAgain, modifier = Modifier.offset(x = (-8).dp).testTag("photoAgain")) {
                        Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(19.dp))
                        Text(stringResource(R.string.quote_photo_again))
                    }
                }
                FlowRow(Modifier.offset(x = (-8).dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Word(onClick = { selected.indices.forEach { selected[it] = true } }) { Text(stringResource(R.string.action_select_all)) }
                    Word(onClick = { selected.indices.forEach { selected[it] = false } }) { Text(stringResource(R.string.action_select_none)) }
                }
                LazyColumn(Modifier.heightIn(max = 380.dp).testTag("ocrLines")) {
                    itemsIndexed(lines) { index, line ->
                        Row(
                            Modifier.fillMaxWidth().toggleable(selected[index], role = Role.Checkbox) { selected[index] = it }.heightIn(min = 48.dp).padding(vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box { TickBox(selected[index], null) }
                            Text(line, Modifier.weight(1f), color = inks.ink, style = Print(16f, 20f))
                        }
                    }
                }
            }
        },
        confirmButton = {
            Word(onClick = { onConfirm(OcrText.join(chosen)) }, enabled = chosen.isNotEmpty(), modifier = Modifier.testTag("useLines")) { Text(stringResource(R.string.quote_use_lines)) }
        },
        dismissButton = { Word(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
