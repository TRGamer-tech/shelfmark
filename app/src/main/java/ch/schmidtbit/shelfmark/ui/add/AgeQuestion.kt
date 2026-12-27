package ch.schmidtbit.shelfmark.ui.add

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.ui.paper.PaperDialog
import ch.schmidtbit.shelfmark.ui.paper.Word

/** Asked before the first book for adults is shown. With [found] it is about a book that somebody has in hand, or tapped on. */
@Composable
fun AgeQuestion(onYes: () -> Unit, onDismiss: () -> Unit, found: Boolean = false) {
    val text = stringResource(R.string.adult_question_text)
    PaperDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.adult_question_title)) },
        text = { Text(if (found) stringResource(R.string.adult_this_book) + " " + text else text, Modifier.testTag("ageQuestion")) },
        confirmButton = { Word(onClick = onYes, modifier = Modifier.testTag("ageYes")) { Text(stringResource(R.string.adult_question_yes)) } },
        dismissButton = { Word(onClick = onDismiss, modifier = Modifier.testTag("ageNo")) { Text(stringResource(R.string.action_cancel)) } },
    )
}
