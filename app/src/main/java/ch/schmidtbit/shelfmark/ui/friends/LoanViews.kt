@file:OptIn(ExperimentalMaterial3Api::class)

package ch.schmidtbit.shelfmark.ui.friends

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.Loan
import ch.schmidtbit.shelfmark.data.model.LoanAction
import ch.schmidtbit.shelfmark.data.model.LoanRules
import ch.schmidtbit.shelfmark.data.repo.ServerSync
import ch.schmidtbit.shelfmark.data.share.picture
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.components.BookCover
import ch.schmidtbit.shelfmark.ui.components.DaysInOurWords
import ch.schmidtbit.shelfmark.ui.components.rememberPickedDay
import ch.schmidtbit.shelfmark.ui.paper.Hand
import ch.schmidtbit.shelfmark.ui.paper.LeatherButton
import ch.schmidtbit.shelfmark.ui.paper.Paper
import ch.schmidtbit.shelfmark.ui.paper.PaperDialog
import ch.schmidtbit.shelfmark.ui.paper.PaperTheme
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.RuledField
import ch.schmidtbit.shelfmark.ui.paper.SlipSection
import ch.schmidtbit.shelfmark.ui.paper.Stamp
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.appLanguage
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.paper.stampDay
import ch.schmidtbit.shelfmark.ui.rememberToday
import ch.schmidtbit.shelfmark.util.Dates

// A loan shows up in three places: the list of loans, the page of the book it is about, and
// the friend's shelf it was asked from. It says the same and offers the same steps in all three.

/** How long a book is lent for when the lender picks a day and has no other in mind: four weeks. */
private const val USUAL_LOAN_DAYS = 28L

/** The steps that open a dialog before anything is sent: they need a day or a word, or cannot be taken back. */
private val ASKS_FIRST = setOf(LoanAction.AGREE, LoanAction.SET_DUE, LoanAction.DECLINE, LoanAction.CANCEL, LoanAction.CLOSE)

/** How a loan stands: the sentence, the lender's reason, the day, and what the borrower wrote. */
@Composable
fun LoanStatus(loan: Loan, modifier: Modifier = Modifier) {
    val resources = LocalResources.current
    val inks = inks()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(loanLine(resources, loan), Modifier.testTag("loanLine"), color = inks.ink, style = Print(17f, 22f))
        loanReason(resources, loan)?.let { Text(it, color = inks.soft, style = Print(15f, 19f)) }
        loanDue(resources, loan, rememberToday().toEpochDay())?.let { DueWords(loan, it) }
        if (loan.note.isNotBlank()) Text(stringResource(R.string.loan_note, loan.note), color = inks.hand, style = Hand(21f, 25f, weight = 500))
    }
}

/** The day a book is wanted back by, stamped into its sentence: in red once it has passed. */
@Composable
private fun DueWords(loan: Loan, due: LoanDue) {
    val inks = inks()
    val day = loan.dueOn
    val written = day?.let { Dates.format(it) }.orEmpty()
    val at = if (written.isEmpty()) -1 else due.text.indexOf(written)
    val colour = if (due.late) inks.red else inks.soft
    val words: @Composable (String) -> Unit = { Text(it, Modifier.padding(vertical = 2.dp), color = colour, style = Print(15.5f, 20f, weight = 600)) }
    // To a screen reader it is the sentence it always was.
    FlowRow(
        Modifier.testTag("loanDue").clearAndSetSemantics { text = AnnotatedString(due.text) },
        horizontalArrangement = Arrangement.spacedBy(7.dp), itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (day == null || at < 0) words(due.text) else {
            due.text.take(at).trim().takeIf { it.isNotEmpty() }?.let { words(it) }
            Stamp(stampDay(day, appLanguage()), colour = if (due.late) inks.stampRed else inks.stamp, size = 14f)
            due.text.drop(at + written.length).trim().takeIf { it.isNotEmpty() }?.let { words(it) }
        }
    }
}

/**
 * The steps the reader can take from where the loan stands, as buttons. A step that is
 * not to be taken lightly, or that needs a word or a day, asks first. [more] stands behind them.
 */
@Composable
fun LoanButtons(loan: Loan, modifier: Modifier = Modifier, more: (@Composable () -> Unit)? = null) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val resources = LocalResources.current
    var busy by remember { mutableStateOf(false) }
    // The step that waits for an answer in a dialog. It is still asked about after the phone was turned.
    var asking by rememberSaveable { mutableStateOf<LoanAction?>(null) }

    fun take(action: LoanAction, due: Long? = null, reason: String = "") {
        asking = null
        busy = true
        container.launch {
            val failed = container.server.loanAct(loan.id, action, due, reason, look = false)
            // The step is on the card. The look that follows is for friends and the other devices, and may have to wait for one that is on its way.
            if (failed == null) busy = false
            if (failed != ServerSync.NETWORK) container.server.sync()
            busy = false
            if (failed != null) Toast.makeText(context, context.getString(loanProblemRes(failed), failed), Toast.LENGTH_LONG).show()
        }
    }

    FlowRow(modifier.fillMaxWidth().offset(x = (-8).dp), horizontalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        LoanRules.actions(loan).forEach { action ->
            val tag = Modifier.testTag("loan_" + action.word)
            val onClick: () -> Unit = {
                if (action in ASKS_FIRST) {
                    asking = action
                } else {
                    take(action)
                }
            }
            val label = stringResource(action.labelRes())
            when (action) {
                // What moves the loan on is what is expected: a label of leather. Everything else is a word.
                LoanAction.AGREE, LoanAction.HAND, LoanAction.RECEIVE, LoanAction.GIVE_BACK, LoanAction.TAKE_BACK ->
                    LeatherButton(onClick = onClick, enabled = !busy, modifier = tag) { Text(label) }
                // What changes it without moving it.
                LoanAction.SET_DUE, LoanAction.CANCEL -> Word(onClick = onClick, enabled = !busy, quiet = true, modifier = tag) { Text(label) }
                else -> Word(onClick = onClick, enabled = !busy, modifier = tag) { Text(label) }
            }
        }
        more?.invoke()
    }

    val who = loanPeer(resources, loan)
    // While it was asked the loan can have moved on, on the other side or while the app was closed. Then the question is no longer one.
    when (asking?.takeIf { it in LoanRules.actions(loan) }) {
        LoanAction.AGREE -> DueDialog(
            title = stringResource(R.string.loan_yes_title, loan.title, who),
            text = stringResource(R.string.loan_yes_text, who),
            initial = null,
            onDismiss = { asking = null },
            onChosen = { day -> take(LoanAction.AGREE, due = day) },
        )
        LoanAction.SET_DUE -> DueDialog(
            title = stringResource(R.string.loan_due_title),
            text = null,
            initial = loan.dueOn,
            onDismiss = { asking = null },
            onChosen = { day -> take(LoanAction.SET_DUE, due = day) },
        )
        LoanAction.DECLINE -> ReasonDialog(
            title = stringResource(R.string.loan_no_title, who),
            confirm = stringResource(R.string.loan_no),
            onDismiss = { asking = null },
            onConfirm = { reason -> take(LoanAction.DECLINE, reason = reason) },
        )
        LoanAction.CANCEL -> ReasonDialog(
            title = stringResource(R.string.loan_cancel_title),
            confirm = stringResource(R.string.loan_cancel),
            onDismiss = { asking = null },
            onConfirm = { reason -> take(LoanAction.CANCEL, reason = reason) },
        )
        LoanAction.CLOSE -> PaperDialog(
            onDismissRequest = { asking = null },
            title = { Text(stringResource(R.string.loan_close)) },
            text = { Text(stringResource(R.string.loan_close_text, who)) },
            confirmButton = { Word(onClick = { take(LoanAction.CLOSE) }, modifier = Modifier.testTag("loanConfirm")) { Text(stringResource(R.string.action_yes)) } },
            dismissButton = { Word(onClick = { asking = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
        else -> Unit
    }
}

/**
 * Asks when the book is wanted back: by a day, or whenever. Both are an answer, so neither
 * is the default, and the reader picks one.
 */
@Composable
private fun DueDialog(title: String, text: String?, initial: Long?, onDismiss: () -> Unit, onChosen: (Long?) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    if (!picking) {
        val words: (@Composable () -> Unit)? = if (text == null) null else { -> Text(text) }
        PaperDialog(
            onDismissRequest = onDismiss,
            title = { Text(title) },
            text = words,
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    Word(onClick = { picking = true }, modifier = Modifier.testTag("dueByDate")) { Text(stringResource(R.string.loan_due_pick)) }
                    Word(onClick = { onChosen(null) }, modifier = Modifier.testTag("dueOpen")) { Text(stringResource(R.string.loan_due_open)) }
                    Word(onClick = onDismiss, quiet = true) { Text(stringResource(R.string.action_cancel)) }
                }
            },
            modifier = Modifier.testTag("dueDialog"),
        )
        return
    }
    val today = Dates.today()
    val state = rememberPickedDay(
        maxOf(initial ?: (today + USUAL_LOAN_DAYS), today),
        // A book cannot be wanted back before it is lent.
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean = Dates.fromUtcMillis(utcTimeMillis) >= today
            override fun isSelectableYear(year: Int): Boolean = year >= Dates.yearOf(today)
        },
    )
    // It is Android's calendar, in the inks of the page.
    PaperTheme(Paper.WHITE) {
        DatePickerDialog(
            onDismissRequest = onDismiss,
            confirmButton = {
                Word(
                    enabled = state.selectedDateMillis != null,
                    onClick = { state.selectedDateMillis?.let { onChosen(Dates.fromUtcMillis(it)) } },
                    modifier = Modifier.testTag("dueDayOk"),
                ) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = { Word(onClick = onDismiss, quiet = true) { Text(stringResource(R.string.action_cancel)) } },
        ) {
            DatePicker(
                state = state,
                dateFormatter = DaysInOurWords,
                title = { Text(stringResource(R.string.loan_due_date), modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)) },
            )
        }
    }
}

/** Asks before a no or a yes taken back, and lets the lender say why. Nobody has to. */
@Composable
private fun ReasonDialog(title: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var reason by rememberSaveable { mutableStateOf("") }
    PaperDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            RuledField(
                value = reason,
                onValueChange = { reason = it.take(200) },
                label = stringResource(R.string.loan_no_reason),
                byHand = true,
                modifier = Modifier.fillMaxWidth().testTag("loanReason"),
            )
        },
        confirmButton = { Word(onClick = { onConfirm(reason.trim()) }, modifier = Modifier.testTag("loanConfirm")) { Text(confirm) } },
        dismissButton = { Word(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** A cover on a slip. */
private val COVER_WIDE = 52.dp
private val COVER_HIGH = 78.dp

/**
 * A loan in a list, on a slip of its own: which book, with whom, how it stands, and the steps open to the
 * reader. [onOpenBook] is there when the book stands in the reader's own library, which
 * is the lent book for the lender and the borrowed copy for the borrower.
 */
@Composable
fun LoanCard(loan: Loan, onOpenBook: (() -> Unit)?, modifier: Modifier = Modifier, cover: Any? = loan.picture) {
    val resources = LocalResources.current
    val open by rememberUpdatedState(onOpenBook)
    SlipSection(null, modifier.testTag("loanCard")) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            // A tap on the cover opens the book as well. To a screen reader the line beside it is enough.
            Box(if (onOpenBook != null) Modifier.pointerInput(Unit) { detectTapGestures { open?.invoke() } } else Modifier) {
                BookCover(loan.title, loan.authors, cover, Modifier.size(COVER_WIDE, COVER_HIGH), cornerRadius = 2.dp, elevation = 2.dp, tiny = true, ratio = null)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(if (loan.lender) R.string.loan_line_lender else R.string.loan_line_borrower, loan.title, loanPeer(resources, loan)),
                    Modifier
                        .testTag("loanBook")
                        .then(if (onOpenBook != null) Modifier.clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = stringResource(R.string.loan_open_book), onClick = onOpenBook) else Modifier)
                        .padding(bottom = 4.dp),
                    color = inks().ink, style = Print(19f, 23f, weight = 600), maxLines = 4, overflow = TextOverflow.Ellipsis,
                )
                LoanStatus(loan)
            }
        }
        LoanButtons(loan, Modifier.padding(top = 6.dp)) {
            if (onOpenBook != null) Word(onClick = onOpenBook, quiet = true, modifier = Modifier.testTag("loanOpenBook")) { Text(stringResource(R.string.loan_open_book)) }
            // Words of the other side can be reported where they are read.
            LoanReport(loan)
        }
    }
}
