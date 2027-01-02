@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package ch.schmidtbit.shelfmark.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalFlorist
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.schmidtbit.shelfmark.BuildConfig
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.repo.BackupManager
import ch.schmidtbit.shelfmark.data.repo.CustomTheme
import ch.schmidtbit.shelfmark.data.repo.Settings
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.LocalImporter
import ch.schmidtbit.shelfmark.ui.Saving
import ch.schmidtbit.shelfmark.ui.WebsitePage
import ch.schmidtbit.shelfmark.ui.add.AgeQuestion
import ch.schmidtbit.shelfmark.ui.components.SectionCard
import ch.schmidtbit.shelfmark.ui.components.SpineStyle
import ch.schmidtbit.shelfmark.ui.components.rememberSpineReliefs
import ch.schmidtbit.shelfmark.ui.friends.AccountForm
import ch.schmidtbit.shelfmark.ui.friends.DeleteAccountDialog
import ch.schmidtbit.shelfmark.ui.friends.RulesLink
import ch.schmidtbit.shelfmark.ui.kept
import ch.schmidtbit.shelfmark.ui.launchOrSay
import ch.schmidtbit.shelfmark.ui.openWebsite
import ch.schmidtbit.shelfmark.ui.paper.CardLine
import ch.schmidtbit.shelfmark.ui.paper.Choice
import ch.schmidtbit.shelfmark.ui.paper.Choices
import ch.schmidtbit.shelfmark.ui.paper.DeskPage
import ch.schmidtbit.shelfmark.ui.paper.PageBar
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.RuledField
import ch.schmidtbit.shelfmark.ui.paper.SlipColumn
import ch.schmidtbit.shelfmark.ui.paper.SmallHeading
import ch.schmidtbit.shelfmark.ui.paper.TickLine
import ch.schmidtbit.shelfmark.ui.paper.TitleSlip
import ch.schmidtbit.shelfmark.ui.paper.TurningPages
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.circled
import ch.schmidtbit.shelfmark.ui.paper.fitted
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.theme.ThemePreset
import ch.schmidtbit.shelfmark.ui.theme.ThemePresets
import ch.schmidtbit.shelfmark.ui.theme.presetFor
import ch.schmidtbit.shelfmark.ui.theme.toPreset
import ch.schmidtbit.shelfmark.util.Dates
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Reading speeds on offer, in pages per hour. Stored as minutes per page. */
val SpeedPresets = listOf(20, 30, 40, 50, 65)

@Composable
fun SettingsScreen(onBack: () -> Unit, onDecorate: () -> Unit) {
    val container = LocalContainer.current
    val importer = LocalImporter.current
    val context = LocalContext.current
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = Settings())
    var themeEditorOpen by rememberSaveable { mutableStateOf(false) }
    var editingTheme by rememberSaveable(stateSaver = kept(CustomTheme.serializer())) { mutableStateOf(null) }
    var askingAge by rememberSaveable { mutableStateOf(false) }
    val coverJob by container.coverJob.collectAsStateWithLifecycle()

    val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        // The place the reader picked may be a drive that is gone or an app that gives no way in:
        // "saved" is only said when the backup was written to the end.
        if (uri != null) importer.saveBackup(uri)
    }
    DisposableEffect(Unit) { onDispose { importer.heardOfBackup() } }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) importer.open(uri) }

    val title = stringResource(R.string.settings_title)
    DeskPage(title, back = onBack, titled = true) { padding ->
        SlipColumn(padding) {
            TitleSlip(title) {
                SmallHeading(stringResource(R.string.settings_language), Modifier.padding(top = 6.dp, bottom = 4.dp))
                val current = AppCompatDelegate.getApplicationLocales().toLanguageTags().substringBefore('-')
                Choices {
                    listOf("" to stringResource(R.string.settings_language_system), "de" to "Deutsch", "en" to "English").forEach { (tag, label) ->
                        Choice(
                            selected = current == tag,
                            onClick = { AppCompatDelegate.setApplicationLocales(if (tag.isEmpty()) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag)) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("lang_$tag"),
                        )
                    }
                }
            }
            SectionCard(stringResource(R.string.settings_theme)) {
                ThemePicker(settings.theme, settings.customThemes, onEdit = { editingTheme = it; themeEditorOpen = true }) { key -> container.launch { container.settings.setTheme(key) } }
                FlowRow(Modifier.offset(x = (-8).dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // A theme of one's own can be changed and deleted. A second tap on it does the same, but nobody can see that, and a screen reader has no second tap on
                    // what is chosen.
                    settings.customThemes.firstOrNull { it.key == settings.theme }?.let { own ->
                        Word(onClick = { editingTheme = own; themeEditorOpen = true }, modifier = Modifier.testTag("editTheme")) { Text(stringResource(R.string.theme_edit)) }
                    }
                    Word(onClick = { editingTheme = null; themeEditorOpen = true }, modifier = Modifier.testTag("newTheme")) { Text(stringResource(R.string.theme_new)) }
                }
            }
            // Everything else that changes how the shelf looks is chosen at the shelf, with the shelf in view.
            SectionCard(null) {
                CardLine(Icons.Rounded.LocalFlorist, stringResource(R.string.decorate_title), onDecorate, Modifier.testTag("openDecorate"), stringResource(R.string.decorate_hint))
            }
            SectionCard(stringResource(R.string.settings_speed)) {
                Text(stringResource(R.string.settings_speed_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                SpeedChips(settings.minutesPerPage) { container.launch { container.settings.setMinutesPerPage(it) } }
            }
            SectionCard(stringResource(R.string.settings_search)) {
                TickLine(stringResource(R.string.adult_show), stringResource(R.string.adult_hint), settings.adultBooks, "adultBooks") { on ->
                    if (on) askingAge = true else container.launch { container.settings.setAdultBooks(false) }
                }
            }
            SectionCard(stringResource(R.string.settings_profile)) {
                SavedField(settings.profileName, stringResource(R.string.settings_profile_name), stringResource(R.string.settings_profile_hint), "profileName") {
                    container.settings.setProfileName(it)
                }
            }
            AccountSection(settings)
            SectionCard(stringResource(R.string.settings_backup)) {
                Text(
                    stringResource(if (settings.signedIn) R.string.settings_backup_text_account else R.string.settings_backup_text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("backupText"),
                )
                Spacer(Modifier.height(12.dp))
                Word(
                    onClick = { importer.heardOfBackup(); saveBackup.launchOrSay(context, "shelfmark-backup-${LocalDate.now()}.zip") },
                    enabled = importer.saving != Saving.RUNNING, modifier = Modifier.offset(x = (-8).dp).testTag("exportBackup"),
                ) {
                    Text(stringResource(R.string.settings_backup_export))
                }
                when (importer.saving) {
                    Saving.RUNNING -> Row(Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("backupSaving"), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        TurningPages(wide = 34.dp)
                        Text(stringResource(R.string.settings_backup_saving))
                    }
                    Saving.DONE -> Text(stringResource(R.string.settings_backup_done), color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite })
                    Saving.FAILED -> Text(stringResource(R.string.settings_backup_failed), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("backupFailed"))
                    null -> Unit
                }
                Word(onClick = { openBackup.launchOrSay(context, "*/*") }, modifier = Modifier.offset(x = (-8).dp).testTag("importBackup")) {
                    Text(stringResource(R.string.settings_backup_import))
                }
                Text(stringResource(R.string.settings_backup_import_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                // Libraries that the choice between account and device replaced. Looked for again whenever a sync has run.
                val replaced = remember(settings.vaultRevision, settings.lastSyncAt) { container.backup.replaced(container.replacedDir) }
                if (replaced.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.settings_replaced_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    replaced.forEach { file ->
                        val day = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Dates.locale()).format(Date(BackupManager.replacedAt(file)))
                        // When both were put together, two stand here from the same minute: the name says whose each one was.
                        val label = when (BackupManager.replacedOf(file)) {
                            BackupManager.OF_ACCOUNT -> R.string.settings_replaced_item_account
                            BackupManager.OF_DEVICE -> R.string.settings_replaced_item_device
                            else -> R.string.settings_replaced_item
                        }
                        Word(onClick = { importer.open(file) }, modifier = Modifier.offset(x = (-8).dp).testTag("replacedLibrary")) { Text(stringResource(label, day), Modifier.weight(1f, fill = false)) }
                    }
                }
            }
            // What the server kept of the library as it was. Only once this phone and the account are in step.
            if (container.server.available && settings.signedIn && settings.vaultRevision > 0) HistorySection()
            SectionCard(stringResource(R.string.settings_import)) {
                Text(stringResource(R.string.settings_import_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Word(onClick = { openBackup.launchOrSay(context, "*/*") }, modifier = Modifier.offset(x = (-8).dp).testTag("importCsv")) {
                    Text(stringResource(R.string.settings_import_button))
                }
                val progress = coverJob
                Word(onClick = { container.findMissingCovers() }, enabled = progress == null, modifier = Modifier.offset(x = (-8).dp).testTag("findCovers")) {
                    Text(if (progress == null) stringResource(R.string.cover_find_missing) else stringResource(R.string.cover_finding, progress.first, progress.second))
                }
                // How far the search is, as the pages of a book that fill up.
                if (progress != null && progress.second > 0) PageBar(progress.first / progress.second.toFloat())
            }
            ThemeEditorHost(themeEditorOpen, editingTheme) { themeEditorOpen = false }
            if (askingAge) {
                AgeQuestion(
                    onYes = {
                        askingAge = false
                        container.launch { container.settings.setAdultBooks(true) }
                    },
                    onDismiss = { askingAge = false },
                )
            }
            SectionCard(stringResource(R.string.settings_about)) {
                Text("Shelfmark ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.settings_about_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun ThemeEditorHost(open: Boolean, theme: CustomTheme?, onClose: () -> Unit) {
    if (!open) return
    val container = LocalContainer.current
    ThemeEditorDialog(
        existing = theme,
        onDismiss = onClose,
        onSave = { saved ->
            onClose()
            container.launch {
                container.settings.saveCustomTheme(saved)
                container.settings.setTheme(saved.key)
            }
        },
        onDelete = theme?.let { existing -> { onClose(); container.launch { container.settings.deleteCustomTheme(existing.id) } } },
    )
}

/** The account: who is signed in, and the ways out of it. Without a server in the build there is no account to have. */
@Composable
private fun AccountSection(settings: Settings) {
    val container = LocalContainer.current
    if (!container.server.available) return
    var deleting by rememberSaveable { mutableStateOf(false) }
    SectionCard(stringResource(R.string.account_title), Modifier.testTag("accountSection")) {
        if (!settings.signedIn) {
            Text(stringResource(R.string.account_pitch), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            AccountForm()
        } else {
            Text(stringResource(R.string.account_signed_in_as, settings.accountEmail), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.account_everywhere), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(10.dp))
            FlowRow(Modifier.offset(x = (-8).dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Word(onClick = { container.launch { container.server.signOut() } }, modifier = Modifier.testTag("signOut")) { Text(stringResource(R.string.account_sign_out)) }
                Word(onClick = { deleting = true }, modifier = Modifier.testTag("deleteAccount")) { Text(stringResource(R.string.account_delete)) }
            }
            // The same library in a browser, where the build knows the address of the website.
            if (container.website.isNotEmpty()) {
                val context = LocalContext.current
                Word(
                    onClick = { openWebsite(context, container.website, WebsitePage.HOME) },
                    modifier = Modifier.offset(x = (-8).dp).testTag("openWebsite"),
                ) { Text(stringResource(R.string.account_open_website)) }
            }
        }
        // What is stored and who answers for it is written down on the website.
        if (container.website.isNotEmpty()) {
            val context = LocalContext.current
            FlowRow(Modifier.offset(x = (-8).dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Word(onClick = { openWebsite(context, container.website, WebsitePage.PRIVACY) }, modifier = Modifier.testTag("openPrivacy")) { Text(stringResource(R.string.legal_privacy)) }
                RulesLink(R.string.rules_title)
                Word(onClick = { openWebsite(context, container.website, WebsitePage.IMPRINT) }, modifier = Modifier.testTag("openImprint")) { Text(stringResource(R.string.legal_imprint)) }
            }
        }
        Text(stringResource(R.string.settings_server_daily), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
    }
    if (deleting) DeleteAccountDialog(onDismiss = { deleting = false })
}

@Composable
fun SpeedChips(minutesPerPage: Float, onPick: (Float) -> Unit) {
    Choices {
        SpeedPresets.forEach { pagesPerHour ->
            val value = 60f / pagesPerHour
            Choice(
                selected = abs(minutesPerPage - value) < 0.05f,
                onClick = { onPick(value) },
                label = { Text(stringResource(R.string.settings_speed_pph, pagesPerHour)) },
            )
        }
    }
}

/** The themes as samples of bookbinder's cloth: each in the colour of its page, with a seal in its accent colour. */
@Composable
fun ThemePicker(selected: String, custom: List<CustomTheme> = emptyList(), onEdit: ((CustomTheme) -> Unit)? = null, onPick: (String) -> Unit) {
    val cloth = rememberSpineReliefs().getValue(SpineStyle.CLOTH)
    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // What the phone says is both: a light theme by day, a dark one at night.
        val (light, dark) = listOf(false, true).map { presetFor(Settings.THEME_SYSTEM, it) }
        Swatch(light, dark, stringResource(R.string.settings_theme_system), Settings.THEME_SYSTEM, cloth, selected == Settings.THEME_SYSTEM) { onPick(Settings.THEME_SYSTEM) }
        ThemePresets.forEach { preset -> Swatch(preset, null, preset.name, preset.key, cloth, selected == preset.key) { onPick(preset.key) } }
        // Tapping a theme of one's own selects it, tapping it again opens it for changes.
        custom.forEach { theme ->
            Swatch(theme.toPreset(), null, theme.name, theme.key, cloth, selected == theme.key) { if (selected == theme.key && onEdit != null) onEdit(theme) else onPick(theme.key) }
        }
    }
}

/** A sample of cloth cut with pinking shears: its edges are all small teeth. */
private val Pinked = GenericShape { size, _ ->
    val tooth = size.height / 16f
    val across = (size.width / tooth / 2f).roundToInt().coerceAtLeast(1)
    val down = (size.height / tooth / 2f).roundToInt().coerceAtLeast(1)
    val w = size.width / across
    val h = size.height / down
    moveTo(0f, 0f)
    for (i in 0 until across) { lineTo((i + 0.5f) * w, tooth * 0.7f); lineTo((i + 1f) * w, 0f) }
    for (i in 0 until down) { lineTo(size.width - tooth * 0.7f, (i + 0.5f) * h); lineTo(size.width, (i + 1f) * h) }
    for (i in across downTo 1) { lineTo((i - 0.5f) * w, size.height - tooth * 0.7f); lineTo((i - 1f) * w, size.height) }
    for (i in down downTo 1) { lineTo(tooth * 0.7f, (i - 0.5f) * h); lineTo(0f, (i - 1f) * h) }
    close()
}

/** One sample. With [other] it is sewn together from two of them, corner to corner. */
@Composable
private fun Swatch(preset: ThemePreset, other: ThemePreset?, name: String, key: String, cloth: Brush, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.width(88.dp).selectable(selected, interactionSource = null, indication = null, role = Role.RadioButton, onClick = onClick).testTag("theme_$key"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(
            Modifier.fillMaxWidth().height(46.dp).shadow(1.5.dp, Pinked).clip(Pinked).drawBehind {
                drawRect(preset.background)
                if (other != null) drawPath(Path().apply { moveTo(size.width, 0f); lineTo(size.width, size.height); lineTo(0f, size.height); close() }, other.background)
                drawRect(cloth, blendMode = BlendMode.Multiply)
                val seal = 9.dp.toPx()
                if (other == null) drawCircle(preset.accent, seal)
                else {
                    drawCircle(preset.accent, seal, Offset(size.width * 0.3f, size.height * 0.36f))
                    drawCircle(other.accent, seal, Offset(size.width * 0.7f, size.height * 0.64f))
                }
            },
        )
        Text(
            name, Modifier.padding(top = 5.dp).circled(selected, high = 25.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)).fitted(0.55f),
            color = inks().ink, style = Print(15.5f, 21f), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A single-line text field that stores its value shortly after typing stops, and when the page is left before that. */
@Composable
private fun SavedField(value: String, label: String, hint: String, tag: String, onSave: suspend (String) -> Unit) {
    val container = LocalContainer.current
    var text by remember { mutableStateOf(value) }
    var touched by remember { mutableStateOf(false) }
    val latest by rememberUpdatedState(text)
    val stored by rememberUpdatedState(value)
    val typed by rememberUpdatedState(touched)
    // What is stored arrives a moment after the screen opens, and again when it changes, on another device too. Once it is
    // what was typed, the field holds on to nothing any more.
    LaunchedEffect(value, text) {
        if (text.trim() == value.trim()) touched = false else if (!touched) text = value
    }
    LaunchedEffect(text) {
        if (touched && text != value) {
            delay(500)
            // By the app, which stays open when the phone has no room for it, and says so.
            container.launch { onSave(text) }
        }
    }
    // Whoever types and leaves within that half second has typed all the same.
    DisposableEffect(Unit) {
        onDispose { if (typed && latest != stored) container.launch { onSave(latest) } }
    }
    RuledField(
        value = text,
        onValueChange = { touched = true; text = it },
        label = label,
        supportingText = hint,
        byHand = true,
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag(tag),
    )
}
