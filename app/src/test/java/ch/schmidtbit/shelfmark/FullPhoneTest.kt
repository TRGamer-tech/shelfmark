package ch.schmidtbit.shelfmark

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ActivityScenario
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.repo.SortOrder
import ch.schmidtbit.shelfmark.data.repo.ViewMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast
import java.io.IOException

/**
 * A phone without any room left. What cannot be kept is said, and the app stays open with what was typed. Where something saves itself (a review, the name, the view of the shelf, how often the card
 * looked out) the app used to close instead, some of it with every start.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w360dp-h780dp-480dpi")
class FullPhoneTest : PageScreenTest() {
    override val showsAround = true
    private var full = false

    override fun settingsKept(file: DataStore<Preferences>) = object : DataStore<Preferences> {
        override val data = file.data
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            if (full) throw IOException("No space left on device") else file.updateData(transform)
    }

    private val noRoom = "Das liess sich nicht speichern. Ist der Speicher dieses Geräts voll?"
    private fun said(): String? = ShadowToast.getTextOfLatestToast()
    private fun typed(tag: String) = node(tag).config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()
    private fun write(tag: String, text: String) = compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString(text)) }

    private fun begin(motion: Boolean = false, onboarded: Boolean = true, before: suspend () -> Unit = {}) {
        appDoes {
            container.settings.setMotion(motion)
            before()
            if (onboarded) container.settings.setOnboarded()
        }
        ShadowToast.reset()
    }

    private fun launch(tag: String = "addBook") {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor { has(tag) }
    }

    @Test fun aReviewStaysOnThePageAndIsWrittenOnceThereIsRoom() {
        var dune = 0L
        begin { dune = container.library.addBook(Book(title = "Dune", authors = "Frank Herbert", status = ReadingStatus.READ)) }
        launch()
        lit()
        val spine = compose.onAllNodes(hasContentDescription("Dune") and hasClickAction())
        waitFor { spine.fetchSemanticsNodes().isNotEmpty() }
        spine.onFirst().performSemanticsAction(SemanticsActions.OnClick)
        waitFor { has("bookOverview") }
        compose.onNodeWithTag("bookOverview").performScrollToNode(hasTestTag("review"))
        turn(6)
        val disk = container.database.openHelper.writableDatabase
        disk.execSQL("CREATE TRIGGER no_room BEFORE UPDATE ON books BEGIN SELECT RAISE(ABORT, 'database or disk is full'); END")
        write("review", "Sand, überall Sand.")
        waitFor { said() == noRoom }
        // It is said once, and not over and over while nobody types.
        turn(80)
        assertEquals(1, ShadowToast.shownToastCount())
        assertEquals("Sand, überall Sand.", typed("review"))
        disk.execSQL("DROP TRIGGER no_room")
        back()
        waitFor { appDoes { container.library.getBook(dune) }?.review == "Sand, überall Sand." }
    }

    @Test fun theNameStaysInItsFieldAndIsKeptOnceThereIsRoom() {
        begin()
        launch()
        pullCard()
        tap("openSettings")
        waitFor { has("profileName") }
        full = true
        write("profileName", "Mia")
        waitFor { said() == noRoom }
        turn(80)
        assertEquals(1, ShadowToast.shownToastCount())
        assertEquals("Mia", typed("profileName"))
        full = false
        back()
        waitFor { appDoes { container.settings.current() }.profileName == "Mia" }
    }

    @Test fun theViewAndTheOrderOfTheShelf() {
        begin { container.library.addBook(Book(title = "Dune")) }
        launch()
        for ((tag, kept) in listOf<Pair<String, suspend () -> Boolean>>(
            "view_SPINES" to { container.settings.current().viewMode == ViewMode.SPINES },
            "sort_TITLE" to { container.settings.current().sort == SortOrder.TITLE },
        )) {
            ShadowToast.reset()
            full = true
            pullCard()
            tap(tag)
            waitFor { said() == noRoom }
            turn(20)
            assertTrue(has("addBook"))
            assertEquals(false, appDoes { kept() })
            full = false
            pullCard()
            tap(tag)
            waitFor { appDoes { kept() } }
        }
    }

    /** How often the card of the shelf looked out is written down with every look, and that failed 1.4 seconds after every start. */
    @Test fun theCardThatLooksOutDoesNotCloseTheApp() {
        begin(motion = true)
        full = true
        launch()
        waitFor { said() == noRoom }
        turn(20)
        assertTrue(has("addBook"))
        assertEquals(0, appDoes { container.settings.current() }.cardPeeks)
    }

    @Test fun theFirstPagesSayItToo() {
        begin(onboarded = false)
        launch("onboardingNext")
        tap("onboardingNext")
        tap("onboardingNext")
        waitFor { has("startEmpty") }
        full = true
        tap("startEmpty")
        waitFor { said() == noRoom }
        full = false
        tap("startEmpty")
        waitFor { has("addBook") }
    }
}
