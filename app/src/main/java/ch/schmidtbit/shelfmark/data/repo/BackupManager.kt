package ch.schmidtbit.shelfmark.data.repo

import androidx.room.withTransaction
import ch.schmidtbit.shelfmark.data.db.AppDatabase
import ch.schmidtbit.shelfmark.data.importer.CsvImporter
import ch.schmidtbit.shelfmark.data.importer.ImportPlan
import ch.schmidtbit.shelfmark.data.importer.LegacyImporter
import ch.schmidtbit.shelfmark.data.importer.decodeText
import ch.schmidtbit.shelfmark.data.share.BackupPayload
import ch.schmidtbit.shelfmark.data.share.Envelope
import ch.schmidtbit.shelfmark.data.share.ShareCodec
import ch.schmidtbit.shelfmark.data.share.ShareFiles
import ch.schmidtbit.shelfmark.data.share.VaultPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** A workbook of Excel. It can be read once it is saved as CSV. */
class Workbook : IOException("A workbook of Excel")

/** A zip with a name in it that leads out of the folder it is unpacked to. Shelfmark writes no such file, so nothing in it is trusted. */
class OddNames : IOException("A name in the zip leads out of its folder")

/**
 * Full backup of the user's own library as a zip: one JSON file with all books,
 * lists and quotes, plus the cover photos the user took.
 */
open class BackupManager(private val db: AppDatabase, private val covers: CoverStore) {

    /** A [library] as somebody saw it, when it had changed so many times ([at], null where nobody counts). */
    class Seen(val library: BackupPayload, val at: Long?)

    /**
     * The whole library as one document, in a fixed order, so that the same library
     * always gives the same document. [prefs] are the settings that belong to the person.
     */
    suspend fun snapshot(prefs: VaultPrefs? = null, at: Long = System.currentTimeMillis()): BackupPayload = BackupPayload(
        exportedAt = at,
        books = db.books().all().sortedBy { it.id },
        shelves = db.shelves().all().sortedBy { it.id },
        links = db.shelves().allLinks().sortedWith(compareBy({ it.bookId }, { it.shelfId })),
        quotes = db.quotes().all().sortedBy { it.id },
        sessions = db.sessions().all().sortedBy { it.id },
        notes = db.notes().all().sortedBy { it.id },
        goals = db.goals().all().sortedBy { it.id },
        purchases = db.purchases().all().sortedBy { it.id },
        ornaments = db.ornaments().all().sortedBy { it.id },
        prefs = prefs,
    )

    /** The library as it is now, and how often it had changed by then. The count is read first: what changes while the tables are read makes it a newer one. */
    open suspend fun look(prefs: VaultPrefs? = null): Seen {
        val at = db.changes().library()
        return Seen(snapshot(prefs, at = 0), at)
    }

    /**
     * Writes a backup: the library as it is now, or [library] when one is given, with the
     * cover photos of its books that are on this phone.
     */
    suspend fun export(out: OutputStream, library: BackupPayload? = null) = withContext(Dispatchers.IO) {
        val payload = library ?: snapshot()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(JSON_NAME))
            zip.write(ShareCodec.encode(Envelope(type = Envelope.TYPE_BACKUP, backup = payload)).toByteArray())
            zip.closeEntry()
            // A photo does not get smaller a second time. Trying takes longer than all the rest.
            zip.setLevel(Deflater.NO_COMPRESSION)
            payload.books.map { it.coverPath }.filter { it.isNotBlank() }.distinct().forEach { name ->
                val file = covers.file(name)
                if (file.exists()) {
                    zip.putNextEntry(ZipEntry(COVER_PREFIX + name))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
    }

    /**
     * Replaces the current library with the backup. Returns the number of restored books, or
     * null if the stream is not a Shelfmark backup. A backup holds every photo and can be larger
     * than the memory of the phone, so each goes straight to a file, and becomes a cover when
     * the whole zip was read. What is wrong with the zip, or that the phone has no room
     * for it ([NoRoom]), is thrown. As long as this does not return a number, the library and
     * the covers are what they were.
     */
    suspend fun restore(input: InputStream): Int? = withContext(Dispatchers.IO) {
        val photos = HashMap<String, File>()
        try {
            var backup: BackupPayload? = null
            var shown: Set<String>? = null
            ZipInputStream(input.buffered(BUFFER)).use { zip ->
                while (true) {
                    val name = zip.nextName() ?: break
                    val photo = name.removePrefix(COVER_PREFIX)
                    when {
                        // The desktop app's export zip uses the same file name for its own format.
                        backup == null && name.substringAfterLast('/') == JSON_NAME -> {
                            backup = parseBackup(ShareFiles.readText(zip, MAX_TEXT).decodeToString())
                            shown = backup?.books?.mapTo(HashSet()) { it.coverPath }
                        }
                        // Only photos that a book shows. Whoever packed the zip anew may have put them before the books.
                        name.startsWith(COVER_PREFIX) && CoverStore.isPlain(photo) && shown?.contains(photo) != false ->
                            photos.put(photo, covers.take(zip))?.delete()
                    }
                }
            }
            val library = backup ?: return@withContext null
            takeOver(library, photos.filterKeys { it in shown.orEmpty() })
            library.books.size
        } finally {
            // A photo that became a cover is not here under its first name any more.
            photos.values.forEach { it.delete() }
        }
    }

    /** Puts [library] in the place of the one that is here, together with its [photos]: those are written already, and only lack their names. */
    private suspend fun takeOver(library: BackupPayload, photos: Map<String, File>) {
        val (here, new) = photos.toList().partition { (name, _) -> covers.file(name).exists() }
        try {
            // The photos go first: the shelf looks for one when its book arrives, and not again later.
            new.forEach { (name, photo) -> covers.keep(photo, name) }
            restore(library)
        } catch (e: Throwable) {
            new.forEach { (name, _) -> covers.delete(name) }
            throw e
        }
        // A photo of the same name belonged to the library that was here, so it was left alone as long as that could stay.
        here.forEach { (name, photo) -> if (photo.length() != covers.file(name).length()) runCatching { covers.keep(photo, name) } }
    }

    /**
     * The name of the next thing in the zip, or null after the last one. Throws [OddNames] for one
     * that leads out of the folder. From Android 14 on the system itself refuses to go on there, and only its words say why.
     */
    private fun ZipInputStream.nextName(): String? {
        val name = try {
            nextEntry?.name ?: return null
        } catch (e: ZipException) {
            throw if (e.message.orEmpty().startsWith("Invalid zip entry path")) OddNames() else e
        }
        if (name.startsWith('/') || name.startsWith('\\') || name.split('/', '\\').any { it == ".." }) throw OddNames()
        return name
    }

    /**
     * Saves a backup to wherever [open] leads: a file the reader chose, on the phone, on a
     * drive in the cloud, on a stick. False when nothing usable was written, because the
     * place gave no way in or broke off on the way. A place like that is not the app's to
     * trust, so whatever it throws ends here.
     */
    suspend fun exportTo(open: () -> OutputStream?): Boolean = withContext(Dispatchers.IO) {
        try {
            val out = open() ?: return@withContext false
            out.use { export(it) }
            true
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Puts [library] aside in [dir] before it is replaced as a whole, as a backup file that
     * the backup import reads. Only the newest [KEPT] are kept. Returns the file, or null
     * when it could not be written. Then nothing of it is left, and those that were put aside
     * before are all still there. What null means for the library that was to go is for the caller to say.
     */
    suspend fun keepReplaced(library: BackupPayload, dir: File, at: Long = System.currentTimeMillis(), whose: String = ""): File? = withContext(Dispatchers.IO) {
        runCatching {
            dir.mkdirs()
            // Two libraries can be put aside in the same moment, the account's and the device's. The name tells them apart.
            val file = File(dir, REPLACED_PREFIX + at + (if (whose.isEmpty()) "" else "-$whose") + ".zip")
            // It gets that name when it is complete. Half a backup is none, and must not push a good one out.
            val unfinished = File(dir, file.name + UNFINISHED)
            // One that is still there is from an app that was closed in the middle of it.
            dir.listFiles { other -> other.name.endsWith(UNFINISHED) }?.forEach { it.delete() }
            try {
                unfinished.outputStream().use { export(it, library.copy(exportedAt = at)) }
                Files.move(unfinished.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } finally {
                unfinished.delete()
            }
            replaced(dir).drop(KEPT).forEach { it.delete() }
            file
        }.getOrNull()
    }

    /** The libraries that were put aside in [dir], the newest first. */
    fun replaced(dir: File): List<File> =
        dir.listFiles { file -> file.name.startsWith(REPLACED_PREFIX) && file.name.endsWith(".zip") }.orEmpty().sortedByDescending { it.name }

    /**
     * Replaces the library with [backup]. With [onlyIf] given, only while the library is
     * still what it was when that was seen, looked at and written in one
     * transaction: what the reader changed in the meantime is not run over. [together] is
     * what has to change along with the library (the settings, which live elsewhere): when
     * it says no, the library stays as it was. Returns the library as it stands afterwards,
     * or null when nothing was written.
     */
    suspend fun restore(backup: BackupPayload, onlyIf: Seen? = null, together: suspend () -> Boolean = { true }): BackupPayload? = try {
        replace(backup, onlyIf, together)
    } catch (e: NotWritten) {
        null
    }

    /** Leaves the transaction without keeping what it wrote. */
    private class NotWritten : Exception()

    /** What has to be written so that the rows that are there [now] become the [wanted] ones. Rows that are the same are left alone. */
    private class Difference<T, K>(now: List<T>, wanted: List<T>, key: (T) -> K) {
        private val before = now.associateBy(key)
        private val after = wanted.mapTo(HashSet(wanted.size * 2), key)
        val new = wanted.filter { key(it) !in before }
        val changed = wanted.filter { row -> before[key(row)].let { it != null && it != row } }
        val gone = now.filter { key(it) !in after }
        val nothing: Boolean get() = new.isEmpty() && changed.isEmpty() && gone.isEmpty()
    }

    /**
     * Writes only what differs. A star given on another device is one row here, and not the whole library once more: that took
     * a second, and every page of the app was told that everything had changed.
     */
    private suspend fun replace(backup: BackupPayload, onlyIf: Seen?, together: suspend () -> Boolean): BackupPayload =
        db.withTransaction {
            // As long as nobody has written since, the library is the one that was seen. Only a count that is the same says so.
            val here = onlyIf?.takeIf { it.at != null && it.at == db.changes().library() }?.library ?: snapshot(at = 0)
            if (onlyIf != null && !sameLibrary(here, onlyIf.library)) throw NotWritten()

            val bookIds = backup.books.mapTo(HashSet()) { it.id }
            val shelfIds = backup.shelves.mapTo(HashSet()) { it.id }
            val books = Difference(here.books, backup.books) { it.id }
            val shelves = Difference(here.shelves, backup.shelves) { it.id }
            val links = Difference(here.links, backup.links.filter { it.bookId in bookIds && it.shelfId in shelfIds }) { it.bookId to it.shelfId }
            val quotes = Difference(here.quotes, backup.quotes.filter { it.bookId in bookIds }) { it.id }
            val sessions = Difference(here.sessions, backup.sessions.filter { it.bookId in bookIds }) { it.id }
            val notes = Difference(here.notes, backup.notes.filter { it.bookId in bookIds }) { it.id }
            val goals = Difference(here.goals, backup.goals) { it.id }
            val purchases = Difference(here.purchases, backup.purchases.filter { it.bookId in bookIds }) { it.id }
            // Ornaments on a custom list only make sense if that list came along.
            val ornaments = Difference(here.ornaments, backup.ornaments.filter { o -> !o.shelfKey.startsWith("list_") || o.shelfKey.removePrefix("list_").toLongOrNull() in shelfIds }) { it.id }

            // First what others stand on, then those, and what goes last: with a book its quotes, sessions, notes and places on lists
            // would go as well, and one of those may belong to another book by now.
            if (!shelves.nothing) db.shelves().run { insertAll(shelves.new); updateAll(shelves.changed) }
            if (!books.nothing) db.books().run { insertAll(books.new); updateAll(books.changed) }
            if (!links.nothing) db.shelves().run { unlinkAll(links.gone); linkAll(links.new); updateLinks(links.changed) }
            if (!quotes.nothing) db.quotes().run { deleteAll(quotes.gone); insertAll(quotes.new); updateAll(quotes.changed) }
            if (!sessions.nothing) db.sessions().run { deleteAll(sessions.gone); insertAll(sessions.new); updateAll(sessions.changed) }
            if (!notes.nothing) db.notes().run { deleteAll(notes.gone); insertAll(notes.new); updateAll(notes.changed) }
            if (!goals.nothing) db.goals().run { deleteAll(goals.gone); insertAll(goals.new); updateAll(goals.changed) }
            if (!purchases.nothing) db.purchases().run { deleteAll(purchases.gone); insertAll(purchases.new); updateAll(purchases.changed) }
            if (!ornaments.nothing) db.ornaments().run { deleteAll(ornaments.gone); insertAll(ornaments.new); updateAll(ornaments.changed) }
            if (books.gone.isNotEmpty()) db.books().deleteAll(books.gone)
            if (shelves.gone.isNotEmpty()) db.shelves().deleteAll(shelves.gone)

            if (!together()) throw NotWritten()
            // What was written is read again, as the database has it. The tables nobody touched are known.
            here.copy(
                exportedAt = 0,
                books = if (books.nothing) here.books else db.books().all().sortedBy { it.id },
                shelves = if (shelves.nothing) here.shelves else db.shelves().all().sortedBy { it.id },
                links = if (links.nothing) here.links else db.shelves().allLinks().sortedWith(compareBy({ it.bookId }, { it.shelfId })),
                quotes = if (quotes.nothing) here.quotes else db.quotes().all().sortedBy { it.id },
                sessions = if (sessions.nothing) here.sessions else db.sessions().all().sortedBy { it.id },
                notes = if (notes.nothing) here.notes else db.notes().all().sortedBy { it.id },
                goals = if (goals.nothing) here.goals else db.goals().all().sortedBy { it.id },
                purchases = if (purchases.nothing) here.purchases else db.purchases().all().sortedBy { it.id },
                ornaments = if (ornaments.nothing) here.ornaments else db.ornaments().all().sortedBy { it.id },
                prefs = null,
            )
        }

    /** Whether two snapshots hold the same books, lists, quotes and so on. When they were taken and the settings do not count. */
    private fun sameLibrary(a: BackupPayload, b: BackupPayload): Boolean = a.copy(exportedAt = 0, prefs = null) == b.copy(exportedAt = 0, prefs = null)

    /**
     * Looks into a zip without changing anything. Returns the backup it holds, or failing
     * that the first table of books found among its CSV files, or null for neither. Once the
     * library is found nothing else is looked at: what follows are the photos, and those can be many.
     * Throws what is wrong with a zip in which nothing was found before that.
     */
    suspend fun inspect(input: InputStream): Pair<BackupPayload?, ImportPlan?> = withContext(Dispatchers.IO) {
        val plans = ArrayList<Pair<String, ImportPlan>>()
        try {
            ZipInputStream(input.buffered(BUFFER)).use { zip ->
                while (true) {
                    val path = zip.nextName() ?: break
                    val name = path.substringAfterLast('/')
                    when {
                        // Excel packs what it saves as a zip too.
                        path.startsWith("xl/workbook.") -> throw Workbook()
                        name == JSON_NAME -> parseBackup(ShareFiles.readText(zip, MAX_TEXT).decodeToString())?.let { return@withContext it to null }
                        name.endsWith(".csv", ignoreCase = true) -> CsvImporter.parse(decodeText(ShareFiles.readText(zip)))?.let { plans += name.lowercase() to it }
                    }
                }
            }
        } catch (e: IOException) {
            if (plans.isEmpty()) throw e
        }
        // An export often holds several tables (books, sessions, quotes). The one with the
        // books is the file named after them, or else simply the longest list.
        val plan = plans.firstOrNull { (name, _) -> name.startsWith("book") || name.startsWith("librar") || name.startsWith("buch") || name.startsWith("bücher") }?.second
            ?: plans.maxByOrNull { it.second.books.size }?.second
        null to plan
    }

    /** Accepts this app's backup and the desktop Shelfmark's library file. */
    fun parseBackup(text: String): BackupPayload? = ShareCodec.decode(text)?.backup ?: LegacyImporter.parse(text)

    companion object {
        /** When the library in [file] was put aside: its name says so, and failing that the file itself. */
        fun replacedAt(file: File): Long = file.name.removePrefix(REPLACED_PREFIX).removeSuffix(".zip").substringBefore('-').toLongOrNull() ?: file.lastModified()

        /** Whose library [file] holds: [OF_ACCOUNT], [OF_DEVICE], or empty when its name does not say. */
        fun replacedOf(file: File): String = file.name.removePrefix(REPLACED_PREFIX).removeSuffix(".zip").substringAfter('-', "")

        const val OF_ACCOUNT = "account"
        const val OF_DEVICE = "device"

        const val JSON_NAME = "shelfmark-backup.json"
        const val COVER_PREFIX = "covers/"

        /** What the library in a zip may hold. It is more than for a file by itself: what this app has written it has to read. */
        private const val MAX_TEXT = 64 * 1024 * 1024
        private const val BUFFER = 64 * 1024
        private const val UNFINISHED = ".part"

        /** How the files of libraries that were replaced as a whole begin. The moment follows, so that names sort by age. */
        const val REPLACED_PREFIX = "shelfmark-replaced-"

        /** How many replaced libraries are kept. */
        const val KEPT = 3
    }
}
