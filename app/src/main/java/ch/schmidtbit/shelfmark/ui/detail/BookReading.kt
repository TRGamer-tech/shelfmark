package ch.schmidtbit.shelfmark.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.ReadingMath
import ch.schmidtbit.shelfmark.data.model.ReadingSession
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.model.isAudio
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.components.ConfirmDelete
import ch.schmidtbit.shelfmark.ui.components.formatDuration
import ch.schmidtbit.shelfmark.ui.paper.Label
import ch.schmidtbit.shelfmark.ui.paper.PaperDialog
import ch.schmidtbit.shelfmark.ui.paper.Pencil
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.PrintedSign
import ch.schmidtbit.shelfmark.ui.paper.RuledField
import ch.schmidtbit.shelfmark.ui.paper.Slip
import ch.schmidtbit.shelfmark.ui.paper.Tacked
import ch.schmidtbit.shelfmark.ui.paper.Typed
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.paper.ledgerColumns
import ch.schmidtbit.shelfmark.ui.paper.ledgerRow
import ch.schmidtbit.shelfmark.ui.paper.saidAs
import java.text.DateFormat
import java.util.Date
import java.util.Locale

// The second page of a book: how far it is read, how long that took, and every sitting with it in a ruled table.

/** Where the columns of the table begin: when, from where to where, how long. The last one is for the bin. */
private const val PAGES_AT = 82f
private const val TIME_AT = 184f
private val BIN_WIDE = 26.dp

/** A line stands so far before the words of its column. */
private const val LINE_BEFORE = 7f

/** So much room the table needs with letters as they usually are. With larger ones, or on a narrow phone, every sitting is told line by line. */
private const val TABLE_NEEDS = 268f

@Composable
private fun hasRoomForTheTable(): Boolean {
    val (left, right) = pageMargins()
    return LocalConfiguration.current.screenWidthDp.dp - left - right >= (TABLE_NEEDS * LocalDensity.current.fontScale).dp
}

internal fun LazyListScope.reading(book: Book, sessions: List<ReadingSession>, minutesPerPage: Float, onTimer: () -> Unit, onDelete: (ReadingSession) -> Unit) {
    if (book.status == ReadingStatus.READING) item(key = "readingProgress") {
        PageSection(stringResource(R.string.book_section_progress), above = 20.dp) {
            BookProgress(book)
            ReadingMath.minutesLeft(book, sessions, minutesPerPage)?.let { left ->
                Text(stringResource(R.string.book_time_left, formatDuration(left)), Modifier.padding(top = 6.dp).testTag("timeLeft"), color = inks().ink, style = Print(17f, 22f))
            }
        }
    }
    item(key = "summary") {
        PageSection(stringResource(R.string.session_summary)) {
            val unit = stringResource(if (book.isAudio) R.string.unit_minutes else R.string.unit_pages)
            val figures = listOf(
                ReadingMath.totalPages(sessions).toString() to unit,
                formatDuration(ReadingMath.totalMinutes(sessions)) to stringResource(R.string.session_time),
                String.format(Locale.getDefault(), "%.1f", ReadingMath.pace(sessions, minutesPerPage)) to stringResource(R.string.session_pace),
            )
            if (hasRoomForTheTable()) Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                figures.zip(listOf(0.8f, 1.2f, 1f)).forEach { (figure, wide) -> Figure(figure.first, figure.second, Modifier.weight(wide)) }
            } else FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                figures.forEach { Figure(it.first, it.second) }
            }
            // The stopwatch is an extra for those who want it, not the main way to log reading.
            Word(onTimer, Modifier.offset(x = (-8).dp).testTag("openTimer")) {
                Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.timer_title))
            }
        }
    }
    if (sessions.isEmpty()) {
        item(key = "empty") { PageSlice(above = 8.dp) { Text(stringResource(R.string.session_empty), color = inks().soft, style = Print(17f, 23f)) } }
        return
    }
    item(key = "tableHead") {
        PageSlice(above = 10.dp) {
            if (!hasRoomForTheTable()) Spacer(Modifier.fillMaxWidth().height(1.dp).ledgerRow())
            else Row(Modifier.fillMaxWidth().ledgerRow(upper = true).ledgerRow().ledgerColumns(PAGES_AT - LINE_BEFORE, TIME_AT - LINE_BEFORE).padding(vertical = 5.dp)) {
                val label: @Composable (String, Modifier) -> Unit = { text, modifier -> Text(text.uppercase(), modifier.saidAs(text), color = inks().faint, style = Label(), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                label(stringResource(if (book.isAudio) R.string.unit_minutes else R.string.unit_pages), Modifier.padding(start = PAGES_AT.dp).width((TIME_AT - PAGES_AT).dp))
                label(stringResource(R.string.session_time), Modifier)
            }
        }
    }
    items(sessions, key = { it.id }) { session -> PageSlice { Sitting(session, book.isAudio) { onDelete(session) } } }
}

/** One sitting with the book: a row of the table, heard as one. */
@Composable
private fun Sitting(session: ReadingSession, audio: Boolean, onDelete: () -> Unit) {
    val inks = inks()
    val table = hasRoomForTheTable()
    val began = Date(session.startedAt)
    val day: @Composable () -> Unit = { Text(DateFormat.getDateInstance(DateFormat.MEDIUM).format(began), color = inks.ink, style = Typed(11.5f, 15f, spacing = -0.7f)) }
    val time: @Composable () -> Unit = { Text(DateFormat.getTimeInstance(DateFormat.SHORT).format(began), color = inks.soft, style = Typed(11.5f, 15f, spacing = -0.7f)) }
    val pages: @Composable () -> Unit = { Text(stringResource(R.string.goal_period, session.startPage.toString(), session.endPage.toString()), color = inks.ink, style = Print(16f, 18f, weight = 600)) }
    val count: @Composable () -> Unit = { Text(if (audio) formatDuration(session.pages) else pluralStringResource(R.plurals.pages_count, session.pages, session.pages), color = inks.soft, style = Print(13.5f, 16f)) }
    val spent: @Composable (Modifier) -> Unit = { if (session.minutes > 0f) Text(formatDuration(session.minutes.toInt()), it, color = inks.ink, style = Print(16f, 18f)) }
    Column(Modifier.fillMaxWidth().ledgerRow().then(if (table) Modifier.ledgerColumns(PAGES_AT - LINE_BEFORE, TIME_AT - LINE_BEFORE) else Modifier).testTag("session")) {
        Row(Modifier.fillMaxWidth().heightIn(min = 42.dp).padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            if (table) Row(Modifier.weight(1f).semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(PAGES_AT.dp)) { day(); time() }
                Column(Modifier.width((TIME_AT - PAGES_AT).dp)) { pages(); count() }
                spent(Modifier.weight(1f))
            } else Column(Modifier.weight(1f).semantics(mergeDescendants = true) { }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) { day(); time() }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically) { pages(); count(); spent(Modifier) }
            }
            Box(Modifier.width(BIN_WIDE), contentAlignment = Alignment.CenterEnd) { PrintedSign(Icons.Rounded.Delete, stringResource(R.string.action_delete), onDelete, Modifier.testTag("deleteSession"), drawn = 18.dp) }
        }
        if (session.note.isNotBlank()) Text(session.note, Modifier.padding(start = if (table) PAGES_AT.dp else 0.dp, bottom = 5.dp), color = inks.lead, style = Pencil(20f, 20f))
    }
}

/** A sum of the library, typed, with what it is under it. */
@Composable
private fun Figure(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier.semantics(mergeDescendants = true) { }) {
        Text(value, color = inks().ink, style = Typed(18f, 22f, bold = true, spacing = -0.9f), maxLines = 1, softWrap = false)
        Text(label.uppercase(), Modifier.saidAs(label).padding(top = 1.dp), color = inks().faint, style = Label(spacing = 0.5f), maxLines = 2)
    }
}

@Composable
internal fun DeleteSession(session: ReadingSession, onDone: () -> Unit) {
    val container = LocalContainer.current
    ConfirmDelete(stringResource(R.string.delete_session_title), onDismiss = onDone) {
        onDone()
        container.launch { container.library.deleteSession(session.id) }
    }
}

/** What there is to say on a page that has nothing on it yet, on a slip of paper. */
@Composable
fun EmptyHint(text: String) {
    Slip(Modifier.padding(horizontal = 24.dp, vertical = 14.dp).fillMaxWidth(), tack = Tacked.MIDDLE) {
        Text(text, Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 18.dp), color = inks().ink, style = Print(17f, 23f))
    }
}

/** Asks from which page to which the user read, and optionally for how long. */
@Composable
fun LogSessionDialog(book: Book, presetMinutes: Int?, onDismiss: () -> Unit, onSave: (ReadingSession) -> Unit) {
    val startDefault = if (book.status == ReadingStatus.READ) 0 else book.currentPage
    var from by rememberSaveable { mutableStateOf(startDefault.toString()) }
    var to by rememberSaveable { mutableStateOf("") }
    var minutes by rememberSaveable { mutableStateOf(presetMinutes?.toString().orEmpty()) }
    val fromPage = from.toIntOrNull()
    val toPage = to.toIntOrNull()
    val valid = fromPage != null && toPage != null && toPage > fromPage && (book.pageCount <= 0 || toPage <= book.pageCount)
    val unit = stringResource(if (book.isAudio) R.string.field_minute_position else R.string.field_page)
    PaperDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.session_log)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    NumberField(from, { from = it }, stringResource(R.string.session_from, unit), Modifier.weight(1f), "sessionFrom")
                    NumberField(to, { to = it }, stringResource(R.string.session_to, unit), Modifier.weight(1f), "sessionTo")
                }
                NumberField(minutes, { minutes = it }, stringResource(R.string.session_minutes), Modifier.fillMaxWidth(), "sessionMinutes")
                if (book.pageCount > 0) Text(stringResource(R.string.session_book_length, book.pageCount), color = inks().soft, style = Print(13.5f, 17f))
            }
        },
        confirmButton = {
            Word(enabled = valid, onClick = {
                val spent = minutes.toFloatOrNull() ?: 0f
                // The start time is worked back from now, so the session lands on the right day.
                val startedAt = System.currentTimeMillis() - (spent * 60_000).toLong()
                onSave(ReadingSession(bookId = book.id, startedAt = startedAt, startPage = fromPage ?: 0, endPage = toPage ?: 0, minutes = spent))
            }, modifier = Modifier.testTag("sessionSave")) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { Word(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** A line for a number of up to six digits. */
@Composable
fun NumberField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, tag: String = "") {
    RuledField(
        value = value,
        onValueChange = { new -> onChange(new.filter(Char::isDigit).take(6)) },
        label = label,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = if (tag.isEmpty()) modifier else modifier.testTag(tag),
    )
}
