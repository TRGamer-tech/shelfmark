package ch.schmidtbit.shelfmark.ui.friends

import android.content.Context
import android.content.res.Resources
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import ch.schmidtbit.shelfmark.ui.openWebsite
import ch.schmidtbit.shelfmark.ui.paper.CardLine
import ch.schmidtbit.shelfmark.ui.paper.Choice
import ch.schmidtbit.shelfmark.ui.paper.Hand
import ch.schmidtbit.shelfmark.ui.paper.PaperDialog
import ch.schmidtbit.shelfmark.ui.paper.PaperMenuItem
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.PrintedDots
import ch.schmidtbit.shelfmark.ui.paper.RuledField
import ch.schmidtbit.shelfmark.ui.paper.SlipSection
import ch.schmidtbit.shelfmark.ui.paper.TickLine
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.fitted
import ch.schmidtbit.shelfmark.ui.paper.inks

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

/** The dots on a friend's card are printed lighter than its words. */
private val Dots = Color(0xFF6D5F53)

/** One of the things that can be done about a friend, and what asks before it is done. */
private class Deed(@param:StringRes val label: Int, val icon: ImageVector, val tag: String, val asks: Asking)

/** Somebody whose shelf came as a file cannot be blocked or reported (see above). */
private fun deedsFor(friend: Friend): List<Deed> = listOfNotNull(
    Deed(R.string.friends_remove, Icons.Rounded.Delete, "friendRemove", Asking.REMOVE),
    Deed(R.string.friends_block, Icons.Rounded.Block, "friendBlock", Asking.BLOCK).takeIf { friend.online },
    Deed(R.string.report_action, Icons.Rounded.Flag, "friendReport", Asking.REPORT).takeIf { friend.online },
)

/**
 * What can be done about a friend, behind a button with three dots, and what is asked before it is
 * done. [onGone]: they are no friend any more, and their shelf is gone from this device.
 */
@Composable
fun FriendMenu(friend: Friend, onGone: () -> Unit = {}) {
    var asking by rememberSaveable { mutableStateOf<Asking?>(null) }
    // With more than one of these it is heard whose it is.
    PrintedDots(Icons.Rounded.MoreVert, "${stringResource(R.string.action_more)}: ${friend.name}", tint = Dots, tag = "friendMenu") { close ->
        deedsFor(friend).forEach { deed ->
            PaperMenuItem({ Text(stringResource(deed.label)) }, { close(); asking = deed.asks }, Modifier.testTag(deed.tag), { Icon(deed.icon, contentDescription = null) })
        }
    }
    AskingAbout(friend, asking, onDone = { asking = null }, onGone)
}

/**
 * The same as lines on the card of a friend's library. [onSure] hears when the reader has said yes, before the answer of the server is there, and false when
 * it did not work after all: the friend goes from this device somewhere in between.
 */
@Composable
fun FriendLines(friend: Friend, onSure: (Boolean) -> Unit = {}, onGone: () -> Unit = {}) {
    var asking by rememberSaveable { mutableStateOf<Asking?>(null) }
    deedsFor(friend).forEach { deed -> CardLine(deed.icon, stringResource(deed.label), { asking = deed.asks }, Modifier.testTag(deed.tag)) }
    AskingAbout(friend, asking, onDone = { asking = null }, onGone, onSure)
}

@Composable
private fun AskingAbout(friend: Friend, asking: Asking?, onDone: () -> Unit, onGone: () -> Unit, onSure: (Boolean) -> Unit = {}) {
    val container = LocalContainer.current
    val context = LocalContext.current
    when (asking) {
        Asking.REMOVE -> EndDialog(
            title = stringResource(R.string.friends_remove_title, friend.name),
            text = stringResource(R.string.friends_remove_text),
            confirm = stringResource(R.string.friends_remove),
            tag = "confirmDelete", confirmTag = "confirmDeleteYes", onDismiss = onDone, onSure = onSure, onEnded = { onDone(); onGone() },
        ) { removed(container, friend.id) }
        Asking.BLOCK -> EndDialog(
            title = stringResource(R.string.friends_block_title, friend.name),
            text = stringResource(R.string.friends_block_text, friend.name),
            confirm = stringResource(R.string.friends_block),
            tag = "blockDialog", confirmTag = "blockConfirm", onDismiss = onDone, onSure = onSure, onEnded = { onDone(); onGone() },
        ) { blockAndSay(container, context, friend.id, friend.name) }
        Asking.REPORT -> ReportDialog(ReportAbout(friend.id, friend.name), onDismiss = onDone, onReported = { blocked -> onDone(); if (blocked) onGone() })
        null -> Unit
    }
}

private fun say(context: Context, @StringRes text: Int, vararg words: Any) = Toast.makeText(context, context.getString(text, *words), Toast.LENGTH_LONG).show()

/** Ends a friendship. Returns null when it is done, otherwise the reason it is not. */
private suspend fun removed(container: AppContainer, id: String): String? {
    container.server.removeFriend(id)?.let { return it }
    // The open questions between the two ended with the friendship.
    container.launch { container.remember(container.server.sync()) }
    return null
}

/** Blocks somebody and says so. Returns null when it is done, otherwise the reason it is not. */
private suspend fun blockAndSay(container: AppContainer, context: Context, id: String, name: String): String? {
    container.server.block(id, name)?.let { return it }
    say(context, R.string.friends_blocked, name)
    // The loans with them say something else from now on. That may take its time.
    container.launch { container.server.sync() }
    return null
}

/**
 * Asks before a friendship ends. Until [act] is through it stays, and says why when it did not work: the answer can take
 * its time, and whoever had gone on in the meantime would be sent back by it from wherever they are. [act] returns null
 * when it is done, otherwise the reason it is not.
 */
@Composable
private fun EndDialog(
    title: String, text: String, confirm: String, tag: String, confirmTag: String,
    onDismiss: () -> Unit, onSure: (Boolean) -> Unit, onEnded: () -> Unit, act: suspend () -> String?,
) {
    val container = LocalContainer.current
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    PaperDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(text)
                Problem(problem)
            }
        },
        confirmButton = {
            Word(
                enabled = !busy,
                onClick = {
                    busy = true
                    problem = null
                    onSure(true)
                    container.launch {
                        val failed = act()
                        problem = failed
                        busy = false
                        if (failed == null) onEnded() else onSure(false)
                    }
                },
                modifier = Modifier.testTag(confirmTag),
            ) { Text(confirm) }
        },
        dismissButton = { Word(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.action_cancel)) } },
        modifier = Modifier.testTag(tag),
    )
}

/** Why the server did not do what it was asked, in the reader's words. */
@Composable
private fun Problem(reason: String?) {
    if (reason == null) return
    Text(
        // A loan can be gone by now. Everything else is about people and the server.
        stringResource(if (reason == "unknown_loan") loanProblemRes(reason) else serverProblemRes(reason), reason),
        Modifier.padding(top = 8.dp).testTag("reportProblem").semantics { liveRegion = LiveRegionMode.Polite },
        color = inks().red, style = Print(15f, 19f, weight = 600),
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

/** The circle around a reason is one line high. In large letters a long one is set smaller instead of being cut: what is reported has to be read to the end. */
private const val REASON_SMALLEST = 0.55f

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
    PaperDialog(
        // A finger beside it does not throw away what was written.
        onDismissRequest = { if (!busy && words.isBlank()) onDismiss() },
        title = { Text(titleOf(LocalResources.current, about)) },
        text = {
            // The way back does, as before.
            BackHandler(enabled = !busy && words.isNotBlank(), onBack = onDismiss)
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.report_about), Modifier.padding(bottom = 4.dp).semantics { heading() }, style = Print(16f, 22f, weight = 600))
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    ReportReason.entries.forEach { each ->
                        Choice(
                            reason == each, onClick = { reason = each },
                            label = { Text(stringResource(each.labelRes()), Modifier.fitted(REASON_SMALLEST), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.padding(end = 9.dp).testTag("reportReason_${each.word}"), enabled = !busy, several = false,
                        )
                    }
                }
                RuledField(
                    value = words,
                    onValueChange = { words = it.take(Report.MOST_WORDS) },
                    label = stringResource(R.string.report_words),
                    minLines = 2,
                    maxLines = 6,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp).testTag("reportWords"),
                )
                TickLine(stringResource(R.string.report_block_too, about.name), null, block, "reportBlockToo", Modifier.padding(top = 6.dp), enabled = !busy) { block = it }
                Text(stringResource(R.string.report_text, about.name), Modifier.padding(top = 4.dp), color = inks().soft, style = Print(13.5f, 17f))
                Problem(problem)
            }
        },
        confirmButton = {
            Word(
                enabled = reason != null && !busy,
                onClick = {
                    val report = about.report(reason ?: return@Word, words)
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
        dismissButton = { Word(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.action_cancel)) } },
        modifier = Modifier.testTag("reportDialog"),
    )
}

/** A quiet word to report something, where it is seen, and the dialog behind it. */
@Composable
fun ReportButton(about: ReportAbout, modifier: Modifier = Modifier, onBlocked: () -> Unit = {}) {
    var asking by rememberSaveable { mutableStateOf(false) }
    Word(onClick = { asking = true }, quiet = true, modifier = modifier.testTag("friendReport")) { Text(stringResource(R.string.report_action), style = Print(14f, 18f, weight = 600)) }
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
fun BlockedPeople(people: List<Blocked>, modifier: Modifier = Modifier) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val someone = stringResource(R.string.friends_someone)
    val unblock = stringResource(R.string.friends_unblock)
    SlipSection(stringResource(R.string.friends_blocked_title), modifier.testTag("blockedPeople")) {
        Text(stringResource(R.string.friends_blocked_hint), color = inks().soft, style = Print(15f, 20f))
        people.forEach { person ->
            val name = person.name.ifBlank { someone }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f), color = inks().hand, style = Hand(23f, 27f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Word(
                    onClick = {
                        container.launch {
                            val failed = container.server.unblock(person.id)
                            if (failed == null) say(context, R.string.friends_unblocked, name) else say(context, serverProblemRes(failed), failed)
                            container.server.sync()
                        }
                    },
                    // With more than one of these it is heard whose it is.
                    modifier = Modifier.testTag("unblock_${person.id}").semantics { contentDescription = "$unblock: $name" },
                ) { Text(unblock, Modifier.clearAndSetSemantics { }) }
            }
        }
    }
}

/** For whoever runs the server: so many reports are waiting, and where they are. */
@Composable
fun ReportsWaiting(count: Int, modifier: Modifier = Modifier) {
    SlipSection(null, modifier.testTag("reportsWaiting")) {
        Text(pluralStringResource(R.plurals.reports_waiting, count, count), color = inks().red, style = Print(17f, 22f, weight = 600))
        Text(stringResource(R.string.reports_waiting_text), color = inks().ink, style = Print(15f, 20f))
    }
}

/** The way to the house rules, which are a page of the website. Nothing where the build knows of none. */
@Composable
fun RulesLink(@StringRes label: Int = R.string.rules_read, modifier: Modifier = Modifier) {
    val container = LocalContainer.current
    val context = LocalContext.current
    if (container.website.isEmpty()) return
    Word(onClick = { openWebsite(context, container.website, WebsitePage.RULES) }, modifier = modifier.testTag("rulesLink")) { Text(stringResource(label)) }
}
