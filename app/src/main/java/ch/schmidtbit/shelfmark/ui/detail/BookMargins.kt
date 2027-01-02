package ch.schmidtbit.shelfmark.ui.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.Note
import ch.schmidtbit.shelfmark.data.model.Quote
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.components.ConfirmDelete
import ch.schmidtbit.shelfmark.ui.kept
import ch.schmidtbit.shelfmark.ui.paper.Hand
import ch.schmidtbit.shelfmark.ui.paper.HandLines
import ch.schmidtbit.shelfmark.ui.paper.Marked
import ch.schmidtbit.shelfmark.ui.paper.PaperDialog
import ch.schmidtbit.shelfmark.ui.paper.PencilPlus
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.RuledField
import ch.schmidtbit.shelfmark.ui.paper.Slip
import ch.schmidtbit.shelfmark.ui.paper.StickyFlag
import ch.schmidtbit.shelfmark.ui.paper.Typed
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.appLanguage
import ch.schmidtbit.shelfmark.ui.paper.dotted
import ch.schmidtbit.shelfmark.ui.paper.highlighterOf
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.paper.tiltOf
import ch.schmidtbit.shelfmark.ui.quotes.PencilNote
import ch.schmidtbit.shelfmark.ui.quotes.languageOf
import ch.schmidtbit.shelfmark.ui.quotes.passageStyle
import ch.schmidtbit.shelfmark.ui.quotes.seedOf
import ch.schmidtbit.shelfmark.util.Dates
import java.text.DateFormat
import java.util.Date

// What readers leave in their books: passages marked with a pen, with a note beside them and a flag at the edge of
// the page, and slips of paper stuck in.

// ---- passages ----

/** The passages kept from this book, the latest first, right on its page. A tap opens one to edit. */
internal fun LazyListScope.passages(book: Book, quotes: List<Quote>, onEdit: (Long) -> Unit) {
    if (quotes.isEmpty()) item(key = "empty") { PageSlice(above = 24.dp) { Text(stringResource(R.string.quote_empty_book), color = inks().soft, style = Print(17f, 23f)) } }
    items(quotes, key = { it.id }) { quote -> PageSlice(above = 24.dp) { Passage(quote, book.language) { onEdit(quote.id) } } }
}

@Composable
private fun Passage(quote: Quote, bookLanguage: String, onClick: () -> Unit) {
    val language = appLanguage()
    val seed = remember(quote.id) { seedOf(quote.id) }
    val (marker, flag) = highlighterOf(seed)
    Box(Modifier.fillMaxWidth()) {
        Column(
            Modifier.testTag("bookQuote").clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = stringResource(R.string.action_edit), onClick = onClick)
                .fillMaxWidth().padding(end = 10.dp),
        ) {
            Marked(quote.text, marker, Modifier.fillMaxWidth(), id = seed, style = remember(bookLanguage, language) { passageStyle(languageOf(bookLanguage, language)) })
            if (quote.page > 0 || quote.note.isNotBlank()) Row(Modifier.fillMaxWidth().padding(top = 7.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PencilNote(quote.note, Modifier.weight(1f))
                if (quote.page > 0) Text(stringResource(R.string.quote_page, quote.page), color = inks().soft, style = Print(13f, 20f))
            }
        }
        // It is stuck to the edge of the page beside the first line, and looks out of the book.
        StickyFlag(flag, Modifier.align(Alignment.TopEnd).offset(x = 26.dp, y = 5.dp + (12.5f * (LocalDensity.current.fontScale - 1f)).dp))
    }
}

// ---- notes ----

/** The slip that is being written on, if any, and the one that is asked about before it goes. */
@Stable
internal class NoteWriting(private val bookId: Long, open: MutableState<Note?>, deleting: MutableState<Note?>) {
    var open by open
    var deleting by deleting

    fun begin() { open = Note(bookId = bookId, text = "") }
}

@Composable
internal fun rememberNoteWriting(bookId: Long): NoteWriting {
    val open = rememberSaveable(bookId, stateSaver = kept(Note.serializer())) { mutableStateOf(null) }
    val deleting = rememberSaveable(bookId, stateSaver = kept(Note.serializer())) { mutableStateOf(null) }
    return remember(open, deleting) { NoteWriting(bookId, open, deleting) }
}

/** The notes about this book: a blank slip to write on, then all that were stuck in, the latest first. */
internal fun LazyListScope.notes(notes: List<Note>, writing: NoteWriting) {
    item(key = "add") { PageSlice(above = 18.dp) { BlankSlip(stringResource(R.string.note_add), "addNote", writing::begin) } }
    if (notes.isEmpty()) item(key = "empty") { PageSlice(above = 22.dp) { Text(stringResource(R.string.note_empty), color = inks().soft, style = Print(17f, 23f)) } }
    items(notes, key = { it.id }) { note -> PageSlice(above = 22.dp) { StuckIn(note) { writing.open = note } } }
}

/** A blank slip with a red pencil plus: something new goes here. */
@Composable
private fun BlankSlip(text: String, tag: String, onClick: () -> Unit) {
    val inks = inks()
    Slip(
        Modifier.fillMaxWidth().testTag(tag).clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick),
        padding = PaddingValues(start = 12.dp, end = 16.dp, top = 9.dp, bottom = 9.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            PencilPlus()
            Text(text, Modifier.weight(1f).dotted(), color = inks.hand, style = Hand(23f, 26f))
        }
    }
}

/** A note on a slip of paper that is stuck into the book, written by hand, with the day it was written typed under it. */
@Composable
private fun StuckIn(note: Note, onClick: () -> Unit) {
    val inks = inks()
    Slip(
        Modifier.fillMaxWidth().testTag("bookNote").clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = stringResource(R.string.action_edit), onClick = onClick),
        tilt = tiltOf(seedOf(note.id)), padding = PaddingValues(start = 16.dp, end = 14.dp, top = 16.dp, bottom = 11.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            if (note.title.isNotBlank()) Text(note.title, color = inks.hand, style = Hand(24f, 28f))
            Text(note.text, color = inks.hand, style = HandLines)
            Text(DateFormat.getDateInstance(DateFormat.MEDIUM, Dates.locale()).format(Date(note.createdAt)), Modifier.align(Alignment.End).padding(top = 4.dp), color = inks.faint, style = Typed(11.5f, 14f))
        }
        Tape(Modifier.align(Alignment.TopCenter).offset(y = (-23).dp))
    }
}

/** A piece of clear tape over the upper edge of a slip. */
@Composable
private fun Tape(modifier: Modifier = Modifier) {
    Spacer(
        modifier.size(58.dp, 15.dp).drawBehind {
            rotate(-1.4f) {
                drawRect(Color(236, 224, 188), alpha = 0.46f)
                // Its cut ends and its upper edge catch the light.
                val fine = 0.7.dp.toPx()
                drawRect(Color.White, Offset.Zero, Size(size.width, fine), alpha = 0.45f)
                drawRect(Color.White, Offset.Zero, Size(fine, size.height), alpha = 0.35f)
                drawRect(Color(90, 60, 30), Offset(0f, size.height - fine), Size(size.width, fine), alpha = 0.16f)
                drawRect(Color(90, 60, 30), Offset(size.width - fine, 0f), Size(fine, size.height), alpha = 0.16f)
            }
        },
    )
}

@Composable
internal fun NoteDialogs(writing: NoteWriting) {
    val container = LocalContainer.current
    writing.deleting?.let { note ->
        ConfirmDelete(stringResource(R.string.delete_note_title), onDismiss = { writing.deleting = null }) {
            writing.deleting = null
            writing.open = null
            container.launch { container.library.deleteNote(note.id) }
        }
    }
    writing.open?.let { note ->
        NoteDialog(
            note = note,
            onClose = { writing.open = null },
            onSave = { saved ->
                writing.open = null
                container.launch { container.library.saveNote(saved) }
            },
            onDelete = { writing.deleting = note },
        )
    }
}

/**
 * Writes or changes a note. A composable of its own, so that a letter typed here redraws
 * this dialog and not the list of notes behind it.
 */
@Composable
private fun NoteDialog(note: Note, onClose: () -> Unit, onSave: (Note) -> Unit, onDelete: () -> Unit) {
    var title by rememberSaveable { mutableStateOf(note.title) }
    var text by rememberSaveable { mutableStateOf(note.text) }
    PaperDialog(
        // A tap beside the dialog, or Back, closes it only while nothing was typed: a note
        // half written is not thrown away by a finger that missed. "Cancel" is the way out.
        onDismissRequest = { if (title == note.title && text == note.text) onClose() },
        title = { Text(stringResource(if (note.id == 0L) R.string.note_add else R.string.note_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                RuledField(title, { title = it }, Modifier.fillMaxWidth().testTag("noteTitle"), byHand = true, label = stringResource(R.string.note_title), singleLine = true)
                RuledField(text, { text = it }, Modifier.fillMaxWidth().testTag("noteText"), byHand = true, label = stringResource(R.string.note_text), minLines = 4)
            }
        },
        confirmButton = {
            Word(
                enabled = text.isNotBlank(),
                onClick = { onSave(note.copy(title = title.trim(), text = text.trim())) },
                modifier = Modifier.testTag("noteSave"),
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            if (note.id != 0L) Word(onClick = onDelete, modifier = Modifier.testTag("deleteNote")) { Text(stringResource(R.string.action_delete)) }
            Word(onClick = onClose, modifier = Modifier.testTag("noteCancel")) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}
