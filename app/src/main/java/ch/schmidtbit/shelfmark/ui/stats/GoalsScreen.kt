package ch.schmidtbit.shelfmark.ui.stats

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.Goal
import ch.schmidtbit.shelfmark.data.model.GoalKind
import ch.schmidtbit.shelfmark.data.model.GoalRepeat
import ch.schmidtbit.shelfmark.data.stats.GoalProgress
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.components.ConfirmDelete
import ch.schmidtbit.shelfmark.ui.components.DayPickerDialog
import ch.schmidtbit.shelfmark.ui.paper.Choice
import ch.schmidtbit.shelfmark.ui.paper.Choices
import ch.schmidtbit.shelfmark.ui.paper.DeskPage
import ch.schmidtbit.shelfmark.ui.paper.FollowsList
import ch.schmidtbit.shelfmark.ui.paper.Hand
import ch.schmidtbit.shelfmark.ui.paper.LeatherButton
import ch.schmidtbit.shelfmark.ui.paper.PageBar
import ch.schmidtbit.shelfmark.ui.paper.Paper
import ch.schmidtbit.shelfmark.ui.paper.PaperDialog
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.RuledField
import ch.schmidtbit.shelfmark.ui.paper.Slip
import ch.schmidtbit.shelfmark.ui.paper.SmallHeading
import ch.schmidtbit.shelfmark.ui.paper.Stamp
import ch.schmidtbit.shelfmark.ui.paper.Tally
import ch.schmidtbit.shelfmark.ui.paper.TitleSlip
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.rememberToday
import ch.schmidtbit.shelfmark.util.Dates
import ch.schmidtbit.shelfmark.util.Numbers
import java.time.LocalDate
import kotlin.math.ceil
import kotlinx.coroutines.CancellationException

@Composable
internal fun GoalKind.unit(count: Int): String = when (this) {
    GoalKind.BOOKS -> pluralStringResource(R.plurals.unit_books, count)
    GoalKind.PAGES -> pluralStringResource(R.plurals.unit_pages_plural, count)
    GoalKind.MINUTES -> pluralStringResource(R.plurals.unit_minutes_plural, count)
}

internal fun GoalRepeat.labelRes(): Int = when (this) {
    GoalRepeat.ONCE -> R.string.goal_repeat_once
    GoalRepeat.DAILY -> R.string.goal_repeat_daily
    GoalRepeat.WEEKLY -> R.string.goal_repeat_weekly
    GoalRepeat.MONTHLY -> R.string.goal_repeat_monthly
    GoalRepeat.YEARLY -> R.string.goal_repeat_yearly
}

/** The goal's own name, or a description such as "12 books, every year". */
@Composable
fun goalTitle(goal: Goal): String =
    goal.name.ifBlank { "${goal.target} ${goal.kind.unit(goal.target)}, ${stringResource(goal.repeat.labelRes())}" }

/** On a wide screen the cards are no wider than this. */
private val WIDEST = 560.dp

/** Every goal on a card of its own. A tap on one changes it, the leather label sets a new one. [today] is only given by tests. */
@Composable
fun GoalsScreen(onBack: () -> Unit, today: LocalDate = rememberToday()) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val counted by remember(container, today) { container.library.goalsToday(today) }.collectAsStateWithLifecycle(initialValue = null)
    val progress = counted.orEmpty()
    // The goal in the dialog, by its id: what is typed there is still there after the phone was turned. A new one has none yet.
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }
    deleting?.let { id ->
        ConfirmDelete(stringResource(R.string.delete_goal_title), onDismiss = { deleting = null }) {
            deleting = null
            container.launch { container.library.deleteGoal(id) }
        }
    }

    DeskPage(
        stringResource(R.string.goals_title), back = onBack, titled = true,
        action = {
            LeatherButton(
                text = { Text(stringResource(R.string.goal_new)) },
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                onClick = { editing = NEW_GOAL },
                modifier = Modifier.testTag("newGoal"),
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().testTag("goals"), rememberLazyListState().also { FollowsList(it) },
            PaddingValues(top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item(key = "title") {
                TitleSlip(stringResource(R.string.goals_title), Modifier.widthIn(max = WIDEST)) {
                    if (counted?.isEmpty() == true) Text(stringResource(R.string.goals_empty), color = inks().soft, style = Print(17f, 23f))
                }
            }
            items(progress, key = { it.goal.id }) { GoalCard(it, onEdit = { editing = it.goal.id }, onDelete = { deleting = it.goal.id }) }
        }
    }

    val goal = when (editing) {
        null -> null
        NEW_GOAL -> remember(today) {
            Goal(target = 12, startDay = today.withDayOfYear(1).toEpochDay(), endDay = today.withDayOfYear(today.lengthOfYear()).toEpochDay(), repeat = GoalRepeat.YEARLY)
        }
        else -> progress.firstOrNull { it.goal.id == editing }?.goal
    }
    if (goal != null) {
        GoalDialog(goal, onDismiss = { editing = null }) { saved ->
            editing = null
            container.launch {
                try {
                    container.library.saveGoal(saved)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // On a phone without any room left nothing can be kept.
                    Toast.makeText(context, R.string.save_failed, Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}

/** The id of a goal that is not kept yet. */
private const val NEW_GOAL = 0L

/** A goal: what it is, how far one is, and stamped on it whether that is enough. */
@Composable
private fun GoalCard(progress: GoalProgress, onEdit: () -> Unit, onDelete: () -> Unit) {
    val goal = progress.goal
    val inks = inks()
    Slip(Modifier.widthIn(max = WIDEST).padding(horizontal = 14.dp, vertical = 7.dp).fillMaxWidth().clickable(role = Role.Button, onClick = onEdit).testTag("goalCard"), kind = Paper.CARD, toRead = true) {
        Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Text(goalTitle(goal), Modifier.weight(1f).padding(top = 6.dp), color = inks.ink, style = Print(19f, 24f, weight = 600))
                Box(Modifier.size(48.dp).clickable(role = Role.Button, onClick = onDelete).testTag("deleteGoal"), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.action_delete), tint = inks.cardHead, modifier = Modifier.size(21.dp))
                }
            }
            Column(Modifier.fillMaxWidth().padding(end = 10.dp)) {
                // The marks are for the eye: the words below them say the same.
                Box(Modifier.clearAndSetSemantics { }) {
                    when (progress.marks) {
                        GoalMarks.STROKES -> Tally(progress.done, Modifier.padding(vertical = 4.dp), id = goal.id.toString().hashCode())
                        GoalMarks.NUMBER -> Text(spaced(progress.done), color = inks.hand, style = Hand(25f, 28f, weight = 600))
                        GoalMarks.BAR -> PageBar(progress.fraction, Modifier.fillMaxWidth().padding(top = 4.dp, start = 2.dp, end = 2.dp))
                    }
                }
                Beside(Modifier.fillMaxWidth().padding(top = 6.dp), wraps = true, below = Alignment.Start, gap = 12.dp) {
                    Text(
                        stringResource(R.string.goal_done_of, progress.done, goal.target, goal.kind.unit(goal.target)) + " · ${Numbers.percent(progress.done, goal.target)}\u00A0%",
                        Modifier.testTag("goalDone"), color = inks.ink, style = Print(17f, 22f),
                    )
                    GoalStamp(progress)
                }
                progress.perDay?.let { perDay ->
                    // "A book every N days" reads better than "0.07 books a day".
                    val apart = if (goal.kind == GoalKind.BOOKS && perDay <= 1f) (progress.daysLeft / progress.remaining.coerceAtLeast(1)).coerceAtLeast(1) else 0
                    val amount = ceil(perDay).toInt()
                    val hint = when {
                        apart == 1 -> stringResource(R.string.goal_hint_book_daily)
                        apart > 1 -> stringResource(R.string.goal_hint_book_every, apart)
                        amount == 1 -> stringResource(R.string.goal_hint_per_day_one, amount, goal.kind.unit(amount))
                        else -> stringResource(R.string.goal_hint_per_day, amount, goal.kind.unit(amount))
                    }
                    Text(hint, Modifier.padding(top = 6.dp), color = inks.hand, style = Hand(20f, 23f, weight = 500))
                }
                Text(
                    stringResource(R.string.goal_period, Dates.format(progress.start), Dates.format(progress.end)) + " · " + pluralStringResource(R.plurals.days_left, progress.daysLeft, progress.daysLeft),
                    Modifier.padding(top = 4.dp), color = inks.soft, style = Print(14f, 18f),
                )
            }
        }
    }
}

/** How a goal stands, as a rubber stamp: blue where all is well, red where it is not. One that has not begun says when it will: nobody is ahead of it or behind. */
@Composable
private fun GoalStamp(progress: GoalProgress) {
    val inks = inks()
    if (!progress.begun && !progress.reached) {
        Text(stringResource(R.string.goal_begins, Dates.format(progress.start)), Modifier.testTag("goalBegins"), color = inks.soft, style = Print(15f, 19f, italic = true))
        return
    }
    val (words, colour) = when {
        progress.reached -> R.string.goal_reached to inks.stamp
        progress.daysLeft <= 0 -> R.string.goal_over to inks.stampRed
        progress.ahead -> R.string.goal_ahead to inks.stampBlue
        else -> R.string.goal_behind to inks.stampRed
    }
    Stamp(stringResource(words), Modifier.testTag("goalStamp"), colour = colour, size = 11.5f, boxed = true)
}

@Composable
private fun GoalDialog(goal: Goal, onDismiss: () -> Unit, onSave: (Goal) -> Unit) {
    var name by rememberSaveable { mutableStateOf(goal.name) }
    var kind by rememberSaveable { mutableStateOf(goal.kind) }
    var target by rememberSaveable { mutableStateOf(goal.target.toString()) }
    var repeat by rememberSaveable { mutableStateOf(goal.repeat) }
    var start by rememberSaveable { mutableLongStateOf(goal.startDay) }
    var end by rememberSaveable { mutableLongStateOf(goal.endDay) }
    var picking by rememberSaveable { mutableIntStateOf(0) }
    val amount = target.toIntOrNull() ?: 0
    val backwards = repeat == GoalRepeat.ONCE && end < start

    PaperDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (goal.id == 0L) R.string.goal_new else R.string.goal_edit)) },
        text = {
            // The circle around a word reaches a little out of it.
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 9.dp)) {
                SmallHeading(stringResource(R.string.goal_what), Modifier.padding(bottom = 4.dp))
                Choices {
                    GoalKind.entries.forEach { k -> Choice(kind == k, { kind = k }, label = { Text(k.unit(2).replaceFirstChar(Char::uppercase)) }, modifier = Modifier.testTag("goalKind_${k.name}")) }
                }
                RuledField(
                    target, { new -> target = new.filter(Char::isDigit).take(6) }, Modifier.fillMaxWidth().padding(top = 14.dp).testTag("goalTarget"),
                    label = stringResource(R.string.goal_target), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                SmallHeading(stringResource(R.string.goal_when), Modifier.padding(top = 18.dp, bottom = 4.dp))
                Choices {
                    GoalRepeat.entries.forEach { r -> Choice(repeat == r, { repeat = r }, label = { Text(stringResource(r.labelRes())) }, modifier = Modifier.testTag("goalRepeat_${r.name}")) }
                }
                if (repeat == GoalRepeat.ONCE) {
                    // In large letters the second day goes to a line of its own.
                    FlowRow(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Word(onClick = { picking = 1 }, quiet = false, modifier = Modifier.testTag("goalFrom")) { Text(stringResource(R.string.goal_from, Dates.format(start))) }
                        Word(onClick = { picking = 2 }, quiet = false, modifier = Modifier.testTag("goalUntil")) { Text(stringResource(R.string.goal_until, Dates.format(end))) }
                    }
                    // Why it cannot be saved like this.
                    if (backwards) Text(
                        stringResource(R.string.goal_end_before_start), Modifier.padding(start = 8.dp).testTag("goalBackwards").semantics { liveRegion = LiveRegionMode.Polite },
                        color = inks().red, style = Print(15f, 19f, weight = 600),
                    )
                }
                RuledField(name, { name = it.take(60) }, Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 4.dp).testTag("goalName"), byHand = true, label = stringResource(R.string.goal_name), singleLine = true)
            }
        },
        confirmButton = {
            Word(enabled = amount > 0 && !backwards, onClick = { onSave(goal.copy(name = name.trim(), kind = kind, target = amount, repeat = repeat, startDay = start, endDay = end)) }, modifier = Modifier.testTag("goalSave")) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { Word(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
    // A goal always has both days. Cleared, one of them is again what it was when the dialog came up.
    if (picking == 1) DayPickerDialog(start, { picking = 0 }, clearable = false) { picking = 0; start = it ?: start }
    if (picking == 2) DayPickerDialog(end, { picking = 0 }, clearable = false) { picking = 0; end = it ?: end }
}
