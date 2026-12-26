@file:OptIn(ExperimentalLayoutApi::class)

package ch.schmidtbit.shelfmark.ui.stats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.stats.Insights
import ch.schmidtbit.shelfmark.data.stats.ReaderType
import ch.schmidtbit.shelfmark.data.stats.Recap
import ch.schmidtbit.shelfmark.data.stats.TimeOfDay
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.components.BookCover
import ch.schmidtbit.shelfmark.ui.components.formatDuration
import ch.schmidtbit.shelfmark.ui.coverModelOf
import ch.schmidtbit.shelfmark.ui.formatRating
import ch.schmidtbit.shelfmark.ui.paper.Choice
import ch.schmidtbit.shelfmark.ui.paper.Choices
import ch.schmidtbit.shelfmark.ui.paper.Cover
import ch.schmidtbit.shelfmark.ui.paper.DeskPage
import ch.schmidtbit.shelfmark.ui.paper.Hand
import ch.schmidtbit.shelfmark.ui.paper.Paper
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.SlipSection
import ch.schmidtbit.shelfmark.ui.paper.Stars
import ch.schmidtbit.shelfmark.ui.paper.TitleSlip
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.fitted
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.util.Dates
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

private fun ReaderType.titleRes(): Int = when (this) {
    ReaderType.QUIET_SHELF -> R.string.reader_quiet
    ReaderType.WEEKEND_READER -> R.string.reader_weekend
    ReaderType.EARLY_BIRD -> R.string.reader_early
    ReaderType.AFTERNOON_ESCAPIST -> R.string.reader_afternoon
    ReaderType.EVENING_UNWINDER -> R.string.reader_evening
    ReaderType.NIGHT_OWL -> R.string.reader_night
}

private fun ReaderType.textRes(): Int = when (this) {
    ReaderType.QUIET_SHELF -> R.string.reader_quiet_text
    ReaderType.WEEKEND_READER -> R.string.reader_weekend_text
    ReaderType.EARLY_BIRD -> R.string.reader_early_text
    ReaderType.AFTERNOON_ESCAPIST -> R.string.reader_afternoon_text
    ReaderType.EVENING_UNWINDER -> R.string.reader_evening_text
    ReaderType.NIGHT_OWL -> R.string.reader_night_text
}

private fun TimeOfDay.labelRes(): Int = when (this) {
    TimeOfDay.MORNING -> R.string.time_morning
    TimeOfDay.AFTERNOON -> R.string.time_afternoon
    TimeOfDay.EVENING -> R.string.time_evening
    TimeOfDay.NIGHT -> R.string.time_night
}

/** Looks back at one month or one year, as the pages of a diary: what was read, how much, and when. [today] is only given by tests. */
@Composable
fun RecapScreen(onBack: () -> Unit, onOpenBook: (Long) -> Unit, today: LocalDate = remember { LocalDate.now() }) {
    val container = LocalContainer.current
    val books by container.library.books.collectAsStateWithLifecycle(initialValue = emptyList())
    val sessions by container.library.sessions.collectAsStateWithLifecycle(initialValue = emptyList())
    val purchases by container.library.purchases.collectAsStateWithLifecycle(initialValue = emptyList())
    var yearly by rememberSaveable { mutableStateOf(false) }
    var monthIndex by rememberSaveable { mutableStateOf(today.year * 12 + today.monthValue - 1) }
    val month = YearMonth.of(monthIndex / 12, monthIndex % 12 + 1)
    val from = if (yearly) LocalDate.of(month.year, 1, 1) else month.atDay(1)
    val to = if (yearly) LocalDate.of(month.year, 12, 31) else month.atEndOfMonth()
    val recap = remember(books, sessions, purchases, from, to) { Insights.recap(books, sessions, purchases, from, to) }
    val step = if (yearly) 12 else 1

    DeskPage(stringResource(R.string.recap_title), back = onBack, titled = true) { padding ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag("recap").padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp)) {
            TitleSlip(stringResource(R.string.recap_title), kind = Paper.BOOK) {
                Choices(Modifier.padding(start = 9.dp)) {
                    Choice(!yearly, { yearly = false }, label = { Text(stringResource(R.string.recap_month)) }, modifier = Modifier.testTag("recapMonth"))
                    Choice(yearly, { yearly = true }, label = { Text(stringResource(R.string.recap_year)) }, modifier = Modifier.testTag("recapYear"))
                }
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Turn(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.calendar_previous), "recapPrev") { monthIndex -= step }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Text(
                            if (yearly) month.year.toString() else "${monthName(month.monthValue - 1)} ${month.year}",
                            Modifier.fitted().semantics { liveRegion = LiveRegionMode.Polite }.testTag("recapTime"), color = inks().ink, style = Cover(20f, 26f), textAlign = TextAlign.Center,
                        )
                    }
                    Turn(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.calendar_next), "recapNext") { monthIndex += step }
                }
                Text(stringResource(recap.readerType.titleRes()), Modifier.padding(top = 6.dp), color = inks().hand, style = Hand(28f, 32f))
                Text(stringResource(recap.readerType.textRes()), Modifier.padding(top = 2.dp), color = inks().soft, style = Print(17f, 22f))
            }
            SlipSection(stringResource(R.string.recap_numbers), kind = Paper.BOOK) {
                Written(stringResource(R.string.stats_books_finished), spaced(recap.finished.size))
                Written(stringResource(R.string.stats_pages), spaced(recap.pages))
                Written(stringResource(R.string.stats_time), formatDuration(recap.minutes))
                Written(stringResource(R.string.stats_sessions), spaced(recap.sessions))
                Written(stringResource(R.string.recap_reading_days), spaced(recap.readingDays))
                Written(stringResource(R.string.stats_streak_best), pluralStringResource(R.plurals.days, recap.bestStreak, recap.bestStreak), last = true)
            }
            if (recap.finished.isNotEmpty()) SlipSection(stringResource(R.string.recap_finished), kind = Paper.BOOK) { Album(recap.finished, onOpenBook) }
            Highlights(recap, onOpenBook)
            if (recap.topAuthors.isNotEmpty() || recap.topGenres.isNotEmpty()) {
                SlipSection(stringResource(R.string.recap_favourites), kind = Paper.BOOK) {
                    if (recap.topAuthors.isNotEmpty()) Fact(stringResource(R.string.stats_top_authors), recap.topAuthors.joinToString(", ") { "${it.first} (${it.second})" }, last = recap.topGenres.isEmpty())
                    if (recap.topGenres.isNotEmpty()) Fact(stringResource(R.string.stats_top_genres), recap.topGenres.joinToString(", ") { "${it.first} (${it.second})" }, last = true)
                }
            }
            if (recap.spent.isNotEmpty()) {
                SlipSection(stringResource(R.string.recap_spent), kind = Paper.BOOK) {
                    recap.spent.forEach { (currency, amount) -> Text(String.format(Locale.getDefault(), "%.2f %s", amount, currency).trim(), color = inks().hand, style = Hand(24f, 30f, weight = 600)) }
                }
            }
        }
    }
}

/** An arrow beside what it turns, as large as a finger needs it. */
@Composable
private fun Turn(icon: ImageVector, says: String, tag: String, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clickable(role = Role.Button, onClick = onClick).testTag(tag), contentAlignment = Alignment.Center) { Icon(icon, contentDescription = says, tint = inks().soft, modifier = Modifier.size(26.dp)) }
}

/** The line under something written on a page, but for the last one. */
@Composable
private fun Modifier.ruled(last: Boolean): Modifier {
    val rule = inks().rule
    return drawBehind { if (!last) drawRect(rule, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()), alpha = 0.3f) }
}

/** A line of the numbers: what it is in print, and how much by hand. */
@Composable
private fun Written(label: String, value: String, last: Boolean = false) {
    val inks = inks()
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }.ruled(last).heightIn(min = 30.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, Modifier.weight(1f).alignByBaseline(), color = inks.ink, style = Print(16f, 22f))
        Text(value, Modifier.alignByBaseline(), color = inks.hand, style = Hand(22f, 28f, weight = 600), maxLines = 1, softWrap = false)
    }
}

/** Something worth remembering: a small word for what it is, and below it what it was. */
@Composable
private fun Fact(label: String, value: String, last: Boolean = false, onClick: (() -> Unit)? = null, beside: @Composable (() -> Unit)? = null) {
    val inks = inks()
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier.semantics(mergeDescendants = true) { })
            .ruled(last)
            .heightIn(min = 48.dp)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, color = inks.faint, style = Print(13.5f, 17f))
            Text(value, color = inks.ink, style = Print(17f, 22f, weight = 600))
        }
        if (beside != null) beside()
    }
}

@Composable
private fun Highlights(recap: Recap, onOpenBook: (Long) -> Unit) {
    if (recap.bestRated == null && recap.longest == null && recap.bestDay == null && recap.favouriteWeekday == null) return
    val lines = ArrayList<@Composable (Boolean) -> Unit>()
    recap.bestRated?.let { book -> lines += { last -> Fact(stringResource(R.string.recap_best_rated), book.title, last, onClick = { onOpenBook(book.id) }) { Stars(book.rating, starSize = 16.dp) } } }
    recap.longest?.let { book ->
        lines += { last -> Fact(stringResource(R.string.recap_longest), book.title + " (" + pluralStringResource(R.plurals.pages_count, book.pageCount, book.pageCount) + ")", last, onClick = { onOpenBook(book.id) }) }
    }
    recap.bestDay?.let { day ->
        lines += { last -> Fact(stringResource(R.string.recap_best_day), Dates.format(day.day) + ": " + if (day.pages > 0) pluralStringResource(R.plurals.pages_count, day.pages, day.pages) else formatDuration(day.minutes), last) }
    }
    if (recap.averageRating > 0f) lines += { last -> Fact(stringResource(R.string.stats_average_rating), formatRating(Math.round(recap.averageRating * 10) / 10f), last) }
    recap.favouriteWeekday?.let { day -> lines += { last -> Fact(stringResource(R.string.recap_favourite_weekday), DayOfWeek.of(day).getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault()).replaceFirstChar(Char::uppercase), last) } }
    recap.favouriteTime?.let { time -> lines += { last -> Fact(stringResource(R.string.recap_favourite_time), stringResource(time.labelRes()), last) } }
    SlipSection(stringResource(R.string.recap_highlights), kind = Paper.BOOK) { lines.forEachIndexed { i, line -> line(i == lines.lastIndex) } }
}

// ---- the finished books ----

/** A cover in the diary is this wide, and so many of them are there at first: a year can have more than anybody wants to scroll past. */
private val ALBUM_WIDE = 76.dp
private const val ALBUM_FIRST = 12

/** The finished books as covers that are stuck into the diary, held by paper corners. A tap opens the book. */
@Composable
private fun ColumnScope.Album(books: List<Book>, onOpenBook: (Long) -> Unit) {
    val coverDir = LocalContainer.current.covers.dir
    var all by rememberSaveable { mutableStateOf(false) }
    val shown = if (all) books else books.take(ALBUM_FIRST)
    FlowRow(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(22.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        shown.forEach { book ->
            Box(Modifier.clickable(role = Role.Button) { onOpenBook(book.id) }.semantics { contentDescription = book.title }.testTag("recapBook_${book.id}").cornered()) {
                BookCover(book.title, book.authors, coverModelOf(coverDir, book), Modifier.width(ALBUM_WIDE), elevation = 0.dp)
            }
        }
    }
    if (shown.size < books.size) Word({ all = true }, Modifier.align(Alignment.CenterHorizontally).testTag("recapAll")) { Text(stringResource(R.string.action_show_more)) }
}

/** What a corner of dark paper covers of a picture, and how far it reaches beyond it, in dp. */
private const val CORNER = 13f
private const val CORNER_OVER = 2.5f

/** Four corners of paper hold what is here on its page. */
private fun Modifier.cornered(): Modifier = drawWithContent {
    drawContent()
    val over = CORNER_OVER.dp.toPx()
    val long = CORNER.dp.toPx()
    corner(-over, -over, long, long)
    corner(size.width + over, -over, -long, long)
    corner(size.width + over, size.height + over, -long, -long)
    corner(-over, size.height + over, long, -long)
}

/** One of them, with its corner at [x], [y] and so far along both edges. The fold in its slanting edge catches the light. */
private fun DrawScope.corner(x: Float, y: Float, across: Float, down: Float) {
    val shape = Path().apply {
        moveTo(x, y)
        lineTo(x + across, y)
        lineTo(x, y + down)
        close()
    }
    drawPath(shape, Color(0xFF4A3527))
    drawLine(Color.White, Offset(x + across, y), Offset(x, y + down), 0.8.dp.toPx(), alpha = 0.35f)
}
