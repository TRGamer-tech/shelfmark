package ch.schmidtbit.shelfmark

import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Group
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import ch.schmidtbit.shelfmark.data.db.AppDatabase
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.Friend
import ch.schmidtbit.shelfmark.data.model.FriendBook
import ch.schmidtbit.shelfmark.data.model.Loan
import ch.schmidtbit.shelfmark.data.model.LoanState
import ch.schmidtbit.shelfmark.data.remote.BookLookup
import ch.schmidtbit.shelfmark.data.remote.ImageProbe
import ch.schmidtbit.shelfmark.data.server.ServerConfig
import ch.schmidtbit.shelfmark.data.share.ShareCodec
import ch.schmidtbit.shelfmark.ui.ImportController
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.LocalImporter
import ch.schmidtbit.shelfmark.ui.components.LocalMotion
import ch.schmidtbit.shelfmark.ui.paper.CardIndex
import ch.schmidtbit.shelfmark.ui.paper.INDEX_HIGH
import ch.schmidtbit.shelfmark.ui.paper.IndexCardSlot
import ch.schmidtbit.shelfmark.ui.paper.IndexTab
import ch.schmidtbit.shelfmark.ui.paper.LocalIndexCard
import ch.schmidtbit.shelfmark.ui.paper.LocalUnderneath
import ch.schmidtbit.shelfmark.ui.paper.TabColour
import ch.schmidtbit.shelfmark.ui.paper.rememberCardState
import ch.schmidtbit.shelfmark.ui.theme.ShelfmarkTheme
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.rules.ExternalResource
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** The moments of the library these pages show are evenings in Zurich. Wherever the tests run, that is how they are read. */
class InZurich : ExternalResource() {
    private val here = TimeZone.getDefault()
    override fun before() = TimeZone.setDefault(TimeZone.getTimeZone("Europe/Zurich"))
    override fun after() = TimeZone.setDefault(here)
}

/**
 * One page by itself, with the library of tools/render/reference/showcase-pages.json behind it and, for the pages that have it, the card
 * index below: everything as in the approved pictures, and as large, so that the two can be laid over each other. The website
 * takes its pictures of the same library. The day is 26 December 2026, the status bar is 28 high.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w360dp-h780dp-480dpi")
abstract class PaperPageTest {
    @get:Rule val zurich = InZurich()
    @get:Rule val compose = createComposeRule()
    @get:Rule val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    protected lateinit var container: AppContainer
    protected val server = FakeServer()

    /** What lies between the app and the server: an answer can be held back here. */
    protected val line = Between(server)
    protected val today: Long = LocalDate.of(2026, 12, 26).toEpochDay()

    /** The day on the calendar of the app. */
    protected var calendarDay: LocalDate = LocalDate.ofEpochDay(today)

    @Before fun openLibrary() {
        val app = ApplicationProvider.getApplicationContext<ShelfmarkApp>()
        container = AppContainer(
            context = app,
            database = AppDatabase.inMemory(app),
            lookupOverride = BookLookup(emptyList()),
            settingsStore = PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "page.preferences_pb") },
            coverProbeOverride = ImageProbe { false },
            serverConfig = ServerConfig("https://example.supabase.co", "sb_publishable_test"),
            serverPoster = line,
            websiteUrl = "https://shelfmark.example",
            calendar = { calendarDay },
        )
        app.container = container
        compose.mainClock.autoAdvance = false
        val vault = ShareCodec.decodeVault(Json.parseToJsonElement(File("../tools/render/reference/showcase-pages.json").readText()))!!
        appDoes {
            container.backup.restore(vault)
            container.settings.applyPrefs(vault.prefs!!)
            container.settings.setOnboarded()
        }
    }

    @After fun closeLibrary() {
        container.scope.cancel()
        container.database.close()
        scope.cancel()
    }

    // ---- the library ----

    protected val anna = "5e1f0a3c-7b2d-4c8e-9f10-a1b2c3d40013"
    protected val jonas = "5e1f0a3c-7b2d-4c8e-9f10-a1b2c3e40027"

    protected fun moment(year: Int, month: Int, day: Int): Long = LocalDate.of(year, month, day).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** Somebody is signed in, with the friends and the loans of the pictures. The server knows nothing of that: nothing may be sent to it by itself. */
    protected fun signIn(friends: Boolean = true) = appDoes {
        container.launch { container.bulk { awaitCancellation() } }
        container.settings.setSession("token", "refresh", expiresAt = Long.MAX_VALUE / 2, email = "ivy@example.org", userId = "ivy")
        container.settings.setFriendCode("K7PQM3XTRA")
        container.settings.setLooked(moment(2026, 12, 26), settled = "")
        if (friends) {
            befriend(anna, "Anna", since = moment(2026, 5, 3), books = 48)
            befriend(jonas, "Jonas", since = moment(2026, 11, 8), books = 131)
            container.database.social().upsertLoans(
                listOf(
                    loan("stiller", "Stiller", "Max Frisch", lender = false, jonas, "Jonas", due = LocalDate.of(2026, 12, 23)),
                    loan("babel", "Babel", "R. F. Kuang", lender = true, anna, "Anna", due = LocalDate.of(2027, 1, 14)),
                ),
            )
        }
    }

    protected suspend fun befriend(id: String, name: String, since: Long, books: Int, online: Boolean = true) {
        container.database.social().upsertFriend(Friend(id, name, sharedAt = moment(2026, 12, 20), importedAt = moment(2026, 12, 20), includesStatus = true, includesRatings = true, online = online, serverAt = 1, since = since))
        container.database.social().insertFriendBooks(List(books) { FriendBook(friendId = id, remoteId = it + 1L, title = "Buch ${it + 1}") })
    }

    protected fun loan(id: String, title: String, authors: String, lender: Boolean, peer: String, peerName: String, due: LocalDate?, state: LoanState = LoanState.ON_LOAN) = Loan(
        id = id, lender = lender, peerId = peer, peerName = peerName, bookId = 900, title = title, authors = authors, state = state, dueOn = due?.toEpochDay(),
        askedAt = moment(2026, 12, 1), receivedAt = moment(2026, 12, 3), updatedAt = moment(2026, 12, 3),
    )

    protected fun book(title: String): Book = appDoes { container.library.allBooks() }.first { it.title == title }

    // ---- the page ----

    private val tabs = listOf(
        IndexTab("Regal", Icons.AutoMirrored.Rounded.MenuBook, TabColour.CREAM, "tabLibrary"),
        IndexTab("Listen", Icons.Rounded.Bookmarks, TabColour.SAGE, "tabLists"),
        IndexTab("Statistik", Icons.Rounded.BarChart, TabColour.BLUE, "tabStats"),
        IndexTab("Zitate", Icons.Rounded.FormatQuote, TabColour.OCHRE, "tabQuotes"),
        IndexTab("Freunde", Icons.Rounded.Group, TabColour.ROSE, "tabFriends"),
    )

    /**
     * Shows [page] by day or at night, with the card index and the tab numbered [tab] open, or without one for a page that stands behind another.
     * [letters] is how large the reader has them, 1 for as they are.
     */
    protected fun show(night: Boolean = false, tab: Int? = null, motion: Boolean = false, letters: Float = 1f, page: @Composable () -> Unit) {
        compose.setContent {
            val view = LocalView.current
            LaunchedEffect(view) { statusBar(view) }
            val context = LocalContext.current
            val importer = remember { ImportController(container, context) }
            val density = Density(LocalDensity.current.density, letters)
            CompositionLocalProvider(LocalContainer provides container, LocalImporter provides importer, LocalDensity provides density) {
                ShelfmarkTheme(if (night) "ember" else "paper") {
                    CompositionLocalProvider(LocalMotion provides motion) { if (tab == null) page() else InFrame(tab, page) }
                }
            }
        }
        rest()
    }

    /** What the frame of the app does for its five main pages. */
    @Composable
    private fun InFrame(tab: Int, page: @Composable () -> Unit) {
        val card = rememberCardState()
        val slot = remember(card) { IndexCardSlot(card) }
        Box(Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalIndexCard provides slot, LocalUnderneath provides INDEX_HIGH, content = page)
            CardIndex(tabs, tab, { }, state = card, card = slot.content)
        }
    }

    private fun statusBar(view: View) {
        val high = (28 * view.resources.displayMetrics.density).toInt()
        ViewCompat.dispatchApplyWindowInsets(view, WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, high, 0, 0)).build())
    }

    // ---- time and what happens in it ----

    protected fun <T> appDoes(block: suspend () -> T): T {
        val work = scope.async { block() }
        while (!work.isCompleted) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(1)
        }
        return runBlocking { work.await() }
    }

    protected fun waitFor(condition: () -> Boolean) = compose.waitUntil(30_000) {
        compose.turnClock(50)
        condition()
    }

    /** Lets everything that is on its way arrive. */
    protected fun rest() {
        repeat(12) { compose.turnClock(100) }
        compose.layOutDialog()
        compose.waitForIdle()
    }

    protected fun shot(name: String) {
        rest()
        @OptIn(ExperimentalRoborazziApi::class)
        captureScreenRoboImage("build/outputs/roborazzi/$name.png")
    }

    // ---- what there is to find ----

    protected fun has(tag: String, unmerged: Boolean = false) = compose.onAllNodesWithTag(tag, useUnmergedTree = unmerged).fetchSemanticsNodes().isNotEmpty()
    protected fun says(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    protected fun waitForTag(tag: String) = waitFor { has(tag) }
    protected fun waitForText(text: String) = waitFor { says(text) }

    protected fun tap(tag: String) {
        waitForTag(tag)
        compose.onAllNodesWithTag(tag).onFirst().performClick()
        rest()
    }

    protected fun tapText(text: String) {
        waitForText(text)
        compose.onAllNodesWithText(text, substring = true).onFirst().performClick()
        rest()
    }

    /** Scrolls a page that is no list until [tag] is there. */
    protected fun scrollIntoView(tag: String) = scrolling { compose.onAllNodesWithTag(tag).onFirst().performScrollTo() }

    protected fun type(tag: String, text: String) {
        waitForTag(tag)
        compose.onAllNodesWithTag(tag).onFirst().performTextInput(text)
        rest()
    }

    protected fun node(tag: String): SemanticsNode = compose.onAllNodesWithTag(tag).onFirst().fetchSemanticsNode()

    /** All the words of a node that is tapped as a whole. */
    protected fun wordsOf(tag: String): String = node(tag).config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" | ") { it.text }

    /** Scrolls the list [list] until [tag] is there. */
    protected fun scrollTo(list: String, tag: String) = scrolling { compose.onNodeWithTag(list).performScrollToNode(hasTestTag(tag)) }

    protected fun scrollToText(list: String, text: String) = scrolling { compose.onNodeWithTag(list).performScrollToNode(hasText(text, substring = true)) }

    private fun scrolling(step: () -> Unit) {
        compose.mainClock.autoAdvance = true
        step()
        compose.mainClock.autoAdvance = false
        rest()
    }

    protected fun scrollBy(list: String, dp: Float) {
        compose.onNodeWithTag(list).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, dp * 3f) }
        rest()
    }
}
