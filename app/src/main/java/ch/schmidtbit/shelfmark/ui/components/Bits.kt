@file:OptIn(ExperimentalMaterial3Api::class)

package ch.schmidtbit.shelfmark.ui.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.ui.paper.Paper
import ch.schmidtbit.shelfmark.ui.paper.PaperDialog
import ch.schmidtbit.shelfmark.ui.paper.PaperTheme
import ch.schmidtbit.shelfmark.ui.paper.SlipSection
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.byNight
import ch.schmidtbit.shelfmark.util.Dates

/**
 * Asks before something is deleted that one tap would otherwise take away for good. The
 * same dialog everywhere, so that it reads the same and the button sits in the same place.
 */
@Composable
fun ConfirmDelete(
    title: String,
    onDismiss: () -> Unit,
    text: String = stringResource(R.string.delete_no_undo),
    confirm: String = stringResource(R.string.action_delete),
    onConfirm: () -> Unit,
) {
    PaperDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { Word(onClick = onConfirm, modifier = Modifier.testTag("confirmDeleteYes")) { Text(confirm) } },
        dismissButton = { Word(onClick = onDismiss, modifier = Modifier.testTag("confirmDeleteNo")) { Text(stringResource(R.string.action_cancel)) } },
        modifier = Modifier.testTag("confirmDelete"),
    )
}

/** Asks before a form is left with something typed into it that is not saved. */
@Composable
fun DiscardDialog(onKeep: () -> Unit, onDiscard: () -> Unit) {
    PaperDialog(
        onDismissRequest = onKeep,
        title = { Text(stringResource(R.string.discard_title)) },
        text = { Text(stringResource(R.string.discard_text)) },
        confirmButton = { Word(onClick = onDiscard, modifier = Modifier.testTag("discardYes")) { Text(stringResource(R.string.action_discard)) } },
        dismissButton = { Word(onClick = onKeep, modifier = Modifier.testTag("discardNo")) { Text(stringResource(R.string.action_keep_editing)) } },
        modifier = Modifier.testTag("discardDialog"),
    )
}

/** What was a titled card, and is a slip of paper now (see [SlipSection]). */
@Composable
fun SectionCard(title: String?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = SlipSection(title, modifier, content = content)

/**
 * Date picker working in epoch days. [onPick] receives null when the date is cleared, which is only offered where a day may be missing ([clearable]). A date that is
 * typed can be half there or none at all, like the 31st of February: then there is nothing to take over, and the day stays as it is.
 */
@Composable
fun DayPickerDialog(initial: Long?, onDismiss: () -> Unit, clearable: Boolean = true, onPick: (Long?) -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = Dates.toUtcMillis(initial ?: Dates.today()))
    // It is Android's calendar, in the inks of the page.
    PaperTheme(Paper.WHITE) {
        DatePickerDialog(
            onDismissRequest = onDismiss,
            confirmButton = {
                Word(onClick = { state.selectedDateMillis?.let { onPick(Dates.fromUtcMillis(it)) } }, modifier = Modifier.testTag("dayOk"), enabled = state.selectedDateMillis != null) {
                    Text(stringResource(R.string.action_ok))
                }
            },
            dismissButton = {
                // The dialog has room for one thing here.
                Row {
                    if (initial != null && clearable) {
                        Word(onClick = { onPick(null) }, modifier = Modifier.testTag("dayClear"), quiet = true) { Text(stringResource(R.string.action_clear)) }
                    }
                    Word(onClick = onDismiss, quiet = true) { Text(stringResource(R.string.action_cancel)) }
                }
            },
            shape = RoundedCornerShape(2.dp),
            tonalElevation = 0.dp,
            colors = DatePickerDefaults.colors(containerColor = Paper.WHITE.colour(byNight())),
        ) {
            // On a phone that lies on its side there is room for two weeks at the most: the others are scrolled to.
            DatePicker(state = state, modifier = Modifier.verticalScroll(rememberScrollState()), colors = DatePickerDefaults.colors(containerColor = Paper.WHITE.colour(byNight())))
        }
    }
}

/** "3 h 20 min" or "45 min". */
@Composable
fun formatDuration(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return if (h > 0) stringResource(R.string.duration_h_min, h, m) else stringResource(R.string.duration_min, m)
}
