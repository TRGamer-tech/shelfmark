package ch.schmidtbit.shelfmark

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import ch.schmidtbit.shelfmark.data.db.AppDatabase
import ch.schmidtbit.shelfmark.data.model.Book
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The file with the library can get damaged: a phone that is switched off hard, a worn out storage. Android deletes it then and says nothing. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class DamagedLibraryTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val file = context.getDatabasePath("shelfmark.db")

    private fun <T> opened(what: suspend (AppDatabase) -> T): T {
        val db = AppDatabase.create(context)
        return try { runBlocking { what(db) } } finally { db.close() }
    }

    @Test fun aDamagedLibraryIsPutAsideAndTheReaderAndTheSyncHearOfIt() {
        // The very first start: a new database, and nothing is wrong.
        opened { it.books().insert(Book(title = "Emma")) }
        assertTrue(AppDatabase.anew(context).delete())
        assertFalse(AppDatabase.damaged(context).exists())
        // Every other start.
        assertEquals(1, opened { it.books().count() })
        assertFalse(AppDatabase.anew(context).exists())

        file.writeBytes(ByteArray(20_000) { 7 })
        listOf("-wal", "-shm").forEach { File(file.path + it).delete() }
        assertEquals(0, opened { it.books().count() })
        assertTrue(AppDatabase.anew(context).exists())
        assertTrue(AppDatabase.damaged(context).exists())
        assertEquals(20_000L, File(file.path + ".damaged").length())
        // The new one works like any other.
        opened { it.books().insert(Book(title = "Momo")) }
        assertEquals(1, opened { it.books().count() })
    }
}
