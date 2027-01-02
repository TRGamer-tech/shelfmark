package ch.schmidtbit.shelfmark

import android.app.Application
import android.app.NotificationManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.app.AppLocalesStorageHelper
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import ch.schmidtbit.shelfmark.data.db.AppDatabase
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.Loan
import ch.schmidtbit.shelfmark.data.model.LoanState
import ch.schmidtbit.shelfmark.data.model.Note
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import ch.schmidtbit.shelfmark.data.model.Quote
import ch.schmidtbit.shelfmark.data.repo.BackupManager
import ch.schmidtbit.shelfmark.data.repo.CoverStore
import ch.schmidtbit.shelfmark.data.repo.LibraryRepository
import ch.schmidtbit.shelfmark.data.repo.NoRoom
import ch.schmidtbit.shelfmark.data.repo.Settings
import ch.schmidtbit.shelfmark.data.repo.SettingsRepository
import ch.schmidtbit.shelfmark.data.repo.SyncResult
import ch.schmidtbit.shelfmark.data.repo.unreadableSettings
import ch.schmidtbit.shelfmark.data.server.RemoteFriend
import ch.schmidtbit.shelfmark.data.share.BackupPayload
import ch.schmidtbit.shelfmark.ui.friends.loanDue
import ch.schmidtbit.shelfmark.work.Notifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.Paths
import java.time.LocalDate
import kotlin.random.Random

/** What the phone keeps for the reader: photos, lists, settings, and what was just typed. */
@RunWith(RobolectricTestRunner::class)
class KeptOnThePhoneTest {
    @get:Rule val folder = TemporaryFolder()
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val db = AppDatabase.inMemory(context)
    private val covers = CoverStore(context)
    private val library = LibraryRepository(db, covers)

    @After fun tearDown() {
        db.close()
        scope.cancel()
    }

    /** A phone with room for so many pictures and no more. */
    private inner class Full(private var room: Int) : CoverStore(context) {
        // A file that every byte is refused to, as on a phone that is full.
        override fun unfinished(): File = super.unfinished().also { if (room-- <= 0) Files.createSymbolicLink(it.toPath(), Paths.get("/dev/full")) }
    }

    private fun backup(vararg books: Book, photos: List<String> = emptyList()): ByteArray = runBlocking {
        photos.forEach { covers.file(it).writeBytes(Random(it.hashCode()).nextBytes(100_000)) }
        val payload = BackupPayload(exportedAt = 1, books = books.toList(), shelves = emptyList(), links = emptyList(), quotes = emptyList())
        ByteArrayOutputStream().also { BackupManager(db, covers).export(it, payload) }.toByteArray().also { photos.forEach(covers::delete) }
    }

    @Test fun aPhoneThatFillsUpHalfWayIsLeftAsItWas() = runBlocking {
        val names = (1..5).map { "photo-$it.jpg" }
        val zip = backup(*names.mapIndexed { n, name -> Book(id = n + 1L, title = name, coverPath = name) }.toTypedArray(), photos = names)
        library.addBook(Book(title = "Emma"))
        assertThrows(NoRoom::class.java) { runBlocking { BackupManager(db, Full(room = 3)).restore(zip.inputStream()) } }
        assertEquals(listOf("Emma"), library.allBooks().map { it.title })
        assertEquals(emptyList<String>(), covers.dir.list()!!.toList())
        // With room for all of them it goes through.
        assertEquals(5, BackupManager(db, Full(room = 5)).restore(zip.inputStream()))
        assertEquals(names.toSet(), covers.dir.list()!!.toSet())
    }

    @Test fun thePhotosAreThereBeforeTheirBooks() = runBlocking {
        val zip = backup(Book(id = 1, title = "Momo", coverPath = "a.jpg"), Book(id = 2, title = "Dune", coverPath = "b.jpg"), photos = listOf("a.jpg", "b.jpg"))
        val shelf = ArrayList<List<String>>()
        // A shelf asks for a photo when its book arrives, and not again.
        val watched = object : CoverStore(context) {
            override fun keep(file: File, name: String) {
                shelf += runBlocking { db.books().all() }.map { it.title }
                super.keep(file, name)
            }
        }
        assertEquals(2, BackupManager(db, watched).restore(zip.inputStream()))
        assertEquals(listOf(emptyList<String>(), emptyList()), shelf)
    }

    @Test fun halfALibraryIsNotPutAside() = runBlocking {
        val backup = BackupManager(db, covers)
        val dir = File(folder.root, "replaced")
        val library = BackupPayload(exportedAt = 0, books = listOf(Book(id = 1, title = "Momo", coverPath = "a.jpg")), shelves = emptyList(), links = emptyList(), quotes = emptyList())
        // What an app left here that was closed in the middle goes with the next one.
        dir.mkdirs()
        File(dir, "shelfmark-replaced-0.zip.part").writeText("half")
        for (n in 1..3) assertEquals(n.toLong(), BackupManager.replacedAt(backup.keepReplaced(library, dir, at = n.toLong())!!))
        assertEquals(3, dir.list()!!.size)
        val before = dir.listFiles()!!.associate { it.name to it.readBytes().toList() }
        // A photo that cannot be read: the zip breaks off after the books.
        covers.file("a.jpg").mkdirs()
        assertNull(backup.keepReplaced(library, dir, at = 4))
        assertEquals(before, dir.listFiles()!!.associate { it.name to it.readBytes().toList() })
        assertEquals(listOf(3L, 2L, 1L), backup.replaced(dir).map { BackupManager.replacedAt(it) })
    }

    @Test fun halfAPhotoIsNoCover() = runBlocking {
        val picture = Bitmap.createBitmap(40, 60, Bitmap.Config.ARGB_8888)
        assertThrows(NoRoom::class.java) { runBlocking { Full(room = 0).saveBitmap(picture) } }
        assertEquals(emptyList<String>(), covers.dir.list()!!.toList())
        // A picture out of the gallery as well: that the phone is full is said, and not taken for a picture that cannot be read.
        val picked = File(folder.root, "picked.png").apply { outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        assertThrows(NoRoom::class.java) { runBlocking { Full(room = 0).saveFromUri(Uri.fromFile(picked)) } }
        picked.writeText("no picture")
        assertNull(covers.saveFromUri(Uri.fromFile(picked)))
        assertEquals(emptyList<String>(), covers.dir.list()!!.toList())
        val name = Full(room = 1).saveBitmap(picture)
        assertEquals(listOf(name), covers.dir.list()!!.toList())
        assertTrue(covers.file(name).length() > 0)
    }

    @Test fun aPhotoNobodyShowsGoesAfterAGoodWhile() = runBlocking {
        val day = 24 * 60 * 60 * 1000L
        fun put(name: String, days: Int) = covers.file(name).apply { writeBytes(byteArrayOf(1)); setLastModified(System.currentTimeMillis() - days * day) }
        put("shown.jpg", 400); put("onTheCart.jpg", 400); put("late.jpg", 20); put("gone.jpg", 31); put("torn.part", 2); put("now.part", 0)
        library.addBook(Book(title = "Momo", coverPath = "shown.jpg"))
        library.clearCovers(also = listOf("onTheCart.jpg", ""))
        assertEquals(setOf("shown.jpg", "onTheCart.jpg", "late.jpg", "now.part"), covers.dir.list()!!.toSet())
        // One that is in use is stamped anew, so that it has all of that time once its book is deleted on another device.
        assertTrue(System.currentTimeMillis() - covers.file("shown.jpg").lastModified() < day)
        db.books().clear()
        library.clearCovers()
        assertEquals(setOf("shown.jpg", "onTheCart.jpg", "late.jpg", "now.part"), covers.dir.list()!!.toSet())
    }

    @Test fun aChangeThatChangesNothingIsNone() = runBlocking {
        val id = library.addBook(Book(title = "Momo", rating = 4f))
        db.books().update(library.getBook(id)!!.copy(updatedAt = 7))
        assertTrue(library.modify(id) { it })
        assertTrue(library.modify(id) { it.copy(rating = 4f, updatedAt = 99) })
        assertTrue(library.updateBook(library.getBook(id)!!))
        assertEquals(7L, library.getBook(id)!!.updatedAt)
        assertTrue(library.modify(id) { it.copy(rating = 5f) })
        assertTrue(library.getBook(id)!!.updatedAt > 7)
        // A book that another device deleted cannot be changed, and whoever wants to hears that.
        library.deleteBook(id)
        assertFalse(library.modify(id) { it.copy(rating = 1f) })
    }

    @Test fun aListThatIsGoneTakesNothingElseWithIt() = runBlocking {
        val (fantasy, holiday) = listOf("Fantasy", "Ferien").map { library.createShelf(it) }
        library.addOrnament("list_$fantasy", OrnamentKind.PLANT, 1)
        library.addOrnament("list_$holiday", OrnamentKind.MUG, 1)
        library.addOrnament("READ", OrnamentKind.PLANT, 1)
        library.deleteShelf(fantasy)
        assertEquals(setOf("list_$holiday", "READ"), library.ornaments.first().map { it.shelfKey }.toSet())
        // A new book that was to go on it is added all the same, with the list that is left.
        val momo = library.addBook(Book(title = "Momo"), listOf(fantasy, holiday))
        assertEquals(listOf(holiday), library.linksOf(momo).first().map { it.shelfId })
    }

    @Test fun whatWasDeletedElsewhereWhileSomebodyWroteIsKept() = runBlocking {
        val momo = library.addBook(Book(title = "Momo"))
        val quote = library.saveQuote(Quote(bookId = momo, text = "Zeit ist Leben."))
        val note = library.saveNote(Note(bookId = momo, text = "Kapitel 6"))
        library.deleteQuote(quote)
        library.deleteNote(note)
        assertEquals(quote, library.saveQuote(Quote(id = quote, bookId = momo, text = "Zeit ist Leben. Und das Leben wohnt im Herzen.")))
        assertEquals(note, library.saveNote(Note(id = note, bookId = momo, text = "Kapitel 6, die Grauen Herren")))
        assertEquals("Zeit ist Leben. Und das Leben wohnt im Herzen.", library.getQuote(quote)!!.text)
        assertEquals("Kapitel 6, die Grauen Herren", library.notesOf(momo).first().single().text)
    }

    @Test fun aSettingsFileThatCannotBeReadBeginsAnew() = runBlocking {
        val file = File(folder.root, "settings.preferences_pb").apply { writeText("not a settings file") }
        val settings = SettingsRepository(PreferenceDataStoreFactory.create(corruptionHandler = unreadableSettings, scope = scope) { file })
        assertEquals(Settings(), settings.current())
        settings.setOnboarded()
        assertTrue(settings.current().onboarded)
    }

    /** Before Android 13 the app keeps the choice of its language itself, and only its pages follow it. */
    @Test @Config(sdk = [28], qualifiers = "en") fun notificationsSpeakTheLanguageThatWasChosenInTheApp() {
        val manager = context.getSystemService(NotificationManager::class.java)
        val ben = SyncResult.Done(joined = listOf(RemoteFriend("id-ben", "Ben", joined = true, since = 5)))
        fun told() = shadowOf(manager).allNotifications.map { shadowOf(it).contentTitle.toString() }
        assertEquals(1, Notifier.announce(context, ben))
        assertEquals(listOf("Ben is now your friend"), told())
        AppLocalesStorageHelper.persistLocales(context, "de")
        assertEquals(1, Notifier.announce(context, ben))
        assertEquals(listOf("Ben ist jetzt mit dir befreundet"), told())
        assertEquals("Freunde", manager.getNotificationChannel(Notifier.CHANNEL).name.toString())
        // So is the day a book is wanted back by. The phone itself would write "Jan 12, 2027".
        val momo = Loan(id = "l1", lender = false, peerId = "id-ben", peerName = "Ben", bookId = 1, title = "Momo", state = LoanState.ON_LOAN, dueOn = LocalDate.of(2027, 1, 12).toEpochDay())
        val due = loanDue(ContextCompat.getContextForLanguage(context).resources, momo, LocalDate.of(2027, 1, 2).toEpochDay())
        assertTrue(due?.text, due!!.text.contains("12.01.2027"))
    }
}
