package ch.schmidtbit.shelfmark

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.hasText
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import ch.schmidtbit.shelfmark.data.db.AppDatabase
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.share.BackupPayload
import ch.schmidtbit.shelfmark.data.share.Envelope
import ch.schmidtbit.shelfmark.data.share.ShareCodec
import ch.schmidtbit.shelfmark.ui.ImportOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

/** What comes of a file that reaches the app from outside, all the way the reader takes: opened, asked about, taken over or not. */
@RunWith(RobolectricTestRunner::class)
class FilesFromOutsideTest {
    @get:Rule val folder = TemporaryFolder()
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val made = ArrayList<AppContainer>()

    @After fun tearDown() {
        made.forEach { it.scope.cancel(); it.database.close() }
        scope.cancel()
    }

    /** A phone with nothing on it. They all keep their photos in one place, so a test that goes on with another phone empties that. */
    private fun phone() = AppContainer(
        context = context,
        database = AppDatabase.inMemory(context),
        settingsStore = PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "phone${made.size}.preferences_pb") },
        serverConfig = null,
    ).also { made += it }

    /** What the app says to what it is given. It works on the main thread, and a test has to turn that by hand. */
    private fun AppContainer.says(ask: () -> Unit): ImportOutcome {
        importer.outcome = null
        ask()
        val giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(60)
        while (importer.outcome.let { it == null || it is ImportOutcome.Working }) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(1)
            check(System.nanoTime() < giveUp) { "Nothing was said." }
        }
        return importer.outcome!!
    }

    private fun AppContainer.opens(file: File) = says { importer.open(Uri.fromFile(file)) }

    /** Everything that must not change when nothing is taken over: the books, and the photos with what is in them. */
    private fun AppContainer.everything() = runBlocking { backup.snapshot(at = 0) } to covers.dir.listFiles().orEmpty().associate { it.name to it.readBytes().toList() }

    private fun photo(seed: Int, size: Int = 20_000) = Random(seed).nextBytes(size)

    private fun file(name: String, bytes: ByteArray) = File(folder.root, name).apply { writeBytes(bytes) }

    /** The backup of a phone with so many books, each with a photo. */
    private fun backupOf(books: Int, size: Int = 20_000): File {
        val old = phone()
        val names = (1..books).map { "photo-$it.jpg" }
        names.forEachIndexed { n, name -> old.covers.file(name).writeBytes(photo(n, size)) }
        runBlocking { old.library.addBooks(names.map { Book(title = "Buch $it", authors = "Autorin", coverPath = it) to emptyList() }) }
        val file = File(folder.root, "shelfmark-backup.zip")
        assertTrue(runBlocking { old.backup.exportTo { file.outputStream() } })
        old.covers.dir.deleteRecursively()
        return file
    }

    /** A phone that is lived in. One of its photos has the name of one in the backup, and shows something else. */
    private fun livedIn() = phone().also { app ->
        app.covers.file("mine.jpg").writeBytes(photo(900))
        app.covers.file("photo-2.jpg").writeBytes(photo(901, 300))
        runBlocking { app.library.addBooks(listOf(Book(title = "Emma", coverPath = "mine.jpg") to emptyList(), Book(title = "Dune", coverPath = "photo-2.jpg") to emptyList())) }
    }

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { zip -> entries.forEach { (name, content) -> zip.putNextEntry(ZipEntry(name)); zip.write(content); zip.closeEntry() } }
    }.toByteArray()

    private fun library(vararg books: Book) = ShareCodec.encode(
        Envelope(type = Envelope.TYPE_BACKUP, backup = BackupPayload(exportedAt = 1, books = books.toList(), shelves = emptyList(), links = emptyList(), quotes = emptyList())),
    ).toByteArray()

    // ---- backups ----

    @Test fun aBackupIsRestoredHoweverManyPhotosItHolds() {
        val file = backupOf(books = 110, size = 200_000)
        assertTrue("${file.length()} bytes", file.length() > 20 * 1024 * 1024)

        val fresh = phone()
        val asked = fresh.opens(file) as ImportOutcome.ConfirmRestore
        assertEquals(110, asked.bookCount)
        // Nothing is taken over before the reader said yes.
        assertTrue(fresh.covers.dir.listFiles()!!.isEmpty())
        assertEquals(ImportOutcome.Restored(110), fresh.says { fresh.importer.confirmRestore(asked) })
        assertEquals(110, runBlocking { fresh.library.allBooks() }.size)
        // Every photo is there, with all that was in it, and nothing else.
        assertEquals((1..110).map { "photo-$it.jpg" }.toSet(), fresh.covers.dir.list()!!.toSet())
        repeat(110) { n -> assertArrayEquals(photo(n, 200_000), fresh.covers.file("photo-${n + 1}.jpg").readBytes()) }

        // The same over a library that is there: its photos make way only for those that are newer.
        fresh.covers.file("photo-7.jpg").writeBytes(photo(7))
        assertEquals(ImportOutcome.Restored(110), fresh.says { fresh.importer.confirmRestore(asked) })
        assertArrayEquals(photo(6, 200_000), fresh.covers.file("photo-7.jpg").readBytes())
        assertEquals(110, fresh.covers.dir.list()!!.size)
    }

    @Test fun aZipIsAskedForOnceToLookAndOnceToTakeIt() {
        val file = backupOf(books = 3)
        val app = phone()
        val uri = Uri.parse("content://drive.example/backup.zip")
        var opened = 0
        shadowOf(context.contentResolver).registerInputStreamSupplier(uri) { opened++; file.inputStream() }
        val asked = app.says { app.importer.open(uri) } as ImportOutcome.ConfirmRestore
        assertEquals(1, opened)
        assertEquals(ImportOutcome.Restored(3), app.says { app.importer.confirmRestore(asked) })
        assertEquals(2, opened)
    }

    @Test fun aPhoneWithoutRoomForThePhotosKeepsWhatItHas() {
        val file = backupOf(books = 3)
        val app = phone()
        runBlocking { app.library.addBook(Book(title = "Emma")) }
        val before = runBlocking { app.backup.snapshot(at = 0) }
        // Where the photos belong stands a file. As on a phone that is full, nothing can be written there.
        app.covers.dir.deleteRecursively()
        File(context.filesDir, "covers").writeText("")
        val asked = app.opens(file) as ImportOutcome.ConfirmRestore
        assertEquals(ImportOutcome.Unreadable(R.string.import_no_room), app.says { app.importer.confirmRestore(asked) })
        assertEquals(before, runBlocking { app.backup.snapshot(at = 0) })
    }

    @Test fun whenTheBooksHaveNoRoomThePhotosGoAgain() {
        val file = backupOf(books = 400, size = 10)
        val app = livedIn()
        val before = app.everything()
        // The database may not grow any more.
        app.database.openHelper.writableDatabase.query("PRAGMA max_page_count = 1").use { it.moveToFirst() }
        val asked = app.opens(file) as ImportOutcome.ConfirmRestore
        assertEquals(ImportOutcome.Unreadable(R.string.import_no_room), app.says { app.importer.confirmRestore(asked) })
        assertEquals(before, app.everything())
    }

    @Test fun aTornBackupChangesNothingAndSaysSo() {
        val whole = backupOf(books = 6)
        val app = livedIn()
        val before = app.everything()
        // Torn in one of the photos: the library can still be read, so the question comes. Then it shows.
        RandomAccessFile(whole, "rw").use { it.setLength(whole.length() * 2 / 3) }
        val asked = app.opens(whole) as ImportOutcome.ConfirmRestore
        assertEquals(ImportOutcome.Unreadable(R.string.import_damaged), app.says { app.importer.confirmRestore(asked) })
        assertEquals(before, app.everything())
        // Torn in the library itself.
        RandomAccessFile(whole, "rw").use { it.setLength(200) }
        assertEquals(ImportOutcome.Unreadable(R.string.import_damaged), app.opens(whole))
        // A photo in which something was turned around.
        val broken = zipOf("shelfmark-backup.json" to library(Book(id = 1, title = "Momo", coverPath = "a.jpg")), "covers/a.jpg" to photo(1)).also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }
        val second = app.opens(file("broken.zip", broken)) as ImportOutcome.ConfirmRestore
        assertEquals(ImportOutcome.Unreadable(R.string.import_damaged), app.says { app.importer.confirmRestore(second) })
        // And a library that names a book twice: the database takes nothing of it.
        val twice = app.opens(file("twice.json", library(Book(id = 1, title = "Momo"), Book(id = 1, title = "Emma")))) as ImportOutcome.ConfirmRestore
        assertEquals(ImportOutcome.Unreadable(R.string.import_damaged), app.says { app.importer.confirmRestore(twice) })
        assertEquals(before, app.everything())
    }

    @Test fun aZipThatReachesOutOfItsFolderIsNotTrusted() {
        val app = livedIn()
        val before = app.everything()
        val books = "shelfmark-backup.json" to library(Book(id = 1, title = "Momo", coverPath = "a.jpg"))
        for (name in listOf("covers/../../databases/evil.db", "../evil.txt", "/evil.txt", "covers\\..\\evil.jpg", "..")) {
            val asked = app.opens(file("evil.zip", zipOf(books, "covers/a.jpg" to photo(1), name to photo(2)))) as ImportOutcome.ConfirmRestore
            assertEquals(name, ImportOutcome.Unreadable(R.string.import_odd_names), app.says { app.importer.confirmRestore(asked) })
            assertEquals(name, ImportOutcome.Unreadable(R.string.import_odd_names), app.opens(file("evil.zip", zipOf(name to photo(2), books))))
        }
        assertEquals(before, app.everything())
        assertFalse(File(context.filesDir.parentFile, "databases/evil.db").exists())
        // A name in the library itself leads nowhere either.
        for (name in listOf("../datastore/settings.preferences_pb", "..", "a/b", "")) assertFalse(name, app.covers.file(name).exists())
    }

    @Test fun aBackupThatWasPackedAnewIsTakenAsItComes() {
        val app = phone()
        val books = "shelfmark-backup.json" to library(Book(id = 1, title = "Momo", coverPath = "a.jpg"), Book(id = 2, title = "Emma", coverPath = "elsewhere.jpg"))
        // The photos stand before the books now, in folders of their own, and between them what the computer left there.
        val packed = zipOf("covers/" to ByteArray(0), "covers/.DS_Store" to photo(3), "covers/a.jpg" to photo(1), "covers/more/b.jpg" to photo(4), "covers/unknown.jpg" to photo(5), "notes..txt" to ByteArray(3), books)
        val asked = app.opens(file("packed.zip", packed)) as ImportOutcome.ConfirmRestore
        assertEquals(ImportOutcome.Restored(2), app.says { app.importer.confirmRestore(asked) })
        // Only what a book shows is kept.
        assertEquals(listOf("a.jpg"), app.covers.dir.list()!!.toList())
        assertArrayEquals(photo(1), app.covers.file("a.jpg").readBytes())
    }

    // ---- files that are none of ours, or cannot be had ----

    @Test fun whatCannotBeOpenedIsCalledWhatItIs() {
        val app = phone()
        assertEquals(ImportOutcome.Unreadable(R.string.import_not_shelfmark), app.opens(file("holiday.zip", zipOf("beach.jpg" to photo(1)))))
        assertEquals(ImportOutcome.Unreadable(R.string.import_not_shelfmark), app.opens(file("empty.zip", zipOf())))
        // A workbook of Excel, as it is saved today and as it was before 2007.
        assertEquals(ImportOutcome.Unreadable(R.string.import_excel), app.opens(file("books.xlsx", zipOf("[Content_Types].xml" to photo(1), "xl/workbook.xml" to photo(2)))))
        assertEquals(ImportOutcome.Unreadable(R.string.import_excel), app.opens(file("books.xls", byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte()) + ByteArray(600))))
        assertEquals(ImportOutcome.Unreadable(R.string.import_too_large), app.opens(file("film.mp4", ByteArray(16 * 1024 * 1024 + 1) { 'a'.code.toByte() })))
        assertEquals(ImportOutcome.Unreadable(R.string.import_unreadable), app.opens(File(folder.root, "gone.zip")))
        val forbidden = Uri.parse("content://messenger.example/file")
        shadowOf(context.contentResolver).registerInputStreamSupplier(forbidden) { throw SecurityException("The right to read it is over") }
        assertEquals(ImportOutcome.Unreadable(R.string.import_no_access), app.says { app.importer.open(forbidden) })
        // A table may well begin with these two letters.
        assertTrue(app.opens(file("keys.csv", "PK,Title\n1,Dune\n".toByteArray())) is ImportOutcome.ConfirmImport)
    }

    // ---- lists ----

    @Test fun aListFromASpreadsheetKeepsItsUmlauts() {
        val app = phone()
        val list = "Titel;Autor;Verlag;Finished\nDie Mühle;Jörg Müller;Köln;im Mai\nÜbermut;Zoë;Zürich;5.1.2024\n"
        val windows = list.toByteArray(Charset.forName("windows-1252"))
        val asked = app.opens(file("liste.csv", windows)) as ImportOutcome.ConfirmImport
        assertEquals(2 to 0, asked.newBooks to asked.known)
        assertEquals(1, asked.plan.unreadDates)
        assertEquals(ImportOutcome.Imported(2, 0), app.says { app.importer.confirmImport(asked) })
        assertEquals(setOf("Die Mühle" to "Jörg Müller", "Übermut" to "Zoë"), runBlocking { app.library.allBooks() }.map { it.title to it.authors }.toSet())
        // The same in a zip, and as the "Unicode text" of a spreadsheet: known by now.
        val unicode = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + list.replace(';', '\t').toByteArray(Charsets.UTF_16LE)
        for (again in listOf(file("export.zip", zipOf("export/books.csv" to windows)), file("unicode.txt", unicode))) {
            val known = app.opens(again) as ImportOutcome.ConfirmImport
            assertEquals(0 to 2, known.newBooks to known.known)
        }
        // A library is always UTF-8. A byte that broke on the way costs one letter, not every umlaut.
        val library = library(Book(id = 1, title = "Die Mühle"), Book(id = 2, title = "Dune"))
        library[String(library, Charsets.ISO_8859_1).indexOf("Dune")] = 0xFF.toByte()
        val restored = app.opens(file("library.json", library)) as ImportOutcome.ConfirmRestore
        assertEquals(listOf("Die Mühle", "\uFFFDune"), restored.backup!!.books.map { it.title })
    }

    @Test fun aListInOtherEditionsFindsTheBooksThatAreThere() {
        val app = phone()
        // Scanned at home, where nobody heard of the editions that somebody picked in the other app.
        val scanned = listOf("Dune" to "9783453317178", "Der Stein der Weisen" to "9783551354013", "Emma" to "9783150200094")
        runBlocking { app.library.addBooks(scanned.map { (title, isbn) -> Book(title = title, authors = "Autorin", isbn = isbn) to emptyList() }) }
        val goodreads = "Title,Author,ISBN13,Exclusive Shelf\n\"Dune (Dune, #1)\",Autorin,9780441172719,read\n\"Der Stein der Weisen (Harry Potter, #1)\",Autorin,9783551551672,read\nEmma,Autorin,9780141439587,read\nMomo,Autorin,9783522202558,read"
        val asked = app.opens(file("goodreads.csv", goodreads.toByteArray())) as ImportOutcome.ConfirmImport
        assertEquals(1 to 3, asked.newBooks to asked.known)
        // Two of them learn their series and their place in it. About Emma the list knows nothing new.
        assertEquals(ImportOutcome.Imported(1, 2), app.says { app.importer.confirmImport(asked) })
        // The same list a year later: by now they know their series, and are still the same books.
        val again = app.opens(file("goodreads.csv", goodreads.toByteArray())) as ImportOutcome.ConfirmImport
        assertEquals(0 to 4, again.newBooks to again.known)
        assertEquals(4, runBlocking { app.library.allBooks() }.size)
        assertEquals(1f, runBlocking { app.library.allBooks() }.single { it.title == "Dune" }.seriesPosition)
    }

    @Test fun everyVolumeOfASeriesArrives() {
        val app = phone()
        val numbered = "title,author,series,volume,isbn\n" + listOf("9783551756114", "9783551756121", "9783551756138").withIndex().joinToString("\n") { (n, isbn) -> "One Piece,Eiichiro Oda,One Piece,${n + 1},$isbn" }
        val asked = app.opens(file("numbered.csv", numbered.toByteArray())) as ImportOutcome.ConfirmImport
        assertEquals(3 to 0, asked.newBooks to asked.known)
        assertEquals(ImportOutcome.Imported(3, 0), app.says { app.importer.confirmImport(asked) })
        // Without a word about the series the numbers in the file say it, and the three that are there are known.
        val bare = "title,author,isbn\n" + (1..5).joinToString("\n") { "One Piece,Eiichiro Oda,${listOf("9783551756114", "9783551756121", "9783551756138", "9783551756145", "9783551756152")[it - 1]}" }
        val second = app.opens(file("bare.csv", bare.toByteArray())) as ImportOutcome.ConfirmImport
        assertEquals(2 to 3, second.newBooks to second.known)
        assertEquals(ImportOutcome.Imported(2, 0), app.says { app.importer.confirmImport(second) })
        assertEquals(5, runBlocking { app.library.allBooks() }.map { it.isbn }.distinct().size)
    }
}

/** What the app asks about a file, on a phone that is turned while the question is there. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w360dp-h780dp-480dpi")
class TurnedWhileAskedTest : PageScreenTest() {
    @get:Rule val outside = TemporaryFolder()
    private val app get() = ApplicationProvider.getApplicationContext<ShelfmarkApp>()

    private fun begin(file: File, type: String) {
        appDoes { container.settings.setOnboarded() }
        scenario = ActivityScenario.launch(Intent(app, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setDataAndType(Uri.fromFile(file), type))
    }

    private fun says(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    @Test fun theQuestionAndTheAnswerAreStillThere() {
        val file = File(outside.root, "backup.zip")
        appDoes {
            val momo = container.library.addBook(Book(title = "Momo"))
            container.backup.exportTo { file.outputStream() }
            container.library.deleteBook(momo)
        }
        begin(file, "application/zip")
        waitFor { has("restoreConfirm") }
        scenario!!.recreate()
        waitFor { has("restoreConfirm") }
        tap("restoreConfirm")
        waitFor { has("importDialog") }
        scenario!!.recreate()
        waitFor { has("importDialog") }
        assertTrue(says("Bibliothek wiederhergestellt"))
        assertEquals(listOf("Momo"), appDoes { container.library.allBooks() }.map { it.title })
    }

    @Test fun datesThatAreLostAreSaidBeforeAnythingIsTakenOver() {
        begin(File(outside.root, "liste.csv").apply { writeText("title,finished\nMomo,im Mai\nDune,2024-01-05") }, "text/csv")
        waitFor { has("importBooksDialog") }
        assertTrue(says("1 Datum war nicht zu lesen und fehlt dann."))
        // What cannot be opened says why.
        scenario!!.onActivity { it.deliver(Intent(app, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setDataAndType(Uri.fromFile(File(outside.root, "torn.zip").apply { writeBytes(byteArrayOf(0x50, 0x4B, 3, 4, 20)) }), "application/zip")) }
        waitFor { says("Das ist keine Shelfmark-Datei und keine Bücherliste.") || says("beschädigt") }
    }
}
