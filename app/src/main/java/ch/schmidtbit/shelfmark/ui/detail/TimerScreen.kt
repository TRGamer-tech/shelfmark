package ch.schmidtbit.shelfmark.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.repo.TimerState
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.components.BookCover
import ch.schmidtbit.shelfmark.ui.components.ConfirmDelete
import ch.schmidtbit.shelfmark.ui.components.bookColor
import ch.schmidtbit.shelfmark.ui.components.spineLook
import ch.schmidtbit.shelfmark.ui.components.spineStyleOf
import ch.schmidtbit.shelfmark.ui.coverModel
import ch.schmidtbit.shelfmark.ui.paper.BarSize
import ch.schmidtbit.shelfmark.ui.paper.DeskPage
import ch.schmidtbit.shelfmark.ui.paper.LeatherButton
import ch.schmidtbit.shelfmark.ui.paper.OnFurniture
import ch.schmidtbit.shelfmark.ui.paper.PAGE_SIDE
import ch.schmidtbit.shelfmark.ui.paper.PageBar
import ch.schmidtbit.shelfmark.ui.paper.Parts
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.SlipSection
import ch.schmidtbit.shelfmark.ui.paper.TitleSlip
import ch.schmidtbit.shelfmark.ui.paper.Typed
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.fitted
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.paper.piece
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

fun formatClock(seconds: Long): String = "%02d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)

/** A stopwatch for a reading session. It keeps counting while the app is closed. */
@Composable
fun TimerScreen(bookId: Long, onBack: () -> Unit) {
    val container = LocalContainer.current
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
    val book by remember(bookId) { container.library.book(bookId) }.collectAsStateWithLifecycle(initialValue = null)
    val timer = settings?.timer?.takeIf { it.bookId == bookId }
    // There is one timer. While it holds time for another book, starting it here would drop that time.
    val other = settings?.timer?.takeIf { it.bookId != bookId }
    val otherBook by remember(other?.bookId) { container.library.book(other?.bookId ?: 0) }.collectAsStateWithLifecycle(initialValue = null)
    var askOther by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var logging by remember { mutableStateOf(false) }

    LaunchedEffect(timer?.running) {
        while (timer?.running == true) {
            now = System.currentTimeMillis()
            delay(500)
        }
    }
    val elapsed = timer?.elapsedSeconds(now) ?: 0

    fun start() {
        container.launch {
            val current = System.currentTimeMillis()
            container.settings.setTimer(TimerState(bookId, runningSince = current, accumulatedSeconds = 0, startedAt = current, startPage = book?.currentPage ?: 0))
        }
    }

    fun toggle() {
        when {
            timer == null && other != null -> askOther = true
            timer == null -> start()
            else -> container.launch {
                val current = System.currentTimeMillis()
                container.settings.setTimer(if (timer.running) timer.copy(runningSince = null, accumulatedSeconds = timer.elapsedSeconds(current)) else timer.copy(runningSince = current))
            }
        }
    }

    if (askOther && other != null) {
        ConfirmDelete(
            title = stringResource(R.string.timer_other_title),
            text = stringResource(R.string.timer_other_text, otherBook?.title.orEmpty(), formatClock(other.elapsedSeconds(System.currentTimeMillis()))),
            confirm = stringResource(R.string.timer_other_confirm),
            onDismiss = { askOther = false },
        ) {
            askOther = false
            start()
        }
    }

    DeskPage(stringResource(R.string.timer_title), back = onBack, titled = true) { covered ->
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = covered.calculateTopPadding() + 7.dp, bottom = covered.calculateBottomPadding() + 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = WIDEST)) {
                TitleSlip(stringResource(R.string.timer_title)) {
                    Text(book?.title.orEmpty(), color = inks().ink, style = Print(22f, 26f, weight = 600), maxLines = 3, overflow = TextOverflow.Ellipsis)
                    book?.authors?.takeIf { it.isNotBlank() }?.let { Text(it, color = inks().soft, style = Print(16f, 21f, italic = true), maxLines = 2, overflow = TextOverflow.Ellipsis) }
                }
                Watch(book, elapsed, timer?.running == true, ::toggle)
                SlipSection(null) {
                    // It is full once a minute, a quiet sign that the clock is running.
                    val cover = remember(book?.title) { book?.title.orEmpty().let { spineLook(bookColor(it), spineStyleOf(it)).colour } }
                    PageBar((elapsed % 60) / 60f, Modifier.fillMaxWidth().padding(bottom = 8.dp).clearAndSetSemantics { }, cover = cover, size = BarSize.SMALL)
                    FlowRow(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Word(onClick = { container.launch { container.settings.setTimer(null) } }, enabled = timer != null, quiet = true, modifier = Modifier.testTag("timerDiscard")) { Text(stringResource(R.string.timer_discard)) }
                        Word(onClick = { logging = true }, enabled = timer != null && elapsed >= 1, modifier = Modifier.testTag("timerStop")) { Text(stringResource(R.string.timer_stop_and_log)) }
                    }
                }
            }
        }
    }

    val current = book
    if (logging && current != null && timer != null) {
        LogSessionDialog(
            book = current,
            presetMinutes = (elapsed / 60f).roundToInt().coerceAtLeast(1),
            onDismiss = { logging = false },
            onSave = { session ->
                logging = false
                container.launch {
                    container.library.logSession(session.copy(startedAt = timer.startedAt))
                    container.settings.setTimer(null)
                }
                onBack()
            },
        )
    }
}

/** On a wide screen what lies here is no wider than this. */
private val WIDEST = 432.dp

/** The book as it lies on the desk, and the frame of the clock beside it, which is the label of a shelf so much larger. */
private val COVER_WIDE = 98.dp
private val COVER_HIGH = 147.dp
private const val FRAME_LARGER = 1.32f

/** The book that is being read, lying on the desk, and beside it the time in a frame of brass, over the label that starts and stops it. */
@Composable
private fun Watch(book: Book?, elapsed: Long, running: Boolean, onToggle: () -> Unit) {
    Row(Modifier.padding(horizontal = PAGE_SIDE, vertical = 13.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        BookCover(book?.title.orEmpty(), book?.authors.orEmpty(), book?.coverModel(), Modifier.size(COVER_WIDE, COVER_HIGH), cornerRadius = 2.dp, elevation = 5.dp, ratio = null)
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Clock(formatClock(elapsed))
            LeatherButton(onClick = onToggle, modifier = Modifier.testTag("timerToggle")) {
                Icon(if (running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null)
                Text(stringResource(if (running) R.string.timer_pause else R.string.timer_start))
            }
        }
    }
}

/** The time so far, typed large on the label in its frame of brass. */
@Composable
private fun Clock(time: String) {
    val frame = Parts.getValue("holder")
    val paper = frame.places.getValue("text")
    Box(
        Modifier
            .fillMaxWidth()
            .height((frame.height * FRAME_LARGER).dp)
            .piece("holder", scale = FRAME_LARGER)
            .padding(
                start = (paper.left * FRAME_LARGER).dp, end = ((frame.width - paper.right) * FRAME_LARGER).dp,
                top = (paper.top * FRAME_LARGER).dp, bottom = ((frame.height - paper.bottom) * FRAME_LARGER).dp,
            )
            .padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        // It is as large as its frame, whatever size letters have.
        OnFurniture(1f) { Text(time, Modifier.fitted().testTag("timerClock"), color = Color(0xFF241D18), style = Typed(35f, 40f, bold = true, spacing = -1f), maxLines = 1, softWrap = false) }
    }
}
