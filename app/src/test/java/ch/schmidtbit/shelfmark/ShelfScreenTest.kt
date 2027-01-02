package ch.schmidtbit.shelfmark

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import ch.schmidtbit.shelfmark.data.db.AppDatabase
import ch.schmidtbit.shelfmark.data.remote.BookLookup
import ch.schmidtbit.shelfmark.data.remote.BookSource
import ch.schmidtbit.shelfmark.data.remote.ImageProbe
import ch.schmidtbit.shelfmark.data.server.HttpPoster
import ch.schmidtbit.shelfmark.data.server.ServerConfig
import ch.schmidtbit.shelfmark.data.share.ShareCodec
import ch.schmidtbit.shelfmark.ui.components.FireworkShow
import ch.schmidtbit.shelfmark.ui.components.ShelfStats
import ch.schmidtbit.shelfmark.ui.components.clockTime
import ch.schmidtbit.shelfmark.ui.components.frozen
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.robolectric.shadows.ShadowLooper

/**
 * The app as it is, with the library of tools/render/reference/showcase-vault.json on its shelves, at
 * eight past ten. The clock goes on by hand: with the lively shelf the screen is never still.
 */
abstract class ShelfScreenTest {
    @get:Rule val compose = appRule()
    @get:Rule val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    protected lateinit var container: AppContainer
    protected var scenario: ActivityScenario<MainActivity>? = null
    protected var day = LocalDate.of(2026, 12, 14)

    /** The catalogues that books are looked for in, and the server of the accounts: none, unless a test says so. */
    protected open val catalogues: List<BookSource> = emptyList()
    protected open val server: ServerConfig? = null
    protected open val poster: HttpPoster = FakeServer()

    /** Whether the app shows around the first times it comes up, as it does on a phone. */
    protected open val showsAround: Boolean = false

    /** Where the settings are kept: in [file], unless a test stands in the way. */
    protected open fun settingsKept(file: DataStore<Preferences>): DataStore<Preferences> = file

    @Before fun setUp() {
        val app = ApplicationProvider.getApplicationContext<ShelfmarkApp>()
        container = AppContainer(
            context = app,
            database = AppDatabase.inMemory(app),
            lookupOverride = BookLookup(catalogues),
            settingsStore = settingsKept(PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "showcase.preferences_pb") }),
            coverProbeOverride = ImageProbe { false },
            serverConfig = server,
            serverPoster = poster,
            showsAround = showsAround,
            calendar = { day },
        )
        app.container = container
        compose.mainClock.autoAdvance = false
        // A test before this one may have ended while a light was being worked out, which then nobody counted off.
        ShelfStats.working.set(0)
        clockTime = LocalTime.of(10, 8, 30)
    }

    @After fun tearDown() {
        scenario?.close()
        container.scope.cancel()
        container.database.close()
        scope.cancel()
        frozen = null
        clockTime = null
        FireworkShow.staged = null
    }

    protected fun <T> appDoes(block: suspend () -> T): T {
        val work = scope.async { block() }
        while (!work.isCompleted) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(1)
        }
        return runBlocking { work.await() }
    }

    protected fun turn(times: Int = 1) = repeat(times) {
        compose.turnClock(50)
    }

    protected fun waitFor(condition: () -> Boolean) = compose.waitUntil(60_000) {
        turn()
        condition()
    }

    /** Until every light is worked out and has come up. */
    protected fun lit() {
        turn(30)
        waitFor { ShelfStats.working.get() == 0 }
        turn(20)
        waitFor { ShelfStats.working.get() == 0 }
        turn(10)
    }

    /** Pulls up the card of the shelf, which has what can be done there, and waits until it is up. */
    protected fun pullCard(tab: String = "tabLibrary") {
        waitFor { compose.onAllNodesWithTag(tab).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag(tab).performClick()
        waitFor { compose.onAllNodesWithTag("pulledCard").fetchSemanticsNodes().isNotEmpty() }
        turn(10)
    }

    protected fun shot(name: String) = captureScreenRoboImage("build/outputs/roborazzi/$name.png")

    protected fun open(theme: String, festive: Boolean = false, library: String = "showcase-vault", change: suspend () -> Unit = {}) {
        val vault = ShareCodec.decodeVault(Json.parseToJsonElement(File("../tools/render/reference/$library.json").readText()))!!
        appDoes {
            container.backup.restore(vault)
            container.settings.applyPrefs(vault.prefs!!.copy(theme = theme, festive = festive))
            container.settings.setOnboarded()
            change()
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor { compose.onAllNodesWithTag("spineShelf").fetchSemanticsNodes().isNotEmpty() }
        lit()
    }

    protected fun scrollBy(dp: Float) {
        compose.onNodeWithTag("spineShelf").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, dp * 2f) }
        lit()
    }
}
