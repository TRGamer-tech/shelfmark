package ch.schmidtbit.shelfmark

import android.view.View
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import ch.schmidtbit.shelfmark.data.db.AppDatabase
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.Goal
import ch.schmidtbit.shelfmark.data.model.GoalKind
import ch.schmidtbit.shelfmark.data.model.GoalRepeat
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.remote.BookLookup
import ch.schmidtbit.shelfmark.data.remote.ImageProbe
import ch.schmidtbit.shelfmark.data.share.ShareCodec
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.components.LocalMotion
import ch.schmidtbit.shelfmark.ui.library.LibraryFilter
import ch.schmidtbit.shelfmark.ui.library.LibraryViewModel
import ch.schmidtbit.shelfmark.ui.lists.ListsScreen
import ch.schmidtbit.shelfmark.ui.paper.CardIndex
import ch.schmidtbit.shelfmark.ui.paper.CardState
import ch.schmidtbit.shelfmark.ui.paper.INDEX_HIGH
import ch.schmidtbit.shelfmark.ui.paper.IndexCardSlot
import ch.schmidtbit.shelfmark.ui.paper.IndexTab
import ch.schmidtbit.shelfmark.ui.paper.LocalIndexCard
import ch.schmidtbit.shelfmark.ui.paper.LocalUnderneath
import ch.schmidtbit.shelfmark.ui.paper.TabColour
import ch.schmidtbit.shelfmark.ui.paper.rememberCardState
import ch.schmidtbit.shelfmark.ui.paper.sealSize
import ch.schmidtbit.shelfmark.ui.stats.CalendarScreen
import ch.schmidtbit.shelfmark.ui.stats.GoalsScreen
import ch.schmidtbit.shelfmark.ui.stats.MilestonesScreen
import ch.schmidtbit.shelfmark.ui.stats.RecapScreen
import ch.schmidtbit.shelfmark.ui.stats.StatsScreen
import ch.schmidtbit.shelfmark.ui.theme.ShelfmarkTheme
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The pages made of furniture and the calm ones behind them, each by itself, with the library of tools/render/reference/showcase-pages.json and,
 * for the two that have it, the card index below: on the day of the approved pictures and as large as they are, so that the two can be laid
 * over each other. The website takes its pictures of the same.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w360dp-h780dp-480dpi")
class FurniturePagesTest {
    @get:Rule val zurich = InZurich()
    @get:Rule val compose = createComposeRule()
    @get:Rule val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var container: AppContainer
    private lateinit var view: View
    private lateinit var card: CardState
    private lateinit var backs: OnBackPressedDispatcher
    private val today = LocalDate.of(2026, 12, 26)

    /** Where the pages wanted to go. */
    private val went = ArrayList<String>()

    @Before fun setUp() {
        val app = ApplicationProvider.getApplicationContext<ShelfmarkApp>()
        container = AppContainer(
            context = app, database = AppDatabase.inMemory(app), lookupOverride = BookLookup(emptyList()),
            settingsStore = PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "pages.preferences_pb") },
            coverProbeOverride = ImageProbe { false }, serverConfig = null, calendar = { today },
        )
    }

    @After fun tearDown() {
        container.scope.cancel()
        container.database.close()
        scope.cancel()
    }

    // ---- the frame around a page ----

    private val tabs = listOf(
        IndexTab("Regal", Icons.AutoMirrored.Rounded.MenuBook, TabColour.CREAM, "tabLibrary"),
        IndexTab("Listen", Icons.Rounded.Bookmarks, TabColour.SAGE, "tabLists"),
        IndexTab("Statistik", Icons.Rounded.BarChart, TabColour.BLUE, "tabStats"),
        IndexTab("Zitate", Icons.Rounded.FormatQuote, TabColour.OCHRE, "tabQuotes"),
        IndexTab("Freunde", Icons.Rounded.Group, TabColour.ROSE, "tabFriends"),
    )

    /** The library of the pictures. */
    private fun library() = runBlocking {
        val vault = ShareCodec.decodeVault(Json.parseToJsonElement(File("../tools/render/reference/showcase-pages.json").readText()))!!
        container.backup.restore(vault)
        container.settings.applyPrefs(vault.prefs!!)
    }

    /** A page as the app frames it: with the index below when it is one of the five ([tab]), a status bar of 28 as in the pictures, and letters so many times as [large]. */
    private fun show(night: Boolean = false, tab: Int? = null, large: Float = 1f, page: @Composable () -> Unit) {
        compose.setContent {
            view = LocalView.current
            backs = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            ShelfmarkTheme(if (night) "ember" else "paper", wall = if (night) "night_sky" else "") {
                card = rememberCardState()
                val slot = remember { IndexCardSlot(card) }
                CompositionLocalProvider(
                    LocalContainer provides container, LocalMotion provides false, LocalIndexCard provides slot, LocalUnderneath provides if (tab == null) 0.dp else INDEX_HIGH,
                    LocalDensity provides Density(LocalDensity.current.density, large),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        page()
                        if (tab != null) CardIndex(tabs, tab, { }, state = card, card = slot.content)
                    }
                }
            }
        }
        val bar = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, (28 * view.resources.displayMetrics.density).toInt(), 0, 0)).build()
        compose.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(view, bar) }
        compose.waitForIdle()
    }

    private fun lists(night: Boolean = false, large: Float = 1f) {
        val model = LibraryViewModel(container)
        show(night, tab = 1, large) { ListsScreen(model, onSettings = { went += "settings" }) { went += if (it is LibraryFilter.Status) it.status.name else (it as LibraryFilter.OnShelf).shelfId.toString() } }
        waitFor { has("list_NONE") }
    }

    private fun statistics(night: Boolean = false, large: Float = 1f) {
        show(night, tab = 2, large) {
            StatsScreen(
                onGoals = { went += "goals" }, onCalendar = { went += "calendar" }, onRecap = { went += "recap" }, onMilestones = { went += "milestones" },
                onSettings = { went += "settings" }, onOpenBook = { went += "book $it" }, today = today,
            )
        }
    }

    private fun calendar(night: Boolean = false, large: Float = 1f) = show(night, large = large) { CalendarScreen({ went += "back" }, { went += "book $it" }, today) }
    private fun milestones(night: Boolean = false, large: Float = 1f) = show(night, large = large) { MilestonesScreen({ went += "back" }, { went += "book $it" }, today) }
    private fun recap(night: Boolean = false, large: Float = 1f) = show(night, large = large) { RecapScreen({ went += "back" }, { went += "book $it" }, today) }
    private fun goals(night: Boolean = false, large: Float = 1f) = show(night, large = large) { GoalsScreen({ went += "back" }, today) }

    // ---- what is on a page ----

    private fun waitFor(condition: () -> Boolean) = compose.waitUntil(30_000, condition)
    private fun all(tag: String): List<SemanticsNode> = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes()
    private fun has(tag: String) = all(tag).isNotEmpty()
    private fun node(tag: String): SemanticsNode = compose.onAllNodesWithTag(tag, useUnmergedTree = true).onFirst().fetchSemanticsNode()
    private fun shows(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    /** What a screen reader says about it. */
    private fun says(tag: String): String = node(tag).config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()
    private fun tappable(tag: String) = SemanticsActions.OnClick in node(tag).config

    private fun tap(tag: String) {
        waitFor { has(tag) }
        compose.onAllNodesWithTag(tag).onFirst().performClick()
        compose.waitForIdle()
    }

    private fun reach(tag: String) {
        waitFor { has(tag) }
        compose.onNodeWithTag(tag, useUnmergedTree = true).performScrollTo()
        compose.waitForIdle()
    }

    private fun back() {
        compose.runOnUiThread { backs.onBackPressed() }
        compose.waitForIdle()
    }

    private fun pullTheCard() {
        compose.runOnUiThread { card.pull() }
        compose.waitForIdle()
    }

    private fun shot(name: String, night: Boolean = false) {
        compose.waitForIdle()
        captureScreenRoboImage("build/outputs/roborazzi/furniture_${name}_${if (night) "night" else "day"}.png")
    }

    // ---- the lists ----

    private fun picturesOfTheLists(night: Boolean) {
        library()
        lists(night)
        waitFor { shows("Nochmals") }
        shot("lists", night)
    }

    @Test fun theListsByDay() = picturesOfTheLists(false)
    @Test fun theListsAtNight() = picturesOfTheLists(true)

    /** The hint is pinned over the drawers: they go on behind it without a gap, down to the lower edge of the screen. */
    private fun picturesWithoutLists(night: Boolean) {
        lists(night)
        waitFor { has("noLists") }
        shot("lists_none", night)
        val rows = (2..9).mapNotNull { all("drawers_$it").firstOrNull()?.boundsInRoot }
        assertTrue(rows.size >= 4)
        rows.zipWithNext { above, below -> assertEquals(above.bottom, below.top, 0f) }
        assertEquals(780 * 3f, rows.last().bottom, 0f)
    }

    @Test fun theHintByDay() = picturesWithoutLists(false)
    @Test fun theHintAtNight() = picturesWithoutLists(true)

    // ---- the statistics ----

    private fun picturesOfTheYear(night: Boolean) {
        library()
        statistics(night)
        waitFor { has("ledgerGoal") && has("authors") }
        shot("stats", night)
        tap("month_8")
        shot("stats_month", night)
    }

    @Test fun theYearByDay() = picturesOfTheYear(false)
    @Test fun theYearAtNight() = picturesOfTheYear(true)

    /** All of the door, as if the screen went on. */
    private fun pictureOfTheDoor(night: Boolean) {
        library()
        statistics(night)
        waitFor { has("ledgerGoal") && has("library") }
        shot("stats_door", night)
    }

    @Test @Config(qualifiers = "de-w360dp-h2300dp-480dpi") fun theDoorByDay() = pictureOfTheDoor(false)
    @Test @Config(qualifiers = "de-w360dp-h2300dp-480dpi") fun theDoorAtNight() = pictureOfTheDoor(true)

    // ---- the calendar ----

    private fun picturesOfTheCalendar(night: Boolean) {
        library()
        calendar(night)
        waitFor { shows("189 Lesetage") }
        shot("calendar", night)
        tap("day_15")
        shot("calendar_slip", night)
    }

    @Test fun theCalendarByDay() = picturesOfTheCalendar(false)
    @Test fun theCalendarAtNight() = picturesOfTheCalendar(true)

    // ---- the pass ----

    private fun pictureOfThePass(night: Boolean) {
        library()
        milestones(night)
        waitFor { has("journey") }
        shot("milestones", night)
    }

    @Test fun thePassByDay() = pictureOfThePass(false)
    @Test fun thePassAtNight() = pictureOfThePass(true)
    @Test @Config(qualifiers = "de-w360dp-h1700dp-480dpi") fun thePassAndTheWaySoFar() {
        library()
        milestones()
        waitFor { has("journey") }
        shot("milestones_long")
    }

    // ---- the calm pages ----

    private fun picturesOfTheDiary(night: Boolean) {
        library()
        recap(night)
        waitFor { shows("Bücher beendet") }
        shot("recap", night)
        tap("recapYear")
        shot("recap_year", night)
    }

    @Test @Config(qualifiers = "de-w360dp-h1500dp-480dpi") fun theDiaryByDay() = picturesOfTheDiary(false)
    @Test @Config(qualifiers = "de-w360dp-h1500dp-480dpi") fun theDiaryAtNight() = picturesOfTheDiary(true)

    private fun picturesOfTheGoals(night: Boolean) {
        library()
        runBlocking {
            container.library.saveGoal(Goal(kind = GoalKind.PAGES, target = 12_000, startDay = 0, endDay = 0, repeat = GoalRepeat.YEARLY))
            container.library.saveGoal(Goal(name = "Jeden Tag ein wenig", kind = GoalKind.MINUTES, target = 20, startDay = 0, endDay = 0, repeat = GoalRepeat.DAILY))
        }
        goals(night)
        waitFor { all("goalCard").size == 3 }
        shot("goals", night)
    }

    @Test fun theGoalsByDay() = picturesOfTheGoals(false)
    @Test fun theGoalsAtNight() = picturesOfTheGoals(true)

    // ---- what the pages do ----

    /** A book that was finished on this day. */
    private suspend fun finish(title: String, on: String, pages: Int = 300) = container.database.books().insert(
        Book(title = title, authors = "Jane Austen", pageCount = pages, status = ReadingStatus.READ, readCount = 1, finishedOn = LocalDate.parse(on).toEpochDay()),
    )

    private fun tapText(text: String) {
        compose.onAllNodesWithText(text).onFirst().performClick()
        compose.waitForIdle()
    }

    private fun about(tag: String) = node(tag).config[SemanticsProperties.PaneTitle]

    @Test fun aTapOnAMonthShowsItsBooksAndATapOnOneOpensIt() {
        library()
        statistics()
        waitFor { has("ledgerGoal") }
        assertEquals("August: 4 Bücher", says("month_8"))
        assertFalse(has("monthSlip"))
        tap("month_8")
        // The one finished first is the first on the slip, and each has its day.
        assertEquals("August 2026", about("monthSlip"))
        assertTrue(shows("4 Bücher") && shows("13. Aug.") && shows("31. Aug."))
        assertEquals(4, all("slipBook").size)
        tapText("Walden")
        assertEquals(listOf("book 19"), went)

        // The next month brings its own books. The same one once more puts the slip away, and so do its cross and the way back.
        tap("month_2")
        assertTrue(shows("Momo") && !shows("Walden"))
        tap("month_2")
        assertFalse(has("monthSlip"))
        tap("month_5")
        tap("slipClose")
        assertFalse(has("monthSlip"))
        tap("month_5")
        assertTrue(has("monthSlip"))
        back()
        assertFalse(has("monthSlip"))
    }

    @Test fun aMonthWithoutABookHasNothingToTap() {
        runBlocking { finish("Emma", "2026-03-05") }
        statistics()
        waitFor { says("month_3") == "März: 1 Buch" }
        assertTrue(tappable("month_3"))
        assertEquals("Februar: 0 Bücher", says("month_2"))
        assertFalse(tappable("month_2"))
    }

    /** More books than a pile has room for are counted on a tag that looks out of it, and are all on the slip. */
    @Test fun aMonthWithManyBooksShowsAllOfThem() {
        runBlocking { repeat(16) { finish("Band ${it + 1}", "2026-05-%02d".format(it + 1), pages = 90 + 60 * it) } }
        statistics()
        waitFor { says("month_5") == "Mai: 16 Bücher" }
        shot("stats_many")
        tap("month_5")
        assertEquals(16, all("slipBook").size)
    }

    @Test fun theDrawersTheCardAndTheLedgerLeadOn() {
        library()
        statistics()
        waitFor { has("ledgerGoal") }
        listOf("openCalendar", "openRecap", "openMilestones").forEach(::tap)
        assertEquals(listOf("calendar", "recap", "milestones"), went)
        went.clear()
        reach("openGoals")
        tap("openGoals")
        pullTheCard()
        shot("stats_card")
        listOf("cardCalendar", "cardRecap", "cardMilestones", "cardGoals", "openSettings").forEach(::tap)
        assertEquals(listOf("goals", "calendar", "recap", "milestones", "goals", "settings"), went)
    }

    @Test fun theLedgerHasThisYearBesideTheLastOne() {
        library()
        statistics()
        waitFor { has("ledgerGoal") }
        assertEquals("Bücher beendet: 23, 2025: 9", says("ledger_BOOKS"))
        assertEquals("Seiten gelesen: 9100, 2025: 3052", says("ledger_PAGES"))
        assertEquals("Lesezeit: 154 h, 2025: 51 h", says("ledger_TIME"))
        assertEquals("Lesesträhne (Aktuell): 5 Tage, 2025: 6 Tage", says("ledger_STREAK"))
        assertEquals("Rekord: 8 Tage", says("ledger_RECORD"))
        assertEquals("Sitzungen: 202, 2025: 65", says("ledger_SESSIONS"))
        assertTrue(compose.onAllNodesWithContentDescription("Ziel: 24 Bücher, 23 von 24 Bücher").fetchSemanticsNodes().isNotEmpty())
        assertTrue(shows("Eins noch!"))
    }

    @Test fun withoutABookThereIsAnEmptyCaseAndNothingElseToCount() {
        statistics()
        waitFor { has("library") }
        assertTrue(shows("Noch keine Ziele."))
        for (slip in listOf("ledgerGoal", "authors", "weekdays", "genres", "formats", "ratings")) assertFalse(slip, has(slip))
        (1..12).forEach { assertFalse(tappable("month_$it")) }
        shot("stats_empty")
    }

    /** All the pages of a book that was only ticked off count on its last day. The slip of that day does not claim that they were read on it. */
    @Test fun aDaySaysThatNotAllOfItWasLogged() {
        runBlocking { container.library.addBook(Book(title = "Emma", pageCount = 300, status = ReadingStatus.READ, readCount = 1, finishedOn = LocalDate.of(2026, 12, 14).toEpochDay())) }
        calendar()
        waitFor { tappable("day_14") }
        tap("day_14")
        waitFor { has("dayCard") }
        assertTrue(shows("300 Seiten") && shows("Beendet") && shows("Was niemand erfasst hat, zählt am Tag, an dem ein Buch beendet wurde."))
    }

    @Test fun aTapOnADayShowsWhatWasReadOnIt() {
        library()
        calendar()
        waitFor { shows("189 Lesetage") }
        assertEquals("15. Dezember 2026, 80 Seiten · 1 h 25 min, Die Verwandlung", says("day_15"))
        assertEquals("14. Dezember 2026", says("day_14"))
        tap("day_15")
        assertEquals("15. Dez. 2026", about("dayCard"))
        assertTrue(shows("80 Seiten · 1 h 25 min") && shows("Beendet"))
        tapText("Die Verwandlung")
        assertEquals(listOf("book 26"), went)
        // The next day may be one without reading, and says so. Once more puts the slip away.
        tap("day_14")
        assertTrue(shows("An diesem Tag nichts gelesen."))
        tap("day_14")
        assertFalse(has("dayCard"))
        tap("day_12")
        back()
        assertFalse(has("dayCard"))
        assertEquals(listOf("book 26"), went)
    }

    @Test fun theArrowsTurnTheMonthsAndWithThemTheYear() {
        library()
        calendar()
        waitFor { shows("189 Lesetage") }
        assertTrue(shows("750 Seiten · 12 h 45 min · 1 beendet"))
        tap("day_15")
        tap("calendarPrev")
        // The slip of a day goes with its month.
        assertTrue(shows("November 2026") && !has("dayCard"))
        repeat(11) { tap("calendarPrev") }
        assertTrue(shows("Dezember 2025") && shows("Das Jahr 2025") && !shows("189 Lesetage"))
        tap("calendarNext")
        assertTrue(shows("Januar 2026") && shows("189 Lesetage"))
        // January 2026 began on a Thursday and takes five rows.
        assertTrue(has("day_31"))
    }

    @Test fun everyDrawerOpensItsList() {
        library()
        lists()
        waitFor { shows("Nochmals") }
        listOf("list_READING", "list_NONE", "list_READ", "list_WISHLIST", "list_ABANDONED", "list_custom_100", "list_custom_105").forEach(::tap)
        assertEquals(listOf("READING", "NONE", "READ", "WISHLIST", "ABANDONED", "100", "105"), went)
        went.clear()
        pullTheCard()
        shot("lists_card")
        tap("openSettings")
        assertEquals(listOf("settings"), went)
    }

    // Dialogs with a text field never come to rest on an emulated screen as large as a phone (see AppFlowTest).
    @Config(sdk = [35], qualifiers = "de")
    @Test fun aListIsMadeRenamedAndDeleted() {
        fun names() = runBlocking { container.library.shelves.first() }.map { it.name }
        lists()
        // Without one there is a hint over the blank drawers.
        waitFor { has("noLists") }
        pullTheCard()
        tap("cardNewList")
        assertFalse(card.up)
        compose.onNodeWithTag("nameField").performTextReplacement("Krimis")
        tapText("Speichern")
        waitFor { names() == listOf("Krimis") && !has("noLists") }
        val id = runBlocking { container.library.shelves.first() }.single().id
        waitFor { has("listMenu_$id") }

        // On this small screen the drawers go down behind the card index.
        fun menu() {
            compose.onNodeWithTag("lists").performTouchInput { swipeUp(startY = centerY) }
            tap("listMenu_$id")
        }
        menu()
        tapText("Umbenennen")
        compose.onNodeWithTag("nameField").performTextReplacement("Krimis im Zug")
        tapText("Speichern")
        waitFor { names() == listOf("Krimis im Zug") }

        menu()
        tapText("Löschen")
        assertTrue(shows("Liste «Krimis im Zug» löschen?"))
        tap("confirmDeleteYes")
        waitFor { names().isEmpty() && has("noLists") }
    }

    @Test fun theNumberOnASealStaysWithinItsRings() =
        Json.parseToJsonElement(File("../tools/render/reference/furniture-cases.json").readText()).jsonObject.getValue("sealSizes").jsonArray.map { it.jsonObject }.forEach {
            assertEquals("$it", it.getValue("size").jsonPrimitive.float, sealSize(it.getValue("text").jsonPrimitive.content), 0f)
        }

    @Test fun thePassSaysHowFarOneIs() {
        library()
        milestones()
        waitFor { has("journey") }
        val states = compose.onAllNodesWithTag("milestone_BOOKS", useUnmergedTree = true).onFirst().fetchSemanticsNode().children.mapNotNull { it.config.getOrNull(SemanticsProperties.StateDescription) }
        assertEquals(listOf("Nächster Meilenstein: 50"), states)
        assertTrue(compose.onAllNodesWithContentDescription("25, erreicht").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithContentDescription("50, noch nicht").fetchSemanticsNodes().isNotEmpty())
        reach("journey_BOOKS_25")
        assertTrue(shows("25. Aug. 2026"))
        tap("journey_BOOKS_25")
        assertEquals(listOf("book 19"), went)
    }

    @Test fun theDiaryTurnsToOtherMonthsAndYears() {
        library()
        recap()
        waitFor { shows("Dezember 2026") }
        tap("recapPrev")
        assertTrue(shows("November 2026"))
        tap("recapYear")
        assertTrue(shows("2026") && !shows("November 2026"))
        // A year of covers is shown at first only so far.
        fun covers() = compose.onAllNodesWithContentDescription("Die Verwandlung").fetchSemanticsNodes().size
        assertEquals(0, covers())
        reach("recapAll")
        tap("recapAll")
        assertEquals(1, covers())
        assertFalse(has("recapAll"))
        reach("recapBook_26")
        tap("recapBook_26")
        assertEquals(listOf("book 26"), went)
        reach("recapPrev")
        tap("recapPrev")
        assertTrue(shows("2025"))
        assertTrue(has("recapBook_35"))
    }

    @Config(sdk = [35], qualifiers = "de")
    @Test fun aGoalIsSetChangedAndDeleted() {
        fun kept() = runBlocking { container.library.goals.first() }
        goals()
        waitFor { shows("Noch keine Ziele. Setz dir eines") }
        tap("newGoal")
        tap("goalKind_PAGES")
        tap("goalRepeat_MONTHLY")
        reach("goalTarget")
        compose.onNodeWithTag("goalTarget").performTextReplacement("500")
        tap("goalSave")
        waitFor { shows("500 Seiten, jeden Monat") && shows("0 von 500 Seiten") }
        assertEquals(GoalKind.PAGES to GoalRepeat.MONTHLY, kept().single().let { it.kind to it.repeat })
        tap("goalCard")
        assertTrue(shows("Ziel bearbeiten"))
        reach("goalName")
        compose.onNodeWithTag("goalName").performTextReplacement("Durchhalten")
        tap("goalSave")
        waitFor { shows("Durchhalten") }
        assertEquals(500, kept().single().target)
        tap("deleteGoal")
        tap("confirmDeleteYes")
        waitFor { kept().isEmpty() && shows("Noch keine Ziele. Setz dir eines") }
    }

    /** What is on a card of a goal, and stamped on it. */
    @Test fun aGoalSaysHowItStands() {
        library()
        runBlocking {
            container.library.saveGoal(Goal(name = "Leicht", kind = GoalKind.BOOKS, target = 20, startDay = 0, endDay = 0, repeat = GoalRepeat.YEARLY))
            container.library.saveGoal(Goal(name = "Damals", kind = GoalKind.BOOKS, target = 20, startDay = LocalDate.of(2025, 1, 1).toEpochDay(), endDay = LocalDate.of(2025, 12, 31).toEpochDay(), repeat = GoalRepeat.ONCE))
        }
        goals()
        waitFor { all("goalCard").size == 3 }
        assertTrue(shows("Ziel erreicht") && shows("Zeitraum abgelaufen") && shows("Im Rückstand"))
        assertTrue(shows("23 von 24 Bücher · 95\u00A0%") && shows("Ein Buch alle 6 Tage bringt dich ans Ziel"))
    }

    // ---- large letters on a small phone ----

    /** What cannot be read of the texts on the screen: those that are cut off, and those with a word torn apart. */
    private fun unread(): List<String> = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes().mapNotNull { node ->
        val found = ArrayList<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!(found)
        val laid = found.first()
        val text = laid.layoutInput.text.text
        val lines = 0 until laid.lineCount
        val why = when {
            laid.multiParagraph.height > laid.size.height + 1 -> "too low"
            lines.any { laid.getLineRight(it) - laid.getLineLeft(it) > laid.size.width + 1 } -> "too narrow"
            lines.any(laid::isLineEllipsized) -> "cut short"
            lines.drop(1).any { line -> laid.getLineStart(line).let { it in 1..text.lastIndex && text[it - 1].isLetterOrDigit() && text[it].isLetterOrDigit() } } -> "torn apart"
            else -> null
        }
        why?.let { "$it: $text" }
    }

    /** A page in letters twice as large as usual, with long names on it, and what there is on it to read once everything is [there]. */
    private fun large(name: String, there: () -> Boolean, page: @Composable () -> Unit) {
        library()
        runBlocking {
            container.settings.setProfileName("Maximiliane Theodora")
            container.library.createShelf(LONG)
            container.library.saveGoal(Goal(name = "Jeden Tag ein wenig, auch wenn es spät wird", kind = GoalKind.MINUTES, target = 20, startDay = 0, endDay = 0, repeat = GoalRepeat.DAILY))
            container.library.saveGoal(Goal(kind = GoalKind.PAGES, target = 12_000, startDay = 0, endDay = 0, repeat = GoalRepeat.YEARLY))
        }
        show(tab = if (name == "lists") 1 else if (name == "stats") 2 else null, large = 2f, page = page)
        waitFor(there)
        shot("large_$name")
        assertEquals(emptyList<String>(), unread())
    }

    @Test @Config(qualifiers = "de-w320dp-h1500dp-320dpi") fun theListsInLargeLetters() {
        val model = LibraryViewModel(container)
        // A name of any length is cut, but only when it does not even fit in smaller letters.
        try {
            large("lists", { shows(LONG) }) { ListsScreen(model) { } }
        } catch (e: AssertionError) {
            assertTrue(e.message, e.message!!.contains("[cut short: $LONG]"))
        }
    }

    @Test @Config(qualifiers = "de-w320dp-h3500dp-320dpi") fun theStatisticsInLargeLetters() = large("stats", { shows("Eins noch!") && has("library") }) { StatsScreen({ }, { }, { }, { }, today = today) }

    @Test @Config(qualifiers = "de-w320dp-h1000dp-320dpi") fun theCalendarInLargeLetters() {
        large("calendar", { shows("189 Lesetage") }) { CalendarScreen({ }, { }, today) }
        tap("day_15")
        shot("large_calendar_slip")
        assertEquals(emptyList<String>(), unread())
    }

    @Test @Config(qualifiers = "de-w320dp-h2100dp-320dpi") fun thePassInLargeLetters() = large("milestones", { has("journey") && shows("Maximiliane") }) { MilestonesScreen({ }, { }, today) }
    @Test @Config(qualifiers = "de-w320dp-h2300dp-320dpi") fun theDiaryInLargeLetters() = large("recap", { shows("750") }) { RecapScreen({ }, { }, today) }
    @Test @Config(qualifiers = "de-w320dp-h1900dp-320dpi") fun theGoalsInLargeLetters() = large("goals", { all("goalCard").size == 3 }) { GoalsScreen({ }, today) }
}

/** The longest name a list can have is 40 letters. */
private const val LONG = "Bücher, die ich noch einmal lesen will"
