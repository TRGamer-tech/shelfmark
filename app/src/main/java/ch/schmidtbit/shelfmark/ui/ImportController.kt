package ch.schmidtbit.shelfmark.ui

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteFullException
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.content.ContextCompat
import ch.schmidtbit.shelfmark.AppContainer
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.importer.CsvImporter
import ch.schmidtbit.shelfmark.data.importer.ImportPlan
import ch.schmidtbit.shelfmark.data.importer.LegacyImporter
import ch.schmidtbit.shelfmark.data.importer.decodeText
import ch.schmidtbit.shelfmark.data.repo.ImportResult
import ch.schmidtbit.shelfmark.data.repo.NoRoom
import ch.schmidtbit.shelfmark.data.repo.OddNames
import ch.schmidtbit.shelfmark.data.repo.RejectReason
import ch.schmidtbit.shelfmark.data.repo.Workbook
import ch.schmidtbit.shelfmark.data.share.BackupPayload
import ch.schmidtbit.shelfmark.data.share.Envelope
import ch.schmidtbit.shelfmark.data.share.ShareCodec
import ch.schmidtbit.shelfmark.data.share.ShareFiles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.EOFException
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.util.zip.ZipException

sealed interface ImportOutcome {
    data class Done(val result: ImportResult) : ImportOutcome
    /**
     * A backup was opened. Restoring replaces the library, so the user is asked first. A [zip] is read again
     * from its beginning then: with all its photos it is too large to be kept until the answer comes.
     */
    class ConfirmRestore(val backup: BackupPayload?, val zip: (() -> InputStream?)?, val bookCount: Int?) : ImportOutcome
    data class Restored(val books: Int) : ImportOutcome
    /** A list of books from another app was opened. Importing adds to the library. */
    class ConfirmImport(val plan: ImportPlan, val newBooks: Int, val known: Int) : ImportOutcome
    data class Imported(val added: Int, val completed: Int) : ImportOutcome
    /** Nothing yet: the file is being worked on, and with many photos that takes its time. [text] says what is done. */
    data class Working(@StringRes val text: Int) : ImportOutcome
    /** Nothing came of it, and everything is as it was. [text] says what was wrong. */
    data class Unreadable(@StringRes val text: Int = R.string.import_unreadable) : ImportOutcome
}

/** How it stands with a backup that was to be saved. */
enum class Saving { RUNNING, DONE, FAILED }

/**
 * Single entry point for every file or text that reaches the app from outside:
 * a friend's library, a backup, or a list of books from another app. There is one of it
 * ([AppContainer.importer]), with the [context] of the app: what it asks and what came of a
 * file is still there when the phone was turned meanwhile.
 */
class ImportController(private val container: AppContainer, private val context: Context) {
    var outcome by mutableStateOf<ImportOutcome?>(null)

    /** How it stands with the backup that was asked for last, or null. */
    var saving by mutableStateOf<Saving?>(null)
        private set

    /**
     * Writes a backup to the place the reader chose: a drive in the cloud, say, or a stick. That takes its time, and the page it was asked for on may be gone by the end of it. So how it ended is said
     * wherever the reader is by then, above all when it broke off: nobody should rely on half a backup.
     */
    fun saveBackup(uri: Uri) {
        if (saving == Saving.RUNNING) return
        saving = Saving.RUNNING
        container.launch {
            val whole = runCatching { container.backup.exportTo { context.contentResolver.openOutputStream(uri) } }.getOrDefault(false)
            saving = if (whole) Saving.DONE else Saving.FAILED
            val said = ContextCompat.getContextForLanguage(context).getString(if (whole) R.string.settings_backup_done else R.string.settings_backup_failed)
            Toast.makeText(context, said, Toast.LENGTH_LONG).show()
        }
    }

    /** The page that says how the last backup ended is left: the next time it has nothing to say about it. */
    fun heardOfBackup() {
        if (saving != Saving.RUNNING) saving = null
    }

    fun open(uri: Uri) = look { context.contentResolver.openInputStream(uri) }

    /** A file of the app's own, such as a library that was put aside when another one took its place. */
    fun open(file: File) = look { file.inputStream() }

    /** Says what the file is that [stream] leads to. It leads there from the beginning every time it is asked. */
    private fun look(stream: () -> InputStream?) {
        outcome = ImportOutcome.Working(R.string.import_opening)
        container.launch {
            try {
                val (text, zip) = withContext(Dispatchers.IO) {
                    openedFrom(stream).buffered().use { file ->
                        // A zip is never read into memory. It holds photos, and nobody knows how many.
                        if (ShareFiles.isZip(file)) null to container.backup.inspect(file) else textOf(ShareFiles.readText(file)) to null
                    }
                }
                val (backup, plan) = zip ?: (null to null)
                when {
                    text != null -> openText(text)
                    backup != null -> outcome = ImportOutcome.ConfirmRestore(null, stream, backup.books.size)
                    plan != null -> outcome = confirmImport(plan)
                    else -> outcome = ImportOutcome.Unreadable(R.string.import_not_shelfmark)
                }
            } catch (e: Throwable) {
                outcome = whatWasWrong(e)
            }
        }
    }

    /** Whoever has the file may say no by giving nothing at all. */
    private fun openedFrom(stream: () -> InputStream?): InputStream = stream() ?: throw FileNotFoundException("The file gives no way in")

    /** A library is UTF-8 by its own rules, so a broken byte costs it one letter. A list can be anything. */
    private fun textOf(bytes: ByteArray): String = when {
        bytes.firstOrNull() == '{'.code.toByte() -> bytes.decodeToString()
        // So the files of Excel began before 2007, when they were no zip yet.
        bytes.take(OLD_WORKBOOK.size) == OLD_WORKBOOK -> throw Workbook()
        else -> decodeText(bytes)
    }

    /**
     * Whatever a file from outside does to the code that reads it ends here, and not with a closed app. Nothing of it was
     * taken over. The reader hears what was wrong, for the next step depends on it: a full phone is no damaged file.
     */
    private fun whatWasWrong(problem: Throwable): ImportOutcome {
        if (problem is CancellationException) throw problem
        runCatching { Log.w("Shelfmark", "A file was not taken over", problem) }
        return ImportOutcome.Unreadable(
            when (problem) {
                is NoRoom, is SQLiteFullException -> R.string.import_no_room
                is ShareFiles.TooLarge, is OutOfMemoryError -> R.string.import_too_large
                is OddNames -> R.string.import_odd_names
                is Workbook -> R.string.import_excel
                // The last of them is a backup that names a book twice, say.
                is ZipException, is EOFException, is SQLiteConstraintException -> R.string.import_damaged
                is SecurityException -> R.string.import_no_access
                else -> R.string.import_unreadable
            },
        )
    }

    /** Returns false when [text] is no Shelfmark data at all, so the caller can treat it as plain text. */
    suspend fun openText(text: String, reportUnknown: Boolean = true): Boolean {
        val envelope = withContext(Dispatchers.Default) { ShareCodec.decode(text) }
        when {
            envelope?.backup != null -> outcome = ImportOutcome.ConfirmRestore(envelope.backup, null, envelope.backup.books.size)
            envelope != null -> outcome = ImportOutcome.Done(container.social.import(envelope))
            else -> {
                val legacy = withContext(Dispatchers.Default) { LegacyImporter.parse(text) }
                // A file that is neither JSON nor a zip may be a list of books from another app.
                val plan = if (legacy == null && reportUnknown) withContext(Dispatchers.Default) { CsvImporter.parse(text) } else null
                when {
                    legacy != null -> outcome = ImportOutcome.ConfirmRestore(legacy, null, legacy.books.size)
                    plan != null -> outcome = confirmImport(plan)
                    reportUnknown -> outcome = ImportOutcome.Done(ImportResult.Rejected(RejectReason.NOT_SHELFMARK))
                    else -> return false
                }
            }
        }
        return true
    }

    fun confirmRestore(pending: ImportOutcome.ConfirmRestore) {
        outcome = ImportOutcome.Working(R.string.restore_running)
        container.launch {
            outcome = try {
                val count = when {
                    pending.zip != null -> withContext(Dispatchers.IO) { openedFrom(pending.zip).use { container.backup.restore(it) } }
                    pending.backup != null -> pending.backup.books.size.also { container.backup.restore(pending.backup) }
                    else -> null
                }
                if (count == null) ImportOutcome.Unreadable() else ImportOutcome.Restored(count)
            } catch (e: Throwable) {
                whatWasWrong(e)
            }
        }
    }

    private suspend fun confirmImport(plan: ImportPlan): ImportOutcome {
        val (new, known) = container.library.previewImport(plan)
        return ImportOutcome.ConfirmImport(plan, new, known)
    }

    fun confirmImport(pending: ImportOutcome.ConfirmImport) {
        outcome = ImportOutcome.Working(R.string.import_running)
        container.launch {
            outcome = try {
                // One sync when all the books are in, not one for every few of them.
                val (added, completed) = container.bulk { container.library.importBooks(pending.plan) }
                ImportOutcome.Imported(added, completed)
            } catch (e: Throwable) {
                whatWasWrong(e)
            }
        }
    }

    /** Writes [envelope] to a file and opens the share sheet so it can be sent with any messenger. */
    fun share(envelope: Envelope, baseName: String, subject: String, message: String) {
        val uri = ShareFiles.write(context, envelope, baseName)
        // Up to Android 12 the app itself speaks the language of the phone, and only its pages the one that was chosen.
        ShareFiles.send(context, uri, subject, message, ContextCompat.getContextForLanguage(context).getString(R.string.share_chooser))
    }
}

private val OLD_WORKBOOK = listOf(0xD0, 0xCF, 0x11, 0xE0).map { it.toByte() }

val LocalImporter = staticCompositionLocalOf<ImportController> { error("ImportController not provided") }
