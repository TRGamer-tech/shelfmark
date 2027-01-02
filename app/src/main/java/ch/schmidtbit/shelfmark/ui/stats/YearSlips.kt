package ch.schmidtbit.shelfmark.ui.stats

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.GoalRepeat
import ch.schmidtbit.shelfmark.data.stats.GoalProgress
import ch.schmidtbit.shelfmark.data.stats.LibraryStats
import ch.schmidtbit.shelfmark.ui.components.scaledToDp
import ch.schmidtbit.shelfmark.ui.formatRating
import ch.schmidtbit.shelfmark.ui.paper.Hand
import ch.schmidtbit.shelfmark.ui.paper.LARGEST_TYPE
import ch.schmidtbit.shelfmark.ui.paper.PageBar
import ch.schmidtbit.shelfmark.ui.paper.Paper
import ch.schmidtbit.shelfmark.ui.paper.Pencil
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.Slip
import ch.schmidtbit.shelfmark.ui.paper.SmallHeading
import ch.schmidtbit.shelfmark.ui.paper.Tacked
import ch.schmidtbit.shelfmark.ui.paper.Tally
import ch.schmidtbit.shelfmark.ui.paper.Typed
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.fitted
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.paper.tiltOf
import kotlin.math.ceil
import kotlin.math.roundToInt

// The slips that are pinned to the door below the books of the year (tools/render/reference/PAGES.md,
// "Statistics"): the ledger first, then who and what was read most, the columns somebody drew in pencil on
// squared paper, and the library, typed as on a card of the catalogue.

/** The ledger is this wide, the other slips a little less. */
private val LEDGER_WIDE = 308.dp
private val SLIP_WIDE = 300.dp

/** From one ruled line of the ledger to the next, for print of this size. */
private const val LINE = 24f
private const val PRINT = 15.5f

/** In a ledger the words begin to the right of its red margin. */
private val LEDGER_LEFT = 30.dp
private val LEDGER_RIGHT = 16.dp

/** Above its title and below it. */
private val LEDGER_TOP = 14.dp
private val BELOW_TITLE = 10.dp
private const val TITLE = 26f
private const val TITLE_LINE = 22f
private const val YEARS = 10.5f
private const val YEARS_LINE = 14f

/** A row stands with its letters so far down on its line. */
private const val ROW_BASE = 18f

/** How many pixels a line takes that is so [high] with letters of this [size]. Android makes small letters larger by more than large ones, and lines by as much as what is written on them. */
private fun Density.lineOf(size: Float, high: Float): Float = size.sp.toPx() * high / size

/** What a line of the ledger says, for this year and for the last one: the first with its unit. */
@Composable
private fun written(line: LedgerLine, amount: Int, unit: Boolean): String = when (line) {
    LedgerLine.TIME -> hoursOf(amount).let { (hours, left) ->
        when {
            left == null -> stringResource(R.string.duration_h, hours)
            hours == 0 -> stringResource(R.string.duration_min, left)
            else -> stringResource(R.string.duration_h_min, hours, left)
        }
    }
    LedgerLine.STREAK, LedgerLine.RECORD -> if (unit) pluralStringResource(R.plurals.days, amount, amount) else spaced(amount)
    else -> spaced(amount)
}

private fun LedgerLine.labelRes(): Int = when (this) {
    LedgerLine.BOOKS -> R.string.stats_books_finished
    LedgerLine.PAGES -> R.string.stats_pages
    LedgerLine.TIME -> R.string.stats_time
    LedgerLine.STREAK -> R.string.stats_streak
    LedgerLine.RECORD -> R.string.stats_streak_best
    LedgerLine.SESSIONS -> R.string.stats_sessions
}

/** The ledger of the year on ruled paper: this year and last year beside each other, and the [goals] below, at most three of them. */
@Composable
internal fun LedgerSlip(stats: LibraryStats, entries: List<LedgerEntry>, goals: List<GoalProgress>, onGoals: () -> Unit) {
    val inks = inks()
    val density = LocalDensity.current
    // Every line is as high as the next one, down to the pixel: the words stay on them however long the ledger gets.
    val line = with(density) { ceil(lineOf(PRINT, LINE) - 0.01f).toInt() }
    val first = with(density) { LEDGER_TOP.roundToPx() + BELOW_TITLE.roundToPx() + lineOf(TITLE, TITLE_LINE) + lineOf(YEARS, YEARS_LINE) + lineOf(PRINT, ROW_BASE) }
    Slip(Modifier.width(LEDGER_WIDE).testTag("ledger"), tilt = -0.5f, tack = Tacked.CORNERS) {
        Column(
            Modifier
                .fillMaxWidth()
                .drawBehind {
                    val hair = 1.dp.toPx()
                    var y = first % line
                    while (y < size.height) {
                        drawRect(inks.rule, Offset(0f, y), Size(size.width, hair), alpha = 0.30f)
                        y += line
                    }
                    for (x in floatArrayOf(22f, 24.5f)) drawRect(MarginRed, Offset(x.dp.toPx(), 0f), Size(hair, size.height), alpha = 0.45f)
                }
                .padding(start = LEDGER_LEFT, end = LEDGER_RIGHT, top = LEDGER_TOP, bottom = 16.dp),
        ) {
            Box(Modifier.fitted()) { Text(stringResource(R.string.stats_ledger, stats.thisYear.year), Modifier.semantics { heading() }, color = inks.hand, style = Hand(TITLE, TITLE_LINE, weight = 600), maxLines = 1, softWrap = false) }
            Spacer(Modifier.height(BELOW_TITLE))
            Table(stats, entries, line)
            Goals(goals, line, onGoals)
        }
    }
}

private val MarginRed = Color(196, 72, 60)

/** So much is left between two columns of numbers at the least, and so wide they are when there is room for it. */
private val COLUMN_GAP = 12.dp
private val NOW_WIDE = 74.dp
private val BEFORE_WIDE = 66.dp

/**
 * The lines of the ledger. In large letters there is no room for words and numbers beside each other: then the numbers stand on the line below. To a
 * screen reader a line is one thing, with both years.
 */
@Composable
private fun Table(stats: LibraryStats, entries: List<LedgerEntry>, line: Int) {
    val inks = inks()
    val now = stats.thisYear.year
    val before = stats.lastYear.year
    val beforeToo = entries.any { it.before != null }
    Layout(
        contents = listOf(
            {
                entries.forEach { entry ->
                    val label = stringResource(entry.line.labelRes())
                    val running = if (entry.line == LedgerLine.STREAK) " (${stringResource(R.string.stats_streak_current)})" else ""
                    val last = entry.before?.let { ", " + "$before: ${written(entry.line, it, unit = true)}" }.orEmpty()
                    val says = "$label$running: ${written(entry.line, entry.now, unit = true)}$last"
                    Text(label, Modifier.semantics { contentDescription = says }.testTag("ledger_${entry.line.name}"), color = inks.ink, style = Print(PRINT, LINE), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            { entries.forEach { Text(written(it.line, it.now, unit = true), Modifier.clearAndSetSemantics { }, color = inks.hand, style = Hand(21f, LINE, weight = 600), maxLines = 1, softWrap = false) } },
            { entries.forEach { entry -> Text(entry.before?.let { written(entry.line, it, unit = false) }.orEmpty(), Modifier.clearAndSetSemantics { }, color = inks.handOld, style = Hand(21f, LINE, weight = 500), maxLines = 1, softWrap = false) } },
            { listOf(now, before).forEach { Text(it.toString(), Modifier.clearAndSetSemantics { }, color = inks.faint, style = Print(YEARS, YEARS_LINE, spacing = 1f), maxLines = 1, softWrap = false) } },
        ),
    ) { (labels, nows, befores, years), constraints ->
        val wide = constraints.maxWidth
        val free = Constraints()
        val yearsLaid = years.map { it.measure(free) }
        val nowLaid = nows.map { it.measure(free) }
        val beforeLaid = befores.map { it.measure(free) }
        val gap = COLUMN_GAP.roundToPx()
        val widestNow = maxOf(nowLaid.maxOf { it.width }, yearsLaid[0].width) + gap
        val widestBefore = if (beforeToo) maxOf(beforeLaid.maxOf { it.width }, yearsLaid[1].width) + gap else 0
        val widestLabel = labels.maxOf { it.maxIntrinsicWidth(line) }
        val airy = maxOf(widestNow, NOW_WIDE.roundToPx()) to if (beforeToo) maxOf(widestBefore, BEFORE_WIDE.roundToPx()) else 0
        val (nowWide, beforeWide) = if (widestLabel + airy.first + airy.second <= wide) airy else widestNow to widestBefore
        val under = widestLabel + nowWide + beforeWide > wide
        val labelLaid = labels.map { it.measure(Constraints(maxWidth = wide)) }
        val head = lineOf(YEARS, YEARS_LINE).roundToInt()
        val high = if (under) 2 * line else line
        layout(wide, head + entries.size * high) {
            fun put(x: Int, foot: Int, laid: Placeable) = laid.place(x - laid.width, foot - laid.height)
            put(wide - beforeWide, head, yearsLaid[0])
            if (beforeToo) put(wide, head, yearsLaid[1])
            entries.indices.forEach { i ->
                val foot = head + i * high + line
                labelLaid[i].place(0, foot - labelLaid[i].height)
                val numbers = if (under) foot + line else foot
                put(wide - beforeWide, numbers, nowLaid[i])
                if (beforeToo) put(wide, numbers, beforeLaid[i])
            }
        }
    }
}

/** What a goal is called in the ledger of a year: by its name, or "Goal: 24 books", and how often it begins again where that is not every year. */
@Composable
internal fun goalLine(progress: GoalProgress): String {
    val goal = progress.goal
    if (goal.name.isNotBlank()) return goal.name
    val amount = "${spaced(goal.target)} ${goal.kind.unit(goal.target)}"
    return stringResource(R.string.goal_line, if (goal.repeat == GoalRepeat.YEARLY) amount else amount + ", " + stringResource(goal.repeat.labelRes()))
}

/** A goal with its marks stands in this much room, a little more than two lines are high. */
private const val GOAL_HIGH = 48f

@Composable
private fun Goals(goals: List<GoalProgress>, line: Int, onGoals: () -> Unit) {
    val inks = inks()
    val high = with(LocalDensity.current) { line.toDp() }
    if (goals.isEmpty()) {
        Box(Modifier.fillMaxWidth().heightIn(min = high * 2), contentAlignment = Alignment.CenterStart) { Text(stringResource(R.string.goals_none), color = inks.soft, style = Print(PRINT, LINE)) }
    }
    val shown = goals.take(GOALS_SHOWN)
    shown.forEachIndexed { i, progress ->
        val done = stringResource(R.string.goal_done_of, progress.done, progress.goal.target, progress.goal.kind.unit(progress.goal.target))
        val name = goalLine(progress)
        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }.testTag("ledgerGoal")) {
            Beside(Modifier.heightIn(min = GOAL_HIGH.dp).padding(top = 5.dp)) {
                Text(name, Modifier.semantics { contentDescription = "$name, $done" }, color = inks.ink, style = Print(PRINT, LINE), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Box(Modifier.clearAndSetSemantics { }) {
                    if (progress.marks == GoalMarks.STROKES) Tally(progress.done, id = progress.goal.id.toString().hashCode())
                    else Text(spaced(progress.done), color = inks.hand, style = Hand(21f, LINE, weight = 600), maxLines = 1)
                }
            }
            if (progress.marks == GoalMarks.BAR) PageBar(progress.fraction, Modifier.clearAndSetSemantics { }.padding(top = 2.dp, end = 2.dp, bottom = 8.dp))
            // The last of them shares its line with the way to all goals.
            if (i < shown.lastIndex) Said(progress, Modifier.height(if (said(progress) == null) 0.dp else high))
        }
    }
    Beside {
        Box { shown.lastOrNull()?.let { Said(it) } }
        // As large for a finger as every word is, though it stands on one line.
        Box(Modifier.height(high), contentAlignment = Alignment.CenterEnd) { Word(onGoals, Modifier.wrapContentHeight(unbounded = true).testTag("openGoals")) { Text(stringResource(R.string.goals_manage), maxLines = 1, softWrap = false) } }
    }
}

/** As many goals as the page of the statistics has always shown. */
private const val GOALS_SHOWN = 3

/** What there is to say about a goal: that it was reached, or that it is close. */
@Composable
private fun said(progress: GoalProgress): String? = when {
    progress.reached -> stringResource(R.string.goal_reached)
    else -> progress.toGo?.let { pluralStringResource(R.plurals.goal_to_go, it, it) }
}

@Composable
private fun Said(progress: GoalProgress, modifier: Modifier = Modifier) {
    val words = said(progress) ?: return
    Box(modifier.fitted()) { Text(words, color = inks().red, style = Hand(20f, LINE, weight = 600), maxLines = 1, softWrap = false) }
}

// ---- who and what was read most ----

/** A slip with a title by hand and something counted on every line. */
@Composable
internal fun CountSlip(title: String, tag: String, content: @Composable ColumnScope.() -> Unit) {
    Slip(Modifier.width(SLIP_WIDE).testTag(tag), kind = Paper.CARD, corner = 2.dp, tilt = if (tag == "authors") 0.6f else tiltOf(tag), tack = Tacked.MIDDLE) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 18.dp, top = 12.dp, bottom = 18.dp)) {
            HandTitle(title)
            content()
        }
    }
}

@Composable
private fun HandTitle(title: String) = Box(Modifier.fitted()) { Text(title, Modifier.semantics { heading() }, color = inks().hand, style = Hand(24f, 26f, weight = 600), maxLines = 1, softWrap = false) }

/** So many of one kind, in strokes on a ruled line. */
@Composable
internal fun CountLine(name: String, count: Int, id: String = name, label: @Composable () -> Unit = { Text(name, color = inks().ink, style = Print(PRINT, LINE), maxLines = 1, overflow = TextOverflow.Ellipsis) }) {
    val inks = inks()
    Row(
        Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { }
            .drawBehind { drawRect(inks.rule, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()), alpha = 0.3f) }
            .heightIn(min = 28.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f).padding(end = 10.dp)) { label() }
        Tally(count, id = id.hashCode())
    }
}

// ---- columns on squared paper ----

/** A square of the paper, in dp. A chart is six of them high. */
private const val SQUARE = 11f
private const val CHART_HIGH = 6 * SQUARE

/** The chart stands this far from the edge of its slip, on the squares. */
private const val CHART_SIDE = 2 * SQUARE

/**
 * So much in each month or on each weekday, as columns somebody drew in pencil on squared paper. Each stands [squares] of it from the next, with its
 * [short] name below. A screen reader hears the [names] with their numbers.
 */
@Composable
internal fun ChartSlip(title: String, tag: String, values: List<Int>, short: List<String>, names: List<String>, squares: Int) {
    val inks = inks()
    val most = values.maxOrNull() ?: 0
    val wide = (2 * CHART_SIDE + values.size * squares * SQUARE).dp
    val apart = squares * SQUARE
    val drawn = remember(tag, values, squares) {
        val column = if (squares <= 2) 1.4f * SQUARE else 2f * SQUARE
        val hatching = hatched(tag, values.mapIndexed { i, value -> ChartColumn(i * apart + (apart - column) / 2, column, if (most > 0) CHART_HIGH * value / most else 0f) }, CHART_HIGH)
        listOf(hatching.outline, hatching.strokes).map { lines ->
            Path().apply {
                lines.forEach {
                    moveTo(it.x0, it.y0)
                    lineTo(it.x1, it.y1)
                }
            }
        }
    }
    val says = values.mapIndexed { i, value -> "${names[i]} ${spaced(value)}" }.joinToString(", ")
    Slip(Modifier.width(wide).testTag(tag), tilt = tiltOf(tag), tack = Tacked.MIDDLE) {
        Column(
            Modifier
                .fillMaxWidth()
                .drawBehind {
                    val square = SQUARE.dp.toPx()
                    val hair = 0.8.dp.toPx()
                    var x = square
                    while (x < size.width) { drawRect(inks.rule, Offset(x - hair / 2, 0f), Size(hair, size.height), alpha = 0.20f); x += square }
                    var y = square
                    while (y < size.height) { drawRect(inks.rule, Offset(0f, y - hair / 2), Size(size.width, hair), alpha = 0.20f); y += square }
                }
                .padding(start = CHART_SIDE.dp, end = CHART_SIDE.dp, top = 12.dp, bottom = 14.dp),
        ) {
            HandTitle(title)
            Text(stringResource(R.string.stats_chart_max, most), Modifier.align(Alignment.End).padding(bottom = 8.dp), color = inks.lead, style = Pencil(19f, 20f), maxLines = 1)
            Spacer(
                Modifier.fillMaxWidth().height(CHART_HIGH.dp).semantics { contentDescription = "$title: $says" }.drawBehind {
                    scaledToDp {
                        val (outline, strokes) = drawn
                        drawPath(strokes, inks.lead, alpha = 0.62f, style = Stroke(0.9f, cap = StrokeCap.Round))
                        drawPath(outline, inks.lead, alpha = 0.9f, style = Stroke(1.2f, cap = StrokeCap.Round))
                        drawLine(inks.lead, Offset(-3f, CHART_HIGH + 0.4f), Offset(values.size * apart + 4f, CHART_HIGH - 0.5f), 1.3f, cap = StrokeCap.Round, alpha = 0.9f)
                    }
                },
            )
            // There is no more room below a column than it is wide.
            val here = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(here.density, here.fontScale.coerceAtMost(LARGEST_TYPE))) {
                Row(Modifier.fillMaxWidth().padding(top = 3.dp).clearAndSetSemantics { }) {
                    short.forEach { name -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Text(name, color = inks.soft, style = Print(13f, 16f), maxLines = 1, softWrap = false) } }
                }
            }
        }
    }
}

// ---- the library ----

/** What the library has, typed on a card: every number at the end of its line, with dots leading to it. */
@Composable
internal fun LibrarySlip(stats: LibraryStats) {
    fun average(value: Float) = if (value > 0f) formatRating(Math.round(value * 10) / 10f) else "-"
    Slip(Modifier.width(SLIP_WIDE).testTag("library"), tilt = tiltOf("library"), tack = Tacked.MIDDLE) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 18.dp)) {
            SmallHeading(stringResource(R.string.stats_library), Modifier.padding(bottom = 8.dp))
            TypedLine(stringResource(R.string.stats_total), stats.totalBooks.toString())
            // Every list a book can be on, so that they add up to all of them.
            TypedLine(stringResource(R.string.status_reading), stats.reading.toString())
            TypedLine(stringResource(R.string.status_read), stats.read.toString())
            TypedLine(stringResource(R.string.status_unread), stats.unread.toString())
            TypedLine(stringResource(R.string.status_wishlist), stats.wishlist.toString())
            TypedLine(stringResource(R.string.status_abandoned), stats.abandoned.toString())
            TypedLine(stringResource(R.string.stats_average_rating), average(stats.averageRating))
            TypedLine(stringResource(R.string.stats_average_spice), average(stats.averageSpice))
        }
    }
}

/** A line of a typed card: the [value] is never cut, and a [label] that is too long for the rest of the line goes on below. */
@Composable
internal fun TypedLine(label: String, value: String, modifier: Modifier = Modifier) {
    val inks = inks()
    val style = Typed(13.5f, 20f, spacing = -0.35f)
    Layout(
        {
            Text(label, color = inks.ink, style = style)
            Text(value, color = inks.ink, style = Typed(13.5f, 20f, bold = true, spacing = -0.35f), maxLines = 1, softWrap = false)
            Text(DOTS, Modifier.clearAndSetSemantics { }, color = inks.faint, style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
        },
        modifier.fillMaxWidth().semantics(mergeDescendants = true) { },
    ) { (name, number, dots), constraints ->
        val gap = 6.dp.roundToPx()
        val right = number.measure(Constraints())
        val left = name.measure(Constraints(maxWidth = (constraints.maxWidth - right.width - gap).coerceAtLeast(0)))
        val between = dots.measure(Constraints.fixedWidth((constraints.maxWidth - left.width - right.width - 2 * gap).coerceAtLeast(0)))
        layout(constraints.maxWidth, left.height) {
            val base = left[LastBaseline]
            left.place(0, 0)
            between.place(left.width + gap, base - between[FirstBaseline])
            right.place(constraints.maxWidth - right.width, base - right[FirstBaseline])
        }
    }
}

private val DOTS = ".".repeat(60)
