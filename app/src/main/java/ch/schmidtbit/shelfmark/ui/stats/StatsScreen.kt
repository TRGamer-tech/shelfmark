package ch.schmidtbit.shelfmark.ui.stats

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.stats.GoalMath
import ch.schmidtbit.shelfmark.data.stats.GoalProgress
import ch.schmidtbit.shelfmark.data.stats.Insights
import ch.schmidtbit.shelfmark.data.stats.LibraryStats
import ch.schmidtbit.shelfmark.data.stats.StatsCalculator
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.components.RunsOn
import ch.schmidtbit.shelfmark.ui.labelRes
import ch.schmidtbit.shelfmark.ui.paper.CardLine
import ch.schmidtbit.shelfmark.ui.paper.IndexCard
import ch.schmidtbit.shelfmark.ui.paper.Parts
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.Stars
import ch.schmidtbit.shelfmark.ui.paper.Typed
import ch.schmidtbit.shelfmark.ui.paper.WallPage
import ch.schmidtbit.shelfmark.ui.paper.furnitureScale
import ch.schmidtbit.shelfmark.ui.paper.goingOn
import ch.schmidtbit.shelfmark.ui.paper.inks
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** The case stands this far below the status bar, and the first slip this far below the case. */
private val CASE_BELOW = 2.dp
private val SLIPS_BELOW = 9.dp
private val SLIPS_BETWEEN = 18.dp

/** Below the last slip there is some of the door left. */
private val DOOR_FOOT = 26.dp

/**
 * The year as a piece of furniture: the books that were finished lie in their months, three drawers lead to the calendar, the look back and the
 * milestones, and what else there is to count is pinned to the door below. [today] is only given by tests.
 */
@Composable
fun StatsScreen(
    onGoals: () -> Unit,
    onCalendar: () -> Unit,
    onRecap: () -> Unit,
    onMilestones: () -> Unit,
    onSettings: () -> Unit = {},
    onOpenBook: (Long) -> Unit = {},
    today: LocalDate = remember { LocalDate.now() },
) {
    val container = LocalContainer.current
    val books by container.library.books.collectAsStateWithLifecycle(initialValue = emptyList())
    val sessions by container.library.sessions.collectAsStateWithLifecycle(initialValue = emptyList())
    val quotes by container.library.quotes.collectAsStateWithLifecycle(initialValue = emptyList())
    val goals by container.library.goals.collectAsStateWithLifecycle(initialValue = emptyList())
    val stats = remember(books, sessions, quotes.size, today) { StatsCalculator.compute(books, sessions, quotes.size, today) }
    val ledger = remember(stats, books, sessions) { ledgerOf(stats, Insights.days(books, sessions).keys) }
    val progress = remember(goals, books, sessions, today) { goals.filter { !it.archived }.map { GoalMath.progress(it, books, sessions, today) } }
    val piles = remember(books, today.year) { finishedByMonth(books, today.year).map { pileOf(it, ::thickOf) } }
    var chosen by rememberSaveable { mutableStateOf<Int?>(null) }

    val calendar = stringResource(R.string.calendar_title)
    val recap = stringResource(R.string.recap_title)
    val milestones = stringResource(R.string.milestones_title)
    IndexCard {
        CardLine(Icons.Rounded.CalendarMonth, calendar, onCalendar, Modifier.testTag("cardCalendar"))
        CardLine(Icons.Rounded.AutoAwesome, recap, onRecap, Modifier.testTag("cardRecap"))
        CardLine(Icons.Rounded.EmojiEvents, milestones, onMilestones, Modifier.testTag("cardMilestones"))
        CardLine(Icons.Rounded.Flag, stringResource(R.string.goals_manage), onGoals, Modifier.testTag("cardGoals"))
        CardLine(Icons.Rounded.Settings, stringResource(R.string.settings_title), onSettings, Modifier.testTag("openSettings"))
    }

    WallPage(stringResource(R.string.tab_stats)) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val high = maxHeight
            val scale = furnitureScale()
            val above = padding.calculateTopPadding() + CASE_BELOW
            val here = LocalDensity.current
            val list = rememberLazyListState()
            RunsOn(list, padding.calculateTopPadding(), padding.calculateBottomPadding()) { runs ->
                LazyColumn(runs.testTag("stats"), list, PaddingValues(top = above), horizontalAlignment = Alignment.CenterHorizontally) {
                    item(key = "case") {
                        YearCase(
                            today.year, piles, now = today.monthValue - 1, chosen = chosen, onMonth = { chosen = if (chosen == it) null else it },
                            drawers = listOf(CaseDrawer(calendar, "openCalendar", onCalendar), CaseDrawer(recap, "openRecap", onRecap), CaseDrawer(milestones, "openMilestones", onMilestones)),
                        )
                    }
                    item(key = "door") {
                        // What is pinned to the door is as large as the furniture. But it is paper, so letters as large as the reader likes find room on it.
                        CompositionLocalProvider(LocalDensity provides Density(here.density * scale, here.fontScale)) {
                            // The door goes down to the lower edge of the screen, however little hangs on it.
                            val case = Parts.getValue("year_case").height
                            Box(Modifier.width(360.dp).heightIn(min = (high - above) / scale - case.dp).goingOn("year_panel", above = case), contentAlignment = Alignment.TopCenter) {
                                Column(Modifier.padding(top = SLIPS_BELOW, bottom = padding.calculateBottomPadding() / scale + DOOR_FOOT), verticalArrangement = Arrangement.spacedBy(SLIPS_BETWEEN), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Slips(stats, ledger, progress, onGoals)
                                }
                            }
                        }
                    }
                }
            }
            MonthSlip(chosen, today.year, piles, padding.calculateBottomPadding(), high, onOpenBook) { chosen = null }
        }
    }
}

/** Everything that is pinned to the door: the ledger first, then what there is something to say about. */
@Composable
private fun Slips(stats: LibraryStats, ledger: List<LedgerEntry>, goals: List<GoalProgress>, onGoals: () -> Unit) {
    LedgerSlip(stats, ledger, goals, onGoals)
    if (stats.topAuthors.isNotEmpty()) CountSlip(stringResource(R.string.stats_top_authors), "authors") { stats.topAuthors.forEach { (name, count) -> CountLine(name, count) } }
    ChartSlip(stringResource(R.string.stats_pages_per_month), "pages", stats.thisYear.pagesPerMonth, List(12) { monthName(it, TextStyle.NARROW) }, List(12) { monthName(it) }, squares = 2)
    if (stats.pagesByWeekday.any { it > 0 }) {
        ChartSlip(stringResource(R.string.stats_by_weekday), "weekdays", stats.pagesByWeekday, DayOfWeek.entries.map { weekdayName(it) }, DayOfWeek.entries.map { it.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault()) }, squares = 3)
    }
    if (stats.topGenres.isNotEmpty()) CountSlip(stringResource(R.string.stats_top_genres), "genres") { stats.topGenres.forEach { (name, count) -> CountLine(name, count) } }
    if (stats.byFormat.isNotEmpty()) CountSlip(stringResource(R.string.stats_by_format), "formats") { stats.byFormat.forEach { (format, count) -> CountLine(stringResource(format.labelRes()), count, id = format.name) } }
    if (stats.byRating.any { it > 0 }) {
        CountSlip(stringResource(R.string.stats_by_rating), "ratings") {
            stats.byRating.forEachIndexed { i, count -> CountLine("$i", count) { Stars(i + 1f, starSize = 15.dp) } }
        }
    }
    LibrarySlip(stats)
}

/** Monday as "Mo". */
internal fun weekdayName(day: DayOfWeek): String = day.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(2)

/** A day without its year, the way the reader's language writes it: "20. März", "Mar 20". */
internal fun dayAndMonth(): DateTimeFormatter = Locale.getDefault().let { DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(it, "dMMM"), it) }

/** The books of a month, each with the day it was finished on. */
@Composable
private fun BoxScope.MonthSlip(month: Int?, year: Int, piles: List<MonthPile>, under: Dp, high: Dp, onOpenBook: (Long) -> Unit, onDismiss: () -> Unit) {
    RisingSlip(month, stamp = { "${monthName(it)} $year" }, under = under, high = high, onDismiss = onDismiss, modifier = Modifier.testTag("monthSlip")) { shown ->
        val books = piles[shown].books
        Text(pluralStringResource(R.plurals.book_count, books.size, books.size), Modifier.padding(bottom = 4.dp), color = inks().soft, style = Typed(12.5f, 16f))
        val day = remember { dayAndMonth() }
        books.forEachIndexed { i, book ->
            SlipBook(book, onOpen = { onOpenBook(book.id) }, last = i == books.lastIndex) {
                book.finishedOn?.let { Text(LocalDate.ofEpochDay(it).format(day), color = inks().soft, style = Print(14f, 17f)) }
            }
        }
    }
}
