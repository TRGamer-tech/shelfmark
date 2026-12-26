package ch.schmidtbit.shelfmark.ui.friends

import android.content.Context
import android.content.res.Resources
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import ch.schmidtbit.shelfmark.AppContainer
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.Blocked
import ch.schmidtbit.shelfmark.data.model.Friend
import ch.schmidtbit.shelfmark.data.model.FriendBook
import ch.schmidtbit.shelfmark.data.model.Loan
import ch.schmidtbit.shelfmark.data.model.LoanRules
import ch.schmidtbit.shelfmark.data.model.Report
import ch.schmidtbit.shelfmark.data.model.ReportReason
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.WebsitePage
import ch.schmidtbit.shelfmark.ui.components.ConfirmDelete
import ch.schmidtbit.shelfmark.ui.components.SectionTitle
import ch.schmidtbit.shelfmark.ui.openWebsite

// Friends read each other's words: names, the names of lists, reviews, the note of a question for a
// book. Whoever meets something there that has no place among friends can do two things: block the
// person, and report them to whoever runs the server (see "Blocking and reporting" in
// supabase/README.md). Both are on offer where the words are. Neither works for a friend whose shelf
// came as a file: there is nobody on the server to act on, and removing them is enough.

/** What a report is about: a person, by their id and their name, or their [book], or a [loan] with them. */
class ReportAbout(val personId: String, val name: String, val book: FriendBook? = null, val loan: Loan? = null) {
    /**
     * Whether to block the person as well is what is proposed. It is, but for a loan that is still
     * running: a book of one of the two is with the other then, or promised, and they have to find a
     * way to give it back.
     */
    val proposesBlock: Boolean get() = loan?.state?.holdsBook != true

    fun report(reason: ReportReason, words: String) = Report(personId, reason, words.trim(), book?.remoteId, loan?.id)
}

private enum class Asking { REMOVE, BLOCK, REPORT }

/**
 * What can be done about a friend, behind a button with three dots, and what is asked before it is
 * done. [onGone]: they are no friend any more, and their shelf is gone from this device.
 */
@Composable
fun FriendMenu(friend: Friend, onGone: () -> Unit = {}) {
    val container = LocalContainer.current
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var asking by rememberSaveable { mutableStateOf<Asking?>(null) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag("friendMenu")) { Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.action_more)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            @Composable
            fun entry(@StringRes label: Int, tag: String, what: Asking) =
                DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = { open = false; asking = what }, modifier = Modifier.testTag(tag))
            entry(R.string.friends_remove, "friendRemove", Asking.REMOVE)
            if (friend.online) {
                entry(R.string.friends_block, "friendBlock", Asking.BLOCK)
                entry(R.string.report_action, "friendReport", Asking.REPORT)
            }
        }
    }
    when (asking) {
        Asking.REMOVE -> ConfirmDelete(
            title = stringResource(R.string.friends_remove_title, friend.name),
            text = stringResource(R.string.friends_remove_text),
            confirm = stringResource(R.string.friends_remove),
            onDismiss = { asking = null },
        ) {
            asking = null
            container.launch { if (container.server.removeFriend(friend.id)) onGone() else say(context, R.string.server_error_network) }
        }
        Asking.BLOCK -> BlockDialog(friend.id, friend.name, onDismiss = { asking = null }, onBlocked = { asking = null; onGone() })
        Asking.REPORT -> ReportDialog(ReportAbout(friend.id, friend.name), onDismiss = { asking = null }, onReported = { blocked -> asking = null; if (blocked) onGone() })
        null -> Unit
    }
}

private fun say(context: Context, @StringRes text: Int, vararg words: Any) = Toast.makeText(context, context.getString(text, *words), Toast.LENGTH_LONG).show()

/** Blocks somebody and says so. Returns null when it is done, otherwise the reason it is not. */
private suspend fun blockAndSay(container: AppContainer, context: Context, id: String, name: String): String? {
    container.server.block(id, name)?.let { return it }
    say(context, R.string.friends_blocked, name)
    // The loans with them say something else from now on. That may take its time.
    container.launch { container.server.sync() }
    return null
}

/** Asks before somebody is blocked. Until that is done it stays, and says why when it is not. */
@Composable
private fun BlockDialog(id: String, name: String, onDismiss: () -> Unit, onBlocked: () -> Unit) {
    val container = LocalContainer.current
    val context = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.friends_block_title, name)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.friends_block_text, name))
                Problem(problem)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    busy = true
                    problem = null
                    container.launch {
                        problem = blockAndSay(container, context, id, name)
                        busy = false
                        if (problem == null) onBlocked()
                    }
                },
                modifier = Modifier.testTag("blockConfirm"),
            ) { Text(stringResource(R.string.friends_block)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.action_cancel)) } },
        modifier = Modifier.testTag("blockDialog"),
    )
}

/** Why the server did not do what it was asked, in the reader's words. */
@Composable
private fun Problem(reason: String?) {
    if (reason == null) return
    Text(
        // A loan can be gone by now. Everything else is about people and the server.
        stringResource(if (reason == "unknown_loan") loanProblemRes(reason) else serverProblemRes(reason), reason),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(top = 8.dp).testTag("reportProblem"),
    )
}

@StringRes
private fun ReportReason.labelRes(): Int = when (this) {
    ReportReason.ABUSE -> R.string.report_reason_abuse
    ReportReason.HATE -> R.string.report_reason_hate
    ReportReason.SEXUAL -> R.string.report_reason_sexual
    ReportReason.SPAM -> R.string.report_reason_spam
    ReportReason.IMPOSTOR -> R.string.report_reason_impostor
    ReportReason.OTHER -> R.string.report_reason_other
}

private fun titleOf(resources: Resources, about: ReportAbout): String = when {
    about.book != null -> resources.getString(R.string.report_title_book, about.book.title, about.name)
    about.loan != null -> resources.getString(R.string.report_title_loan, about.name)
    else -> resources.getString(R.string.report_title_person, about.name)
}

/**
 * Reports somebody, or one thing of theirs. What it is about has to be said, everything else can be.
 * First the report goes out, then, if that is wanted too, the person is blocked. While that is on its
 * way the dialog waits, and when it does not work everything in it stays and it says why. [onReported]
 * hears whether the person was blocked as well.
 */
@Composable
fun ReportDialog(about: ReportAbout, onDismiss: () -> Unit, onReported: (blocked: Boolean) -> Unit) {
    val container = LocalContainer.current
    val context = LocalContext.current
    var reason by rememberSaveable { mutableStateOf<ReportReason?>(null) }
    var words by rememberSaveable { mutableStateOf("") }
    var block by rememberSaveable { mutableStateOf(about.proposesBlock) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    // What went through already. After a block that did not work the same report is not sent a second time.
    var sent by remember { mutableStateOf<Report?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        // A finger beside it does not throw away what was written.
        properties = DialogProperties(dismissOnClickOutside = words.isBlank()),
        title = { Text(titleOf(LocalResources.current, about)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.report_about), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 4.dp).semantics { heading() })
                Column(Modifier.selectableGroup()) {
                    ReportReason.entries.forEach { each ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .selectable(selected = reason == each, enabled = !busy, role = Role.RadioButton) { reason = each }
                                .padding(vertical = 8.dp)
                                .testTag("reportReason_${each.word}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = reason == each, onClick = null)
                            Spacer(Modifier.width(12.dp))
                            Text(stringResource(each.labelRes()), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = words,
                    onValueChange = { words = it.take(Report.MOST_WORDS) },
                    label = { Text(stringResource(R.string.report_words)) },
                    minLines = 2,
                    maxLines = 6,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().testTag("reportWords"),
                )
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp).toggleable(value = block, enabled = !busy, role = Role.Switch) { block = it }.padding(vertical = 4.dp).testTag("reportBlockToo"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.report_block_too, about.name), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                    Switch(checked = block, onCheckedChange = null, modifier = Modifier.padding(start = 12.dp))
                }
                Text(stringResource(R.string.report_text, about.name), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                Problem(problem)
            }
        },
        confirmButton = {
            TextButton(
                enabled = reason != null && !busy,
                onClick = {
                    val report = about.report(reason ?: return@TextButton, words)
                    val blockToo = block
                    busy = true
                    problem = null
                    container.launch {
                        if (sent != report) {
                            problem = container.server.report(report)
                            if (problem == null) {
                                sent = report
                                say(context, R.string.report_sent)
                            }
                        }
                        if (problem == null && blockToo) problem = blockAndSay(container, context, about.personId, about.name)
                        busy = false
                        if (problem == null) onReported(blockToo)
                    }
                },
                modifier = Modifier.testTag("reportSend"),
            ) { Text(stringResource(R.string.report_send)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.action_cancel)) } },
        modifier = Modifier.testTag("reportDialog"),
    )
}

/** A small button to report something, where it is seen, and the dialog behind it. */
@Composable
fun ReportButton(about: ReportAbout, modifier: Modifier = Modifier, onBlocked: () -> Unit = {}) {
    var asking by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { asking = true }, modifier = modifier.testTag("friendReport")) { Text(stringResource(R.string.report_action)) }
    if (asking) ReportDialog(about, onDismiss = { asking = false }, onReported = { blocked -> asking = false; if (blocked) onBlocked() })
}

/** Whether the other side of this loan wrote something in it: the note of whoever asked, or why the lender said no. */
val Loan.theirWords: Boolean get() = if (lender) note.isNotBlank() else reason.isNotBlank() && reason != LoanRules.TAKEN

/** The button to report a loan, where the other side wrote something in it. */
@Composable
fun LoanReport(loan: Loan, modifier: Modifier = Modifier, onBlocked: () -> Unit = {}) {
    if (loan.theirWords) ReportButton(ReportAbout(loan.peerId, loanPeer(LocalResources.current, loan), loan = loan), modifier, onBlocked)
}

/** Whom the reader has blocked, and the way to take it back. */
@Composable
fun BlockedPeople(people: List<Blocked>) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val someone = stringResource(R.string.friends_someone)
    val unblock = stringResource(R.string.friends_unblock)
    Column(Modifier.fillMaxWidth().testTag("blockedPeople")) {
        SectionTitle(stringResource(R.string.friends_blocked_title))
        Text(
            stringResource(R.string.friends_blocked_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp),
        )
        people.forEach { person ->
            val name = person.name.ifBlank { someone }
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(
                    onClick = {
                        container.launch {
                            val failed = container.server.unblock(person.id)
                            if (failed == null) say(context, R.string.friends_unblocked, name) else say(context, serverProblemRes(failed), failed)
                            container.server.sync()
                        }
                    },
                    // With more than one of these it is heard whose it is.
                    modifier = Modifier.testTag("unblock_${person.id}").semantics { contentDescription = "$unblock: $name" },
                ) { Text(unblock) }
            }
        }
    }
}

/** For whoever runs the server: so many reports are waiting, and where they are. */
@Composable
fun ReportsWaiting(count: Int) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).testTag("reportsWaiting")) {
        Text(pluralStringResource(R.plurals.reports_waiting, count, count), style = MaterialTheme.typography.labelLarge)
        Text(stringResource(R.string.reports_waiting_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The way to the house rules, which are a page of the website. Nothing where the build knows of none. */
@Composable
fun RulesLink(@StringRes label: Int = R.string.rules_read, modifier: Modifier = Modifier) {
    val container = LocalContainer.current
    val context = LocalContext.current
    if (container.website.isEmpty()) return
    TextButton(onClick = { openWebsite(context, container.website, WebsitePage.RULES) }, modifier = modifier.testTag("rulesLink")) { Text(stringResource(label)) }
}
