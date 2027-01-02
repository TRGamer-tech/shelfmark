package ch.schmidtbit.shelfmark.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.SampleBooks
import ch.schmidtbit.shelfmark.data.repo.Settings
import ch.schmidtbit.shelfmark.data.repo.SyncResult
import ch.schmidtbit.shelfmark.data.repo.SyncStatus
import ch.schmidtbit.shelfmark.ui.friends.AccountForm
import ch.schmidtbit.shelfmark.ui.friends.NotFetched
import ch.schmidtbit.shelfmark.ui.paper.Cover
import ch.schmidtbit.shelfmark.ui.paper.DeskPage
import ch.schmidtbit.shelfmark.ui.paper.LeatherButton
import ch.schmidtbit.shelfmark.ui.paper.Paper
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.RuledField
import ch.schmidtbit.shelfmark.ui.paper.Slip
import ch.schmidtbit.shelfmark.ui.paper.SlipColumn
import ch.schmidtbit.shelfmark.ui.paper.SlipSection
import ch.schmidtbit.shelfmark.ui.paper.Tacked
import ch.schmidtbit.shelfmark.ui.paper.TitleSlip
import ch.schmidtbit.shelfmark.ui.paper.TurningPages
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.settings.SpeedChips
import ch.schmidtbit.shelfmark.ui.settings.ThemePicker
import ch.schmidtbit.shelfmark.util.Dates
import kotlinx.coroutines.flow.first

/**
 * Three short pages on first start, on the desk like all others: the account, who you are and how it should look, how
 * to begin. Somebody who signs in to an account that is lived in already has answered the
 * other two long ago, on another device or on the website, and goes straight to the shelf.
 * As long as nobody knows what is on the account, because it could not be reached after the
 * sign-in, every page says so and offers to try it again.
 */
@Composable
fun Onboarding(settings: Settings) {
    val container = LocalContainer.current
    val importer = LocalImporter.current
    var page by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf(settings.profileName) }
    // A build without a server has no accounts to offer.
    val accounts = container.server.available
    // The name of the account arrives with the sign-in. What was typed here already stays.
    LaunchedEffect(settings.profileName) { if (name.isBlank()) name = settings.profileName }

    /** The name that was typed on the second page is kept, whichever way this ends. Where an account brought [one of its own][first], that comes first. */
    suspend fun keepName(first: String = "") {
        if (name.isNotBlank() && first.isBlank()) container.settings.setProfileName(name)
    }
    fun signedIn(result: SyncResult) = container.launch {
        val livedIn = container.library.allBooks().isNotEmpty() || container.settings.current().profileName.isNotBlank()
        when {
            // "Which library counts?" is asked on the main screen.
            livedIn || result is SyncResult.Choose -> {
                keepName(first = container.settings.current().profileName)
                container.settings.setOnboarded()
            }
            // Whose account it is, is known, and not what is on it. The page says so.
            result is SyncResult.Failed -> Unit
            page == 0 -> page = 1
        }
    }
    val status by container.server.status.collectAsStateWithLifecycle()
    // Somebody is signed in, and what is on their account never got here.
    val missing = settings.signedIn && settings.lastSyncAt == 0L
    var fetching by remember { mutableStateOf(false) }
    fun fetch() {
        if (fetching) return
        fetching = true
        container.launch {
            try {
                signedIn(container.syncNow()).join()
            } finally {
                fetching = false
            }
        }
    }
    // Signed in the last time, and the app was closed before the library was there.
    LaunchedEffect(Unit) { if (missing && status == SyncStatus()) fetch() }
    // It may also come later, with a look of its own. Then the questions of these pages were answered long ago.
    if (settings.signedIn && page > 0) LaunchedEffect(Unit) {
        container.library.books.first { it.isNotEmpty() }
        keepName(first = container.settings.current().profileName)
        container.settings.setOnboarded()
    }
    val look = status.copy(running = status.running || fetching || (missing && status.error == null))
    val context = LocalContext.current
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            importer.open(uri)
            container.launch {
                keepName()
                container.settings.setOnboarded()
            }
        }
    }

    // The page with the buttons stands there until all of it is written down, and a second tap in the meantime begins nothing of its own.
    var beginning by remember { mutableStateOf(false) }
    fun finish(withSamples: Boolean) {
        if (beginning) return
        beginning = true
        container.launch {
            try {
                keepName()
                if (withSamples) container.library.addBooks(SampleBooks.create(Dates.today()).map { it to emptyList() })
                container.settings.setOnboarded()
            } catch (e: Exception) {
                beginning = false
                throw e
            }
        }
    }

    // Back goes through these pages as the ribbon does, and leaves the app from the first one only.
    BackHandler(enabled = page > 0) { page-- }

    val title = stringResource(if (page == 2) R.string.onboarding_start else if (page == 1) R.string.friends_card_title else R.string.app_name)
    // On the first page the way on is to sign in, or to say that it should go without.
    val choosing = page == 0 && accounts && !settings.signedIn
    DeskPage(
        title,
        Modifier.testTag("onboarding"),
        back = if (page > 0) ({ page-- }) else null,
        action = if (page < 2 && !choosing && !(page == 0 && settings.signedIn && look.running)) ({ LeatherButton(onClick = { page++ }, modifier = Modifier.testTag("onboardingNext")) { Text(stringResource(R.string.action_next)) } }) else null,
        titled = true,
    ) { padding ->
        // Every page begins at its top.
        key(page) {
            SlipColumn(padding) {
                if (page > 0 && missing && look.error != null) SlipSection(null) { NotFetched(look, ::fetch) }
                when (page) {
                    0 -> Front(settings, accounts, look.takeIf { missing || it.running }, ::fetch, onSignedIn = { signedIn(it) }, onWithout = { page = 1 })
                    1 -> {
                        // The form for a library card: whose it is, and how their library should look.
                        TitleSlip(title, kind = Paper.CARD) {
                            RuledField(
                                value = name,
                                onValueChange = { name = it.take(40) },
                                label = stringResource(R.string.settings_profile_name),
                                supportingText = stringResource(R.string.settings_profile_hint),
                                byHand = true,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag("onboardingName"),
                            )
                        }
                        SlipSection(stringResource(R.string.onboarding_look)) {
                            ThemePicker(settings.theme, settings.customThemes) { key -> container.launch { container.settings.setTheme(key) } }
                        }
                        SlipSection(stringResource(R.string.settings_speed)) {
                            Text(stringResource(R.string.settings_speed_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
                            SpeedChips(settings.minutesPerPage) { container.launch { container.settings.setMinutesPerPage(it) } }
                        }
                    }
                    else -> TitleSlip(title) {
                        LeatherButton(onClick = { finish(withSamples = false) }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp).testTag("startEmpty")) { Text(stringResource(R.string.onboarding_start_empty)) }
                        // They would stand among the books of the account, on every device and for friends to see.
                        if (!settings.signedIn) Word(onClick = { finish(withSamples = true) }, modifier = Modifier.align(Alignment.CenterHorizontally).testTag("startSamples")) { Text(stringResource(R.string.onboarding_start_samples)) }
                        Word(onClick = { openBackup.launchOrSay(context, "*/*") }, modifier = Modifier.align(Alignment.CenterHorizontally).testTag("startImport")) { Text(stringResource(R.string.onboarding_start_import)) }
                        Text(
                            stringResource(R.string.onboarding_import_hint),
                            style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * The first thing anybody sees of the app: its name on a label, as on the front of a book, and the form for the account. Once somebody is signed in, [look] is how far
 * the way to their library has come, or null when it was there and back.
 */
@Composable
private fun ColumnScope.Front(settings: Settings, accounts: Boolean, look: SyncStatus?, onFetch: () -> Unit, onSignedIn: (SyncResult) -> Unit, onWithout: () -> Unit) {
    val inks = inks()
    Slip(Modifier.align(Alignment.CenterHorizontally).padding(top = 16.dp, bottom = 12.dp).widthIn(max = 300.dp).fillMaxWidth(), tilt = -0.8f, tack = Tacked.MIDDLE, padding = PaddingValues(horizontal = 20.dp, vertical = 22.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, tint = inks.cardHead, modifier = Modifier.size(52.dp))
            Text(stringResource(R.string.app_name), Modifier.padding(top = 6.dp).semantics { heading() }, color = inks.green, style = Cover(33f, 41f))
            Text(stringResource(R.string.onboarding_tagline), Modifier.padding(top = 4.dp), color = inks.soft, style = Print(18f, 23f, italic = true).copy(lineBreak = LineBreak.Heading), textAlign = TextAlign.Center)
        }
    }
    if (!accounts) return
    if (settings.signedIn) {
        SlipSection(stringResource(R.string.account_title), kind = Paper.CARD) {
            Text(stringResource(R.string.account_signed_in_as, settings.accountEmail), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("onboardingSignedIn"))
            if (look?.error != null) {
                Spacer(Modifier.height(8.dp))
                NotFetched(look, onFetch)
            } else if (look?.running == true) {
                Row(
                    Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("onboardingFetching"),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    TurningPages(wide = 34.dp)
                    Text(stringResource(R.string.onboarding_fetching), color = inks.soft, style = Print(16f, 21f))
                }
            }
        }
        return
    }
    SlipSection(stringResource(R.string.friends_card_title), kind = Paper.CARD) {
        Text(stringResource(R.string.onboarding_account), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(12.dp))
        AccountForm(onSignedIn = onSignedIn)
    }
    SlipSection(null) {
        Word(onClick = onWithout, modifier = Modifier.offset(x = (-8).dp).testTag("onboardingNoAccount")) { Text(stringResource(R.string.onboarding_no_account)) }
        Text(stringResource(R.string.onboarding_no_account_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
