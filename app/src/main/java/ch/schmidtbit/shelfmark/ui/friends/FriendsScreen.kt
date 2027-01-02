package ch.schmidtbit.shelfmark.ui.friends

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings as SettingsIcon
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.repo.Settings
import ch.schmidtbit.shelfmark.data.share.ShareFiles
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.LocalImporter
import ch.schmidtbit.shelfmark.ui.launchOrSay
import ch.schmidtbit.shelfmark.ui.lists.NameDialog
import ch.schmidtbit.shelfmark.ui.paper.CardLine
import ch.schmidtbit.shelfmark.ui.paper.CardRule
import ch.schmidtbit.shelfmark.ui.paper.DeskPage
import ch.schmidtbit.shelfmark.ui.paper.FollowsList
import ch.schmidtbit.shelfmark.ui.paper.Hand
import ch.schmidtbit.shelfmark.ui.paper.IndexCard
import ch.schmidtbit.shelfmark.ui.paper.LocalIndexCard
import ch.schmidtbit.shelfmark.ui.paper.Paper
import ch.schmidtbit.shelfmark.ui.paper.PencilPlus
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.Slip
import ch.schmidtbit.shelfmark.ui.paper.SlipSection
import ch.schmidtbit.shelfmark.ui.paper.TickLine
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.dotted
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.rememberToday
import kotlinx.coroutines.CancellationException

/** From the status bar to the first card, and between two cards. */
private val ABOVE = 9.dp
private val BETWEEN = 12.dp

/** On a wide screen the cards stay about as large as they are, in the middle. */
internal val CARDS_WIDEST = 432.dp

/** The question that is open on this page. */
private enum class Question { NAME, NAME_TO_ADD, NAME_TO_SHARE, NAME_TO_SHARE_CODE, FRIEND, NEW_CODE }

/**
 * The reader's own library card, a card for each friend, and the loans in their pocket; below that what friends may see. A shelf can
 * also be shown to somebody without an account: it travels as a small file through whatever
 * messenger they already use. Borrowing needs both sides signed in.
 */
@Composable
fun FriendsScreen(onOpenFriend: (String) -> Unit, onLoans: () -> Unit, onSettings: () -> Unit = {}) {
    val container = LocalContainer.current
    val importer = LocalImporter.current
    val context = LocalContext.current
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
    val friends by container.social.friends.collectAsStateWithLifecycle(initialValue = null)
    val loans by container.social.loans.collectAsStateWithLifecycle(initialValue = emptyList())
    val byHand by container.library.anyAway.collectAsStateWithLifecycle(initialValue = false)
    val blocked by container.social.blocked.collectAsStateWithLifecycle(initialValue = emptyList())
    val status by container.server.status.collectAsStateWithLifecycle()
    var asking by rememberSaveable { mutableStateOf<Question?>(null) }
    // The card for the server only shows where there is a server to talk to.
    val hasServer = container.server.available
    val current = settings

    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) importer.open(uri) }

    fun shareLibrary() {
        val shared = current ?: return
        container.launch {
            try {
                val envelope = container.social.exportLibrary(shared.shareStatus, shared.shareRatings)
                val name = container.settings.current().profileName
                importer.share(
                    envelope,
                    baseName = context.getString(R.string.share_library_file, name),
                    subject = context.getString(R.string.share_library_subject, name),
                    message = context.getString(R.string.share_library_message, name),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // On a phone without any room left there is nowhere to write the file.
                Toast.makeText(context, R.string.error_not_saved, Toast.LENGTH_LONG).show()
            }
        }
    }
    fun sendCode(name: String) {
        if (current == null) return
        ShareFiles.sendText(context, context.getString(R.string.server_code_message, name, displayCode(current.friendCode)), context.getString(R.string.share_chooser))
    }
    // Friends see a name, so there has to be one before the first friend, and before a shelf or a code goes out.
    val profile = current?.profileName.orEmpty()
    val named = profile.isNotBlank()
    val addFriend = { asking = if (named) Question.FRIEND else Question.NAME_TO_ADD }
    val shareFile = { if (named) shareLibrary() else asking = Question.NAME_TO_SHARE }
    val shareCode = { if (named) sendCode(profile) else asking = Question.NAME_TO_SHARE_CODE }
    val today = rememberToday(container::calendarDay).toEpochDay()

    DeskPage(stringResource(R.string.tab_friends)) { covered ->
        if (current == null) return@DeskPage
        val list = rememberLazyListState()
        FollowsList(list)
        LazyColumn(
            Modifier.fillMaxSize().testTag("friends"), list,
            contentPadding = PaddingValues(top = covered.calculateTopPadding() + ABOVE, bottom = covered.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(BETWEEN), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Always the first item, even when empty: an item that appears above the top
            // later would stay out of sight, because the list holds on to what it shows.
            item(key = "online") {
                Column(Modifier.widthIn(max = CARDS_WIDEST), verticalArrangement = Arrangement.spacedBy(BETWEEN)) {
                    // Only whoever runs the server ever sees this.
                    if (current.reports > 0) ReportsWaiting(current.reports)
                    if (hasServer && current.signedIn) {
                        OwnCard(current, onShare = shareCode, onNewCode = { asking = Question.NEW_CODE }, Modifier.padding(horizontal = 16.dp))
                        status.error?.let { ServerProblemSlip(it) }
                    } else if (hasServer) AccountCard(Modifier.padding(horizontal = 14.dp))
                }
            }
            if (hasServer && current.signedIn) item(key = "addFriend") { BlankCard(stringResource(R.string.server_add_friend), Modifier.widthIn(max = CARDS_WIDEST).padding(start = 18.dp, end = 20.dp, top = 1.dp).testTag("addFriend"), addFriend) }

            if (friends?.isEmpty() == true) item(key = "noFriends") {
                Slip(Modifier.widthIn(max = CARDS_WIDEST).padding(horizontal = 18.dp).fillMaxWidth(), padding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)) {
                    // Who has an account finds friends by the code above. For everybody else a shelf comes as a file.
                    Text(stringResource(if (hasServer && current.signedIn) R.string.friends_empty_online else R.string.friends_empty), color = inks().ink, style = Print(16f, 21f))
                }
            }
            // An id comes out of a file as it is. By itself it could be one of the words the other items go by, and two of the same close the app.
            itemsIndexed(friends.orEmpty(), key = { _, it -> "friend_" + it.friend.id }) { i, friend ->
                Box {
                    // What the cards are is plain to see. Whoever goes from heading to heading by ear is told.
                    val title = stringResource(R.string.friends_libraries)
                    if (i == 0) Spacer(Modifier.size(1.dp).semantics { heading(); text = AnnotatedString(title) })
                    FriendCard(friend, Modifier.widthIn(max = CARDS_WIDEST)) { onOpenFriend(friend.friend.id) }
                }
            }

            item(key = "allLoans") {
                LoanPocket(
                    dueSlip(loans, today), byHand = byHand,
                    onOpen = onLoans, Modifier.widthIn(max = CARDS_WIDEST).padding(start = 18.dp, end = 18.dp, top = 9.dp),
                )
            }

            item(key = "share") { SeenByFriends(current, Modifier.widthIn(max = CARDS_WIDEST), onName = { asking = Question.NAME }, onShareFile = shareFile) }
            // News from friends comes as notifications. Where it cannot, that is said here.
            item(key = "notifications") { NotificationsCard(Modifier.widthIn(max = CARDS_WIDEST)) }
            if (blocked.isNotEmpty()) item(key = "blocked") { BlockedPeople(blocked, Modifier.widthIn(max = CARDS_WIDEST)) }
            if (container.website.isNotEmpty()) item(key = "rules") {
                SlipSection(stringResource(R.string.rules_title), Modifier.widthIn(max = CARDS_WIDEST)) {
                    Text(stringResource(R.string.rules_friends), color = inks().ink, style = Print(16f, 21f))
                    RulesLink(modifier = Modifier.offset(x = (-8).dp))
                }
            }
        }
    }

    IndexCard {
        val index = LocalIndexCard.current
        val online = hasServer && current?.signedIn == true
        if (online) {
            CardLine(Icons.Rounded.PersonAdd, stringResource(R.string.server_add_friend), { index.push(); addFriend() }, Modifier.testTag("cardAddFriend"))
            CardLine(Icons.Rounded.Share, stringResource(R.string.server_share_code), { index.push(); shareCode() }, Modifier.testTag("cardShareCode"), hint = stringResource(R.string.server_code_hint), enabled = current.friendCode.isNotBlank())
        }
        CardLine(Icons.AutoMirrored.Rounded.MenuBook, stringResource(R.string.loans_title), { index.push(); onLoans() }, Modifier.testTag("cardLoans"))
        CardLine(Icons.Rounded.FileOpen, stringResource(R.string.friends_open_file), { index.push(); openFile.launchOrSay(context, "*/*") }, Modifier.testTag("openFile"))
        if (online) CardLine(
            Icons.Rounded.Refresh, stringResource(R.string.server_sync_now), { container.launch { container.refreshFriends(force = true) } }, Modifier.testTag("syncNow"),
            hint = listOf(syncState(status.running, current.lastSyncAt), stringResource(R.string.account_signed_in_as, current.accountEmail)).joinToString("\n"), enabled = !status.running,
        )
        CardRule()
        CardLine(Icons.Rounded.SettingsIcon, stringResource(R.string.settings_title), { index.push(); onSettings() }, Modifier.testTag("cardSettings"))
    }

    when (asking) {
        Question.NAME, Question.NAME_TO_ADD, Question.NAME_TO_SHARE, Question.NAME_TO_SHARE_CODE -> NameDialog(stringResource(R.string.friends_name_title), profile, { asking = null }) { name ->
            val then = asking
            asking = if (then == Question.NAME_TO_ADD) Question.FRIEND else null
            container.launch {
                container.settings.setProfileName(name)
                if (then == Question.NAME_TO_SHARE) shareLibrary()
                if (then == Question.NAME_TO_SHARE_CODE) sendCode(name)
            }
        }
        Question.FRIEND -> AddFriendDialog(onDismiss = { asking = null })
        Question.NEW_CODE -> NewCodeDialog(onDismiss = { asking = null })
        null -> Unit
    }
}

/** What friends may see of the reader's library, under which name, and the way to show it to somebody without an account. */
@Composable
private fun SeenByFriends(settings: Settings, modifier: Modifier, onName: () -> Unit, onShareFile: () -> Unit) {
    val container = LocalContainer.current
    SlipSection(stringResource(R.string.friends_share_title), modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                settings.profileName.ifBlank { stringResource(R.string.friends_no_name) }, Modifier.weight(1f).testTag("profileName"),
                color = inks().hand, style = Hand(24f, 28f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Word(onName, Modifier.testTag("editName")) { Text(stringResource(R.string.friends_change_name)) }
        }
        TickLine(stringResource(R.string.friends_share_status), stringResource(R.string.friends_share_status_hint), settings.shareStatus, "shareStatus") {
            container.launch { container.settings.setShareOptions(it, settings.shareRatings) }
        }
        TickLine(stringResource(R.string.friends_share_ratings), stringResource(R.string.friends_share_ratings_hint), settings.shareRatings, "shareRatings") {
            container.launch { container.settings.setShareOptions(settings.shareStatus, it) }
        }
        // Once connected to the server, the file is the way for friends who are not.
        Text(
            stringResource(if (settings.signedIn) R.string.friends_share_explain_online else R.string.friends_share_explain),
            Modifier.padding(top = 10.dp), color = inks().soft, style = Print(13.5f, 17f),
        )
        Box(Modifier.align(Alignment.End)) { Word(onShareFile, Modifier.testTag("shareLibrary")) { Text(stringResource(R.string.friends_share_button)) } }
    }
}

/** A blank card with a red pencil plus: whoever is to be added is written on its dotted line. */
@Composable
private fun BlankCard(text: String, modifier: Modifier, onClick: () -> Unit) {
    Slip(
        modifier.fillMaxWidth().clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick), Paper.CARD, tilt = -0.25f,
        padding = PaddingValues(start = 14.dp, end = 18.dp, top = 10.dp, bottom = 10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            PencilPlus()
            Text(text, Modifier.weight(1f).dotted(), color = inks().hand, style = Hand(24f, 26f))
        }
    }
}
