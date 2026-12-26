package ch.schmidtbit.shelfmark.ui.quotes

import android.content.ClipboardManager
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.Quote
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.camera.Ocr
import ch.schmidtbit.shelfmark.ui.camera.PhotoCapture
import ch.schmidtbit.shelfmark.ui.components.ConfirmDelete
import ch.schmidtbit.shelfmark.ui.components.DiscardDialog
import ch.schmidtbit.shelfmark.ui.detail.NumberField
import ch.schmidtbit.shelfmark.ui.launchOrSay
import ch.schmidtbit.shelfmark.ui.paper.DeskPage
import ch.schmidtbit.shelfmark.ui.paper.LeatherButton
import ch.schmidtbit.shelfmark.ui.paper.PaperDialog
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.RuledField
import ch.schmidtbit.shelfmark.ui.paper.RuledLine
import ch.schmidtbit.shelfmark.ui.paper.SlipSection
import ch.schmidtbit.shelfmark.ui.paper.TickBox
import ch.schmidtbit.shelfmark.ui.paper.TitleSlip
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.paper.ledgerRow
import ch.schmidtbit.shelfmark.util.OcrText
import kotlinx.coroutines.launch

/** On a wide screen the form is no wider than this. */
private val WIDEST = 460.dp

/**
 * Create or edit a quote. The text can be typed, pasted from the clipboard (handy for
 * e-books), or read from a photo of the page with on-device text recognition.
 */
@Composable
fun QuoteEditScreen(quoteId: Long, presetBookId: Long, onBack: () -> Unit) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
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
    var askDiscard by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf(false) }

    var pickingBook by remember { mutableStateOf(false) }
    var takingPhoto by remember { mutableStateOf(false) }
    var recognising by remember { mutableStateOf(false) }
    var ocrFailed by remember { mutableStateOf(false) }
    var ocrLines by remember { mutableStateOf<List<String>?>(null) }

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

    fun runOcr(block: suspend () -> List<String>) {
        recognising = true
        ocrFailed = false
        scope.launch {
            val lines = runCatching { block() }.getOrNull()
            recognising = false
            if (lines.isNullOrEmpty()) ocrFailed = true else ocrLines = lines
        }
    }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) runOcr { Ocr.lines(context, uri) }
    }

    if (takingPhoto) {
        BackHandler { takingPhoto = false }
        PhotoCapture(
            hint = stringResource(R.string.quote_photo_hint),
            onCaptured = { bitmap ->
                takingPhoto = false
                runOcr { Ocr.lines(bitmap) }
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
        action = { LeatherButton(onClick = ::save, enabled = canSave, modifier = Modifier.testTag("saveQuote")) { Text(stringResource(R.string.action_save)) } },
        titled = true,
    ) { covered ->
        // While somebody writes the page ends at the keyboard, so that the line that is written on is always in sight.
        val keyboard = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
        Column(
            Modifier.fillMaxSize().padding(bottom = keyboard).verticalScroll(rememberScrollState())
                .padding(top = covered.calculateTopPadding() + 7.dp, bottom = (covered.calculateBottomPadding() - keyboard).coerceAtLeast(0.dp) + 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = WIDEST)) {
                TitleSlip(heading) {
                    RuledLine(
                        stringResource(R.string.quote_book),
                        selectedBook?.title ?: stringResource(if (books.isEmpty()) R.string.quote_no_books else R.string.quote_choose_book),
                        filled = selectedBook != null, onClick = { pickingBook = true }, modifier = Modifier.padding(top = 4.dp).testTag("pickBook"),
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
                    if (recognising) {
                        Row(Modifier.padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 3.dp)
                            Text(stringResource(R.string.quote_recognising), color = inks().ink, style = Print(16f, 21f))
                        }
                    }
                    if (ocrFailed) Text(
                        stringResource(R.string.quote_ocr_failed), Modifier.padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        color = inks().red, style = Print(15f, 19f, weight = 600),
                    )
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
    }

    if (pickingBook) {
        BookPicker(books, onDismiss = { pickingBook = false }) { picked ->
            bookId = picked.id
            pickingBook = false
        }
    }
    ocrLines?.let { lines ->
        LinePicker(lines, onDismiss = { ocrLines = null }) { chosen ->
            ocrLines = null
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

/** With more books than this there is a line to search them. */
private const val FEW_BOOKS = 6

@Composable
private fun BookPicker(books: List<Book>, onDismiss: () -> Unit, onPick: (Book) -> Unit) {
    var query by remember { mutableStateOf("") }
    val visible = remember(books, query) {
        if (query.isBlank()) books else books.filter { it.title.contains(query.trim(), true) || it.authors.contains(query.trim(), true) }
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

/** Shows the recognised lines so the user can tick the ones that belong to the quote. */
@Composable
internal fun LinePicker(lines: List<String>, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    val selected = remember(lines) { mutableStateListOf<Boolean>().apply { addAll(List(lines.size) { false }) } }
    val chosen = lines.filterIndexed { index, _ -> selected[index] }
    val inks = inks()
    PaperDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.quote_pick_lines)) },
        text = {
            Column {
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
