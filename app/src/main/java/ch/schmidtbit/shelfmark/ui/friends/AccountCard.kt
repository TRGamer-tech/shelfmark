package ch.schmidtbit.shelfmark.ui.friends

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandIn
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.repo.Keep
import ch.schmidtbit.shelfmark.data.repo.SyncResult
import ch.schmidtbit.shelfmark.data.server.ServerException
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.WebsitePage
import ch.schmidtbit.shelfmark.ui.components.LocalMotion
import ch.schmidtbit.shelfmark.ui.openWebsite
import ch.schmidtbit.shelfmark.ui.paper.LeatherButton
import ch.schmidtbit.shelfmark.ui.paper.LibraryCard
import ch.schmidtbit.shelfmark.ui.paper.PaperDialog
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.RuledField
import ch.schmidtbit.shelfmark.ui.paper.Slip
import ch.schmidtbit.shelfmark.ui.paper.TurningPages
import ch.schmidtbit.shelfmark.ui.paper.Typed
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.work.Notifier
import java.text.DateFormat
import java.util.Date

/** Says in the user's words why signing in or the server did not do what was asked. */
@Composable
fun serverProblem(reason: String): String = stringResource(serverProblemRes(reason), reason)

/** The text for [reason]. It takes the reason itself as its one argument, for the case that there are no better words. */
@StringRes
fun serverProblemRes(reason: String): Int = when (reason) {
    "network" -> R.string.server_error_network
    // The server has no such function: it was set up for an older version of the app.
    "setup" -> R.string.server_error_setup
    // And the other way round: the server has moved on and this app has not.
    "outdated" -> R.string.server_error_outdated
    // The library on the account was saved by a newer version, or is damaged. It is left alone.
    "unreadable" -> R.string.server_error_unreadable
    // Nobody foresaw this one. The sync gave up, the app and the library are as they were.
    "unexpected" -> R.string.server_error_unexpected
    "key" -> R.string.server_error_key
    "unknown_code" -> R.string.server_error_unknown_code
    "blocked" -> R.string.server_error_blocked
    // Friends no more, and no loan between the two: there is nobody left to block or report.
    "unknown_person" -> R.string.server_error_unknown_person
    "own_code" -> R.string.server_error_own_code
    "full" -> R.string.server_error_full
    "too_large" -> R.string.server_error_too_large
    // Both hold books, and nobody has said yet which count.
    "choose" -> R.string.server_error_choose
    "not_put_aside" -> R.string.server_error_not_put_aside
    "no_server" -> R.string.server_error_none
    "signed_out", "expired", "refresh_token_not_found" -> R.string.account_error_signed_out
    "invalid_credentials" -> R.string.account_error_credentials
    "user_already_exists", "email_exists" -> R.string.account_error_exists
    "weak_password" -> R.string.account_error_weak
    "email_not_confirmed" -> R.string.account_error_unconfirmed
    "validation_failed", "email_address_invalid" -> R.string.account_error_email
    // Not the reader's doing: the mail service of the server has sent all it may for now.
    "over_email_send_rate_limit" -> R.string.account_error_mail_limit
    "email_address_not_authorized" -> R.string.account_error_mail_refused
    "over_request_rate_limit" -> R.string.account_error_rate
    "signup_disabled" -> R.string.account_error_closed
    else -> R.string.server_error_other
}

/** "ABCDEFGHJK" reads better as "ABCDE-FGHJK". */
fun displayCode(code: String): String = code.chunked(5).joinToString("-")

/** A friend code as [displayCode] writes it, standing by itself between other words. */
private val CodeAmongWords = Regex("(?<![\\p{L}\\p{N}])[A-Z2-9]{5}-[A-Z2-9]{5}(?![\\p{L}\\p{N}])")

/** More than a code and the spaces somebody puts into it does not fit into its field. */
private const val CODE_MOST = 16

/**
 * What the field for a friend code makes of [text]. Messengers copy a message only as a whole, so it finds the code in
 * the words that were sent with it ("Share code"). That one is the last thing in there.
 */
internal fun friendCodeIn(text: String): String = text.uppercase().let { words -> CodeAmongWords.findAll(words).lastOrNull()?.value ?: words.take(CODE_MOST) }

/** When the app last looked at the server, or that it is doing so. */
@Composable
internal fun syncState(running: Boolean, lastSyncAt: Long): String = when {
    running -> stringResource(R.string.server_syncing)
    lastSyncAt > 0 -> stringResource(R.string.server_last_sync, DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(lastSyncAt)))
    else -> stringResource(R.string.server_never_synced)
}

/**
 * E-mail and password, to sign in or to make an account. One account is what puts the same
 * library on every phone and on the website, and what friends are connected to.
 * [onSignedIn] hears about it once somebody is in, with what the first exchange brought.
 *
 * These are the lines of the form. They stand on whatever paper is there; the form for a library card is [AccountCard].
 */
@Composable
fun AccountForm(onSignedIn: ((SyncResult) -> Unit)? = null) {
    val container = LocalContainer.current
    val context = LocalContext.current
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<Int?>(null) }
    // A new account whose owner still has to open the link in the confirmation mail.
    var awaitingConfirmation by rememberSaveable { mutableStateOf(false) }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    /** [quiet] is the try the app makes by itself: it says nothing when it was too early. */
    fun finish(result: SyncResult?, quiet: Boolean = false) {
        busy = false
        when (result) {
            // A new account that has to confirm its address first.
            null -> {
                notice = R.string.account_confirm_email
                awaitingConfirmation = true
            }
            is SyncResult.Failed -> if (!quiet) problem = result.reason
            else -> {
                awaitingConfirmation = false
                notice = null
                container.remember(result)
                password = ""
                // What a friend does to a loan should not have to wait until the app is opened.
                if (Build.VERSION.SDK_INT >= 33 && !Notifier.allowed(context)) {
                    runCatching { askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) }
                }
                onSignedIn?.invoke(result)
            }
        }
    }

    fun go(create: Boolean) {
        busy = true
        problem = null
        notice = null
        container.launch { finish(if (create) container.server.signUp(email, password) else container.server.signIn(email, password)) }
    }

    // Back from the mail or the browser, where the link was opened: nobody should have to
    // guess that "Sign in" is the next thing to tap. The app tries it by itself.
    val waiting by rememberUpdatedState(awaitingConfirmation && !busy && password.isNotEmpty())
    LifecycleResumeEffect(Unit) {
        if (waiting) {
            busy = true
            container.launch { finish(container.server.signIn(email, password), quiet = true) }
        }
        onPauseOrDispose { }
    }

    Column(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            RuledField(
                value = email,
                onValueChange = { email = it.trim() },
                label = stringResource(R.string.account_email),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth().testTag("accountEmail"),
            )
            RuledField(
                value = password,
                onValueChange = { password = it },
                label = stringResource(R.string.account_password),
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth().testTag("accountPassword"),
            )
        }
        // What it says while it goes away.
        var said by remember { mutableStateOf("") }
        problem?.let { said = it }
        val moves = LocalMotion.current
        AnimatedVisibility(visible = problem != null, enter = if (moves) fadeIn() + expandIn() else EnterTransition.None, exit = if (moves) shrinkOut() + fadeOut() else ExitTransition.None) {
            Text(
                serverProblem(said), Modifier.padding(top = 10.dp).testTag("accountProblem").semantics { liveRegion = LiveRegionMode.Polite },
                color = inks().red, style = Print(15f, 19f, weight = 600),
            )
        }
        notice?.let { Text(stringResource(it), Modifier.padding(top = 10.dp).testTag("accountNotice").semantics { liveRegion = LiveRegionMode.Polite }, color = inks().green, style = Print(15.5f, 20f, weight = 600)) }
        val ready = !busy && "@" in email && password.length >= 6
        LeatherButton(onClick = { go(create = false) }, enabled = ready, modifier = Modifier.offset(x = (-8).dp).padding(top = 10.dp).testTag("signIn")) {
            if (busy) TurningPages(wide = 28.dp)
            Text(stringResource(R.string.account_sign_in))
        }
        FlowRow(Modifier.offset(x = (-8).dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Word(onClick = { go(create = true) }, enabled = ready, modifier = Modifier.testTag("signUp")) { Text(stringResource(R.string.account_sign_up)) }
            Word(
                enabled = !busy && "@" in email,
                quiet = true,
                onClick = {
                    busy = true
                    problem = null
                    container.launch {
                        val failed = container.server.recover(email)
                        busy = false
                        if (failed == null) notice = R.string.account_reset_sent else problem = failed
                    }
                },
                modifier = Modifier.testTag("forgotPassword"),
            ) { Text(stringResource(R.string.account_forgot)) }
        }
        // Whoever creates an account should be able to read first what goes with it, and what is kept, and where.
        if (container.website.isNotEmpty()) {
            Text(stringResource(R.string.rules_account), Modifier.padding(top = 8.dp), color = inks().soft, style = Print(13.5f, 17f))
            RulesLink(modifier = Modifier.offset(x = (-8).dp))
            Text(stringResource(R.string.account_privacy_hint), color = inks().soft, style = Print(13.5f, 17f))
            Word(onClick = { openWebsite(context, container.website, WebsitePage.PRIVACY) }, quiet = true, modifier = Modifier.offset(x = (-8).dp).testTag("accountPrivacy")) { Text(stringResource(R.string.legal_privacy)) }
        }
    }
}

/** The first card on the page of the friends while nobody is signed in: the form for a library card. It says what one is good for, and signs in. */
@Composable
fun AccountCard(modifier: Modifier = Modifier, onSignedIn: ((SyncResult) -> Unit)? = null) {
    LibraryCard(modifier.fillMaxWidth().testTag("accountCard")) {
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 12.dp)) {
            Text(stringResource(R.string.account_pitch), Modifier.padding(bottom = 16.dp), color = inks().ink, style = Print(15.5f, 20f))
            AccountForm(onSignedIn)
        }
    }
}

/** What went wrong between this device and the server, on a slip below the card it is about. */
@Composable
internal fun ServerProblemSlip(reason: String, modifier: Modifier = Modifier) {
    Slip(modifier.padding(horizontal = 18.dp).fillMaxWidth(), padding = PaddingValues(horizontal = 16.dp, vertical = 11.dp)) {
        Text(serverProblem(reason), Modifier.testTag("serverProblem").semantics { liveRegion = LiveRegionMode.Polite }, color = inks().red, style = Print(15f, 19f, weight = 600))
    }
}

@Composable
internal fun AddFriendDialog(onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val context = LocalContext.current
    var code by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    PaperDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.server_add_friend)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.server_add_friend_text))
                RuledField(
                    value = code,
                    onValueChange = { code = friendCodeIn(it); problem = null },
                    label = stringResource(R.string.server_code_label),
                    singleLine = true,
                    isError = problem != null,
                    textStyle = Typed(19f, 24f, bold = true, spacing = 0.6f),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth().testTag("friendCodeField"),
                )
                problem?.let { Text(serverProblem(it), Modifier.testTag("friendCodeProblem").semantics { liveRegion = LiveRegionMode.Polite }, color = inks().red, style = Print(15f, 19f, weight = 600)) }
                if (container.website.isNotEmpty()) Column {
                    Text(stringResource(R.string.rules_friends), color = inks().soft, style = Print(13.5f, 17f))
                    RulesLink(modifier = Modifier.offset(x = (-8).dp))
                }
            }
        },
        confirmButton = {
            Word(
                enabled = !busy && code.count { it.isLetterOrDigit() } >= 10,
                onClick = {
                    busy = true
                    container.launch {
                        val result = container.server.addFriend(code)
                        busy = false
                        result.onSuccess { name ->
                            Toast.makeText(context, context.getString(R.string.server_friend_added, name.ifBlank { context.getString(R.string.friends_someone) }), Toast.LENGTH_LONG).show()
                            onDismiss()
                        }.onFailure { problem = (it as? ServerException)?.reason ?: "network" }
                    }
                },
                modifier = Modifier.testTag("friendCodeAdd"),
            ) { Text(stringResource(R.string.server_add_confirm)) }
        },
        dismissButton = { Word(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Asks before the reader gets a new friend code: the one they gave to others stops working. */
@Composable
internal fun NewCodeDialog(onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val context = LocalContext.current
    PaperDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.server_new_code_title)) },
        text = { Text(stringResource(R.string.server_new_code_text)) },
        confirmButton = {
            Word(
                onClick = {
                    onDismiss()
                    container.launch { container.server.newCode()?.let { Toast.makeText(context, context.getString(serverProblemRes(it), it), Toast.LENGTH_LONG).show() } }
                },
                modifier = Modifier.testTag("newCodeConfirm"),
            ) { Text(stringResource(R.string.server_new_code)) }
        },
        dismissButton = { Word(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
        modifier = Modifier.testTag("newCodeDialog"),
    )
}

/** Asks before the account and everything of it on the server is deleted. */
@Composable
fun DeleteAccountDialog(onDismiss: () -> Unit) {
    val container = LocalContainer.current
    val context = LocalContext.current
    PaperDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.account_delete)) },
        text = { Text(stringResource(R.string.account_delete_text)) },
        confirmButton = {
            Word(
                onClick = {
                    onDismiss()
                    container.launch {
                        container.server.deleteAccount()?.let { Toast.makeText(context, context.getString(serverProblemRes(it), it), Toast.LENGTH_LONG).show() }
                    }
                },
                modifier = Modifier.testTag("deleteAccountConfirm"),
            ) { Text(stringResource(R.string.account_delete_confirm)) }
        },
        dismissButton = { Word(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/**
 * An account and a device that both hold books and were never brought in step: there is
 * nothing to go by, so the user says whether the two are put together or which one counts.
 */
@Composable
fun ChooseLibraryDialog(choice: SyncResult.Choose, onDecided: (Keep?) -> Unit) {
    PaperDialog(
        onDismissRequest = { onDecided(null) },
        title = { Text(stringResource(R.string.choose_title)) },
        text = { Text(stringResource(R.string.choose_text, choice.onAccount, choice.onDevice)) },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                // First, because it is the answer that loses nothing.
                Word(onClick = { onDecided(Keep.BOTH) }, modifier = Modifier.testTag("chooseMerge")) { Text(stringResource(R.string.choose_merge)) }
                Word(onClick = { onDecided(Keep.ACCOUNT) }, modifier = Modifier.testTag("chooseAccount")) { Text(stringResource(R.string.choose_account)) }
                Word(onClick = { onDecided(Keep.DEVICE) }, modifier = Modifier.testTag("chooseDevice")) { Text(stringResource(R.string.choose_device)) }
                Word(onClick = { onDecided(null) }, quiet = true) { Text(stringResource(R.string.action_later)) }
            }
        },
        modifier = Modifier.testTag("chooseLibrary"),
    )
}
