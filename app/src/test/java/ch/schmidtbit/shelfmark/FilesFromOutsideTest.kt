package ch.schmidtbit.shelfmark

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.hasText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import ch.schmidtbit.shelfmark.data.model.Book
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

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
}
