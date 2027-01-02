package ch.schmidtbit.shelfmark

import android.content.Intent
import androidx.activity.BackEventCompat
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.swipe
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import ch.schmidtbit.shelfmark.data.SampleBooks
import ch.schmidtbit.shelfmark.data.cart.Cart
import ch.schmidtbit.shelfmark.data.db.AppDatabase
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.BookFormat
import ch.schmidtbit.shelfmark.data.model.Goal
import ch.schmidtbit.shelfmark.data.model.GoalKind
import ch.schmidtbit.shelfmark.data.model.GoalRepeat
import ch.schmidtbit.shelfmark.data.model.Loan
import ch.schmidtbit.shelfmark.data.model.LoanAction
import ch.schmidtbit.shelfmark.data.model.LoanNews
import ch.schmidtbit.shelfmark.data.model.LoanNewsKind
import ch.schmidtbit.shelfmark.data.model.LoanState
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import ch.schmidtbit.shelfmark.data.model.Ownership
import ch.schmidtbit.shelfmark.data.model.Purchase
import ch.schmidtbit.shelfmark.data.model.Quote
import ch.schmidtbit.shelfmark.data.model.ReadingSession
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.model.Report
import ch.schmidtbit.shelfmark.data.model.ReportReason
import ch.schmidtbit.shelfmark.data.model.withStatus
import ch.schmidtbit.shelfmark.data.remote.BookLookup
import ch.schmidtbit.shelfmark.data.remote.BookSource
import ch.schmidtbit.shelfmark.data.remote.ImageProbe
import ch.schmidtbit.shelfmark.data.remote.RemoteBook
import ch.schmidtbit.shelfmark.data.repo.ImportResult
import ch.schmidtbit.shelfmark.data.repo.SettingsRepository
import ch.schmidtbit.shelfmark.data.repo.SocialRepository
import ch.schmidtbit.shelfmark.data.repo.SyncResult
import ch.schmidtbit.shelfmark.data.repo.TimerState
import ch.schmidtbit.shelfmark.data.repo.ViewMode
import ch.schmidtbit.shelfmark.data.server.RemoteFriend
import ch.schmidtbit.shelfmark.data.server.ServerApi
import ch.schmidtbit.shelfmark.data.server.ServerConfig
import ch.schmidtbit.shelfmark.data.server.ServerException
import ch.schmidtbit.shelfmark.data.share.Envelope
import ch.schmidtbit.shelfmark.data.share.ShareCodec
import ch.schmidtbit.shelfmark.ui.components.faceOutWidth
import ch.schmidtbit.shelfmark.ui.components.spineHeight
import ch.schmidtbit.shelfmark.util.Dates
import ch.schmidtbit.shelfmark.work.Notifier
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** A catalogue that answers from memory, so the add-a-book flows can run without a network. */
private object FakeCatalogue : BookSource {
    override val name = "fake"
    val vorleser = RemoteBook(
        title = "Der Vorleser", authors = listOf("Bernhard Schlink"), isbn = "9783257229530", publisher = "Diogenes", year = "1997",
        pageCount = 206, description = "Sie ist reizbar, rätselhaft und viel älter als er.", format = BookFormat.PAPERBACK, language = "de",
    )
    /** A series, for the book cart: seven books that one search finds. */
    val potter = listOf(
        "der Stein der Weisen" to "9783551551672",
        "die Kammer des Schreckens" to "9783551551689",
        "der Gefangene von Askaban" to "9783551551696",
        "der Feuerkelch" to "9783551551702",
        "der Orden des Phönix" to "9783551551719",
        "der Halbblutprinz" to "9783551551726",
        "die Heiligtümer des Todes" to "9783551551733",
    ).map { (title, isbn) -> RemoteBook(title = "Harry Potter und $title", authors = listOf("J. K. Rowling"), isbn = isbn, publisher = "Carlsen", language = "de", format = BookFormat.HARDCOVER) }
    /** One for everybody, one for adults, and one that only the lookup by its number knows to be for them. */
    val nights = listOf(
        RemoteBook("Nacht über Gent", authors = listOf("Ada Moor"), isbn = "9783161484100", year = "2011"),
        RemoteBook("Nächte", authors = listOf("Nora Vale"), isbn = "9783551354044", year = "2019", description = "Ein erotischer Roman.", adult = true),
        RemoteBook("Nachtwache", authors = listOf("Lea Brandt"), isbn = "9783462050974", year = "2020"),
    )
    val queries = mutableListOf<Pair<String, Boolean>>()

    override suspend fun search(query: String, limit: Int, lang: String, partial: Boolean): List<RemoteBook> {
        queries += query to partial
        return when {
            query.contains("vorl", ignoreCase = true) -> listOf(vorleser.copy(description = ""), RemoteBook("Vorlesungen", authors = listOf("G. W. F. Hegel"), year = "1837"))
            query.contains("potter", ignoreCase = true) -> potter
            query.contains("nacht", ignoreCase = true) -> nights
            else -> emptyList()
        }
    }

    override suspend fun byIsbn(isbn: String, lang: String): RemoteBook? =
        (potter + vorleser + nights).firstOrNull { it.isbn == isbn }?.let { if (it == nights[2]) it.copy(description = "Nur für Erwachsene.", adult = true) else it }
}

/** What stands on the card of the shelf. */
private val OnTheCard = setOf("openSettings", "librarySearch", "menuSelect", "menuDecorate", "filter_ALL", "filter_NONE", "filter_READING", "filter_READ", "filter_LENT", "filter_BORROWED")

/** What stands on the cards of the quotes and of the friends. */
private val OnOtherCards = mapOf("quoteSearch" to "tabQuotes", "cardNewQuote" to "tabQuotes", "syncNow" to "tabFriends", "openFile" to "tabFriends", "cardLoans" to "tabFriends", "cardAddFriend" to "tabFriends")

/** What stands or hangs over the lower end of the pages. */
private val OverThePages = listOf("tabLibrary", "tabLists", "tabStats", "tabQuotes", "tabFriends", "friendTab", "saveBook", "saveQuote", "shelveCart", "newGoal", "onboardingNext", "timerStrip")

/**
 * Drives the real activity, in German, through the things a person does with the app.
 * Every step also writes a screenshot to build/outputs/roborazzi.
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w412dp-h915dp-420dpi")
class AppFlowTest {
    @get:Rule val compose = appRule()
    @get:Rule val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var app: ShelfmarkApp
    private lateinit var container: AppContainer
    private var scenario: ActivityScenario<MainActivity>? = null

    private val fakeServer = FakeServer()
    private val serverConfig = ServerConfig("https://example.supabase.co", "sb_publishable_test")

    /**
     * The calendar day the app believes it is. A day in summer, outside the festive season, so
     * that no test depends on the time of year it happens to run at; the festive ones name theirs.
     */
    private var calendarDay: LocalDate = LocalDate.of(2026, 7, 1)

    /** Rebuilds the app's container with a server to talk to. Call before [start]. */
    private fun useServer() {
        container.scope.cancel()
        container.database.close()
        container = AppContainer(
            context = app,
            database = AppDatabase.inMemory(app),
            lookupOverride = BookLookup(listOf(FakeCatalogue)),
            settingsStore = PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "online.preferences_pb") },
            coverProbeOverride = ImageProbe { false },
            serverConfig = serverConfig,
            serverPoster = fakeServer,
            // With a slash at the end, as somebody might type it into the build settings.
            websiteUrl = "https://shelfmark.example/",
            calendar = { calendarDay },
        )
        app.container = container
        // Asking for the permission would open a system dialog that nobody answers here.
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    }

    @Before fun setUp() {
        FakeCatalogue.queries.clear()
        // FileProvider remembers the cache directory of the first test in a static map,
        // while every Robolectric test gets a fresh data directory.
        androidx.core.content.FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }
            .let { (it.get(null) as MutableMap<*, *>).clear() }
        app = ApplicationProvider.getApplicationContext()
        container = AppContainer(
            context = app,
            database = AppDatabase.inMemory(app),
            lookupOverride = BookLookup(listOf(FakeCatalogue)),
            settingsStore = PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "ui.preferences_pb") },
            // No picture is ever "found" online, so adding a book does not start to download anything.
            coverProbeOverride = ImageProbe { false },
            // No server unless a test asks for one with useServer().
            serverConfig = null,
            calendar = { calendarDay },
        )
        app.container = container
        // The clock is advanced by hand in waitFor, so an endless animation (a blinking
        // cursor, a progress spinner) cannot keep a test waiting for "idle" forever.
        compose.mainClock.autoAdvance = false
    }

    @After fun tearDown() {
        scenario?.close()
        // The app syncs a few seconds after a change. Nothing of it may run once the database is gone.
        container.scope.cancel()
        container.database.close()
        scope.cancel()
    }

    // ---- helpers ----

    private fun start(intent: Intent? = null, onboarded: Boolean = true, samples: Boolean = false) {
        // Not with the main thread standing still: a container that has a server already listens to
        // its settings there, and a write that waits for the main thread while it is blocked never ends.
        appDoes {
            if (onboarded) container.settings.setOnboarded()
            if (samples) SampleBooks.create(Dates.today()).forEach { container.library.addBook(it) }
        }
        scenario = if (intent == null) ActivityScenario.launch(MainActivity::class.java) else ActivityScenario.launch(intent)
    }

    /**
     * Lets background work and delayed tasks (debounced search, auto-save) finish. The app's own
     * time is moved by hand here, a tenth of a second a turn. The limit is time on the wall, and
     * it is there for a test that waits for something that never comes: on a machine that is
     * busy with other things a turn can take a second or more, so it is a generous one.
     */
    private fun waitFor(timeoutMs: Long = 30_000, condition: () -> Boolean) = try {
        compose.waitUntil(timeoutMs) {
            compose.turnClock(100)
            condition()
        }
    } catch (e: ComposeTimeoutException) {
        // What is on the screen instead is the first thing to know.
        val shown = runCatching { compose.onAllNodes(isRoot()).printToString(maxDepth = 12) }.getOrElse { it.toString() }
        throw AssertionError("Waited in vain. On the screen:\n$shown", e)
    }

    private fun waitForText(text: String) = waitFor { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun waitForTag(tag: String) = waitFor { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    /** Waits out a running screen transition: the screen that leaves still takes the taps until it is gone. */
    private fun pause() = repeat(3) {
        compose.turnClock(100)
    }

    private fun tap(tag: String) {
        // What can be done with the shelf is on its card in the index, and that is pulled up for it. While books are being chosen another card has it.
        if (tag in OnTheCard && !hasTag(tag) && !hasTag("selectBar")) pullCard()
        OnOtherCards[tag]?.let { if (!hasTag(tag)) pullCard(it) }
        // The tabs of a book stand up behind its page and go with it: to get to another one the page is scrolled back to its head.
        if (tag.startsWith("bookTab") && !hasTag(tag)) scrollListTo(if (hasTag("bookOverview")) "bookOverview" else "bookPage", tag)
        waitForTag(tag)
        pause()
        if (tag in OnTheCard) compose.bringInSight(tag) { settle() }
        getClear(tag) { compose.onAllNodesWithTag(tag).onFirst().fetchSemanticsNode() }
        compose.onAllNodesWithTag(tag).onFirst().performClick()
    }

    /**
     * The pages go on under the card index and under the button that hangs over them. There a finger would touch those, so whoever wants to touch the
     * [node] scrolls the page a little, and so does this. [tag] is its own, where it has one.
     */
    private fun getClear(tag: String? = null, node: () -> SemanticsNode) {
        if (hasTag("pulledCard")) return
        fun window(of: SemanticsNode) = generateSequence(of) { it.parent }.last().id
        val here = node()
        val over = OverThePages.filter { it != tag }.flatMap { each -> compose.onAllNodesWithTag(each).fetchSemanticsNodes() }.filter { window(it) == window(here) }
        val finger = here.positionInRoot + Offset(here.size.width / 2f, here.size.height / 2f)
        // Between two tabs there is nothing to be tapped either.
        val top = over.filter { it.boundsInRoot.top <= finger.y && (it.config.getOrNull(SemanticsProperties.Role) == Role.Tab || finger.x in it.boundsInRoot.left..it.boundsInRoot.right) }.minOfOrNull { it.boundsInRoot.top } ?: return
        val holder = generateSequence(here.parent) { it.parent }.firstOrNull { SemanticsActions.ScrollBy in it.config } ?: return
        compose.runOnUiThread { holder.config[SemanticsActions.ScrollBy].action!!(0f, here.positionInRoot.y + here.size.height - top) }
        settle()
    }

    /** Pulls up the card of a page of the index, of the shelf say. From another page the first tap only leads there. */
    private fun pullCard(tab: String = "tabLibrary") {
        waitForTag(tab)
        repeat(2) {
            settle()
            if (!hasTag("pulledCard")) compose.onNodeWithTag(tab).performClick()
        }
        waitForTag("pulledCard")
        settle()
    }

    /** From the page of the friends to the loans, which look out of their pocket there. */
    private fun openLoans() {
        scrollListTo("friends", "allLoans")
        tap("allLoans")
        waitForTag("loans")
    }

    /** A step of a loan. Its button stays switched off until the step before it is through, and a tap on it then is lost. */
    private fun tapStep(tag: String) {
        waitFor { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().firstOrNull()?.let { SemanticsProperties.Disabled !in it.config } == true }
        tap(tag)
    }

    private fun tapText(text: String) { waitForText(text); pause(); compose.onAllNodesWithText(text, substring = true).onFirst().performClick() }
    private fun type(tag: String, text: String) { waitForTag(tag); compose.onNodeWithTag(tag).performTextInput(text) }
    private fun retype(tag: String, text: String) { waitForTag(tag); compose.onNodeWithTag(tag).performTextReplacement(text) }
    private fun back() { pause(); scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }; settle() }
    private fun scrollTo(tag: String) {
        waitForTag(tag)
        compose.mainClock.autoAdvance = true
        compose.onNodeWithTag(tag).performScrollTo()
        compose.mainClock.autoAdvance = false
        getClear(tag) { compose.onNodeWithTag(tag).fetchSemanticsNode() }
    }

    /** Scrolls a list to one of its items. The item may only be about to appear, so this waits for it. */
    private fun scrollListTo(listTag: String, tag: String) {
        waitForTag(listTag)
        var why: Throwable? = null
        try {
            waitFor {
                compose.mainClock.autoAdvance = true
                val tried = runCatching { compose.onNodeWithTag(listTag).performScrollToNode(hasTestTag(tag)) }
                compose.mainClock.autoAdvance = false
                why = tried.exceptionOrNull()
                tried.isSuccess
            }
        } catch (e: AssertionError) {
            // Which of the two it was is the first thing to know: the item never came, or the app never got that far.
            val shown = runCatching { compose.onNodeWithTag(listTag).printToString(maxDepth = 6) }.getOrElse { it.toString() }
            throw AssertionError("'$tag' did not appear in '$listTag'. The app: sync ${container.server.status.value}, loans ${loans().map { it.state }}, activity ${scenario?.state}. Last try: ${why?.message?.lineSequence()?.firstOrNull()}\nOn screen:\n$shown", e)
        }
    }

    private fun openBook(title: String) {
        waitFor { compose.onAllNodesWithContentDescription(title).fetchSemanticsNodes().isNotEmpty() }
        getClear { compose.onAllNodesWithContentDescription(title).onFirst().fetchSemanticsNode() }
        compose.onAllNodesWithContentDescription(title).onFirst().performClick()
    }

    /** Lets a screen transition run to its end, so the screen left behind is gone. */
    private fun settle() {
        repeat(12) {
            compose.turnClock(100)
        }
        compose.layOutDialog()
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        settle()
        captureScreenRoboImage("build/outputs/roborazzi/$name.png")
    }

    /**
     * The app's settings as they are now. Read on another thread while the main thread keeps
     * turning: the screens listen to the same settings on the main thread, and a read that
     * blocks it can wait for a listener that waits for the main thread in turn (see [appDoes]).
     */
    private fun settingsNow() = appDoes { container.settings.current() }

    private fun books(): List<Book> = runBlocking { container.library.allBooks() }
    private fun book(title: String): Book = books().first { it.title == title }

    /** The file the app last handed to the share sheet. */
    private fun lastSharedFile(): String {
        val dir = File(app.cacheDir, "shared")
        waitFor { dir.listFiles()?.isNotEmpty() == true }
        return dir.listFiles()!!.maxByOrNull { it.lastModified() }!!.readText()
    }

    private fun clearShared() = File(app.cacheDir, "shared").listFiles()?.forEach { it.delete() }

    private fun shareIntentOf(text: String) = Intent(app, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)

    private fun hasTag(tag: String, unmerged: Boolean = false) = compose.onAllNodesWithTag(tag, useUnmergedTree = unmerged).fetchSemanticsNodes().isNotEmpty()
    private fun hasText(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun loans(): List<Loan> = runBlocking { container.social.loans.first() }

    /** Has the app look at the server now, as the reader would with the button for it. Not waited for: the screens show when it is done. */
    private fun lookAtServer() { container.launch { container.refreshFriends(force = true) } }

    /** What stands in the notification shade: title and the line below it. */
    private fun notifications(): Set<Pair<String, String?>> =
        shadowOf(app.getSystemService(android.app.NotificationManager::class.java)).allNotifications
            .map { shadowOf(it).contentTitle.toString() to shadowOf(it).contentText?.toString() }.toSet()

    private fun clearNotifications() = app.getSystemService(android.app.NotificationManager::class.java).cancelAll()

    private fun latestToast(): String? = org.robolectric.shadows.ShadowToast.getTextOfLatestToast()

    /**
     * Has the app do [block] and waits for it while the main thread keeps turning. The app's
     * own coroutines live on the main thread and read the same settings as its sync does.
     * Blocking that thread until the sync is done ends, about once in twenty tries, with the
     * sync waiting for a coroutine that waits for the main thread.
     */
    private fun <T> appDoes(block: suspend () -> T): T {
        val work = scope.async { block() }
        val giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(60)
        while (!work.isCompleted) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(1)
            check(System.nanoTime() < giveUp) { "The app did not get done with what it was asked to do." }
        }
        return runBlocking { work.await() }
    }

    /**
     * Gives the app an account of its own and makes [friends] its friends, before the screens
     * are up. Call after [useServer] and before [start]. Returns the id of the app's account.
     */
    private fun signUpWithFriends(name: String, vararg friends: Phone): String = appDoes {
        container.settings.setProfileName(name)
        assertTrue(container.server.signUp(myEmail, myPassword) is SyncResult.Done)
        val code = container.settings.current().friendCode
        friends.forEach { friend ->
            if (!friend.settings.current().signedIn) friend.join()
            friend.server.addFriend(code).getOrThrow()
        }
        assertTrue(container.server.sync() is SyncResult.Done)
        container.settings.current().userId
    }.also {
        // The friends came by the app's code, which is news. A test that is about something else starts with a clean slate.
        clearNotifications()
    }

    /**
     * What a screen reader hears of a book on the shelf besides its title: why it is away, or
     * null for a book that is here. The shelf [listTag] is scrolled to the book first.
     */
    private fun awaySaid(listTag: String, title: String): String? {
        waitForTag(listTag)
        waitFor {
            compose.mainClock.autoAdvance = true
            val tried = runCatching { compose.onNodeWithTag(listTag).performScrollToNode(hasContentDescription(title)) }
            compose.mainClock.autoAdvance = false
            tried.isSuccess
        }
        return compose.onAllNodesWithContentDescription(title).fetchSemanticsNodes().first().config.getOrNull(SemanticsProperties.StateDescription)
    }

    /** Scrolls a list to the first of its items that says [text]. */
    private fun scrollToText(listTag: String, text: String) {
        waitForTag(listTag)
        waitFor {
            compose.mainClock.autoAdvance = true
            val tried = runCatching { compose.onNodeWithTag(listTag).performScrollToNode(hasText(text, substring = true)) }
            compose.mainClock.autoAdvance = false
            tried.isSuccess
        }
    }

    /** The text a node shows. It may be part of something that is tapped as a whole, so it is looked for among the parts. */
    private fun textOf(tag: String): String =
        compose.onAllNodesWithTag(tag, useUnmergedTree = true).onFirst().fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString { it.text }

    /** What is typed into a field. */
    private fun inputOf(tag: String): String = compose.onAllNodesWithTag(tag).onFirst().fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()

    /** Where a node is on the screen. */
    private fun boundsOf(tag: String) = compose.onAllNodesWithTag(tag).onFirst().fetchSemanticsNode().boundsInRoot

    private fun screenWidth(): Float {
        var width = 0
        scenario!!.onActivity { width = it.window.decorView.width }
        return width.toFloat()
    }

    /** A swipe back from the [edge] of the screen that has come as far as [progress], with the finger still down. */
    private fun swipeBack(edge: Int, progress: Float) {
        val width = screenWidth()
        val x = if (edge == BackEventCompat.EDGE_RIGHT) width - 4f else 4f
        val moved = if (edge == BackEventCompat.EDGE_RIGHT) -width * progress else width * progress
        // One step a frame, as a finger gives them.
        scenario!!.onActivity { it.onBackPressedDispatcher.dispatchOnBackStarted(BackEventCompat(x, 900f, 0f, edge)) }
        pause()
        scenario!!.onActivity { it.onBackPressedDispatcher.dispatchOnBackProgressed(BackEventCompat(x + moved / 2, 900f, progress / 2, edge)) }
        pause()
        scenario!!.onActivity { it.onBackPressedDispatcher.dispatchOnBackProgressed(BackEventCompat(x + moved, 900f, progress, edge)) }
        pause()
    }

    /** The finger leaves the screen past the point where the swipe counts. */
    private fun letGo() {
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    /** The finger goes back to the edge it came from, and the swipe does not count. */
    private fun takeSwipeBack() {
        scenario!!.onActivity { it.onBackPressedDispatcher.dispatchOnBackCancelled() }
        settle()
    }

    /** The app goes to the background and comes back, as it does when the reader looks at something else for a while. */
    private fun comeBack() {
        scenario!!.moveToState(Lifecycle.State.STARTED)
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        settle()
    }

    /** A long press with a finger on the first node [title] names. */
    private fun longPress(title: String) {
        waitFor { compose.onAllNodesWithContentDescription(title).fetchSemanticsNodes().isNotEmpty() }
        pause()
        compose.mainClock.autoAdvance = true
        compose.onAllNodesWithContentDescription(title).onFirst().performTouchInput { longClick() }
        compose.mainClock.autoAdvance = false
        pause()
    }

    /** The names of what a screen reader can do with the first node [title] names, beyond tapping it. */
    private fun actionsOf(title: String): List<String> =
        compose.onAllNodesWithContentDescription(title).onFirst().fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label }

    /** Does what a screen reader offers by [label] on the first node [title] names. */
    private fun doAction(title: String, label: String) {
        val action = compose.onAllNodesWithContentDescription(title).onFirst().fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == label }
        scenario!!.onActivity { action.action() }
        pause()
    }

    /** The same picture at night and by day. */
    private fun shotInBothLights(name: String) {
        for ((theme, light) in listOf("ember" to "dark", "paper" to "light")) {
            appDoes { container.settings.setTheme(theme) }
            shot("${name}_$light")
        }
    }

    /** Whether a box or a switch is on, off or, for a box, half. */
    private fun ticked(tag: String): ToggleableState = compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.ToggleableState]
    /** The words of something that is tapped as a whole. */
    private fun wordsOf(tag: String): String = compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }

    private fun isOff(tag: String): Boolean = SemanticsProperties.Disabled in compose.onNodeWithTag(tag).fetchSemanticsNode().config

    /** Waits for something in an open dialog, which is laid out again only when somebody asks for it (see [layOutDialog]). */
    private fun waitInDialog(condition: () -> Boolean) = waitFor {
        compose.layOutDialog()
        condition()
    }

    /** Taps something in an open dialog. */
    private fun tapInDialog(tag: String) {
        waitInDialog { hasTag(tag) }
        settle()
        compose.onNodeWithTag(tag).performClick()
        settle()
    }

    /** Puts the sheet that came up from below away, the way a screen reader does. */
    private fun closeSheet() {
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).onFirst().performSemanticsAction(SemanticsActions.Dismiss)
        waitFor { compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).fetchSemanticsNodes().isEmpty() }
        settle()
    }

    /** Begins to choose several books by the card of the shelf. */
    private fun beginChoosing() {
        waitForTag("addBook")
        tap("menuSelect")
        waitForTag("selectBar")
        settle()
    }

    /** Taps a book while books are being chosen, and waits until [count] of them are. */
    private fun choose(title: String, count: Int) {
        openBook(title)
        waitFor { textOf("selectCount") == "$count ausgewählt" }
    }

    /** A book as it stands on the shelf of the app's account, seen from a friend's phone. */
    private fun Phone.onMyShelf(me: String, title: String) = runBlocking { social.friendBooks(me).first().first { it.title == title } }

    /** A friend's phone, reduced to its data layer. */
    private inner class Friend(name: String) {
        val db = AppDatabase.inMemory(app)
        val settings = SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "$name.preferences_pb") })
        val social = SocialRepository(db, settings)
        init { runBlocking { settings.setProfileName(name) } }
    }

    // ---- tests ----

    @Test fun firstStartLeadsToAnEmptyShelf() {
        start(onboarded = false)
        waitForTag("onboarding")
        shot("01_onboarding_welcome")
        tap("onboardingNext")
        waitForText("Wie soll es aussehen?")
        shot("02_onboarding_theme")
        tap("onboardingNext")
        tap("startEmpty")
        waitForText("Dein Regal ist noch leer")
        shot("03_empty_shelf")
        assertTrue(settingsNow().onboarded)
    }

    @Test fun addABookByHandAndFillInEverything() {
        start()
        tap("addBook")
        shot("10_add_sheet")
        tap("addManual")
        type("fieldTitle", "Die Wand")
        type("fieldAuthors", "Marlen Haushofer")
        tap("format_HARDCOVER")
        scrollTo("fieldPages")
        type("fieldPages", "288")
        scrollTo("fieldDescription")
        type("fieldDescription", "Eine Frau, allein hinter einer unsichtbaren Wand.")
        shot("11_manual_entry")
        tap("saveBook")

        // The new book opens straight away.
        waitForTag("bookOverview")
        waitForText("Die Wand")
        var saved = book("Die Wand")
        assertEquals("Marlen Haushofer", saved.authors)
        assertEquals(288, saved.pageCount)
        assertEquals(BookFormat.HARDCOVER, saved.format)
        assertEquals("Eine Frau, allein hinter einer unsichtbaren Wand.", saved.description)
        assertEquals(Ownership.OWNED, saved.ownership)

        // List, stars, spice.
        tap("status_READ")
        tap("star4")
        tap("spice3")
        waitFor { book("Die Wand").let { it.status == ReadingStatus.READ && it.rating == 4f && it.spice == 3 } }
        saved = book("Die Wand")
        assertEquals(Dates.today(), saved.finishedOn)
        tap("star4")
        waitFor { book("Die Wand").rating == 3.5f }

        // Review text saves itself.
        scrollListTo("bookOverview", "review")
        type("review", "Still und stark.")
        waitFor { book("Die Wand").review == "Still und stark." }
        shot("12_book_rated")

        // Ownership: borrowed from someone. The offer to take the move to "read" back lies over
        // the bottom of the page for a few seconds, and a tap there would land on it.
        waitFor { !hasText("Rückgängig") }
        scrollListTo("bookOverview", "own_BORROWED")
        tap("own_BORROWED")
        scrollListTo("bookOverview", "borrowedFrom")
        type("borrowedFrom", "Clara")
        waitFor { book("Die Wand").let { it.ownership == Ownership.BORROWED && it.borrowedFrom == "Clara" } }
        assertTrue(!book("Die Wand").availableToLend)
        shot("13_book_ownership")
    }

    @Test fun searchSuggestsWhileTypingAndAddsTheBook() {
        start()
        tap("addBook")
        tap("addSearch")
        type("searchField", "der vorl")
        waitForText("Vorschläge")
        waitForText("Der Vorleser")
        // The half-typed word was sent as a suggestion query.
        assertEquals("der vorl" to true, FakeCatalogue.queries.last())
        shot("20_search_suggestions")

        tapText("Der Vorleser")
        waitForTag("previewSheet")
        // The blurb is fetched in the background once the preview is open.
        waitForText("Sie ist reizbar")
        shot("21_search_preview")
        tap("pick_WISHLIST")
        tap("confirmAdd")

        waitForTag("bookOverview")
        val added = book("Der Vorleser")
        assertEquals("9783257229530", added.isbn)
        assertEquals(206, added.pageCount)
        assertEquals(BookFormat.PAPERBACK, added.format)
        assertEquals(ReadingStatus.WISHLIST, added.status)
        assertEquals(Ownership.NOT_OWNED, added.ownership)
        assertTrue(added.description.startsWith("Sie ist reizbar"))
    }

    @Test fun anOldBookWithoutCodeCanBeTypedInFromTheSearch() {
        start()
        tap("addBook")
        tap("addSearch")
        type("searchField", "Ein vergessenes Buch von 1890")
        waitForText("Nichts gefunden")
        tap("manualEntry")
        // The title carries over into the form.
        waitForText("Ein vergessenes Buch von 1890")
        tap("saveBook")
        waitForTag("bookOverview")
        assertNotNull(books().firstOrNull { it.title == "Ein vergessenes Buch von 1890" })
    }

    @Test fun typedIsbnOnTheScanScreenFindsTheBook() {
        start()
        tap("addBook")
        tap("addScan")
        shot("30_scan_screen")
        type("isbnField", "978-3-257-22953-0")
        tap("isbnLookup")
        waitForTag("previewSheet")
        waitForText("Der Vorleser")
        shot("31_scan_result")
        tap("confirmAdd")
        waitForTag("scanAdded")
        assertEquals("9783257229530", book("Der Vorleser").isbn)

        // Scanning the same code again recognises the book instead of adding it twice.
        type("isbnField", "9783257229530")
        tap("isbnLookup")
        waitForText("Bereits in deiner Bibliothek")
        assertEquals(1, books().size)
    }

    @Test fun shelfCanBeShownAsCoversSpinesOrList() {
        start(samples = true)
        waitForTag("coverShelf")
        shot("40_shelf_covers")
        appDoes { container.settings.setViewMode(ViewMode.SPINES) }
        waitForTag("spineShelf")
        shot("41_shelf_spines")
        appDoes { container.settings.setViewMode(ViewMode.LIST) }
        waitForTag("bookList")
        shot("42_shelf_list")
        tap("tabLists")
        waitForTag("list_NONE")
        shot("43_lists")
        // A standard list opens on the shelf with only its books.
        tap("list_WISHLIST")
        waitForTag("bookList")
        waitForText("2 Bücher")
        waitForText("Jane Eyre")
        settle()
        assertTrue(compose.onAllNodesWithText("Dracula").fetchSemanticsNodes().isEmpty())
    }

    // Dialogs with text fields never report "idle" when Robolectric emulates a phone sized
    // screen (a bare Compose dialog shows the same), so these flows run at its default size.
    @Config(sdk = [35], qualifiers = "de")
    @Test fun ownListsCanBeCreatedAndFilled() {
        start(samples = true)
        tap("tabLists")
        waitForTag("list_NONE")
        scrollListTo("lists", "newList")
        tap("newList")
        type("nameField", "Ferienlektüre")
        tapText("Speichern")
        waitFor { runBlocking { container.library.shelves.first() }.size == 1 }
        val shelf = runBlocking { container.library.shelves.first().single() }
        assertEquals("Ferienlektüre", shelf.name)
        runBlocking { container.library.setOnShelf(book("Dracula").id, shelf.id, true) }

        // Opening the list shows only its books on the shelf.
        scrollListTo("lists", "list_custom_${shelf.id}")
        tap("list_custom_${shelf.id}")
        waitFor { compose.onAllNodesWithContentDescription("Dracula").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(compose.onAllNodesWithContentDescription("Faust").fetchSemanticsNodes().isEmpty())
        waitForText("1 Buch")
    }

    @Test fun aBookBeingReadShowsItsProgress() {
        start(samples = true)
        openBook("Der Prozess")
        waitForTag("bookOverview")
        waitForTag("logSession")
        shot("50_book_reading")
        // The timer is one small button on the reading tab, not a headline of the book page.
        assertTrue(compose.onAllNodesWithTag("openTimer").fetchSemanticsNodes().isEmpty())
        tap("bookTabReading")
        waitForTag("openTimer")
        shot("51_book_reading_tab")
        tap("openTimer")
        waitForText("Lese-Timer")
    }

    @Config(sdk = [35], qualifiers = "de")
    @Test fun loggingASessionMovesTheBookmark() {
        runBlocking { container.library.addBook(SampleBooks.create(Dates.today()).first { it.title == "Der Prozess" }) }
        start()
        openBook("Der Prozess")
        waitForTag("bookOverview")
        scrollListTo("bookOverview", "logSession")
        tap("logSession")
        type("sessionTo", "180")
        type("sessionMinutes", "90")
        tap("sessionSave")
        waitFor { book("Der Prozess").currentPage == 180 }
        val sessions = runBlocking { container.library.sessionsOf(book("Der Prozess").id).first() }
        assertEquals(120, sessions.single().startPage)
        assertEquals(180, sessions.single().endPage)
        assertEquals(90f, sessions.single().minutes)
        tap("bookTabReading")
        waitForText("120 bis 180")

        // Reading to the last page finishes the book.
        tap("bookTabOverview")
        scrollListTo("bookOverview", "logSession")
        tap("logSession")
        type("sessionTo", "256")
        tap("sessionSave")
        waitFor { book("Der Prozess").status == ReadingStatus.READ }
        assertEquals(Dates.today(), book("Der Prozess").finishedOn)
    }

    @Test fun sharedTextBecomesAQuote() {
        runBlocking { container.library.addBook(Book(title = "Momo", authors = "Michael Ende")) }
        start(intent = shareIntentOf("Zeit ist Leben. Und das Leben wohnt im Herzen."))
        waitForTag("quoteText")
        waitForText("Zeit ist Leben")
        tap("pickBook")
        tap("pick_book_${book("Momo").id}")
        type("quotePage", "57")
        shot("60_quote_editor")
        tap("saveQuote")
        waitFor { runBlocking { container.library.quotes.first() }.isNotEmpty() }
        val quote = runBlocking { container.library.quotes.first() }.single()
        assertEquals("Zeit ist Leben. Und das Leben wohnt im Herzen.", quote.quote.text)
        assertEquals(57, quote.quote.page)
        assertEquals("Momo", quote.bookTitle)
    }

    private val oldRequestFile =
        """{"app":"shelfmark","v":1,"type":"lend_request","request":{"requestId":"req-1","bookId":1,"bookTitle":"Dune","fromId":"b","fromName":"Ben","toId":"a","note":"Für die Ferien?","createdAt":5}}"""

    @Test fun aShelfFromAFileCanBeLookedAtButBorrowingNeedsAccounts() {
        appDoes { container.settings.setProfileName("Ben") }
        val anna = Friend("Anna")
        runBlocking {
            anna.db.books().insert(Book(title = "Dune", authors = "Frank Herbert", status = ReadingStatus.READ, rating = 5f, spice = 1, review = "Sand überall."))
            anna.db.books().insert(Book(title = "Emma", authors = "Jane Austen", lentTo = "Clara"))
        }
        val libraryFile = ShareCodec.encode(runBlocking { anna.social.exportLibrary(includeStatus = true, includeRatings = true) })

        // Anna's library file arrives.
        start(intent = shareIntentOf(libraryFile))
        waitForTag("importDialog")
        waitForText("Die Bibliothek von Anna wurde importiert: 2 Bücher.")
        shot("70_library_imported")
        tap("importAction")
        waitForTag("friendTab")
        shot("71_friend_shelf")

        // Her rating is visible. Asking for the book is not on offer: a loan lives on the server, between two accounts.
        openBook("Dune")
        waitForTag("friendBookSheet")
        waitForText("Anna besitzt dieses Buch")
        waitForText("Sand überall.")
        waitForTag("cannotAsk")
        waitForText("Ausleihen geht von Konto zu Konto. Dieses Regal kam als Datei.")
        assertTrue(!hasTag("askToBorrow"))
        shot("72_friend_book")
        // The book can still be put on the wishlist.
        tapText("Auf meine Wunschliste")
        waitFor { books().singleOrNull()?.status == ReadingStatus.WISHLIST }
        assertEquals(Ownership.NOT_OWNED, book("Dune").ownership)
        assertTrue(loans().isEmpty())
    }

    @Test fun myShelfGoesOutAsAFileAndAnOldRequestIsCalledWhatItIs() {
        runBlocking {
            container.settings.setProfileName("Anna")
            container.library.addBook(Book(title = "Dune", authors = "Frank Herbert"))
        }
        start()
        tap("tabFriends")
        waitForText("Meine Bibliothek teilen")
        // The loans are where the borrow requests were.
        waitForTag("allLoans")
        waitForText("Ausleihen")
        shot("80_friends")
        clearShared()
        tap("shareLibrary")
        val libraryFile = lastSharedFile()

        // Ben opens my library and sees what could be borrowed.
        val ben = Friend("Ben")
        val imported = runBlocking { ben.social.import(libraryFile) } as ImportResult.LibraryImported
        assertEquals("Anna", imported.name)
        val dune = runBlocking { ben.social.friendBooks(imported.friendId).first() }.single()
        assertTrue(dune.available)

        // His phone still has the version from before the loans, and sends a borrow request as a file.
        // It is not mistaken for something else, and nothing comes of it.
        scenario!!.onActivity { it.deliver(shareIntentOf(oldRequestFile)) }
        waitForTag("importDialog")
        waitForText("Diese Datei stammt aus einer älteren Version von Shelfmark. Ausleihen geht jetzt von Konto zu Konto, ohne Dateien.")
        shot("81_old_request_file")
        tapText("OK")
        assertEquals("", book("Dune").lentTo)
        scrollListTo("friends", "allLoans")
        tap("allLoans")
        waitForTag("loans")
        waitForText("Noch keine Ausleihen")
    }

    @Test fun statisticsGoalsQuotesAndSettingsScreens() {
        val samples = SampleBooks.create(Dates.today())
        // Early in a year some of them were read in the one before, and a goal for the year does not count those.
        val year = LocalDate.now().year
        val read = samples.count { it.status == ReadingStatus.READ && LocalDate.ofEpochDay(it.finishedOn!!).year == year }
        runBlocking {
            samples.forEach { container.library.addBook(it) }
            val prozess = book("Der Prozess")
            val now = System.currentTimeMillis()
            container.database.sessions().insert(ReadingSession(bookId = prozess.id, startedAt = now - 2 * 86_400_000L, startPage = 0, endPage = 60, minutes = 75f))
            container.database.sessions().insert(ReadingSession(bookId = prozess.id, startedAt = now - 86_400_000L, startPage = 60, endPage = 120, minutes = 80f))
            container.library.saveGoal(Goal(kind = GoalKind.BOOKS, target = 12, startDay = 0, endDay = 0, repeat = GoalRepeat.YEARLY))
            container.library.saveQuote(Quote(bookId = prozess.id, text = "Jemand musste Josef K. verleumdet haben.", page = 7))
        }
        start()
        tap("tabStats")
        waitForTag("stats")
        waitForText("Ziel: 12 Bücher")
        shot("90_stats")
        scrollTo("openGoals")
        tap("openGoals")
        waitForTag("goalCard")
        waitForText("$read von 12 Bücher")
        shot("91_goals")
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        tap("tabQuotes")
        waitForText("Jemand musste Josef K. verleumdet haben.")
        shot("92_quotes")

        tap("tabLibrary")
        tap("openSettings")
        waitForTag("lang_de")
        shot("93_settings")
        tap("theme_paper")
        waitFor { settingsNow().theme == "paper" }
        tap("theme_ember")
        waitFor { settingsNow().theme == "ember" }
        shot("94_settings_ember_theme")
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitForTag("coverShelf")
        shot("95_shelf_ember_theme")
    }

    @Config(sdk = [35], qualifiers = "de")
    @Test fun aGoalCanBeSetInTheDialog() {
        start()
        tap("tabStats")
        scrollTo("openGoals")
        tap("openGoals")
        tap("newGoal")
        tap("goalKind_PAGES")
        tap("goalRepeat_WEEKLY")
        tap("goalSave")
        waitFor { runBlocking { container.library.goals.first() }.isNotEmpty() }
        val goal = runBlocking { container.library.goals.first() }.single()
        assertEquals(GoalKind.PAGES, goal.kind)
        assertEquals(GoalRepeat.WEEKLY, goal.repeat)
        assertEquals(12, goal.target)
        waitForTag("goalCard")
    }

    @Test fun calendarRecapAndMilestones() {
        runBlocking {
            SampleBooks.create(Dates.today()).forEach { container.library.addBook(it) }
            val prozess = book("Der Prozess")
            val now = System.currentTimeMillis()
            container.database.sessions().insert(ReadingSession(bookId = prozess.id, startedAt = now - 86_400_000L, startPage = 0, endPage = 60, minutes = 75f))
            container.database.sessions().insert(ReadingSession(bookId = prozess.id, startedAt = now, startPage = 60, endPage = 120, minutes = 80f))
            container.library.savePurchase(Purchase(bookId = prozess.id, day = Dates.today(), price = 14.9, currency = "CHF", store = "Buchhandlung"))
        }
        start()
        tap("tabStats")
        waitForTag("stats")
        tap("openCalendar")
        waitForTag("calendar")
        shot("96_calendar")
        tap("day_${java.time.LocalDate.now().dayOfMonth}")
        waitForTag("dayCard")
        waitForText("60 Seiten")
        waitForText("Der Prozess")
        shot("97_calendar_day")
        // The way back puts the slip of the day away first.
        back()
        assertFalse(hasTag("dayCard"))
        back()

        tap("openRecap")
        waitForTag("recap")
        // What was spent on books this month shows up too.
        waitForText("14,90 CHF")
        shot("98_recap_month")
        tap("recapYear")
        waitForText(java.time.LocalDate.now().year.toString())
        shot("99_recap_year")
        back()

        tap("openMilestones")
        waitForTag("milestones")
        waitForTag("milestone_BOOKS")
        // What comes next can be seen by the seals, and is told to whoever cannot see them.
        waitFor { compose.onAllNodes(hasStateDescription("Nächster Meilenstein: 10")).fetchSemanticsNodes().isNotEmpty() }
        shot("100_milestones")
    }

    @Config(sdk = [35], qualifiers = "de")
    @Test fun aPurchaseIsWrittenDown() {
        runBlocking { container.library.addBook(SampleBooks.create(Dates.today()).first { it.title == "Der Prozess" }) }
        start()
        openBook("Der Prozess")
        waitForTag("bookOverview")
        scrollListTo("bookOverview", "addPurchase")
        tap("addPurchase")
        type("purchasePrice", "24,90")
        type("purchaseStore", "Orell Füssli")
        tap("purchaseSave")
        waitFor { runBlocking { container.library.purchases.first() }.isNotEmpty() }
        val purchase = runBlocking { container.library.purchases.first() }.single()
        assertEquals(24.9, purchase.price, 0.001)
        assertEquals("Orell Füssli", purchase.store)
        assertEquals(Dates.today(), purchase.day)
        assertEquals(book("Der Prozess").id, purchase.bookId)
        waitForText("Orell Füssli")
    }

    @Config(sdk = [35], qualifiers = "de")
    @Test fun aThemeOfMyOwn() {
        start(samples = true)
        tap("openSettings")
        scrollTo("newTheme")
        tap("newTheme")
        type("themeName", "Moor")
        tap("colourAccent")
        retype("colourHex", "#7BC47F")
        tap("colourOk")
        tap("themeSave")
        waitFor { settingsNow().customThemes.isNotEmpty() }
        val settings = settingsNow()
        val theme = settings.customThemes.single()
        assertEquals("Moor", theme.name)
        assertEquals(0xFF7BC47F.toInt(), theme.accent)
        // A new theme is put on right away.
        waitFor { settingsNow().theme == theme.key }
        waitForText("Moor")
    }

    @Test fun aGoodreadsListIsImported() {
        runBlocking { container.library.addBook(Book(title = "Dune", authors = "Frank Herbert", review = "Meine Worte")) }
        val file = File(folder.root, "goodreads_library_export.csv")
        file.writeText(AppFlowTest::class.java.getResource("/fixtures/goodreads_export.csv")!!.readText())
        start(Intent(app, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setDataAndType(android.net.Uri.fromFile(file), "text/csv"))
        waitForTag("importBooksDialog")
        waitForText("Import aus Goodreads")
        waitForText("2 neue Bücher")
        waitForText("1 Buch ist schon da")
        shot("101_import_goodreads")
        tap("importConfirm")
        waitFor { books().size == 3 }
        waitForText("Import abgeschlossen")
        waitForText("2 Bücher hinzugefügt")
        assertEquals("Meine Worte", book("Dune").review)
        assertEquals("9780441172719", book("Dune").isbn)
        assertEquals(ReadingStatus.WISHLIST, book("Der Vorleser").status)
        assertEquals(setOf("favorites", "sci-fi"), runBlocking { container.library.shelves.first() }.map { it.name }.toSet())
    }

    private val benEmail = "ben@shelfmark.test"
    private val benPassword = "geheim-ben"

    /** The account of the app itself, where a test does not care about signing up through the screens. */
    private val myEmail = "ich@shelfmark.test"
    private val myPassword = "geheim-ich"

    @Test fun friendsFindEachOtherThroughTheirAccounts() {
        useServer()
        appDoes {
            container.settings.setProfileName("Ben")
            container.library.addBook(Book(title = "Dune", authors = "Frank Herbert"))
        }
        // Anna is on another phone, with an account on the same server.
        val anna = Phone(app, folder, "Anna", fakeServer, serverConfig)
        runBlocking {
            anna.library.addBook(Book(title = "Emma", authors = "Jane Austen", status = ReadingStatus.READ, rating = 4.5f, review = "Ganz wunderbar.", lendable = true))
            anna.join()
        }
        try {
            start()
            // Opening the app checks in with the server, signed in or not, and says nothing about anybody.
            waitFor { fakeServer.calls["shelfmark_ping"] == 1 }
            assertTrue(!fakeServer.hasAccount(benEmail))

            tap("tabFriends")
            waitForTag("accountCard")
            waitForText("Mit einem Konto")
            shot("83_friends_account")
            type("accountEmail", benEmail)
            type("accountPassword", benPassword)
            tap("signUp")
            waitForTag("friendCode")
            // The code shows as soon as the server knows me. The first exchange runs a moment longer.
            waitFor { !container.server.status.value.running && settingsNow().lastSyncAt > 0 }
            val myCode = settingsNow().friendCode
            assertEquals(10, myCode.length)
            waitForText(myCode.chunked(5).joinToString("-"))
            // The library went to the account with it.
            assertEquals(1L, fakeServer.revisionOf(benEmail))
            shot("84_friends_connected")
            // As whom, stands on the card of the page.
            pullCard("tabFriends")
            waitForText("Angemeldet als $benEmail")

            // Anna types in my code. I do nothing but look again.
            assertEquals("Ben", runBlocking { anna.server.addFriend(myCode) }.getOrThrow())
            tap("syncNow")
            waitFor { runBlocking { container.social.friends.first() }.firstOrNull()?.friend?.online == true }
            tap("tabFriends")
            waitFor { !hasTag("pulledCard") }
            scrollListTo("friends", "friendCard")
            // That she is one through the server is part of the card, which reads as one thing to a screen reader.
            waitFor { compose.onAllNodesWithTag("friendOnline", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            waitForText("Anna")
            shot("85_friend_online")

            // Her shelf is there, and asking for a book needs no messenger.
            tap("friendCard")
            waitForTag("friendTab")
            openBook("Emma")
            waitForTag("friendBookSheet")
            waitForText("Ganz wunderbar.")
            clearShared()
            tap("askToBorrow")
            waitFor { fakeServer.loanStatesOf(anna.email) == listOf("asked") }
            assertTrue(File(app.cacheDir, "shared").listFiles().isNullOrEmpty())
            waitForTag("loanState")
            waitForText("Warte auf Anna.")

            // Anna says yes on her phone, and the answer shows up here by itself.
            val asked = runBlocking { anna.server.sync() } as SyncResult.Done
            assertEquals("Ben", asked.news.single().loan.peerName)
            assertNull(runBlocking { anna.server.loanAct(asked.news.single().loan.id, LoanAction.AGREE) })
            // Not runBlocking: the app may be in the middle of a sync of its own, which needs this very thread to go on.
            lookAtServer()
            waitFor { loans().singleOrNull()?.state == LoanState.AGREED }
            waitForText("Anna hat Ja gesagt. Das Buch ist für dich reserviert.")
        } finally {
            anna.close()
        }
    }

    @Config(sdk = [35], qualifiers = "de")
    @Test fun aFriendIsAddedByCode() {
        useServer()
        val anna = Phone(app, folder, "Anna", fakeServer, serverConfig)
        appDoes {
            container.settings.setProfileName("Ben")
            anna.library.addBook(Book(title = "Emma", authors = "Jane Austen"))
            anna.join()
            container.server.signUp(benEmail, benPassword)
        }
        try {
            start()
            tap("tabFriends")
            scrollTo("addFriend")
            tap("addFriend")
            // A code nobody has is answered in plain words, and the dialog stays.
            type("friendCodeField", "zzzzz-zzzzz")
            tap("friendCodeAdd")
            waitForTag("friendCodeProblem")
            waitForText("Diesen Code hat niemand")
            retype("friendCodeField", runBlocking { anna.settings.current() }.friendCode.lowercase())
            tap("friendCodeAdd")
            // The friend row appears first, the mark that it came through the server a moment later.
            waitFor { runBlocking { container.social.friends.first() }.singleOrNull()?.friend?.online == true }
            val friend = runBlocking { container.social.friends.first() }.single()
            assertEquals("Anna", friend.friend.name)
            assertTrue(friend.friend.online)
            assertEquals(1, friend.bookCount)
            waitFor { org.robolectric.shadows.ShadowToast.getTextOfLatestToast() == "Du und Anna seid jetzt befreundet" }
        } finally {
            anna.close()
        }
    }

    @Test fun signingInGoesWrongInPlainWordsAndRightWithoutFuss() {
        useServer()
        fakeServer.confirmEmail = true
        start()
        tap("tabFriends")
        // A new account on a server that wants the address confirmed: say so, sign nobody in.
        type("accountEmail", benEmail)
        type("accountPassword", benPassword)
        tap("signUp")
        waitForTag("accountNotice")
        waitForText("Öffne den Link in der Mail")
        assertTrue(!settingsNow().signedIn)
        // Signing in before that link was opened.
        tap("signIn")
        waitForTag("accountProblem")
        waitForText("Bestätige zuerst deine Adresse")
        // The link was opened. A wrong password first, then the right one.
        fakeServer.confirm(benEmail)
        retype("accountPassword", "falsches-passwort")
        tap("signIn")
        waitForText("E-Mail oder Passwort stimmt nicht.")
        retype("accountPassword", benPassword)
        tap("signIn")
        waitForTag("onlineCard")
        waitFor { settingsNow().signedIn }
        // Asking for a new password needs nothing but the address.
        waitFor { fakeServer.calls["signup"] == 1 }
    }

    @Test fun aServerThatMaySendNoMoreMailsSaysSoInsteadOfBlamingTheReader() {
        useServer()
        fakeServer.confirmEmail = true
        fakeServer.mailsSpent = true
        start(onboarded = false)
        waitForTag("onboarding")
        type("accountEmail", benEmail)
        type("accountPassword", benPassword)
        tap("signUp")
        waitForTag("accountProblem")
        waitForText("Der Server hat alle Mails verschickt, die er im Moment darf. Das liegt nicht an dir.")
        assertTrue(compose.onAllNodesWithText("Zu viele Versuche", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(!fakeServer.hasAccount(benEmail))
        // An hour later, or with confirmation switched off on the server, the same tap works.
        fakeServer.mailsSpent = false
        fakeServer.confirmEmail = false
        tap("signUp")
        waitFor { settingsNow().signedIn }
    }

    @Test fun comingBackFromTheConfirmationMailSignsInWithoutAnotherTap() {
        useServer()
        fakeServer.confirmEmail = true
        start()
        tap("tabFriends")
        type("accountEmail", benEmail)
        type("accountPassword", benPassword)
        tap("signUp")
        waitForTag("accountNotice")
        waitForText("komm dann hierher zurück")
        // The link in the mail leads to the page of the website that says "confirmed".
        assertEquals("https://shelfmark.example/confirmed", fakeServer.returnTo)
        // Away to the mail and back, but the link was not opened yet: nothing happens, and nothing is complained about.
        scenario!!.moveToState(Lifecycle.State.STARTED)
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        waitFor { (fakeServer.calls["token"] ?: 0) >= 1 }
        settle()
        assertTrue(!settingsNow().signedIn)
        assertTrue(compose.onAllNodesWithTag("accountProblem").fetchSemanticsNodes().isEmpty())
        waitForTag("accountNotice")
        // The link was opened. Coming back is all it takes.
        fakeServer.confirm(benEmail)
        scenario!!.moveToState(Lifecycle.State.STARTED)
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        waitFor { settingsNow().signedIn }
        waitForTag("onlineCard")
        assertEquals(benEmail, settingsNow().accountEmail)
    }

    @Test fun anAccountWithBooksMeetsADeviceWithBooks() {
        useServer()
        val anna = Phone(app, folder, "Anna", fakeServer, serverConfig)
        runBlocking {
            SampleBooks.create(Dates.today()).forEach { container.library.addBook(it) }
            anna.library.addBook(Book(title = "Emma", authors = "Jane Austen"))
            anna.library.addBook(Book(title = "Persuasion", authors = "Jane Austen"))
            anna.join()
        }
        try {
            start()
            tap("tabFriends")
            type("accountEmail", anna.email)
            type("accountPassword", anna.password)
            tap("signIn")
            // They were never the same library, so the app does not guess.
            waitForTag("chooseLibrary")
            waitForText("Bücher auf deinem Konto: 2, auf diesem Gerät: 10.")
            shot("86_which_library")
            assertEquals(10, books().size)
            tap("chooseAccount")
            waitFor { books().size == 2 }
            assertEquals(setOf("Emma", "Persuasion"), books().map { it.title }.toSet())
            // The name of the account came along, and signing out is in the settings.
            waitFor { settingsNow().profileName == "Anna" }
            tap("tabLibrary")
            tap("openSettings")
            scrollTo("signOut")
            waitForText("Angemeldet als ${anna.email}")
            // Privacy notice and imprint are one tap away.
            scrollTo("openImprint")
            tap("openImprint")
            waitFor { shadowOf(app).peekNextStartedActivity() != null }
            assertEquals("https://shelfmark.example/de/impressum", shadowOf(app).nextStartedActivity.dataString)
            scrollTo("signOut")
            // The two settings that only made things harder are gone.
            assertTrue(compose.onAllNodesWithTag("googleKey").fetchSemanticsNodes().isEmpty())
            assertTrue(compose.onAllNodesWithTag("ownServer").fetchSemanticsNodes().isEmpty())
            tap("signOut")
            waitFor { !settingsNow().signedIn }
            // Signed out, the books are still here.
            assertEquals(2, books().size)
        } finally {
            anna.close()
        }
    }

    @Test fun theLibraryThatLostTheChoiceCanBeHadBack() {
        useServer()
        val anna = Phone(app, folder, "Anna", fakeServer, serverConfig)
        runBlocking {
            SampleBooks.create(Dates.today()).forEach { container.library.addBook(it) }
            anna.library.addBook(Book(title = "Emma", authors = "Jane Austen"))
            anna.join()
        }
        try {
            start()
            tap("tabFriends")
            type("accountEmail", anna.email)
            type("accountPassword", anna.password)
            tap("signIn")
            waitForTag("chooseLibrary")
            // The dialog no longer claims to know that the two were never the same, and it says what happens to the loser.
            assertFalse(hasText("Es war nie dieselbe Bibliothek"))
            waitForText("Eine Bibliothek, die ersetzt wird, bleibt als Backup auf diesem Gerät, du findest sie in den Einstellungen.")
            tap("chooseAccount")
            waitFor { books().size == 1 }

            // The ten books that were here are in the settings, as a backup to bring back.
            tap("tabLibrary")
            tap("openSettings")
            scrollTo("replacedLibrary")
            waitForText("Eine Bibliothek, die ersetzt wurde, als du gewählt hast, welche gilt, wird hier beiseitegelegt")
            // It says whose library it was.
            waitForText("Bibliothek dieses Geräts, beiseitegelegt am")
            shot("87_replaced_library")
            tap("replacedLibrary")
            waitForTag("restoreConfirm")
            tap("restoreConfirm")
            waitFor { books().size == 10 }
            assertTrue(books().any { it.title == "Der Prozess" })
        } finally {
            anna.close()
        }
    }

    @Test fun anAccountAndADeviceArePutTogether() {
        useServer()
        val anna = Phone(app, folder, "Anna", fakeServer, serverConfig)
        runBlocking {
            SampleBooks.create(Dates.today()).forEach { container.library.addBook(it) }
            anna.library.addBook(Book(title = "Emma", authors = "Jane Austen"))
            // A book both have. The account's copy has stars, the phone's has the progress of the sample.
            anna.library.addBook(Book(title = "Der Prozess", authors = "Franz Kafka", rating = 4.5f))
            anna.join()
            // The phone's copy is the one that was changed last: a line was added to it just now.
            container.library.modify(book("Der Prozess").id) { it.copy(tags = "Klassiker") }
        }
        try {
            val here = book("Der Prozess")
            start()
            tap("tabFriends")
            type("accountEmail", anna.email)
            type("accountPassword", anna.password)
            tap("signIn")
            waitForTag("chooseLibrary")
            waitForText("Führe beide zusammen oder mach mit einer weiter.")
            // The answer that loses nothing stands first.
            fun top(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.top
            assertTrue(top("chooseMerge") < top("chooseAccount") && top("chooseAccount") < top("chooseDevice"))
            shot("86_which_library_three_answers")
            tap("chooseMerge")
            // Ten here, two there, one of them the same book: eleven.
            waitFor { books().size == 11 }
            waitFor { latestToast() == "Beide Bibliotheken sind jetzt eine: 11 Bücher." }
            val one = books().single { it.title == "Der Prozess" }
            // The phone's copy was changed last and stays, with the stars it lacked.
            assertEquals(here.currentPage, one.currentPage)
            assertEquals(here.status, one.status)
            assertEquals(4.5f, one.rating)
            // The account got the same, and neither library was thrown away to get there.
            runBlocking { anna.server.sync() }
            assertEquals(books().map { it.title }.sorted(), runBlocking { anna.titles() })
            tap("tabLibrary")
            tap("openSettings")
            scrollTo("historySection")
            waitForText("Bibliothek des Kontos, beiseitegelegt am")
            waitForText("Bibliothek dieses Geräts, beiseitegelegt am")
            assertEquals(2, compose.onAllNodesWithTag("replacedLibrary").fetchSemanticsNodes().size)
        } finally {
            anna.close()
        }
    }

    @Test fun anEarlierVersionIsBroughtBackFromTheSettings() {
        useServer()
        runBlocking { container.library.addBook(Book(title = "Emma", authors = "Jane Austen")) }
        signUpWithFriends("Ich")
        start()
        waitForTag("coverShelf")
        // Nothing was replaced on the account yet, so there is nothing to go back to, and the settings say so.
        tap("openSettings")
        scrollTo("historySection")
        waitForText("Der Server bewahrt bis zu zehn frühere Stände deiner Bibliothek auf")
        waitForTag("historyEmpty")
        waitForText("Noch keine früheren Stände.")
        back()

        // Two more books. The library with one book is now an earlier version.
        appDoes {
            container.library.addBook(Book(title = "Dune", authors = "Frank Herbert"))
            container.library.addBook(Book(title = "Momo", authors = "Michael Ende"))
            assertTrue(container.server.sync() is SyncResult.Done)
        }
        tap("openSettings")
        scrollTo("historySection")
        waitForTag("historyVersion")
        waitForText("1 Buch")
        shot("89_earlier_versions")
        tap("historyRestore")
        waitForTag("confirmDelete")
        waitForText("zurückholen?")
        waitForText("Sie ersetzt deine Bibliothek auf allen Geräten.")
        // "Cancel" leaves everything as it is.
        tap("confirmDeleteNo")
        waitFor { !hasTag("confirmDelete") }
        assertEquals(3, books().size)
        tap("historyRestore")
        tap("confirmDeleteYes")
        // This phone shows the earlier library at once, and says so.
        waitFor { books().map { it.title } == listOf("Emma") }
        waitForTag("historyRestored")
        waitForText("ist zurück.")
        // What it replaced is in the list in turn: the way back is open.
        waitForText("3 Bücher")
        assertEquals(2, compose.onAllNodesWithTag("historyVersion").fetchSemanticsNodes().size)

        // A server that keeps no earlier versions yet says that, instead of an empty list.
        back()
        fakeServer.beforeHistory = true
        tap("openSettings")
        scrollTo("historySection")
        waitForTag("historyUnavailable")
        waitForText("Dieser Server bewahrt noch keine früheren Stände auf.")
        assertFalse(hasTag("historyRestore"))
    }

    @Test fun aFriendWhoJoinsIsAnnouncedAndTheTapLeadsToTheFriends() {
        val manager = app.getSystemService(android.app.NotificationManager::class.java)
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val told = "Jemand hat deinen Freundescode benutzt. Kennst du die Person nicht, entferne sie unter «Freunde»."
        val ben = RemoteFriend("id-ben", "Ben", joined = true, since = 5)
        val nameless = RemoteFriend("id-x", "", joined = true, since = 6)
        // One notification per friend, whatever else the same look brought.
        val asked = Loan(id = "loan-1", lender = true, peerId = "id-ben", peerName = "Ben", bookId = 1, title = "Dune", state = LoanState.ASKED)
        assertEquals(3, Notifier.announce(app, SyncResult.Done(news = listOf(LoanNews(asked, LoanNewsKind.ASKED)), joined = listOf(ben, nameless))))
        assertEquals(
            setOf("Ben ist jetzt mit dir befreundet" to told, "Jemand ist jetzt mit dir befreundet" to told, "Ben möchte «Dune» ausleihen" to "Öffne Shelfmark, um zu bestätigen."),
            notifications(),
        )
        // Said again, it is the same notification, not a second one.
        assertEquals(1, Notifier.announce(app, SyncResult.Done(joined = listOf(ben))))
        assertEquals(3, shadowOf(manager).allNotifications.size)

        // Each is posted through the channel that was made for it, with the app's own small icon,
        // and opens the place it is about: the friends for somebody who joined, the loans for a loan.
        assertEquals(android.app.NotificationManager.IMPORTANCE_DEFAULT, manager.getNotificationChannel(Notifier.CHANNEL).importance)
        val posted = shadowOf(manager).allNotifications
        assertTrue(posted.all { it.channelId == Notifier.CHANNEL && it.smallIcon.resId == R.drawable.ic_notification })
        fun opens(title: String) = shadowOf(posted.first { shadowOf(it).contentTitle.toString() == title }.contentIntent).savedIntent
        assertEquals(Notifier.ACTION_OPEN_FRIENDS, opens("Ben ist jetzt mit dir befreundet").action)
        assertEquals(Notifier.ACTION_OPEN_LOANS, opens("Ben möchte «Dune» ausleihen").action)
        assertEquals(MainActivity::class.java.name, opens("Ben ist jetzt mit dir befreundet").component?.className)
        clearNotifications()

        // The whole way, from the server to the notification: Ben types in the app's code while the app is open.
        useServer()
        val friend = Phone(app, folder, "Ben", fakeServer, serverConfig)
        val cleo = Phone(app, folder, "Cleo", fakeServer, serverConfig)
        try {
            runBlocking { container.library.addBook(Book(title = "Emma", authors = "Jane Austen")) }
            signUpWithFriends("Ich", cleo)
            start()
            waitForTag("coverShelf")
            val code = settingsNow().friendCode
            runBlocking {
                friend.join()
                friend.server.addFriend(code).getOrThrow()
            }
            lookAtServer()
            waitFor { notifications() == setOf<Pair<String, String?>>("Ben ist jetzt mit dir befreundet" to told) }
            // The next look says nothing new about him.
            clearNotifications()
            appDoes { container.refreshFriends(force = true) }
            assertTrue(notifications().isEmpty())
            // Tapping the notification leads to the friends, where Ben now stands.
            scenario!!.onActivity { it.deliver(Intent(app, MainActivity::class.java).setAction(Notifier.ACTION_OPEN_FRIENDS)) }
            waitForTag("friends")
            scrollListTo("friends", "friendCard")
            waitForText("Ben")
        } finally {
            friend.close()
            cleo.close()
        }
    }

    @Test fun aFriendIsBlockedAndTheBlockIsTakenBack() {
        useServer()
        val ben = Phone(app, folder, "Ben", fakeServer, serverConfig)
        val cleo = Phone(app, folder, "Cleo", fakeServer, serverConfig)
        fun friends() = runBlocking { container.social.friends.first() }.map { it.friend.name }.toSet()
        fun friendCode() = settingsNow().friendCode.chunked(5).joinToString("-")
        try {
            runBlocking { ben.library.addBook(Book(title = "Dune", authors = "Frank Herbert")) }
            signUpWithFriends("Ich", ben, cleo)
            start()
            tap("tabFriends")
            waitForTag("friendCode")
            val code = friendCode()
            waitForText(code)
            assertFalse(hasTag("blockedPeople"))

            // In the menu of a friend. "Cancel" leaves everything as it is.
            fun blockBen() {
                scrollToText("friends", "Ben")
                val menu = compose.onAllNodesWithTag("friendCard").fetchSemanticsNodes().indexOfFirst { it.config[SemanticsProperties.Text].any { text -> text.text == "Ben" } }
                compose.onAllNodesWithTag("friendMenu")[menu].performClick()
                settle()
                tap("friendBlock")
                waitForText("Ben blockieren?")
            }
            blockBen()
            waitForText("Eure Verbindung endet, und Ben kann sich nicht wieder mit dir verbinden.")
            shotInBothLights("197_block")
            tapText("Abbrechen")
            waitFor { !hasTag("blockDialog") }
            assertEquals(setOf("Ben", "Cleo"), friends())

            blockBen()
            tap("blockConfirm")
            waitFor { latestToast() == "Ben ist blockiert." }
            waitFor { friends() == setOf("Cleo") && !hasTag("blockDialog") }
            // The code on the page is another one now, and at its end stands whom I blocked.
            waitFor { friendCode() != code }
            scrollListTo("friends", "blockedPeople")
            waitForText("Diese Personen können sich nicht mit dir verbinden.")
            shotInBothLights("198_blocked_people")
            scrollListTo("friends", "friendCode")
            waitForText(friendCode())
            // Ben finds nobody behind either code, and I am reminded why his does not work.
            assertEquals("unknown_code", (runBlocking { ben.server.addFriend(settingsNow().friendCode) }.exceptionOrNull() as ServerException).reason)
            tap("addFriend")
            settle()
            type("friendCodeField", runBlocking { ben.settings.current() }.friendCode)
            tapInDialog("friendCodeAdd")
            waitInDialog { hasText("Du hast diese Person blockiert.") }
            tapText("Abbrechen")
            waitFor { !hasTag("friendCodeField") }

            // Without a connection it stays as it is, and that is said.
            scrollListTo("friends", "unblock_${ben.id}")
            fakeServer.offline = true
            tap("unblock_${ben.id}")
            waitFor { latestToast() == "Keine Verbindung zum Server." }
            assertTrue(hasTag("blockedPeople"))
            fakeServer.offline = false
            tap("unblock_${ben.id}")
            waitFor { latestToast() == "Ben ist nicht mehr blockiert. Befreundet seid ihr erst wieder mit einem Code." }
            waitFor { !hasTag("blockedPeople") }
            // That makes nobody friends again.
            assertEquals(setOf("Cleo"), friends())
        } finally {
            ben.close()
            cleo.close()
        }
    }

    @Test fun somethingOfAFriendIsReportedWhereItIsRead() {
        useServer()
        val ben = Phone(app, folder, "Ben", fakeServer, serverConfig)
        try {
            val dune = runBlocking {
                container.library.addBook(Book(title = "Momo", authors = "Michael Ende"))
                ben.library.addBook(Book(title = "Emma", authors = "Jane Austen"))
                ben.library.addBook(Book(title = "Dune", authors = "Frank Herbert", status = ReadingStatus.READ, review = "Das ist nicht schön zu lesen."))
            }
            signUpWithFriends("Ich", ben)
            start()
            tap("tabFriends")
            scrollListTo("friends", "friendCard")
            tap("friendCard")
            waitForTag("coverShelf")
            settle()
            // Emma has no word of his. Dune has a review, and below it stands the way to report it.
            openBook("Emma")
            waitForTag("friendBookSheet")
            settle()
            assertFalse(hasTag("friendReport"))
            closeSheet()
            openBook("Dune")
            waitForText("Das ist nicht schön zu lesen.")
            scrollTo("friendReport")
            tap("friendReport")
            settle()
            waitInDialog { hasText("«Dune» bei Ben melden") }
            // Nothing is chosen beforehand, and without a reason there is nothing to send. To block him is proposed.
            val reasons = listOf("abuse", "hate", "sexual", "spam", "impostor", "other")
            assertTrue(reasons.none { compose.onNodeWithTag("reportReason_$it").fetchSemanticsNode().config[SemanticsProperties.Selected] })
            assertTrue(isOff("reportSend"))
            assertEquals(ToggleableState.On, ticked("reportBlockToo"))
            tapInDialog("reportReason_hate")
            type("reportWords", "Auf einem Bücherregal hat das nichts verloren.")
            settle()
            shotInBothLights("199_report")
            // Without a connection it stays open, with everything in it, and says why.
            fakeServer.offline = true
            tapInDialog("reportSend")
            waitInDialog { hasTag("reportProblem") }
            assertTrue(hasText("Keine Verbindung zum Server."))
            assertEquals("Auf einem Bücherregal hat das nichts verloren.", inputOf("reportWords"))
            assertTrue(compose.onNodeWithTag("reportReason_hate").fetchSemanticsNode().config[SemanticsProperties.Selected])
            fakeServer.offline = false
            tapInDialog("reportBlockToo")
            tapInDialog("reportSend")
            waitInDialog { !hasTag("reportDialog") }
            assertEquals("Danke. Wir sehen uns das an.", latestToast())
            assertEquals(FakeServer.Reported(settingsNow().userId, ben.id, "book", "$dune", "hate", "Auf einem Bücherregal hat das nichts verloren."), fakeServer.reports.single())
            // He is a friend as before, and his book is still open.
            assertTrue(hasTag("friendBookSheet"))
            closeSheet()

            // From the card of his library it is about him. This time he is blocked as well, and his library is left.
            pullCard("friendTab")
            tap("friendReport")
            settle()
            waitInDialog { hasText("Ben melden") }
            tapInDialog("reportReason_spam")
            tapInDialog("reportSend")
            waitForTag("friends")
            assertEquals("Ben ist blockiert.", latestToast())
            assertEquals(listOf("book", "person"), fakeServer.reports.map { it.kind })
            waitFor { runBlocking { container.social.friends.first() }.isEmpty() }
            scrollListTo("friends", "blockedPeople")
        } finally {
            ben.close()
        }
    }

    @Test fun whatWasWrittenInALoanIsReportedThere() {
        useServer()
        val ben = Phone(app, folder, "Ben", fakeServer, serverConfig)
        try {
            runBlocking { listOf("Dune", "Emma").forEach { container.library.addBook(Book(title = it, lendable = true)) } }
            val me = signUpWithFriends("Ich", ben)
            runBlocking {
                ben.server.sync()
                // One question with a word that has no place there, and one without any.
                assertNull(ben.server.loanAsk(ben.onMyShelf(me, "Dune"), "Her damit, sonst..."))
                assertNull(ben.server.loanAsk(ben.onMyShelf(me, "Emma"), ""))
            }
            appDoes { container.server.sync() }
            start()
            tap("tabFriends")
            scrollListTo("friends", "allLoans")
            tap("allLoans")
            waitForTag("loans")
            settle()
            waitForText("Her damit, sonst...")
            // Only the one with his words can be reported.
            assertEquals(2, compose.onAllNodesWithTag("loanCard").fetchSemanticsNodes().size)
            assertEquals(1, compose.onAllNodesWithTag("friendReport").fetchSemanticsNodes().size)
            tap("friendReport")
            settle()
            waitInDialog { hasText("Ausleihe mit Ben melden") }
            // Nobody has the book yet, so blocking him is proposed. While he has it, it would not be.
            assertEquals(ToggleableState.On, ticked("reportBlockToo"))
            tapText("Abbrechen")
            waitFor { !hasTag("reportDialog") }
            val asked = loans().single { it.title == "Dune" }.id
            appDoes {
                container.server.loanAct(asked, LoanAction.AGREE)
                container.server.loanAct(asked, LoanAction.HAND)
                ben.server.sync()
                ben.server.loanAct(asked, LoanAction.RECEIVE)
                container.server.sync()
            }
            waitFor { loans().single { it.id == asked }.state == LoanState.ON_LOAN }
            tap("friendReport")
            settle()
            waitInDialog { hasTag("reportDialog") }
            assertEquals(ToggleableState.Off, ticked("reportBlockToo"))
            tapInDialog("reportReason_abuse")
            tapInDialog("reportSend")
            waitInDialog { !hasTag("reportDialog") }
            assertEquals(listOf("loan" to asked), fakeServer.reports.map { it.kind to it.ref })
            // The page of the book shows the same loan, with the same way to report it.
            back()
            tap("tabLibrary")
            settle()
            openBook("Dune")
            waitForTag("bookOverview")
            scrollListTo("bookOverview", "bookLoan")
            assertTrue(hasTag("friendReport"))
        } finally {
            ben.close()
        }
    }

    @Test fun aServerWithoutBlockingSaysThatItIsNotReady() {
        useServer()
        fakeServer.beforeBlocking = true
        val ben = Phone(app, folder, "Ben", fakeServer, serverConfig)
        try {
            signUpWithFriends("Ich", ben)
            // A friend whose shelf came as a file is nobody the server knows: there it is only to be removed.
            appDoes { container.social.import(Envelope(type = Envelope.TYPE_LIBRARY, library = ShareCodec.buildLibrary("file-1", "Anna", emptyList(), emptyList(), emptyList(), includeStatus = true, includeRatings = true))) }
            start()
            tap("tabFriends")
            for ((name, entries) in listOf("Anna" to 1, "Ben" to 3)) {
                scrollToText("friends", name)
                val menu = compose.onAllNodesWithTag("friendCard").fetchSemanticsNodes().indexOfFirst { it.config[SemanticsProperties.Text].any { text -> text.text == name } }
                compose.onAllNodesWithTag("friendMenu")[menu].performClick()
                settle()
                assertEquals(name, entries, listOf("friendRemove", "friendBlock", "friendReport").count { hasTag(it) })
                if (name == "Anna") {
                    tap("friendRemove")
                    waitForText("Anna entfernen?")
                    tap("confirmDeleteYes")
                    waitFor { runBlocking { container.social.friends.first() }.map { it.friend.name } == listOf("Ben") }
                }
            }
            tap("friendBlock")
            tap("blockConfirm")
            waitForTag("reportProblem")
            waitForText("Der Server ist noch nicht für diese Version der App eingerichtet.")
            assertTrue(hasTag("blockDialog"))
        } finally {
            ben.close()
        }
    }

    @Test fun whoeverRunsTheServerIsToldThatReportsWait() {
        val told = "Zu finden in Supabase, Tabelle shelfmark.reports."
        // One notification, however many are waiting. It opens the friends, and goes once some of them were dealt with.
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        assertEquals(1, Notifier.announce(app, SyncResult.Done(reports = 1)))
        assertEquals(setOf<Pair<String, String?>>("1 Meldung wartet" to told), notifications())
        assertEquals(1, Notifier.announce(app, SyncResult.Done(reports = 3)))
        assertEquals(setOf<Pair<String, String?>>("3 Meldungen warten" to told), notifications())
        val posted = shadowOf(app.getSystemService(android.app.NotificationManager::class.java)).allNotifications.single()
        assertEquals(Notifier.ACTION_OPEN_FRIENDS, shadowOf(posted.contentIntent).savedIntent.action)
        assertEquals(0, Notifier.announce(app, SyncResult.Done(reports = 0)))
        assertTrue(notifications().isEmpty())

        useServer()
        val anna = Phone(app, folder, "Anna", fakeServer, serverConfig)
        val ben = Phone(app, folder, "Ben", fakeServer, serverConfig)
        try {
            runBlocking {
                anna.join()
                ben.join()
                ben.server.addFriend(anna.settings.current().friendCode).getOrThrow()
            }
            signUpWithFriends("Ich")
            start()
            tap("tabFriends")
            waitForTag("friendCode")
            // Nobody is told of reports who does not run the server.
            runBlocking { assertNull(anna.server.report(Report(ben.id, ReportReason.SPAM))) }
            appDoes { container.server.sync() }
            assertFalse(hasTag("reportsWaiting"))
            assertTrue(notifications().isEmpty())
            fakeServer.runBy(myEmail)
            appDoes { container.server.sync() }
            waitForTag("reportsWaiting")
            waitForText("1 Meldung wartet")
            assertEquals(setOf<Pair<String, String?>>("1 Meldung wartet" to told), notifications())
            // Dealt with, the line goes as well.
            fakeServer.reports.clear()
            appDoes { container.server.sync() }
            waitFor { !hasTag("reportsWaiting") }
            assertTrue(notifications().isEmpty())
        } finally {
            anna.close()
            ben.close()
        }
    }

    @Test fun theHouseRulesAreOneTapAwayWhereTheyCount() {
        useServer()
        start()
        fun opened(): String? = generateSequence { shadowOf(app).nextStartedActivity }.toList().lastOrNull()?.dataString
        opened()
        // Where an account is made, below the button for it, next to the privacy notice.
        tap("tabFriends")
        waitForTag("signUp")
        scrollTo("rulesLink")
        waitForText("Mit dem Konto nimmst du die Hausregeln an.")
        assertTrue(boundsOf("rulesLink").top > boundsOf("signUp").bottom - 1f)
        shotInBothLights("200_rules_account")
        tap("rulesLink")
        waitFor { opened() == "https://shelfmark.example/de/regeln" }
        // Where a friend is added.
        signUpWithFriends("Ich")
        waitForTag("addFriend")
        settle()
        scrollListTo("friends", "addFriend")
        tap("addFriend")
        settle()
        waitForText("Unter Freunden gelten die Hausregeln.")
        tap("rulesLink")
        waitFor { opened() == "https://shelfmark.example/de/regeln" }
        back()
        // And in the settings, between privacy notice and imprint.
        tap("tabLibrary")
        tap("openSettings")
        scrollTo("rulesLink")
        waitForText("Hausregeln")
        tap("rulesLink")
        waitFor { opened() == "https://shelfmark.example/de/regeln" }
    }

    @Test fun whenNotificationsCannotBeShownTheAppSaysSoAndLeadsToTheSwitch() {
        val permission = android.Manifest.permission.POST_NOTIFICATIONS
        val manager = app.getSystemService(android.app.NotificationManager::class.java)
        useServer()
        // The reader dismissed Android's question after signing in, or signed in before there were notifications.
        shadowOf(app).denyPermissions(permission)
        runBlocking { container.library.addBook(Book(title = "Emma", authors = "Jane Austen")) }
        signUpWithFriends("Ich")
        start()
        fun settingsOpened(): Boolean = generateSequence { shadowOf(app).nextStartedActivity }.toList().any {
            it.action == android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS && it.getStringExtra(android.provider.Settings.EXTRA_APP_PACKAGE) == app.packageName
        }
        fun answer(granted: Boolean) {
            pause()
            scenario!!.onActivity { activity ->
                val request = shadowOf(activity).lastRequestedPermission
                assertEquals(listOf(permission), request.requestedPermissions.toList())
                if (granted) shadowOf(app).grantPermissions(permission)
                val result = if (granted) android.content.pm.PackageManager.PERMISSION_GRANTED else android.content.pm.PackageManager.PERMISSION_DENIED
                activity.onRequestPermissionsResult(request.requestCode, request.requestedPermissions, intArrayOf(result))
            }
            settle()
        }
        fun comeBack() {
            scenario!!.moveToState(Lifecycle.State.STARTED)
            scenario!!.moveToState(Lifecycle.State.RESUMED)
            settle()
        }

        // Where the reader looks for news from friends, the app says that none will reach them.
        tap("tabFriends")
        waitForTag("friends")
        scrollListTo("friends", "notifyOff")
        waitForText("Mitteilungen sind aus")
        waitForText("Shelfmark kann dir nicht sagen, wenn jemand nach einem Buch fragt, antwortet oder dazukommt.")
        shot("85_notifications_off")
        // The same on the page of the loans.
        scrollListTo("friends", "allLoans")
        tap("allLoans")
        waitForTag("loans")
        waitForTag("notifyOff")
        back()
        scrollListTo("friends", "notifyOff")

        // "Allow" asks Android. A first no leaves the question open: Android would show it once more.
        shadowOf(app.packageManager).setShouldShowRequestPermissionRationale(permission, true)
        scrollListTo("friends", "notifyAllow")
        tap("notifyAllow")
        answer(granted = false)
        assertTrue(hasTag("notifyAllow"))
        // After the second no Android answers by itself, without asking. Then the tap leads to the
        // settings, and the button says so from now on.
        shadowOf(app.packageManager).setShouldShowRequestPermissionRationale(permission, false)
        generateSequence { shadowOf(app).nextStartedActivity }.toList()
        scrollListTo("friends", "notifyAllow")
        tap("notifyAllow")
        answer(granted = false)
        waitForTag("notifyOpenSettings")
        assertTrue(settingsOpened())
        assertFalse(hasTag("notifyAllow"))
        waitFor { settingsNow().notifyNoDialog }
        scrollListTo("friends", "notifyOpenSettings")
        tap("notifyOpenSettings")
        assertTrue(settingsOpened())

        // The reader switches them on there and comes back: the card is gone.
        shadowOf(app).grantPermissions(permission)
        comeBack()
        waitFor { !hasTag("notifyOff") }
        waitFor { !settingsNow().notifyNoDialog }

        // Switched off for the app in the system settings, with the permission in place: only the settings help.
        shadowOf(manager).setNotificationsEnabled(false)
        comeBack()
        scrollListTo("friends", "notifyOff")
        assertTrue(hasTag("notifyOpenSettings"))
        shadowOf(manager).setNotificationsEnabled(true)
        comeBack()
        waitFor { !hasTag("notifyOff") }
        // And the same when it is the app's one channel that is switched off.
        manager.getNotificationChannel(Notifier.CHANNEL).importance = android.app.NotificationManager.IMPORTANCE_NONE
        comeBack()
        scrollListTo("friends", "notifyOff")
        assertTrue(hasTag("notifyOpenSettings"))
        assertFalse(Notifier.canShow(app))
        manager.getNotificationChannel(Notifier.CHANNEL).importance = android.app.NotificationManager.IMPORTANCE_DEFAULT
        comeBack()
        waitFor { !hasTag("notifyOff") }
        assertTrue(Notifier.canShow(app))

        // Somebody who is not signed in gets no news, and is not told that they will miss any.
        shadowOf(app).denyPermissions(permission)
        appDoes { container.server.signOut() }
        comeBack()
        assertFalse(hasTag("notifyOff"))
    }

    @Test fun theShelfSaysWhenTheSignInEndedByItself() {
        useServer()
        runBlocking { container.library.addBook(Book(title = "Emma", authors = "Jane Austen")) }
        signUpWithFriends("Ich")
        start()
        waitForTag("coverShelf")
        assertFalse(hasTag("signedOutNotice"))
        // Signed in, the backup is not the only place the library lives in, and the settings say so.
        tap("openSettings")
        scrollTo("backupText")
        waitForText("Deine Bibliothek liegt auch auf deinem Konto.")
        assertFalse(hasText("nur auf diesem Gerät"))
        back()

        // The password was changed somewhere else: every sign-in of the account is over.
        fakeServer.revokeAll()
        lookAtServer()
        waitForTag("signedOutNotice")
        waitForText("Du wurdest auf diesem Gerät abgemeldet. Deine Änderungen bleiben hier, bis du dich wieder anmeldest.")
        shot("88_signed_out_notice")
        // It is still there after a look elsewhere, and the settings now speak of this device only.
        tap("openSettings")
        scrollTo("backupText")
        waitForText("Ohne Konto liegt deine Bibliothek nur auf diesem Gerät.")
        back()
        waitForTag("signedOutNotice")

        // "Sign in" leads to the form, and signing in takes the notice away.
        tap("signedOutSignIn")
        type("accountEmail", myEmail)
        type("accountPassword", myPassword)
        tap("signIn")
        waitFor { settingsNow().let { it.signedIn && !it.signedOutNotice } }
        tap("tabLibrary")
        waitForTag("coverShelf")
        assertFalse(hasTag("signedOutNotice"))

        // The next time the reader puts it away, and goes on without an account.
        fakeServer.revokeAll()
        lookAtServer()
        waitForTag("signedOutNotice")
        tap("signedOutClose")
        waitFor { !hasTag("signedOutNotice") }
        val settings = settingsNow()
        assertFalse(settings.signedOutNotice)
        assertFalse(settings.signedIn)
        assertEquals(listOf("Emma"), books().map { it.title })
    }

    @Test fun whatASyncBringsIsShownOnTheOpenPageAndNotWrittenBackOver() {
        runBlocking { container.library.addBook(Book(title = "Emma", authors = "Jane Austen", review = "Erster Eindruck.")) }
        start()
        openBook("Emma")
        waitForTag("bookOverview")
        scrollListTo("bookOverview", "review")
        waitForText("Erster Eindruck.")
        val id = book("Emma").id

        // While the page is open, a sync brings the review as it was rewritten on another device.
        appDoes { container.library.modify(id) { it.copy(review = "Auf dem Tablet neu geschrieben.") } }
        // Nobody typed here, so the field shows what is stored now.
        waitForText("Auf dem Tablet neu geschrieben.")
        assertFalse(hasText("Erster Eindruck."))
        // And leaving the page writes nothing back.
        back()
        waitForTag("coverShelf")
        settle()
        assertEquals("Auf dem Tablet neu geschrieben.", book("Emma").review)

        // What the reader types is saved, also when they leave before the field has saved by itself.
        openBook("Emma")
        waitForTag("bookOverview")
        scrollListTo("bookOverview", "review")
        retype("review", "Und jetzt in meinen Worten.")
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitFor { book("Emma").review == "Und jetzt in meinen Worten." }

        // Typed here and changed elsewhere at the same time: what was typed counts, it is the reader's latest word.
        openBook("Emma")
        waitForTag("bookOverview")
        scrollListTo("bookOverview", "review")
        retype("review", "Getippt.")
        appDoes { container.library.modify(id) { it.copy(review = "Von anderswo.") } }
        waitFor { book("Emma").review == "Getippt." }
        waitForText("Getippt.")
    }

    @Test fun aBookThatAnotherDeviceDeletesWhileItsFormIsOpenIsKeptWithWhatWasTyped() {
        val id = runBlocking { container.library.addBook(Book(title = "Dune", authors = "Frank Herbert", pageCount = 600)) }
        start()
        openBook("Dune")
        tap("editBook")
        retype("fieldTitle", "Dune, verbessert")
        runBlocking { container.library.deleteBook(id) }
        tap("saveBook")
        waitForTag("bookOverview")
        waitForText("Dune, verbessert")
        assertEquals(600, book("Dune, verbessert").pageCount)
        assertEquals(1, runBlocking { container.library.allBooks() }.size)
    }

    @Test fun theEditFormOnlySavesWhatWasChangedInItAndAsksBeforeItThrowsAnythingAway() {
        runBlocking { container.library.addBook(Book(title = "Dune", authors = "Frank Herbert", pageCount = 600, series = "Dune")) }
        start()
        openBook("Dune")
        tap("editBook")
        waitForTag("fieldTitle")
        val id = book("Dune").id

        // Nothing typed: Back simply goes back.
        back()
        waitForTag("bookOverview")
        assertFalse(hasTag("discardDialog"))

        // Something typed: Back asks first, and "keep editing" keeps every letter.
        tap("editBook")
        retype("fieldTitle", "Dune, verbessert")
        back()
        waitForTag("discardDialog")
        waitForText("Änderungen verwerfen?")
        shot("14_discard_changes")
        tap("discardNo")
        waitFor { !hasTag("discardDialog") }
        waitForText("Dune, verbessert")
        // Discarding leaves the book as it was.
        back()
        tap("discardYes")
        waitForTag("bookOverview")
        assertEquals("Dune", book("Dune").title)

        // The form is open while the book changes behind it: stars and a review from the book
        // page, a cover and a publisher from a sync, and the book is moved to "read".
        tap("editBook")
        waitForTag("fieldTitle")
        appDoes {
            container.library.modify(id) {
                it.copy(rating = 5f, review = "Sand.", coverUrl = "https://catalogue.example/dune.jpg", publisher = "Ace").withStatus(ReadingStatus.READ, Dates.today())
            }
        }
        retype("fieldTitle", "Dune Messiah")
        // A place in the series is a plain number. What Kotlin would read as infinity does not get into the field.
        scrollTo("fieldSeriesPosition")
        type("fieldSeriesPosition", "1e39")
        assertFalse(hasText("1e39"))
        type("fieldSeriesPosition", "2,5")
        tap("saveBook")
        waitFor { books().single().title == "Dune Messiah" }
        val saved = books().single()
        // What the reader changed in the form is saved, and nothing else of the book is touched.
        assertEquals(2.5f, saved.seriesPosition)
        assertEquals(5f, saved.rating)
        assertEquals("Sand.", saved.review)
        assertEquals(ReadingStatus.READ, saved.status)
        assertEquals(1, saved.readCount)
        assertEquals("https://catalogue.example/dune.jpg", saved.coverUrl)
        assertEquals("Ace", saved.publisher)
        assertEquals("Frank Herbert", saved.authors)
        assertEquals(600, saved.pageCount)
    }

    @Test fun aMoveToAnotherListCanBeTakenBack() {
        val before = Book(title = "Dune", authors = "Frank Herbert", pageCount = 600, status = ReadingStatus.READ, startedOn = 19_000, finishedOn = 19_020, currentPage = 600, readCount = 2, rating = 4f)
        runBlocking { container.library.addBook(before) }
        start()
        openBook("Dune")
        waitForTag("bookOverview")
        val stored = book("Dune")

        // One tap on "reading" starts the book over: the bookmark is gone. The day it was finished on stays until it is finished again.
        tap("status_READING")
        waitFor { book("Dune").status == ReadingStatus.READING }
        assertEquals(0, book("Dune").currentPage)
        assertEquals(19_020L, book("Dune").finishedOn)
        // For a few seconds that can be taken back, and the book is exactly what it was.
        waitForText("Nach «Am Lesen» verschoben.")
        shot("15_undo_status")
        tapText("Rückgängig")
        waitFor { book("Dune").status == ReadingStatus.READ }
        assertEquals(stored, book("Dune").copy(updatedAt = stored.updatedAt))

        // Left alone, the offer goes away by itself and the move stays.
        tap("status_ABANDONED")
        waitForText("Rückgängig")
        waitFor(20_000) { !hasText("Rückgängig") }
        assertEquals(ReadingStatus.ABANDONED, book("Dune").status)
    }

    @Test fun whatOneTapWouldDeleteAsksFirst() {
        runBlocking {
            val id = container.library.addBook(Book(title = "Dune", authors = "Frank Herbert", pageCount = 600))
            container.library.logSession(ReadingSession(bookId = id, startPage = 0, endPage = 40, minutes = 30f))
            container.library.saveQuote(Quote(bookId = id, text = "Fear is the mind-killer.", page = 12))
            container.library.saveNote(ch.schmidtbit.shelfmark.data.model.Note(bookId = id, text = "Wer ist Duncan?"))
            container.library.saveGoal(Goal(kind = GoalKind.BOOKS, target = 12, startDay = 0, endDay = 0, repeat = GoalRepeat.YEARLY))
        }
        fun sessions() = runBlocking { container.library.sessions.first() }
        fun quotes() = runBlocking { container.library.quotes.first() }
        fun notes() = runBlocking { container.library.notesOf(book("Dune").id).first() }
        fun goals() = runBlocking { container.library.goals.first() }
        start()

        // A reading session, by the bin beside it.
        openBook("Dune")
        waitForTag("bookOverview")
        tap("bookTabReading")
        tap("deleteSession")
        waitForTag("confirmDelete")
        waitForText("Diese Lesesitzung löschen?")
        shot("16_confirm_delete")
        tap("confirmDeleteNo")
        waitFor { !hasTag("confirmDelete") }
        assertEquals(1, sessions().size)
        tap("deleteSession")
        tap("confirmDeleteYes")
        waitFor { sessions().isEmpty() }

        // A note, from the dialog it is edited in.
        tap("bookTabNotes")
        tapText("Wer ist Duncan?")
        // The dialog with its text fields takes a frame more to stand than a look at it right away allows.
        settle()
        tap("deleteNote")
        waitForText("Diese Notiz löschen?")
        tap("confirmDeleteNo")
        waitFor { !hasTag("confirmDelete") }
        assertEquals(1, notes().size)
        tap("deleteNote")
        tap("confirmDeleteYes")
        waitFor { notes().isEmpty() }
        back()

        // A quote, by the bin at the top of its page.
        tap("tabQuotes")
        tapText("Fear is the mind-killer.")
        waitForTag("quoteText")
        tap("deleteQuote")
        waitForText("Dieses Zitat löschen?")
        tap("confirmDeleteNo")
        waitFor { !hasTag("confirmDelete") }
        assertEquals(1, quotes().size)
        assertTrue(hasTag("quoteText"))
        tap("deleteQuote")
        tap("confirmDeleteYes")
        waitFor { quotes().isEmpty() }

        // A goal. It shows above the button that leads to all of them, and moves it down when it turns up.
        tap("tabStats")
        waitForText("Ziel: 12 Bücher")
        scrollTo("openGoals")
        tap("openGoals")
        tap("deleteGoal")
        waitForText("Dieses Ziel löschen?")
        tap("confirmDeleteNo")
        waitFor { !hasTag("confirmDelete") }
        assertEquals(1, goals().size)
        tap("deleteGoal")
        tap("confirmDeleteYes")
        waitFor { goals().isEmpty() }
    }

    @Test fun whatWasTypedIsNotLostWithoutAQuestion() {
        runBlocking {
            val dune = container.library.addBook(Book(title = "Dune", authors = "Frank Herbert", pageCount = 600))
            container.library.addBook(Book(title = "Emma", authors = "Jane Austen", pageCount = 474))
            container.library.saveQuote(Quote(bookId = dune, text = "Fear is the mind-killer.", page = 12))
            // The timer holds twelve and a half minutes for Dune, and is paused.
            container.settings.setTimer(TimerState(dune, runningSince = null, accumulatedSeconds = 754, startedAt = System.currentTimeMillis() - 900_000, startPage = 0))
        }
        start()

        // A quote that was changed: Back asks, and discarding leaves it as it was.
        tap("tabQuotes")
        tapText("Fear is the mind-killer.")
        waitForTag("quoteText")
        back()
        waitForText("Fear is the mind-killer.")
        assertFalse(hasTag("discardDialog"))
        tapText("Fear is the mind-killer.")
        retype("quoteText", "Fear is the little-death.")
        back()
        waitForTag("discardDialog")
        tap("discardNo")
        waitForText("Fear is the little-death.")
        back()
        tap("discardYes")
        waitFor { !hasTag("quoteText") }
        assertEquals("Fear is the mind-killer.", runBlocking { container.library.quotes.first() }.single().quote.text)

        tap("tabLibrary")
        settle()

        // The timer already holds time for Dune. Starting it for Emma asks before that time is dropped.
        openBook("Emma")
        waitForTag("bookOverview")
        tap("bookTabReading")
        tap("openTimer")
        tap("timerToggle")
        waitForTag("confirmDelete")
        waitForText("Neuen Timer starten?")
        waitForText("Der Timer steht bei 00:12:34 für «Dune».")
        shot("52_timer_other_book")
        tap("confirmDeleteNo")
        waitFor { !hasTag("confirmDelete") }
        assertEquals(book("Dune").id, settingsNow().timer?.bookId)
        assertEquals(754L, settingsNow().timer?.accumulatedSeconds)
        tap("timerToggle")
        tap("confirmDeleteYes")
        waitFor { settingsNow().timer?.bookId == book("Emma").id }
        back()
        back()

        // A name typed in the settings is saved, and from then on the field shows what becomes of it elsewhere.
        tap("openSettings")
        scrollTo("profileName")
        retype("profileName", "Ann")
        waitFor { settingsNow().profileName == "Ann" }
        settle()
        runBlocking { container.settings.setProfileName("Anna B.") }
        waitFor { compose.onNodeWithTag("profileName").fetchSemanticsNode().config[SemanticsProperties.EditableText].text == "Anna B." }
        back()
        assertEquals("Anna B.", settingsNow().profileName)
        // And one that is left at once is saved all the same.
        tap("openSettings")
        scrollTo("profileName")
        retype("profileName", "Anna")
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitFor { settingsNow().profileName == "Anna" }
    }

    @Test fun aNoteHalfWrittenIsNotClosedByAFingerThatMissed() {
        runBlocking { container.library.addBook(Book(title = "Dune", authors = "Frank Herbert")) }
        start()
        openBook("Dune")
        waitForTag("bookOverview")
        tap("bookTabNotes")
        settle()
        fun dialog() = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.activity.ComponentDialog
        // A tap beside a dialog and Back come to the same: the dialog is asked to go.
        fun askToGo() {
            pause()
            dialog().onBackPressedDispatcher.onBackPressed()
            pause()
        }

        // With nothing typed it goes, as it always did.
        tap("addNote")
        settle()
        assertTrue(hasTag("noteText"))
        askToGo()
        settle()
        assertFalse(dialog().isShowing)
        assertFalse(hasTag("noteText"))

        // With something typed it stays, however often it is asked.
        tap("addNote")
        settle()
        compose.onNodeWithTag("noteText").performSemanticsAction(SemanticsActions.SetText) { it(androidx.compose.ui.text.AnnotatedString("Wer ist Duncan?")) }
        // From here on the test looks at the window and not at what is drawn in it: in this test
        // environment a dialog that got text after standing for a moment never reads as "at rest".
        askToGo()
        assertTrue(dialog().isShowing)
        askToGo()
        assertTrue(dialog().isShowing)
    }

    @Test fun starsAndChilliesCanBeReadAndSetWithoutSeeingThem() {
        runBlocking { container.library.addBook(Book(title = "Dune", authors = "Frank Herbert")) }
        start()
        openBook("Dune")
        waitForTag("bookOverview")
        scrollListTo("bookOverview", "ratingBar")
        fun config(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().config
        fun says(tag: String) = config(tag)[SemanticsProperties.ContentDescription].single()
        fun stars(value: Float) = app.getString(R.string.rating_description, ch.schmidtbit.shelfmark.ui.formatRating(value))

        // The bar is one control with a name, a value that is read out, and a way to set it.
        assertEquals("Bewertung", says("ratingBar"))
        assertEquals(stars(0f), config("ratingBar")[SemanticsProperties.StateDescription])
        assertEquals(0f..5f, config("ratingBar")[SemanticsProperties.ProgressBarRangeInfo].range)
        assertEquals(9, config("ratingBar")[SemanticsProperties.ProgressBarRangeInfo].steps)
        compose.onNodeWithTag("ratingBar").performSemanticsAction(SemanticsActions.SetProgress) { it(3.3f) }
        waitFor { book("Dune").rating == 3.5f }
        waitFor { config("ratingBar")[SemanticsProperties.StateDescription] == stars(3.5f) }
        assertEquals(3.5f, config("ratingBar")[SemanticsProperties.ProgressBarRangeInfo].current)

        // Each star is a button that says what a tap on it gives: the whole star, then the half one, then none.
        assertEquals(Role.Button, config("star2")[SemanticsProperties.Role])
        assertEquals("Mit 2 von 5 Sternen bewerten", says("star2"))
        // Three and a half is the half of the fourth star, so one more tap on that one takes the rating away.
        assertEquals("Bewertung entfernen", says("star4"))
        tap("star5")
        waitFor { book("Dune").rating == 5f }
        waitFor { says("star5") == app.getString(R.string.rating_set, ch.schmidtbit.shelfmark.ui.formatRating(4.5f)) }
        tap("star5")
        waitFor { book("Dune").rating == 4.5f }
        waitFor { says("star5") == "Bewertung entfernen" }
        tap("star5")
        waitFor { book("Dune").rating == 0f }

        // The chillies the same.
        assertEquals("Spice", says("spiceBar"))
        assertEquals("Spice-Level 0 von 5", config("spiceBar")[SemanticsProperties.StateDescription])
        assertEquals(4, config("spiceBar")[SemanticsProperties.ProgressBarRangeInfo].steps)
        compose.onNodeWithTag("spiceBar").performSemanticsAction(SemanticsActions.SetProgress) { it(2.6f) }
        waitFor { book("Dune").spice == 3 }
        waitFor { config("spiceBar")[SemanticsProperties.StateDescription] == "Spice-Level 3 von 5" }
        assertEquals("Spice-Level 5 von 5 setzen", says("spice5"))
        assertEquals("Spice-Level entfernen", says("spice3"))
        tap("spice3")
        waitFor { book("Dune").spice == 0 }
    }

    @Test fun theSettingsNameEveryCatalogueThatIsAsked() {
        // Seven are built into the app (see AppContainer.lookup), and the text about it names them all.
        val about = app.getString(R.string.settings_about_text)
        for (name in listOf("Open Library", "Google Books", "Apple Books", "lobid", "Deutschen Nationalbibliothek", "K10plus", "swisscovery")) assertTrue(name, name in about)
        start()
        tap("openSettings")
        scrollTo("backupText")
        // Without an account in the build or in use, the phone is the only place, and that is what it says.
        waitForText("Ohne Konto liegt deine Bibliothek nur auf diesem Gerät.")
    }

    @Test fun theFirstStartAsksForAnAccountAndANewOneGoesOnToTheRest() {
        useServer()
        start(onboarded = false)
        waitForTag("onboarding")
        // The way on is to sign in, or to say that it should go without.
        waitForTag("accountEmail")
        waitForText("Ohne Konto weiter")
        assertTrue(compose.onAllNodesWithTag("onboardingNext").fetchSemanticsNodes().isEmpty())
        shot("04_onboarding_account")
        // What an account keeps can be read before there is one, in the reader's language.
        waitForText("Ein Konto speichert deine E-Mail-Adresse und deine Bibliothek auf dem Server.")
        tap("accountPrivacy")
        waitFor { shadowOf(app).peekNextStartedActivity() != null }
        val opened = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, opened.action)
        assertEquals("https://shelfmark.example/de/datenschutz", opened.dataString)
        type("accountEmail", benEmail)
        type("accountPassword", benPassword)
        tap("signUp")
        // A new account has nothing in it yet: name and looks come next.
        waitForTag("onboardingName")
        waitFor { settingsNow().signedIn }
        assertTrue(fakeServer.hasAccount(benEmail))
        assertTrue(!settingsNow().onboarded)
        type("onboardingName", "Ben")
        waitForText("Wie soll es aussehen?")
        tap("onboardingNext")
        tap("startEmpty")
        waitForText("Dein Regal ist noch leer")
        val settings = settingsNow()
        assertTrue(settings.onboarded)
        assertEquals(benEmail, settings.accountEmail)
        assertEquals("Ben", settings.profileName)
        // The account knows the library of this phone, and its owner by name.
        waitFor(20_000) { fakeServer.revisionOf(benEmail) > 0 && fakeServer.knows(benEmail) }
    }

    /**
     * Choosing a picture or a file is the work of another app, and a phone may have none: it can
     * be switched off. That is said, wherever something is chosen or saved, and nothing crashes.
     */
    @Test fun aPhoneWithoutAnAppForFilesSaysSoInsteadOfCrashing() {
        useServer()
        start(onboarded = false)
        // From here on nobody answers when another app is asked for.
        shadowOf(app).checkActivities(true)
        fun says(press: () -> Unit) {
            org.robolectric.shadows.ShadowToast.reset()
            press()
            waitFor { latestToast() == "Auf diesem Handy gibt es keine App, um Dateien auszuwählen." }
        }

        // On the first start: a backup to begin with.
        tap("onboardingNoAccount")
        waitForText("Wie soll es aussehen?")
        tap("onboardingNext")
        says { tapText("Backup oder Liste importieren") }
        assertFalse(settingsNow().onboarded)
        tap("startSamples")
        waitFor { settingsNow().onboarded }

        // A cover for a book, a page with a quote, the shelf of a friend.
        tap("addBook")
        tap("addManual")
        says { tapText("Bild wählen") }
        back()
        tap("tabQuotes")
        tap("newQuote")
        says { tap("quoteImage") }
        back()
        tap("tabFriends")
        waitForTag("friends")
        settle()
        says { tap("openFile") }

        // And the settings: a backup to save, a backup to open, a list from another app.
        tap("tabLibrary")
        tap("openSettings")
        for (tag in listOf("exportBackup", "importBackup", "importCsv")) {
            scrollTo(tag)
            says { tap(tag) }
        }
    }

    @Test fun signingInOnTheFirstStartBringsTheLibraryAndSkipsTheRest() {
        useServer()
        val anna = Phone(app, folder, "Anna", fakeServer, serverConfig)
        runBlocking {
            anna.library.addBook(Book(title = "Emma", authors = "Jane Austen"))
            anna.library.addBook(Book(title = "Persuasion", authors = "Jane Austen"))
            anna.settings.setTheme("ember")
            anna.join()
        }
        try {
            start(onboarded = false)
            waitForTag("onboarding")
            type("accountEmail", anna.email)
            type("accountPassword", anna.password)
            tap("signIn")
            // Name, looks and books are on the account already. Nothing more to ask.
            waitFor { settingsNow().onboarded }
            waitFor { books().size == 2 }
            waitForTag("greeting")
            waitFor { compose.onAllNodesWithContentDescription("Emma").fetchSemanticsNodes().isNotEmpty() }
            val settings = settingsNow()
            assertEquals("Anna", settings.profileName)
            assertEquals("ember", settings.theme)
            assertEquals(anna.email, settings.accountEmail)
            assertTrue(compose.onAllNodesWithTag("chooseLibrary").fetchSemanticsNodes().isEmpty())
            shot("05_onboarding_signed_in_shelf")
        } finally {
            anna.close()
        }
    }

    @Test fun theFirstStartAlsoGoesWithoutAnAccount() {
        useServer()
        start(onboarded = false)
        waitForTag("onboarding")
        tap("onboardingNoAccount")
        waitForTag("onboardingName")
        // Back on the first page the choice is still open.
        compose.onAllNodesWithContentDescription("Zurück").onFirst().performClick()
        waitForTag("accountEmail")
        tap("onboardingNoAccount")
        waitForText("Wie soll es aussehen?")
        tap("onboardingNext")
        tap("startSamples")
        waitFor { books().size == 10 }
        waitFor { settingsNow().onboarded }
        val settings = settingsNow()
        assertTrue(!settings.signedIn)
        assertEquals(0, fakeServer.calls["signup"] ?: 0)
        // The account is still on offer, where it always was.
        tap("tabFriends")
        waitForTag("accountCard")
    }

    @Test fun iBorrowABookFromAFriendAndGiveItBack() {
        useServer()
        val anna = Phone(app, folder, "Anna", fakeServer, serverConfig)
        runBlocking {
            anna.library.addBook(Book(title = "Emma", authors = "Jane Austen", pageCount = 474, description = "Schön, klug und reich.", lendable = true))
            anna.join()
        }
        signUpWithFriends("Ben", anna)
        try {
            start()
            tap("tabFriends")
            scrollListTo("friends", "friendCard")
            tap("friendCard")
            waitForTag("friendTab")
            openBook("Emma")
            waitForTag("friendBookSheet")

            // I ask, with a few words.
            type("borrowNote", "Über die Feiertage?")
            tap("askToBorrow")
            waitFor { fakeServer.loanStatesOf(anna.email) == listOf("asked") }
            waitForTag("loanState")
            waitForText("Warte auf Anna.")
            waitForText("«Über die Feiertage?»")
            // From here on there is nothing to ask twice, only a question to take back.
            assertTrue(!hasTag("askToBorrow"))
            waitForTag("loan_withdraw")
            shot("73_loan_asked")
            val id = loans().single().id

            // Anna says yes, back in three weeks. The book is reserved, and how the handover goes is said.
            val due = Dates.today() + 21
            runBlocking {
                assertEquals("Über die Feiertage?", (anna.server.sync() as SyncResult.Done).news.single().loan.note)
                assertNull(anna.server.loanAct(id, LoanAction.AGREE, due = due))
            }
            lookAtServer()
            waitForText("Anna hat Ja gesagt. Das Buch ist für dich reserviert.")
            waitForText("Zurück bis ${Dates.format(due)}")
            waitForText("Macht die Übergabe unter euch ab. Zuerst bestätigt Anna, dann du.")
            waitFor { ("Anna hat Ja gesagt zu «Emma»" to null) in notifications() }
            assertTrue(books().isEmpty())

            // She says she handed it over. Now it is my turn, and the phone says so.
            runBlocking { assertNull(anna.server.loanAct(id, LoanAction.HAND)) }
            lookAtServer()
            waitForText("Anna sagt, das Buch sei dir übergeben worden. Hast du es?")
            // One notification per loan: the newer step takes the place of the older one.
            waitFor { notifications() == setOf<Pair<String, String?>>("Anna sagt, «Emma» sei dir übergeben worden" to "Öffne Shelfmark, um zu bestätigen.") }
            waitForTag("loan_receive")
            waitForTag("loan_not_received")
            shot("74_loan_handed")

            // Away from her shelf the question is not forgotten: a number on the tab, and one on the pocket with the loans.
            back()
            waitFor { hasTag("loansBadge", unmerged = true) }
            scrollListTo("friends", "allLoans")
            waitForText("Wartet auf deine Antwort: 1")
            openLoans()
            waitForText("Wartet auf dich")
            waitForText("«Emma» von Anna")
            tapStep("loan_receive")

            // The book is mine to read: it stands on my shelf as borrowed.
            waitFor { books().singleOrNull()?.ownership == Ownership.BORROWED }
            val copy = book("Emma")
            assertEquals("Anna", copy.borrowedFrom)
            assertEquals(id, copy.loanId)
            assertEquals("Schön, klug und reich.", copy.description)
            waitFor { !hasText("Wartet auf dich") }
            back()
            waitFor { !hasTag("loansBadge", unmerged = true) }
            scrollListTo("friends", "allLoans")
            waitFor { !hasText("Wartet auf deine Antwort") }
            // Anna's own book says who has it, once I said that I do.
            runBlocking {
                anna.server.sync()
                assertEquals("Ben", anna.library.allBooks().single().lentTo)
            }
            // Her shelf tells me since when I have it, and how giving it back goes.
            scrollListTo("friends", "friendCard")
            tap("friendCard")
            waitForTag("friendTab")
            openBook("Emma")
            waitForTag("friendBookSheet")
            // The day is the day I said so, by the server's clock.
            waitForText("Ausgeliehen von Anna seit ${Dates.format(Dates.dayOf(loans().single().receivedAt!!))}.")
            waitForText("Wenn du das Buch zurückgibst, sag es hier. Anna bestätigt es dann.")
            waitForTag("loan_give_back")

            // On my shelf, and on its page: the loan is where "borrowed from" used to be typed in.
            back()
            tap("tabLibrary")
            settle()
            openBook("Emma")
            waitForTag("bookOverview")
            // While I have it, it is a book like any other.
            assertTrue(!hasTag("bookAway"))
            scrollListTo("bookOverview", "bookLoan")
            waitForText("Ausgeliehen von Anna seit")
            waitForText("Zurück bis ${Dates.format(due)}")
            assertTrue(!hasTag("borrowedFrom"))
            shot("75_borrowed_book")

            // I give it back and say so. Until Anna has it, it is borrowed.
            scrollListTo("bookOverview", "loan_give_back")
            tapStep("loan_give_back")
            waitFor { fakeServer.loanStatesOf(anna.email) == listOf("given_back") }
            waitForText("Du hast gesagt, du hast es zurückgegeben. Warte auf die Bestätigung von Anna.")
            waitForTag("loan_undo_give_back")
            assertEquals(Ownership.BORROWED, book("Emma").ownership)

            // She has it back. My copy stays as read, not mine.
            runBlocking {
                anna.server.sync()
                assertNull(anna.server.loanAct(id, LoanAction.TAKE_BACK))
                assertEquals("", anna.library.allBooks().single().lentTo)
            }
            lookAtServer()
            waitFor { book("Emma").ownership == Ownership.NOT_OWNED }
            waitForText("an Anna zurückgegeben.")
            waitFor { ("Anna hat «Emma» zurück" to null) in notifications() }
            assertEquals("Anna", book("Emma").borrowedFrom)
            assertEquals(1, books().size)
            shot("76_read_not_mine")
            // Given back before I finished it, it stands there as an outline of itself, until I say I read it.
            waitFor { textOf("bookAway") == "An Anna zurückgegeben, nicht fertig gelesen" }
            scrollListTo("bookOverview", "status_READ")
            tap("status_READ")
            waitFor { book("Emma").status == ReadingStatus.READ }
            waitFor { !hasTag("bookAway") }
        } finally {
            anna.close()
        }
    }

    @Test fun aFriendBorrowsABookFromMe() {
        useServer()
        val ben = Phone(app, folder, "Ben", fakeServer, serverConfig)
        val myDune = runBlocking { container.library.addBook(Book(title = "Dune", authors = "Frank Herbert")) }
        val me = signUpWithFriends("Anna", ben)
        // Ben asks while my phone is in my pocket.
        runBlocking { assertNull(ben.server.loanAsk(ben.onMyShelf(me, "Dune"), "Für die Ferien?")) }
        try {
            start()
            // Opening the app is enough to hear of it: a notification, and a number on the tab.
            waitFor { ("Ben möchte «Dune» ausleihen" to "Öffne Shelfmark, um zu bestätigen.") in notifications() }
            waitFor { hasTag("loansBadge", unmerged = true) }
            val id = loans().single().id
            tap("tabFriends")
            scrollListTo("friends", "allLoans")
            waitForText("Wartet auf deine Antwort: 1")
            // All loans are one tap away, sorted by what there is to do.
            openLoans()
            waitForText("Wartet auf dich")
            scrollListTo("loans", "loan_agree")
            waitForText("«Dune» für Ben")
            waitForText("Ben möchte dieses Buch ausleihen.")
            waitForText("«Für die Ferien?»")
            shot("82_loan_question")

            // Yes, and back by a day: four weeks from now is what the calendar offers.
            tapStep("loan_agree")
            waitForTag("dueDialog")
            waitForText("«Dune» an Ben verleihen?")
            waitForText("Das Buch ist für Ben reserviert, bis du es übergibst.")
            waitForText("Kein festes Datum")
            tap("dueByDate")
            tap("dueDayOk")
            val due = Dates.today() + 28
            waitFor { loans().single().let { it.state == LoanState.AGREED && it.dueOn == due } }
            // Reserved is not lent: my book has not moved, but nobody else can ask for it.
            assertEquals("", book("Dune").lentTo)
            // My phone tells the server a moment after the tap, and Ben's shelf of my books follows.
            waitFor { runBlocking { ben.server.sync(); !ben.onMyShelf(me, "Dune").available } }
            waitForText("Unterwegs")
            waitForText("Reserviert für Ben.")
            waitForText("Zurück bis ${Dates.format(due)}")
            waitForTag("loan_cancel")
            // The day can be changed for as long as the loan runs, also to none at all, and back.
            tapStep("loan_set_due")
            waitForTag("dueDialog")
            waitForText("Bis wann möchtest du es zurück?")
            tap("dueOpen")
            waitFor { loans().single().dueOn == null }
            waitForText("Kein festes Datum")
            tapStep("loan_set_due")
            tap("dueByDate")
            tap("dueDayOk")
            waitFor { loans().single().dueOn == due }
            waitForText("Zurück bis ${Dates.format(due)}")
            tapStep("loan_hand")
            waitFor { loans().single().state == LoanState.HANDED }
            waitForText("Du hast gesagt, du hast es übergeben. Warte auf die Bestätigung von Ben.")
            waitForTag("loan_undo_hand")
            assertEquals("", book("Dune").lentTo)

            // Ben has it. Now it is lent, and my book says so.
            runBlocking {
                ben.server.sync()
                assertNull(ben.server.loanAct(id, LoanAction.RECEIVE))
            }
            lookAtServer()
            waitFor { book("Dune").lentTo == "Ben" }
            // Since the day he said so, by the server's clock.
            val since = Dates.dayOf(loans().single().receivedAt!!)
            assertEquals(since, book("Dune").lentSince)
            assertEquals(id, book("Dune").loanId)
            waitForText("Verliehen an Ben seit ${Dates.format(since)}.")
            waitFor { ("Ben hat «Dune» jetzt" to null) in notifications() }
            shot("87_loan_lent")

            // The page of my book shows the loan where the controls for lending by hand were.
            tap("loanBook")
            waitForTag("bookOverview")
            // And the book is drawn away, with the words for it.
            waitFor { textOf("bookAway") == "Verliehen an Ben" }
            scrollListTo("bookOverview", "bookLoan")
            waitForText("Verliehen an Ben seit")
            waitForTag("loan_close")
            assertTrue(!hasTag("gotItBack") && !hasTag("lendable"))
            assertTrue(!hasText("Als verliehen markieren"))
            // A book that is out cannot be deleted: the loan would point at nothing.
            compose.onAllNodesWithContentDescription("Mehr").onFirst().performClick()
            tapText("Buch löschen")
            waitForTag("deleteRefused")
            waitForText("Dieses Buch gehört zu einer Ausleihe. Schliesse zuerst die Ausleihe ab")
            tapText("OK")
            waitFor { !hasTag("deleteRefused") }
            assertEquals(1, books().size)

            // He says he gave it back. I confirm, and the book is free again.
            runBlocking { assertNull(ben.server.loanAct(id, LoanAction.GIVE_BACK)) }
            lookAtServer()
            waitForText("Ben sagt, das Buch sei zurückgegeben. Hast du es?")
            waitFor { ("Ben sagt, «Dune» sei zurückgegeben" to "Öffne Shelfmark, um zu bestätigen.") in notifications() }
            waitForTag("loan_not_returned")
            shot("88_loan_back")
            scrollListTo("bookOverview", "loan_take_back")
            tapStep("loan_take_back")
            waitFor { runBlocking { container.library.getBook(myDune) }!!.let { it.lentTo == "" && it.loanId == "" && it.lentSince == null } }
            waitForTag("lendable")
            waitForText("Als verliehen markieren")
            waitFor { !hasTag("bookAway") }
            assertEquals(listOf("returned"), fakeServer.loanStatesOf(myEmail))
            // His copy stays with him as read, not his.
            runBlocking {
                ben.server.sync()
                val copy = ben.library.allBooks().single()
                assertEquals(Ownership.NOT_OWNED, copy.ownership)
                assertEquals("Anna", copy.borrowedFrom)
            }
        } finally {
            ben.close()
        }
    }

    // A dialog with a text field: see the note on ownListsCanBeCreatedAndFilled.
    @Config(sdk = [35], qualifiers = "de")
    @Test fun sayingNoCanComeWithAReason() {
        useServer()
        val ben = Phone(app, folder, "Ben", fakeServer, serverConfig)
        runBlocking { container.library.addBook(Book(title = "Dune", authors = "Frank Herbert")) }
        val me = signUpWithFriends("Anna", ben)
        runBlocking { assertNull(ben.server.loanAsk(ben.onMyShelf(me, "Dune"), "")) }
        try {
            start()
            tap("tabFriends")
            openLoans()
            scrollListTo("loans", "loan_decline")
            tapStep("loan_decline")
            waitForText("Ben absagen?")
            type("loanReason", "Das lese ich gerade selbst.")
            tap("loanConfirm")
            waitFor { fakeServer.loanStatesOf(myEmail) == listOf("declined") }
            // Ben reads why.
            runBlocking {
                assertEquals(listOf<LoanNewsKind?>(LoanNewsKind.DECLINED), (ben.server.sync() as SyncResult.Done).news.map { it.kind })
                assertEquals("Das lese ich gerade selbst.", ben.social.loans.first().single().reason)
            }
            // With me it is among the loans that are over, until I put it away.
            waitForText("Früher")
            waitForText("Du hast Ben abgesagt.")
            waitForText("Grund: Das lese ich gerade selbst.")
            tapStep("loan_hide")
            waitFor { loans().isEmpty() }
            waitForText("Noch keine Ausleihen")
            // The book never moved.
            assertEquals("", book("Dune").lentTo)
        } finally {
            ben.close()
        }
    }

    // Dialogs with a text field: see the note on ownListsCanBeCreatedAndFilled.
    @Config(sdk = [35], qualifiers = "de")
    @Test fun aYesCanBeTakenBackAndABookThatIsOutLookedAfterByHand() {
        useServer()
        val ben = Phone(app, folder, "Ben", fakeServer, serverConfig)
        val myDune = runBlocking { container.library.addBook(Book(title = "Dune", authors = "Frank Herbert")) }
        val me = signUpWithFriends("Anna", ben)
        fun benAsks(): String = runBlocking {
            assertNull(ben.server.loanAsk(ben.onMyShelf(me, "Dune"), ""))
            ben.social.loans.first().first().id
        }
        fun dune() = runBlocking { container.library.getBook(myDune)!! }
        /** From the question to "handed over", on the screen with all the loans. */
        fun sayYesAndHandOver(id: String) {
            lookAtServer()
            waitFor { loans().firstOrNull { it.id == id }?.state == LoanState.ASKED }
            scrollListTo("loans", "loan_agree")
            tapStep("loan_agree")
            // No day is an answer like any other.
            tap("dueOpen")
            waitFor { loans().first { it.id == id }.let { it.state == LoanState.AGREED && it.dueOn == null } }
            scrollListTo("loans", "loan_hand")
            tapStep("loan_hand")
            waitFor { loans().first { it.id == id }.state == LoanState.HANDED }
        }
        val first = benAsks()
        try {
            start()
            tap("tabFriends")
            openLoans()
            scrollListTo("loans", "loan_agree")
            tapStep("loan_agree")
            tap("dueOpen")
            waitFor { loans().singleOrNull()?.state == LoanState.AGREED }
            waitForText("Reserviert für Ben.")
            waitForText("Kein festes Datum")

            // Then I need the book myself after all, and say so.
            tapStep("loan_cancel")
            waitForText("Zusage zurücknehmen?")
            type("loanReason", "Ich brauche es doch selbst.")
            tap("loanConfirm")
            waitFor { fakeServer.loanStatesOf(myEmail) == listOf("cancelled") }
            waitForText("Du hast die Zusage zurückgenommen.")
            waitForText("Grund: Ich brauche es doch selbst.")
            runBlocking {
                ben.server.sync()
                assertEquals("Ich brauche es doch selbst.", ben.social.loans.first().single().reason)
            }
            assertEquals(first, loans().single().id)

            // The next time he gets it. It comes back without him ever saying so, and I close the loan myself.
            val second = benAsks()
            sayYesAndHandOver(second)
            runBlocking {
                ben.server.sync()
                assertNull(ben.server.loanAct(second, LoanAction.RECEIVE))
            }
            lookAtServer()
            waitFor { dune().loanId == second }
            scrollListTo("loans", "loan_close")
            tapStep("loan_close")
            waitForText("Ben hat noch nicht gesagt, dass das Buch zurückgegeben wurde. Die Ausleihe trotzdem abschliessen?")
            tap("loanConfirm")
            waitFor { dune().let { it.lentTo == "" && it.loanId == "" } }
            assertEquals(listOf("cancelled", "returned"), fakeServer.loanStatesOf(myEmail))

            // The third time he has it, he deletes his account, and the loan is gone with it.
            // The book is still with him: its page offers what it offers for a book lent by hand.
            val third = benAsks()
            sayYesAndHandOver(third)
            runBlocking {
                ben.server.sync()
                assertNull(ben.server.loanAct(third, LoanAction.RECEIVE))
            }
            lookAtServer()
            waitFor { dune().loanId == third }
            runBlocking { assertNull(ben.server.deleteAccount()) }
            lookAtServer()
            waitFor { loans().isEmpty() }
            waitForText("Noch keine Ausleihen")
            assertEquals("Ben", dune().lentTo)
            assertEquals(third, dune().loanId)
            back()
            tap("tabLibrary")
            settle()
            openBook("Dune")
            waitForTag("bookOverview")
            scrollListTo("bookOverview", "gotItBack")
            waitForText("Verliehen an Ben seit")
            assertTrue(!hasTag("bookLoan"))
            tap("gotItBack")
            waitFor { dune().let { it.lentTo == "" && it.loanId == "" && it.lentSince == null } }
            waitForTag("lendable")
            // Saying that the book is something else than it was ends what such a loan left on it, too.
            runBlocking { container.library.modify(myDune) { it.copy(lentTo = "Ben", loanId = third) } }
            waitForTag("gotItBack")
            scrollListTo("bookOverview", "own_NOT_OWNED")
            tap("own_NOT_OWNED")
            waitFor { dune().let { it.ownership == Ownership.NOT_OWNED && it.loanId == "" } }
        } finally {
            ben.close()
        }
    }

    @Test fun whoComesSecondIsToldThatTheBookIsTaken() {
        useServer()
        val anna = Phone(app, folder, "Anna", fakeServer, serverConfig)
        val cleo = Phone(app, folder, "Cleo", fakeServer, serverConfig)
        runBlocking {
            anna.library.addBook(Book(title = "Emma", authors = "Jane Austen"))
            anna.library.addBook(Book(title = "Persuasion", authors = "Jane Austen"))
            anna.join()
            cleo.join()
            cleo.server.addFriend(anna.settings.current().friendCode).getOrThrow()
        }
        signUpWithFriends("Ben", anna)
        try {
            start()
            tap("tabFriends")
            scrollListTo("friends", "friendCard")
            tap("friendCard")
            waitForTag("friendTab")

            // Cleo and I both ask for Emma. Anna says yes to Cleo.
            openBook("Emma")
            waitForTag("friendBookSheet")
            tap("askToBorrow")
            waitFor { fakeServer.loanStatesOf(myEmail) == listOf("asked") }
            runBlocking {
                assertNull(cleo.server.loanAsk(cleo.social.friendBooks(anna.id).first().first { it.title == "Emma" }, ""))
                anna.server.sync()
                assertNull(anna.server.loanAct(cleo.social.loans.first().single().id, LoanAction.AGREE))
            }
            lookAtServer()
            // No waiting list: it went to somebody else, and I can ask again later.
            waitForText("Jemand anderes hat es bekommen. Frag später nochmals.")
            waitForText("Dieses Buch kann im Moment nicht ausgeliehen werden.")
            assertTrue(!hasTag("askToBorrow"))
            waitFor { ("«Emma» ging an jemand anderen" to null) in notifications() }
            assertTrue(loans().single().taken)
            shot("77_loan_taken")
            back()

            // Persuasion goes to Cleo a moment before I ask, on a device of Anna's that has not
            // told anybody yet: my copy of her shelf still shows it as free. The server knows better.
            runBlocking {
                assertNull(cleo.server.loanAsk(cleo.social.friendBooks(anna.id).first().first { it.title == "Persuasion" }, ""))
                val asAnna = ServerApi(serverConfig, fakeServer, anna.settings.current().accessToken)
                asAnna.loanAct(asAnna.sync(emptyMap()).loans.first { it.title == "Persuasion" }.id, LoanAction.AGREE)
            }
            scrollListTo("friends", "friendCard")
            tap("friendCard")
            waitForTag("friendTab")
            openBook("Persuasion")
            waitForTag("friendBookSheet")
            tap("askToBorrow")
            waitFor { latestToast() == "Dieses Buch ist für jemand anderen reserviert oder verliehen." }
            assertEquals(1, loans().size)
            assertTrue(books().isEmpty())
        } finally {
            anna.close()
            cleo.close()
        }
    }

    @Test fun aBookThatIsDueIsRemindedOfOnce() {
        useServer()
        // Her phone lives in the same days as mine.
        val anna = Phone(app, folder, "Anna", fakeServer, serverConfig, clockDay = { Dates.today() })
        runBlocking {
            anna.library.addBook(Book(title = "Emma", authors = "Jane Austen"))
            anna.join()
        }
        val me = signUpWithFriends("Ben", anna)
        val today = Dates.today()
        // I have had Emma for a while, and today is the day Anna wanted it back by.
        val id = appDoes {
            assertNull(container.server.loanAsk(container.social.friendBooks(anna.id).first().single(), ""))
            val id = container.social.loans.first().single().id
            anna.server.sync()
            assertNull(anna.server.loanAct(id, LoanAction.AGREE, due = today))
            assertNull(anna.server.loanAct(id, LoanAction.HAND))
            clearNotifications()
            assertNull(container.server.loanAct(id, LoanAction.RECEIVE))
            id
        }
        try {
            // The phone says so, once.
            assertEquals(setOf<Pair<String, String?>>("«Emma» ist bei Anna fällig" to "Heute fällig"), notifications())
            clearNotifications()
            appDoes { assertTrue(container.server.sync() is SyncResult.Done) }
            assertTrue(notifications().isEmpty())
            // Anna is reminded as well, in her words. Her phone is not the one with a screen here.
            val hers = runBlocking { (anna.server.sync() as SyncResult.Done).due.single() }
            assertEquals(1, Notifier.announce(app, SyncResult.Done(due = listOf(hers))))
            assertEquals(setOf<Pair<String, String?>>("Ben wollte «Emma» bis jetzt zurückbringen" to "Heute fällig"), notifications())
            clearNotifications()

            // She moves the day, to one that is past already: another day, another reminder.
            appDoes {
                assertNull(anna.server.loanAct(id, LoanAction.SET_DUE, due = today - 3))
                assertTrue(container.server.sync() is SyncResult.Done)
            }
            val late = "War am ${Dates.format(today - 3)} fällig"
            assertEquals(setOf("Anna hat das Datum für «Emma» geändert" to null, "«Emma» ist bei Anna fällig" to late), notifications())

            // Tapping it leads to the loans, where the book stands as overdue.
            start(Intent(app, MainActivity::class.java).setAction(Notifier.ACTION_OPEN_LOANS))
            waitForTag("loans")
            waitForText("Ausgeliehen")
            waitForText("«Emma» von Anna")
            waitForText(late)
            waitForTag("loan_give_back")
            shot("78_loan_overdue")
            assertEquals(me, runBlocking { anna.social.loans.first().single().peerId })
        } finally {
            anna.close()
        }
    }

    @Test fun whatAFriendDoesToALoanIsAnnounced() {
        val manager = app.getSystemService(android.app.NotificationManager::class.java)
        fun loan(id: String, lender: Boolean, peer: String, title: String, state: LoanState, reason: String = "") =
            Loan(id = id, lender = lender, peerId = "p-$peer", peerName = peer, bookId = 1, title = title, state = state, reason = reason)
        val asked = loan("loan-1", lender = true, peer = "Ben", title = "Dune", state = LoanState.ASKED)
        val taken = loan("loan-2", lender = false, peer = "Clara", title = "Emma", state = LoanState.DECLINED, reason = "taken")
        val news = SyncResult.Done(news = listOf(LoanNews(asked, LoanNewsKind.ASKED), LoanNews(taken, LoanNewsKind.TAKEN)))
        // Without the permission nothing is shown, and nothing breaks.
        assertEquals(0, Notifier.announce(app, news))
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        assertEquals(2, Notifier.announce(app, news))
        // A step that waits for my own tap says so. News that is only news does not.
        assertEquals(setOf("Ben möchte «Dune» ausleihen" to "Öffne Shelfmark, um zu bestätigen.", "«Emma» ging an jemand anderen" to null), notifications())
        assertEquals(0, Notifier.announce(app, SyncResult.Done()))

        // The next step of the same loan takes the place of the last one: one notification per loan.
        val handed = loan("loan-3", lender = false, peer = "Anna", title = "Momo", state = LoanState.HANDED)
        assertEquals(1, Notifier.announce(app, SyncResult.Done(news = listOf(LoanNews(handed, LoanNewsKind.HANDED)))))
        assertEquals(1, Notifier.announce(app, SyncResult.Done(news = listOf(LoanNews(asked.copy(state = LoanState.WITHDRAWN), LoanNewsKind.WITHDRAWN)))))
        assertEquals(
            setOf("Ben fragt nicht mehr nach «Dune»" to null, "«Emma» ging an jemand anderen" to null, "Anna sagt, «Momo» sei dir übergeben worden" to "Öffne Shelfmark, um zu bestätigen."),
            notifications(),
        )
        // A tap that was taken back has no words. What was said about it is taken back with it.
        assertEquals(0, Notifier.announce(app, SyncResult.Done(news = listOf(LoanNews(handed.copy(state = LoanState.AGREED), null)))))
        assertEquals(2, shadowOf(manager).allNotifications.size)
        // Somebody who gave no name is still somebody.
        clearNotifications()
        Notifier.announce(app, SyncResult.Done(news = listOf(LoanNews(asked.copy(peerName = ""), LoanNewsKind.ASKED))))
        assertEquals(setOf<Pair<String, String?>>("Jemand möchte «Dune» ausleihen" to "Öffne Shelfmark, um zu bestätigen."), notifications())

        // Tapping a notification leads to the loans.
        start(Intent(app, MainActivity::class.java).setAction(Notifier.ACTION_OPEN_LOANS))
        waitForTag("loans")
        waitForText("Noch keine Ausleihen")
    }

    @Test fun inFrontTheAppAsksTheServerOnceAMinuteAndInTheBackgroundNotAtAll() {
        useServer()
        val ben = Phone(app, folder, "Ben", fakeServer, serverConfig)
        runBlocking { container.library.addBook(Book(title = "Dune", authors = "Frank Herbert")) }
        val me = signUpWithFriends("Anna", ben)
        fun asked() = fakeServer.calls["shelfmark_sync"] ?: 0
        val before = asked()
        try {
            start()
            // Coming to the front asks at once.
            waitFor { asked() > before }
            // The app also saves a change to the library a few seconds after it. That is over before the minute is.
            ShadowLooper.idleMainLooper(6, TimeUnit.SECONDS)
            waitFor { !container.server.status.value.running }
            settle()
            val first = asked()
            // Ben asks for a book. Nobody touches my phone, and a minute later it knows.
            runBlocking { assertNull(ben.server.loanAsk(ben.onMyShelf(me, "Dune"), "")) }
            ShadowLooper.idleMainLooper(61, TimeUnit.SECONDS)
            waitFor { asked() > first }
            waitFor { loans().singleOrNull()?.state == LoanState.ASKED }
            waitFor { hasTag("loansBadge", unmerged = true) }
            waitFor { !container.server.status.value.running }
            settle()

            // Out of sight the app asks nothing, however long.
            scenario!!.moveToState(Lifecycle.State.CREATED)
            val inBackground = asked()
            ShadowLooper.idleMainLooper(10, TimeUnit.MINUTES)
            settle()
            assertEquals(inBackground, asked())
            // Back in front it asks right away.
            scenario!!.moveToState(Lifecycle.State.RESUMED)
            waitFor { asked() > inBackground }
        } finally {
            ben.close()
        }
    }

    @Test fun myOwnListsAreShelvesBelowTheOthers() {
        runBlocking {
            SampleBooks.create(Dates.today()).forEach { container.library.addBook(it) }
            val favourites = container.library.createShelf("Lieblinge")
            container.library.createShelf("Urlaub")
            container.library.setOnShelf(book("Dracula").id, favourites, true)
            container.library.setOnShelf(book("Faust").id, favourites, true)
            container.settings.setViewMode(ViewMode.SPINES)
            container.settings.setProfileName("Martin")
            // Scrolling in a test waits until everything stands still, which a flickering candle never does.
            container.settings.setMotion(false)
        }
        val shelves = runBlocking { container.library.shelves.first() }
        val favourites = shelves.first { it.name == "Lieblinge" }
        val holiday = shelves.first { it.name == "Urlaub" }
        start()
        waitForTag("spineShelf")
        // The shelf says hello and offers the book being read.
        waitForTag("greeting")
        waitForText(", Martin")
        waitForText("10 Bücher in deinen Regalen")
        waitForTag("continueReading")
        waitForText("Seite 120 von 256")

        // With "All" selected, each list of my own is a shelf, the empty one too.
        scrollListTo("spineShelf", "shelf_list_${favourites.id}")
        waitForText("Lieblinge")
        scrollListTo("spineShelf", "emptyShelf_list_${holiday.id}")
        waitForText("Urlaub")
        waitForText("Dieses Regal ist noch leer")
        shot("46_own_lists_as_shelves")

        // Covers show them the same way.
        appDoes { container.settings.setViewMode(ViewMode.COVERS) }
        waitForTag("coverShelf")
        scrollListTo("coverShelf", "emptyShelf_list_${holiday.id}")
        shot("47_own_lists_covers")

        // The heading still leads to the list alone.
        scrollListTo("coverShelf", "shelf_list_${favourites.id}")
        tap("shelf_list_${favourites.id}")
        waitForText("2 Bücher")
        settle()
        assertTrue(compose.onAllNodesWithContentDescription("Der Prozess").fetchSemanticsNodes().isEmpty())
    }

    /** Opens the view to decorate the shelf at one of its tabs. */
    private fun openDecorate(tab: String) {
        tap("menuDecorate")
        tap("decorateTab_$tab")
    }

    /** A tap on something in that view. The shelf goes on moving behind it, so nothing waits for it to come to rest. */
    private fun tapDecorate(tag: String) {
        waitForTag(tag)
        compose.bringInSight(tag) { settle() }
        tap(tag)
    }

    @Test fun theShelfIsAliveAndCanBeStilled() {
        runBlocking {
            SampleBooks.create(Dates.today()).forEach { container.library.addBook(it) }
            container.settings.setViewMode(ViewMode.SPINES)
            // Everything that moves, on one shelf.
            listOf(OrnamentKind.CANDLE, OrnamentKind.MUG, OrnamentKind.CAT, OrnamentKind.CLOCK, OrnamentKind.BOOKSTACK, OrnamentKind.LAMP)
                .forEachIndexed { index, kind -> container.library.addOrnament("READING", kind, 1 + index) }
        }
        start()
        waitForTag("spineShelf")
        waitFor { compose.onAllNodesWithContentDescription("Schlafende Katze").fetchSemanticsNodes().isNotEmpty() }
        waitFor { compose.onAllNodesWithContentDescription("Bücherstapel").fetchSemanticsNodes().isNotEmpty() }
        // Somewhere a book leans on its neighbour.
        waitForTag("leaning")
        shot("48_lively_shelf")
        // A book can still be taken out while everything moves.
        openBook("Der Prozess")
        waitForTag("bookOverview")
        back()

        // And all of it can be switched off.
        openDecorate("MOOD")
        tapDecorate("motion")
        waitFor { !settingsNow().motion }
        tap("decorateClose")
        waitForTag("spineShelf")
        shot("49_still_shelf")
    }

    @Test fun aBookThatIsNotHereStandsThereAsItsOutline() {
        val today = Dates.today()
        // Given back to Lena before it was finished: the copies a loan leaves, in every list.
        fun givenBack(title: String, status: ReadingStatus, loan: String) =
            Book(title = title, authors = "Lena Berg", pageCount = 200, currentPage = if (status == ReadingStatus.READING) 40 else 0, status = status, ownership = Ownership.NOT_OWNED, borrowedFrom = "Lena", loanId = loan)
        runBlocking {
            // Lent through a loan: what the loan writes on the lender's book while it is out.
            container.library.addBook(Book(title = "Dune", authors = "Frank Herbert", lentTo = "Ben", lentSince = today - 3, loanId = "7c1e2f30-5b0a-4d4e-8a61-0d9b6e2c4f11"))
            container.library.addBook(Book(title = "Emma", authors = "Jane Austen"))
            container.library.addBook(givenBack("Momo", ReadingStatus.NONE, "11111111-0000-4000-8000-000000000001"))
            container.library.addBook(givenBack("Faust", ReadingStatus.READING, "11111111-0000-4000-8000-000000000002"))
            container.library.addBook(givenBack("Der Prozess", ReadingStatus.WISHLIST, "11111111-0000-4000-8000-000000000003"))
            container.library.addBook(givenBack("Die Wand", ReadingStatus.ABANDONED, "11111111-0000-4000-8000-000000000004"))
            container.library.addBook(givenBack("Stiller", ReadingStatus.READ, "11111111-0000-4000-8000-000000000005"))
            // Borrowed and still with the reader: here. A wish that was never borrowed, and one that says it is owned: not mine.
            container.library.addBook(Book(title = "Effi Briest", authors = "Theodor Fontane", ownership = Ownership.BORROWED, borrowedFrom = "Lena", loanId = "11111111-0000-4000-8000-000000000006"))
            container.library.addBook(Book(title = "Siddhartha", authors = "Hermann Hesse", status = ReadingStatus.WISHLIST, ownership = Ownership.NOT_OWNED))
            container.library.addBook(Book(title = "Homo faber", authors = "Max Frisch", status = ReadingStatus.WISHLIST, ownership = Ownership.OWNED))
            // Scrolling in a test waits until everything stands still. Without movement a book that changes jumps instead of fading.
            container.settings.setMotion(false)
        }
        val unfinished = "An Lena zurückgegeben, nicht fertig gelesen"
        start()

        // Cover by cover, what a screen reader hears.
        assertEquals("Verliehen an Ben", awaySaid("coverShelf", "Dune"))
        listOf("Momo", "Faust", "Der Prozess", "Die Wand").forEach { assertEquals(it, unfinished, awaySaid("coverShelf", it)) }
        listOf("Siddhartha", "Homo faber").forEach { assertEquals(it, "Nicht im Besitz", awaySaid("coverShelf", it)) }
        listOf("Stiller", "Effi Briest", "Emma").forEach { assertNull(it, awaySaid("coverShelf", it)) }
        // The book being read is one of them, and its card says so.
        scrollListTo("coverShelf", "continueReading")
        waitFor { textOf("awayWords") == unfinished }
        shot("54_away_covers")

        // The same on the spines.
        appDoes { container.settings.setViewMode(ViewMode.SPINES) }
        assertEquals("Verliehen an Ben", awaySaid("spineShelf", "Dune"))
        assertEquals(unfinished, awaySaid("spineShelf", "Die Wand"))
        assertNull(awaySaid("spineShelf", "Stiller"))
        shot("55_away_spines")

        // In the list the words stand next to the book.
        appDoes { container.settings.setViewMode(ViewMode.LIST) }
        scrollToText("bookList", "Verliehen an Ben")
        scrollToText("bookList", unfinished)
        shot("56_away_list")

        // Given back unfinished and then read to the end: a book like any other.
        scrollToText("bookList", "Momo")
        tapText("Momo")
        waitForTag("bookOverview")
        waitFor { textOf("bookAway") == unfinished }
        shot("57_away_book_page")
        tap("status_READ")
        waitFor { book("Momo").status == ReadingStatus.READ }
        waitFor { !hasTag("bookAway") }
        back()
        appDoes { container.settings.setViewMode(ViewMode.COVERS) }
        waitForTag("coverShelf")
        assertNull(awaySaid("coverShelf", "Momo"))
        // Read again, it is out of reach again.
        runBlocking { container.library.setStatus(book("Momo").id, ReadingStatus.READING) }
        waitFor { awaySaid("coverShelf", "Momo") == unfinished }

        // Lent by hand: away until it is back.
        runBlocking { container.library.modify(book("Emma").id) { it.copy(lentTo = "Clara", lentSince = today) } }
        waitFor { awaySaid("coverShelf", "Emma") == "Verliehen an Clara" }
        openBook("Emma")
        waitForTag("bookOverview")
        waitFor { textOf("bookAway") == "Verliehen an Clara" }
        scrollListTo("bookOverview", "gotItBack")
        tap("gotItBack")
        waitFor { book("Emma").lentTo.isEmpty() }
        waitFor { !hasTag("bookAway") }
        back()
        assertNull(awaySaid("coverShelf", "Emma"))

        // What is lent out has a filter of its own, and there too it is drawn away.
        pullCard()
        assertEquals("Verliehen, 1", wordsOf("filter_LENT"))
        tap("filter_LENT")
        // The card has gone back into its box, and the note on the wall says what is shown.
        waitFor { !hasTag("pulledCard") }
        waitForTag("shownNote")
        waitForText("1 Buch")
        assertEquals("Verliehen an Ben", awaySaid("coverShelf", "Dune"))
    }

    @Test fun booksForAdultsWaitBehindAQuestion() {
        val (gent, naechte, wache) = FakeCatalogue.nights
        fun adults() = runBlocking { container.settings.current().adultBooks }
        fun listed(book: RemoteBook) = hasTag("cartToggle_" + Cart.keyOf(book.toBook()))
        start()
        tap("addBook")
        tap("addSearch")
        type("searchField", "nacht")
        waitForText(gent.title)
        // The one for adults is not among the hits, and that is said.
        waitForText("1 Buch für Erwachsene ist ausgeblendet.")
        assertTrue(listed(wache) && !listed(naechte))
        shot("22_search_adults_hidden")

        // The lookup by its number knows more about the third than the search did: it is put away again, and the age is asked for.
        tapText(wache.title)
        waitForText("Dieses Buch ist für Erwachsene.")
        waitForText("Bist du mindestens 18?")
        assertFalse(hasTag("previewSheet"))
        tap("ageNo")
        waitFor { !hasTag("ageQuestion") }
        waitForText("2 Bücher für Erwachsene sind ausgeblendet.")
        assertTrue(listed(gent) && !listed(wache) && !adults())

        // Whoever is 18 sees them all from now on.
        tap("adultsShow")
        waitForTag("ageQuestion")
        assertFalse(hasText("Dieses Buch ist für Erwachsene."))
        shot("23_search_age")
        tap("ageYes")
        waitFor { adults() && listed(naechte) && listed(wache) }
        assertFalse(hasTag("adultsHidden"))
        tapText(wache.title)
        waitForTag("previewSheet")
        waitForText("Nur für Erwachsene.")
        back()
        waitFor { !hasTag("previewSheet") }
        back()

        // The settings know it, and take it back without a question. Switching it on asks again.
        tap("openSettings")
        fun ticked() = compose.onNodeWithTag("adultBooks").fetchSemanticsNode().config[SemanticsProperties.ToggleableState] == ToggleableState.On
        scrollTo("adultBooks")
        assertTrue(ticked())
        tap("adultBooks")
        waitFor { !adults() && !ticked() }
        tap("adultBooks")
        waitForTag("ageQuestion")
        shot("29_settings_age")
        tap("ageNo")
        waitFor { !hasTag("ageQuestion") }
        assertFalse(adults() || ticked())
        tap("adultBooks")
        tap("ageYes")
        waitFor { adults() && ticked() }
    }

    @Test fun aBookForAdultsInFrontOfTheScannerAsksFirst() {
        val book = FakeCatalogue.nights[1]
        start()
        tap("addBook")
        tap("addScan")
        type("isbnField", book.isbn)
        tap("isbnLookup")
        waitForText("Dieses Buch ist für Erwachsene.")
        assertFalse(hasText(book.title))
        tap("ageNo")
        waitFor { !hasTag("ageQuestion") }
        // Straight onto the cart it is asked as well, and then the book is on it.
        tap("cartStraight")
        tap("isbnLookup")
        waitForTag("ageQuestion")
        assertTrue(container.cart.cart.value.items.isEmpty())
        tap("ageYes")
        waitFor { container.cart.cart.value.items.map { it.book.title } == listOf(book.title) }
        assertTrue(runBlocking { container.settings.current().adultBooks })
        // From now on nobody asks.
        tap("cartStraight")
        retype("isbnField", FakeCatalogue.nights[2].isbn)
        tap("isbnLookup")
        waitForTag("previewSheet")
        waitForText(FakeCatalogue.nights[2].title)
        assertFalse(hasTag("ageQuestion"))
    }

    @Test fun threeVolumesOfOneSearchAreShelvedTogether() {
        val potter = FakeCatalogue.potter
        val holiday = runBlocking {
            // The fourth volume stands on the shelf already, in another edition.
            container.library.addBook(Book(title = potter[3].title, authors = "J. K. Rowling", isbn = "9783551354048"))
            container.library.createShelf("Ferien")
        }
        start()
        tap("addBook")
        tap("addSearch")
        type("searchField", "harry potter")
        waitForText(potter[0].title)
        // Seven books, one search: three of them onto the cart, one tap each.
        fun toggle(book: RemoteBook) {
            scrollListTo("searchResults", "cartToggle_" + Cart.keyOf(book.toBook()))
            tap("cartToggle_" + Cart.keyOf(book.toBook()))
        }
        toggle(potter[0])
        waitForText("1 Buch auf dem Bücherwagen")
        toggle(potter[1])
        toggle(potter[2])
        waitForText("3 Bücher auf dem Bücherwagen")
        fun said(book: RemoteBook) = compose.onNodeWithTag("cartToggle_" + Cart.keyOf(book.toBook())).fetchSemanticsNode().config
        assertEquals(listOf("Auf dem Bücherwagen"), said(potter[2])[SemanticsProperties.ContentDescription])
        assertEquals(ToggleableState.On, said(potter[2])[SemanticsProperties.ToggleableState])
        // The same button takes a book off again.
        toggle(potter[1])
        waitForText("2 Bücher auf dem Bücherwagen")
        toggle(potter[1])
        waitForText("3 Bücher auf dem Bücherwagen")
        assertEquals(listOf(potter[0], potter[2], potter[1]).map { it.title }, container.cart.cart.value.items.map { it.book.title })
        // A tap on a result still opens it, and from there it goes onto the shelf or onto the cart.
        scrollListTo("searchResults", "cartToggle_" + Cart.keyOf(potter[3].toBook()))
        tapText(potter[3].title)
        waitForTag("previewSheet")
        tap("previewCart")
        waitForText("4 Bücher auf dem Bücherwagen")
        waitFor { !hasTag("previewSheet") }
        shot("24_search_cart")
        assertEquals(1, books().size)

        tap("openCart")
        waitForTag("cartList")
        // The one that is on the shelf already is said to be, and left out.
        waitFor { hasTag("alreadyHere_" + Cart.keyOf(potter[3].toBook()), unmerged = true) }
        waitForText("Alle 3 Bücher einräumen")
        // For all of them: on the holiday list.
        tap("all_list_$holiday")
        waitFor { container.cart.cart.value.forAll.listIds == listOf(holiday) }
        // The second volume is a wish, unlike the others.
        tap("cartItem_" + Cart.keyOf(potter[1].toBook()))
        waitForTag("cartOne")
        tap("one_status_WISHLIST")
        tap("cartOneDone")
        waitFor { !hasTag("cartOne") }
        // Then all of them are read, all but the one that was set apart.
        tap("all_status_READ")
        waitFor { container.cart.cart.value.forAll.status == ReadingStatus.READ }
        waitFor { textOf("cartSettings_" + Cart.keyOf(potter[1].toBook())) == "Wunschliste · Nicht im Besitz · Ferien" }
        assertEquals("Gelesen · Besitze ich · Ferien", textOf("cartSettings_" + Cart.keyOf(potter[0].toBook())))
        shot("25_cart")

        tap("shelveCart")
        waitFor { latestToast() == "3 Bücher eingeräumt" }
        // Shelved, the cart is empty and the reader is on the shelf.
        waitForTag("coverShelf")
        waitFor { container.cart.cart.value.count == 0 }
        assertTrue(!hasTag("cartList"))
        val shelved = books()
        assertEquals(4, shelved.size)
        val stone = shelved.single { it.title == potter[0].title }
        assertEquals(ReadingStatus.READ, stone.status)
        assertEquals(Ownership.OWNED, stone.ownership)
        assertEquals(Dates.today(), stone.finishedOn)
        assertEquals(potter[0].isbn, stone.isbn)
        val chamber = shelved.single { it.title == potter[1].title }
        assertEquals(ReadingStatus.WISHLIST, chamber.status)
        assertEquals(Ownership.NOT_OWNED, chamber.ownership)
        assertEquals(ReadingStatus.READ, shelved.single { it.title == potter[2].title }.status)
        // The fourth was not put there a second time.
        assertEquals(1, shelved.count { it.title == potter[3].title })
        val onHoliday = runBlocking { container.library.links.first() }.filter { it.shelfId == holiday }.map { it.bookId }.toSet()
        assertEquals(shelved.filter { it.title in potter.take(3).map(RemoteBook::title) }.map { it.id }.toSet(), onHoliday)
        // Every one of them has an id of its own, made the way every id is made.
        assertEquals(4, shelved.map { it.id }.toSet().size)
    }

    @Test fun theScannerPutsEveryBookStraightOntoTheCart() {
        val potter = FakeCatalogue.potter
        runBlocking { container.library.addBook(FakeCatalogue.vorleser.toBook()) }
        start()
        tap("addBook")
        tap("addScan")
        tap("cartStraight")
        waitFor { container.cart.straight.value }

        // A typed number is a scan: the book goes onto the cart, and the scanner waits for the next one.
        retype("isbnField", potter[0].isbn)
        tap("isbnLookup")
        waitForText("Auf dem Bücherwagen: ${potter[0].title}")
        waitForText("1 Buch auf dem Bücherwagen")
        waitFor { hasTag("isbnField") && inputOf("isbnField").isEmpty() }
        assertTrue(!hasTag("previewSheet"))
        shot("32_scan_straight")

        // The same book again is not put there twice.
        retype("isbnField", potter[0].isbn)
        tap("isbnLookup")
        waitForText("Liegt schon auf dem Bücherwagen: ${potter[0].title}")
        // Nor one that stands on the shelf.
        retype("isbnField", FakeCatalogue.vorleser.isbn)
        tap("isbnLookup")
        waitForText("Steht schon in deinem Regal: Der Vorleser")
        retype("isbnField", potter[1].isbn)
        tap("isbnLookup")
        waitForText("2 Bücher auf dem Bücherwagen")
        assertEquals(listOf(potter[0].title, potter[1].title), container.cart.cart.value.items.map { it.book.title })
        assertEquals(1, books().size)

        // The switch stays as it was set, the next time too.
        back()
        tap("addBook")
        tap("addScan")
        waitFor { compose.onAllNodesWithTag("cartStraight").fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.ToggleableState) == ToggleableState.On }

        // Without it, a scan opens the book as before, and the cart is one button of it.
        tap("cartStraight")
        waitFor { !container.cart.straight.value }
        retype("isbnField", potter[2].isbn)
        tap("isbnLookup")
        waitForTag("previewSheet")
        tap("previewCart")
        waitForText("3 Bücher auf dem Bücherwagen")

        tap("openCart")
        waitForText("Alle 3 Bücher einräumen")
        tap("shelveCart")
        waitFor { latestToast() == "3 Bücher eingeräumt" }
        waitFor { books().size == 4 }
        waitForTag("coverShelf")
    }

    @Test fun theCartIsThereUntilItIsShelvedOrEmptied() {
        start()
        tap("addBook")
        // An empty cart is not mentioned.
        waitForTag("addManual")
        assertTrue(!hasTag("addCart"))
        // A book typed in by hand goes onto the cart, and the form goes back to where it came from.
        tap("addManual")
        type("fieldTitle", "Die Wand")
        type("fieldAuthors", "Marlen Haushofer")
        assertTrue(!hasTag("cartBar"))
        scrollTo("editToCart")
        tap("editToCart")
        waitForTag("addBook")
        settle()
        assertEquals(listOf("Die Wand"), container.cart.cart.value.items.map { it.book.title })
        assertTrue(books().isEmpty())

        // While the cart holds books, every way of adding them says so.
        tap("addBook")
        waitForTag("addCart")
        waitForText("1 Buch auf dem Bücherwagen")
        tap("addSearch")
        waitForTag("cartBar")
        waitForText("1 Buch auf dem Bücherwagen")
        back()
        tap("addBook")
        tap("addScan")
        waitForTag("cartBar")
        back()
        tap("addBook")
        tap("addManual")
        waitForTag("cartBar")
        scrollTo("openCart")
        tap("openCart")
        waitForTag("cartList")
        waitForText("Die Wand")
        back()
        back()

        // The app is closed and opened again: the cart is still there.
        scenario!!.close()
        container.scope.cancel()
        container.database.close()
        container = AppContainer(
            context = app,
            database = AppDatabase.inMemory(app),
            lookupOverride = BookLookup(listOf(FakeCatalogue)),
            settingsStore = PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "again.preferences_pb") },
            coverProbeOverride = ImageProbe { false },
            serverConfig = null,
            calendar = { calendarDay },
        )
        app.container = container
        start()
        tap("addBook")
        waitForText("1 Buch auf dem Bücherwagen")
        tap("addCart")
        waitForTag("cartList")
        waitForText("Die Wand")
        shot("26_cart_after_restart")

        // Emptying it asks first.
        tap("cartClear")
        waitForText("Alle Bücher vom Wagen nehmen?")
        tap("cartClearConfirm")
        waitForTag("cartEmpty")
        waitForText("Der Bücherwagen ist leer")
        assertEquals(0, container.cart.cart.value.count)
        back()
        tap("addBook")
        waitForTag("addManual")
        assertTrue(!hasTag("addCart"))
    }

    @Test fun swipingBackMovesThePageAsideAndTakesItsOfferAlong() {
        runBlocking { container.library.addBook(Book(title = "Dune", authors = "Frank Herbert", pageCount = 600)) }
        start()
        openBook("Dune")
        waitForTag("bookOverview")
        settle()
        val width = screenWidth()
        // A move to another list offers to take it back, at the bottom of the page.
        tap("status_READING")
        waitForText("Rückgängig")

        // The finger comes from the left edge and is halfway: the page is halfway to the right,
        // as large as ever, and the shelf below shows under a veil.
        val still = boundsOf("bookOverview")
        swipeBack(BackEventCompat.EDGE_LEFT, 0.5f)
        waitFor { kotlin.math.abs(boundsOf("bookOverview").left - width / 2) < width * 0.05f }
        // Its top and bottom stay where they were: nothing is scaled.
        assertEquals(still.top, boundsOf("bookOverview").top, 1f)
        assertEquals(still.bottom, boundsOf("bookOverview").bottom, 1f)
        assertTrue(hasTag("backVeil"))
        // The offer went with the gesture: it does not stay behind where the page was.
        waitFor { !hasText("Rückgängig") }
        shot("17_swipe_back")

        // Let go short of the point: the page comes back.
        takeSwipeBack()
        waitFor { kotlin.math.abs(boundsOf("bookOverview").left) < 1f }
        waitFor { !hasTag("backVeil") }
        assertTrue(!hasText("Rückgängig"))
        // The move stays: only the offer to take it back went away.
        assertEquals(ReadingStatus.READING, book("Dune").status)

        // From the right edge the page goes to the left. What is off the screen is not measured, so its right edge tells.
        swipeBack(BackEventCompat.EDGE_RIGHT, 0.3f)
        waitFor { kotlin.math.abs(boundsOf("bookOverview").right - width * 0.7f) < width * 0.05f }
        takeSwipeBack()
        waitFor { kotlin.math.abs(boundsOf("bookOverview").left) < 1f }

        // Past the point: the page leaves and the shelf is there, with nothing of the page left on it.
        tap("status_READ")
        waitForText("Rückgängig")
        swipeBack(BackEventCompat.EDGE_LEFT, 0.7f)
        letGo()
        waitFor { !hasTag("bookOverview") }
        waitForTag("coverShelf")
        waitFor { !hasTag("backVeil") }
        assertTrue(!hasText("Rückgängig"))
        assertEquals(ReadingStatus.READ, book("Dune").status)

        // The back button of the three-button bar is no swipe: it goes back the way it always did.
        openBook("Dune")
        waitForTag("bookOverview")
        back()
        waitFor { !hasTag("bookOverview") }
        waitForTag("coverShelf")
    }

    @Test fun withoutMovementASwipeBackIsAPlainCut() {
        runBlocking {
            container.library.addBook(Book(title = "Dune", authors = "Frank Herbert", pageCount = 600))
            container.settings.setMotion(false)
        }
        start()
        openBook("Dune")
        waitForTag("bookOverview")
        settle()
        tap("status_READING")
        waitForText("Rückgängig")
        swipeBack(BackEventCompat.EDGE_LEFT, 0.6f)
        settle()
        // Nothing moves and nothing darkens while the finger is down, but the offer is put away all the same.
        assertEquals(0f, boundsOf("bookOverview").left, 1f)
        assertTrue(!hasTag("backVeil"))
        waitFor { !hasText("Rückgängig") }
        letGo()
        waitFor { !hasTag("bookOverview") }
        waitForTag("coverShelf")
    }

    @Test fun aBookIsTurnedToShowItsCoverAmongTheSpines() {
        val (dune, emma) = runBlocking {
            val dune = container.library.addBook(Book(title = "Dune", authors = "Frank Herbert", pageCount = 896, format = BookFormat.HARDCOVER))
            val emma = container.library.addBook(Book(title = "Emma", authors = "Jane Austen", pageCount = 474))
            container.library.addBook(Book(title = "Momo", authors = "Michael Ende", pageCount = 300))
            container.library.addBook(Book(title = "Faust", authors = "Johann Wolfgang von Goethe", pageCount = 500))
            container.settings.setViewMode(ViewMode.SPINES)
            // A test waits for the shelf to stand still, which a lively one never does.
            container.settings.setMotion(false)
            dune to emma
        }
        start()
        waitForTag("spineShelf")
        assertTrue(!hasTag("faceOut_$dune"))
        // A spine offers to be turned, by name for a screen reader.
        assertEquals(listOf("Cover im Regal zeigen"), actionsOf("Dune"))

        // A long press turns it. The phone says so, and the book shows its cover between the spines.
        longPress("Dune")
        waitFor { book("Dune").faceOut }
        waitFor { latestToast() == "Zeigt in «Ungelesen» das Cover" }
        waitForTag("faceOut_$dune")
        // As wide as a cover as tall as its spine would be, at 2.625 pixels a dp.
        assertEquals(faceOutWidth("Dune", BookFormat.HARDCOVER) * 2.625f, boundsOf("faceOut_$dune").width, 3f)
        shot("58_face_out")
        // Turned, it offers to be turned back.
        assertEquals(listOf("Rücken im Regal zeigen"), actionsOf("Dune"))
        doAction("Dune", "Rücken im Regal zeigen")
        waitFor { !book("Dune").faceOut }
        waitFor { latestToast() == "Zeigt in «Ungelesen» den Rücken" }
        waitFor { !hasTag("faceOut_$dune") }
        doAction("Emma", "Cover im Regal zeigen")
        waitFor { book("Emma").faceOut }
        waitForTag("faceOut_$emma")

        // On its page a tick says the same and turns it as well.
        openBook("Emma")
        waitForTag("bookOverview")
        scrollListTo("bookOverview", "faceOut")
        waitForText("Cover zeigen")
        assertEquals(ToggleableState.On, ticked("faceOut"))
        tap("faceOut")
        waitFor { !book("Emma").faceOut && ticked("faceOut") == ToggleableState.Off }
        tap("faceOut")
        waitFor { book("Emma").faceOut }
        back()
        waitForTag("faceOut_$emma")
        // The covers and the list know nothing of it.
        appDoes { container.settings.setViewMode(ViewMode.COVERS) }
        waitForTag("coverShelf")
        assertTrue(!hasTag("faceOut_$emma"))
        assertTrue(actionsOf("Emma").isEmpty())
    }

    @Test fun aBookShowsItsCoverOnOneShelfAndItsSpineOnAnother() {
        val (dune, fantasy) = runBlocking {
            val fantasy = container.library.createShelf("Fantasy")
            val dune = container.library.addBook(Book(title = "Dune", authors = "Frank Herbert", pageCount = 896, format = BookFormat.HARDCOVER), listOf(fantasy))
            container.library.addBook(Book(title = "Momo", authors = "Michael Ende", pageCount = 300))
            container.settings.setViewMode(ViewMode.SPINES)
            container.settings.setMotion(false)
            dune to fantasy
        }
        fun onTheList() = runBlocking { container.library.linksOf(dune).first().single().faceOut }
        fun covers() = compose.onAllNodesWithTag("faceOut_$dune").fetchSemanticsNodes().size
        start()
        waitForTag("spineShelf")
        // The owner's wish: the cover on "Ungelesen", and on "Fantasy" the spine.
        longPress("Dune")
        waitFor { book("Dune").faceOut }
        waitFor { latestToast() == "Zeigt in «Ungelesen» das Cover" }
        assertEquals(false, onTheList())
        scrollListTo("spineShelf", "shelf_list_$fantasy")
        settle()
        assertEquals(1, covers())

        // On its page every shelf it stands on has a box to tick, the one of its status first.
        openBook("Dune")
        waitForTag("bookOverview")
        scrollListTo("bookOverview", "faceOutOn_$fantasy")
        waitForText("Das gilt für jedes Regal einzeln.")
        assertEquals(ToggleableState.On, ticked("faceOut"))
        assertEquals(ToggleableState.Off, ticked("faceOutOn_$fantasy"))
        assertTrue(boundsOf("faceOut").left < boundsOf("faceOutOn_$fantasy").left)
        shotInBothLights("186_face_out_per_shelf")
        tap("faceOutOn_$fantasy")
        waitFor { onTheList() == true }
        assertTrue(book("Dune").faceOut)
        tap("faceOut")
        waitFor { !book("Dune").faceOut }
        assertEquals(true, onTheList())
        assertEquals(ToggleableState.On, ticked("faceOutOn_$fantasy"))
        back()

        // Now it is the other way round. Turned back on the list, the message names the list.
        waitForTag("spineShelf")
        waitFor { covers() == 1 }
        compose.onNodeWithTag("spineShelf").performScrollToKey("heading_NONE")
        settle()
        val both = compose.onAllNodesWithContentDescription("Dune").fetchSemanticsNodes().map { it.config[SemanticsActions.CustomActions].single() }
        assertEquals(listOf("Cover im Regal zeigen", "Rücken im Regal zeigen"), both.map { it.label })
        scenario!!.onActivity { both.last().action() }
        waitFor { onTheList() == false }
        waitFor { latestToast() == "Zeigt in «Fantasy» den Rücken" }
        waitFor { covers() == 0 }

        // Held face out on "Am Lesen" by the setting, it still has a say of its own on the list.
        appDoes {
            container.library.setStatus(dune, ReadingStatus.READING)
            container.settings.setFaceOutReading(true)
        }
        openBook("Dune")
        waitForTag("bookOverview")
        scrollListTo("bookOverview", "faceOutOn_$fantasy")
        assertTrue(isOff("faceOut"))
        assertEquals(ToggleableState.On, ticked("faceOut"))
        assertFalse(isOff("faceOutOn_$fantasy"))
        assertEquals(ToggleableState.Off, ticked("faceOutOn_$fantasy"))
    }

    @Test fun severalBooksAreChosenAndMovedAtOnce() {
        val fantasy = runBlocking {
            val fantasy = container.library.createShelf("Fantasy")
            container.library.addBook(Book(title = "Dune", authors = "Frank Herbert", pageCount = 896, status = ReadingStatus.READING, startedOn = 20_000, currentPage = 120), listOf(fantasy))
            listOf("Emma", "Momo", "Heidi").forEach { container.library.addBook(Book(title = it, pageCount = 300)) }
            container.library.addBook(Book(title = "Faust", pageCount = 500, status = ReadingStatus.READ))
            container.settings.setViewMode(ViewMode.SPINES)
            container.settings.setMotion(false)
            fantasy
        }
        start()
        waitForTag("spineShelf")
        waitForTag("addBook")
        beginChoosing()
        // The button that adds a book and the card index make way for the card. Without a book there is nothing to be done yet.
        assertFalse(hasTag("addBook"))
        waitFor { !hasTag("tabLists") }
        assertEquals("0 ausgewählt", textOf("selectCount"))
        for (button in listOf("selectList", "selectOwnership", "selectFavourite", "selectDelete")) assertTrue(button, isOff(button))

        // A tap chooses a book and opens nothing. A screen reader hears it of the book, and the count is said by itself.
        choose("Dune", 1)
        assertFalse(isOff("selectList"))
        fun chosen(title: String) = compose.onAllNodesWithContentDescription(title).onFirst().fetchSemanticsNode().config[SemanticsProperties.Selected]
        assertTrue(chosen("Dune"))
        assertFalse(chosen("Emma"))
        assertNotNull(compose.onNodeWithTag("selectCount").fetchSemanticsNode().config.getOrNull(SemanticsProperties.LiveRegion))
        assertEquals("Mehrere auswählen", compose.onNodeWithTag("pulledCard").fetchSemanticsNode().config[SemanticsProperties.PaneTitle])
        // The title of a shelf, the button for its things and the book to go on with do nothing now.
        assertTrue(isOff("shelf_READING"))
        assertTrue(isOff("decorate_READING"))
        assertTrue(isOff("continueReading"))
        tap("continueReading")
        settle()
        assertFalse(hasTag("bookOverview"))

        // What the card of the shelf has to show other books unfolds here, and what is chosen stays chosen when it is out of sight.
        tap("selectShow")
        tap("filter_NONE")
        waitFor { compose.onAllNodesWithContentDescription("Dune").fetchSemanticsNodes().isEmpty() }
        tap("selectShow")
        waitFor { !hasTag("librarySearch") }
        settle()
        assertEquals("1 ausgewählt", textOf("selectCount"))
        assertEquals("Alle", wordsOf("selectAll"))
        tap("selectAll")
        waitFor { textOf("selectCount") == "4 ausgewählt" }
        // All that can be seen are chosen now, so it offers to let those go, and those only.
        assertEquals("Keine", wordsOf("selectAll"))
        tap("selectAll")
        waitFor { textOf("selectCount") == "1 ausgewählt" }
        choose("Emma", 2)
        choose("Momo", 3)
        choose("Momo", 2)
        // So does the search.
        tap("selectShow")
        type("librarySearch", "Heid")
        waitFor { compose.onAllNodesWithContentDescription("Emma").fetchSemanticsNodes().isEmpty() }
        tap("selectShow")
        waitFor { !hasTag("librarySearch") }
        settle()
        choose("Heidi", 3)
        // A turn of the phone keeps all of it.
        scenario!!.recreate()
        waitForTag("selectBar")
        waitFor { textOf("selectCount") == "3 ausgewählt" }

        // The five lists, in the order of the page of a book. The three stand on two of them, so none is lit.
        tap("selectList")
        waitForTag("selectSheet")
        settle()
        val order = listOf(ReadingStatus.WISHLIST, ReadingStatus.NONE, ReadingStatus.READING, ReadingStatus.READ, ReadingStatus.ABANDONED).map { "selectStatus_$it" }
        assertEquals(order, order.sortedWith(compareBy({ boundsOf(it).top }, { boundsOf(it).left })))
        assertTrue(order.none { compose.onNodeWithTag(it).fetchSemanticsNode().config[SemanticsProperties.Selected] })
        tap("selectStatus_READ")
        // Moved at once, each as its own page would do it, and the choosing is over.
        waitFor { listOf("Dune", "Emma", "Heidi").all { book(it).status == ReadingStatus.READ } }
        waitForText("3 Bücher nach «Gelesen» verschoben.")
        waitForTag("addBook")
        assertFalse(hasTag("selectBar"))
        assertEquals(Triple(20_000L, 896, 1), book("Dune").let { Triple(it.startedOn, it.currentPage, it.readCount) })
        assertEquals(ReadingStatus.NONE, book("Momo").status)
        assertEquals(listOf(fantasy), runBlocking { container.library.links.first() }.map { it.shelfId })
        // And back.
        tapText("Rückgängig")
        waitFor { book("Dune").status == ReadingStatus.READING && book("Emma").status == ReadingStatus.NONE && book("Heidi").status == ReadingStatus.NONE }
        assertEquals(120, book("Dune").currentPage)
    }

    @Test fun aLongPressInTheCoversAndInTheListBeginsToChoose() {
        runBlocking {
            listOf("Emma", "Momo", "Heidi").forEach { container.library.addBook(Book(title = it, pageCount = 300)) }
            container.settings.setMotion(false)
        }
        start()
        waitForTag("coverShelf")
        longPress("Emma")
        waitForTag("selectBar")
        waitFor { textOf("selectCount") == "1 ausgewählt" }
        waitForTag("chosen_${book("Emma").id}")
        choose("Momo", 2)
        // Back ends it, and it is only that which ends: the shelf is still there.
        back()
        waitFor { !hasTag("selectBar") }
        waitForTag("addBook")
        assertFalse(hasTag("chosen_${book("Emma").id}"))
        waitForTag("coverShelf")
        // Now a tap opens a book again.
        openBook("Emma")
        waitForTag("bookOverview")
        back()

        appDoes { container.settings.setViewMode(ViewMode.LIST) }
        waitForTag("bookList")
        pause()
        compose.mainClock.autoAdvance = true
        compose.onAllNodesWithText("Heidi").onFirst().performTouchInput { longClick() }
        compose.mainClock.autoAdvance = false
        waitForTag("selectBar")
        waitFor { textOf("selectCount") == "1 ausgewählt" }
        // The mark is on the cover, which the row reads as a part of itself.
        waitFor { hasTag("chosen_${book("Heidi").id}", unmerged = true) }
        tapText("Momo")
        waitFor { textOf("selectCount") == "2 ausgewählt" }
        // The cross ends it as well.
        tap("selectEnd")
        waitFor { !hasTag("selectBar") }
        // In the spine view the same press goes on turning the book.
        appDoes { container.settings.setViewMode(ViewMode.SPINES) }
        waitForTag("spineShelf")
        longPress("Emma")
        waitFor { book("Emma").faceOut }
        assertFalse(hasTag("selectBar"))
    }

    @Test fun chosenBooksGoOnTheListsThatAreTicked() {
        val (fantasy, holidays, other) = runBlocking {
            val lists = listOf("Fantasy", "Ferien", "Unberührt").map { container.library.createShelf(it) }
            container.library.addBook(Book(title = "Dune", pageCount = 896), listOf(lists[0], lists[2]))
            container.library.addBook(Book(title = "Emma", pageCount = 474), listOf(lists[1]))
            container.library.addBook(Book(title = "Momo", pageCount = 304), listOf(lists[1]))
            container.settings.setMotion(false)
            lists
        }
        fun on(list: Long) = runBlocking { container.library.links.first() }.filter { it.shelfId == list }.map { link -> books().first { it.id == link.bookId }.title }.toSet()
        start()
        waitForTag("coverShelf")
        beginChoosing()
        choose("Dune", 1)
        choose("Emma", 2)
        tap("selectList")
        waitForTag("selectSheet")
        settle()
        // Only one of the two is on each of these. Nothing was ticked, so there is nothing to save.
        for (list in listOf(fantasy, holidays, other)) assertEquals(ToggleableState.Indeterminate, ticked("selectOnList_$list"))
        assertTrue(isOff("selectSave"))
        // Half, all, none, and half again.
        for (next in listOf(ToggleableState.On, ToggleableState.Off, ToggleableState.Indeterminate, ToggleableState.On)) {
            tap("selectOnList_$fantasy")
            waitFor { ticked("selectOnList_$fantasy") == next }
        }
        tap("selectOnList_$holidays")
        tap("selectOnList_$holidays")
        waitFor { ticked("selectOnList_$holidays") == ToggleableState.Off }
        // A list that is made here gets them all. Nothing of it is written before it is saved.
        tap("selectNewList")
        settle()
        type("nameField", "Sommer")
        settle()
        // Two buttons say "Speichern" now, the dialog's is in front.
        compose.onAllNodesWithText("Speichern").onLast().performClick()
        waitFor { !hasTag("nameField") }
        waitForText("Sommer")
        assertEquals(3, runBlocking { container.library.shelves.first() }.size)
        assertEquals(setOf("Dune"), on(fantasy))
        shotInBothLights("195_choosing_ticked")
        assertFalse(isOff("selectSave"))
        tap("selectSave")
        waitForText("Listen von 2 Büchern geändert.")
        val made = runBlocking { container.library.shelves.first() }.single { it.name == "Sommer" }.id
        assertEquals(setOf("Dune", "Emma"), on(fantasy))
        assertEquals(setOf("Momo"), on(holidays))
        assertEquals(setOf("Dune"), on(other))
        assertEquals(setOf("Dune", "Emma"), on(made))
        assertFalse(hasTag("selectBar"))
        tapText("Rückgängig")
        waitFor { on(fantasy) == setOf("Dune") && on(holidays) == setOf("Emma", "Momo") }
        assertEquals(listOf("Fantasy", "Ferien", "Unberührt"), runBlocking { container.library.shelves.first() }.map { it.name })
    }

    @Test fun whatIsDoneToChosenBooksLeavesThoseOnALoanAlone() {
        runBlocking {
            val dune = container.library.addBook(Book(title = "Dune", lentTo = "Ben", loanId = "loan-1"))
            listOf("Emma", "Momo", "Heidi").forEach { container.library.addBook(Book(title = it)) }
            container.database.social().upsertLoans(listOf(Loan(id = "loan-1", lender = true, peerId = "ben", peerName = "Ben", bookId = dune, title = "Dune", state = LoanState.ON_LOAN, askedAt = 1, updatedAt = 1)))
            container.settings.setMotion(false)
        }
        start()
        waitForTag("coverShelf")
        beginChoosing()
        choose("Dune", 1)
        choose("Emma", 2)
        choose("Momo", 3)
        tap("selectOwnership")
        waitForTag("selectSheet")
        settle()
        // All of them are mine, so that is what is lit.
        assertEquals(listOf(true, false, false), Ownership.entries.map { compose.onNodeWithTag("selectOwn_$it").fetchSemanticsNode().config[SemanticsProperties.Selected] })
        tap("selectOwn_NOT_OWNED")
        waitForText("2 Bücher: Nicht im Besitz")
        waitForText("1 gehört zu einer Ausleihe und blieb, wie es war.")
        assertEquals(mapOf("Dune" to Ownership.OWNED, "Emma" to Ownership.NOT_OWNED, "Momo" to Ownership.NOT_OWNED, "Heidi" to Ownership.OWNED), books().associate { it.title to it.ownership })
        tapText("Rückgängig")
        waitFor { books().all { it.ownership == Ownership.OWNED } }

        // Favourites: all of them, and once they all are, none.
        for ((after, said) in listOf(true to "2 Bücher sind jetzt Favoriten.", false to "2 Bücher sind keine Favoriten mehr.")) {
            beginChoosing()
            choose("Emma", 1)
            choose("Momo", 2)
            assertEquals(if (after) ToggleableState.Off else ToggleableState.On, ticked("selectFavourite"))
            tap("selectFavourite")
            waitForText(said)
            assertEquals(mapOf("Dune" to false, "Emma" to after, "Momo" to after, "Heidi" to false), books().associate { it.title to it.favorite })
        }

        // Deleting asks first, and "Cancel" leaves everything, also what is chosen.
        beginChoosing()
        choose("Dune", 1)
        choose("Emma", 2)
        choose("Momo", 3)
        tap("selectDelete")
        waitForText("3 Bücher löschen?")
        waitForText("Das lässt sich nicht rückgängig machen.")
        shotInBothLights("196_choosing_delete")
        tap("confirmDeleteNo")
        waitFor { !hasTag("confirmDelete") }
        assertEquals("3 ausgewählt", textOf("selectCount"))
        assertEquals(4, books().size)
        tap("selectDelete")
        tap("confirmDeleteYes")
        // The book that is with Ben stays, as it does when its page is asked to delete it. There is no way back here.
        waitForText("2 Bücher gelöscht.")
        waitForText("1 gehört zu einer Ausleihe und blieb, wie es war.")
        assertEquals(setOf("Dune", "Heidi"), books().map { it.title }.toSet())
        assertFalse(hasText("Rückgängig"))
    }

    @Test fun whatIsBeingReadStandsFaceOutWhenTheSettingsSaySo() {
        val faust = runBlocking {
            val faust = container.library.addBook(Book(title = "Faust", authors = "Johann Wolfgang von Goethe", pageCount = 500, status = ReadingStatus.READING, currentPage = 120))
            container.library.addBook(Book(title = "Momo", authors = "Michael Ende", pageCount = 300))
            container.library.addBook(Book(title = "Dune", authors = "Frank Herbert", pageCount = 896, status = ReadingStatus.READ))
            container.settings.setViewMode(ViewMode.SPINES)
            container.settings.setMotion(false)
            faust
        }
        start()
        waitForTag("spineShelf")
        assertTrue(!hasTag("faceOut_$faust"))

        openDecorate("MOOD")
        waitForText("Was ich lese, mit dem Cover zeigen")
        tapDecorate("faceOutReading")
        waitFor { settingsNow().faceOutReading }
        back()
        // Faust is being read and shows its cover. The others keep their spines.
        waitForTag("faceOut_$faust")
        assertEquals(1, compose.onAllNodes(SemanticsMatcher("a book face out") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("faceOut_") == true }).fetchSemanticsNodes().size)
        // The setting holds it there: a long press has nothing to turn.
        assertTrue(actionsOf("Faust").isEmpty())
        shot("59_face_out_reading")

        // Its page says why its box cannot be ticked otherwise.
        openBook("Faust")
        waitForTag("bookOverview")
        scrollListTo("bookOverview", "faceOut")
        val switch = compose.onNodeWithTag("faceOut").fetchSemanticsNode().config
        assertEquals(ToggleableState.On, switch[SemanticsProperties.ToggleableState])
        assertTrue(SemanticsProperties.Disabled in switch)
        waitForText("In der Rücken-Ansicht stehen Bücher, die du gerade liest, mit dem Cover nach vorne.")
        // Finished, it goes back to its spine.
        scrollListTo("bookOverview", "status_READ")
        tap("status_READ")
        waitFor { book("Faust").status == ReadingStatus.READ }
        back()
        waitForTag("spineShelf")
        waitFor { !hasTag("faceOut_$faust") }
    }

    @Test fun theShelfIsFestiveInItsSeasonAndPlainAfterIt() {
        calendarDay = LocalDate.of(2026, 12, 16)
        runBlocking { SampleBooks.create(Dates.today()).forEach { container.library.addBook(it) } }
        start()
        waitForTag("coverShelf")
        // Lights along the boards, and snow where the dust would be.
        waitForTag("fairyLights")
        waitForTag("snow")
        // Decoration says nothing to a screen reader and takes no taps.
        val lights = compose.onAllNodesWithTag("fairyLights").onFirst().fetchSemanticsNode().config
        assertTrue(SemanticsProperties.ContentDescription !in lights && SemanticsActions.OnClick !in lights)
        // A day in the season without a greeting of its own is greeted as usual.
        assertTrue(!hasText("Frohe Weihnachten"))
        // The snow falls over the whole wall, behind the shelves and the books: one snowfall, not one per shelf.
        assertTrue(hasTag("wall"))
        assertEquals(1, compose.onAllNodesWithTag("snow").fetchSemanticsNodes().size)
        shot("102_festive_covers")
        appDoes { container.settings.setViewMode(ViewMode.SPINES) }
        waitForTag("spineShelf")
        waitForTag("fairyLights")
        assertEquals(1, compose.onAllNodesWithTag("snow").fetchSemanticsNodes().size)
        shot("103_festive_spines")
        // In a dark theme too.
        appDoes { container.settings.setTheme("ember") }
        settle()
        shot("104_festive_spines_dark")

        // Without movement the lights glow and stand still, and no snow falls.
        appDoes { container.settings.setMotion(false) }
        waitFor { !hasTag("snow") }
        waitForTag("fairyLights")

        // The switch is there during the season, and puts it all away.
        openDecorate("MOOD")
        waitForText("Festliche Dekoration")
        tapDecorate("festive")
        waitFor { !settingsNow().festive }
        back()
        waitForTag("spineShelf")
        settle()
        assertTrue(!hasTag("fairyLights"))
        assertTrue(!hasTag("snow"))

        // Switched on again it comes back, and on 7 January it is gone by itself, switch and all.
        appDoes {
            container.settings.setFestive(true)
            container.settings.setMotion(true)
        }
        waitForTag("fairyLights")
        calendarDay = LocalDate.of(2027, 1, 7)
        comeBack()
        waitFor { !hasTag("fairyLights") }
        assertTrue(!hasTag("snow"))
        openDecorate("MOOD")
        waitForTag("motion")
        settle()
        assertTrue(!hasTag("festive"))
    }

    @Test fun theGreatDaysOfTheSeasonHaveAGreetingOfTheirOwn() {
        calendarDay = LocalDate.of(2026, 12, 24)
        runBlocking {
            container.library.addBook(Book(title = "Momo", authors = "Michael Ende"))
            container.settings.setProfileName("Martin")
            container.settings.setMotion(false)
        }
        start()
        waitForText("Frohe Weihnachten, Martin")
        shot("105_greeting_christmas")
        calendarDay = LocalDate.of(2026, 12, 31)
        comeBack()
        waitForText("Guten Rutsch, Martin")
        calendarDay = LocalDate.of(2027, 1, 1)
        comeBack()
        waitForText("Frohes neues Jahr, Martin")
        // Without a name the greeting stands by itself.
        appDoes { container.settings.setProfileName("") }
        waitFor { compose.onAllNodesWithText("Frohes neues Jahr", substring = false).fetchSemanticsNodes().isNotEmpty() }
        // With the festive shelf switched off, the day is greeted as any other.
        appDoes { container.settings.setFestive(false) }
        waitFor { !hasText("Frohes neues Jahr") }
        assertTrue(hasTag("greeting"))
        appDoes { container.settings.setFestive(true) }
        waitForText("Frohes neues Jahr")
        // And the day after, as well.
        calendarDay = LocalDate.of(2027, 1, 2)
        comeBack()
        waitFor { !hasText("Frohes neues Jahr") }
    }

    /** How many nodes carry [tag]. */
    private fun count(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().size

    /** Shows the spine view again after the list, so that the fireworks begin anew, and takes a picture of them [seconds] later. */
    private fun fireworksShot(name: String, seconds: Float) {
        appDoes { container.settings.setViewMode(ViewMode.SPINES) }
        waitForTag("fireworks")
        repeat((seconds * 10).toInt()) {
            compose.turnClock(100)
        }
        captureScreenRoboImage("build/outputs/roborazzi/$name.png")
    }

    @Test fun theLightsGoAfterChristmasAndTheNewYearHasFireworksAndConfetti() {
        calendarDay = LocalDate.of(2026, 12, 26)
        runBlocking {
            SampleBooks.create(Dates.today()).forEach { container.library.addBook(it) }
            container.settings.setViewMode(ViewMode.SPINES)
        }
        start()
        waitForTag("spineShelf")
        // On 26 December it is still Christmas: lights along the boards and snow.
        waitForTag("fairyLights")
        waitForTag("snow")
        assertTrue(!hasTag("fireworks") && !hasTag("confetti"))
        shot("112_festive_26_december")

        // On 27 December the Christmas things are put away, and the snow stays.
        calendarDay = LocalDate.of(2026, 12, 27)
        comeBack()
        waitFor { !hasTag("fairyLights") }
        assertTrue(hasTag("snow"))
        assertTrue(!hasTag("fireworks") && !hasTag("confetti"))
        calendarDay = LocalDate.of(2026, 12, 28)
        comeBack()
        assertTrue(hasTag("snow") && !hasTag("fairyLights") && !hasTag("fireworks"))
        shot("113_winter_snow_28_december")

        // New Year's Eve: fireworks on the wall, confetti on every board, snow, and still no lights.
        calendarDay = LocalDate.of(2026, 12, 31)
        comeBack()
        waitForTag("fireworks")
        waitForTag("confetti")
        assertEquals(1, count("fireworks"))
        assertEquals(count("wallShelf"), count("confetti"))
        assertTrue(hasTag("snow") && !hasTag("fairyLights"))
        waitForText("Guten Rutsch")
        // Decoration says nothing to a screen reader and takes no taps.
        listOf("fireworks", "confetti").forEach { tag ->
            val config = compose.onAllNodesWithTag(tag).onFirst().fetchSemanticsNode().config
            assertTrue(tag, SemanticsProperties.ContentDescription !in config && SemanticsActions.OnClick !in config)
        }
        // The fireworks are behind the books: a tap on one still opens it.
        openBook("Der Prozess")
        waitForTag("bookOverview")
        back()
        waitForTag("spineShelf")
        // The list has no wall: no fireworks there and no shelves for confetti, only the snow.
        appDoes { container.settings.setViewMode(ViewMode.LIST) }
        waitForTag("bookList")
        waitFor { !hasTag("fireworks") }
        assertTrue(!hasTag("confetti") && !hasTag("wall") && hasTag("snow"))
        fireworksShot("114_new_year_light", 3.2f)
        appDoes {
            container.settings.setTheme("ember")
            container.settings.setViewMode(ViewMode.LIST)
        }
        waitFor { !hasTag("fireworks") }
        fireworksShot("115_new_year_dark", 3.2f)
        // The covers stand on boards with confetti as well.
        appDoes {
            container.settings.setTheme(ch.schmidtbit.shelfmark.data.repo.Settings.THEME_SYSTEM)
            container.settings.setViewMode(ViewMode.COVERS)
        }
        waitForTag("coverShelf")
        waitForTag("fireworks")
        assertEquals(count("wallShelf"), count("confetti"))

        // Without movement the bursts stand still and no snow falls; the confetti lies where it lay.
        appDoes {
            container.settings.setViewMode(ViewMode.SPINES)
            container.settings.setMotion(false)
        }
        waitForTag("spineShelf")
        waitFor { !hasTag("snow") }
        assertTrue(hasTag("fireworks") && hasTag("confetti") && !hasTag("fairyLights"))
        shot("116_new_year_still")

        // 1 January is the New Year too, 2 January is winter again.
        calendarDay = LocalDate.of(2027, 1, 1)
        comeBack()
        assertTrue(hasTag("fireworks") && hasTag("confetti"))
        calendarDay = LocalDate.of(2027, 1, 2)
        comeBack()
        waitFor { !hasTag("fireworks") }
        assertTrue(!hasTag("confetti") && !hasTag("fairyLights"))

        // With the switch off there is none of it on New Year's Eve either.
        calendarDay = LocalDate.of(2026, 12, 31)
        appDoes { container.settings.setMotion(true) }
        comeBack()
        waitForTag("fireworks")
        waitForTag("snow")
        appDoes { container.settings.setFestive(false) }
        waitFor { !hasTag("fireworks") }
        assertTrue(!hasTag("confetti") && !hasTag("snow") && !hasTag("fairyLights"))
        appDoes { container.settings.setFestive(true) }
        waitForTag("fireworks")

        // On 7 January all of it is gone by itself.
        calendarDay = LocalDate.of(2027, 1, 7)
        comeBack()
        waitFor { !hasTag("fireworks") }
        assertTrue(!hasTag("confetti") && !hasTag("snow") && !hasTag("fairyLights"))
    }

    @Test fun theSpineViewIsABookcaseWithAPaintedWall() {
        val dune = runBlocking {
            container.library.addBook(Book(title = "Der Vorleser", authors = "Bernhard Schlink", pageCount = 208, status = ReadingStatus.READING, currentPage = 40))
            // The newest stand first: these three end up on a second row, the last of them leaning.
            container.library.addBook(Book(title = "Middlemarch", authors = "George Eliot", pageCount = 880))
            container.library.addBook(Book(title = "Heidi", authors = "Johanna Spyri", pageCount = 260))
            container.library.addBook(Book(title = "Tschick", authors = "Wolfgang Herrndorf", pageCount = 254))
            val dune = container.library.addBook(Book(title = "Dune", authors = "Frank Herbert", pageCount = 896, format = BookFormat.HARDCOVER, faceOut = true))
            container.library.addBook(Book(title = "Emma", authors = "Jane Austen", pageCount = 474))
            container.library.addBook(Book(title = "Momo", authors = "Michael Ende", pageCount = 300))
            container.library.addBook(Book(title = "Babel", authors = "R. F. Kuang", pageCount = 545))
            container.library.addBook(Book(title = "Krabat", authors = "Otfried Preussler", pageCount = 256, lentTo = "Bo", lentSince = 20_000))
            container.library.addBook(Book(title = "The Hobbit", authors = "J. R. R. Tolkien", pageCount = 310))
            container.library.addOrnament("NONE", OrnamentKind.PLANT, 3)
            container.library.addOrnament("NONE", OrnamentKind.CANDLE, 6)
            container.settings.setViewMode(ViewMode.SPINES)
            container.settings.setTheme("paper")
            container.settings.setMotion(false)
            dune
        }
        start()
        waitForTag("spineShelf")
        waitForTag("wall")
        waitFor { compose.onAllNodesWithContentDescription("Krabat").fetchSemanticsNodes().isNotEmpty() }
        // One wall behind everything, to the edges of the screen: not one per shelf.
        assertEquals(1, compose.onAllNodesWithTag("wall").fetchSemanticsNodes().size)
        val wall = boundsOf("wall")
        val list = boundsOf("spineShelf")
        assertEquals(compose.onRoot().fetchSemanticsNode().boundsInRoot, wall)
        // What is said to be there of the shelves is what is free of the card index.
        assertEquals(boundsOf("tabLibrary").top, list.bottom, 1f)
        assertEquals(list.width, wall.width, 1f)
        // The painted wall of a light theme is light.
        assertTrue(wallLight() > 0.35f)
        // The bookcase begins with its crown, below the greeting.
        assertTrue(boundsOf("bookcaseCrown").top >= boundsOf("greeting").bottom)
        // The greeting is on a note of white paper, which is pinned to the wall, and beside it is the wall.
        val px = 2.625f
        fun light(x: Float, y: Float) = onScreen(x, y).luminance()
        assertTrue("${light(boundsOf("greeting").right + 6f * px, boundsOf("greeting").center.y)}", light(boundsOf("greeting").right + 6f * px, boundsOf("greeting").center.y) > 0.8f)
        // The label of a shelf hangs in a frame of brass inside its compartment, 16 dp from the edge of the screen and 4 below the crown. In it is light paper.
        val named = boundsOf("shelf_READING")
        assertEquals(16f * px, named.left, 1f)
        assertEquals(boundsOf("bookcaseCrown").bottom + 4f * px, named.top, 1f)
        assertTrue(light(named.left + 17f * px, named.center.y) > 0.55f)
        // Beside the bookcase the wall shows; its side, a little further in, is wood.
        val shelfY = boundsOf("shelf_READING").center.y
        val side = onScreen(13f * px, shelfY)
        val beside = onScreen(3f * px, shelfY)
        assertTrue("$side", !side.isNear(beside, by = 0.03f))
        // Lent, Krabat stands there see-through, with the wall behind it, and says why.
        assertEquals("Verliehen an Bo", awaySaid("spineShelf", "Krabat"))
        // Its shelf at the top of the screen: face out, see-through, ornaments and a book leaning.
        showShelf("heading_NONE")
        waitForTag("leaning")
        waitForTag("faceOut_$dune")
        // The wall is one layer behind the list, whatever the shelves do: only its picture moves.
        assertEquals(wall, boundsOf("wall"))
        // Each row is a compartment of one bookcase, closed by its board: the compartments touch. A
        // heading and the first row under it are one. The second row has 20 dp above its tallest
        // book, under the board over it, and the front of its board (16), on whose top line the books stand.
        val heading = boundsOf("shelf_NONE")
        val shelves = compose.onAllNodesWithTag("wallShelf").fetchSemanticsNodes().map { it.boundsInRoot }.filter { it.bottom >= heading.bottom }.sortedBy { it.top }
        val (first, second) = shelves
        assertTrue(first.contains(heading.center))
        assertEquals(first.bottom, second.top, 1f)
        // Dune does not fit on the first row any more, between the sides of the bookcase.
        val tallest = maxOf(spineHeight("Dune", BookFormat.HARDCOVER), listOf("Middlemarch", "Heidi", "Tschick").maxOf { spineHeight(it, BookFormat.UNKNOWN) })
        assertEquals((6f + 14f + tallest + 16f) * px, second.height, 3f)
        assertEquals(wall.width, second.width, 1f)
        assertTrue(boundsOf("faceOut_$dune").top >= second.top)
        // The label of the heading keeps 32 dp from the tallest book under it.
        val label = heading.bottom
        val under = listOf("The Hobbit", "Babel", "Momo", "Emma").minOf { compose.onAllNodesWithContentDescription(it).onFirst().fetchSemanticsNode().boundsInRoot.top }
        assertEquals("$under under $label", 32f * px, under - label, 16f * px)
        shot("110_bookcase_light")

        // A dark theme has the dark wall.
        appDoes { container.settings.setTheme("ember") }
        scrollListTo("spineShelf", "shelf_READING")
        waitFor { wallLight() < 0.15f }
        showShelf("heading_NONE")
        shot("111_bookcase_dark")

        // At its foot the bookcase stands on its plinth.
        scrollListTo("spineShelf", "bookcasePlinth")
        shot("118_bookcase_plinth_dark")

        // The covers stand in the same bookcase on the same wall; the list is a sheet that is pinned to it.
        appDoes {
            container.settings.setTheme("paper")
            container.settings.setViewMode(ViewMode.COVERS)
        }
        waitForTag("coverShelf")
        settle()
        assertEquals(1, compose.onAllNodesWithTag("wall").fetchSemanticsNodes().size)
        assertTrue(hasTag("wallShelf") && hasTag("bookcaseCrown"))
        shot("117_bookcase_covers")
        appDoes { container.settings.setViewMode(ViewMode.LIST) }
        waitForTag("bookList")
        settle()
        assertTrue(!hasTag("wall"))
        assertTrue(!hasTag("wallShelf"))
    }

    @Test fun theWallpaperGoesWithTheThemeOrIsChosenByItself() {
        runBlocking {
            container.library.addBook(Book(title = "Der Vorleser", authors = "Bernhard Schlink", pageCount = 208, status = ReadingStatus.READING, currentPage = 40))
            container.library.addBook(Book(title = "Momo", authors = "Michael Ende", pageCount = 300))
            container.library.addBook(Book(title = "Emma", authors = "Jane Austen", pageCount = 474))
            container.settings.setViewMode(ViewMode.SPINES)
            container.settings.setTheme("paper")
            container.settings.setMotion(false)
        }
        start()
        waitForTag("spineShelf")
        // Paper comes with the light sage wall.
        assertTrue(wallLight() > 0.35f)

        openDecorate("WALL")
        compose.bringInSight("wallpaperRow") { settle() }
        // The swatches show a piece of their wall once it is decoded, away from the main thread: eleven walls, and the ten colours after the one of the theme.
        waitFor { compose.onAllNodesWithTag("wallPicture", useUnmergedTree = true).fetchSemanticsNodes().size == 22 }
        // The row is one group, named, and each swatch a radio button named by its wall; the
        // first stands for the wall of the theme, and it is the one chosen.
        val row = compose.onNodeWithTag("wallpaperRow").fetchSemanticsNode().config
        assertEquals(listOf("Farbe"), row[SemanticsProperties.ContentDescription])
        fun swatch(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().config
        listOf("wallpaper_theme" to "Wie das Design", "wallpaper_sage" to "Salbei", "wallpaper_midnight" to "Mitternacht", "wallpaper_charcoal" to "Kohle").forEach { (tag, name) ->
            assertEquals(tag, listOf(name), swatch(tag)[SemanticsProperties.ContentDescription])
            assertEquals(tag, Role.RadioButton, swatch(tag)[SemanticsProperties.Role])
        }
        assertEquals(true, swatch("wallpaper_theme")[SemanticsProperties.Selected])
        assertEquals(false, swatch("wallpaper_sage")[SemanticsProperties.Selected])
        shot("122_wallpaper_colours")

        // The midnight wall behind the light theme: saved as a setting of the account, and hung at once.
        tapDecorate("wallpaper_midnight")
        waitFor { settingsNow().wallpaper == "midnight" }
        waitFor { swatch("wallpaper_midnight")[SemanticsProperties.Selected] }
        assertEquals(false, swatch("wallpaper_theme")[SemanticsProperties.Selected])
        assertEquals("midnight", settingsNow().vaultPrefs().wallpaper)
        back()
        waitForTag("spineShelf")
        waitFor { wallLight() < 0.15f }
        assertEquals("paper", settingsNow().theme)
        shot("120_light_theme_dark_wall")

        // A dark theme with a light wall: the wall stays when the theme changes.
        appDoes {
            container.settings.setTheme("ember")
            container.settings.setWallpaper("rose")
        }
        // Under the thin veil of the dark page the light wall stays light, a little dimmer inside the bookcase.
        waitFor { wallLight() > 0.25f }
        shot("121_dark_theme_light_wall")

        // Like the theme again: Ember hangs its dark cocoa wall.
        openDecorate("WALL")
        tapDecorate("wallpaper_theme")
        waitFor { settingsNow().wallpaper == "" }
        back()
        waitForTag("spineShelf")
        waitFor { wallLight() < 0.15f }
    }

    // A dialog is only ever opened on the plain screen here: on the large one it never comes to rest in Robolectric.
    @Config(sdk = [35], qualifiers = "de")
    @Test fun aThemeOfOnesOwnComesWithAWallOfItsOwn() {
        runBlocking {
            container.library.addBook(Book(title = "Momo", authors = "Michael Ende", pageCount = 300))
            container.settings.setViewMode(ViewMode.SPINES)
            container.settings.setTheme("paper")
            container.settings.setMotion(false)
        }
        start()
        waitForTag("spineShelf")
        tap("openSettings")
        scrollTo("newTheme")
        tap("newTheme")
        type("themeName", "Moor")
        // A new theme starts dark, so its wall is the dark forest one until another is chosen.
        scrollTo("themeWallpaperRow")
        waitFor { compose.onAllNodes(hasTestTag("wallPicture") and hasAnyAncestor(hasTestTag("themeWallpaperRow")), useUnmergedTree = true).fetchSemanticsNodes().size == 10 }
        fun selected(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Selected]
        assertTrue(selected("themeWallpaper_forest"))
        // There is no "like the theme" in a theme.
        assertTrue(!hasTag("themeWallpaper_theme"))
        scrollTo("themeWallpaper_plum")
        tap("themeWallpaper_plum")
        waitFor { selected("themeWallpaper_plum") && !selected("themeWallpaper_forest") }
        shot("124_theme_editor_wallpaper")
        tap("themeSave")
        waitFor { settingsNow().customThemes.singleOrNull()?.wallpaper == "plum" }
        // It is chosen in a second step, once it is saved.
        waitFor { settingsNow().theme == settingsNow().customThemes.single().key }
        assertEquals("", settingsNow().wallpaper)
        back()
        waitForTag("spineShelf")
        // Its plum wall hangs: dark.
        waitFor { wallLight() < 0.15f }
    }

    @Test fun aJacketHasItsTitleRightOnTheSpineWithoutABox() {
        val jackets = listOf("Babel", "Die Verwandlung", "Middlemarch", "Fahrenheit 451")
        jackets.forEach { assertEquals(it, ch.schmidtbit.shelfmark.ui.components.SpineStyle.JACKET, ch.schmidtbit.shelfmark.ui.components.spineStyleOf(it)) }
        runBlocking {
            // Added first, it stands last and leans on the others.
            container.library.addBook(Book(title = "Momo", authors = "Michael Ende", pageCount = 300))
            container.library.addBook(Book(title = "Babel", authors = "R. F. Kuang", pageCount = 545))
            container.library.addBook(Book(title = "Die Verwandlung", authors = "Franz Kafka", pageCount = 96, format = BookFormat.HARDCOVER))
            container.library.addBook(Book(title = "Middlemarch", authors = "George Eliot", pageCount = 880))
            container.library.addBook(Book(title = "Fahrenheit 451", authors = "Ray Bradbury", pageCount = 256))
            container.library.addBook(Book(title = "Darkmouth", authors = "Shane Hegarty", pageCount = 400))
            container.library.addBook(Book(title = "King of Greed", authors = "Ana Huang", pageCount = 420))
            container.settings.setViewMode(ViewMode.SPINES)
            container.settings.setTheme("paper")
            container.settings.setMotion(false)
        }
        start()
        waitForTag("spineShelf")
        jackets.forEach { title -> waitFor { compose.onAllNodesWithContentDescription(title).fetchSemanticsNodes().isNotEmpty() } }
        settle()
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        val px = 2.625f
        // Where the light label used to lie across the whole spine behind the title, there is the
        // dark spine itself: 4 dp in from either edge, halfway up, where the title runs between.
        jackets.forEach { title ->
            val spine = compose.onAllNodesWithContentDescription(title).onFirst().fetchSemanticsNode().boundsInRoot
            val y = spine.center.y.toInt()
            listOf(spine.left + 4f * px, spine.right - 4f * px).forEach { x ->
                val seen = pixels[x.toInt(), y]
                assertTrue("$title at $x: $seen", seen.luminance() < 0.3f)
            }
        }
        // The surname stands at the foot of the spines with room for it, and is not heard: the spine is named by its title.
        assertTrue(hasTag("surname", unmerged = true))
        assertTrue(compose.onAllNodesWithText("Kuang", useUnmergedTree = false).fetchSemanticsNodes().isEmpty())
        shot("123_jacket_spines")
    }

    /** The books of the bookcase that is walked along in the tests of the perspective: enough for a few rows. */
    private fun fillTheBookcase() = runBlocking {
        listOf(
            "Der Vorleser" to 208, "Middlemarch" to 880, "Heidi" to 260, "Tschick" to 254, "Emma" to 474, "Momo" to 300, "Babel" to 545,
            "Krabat" to 256, "The Hobbit" to 310, "Faust" to 224, "Dracula" to 488, "Effi Briest" to 336, "Jane Eyre" to 592, "Moby Dick" to 720,
            "Der Zauberberg" to 1008, "Frankenstein" to 280, "Siddhartha" to 160, "Homo Faber" to 208,
        ).forEachIndexed { i, (title, pages) ->
            container.library.addBook(Book(title = title, authors = "Anna Autorin", pageCount = pages, status = if (i % 3 == 0) ReadingStatus.READ else ReadingStatus.NONE))
        }
        container.settings.setViewMode(ViewMode.SPINES)
        container.settings.setTheme("paper")
    }

    /**
     * The boards of the bookcase on the screen, by the top lines of their fronts (16 dp at the bottom
     * of each compartment), and the eye: 0.30 down the visible list.
     */
    private fun boardsAndEye(): Pair<List<Float>, Float> {
        val px = 2.625f
        val list = boundsOf("spineShelf")
        val boards = compose.onAllNodesWithTag("wallShelf").fetchSemanticsNodes().map { it.boundsInRoot.bottom - 16f * px }.filter { it > list.top && it < list.bottom - 20f * px }.sorted()
        return boards to list.top + (list.bottom - list.top) * 0.30f
    }

    /**
     * Whether the bookcase is wood at [y], where the wall is seen when nothing is before it: much
     * more red than blue there, on average over a few pixels in the free right half, unlike the light wall.
     */
    private fun androidx.compose.ui.graphics.PixelMap.woodAt(y: Float): Boolean {
        val colours = (0..30).map { this[width * 6 / 10 + it, y.toInt()] }
        return colours.map { it.red - it.blue }.average() > 0.15
    }

    @Test fun theBookcaseIsSeenFromWhereTheEyeIs() {
        // Few books in long rows: the right half of every compartment is free, so its floor and its ceiling show.
        runBlocking {
            listOf("Emma" to ReadingStatus.READING, "Momo" to ReadingStatus.NONE, "Heidi" to ReadingStatus.READ, "Krabat" to ReadingStatus.WISHLIST, "Faust" to ReadingStatus.ABANDONED)
                .forEach { (title, status) -> container.library.addBook(Book(title = title, authors = "Anna Autorin", pageCount = 300, status = status)) }
            container.settings.setViewMode(ViewMode.SPINES)
            container.settings.setTheme("paper")
        }
        start()
        waitForTag("spineShelf")
        val px = 2.625f
        // Scrolled by finger, so that the eye lies between two boards. The clock goes on by hand: with
        // the lively shelf the screen is never still.
        compose.onNodeWithTag("spineShelf").performTouchInput { swipe(Offset(centerX, bottom - 200f), Offset(centerX, bottom - 200f - 900f), durationMillis = 1500) }
        settle()
        val (boards, eye) = boardsAndEye()
        val above = boards.last { it < eye }
        val below = boards.last { it > eye + 200f * px }
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        // Under a board above the eye its underside, over a board well below the eye its top.
        assertTrue("underside", pixels.woodAt(above + 16f * px + (eye - above) * 0.06f))
        assertTrue("top", pixels.woodAt(below - (below - eye) * 0.06f))
        // The top of the board above the eye is not seen: there is the wall behind its compartment.
        assertTrue("no top", !pixels.woodAt(above - 8f * px))
        shot("130_perspective_light")
        appDoes { container.settings.setTheme("ember") }
        settle()
        shot("131_perspective_dark")
        // Without movement every board is seen from above, wherever it is: no undersides.
        appDoes { container.settings.setMotion(false) }
        settle()
        appDoes { container.settings.setTheme("paper") }
        settle()
        val still = compose.onRoot().captureToImage().toPixelMap()
        val (stillBoards, stillEye) = boardsAndEye()
        val stillAbove = stillBoards.last { it < stillEye }
        assertTrue("no underside", !still.woodAt(stillAbove + 16f * px + 6f * px))
        assertTrue("a top", still.woodAt(stillAbove - 8f * px))
        shot("132_perspective_still")
    }

    /**
     * How far the wall moved between [before] and [after]: the shift, from [from] to [to] pixels,
     * at which a strip of the wall at the left edge of the screen, beside the bookcase, looks most
     * alike, between [top] and [bottom].
     */
    private fun wallShift(before: androidx.compose.ui.graphics.PixelMap, after: androidx.compose.ui.graphics.PixelMap, from: Int, to: Int, top: Int, bottom: Int): Int =
        (minOf(from, to)..maxOf(from, to)).minBy { shift ->
            var sum = 0.0
            for (y in top until bottom) for (x in 1..4) {
                val a = after[x, y]
                val b = before[x, y - shift]
                sum += (a.red - b.red).let { it * it } + (a.green - b.green).let { it * it } + (a.blue - b.blue).let { it * it }
            }
            sum
        }

    private fun wallMovesBy(follow: Float) {
        fillTheBookcase()
        start()
        waitForTag("spineShelf")
        settle()
        val before = compose.onRoot().captureToImage().toPixelMap()
        // How far the shelves went, by a book that stays in sight: the newest, first on its shelf.
        fun book() = compose.onAllNodesWithContentDescription("Homo Faber").onFirst().fetchSemanticsNode().boundsInRoot.top
        val start = book()
        // Slowly, so that it hardly flings on.
        compose.onNodeWithTag("spineShelf").performTouchInput { swipe(Offset(centerX, bottom - 200f), Offset(centerX, bottom - 200f - 350f), durationMillis = 2000) }
        settle()
        val moved = book() - start
        assertTrue("$moved", moved < -250f)
        val after = compose.onRoot().captureToImage().toPixelMap()
        val list = boundsOf("spineShelf")
        // Where the wall was is looked for below: a shift up of [moved] shows there what was lower down before.
        val shift = wallShift(before, after, (moved * 1.15f).toInt(), (moved * 0.70f).toInt(), (list.top + 10f).toInt(), (list.bottom + moved * 1.15f - 10f).toInt())
        assertEquals("the wall moved by $shift for $moved", follow * moved, shift.toFloat(), 4f)
    }

    // Seen from 1192 dp before the front of the bookcase, the wall is 186 behind it and the books,
    // by which the way is measured, stand 18 back.
    @Test fun theWallMovesWithTheShelvesATouchSlower() = wallMovesBy((1192f + 18f) / (1192f + 186f))

    @Test fun withoutMovementTheWallMovesWithTheShelvesExactly() {
        runBlocking { container.settings.setMotion(false) }
        wallMovesBy(1f)
    }

    /** The colour on the screen at [x], [y], in pixels. */
    private fun onScreen(x: Float, y: Float): Color {
        settle()
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        return pixels[x.toInt(), y.toInt()]
    }

    /** Whether two colours are nearly the same, each of red, green and blue within [by] of the other. */
    private fun Color.isNear(other: Color, by: Float = 0.05f) =
        kotlin.math.abs(red - other.red) < by && kotlin.math.abs(green - other.green) < by && kotlin.math.abs(blue - other.blue) < by

    /** Scrolls the shelf so that the item with [key] stands at the top of the screen. */
    private fun showShelf(key: String) {
        compose.mainClock.autoAdvance = true
        compose.onNodeWithTag("spineShelf").performScrollToKey(key)
        compose.mainClock.autoAdvance = false
        settle()
    }

    /**
     * How light the wall is behind the first shelf, from 0 to 1: the middle of its right half,
     * high enough above the board that no book of a short row stands in front of it.
     */
    private fun wallLight(): Float {
        settle()
        val pixels = compose.onAllNodesWithTag("wallShelf").onFirst().captureToImage().toPixelMap()
        val y = pixels.height / 3
        val xs = (pixels.width * 6 / 10) until (pixels.width * 9 / 10)
        return xs.map { pixels[it, y].luminance() }.average().toFloat()
    }
}
