package ch.schmidtbit.shelfmark.ui.stats

import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.stats.DaySummary
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.components.formatDuration
import ch.schmidtbit.shelfmark.ui.coverModelOf
import ch.schmidtbit.shelfmark.ui.paper.Cover
import ch.schmidtbit.shelfmark.ui.paper.Edge
import ch.schmidtbit.shelfmark.ui.paper.Furniture
import ch.schmidtbit.shelfmark.ui.paper.Hand
import ch.schmidtbit.shelfmark.ui.paper.Label
import ch.schmidtbit.shelfmark.ui.paper.Lamp
import ch.schmidtbit.shelfmark.ui.paper.OnFurniture
import ch.schmidtbit.shelfmark.ui.paper.Part
import ch.schmidtbit.shelfmark.ui.paper.Parts
import ch.schmidtbit.shelfmark.ui.paper.PieceDrawing
import ch.schmidtbit.shelfmark.ui.paper.Pieces
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.Typed
import ch.schmidtbit.shelfmark.ui.paper.WallPage
import ch.schmidtbit.shelfmark.ui.paper.WoodText
import ch.schmidtbit.shelfmark.ui.paper.appLanguage
import ch.schmidtbit.shelfmark.ui.paper.byNight
import ch.schmidtbit.shelfmark.ui.paper.circled
import ch.schmidtbit.shelfmark.ui.paper.fitted
import ch.schmidtbit.shelfmark.ui.paper.furnitureScale
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.paper.onLabel
import ch.schmidtbit.shelfmark.ui.paper.piece
import ch.schmidtbit.shelfmark.ui.paper.pressedIn
import ch.schmidtbit.shelfmark.ui.paper.stampDay
import ch.schmidtbit.shelfmark.ui.paper.uprights
import ch.schmidtbit.shelfmark.ui.rememberToday
import ch.schmidtbit.shelfmark.util.Dates
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The case stands this far below the status bar, and so much of the wall is left below it. */
private val CASE_BELOW = 6.dp
private val WALL_BELOW = 40.dp

/** The light of the room is weaker over the case: it has light of its own. */
private const val LAMP_OVER_CASE = 0.6f

/** From the left edge of the furniture to its compartments, in dp. */
private const val ROW_AT = 20f

/** There are three pictures of a row, which take turns. */
private const val ROW_PICTURES = 3

/** A cover in its compartment, and how far to the right a second one looks out behind it, in dp. */
private const val COVER_WIDE = 30f
private const val COVER_HIGH = 44f
private const val SECOND_BESIDE = 6f

/** What stands a little back in the case is seen a little nearer to its middle. */
private const val DEEPER = 0.99f

/**
 * A month as a printer's type case: on days with reading the light is on in their compartment, and the book stands in it. Below it the whole
 * year, a hole for every day. [today] is only given by tests.
 */
@Composable
fun CalendarScreen(onBack: () -> Unit, onOpenBook: (Long) -> Unit, today: LocalDate = rememberToday()) {
    val container = LocalContainer.current
    val diary by remember(container) { container.library.diary() }.collectAsStateWithLifecycle(initialValue = NoDiary)
    val days = diary.days
    val byId = diary.byId
    var monthIndex by rememberSaveable { mutableStateOf(today.year * 12 + today.monthValue - 1) }
    var chosen by rememberSaveable { mutableStateOf<Long?>(null) }
    val month = YearMonth.of(monthIndex / 12, monthIndex % 12 + 1)
    val sum = remember(month, days) { sumOf(month, days) }
    val holes = remember(month.year, days) { holesOf(month.year, days) }
    fun turn(by: Int) {
        monthIndex += by
        chosen = null
    }

    WallPage(stringResource(R.string.calendar_title), back = onBack, lamp = false) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag("calendar")
                    .padding(top = padding.calculateTopPadding() + CASE_BELOW, bottom = padding.calculateBottomPadding() + WALL_BELOW),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Head(month, ::turn)
                weeksOf(month).forEachIndexed { row, week ->
                    Week(row, week, month, days, byId, sum.most, today.toEpochDay(), chosen) { chosen = if (chosen == it) null else it }
                }
                Foot(sum, holes)
            }
            Lamp(Modifier.matchParentSize().alpha(LAMP_OVER_CASE))
            RisingSlip(
                chosen, stamp = { stampDay(it, appLanguage()) }, under = padding.calculateBottomPadding(), high = maxHeight, onDismiss = { chosen = null }, modifier = Modifier.testTag("dayCard"),
            ) { day -> OnDay(days[day], byId, onOpenBook) }
        }
    }
}

// ---- the month on its label ----

@Composable
private fun Head(month: YearMonth, turn: (Int) -> Unit) = Furniture("case_head") {
    val label = part.places.getValue("month")
    Box(Modifier.at("month").padding(horizontal = 27.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.fitted()) {
            Text("${monthName(month.monthValue - 1)} ${month.year}", Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }.testTag("calendarMonth"), color = onLabel(inks().ink), style = Cover(19f, 24f), maxLines = 1, softWrap = false)
        }
    }
    val middle = (label.top + label.bottom) / 2f
    Arrow(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.calendar_previous), "calendarPrev", Modifier.offset((label.left + ARROW_IN - TOUCH / 2).dp, (middle - TOUCH / 2).dp)) { turn(-1) }
    Arrow(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.calendar_next), "calendarNext", Modifier.offset((label.right - ARROW_IN - TOUCH / 2).dp, (middle - TOUCH / 2).dp)) { turn(1) }
    Row(Modifier.at("week").clearAndSetSemantics { }) {
        DayOfWeek.entries.forEach { day ->
            Box(Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.Center) { WoodText(weekdayName(day).uppercase(), Label(11f, 15f, bold = true, spacing = 0.8f)) }
        }
    }
}

/** From the edge of the label to the middle of an arrow, and how large what a finger has to hit is, in dp. */
private const val ARROW_IN = 14f
private const val TOUCH = 48f

@Composable
private fun Arrow(icon: ImageVector, says: String, tag: String, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.size(TOUCH.dp).clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick).testTag(tag), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = says, tint = inks().ink.copy(alpha = 0.75f), modifier = Modifier.size(24.dp))
    }
}

// ---- the days ----

/** A week of the case with the board below it, whose edge carries the numbers of the days. */
@Composable
private fun Week(row: Int, week: List<Int?>, month: YearMonth, days: Map<Long, DaySummary>, books: Map<Long, Book>, most: Int, today: Long, chosen: Long?, onChoose: (Long) -> Unit) {
    val name = "case_row_${row % ROW_PICTURES}"
    val part = Parts.getValue(name)
    OnFurniture(furnitureScale()) {
        val high = with(LocalDensity.current) { part.height.dp.roundToPx() }
        // The circle around the chosen day reaches a little into the row below.
        val inFront = chosen != null && week.any { it != null && month.atDay(it).toEpochDay() == chosen }
        Box(Modifier.zIndex(if (inFront) 1f else 0f).size(360.dp, part.height.dp).uprights(from = row * high)) {
            Box(Modifier.offset(ROW_AT.dp).size(part.width.dp, part.height.dp)) {
                val glows = week.map { number -> number?.let { days[month.atDay(it).toEpochDay()] }?.let { glowOf(it.amount, most) } }
                Compartments(name, part, glows)
                week.forEachIndexed { column, number ->
                    if (number != null) {
                        val day = month.atDay(number).toEpochDay()
                        Day(number, day, part, column, days[day], glows[column] ?: 0f, books, now = day == today, chosen = day == chosen) { onChoose(day) }
                    }
                }
            }
        }
    }
}

/** The wood of a week with the light in its compartments, put together once in a layer of its own: light is added to what lies under it. */
@Composable
private fun BoxScope.Compartments(name: String, part: Part, glows: List<Float?>) {
    val resources = LocalContext.current.resources
    val night = byNight()
    val px = LocalDensity.current.density
    val wood = remember(resources, night, px, name) { PieceDrawing(resources, name, night, Color.Unspecified, px) }
    val light = remember(resources, night, px) { Pieces.get(resources, "case_glow", night, px) }
    val adding = remember { Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) } }
    val place = remember { RectF() }
    Spacer(
        Modifier.matchParentSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawBehind {
            drawIntoCanvas { canvas ->
                wood.draw(canvas.nativeCanvas, size.width, size.height)
                val glow = Parts.getValue("case_glow")
                glows.forEachIndexed { column, strength ->
                    if (strength == null) return@forEachIndexed
                    val left = column * part.width / glows.size
                    place.set(left * px, 0f, (left + glow.width) * px, glow.height * px)
                    adding.alpha = (strength * 255).toInt()
                    canvas.nativeCanvas.drawBitmap(light, null, place, adding)
                }
            }
        },
    )
}

/** A plate for the number of this day: the brass one presses elsewhere, so much smaller that it fits on the board, and shorter in its middle, in dp. */
private const val PLATE = 0.565f
private const val PLATE_WIDE = 34f

/** What is engraved in brass: dark, with the light on its lower edge. */
private val Engraved = Color(0xFF2B1C07)
private val InBrass = Edge(0.7f, Color(255, 232, 170).copy(alpha = 0.6f))

/** The number of a day nobody read on is weaker. */
private const val WITHOUT = 0.9f

/** One day: its compartment and its number, as one thing to tap and one for a screen reader. */
@Composable
private fun BoxScope.Day(number: Int, day: Long, row: Part, column: Int, summary: DaySummary?, glow: Float, books: Map<Long, Book>, now: Boolean, chosen: Boolean, onClick: () -> Unit) {
    val board = row.places.getValue("day$column")
    val floor = row.lines.getValue("floor").first()
    val wide = row.width / 7f
    val left = column * wide
    val standing = remember(summary, books) { summary?.standing(books).orEmpty() }
    val says = listOfNotNull(
        // The brass plate is for the eye.
        if (now) stringResource(R.string.calendar_today) else null,
        LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(Dates.locale())),
        summary?.let { amountOf(it) },
        standing.takeIf { it.isNotEmpty() }?.joinToString(", ") { it.title },
    ).joinToString(", ")
    Box(
        Modifier
            .offset(left.dp)
            .size(wide.dp, row.height.dp)
            .selectable(chosen, interactionSource = null, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = says }
            .testTag("day_$number"),
    ) {
        // The eye is in front of the middle of the case.
        val middle = row.width / 2f
        val at = middle + (left + wide / 2f - middle) * DEEPER - left
        standing.take(2).withIndex().reversed().forEach { (i, book) ->
            SmallCover(
                book.title, book.authors, coverModelOf(LocalContainer.current.covers.dir, book),
                Modifier.offset((at - COVER_WIDE / 2f + i * SECOND_BESIDE).dp, (floor - COVER_HIGH - i).dp).size(COVER_WIDE.dp, COVER_HIGH.dp), light = glow,
            )
        }
        Box(Modifier.offset(0.dp, board.top.dp).size(wide.dp, (board.bottom - board.top).dp).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
            val plate = Parts.getValue("press")
            // Its picture is higher than the board, for the shadow that is on it.
            if (now) Spacer(Modifier.requiredSize(PLATE_WIDE.dp, (plate.height * PLATE).dp).piece("press", scale = PLATE))
            val style = Label(11.5f, 14f, bold = true, spacing = 0f)
            Box(Modifier.circled(chosen, high = 21.dp)) {
                if (now) Text(number.toString(), Modifier.wrapContentHeight(unbounded = true), color = Engraved, style = style.pressedIn(InBrass), maxLines = 1, softWrap = false)
                else WoodText(number.toString(), style, strength = if (summary == null) WITHOUT else 1f)
            }
        }
    }
}

/** How much was read on a day, "43 pages · 1 h 10 min", or that a book was finished where nobody knows more. */
@Composable
private fun amountOf(summary: DaySummary): String = listOfNotNull(
    summary.pages.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.pages_count, it, it) },
    summary.minutes.takeIf { it > 0 }?.let { formatDuration(it) },
).joinToString(" · ").ifBlank { stringResource(R.string.calendar_finished_only) }

/** What stands on the slip of a day: how much was read, and in what. */
@Composable
private fun OnDay(summary: DaySummary?, books: Map<Long, Book>, onOpenBook: (Long) -> Unit) {
    val inks = inks()
    if (summary == null) {
        Text(stringResource(R.string.calendar_nothing), Modifier.padding(vertical = 8.dp), color = inks.soft, style = Print(17f, 22f))
        return
    }
    Text(amountOf(summary), Modifier.padding(bottom = 4.dp), color = inks.ink, style = Typed(14f, 20f, bold = true))
    // Not all of it was read on this day then.
    if (summary.restPages > 0 || summary.restMinutes > 0) Text(stringResource(R.string.calendar_rest), Modifier.padding(bottom = 4.dp).testTag("dayRest"), color = inks.soft, style = Print(14f, 18f))
    val read = summary.standing(books)
    read.forEachIndexed { i, book ->
        SlipBook(book, onOpen = { onOpenBook(book.id) }, last = i == read.lastIndex, remark = if (book.id !in summary.finishedIds) null else ({ Text(stringResource(R.string.calendar_finished), color = inks.red, style = Hand(19f, 22f, weight = 600)) }))
    }
}

// ---- what the month was, and the year ----

/** How brightly the light shines through the holes, from the weakest to the strongest, and the shine around the two strongest. */
private val HoleLight = listOf(Color(0xFF8A5426), Color(0xFFC98237), Color(0xFFFFBF66), Color(0xFFFFF0C4))
private val HoleShine = Color(0xFFFFD98A)

/** The two weakest are hardly another colour than the wood around them. Some of the dark of their hole is left as a rim. */
private val HoleRim = Color(0xFF1C0D05)
private const val RIM = 0.5f

/** A hole of the board as the furniture has them. It has one more column of weeks to give than most years need, but not two. */
private val HoleDark = Color(0xFF17100B)
private const val HOLE_WEEKS = 53

@Composable
private fun Foot(sum: MonthSum, holes: YearHoles) = Furniture("case_foot") {
    val summary = stringResource(R.string.calendar_month_summary, sum.pages, formatDuration(sum.minutes), sum.finished)
    Box(Modifier.at("sum"), contentAlignment = Alignment.Center) {
        Box(Modifier.padding(horizontal = 6.dp).fitted()) { Text(summary, Modifier.testTag("monthSummary"), color = onLabel(inks().ink), style = Typed(12.5f, 16f, bold = true, spacing = -0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
    Box(Modifier.at("title"), contentAlignment = Alignment.CenterStart) { WoodText(stringResource(R.string.calendar_year, holes.year), Cover(12f, 20f, spacing = 0.6f), Modifier.semantics { heading() }) }
    Holes(holes, part)
    Row(Modifier.at("foot"), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        val style = Label(11f, 18f, bold = true, spacing = 0f)
        WoodText(pluralStringResource(R.plurals.reading_days, holes.readingDays, holes.readingDays), style, Modifier.testTag("readingDays"))
        Row(Modifier.clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            WoodText(stringResource(R.string.calendar_less), style)
            Spacer(Modifier.size(32.dp, 5.dp).drawBehind { for (i in 0..3) through(i + 1, Offset((2.5f + 9 * i).dp.toPx(), 2.5.dp.toPx()), 2.5.dp.toPx()) })
            WoodText(stringResource(R.string.calendar_more), style)
        }
    }
}

/** The light of the year that comes through its holes. It is a layer of its own: a page that scrolls moves one picture and not a few hundred lights. */
@Composable
private fun BoxScope.Holes(holes: YearHoles, part: Part) {
    val (left, top, apart, radius) = part.lines.getValue("holes")
    val high = (6 * apart + 2 * SHINE_REACH * radius).dp
    Spacer(
        Modifier.offset(0.dp, (top - SHINE_REACH * radius).dp).fillMaxWidth().height(high).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawBehind {
            holes.strengths.forEachIndexed { day, strength ->
                val at = Offset((left + holes.column(day) * apart).dp.toPx(), (SHINE_REACH * radius + holes.row(day) * apart).dp.toPx())
                // The last day of a leap year that began on a Sunday has no hole in the board yet.
                if (holes.column(day) >= HOLE_WEEKS) drawCircle(HoleDark, radius.dp.toPx(), at)
                if (strength > 0) through(strength, at, radius.dp.toPx())
            }
        },
    )
}

/** The shine around a hole reaches this many times as far as the hole. */
private const val SHINE_REACH = 2.4f

/** Light of this [strength] through a hole at [at]. */
private fun DrawScope.through(strength: Int, at: Offset, radius: Float) {
    if (strength >= 3) {
        val shine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            val colour = HoleShine.copy(alpha = if (strength == 4) 0.62f else 0.30f)
            shader = RadialGradient(at.x, at.y, radius * SHINE_REACH, intArrayOf(colour.toArgb(), colour.toArgb(), colour.copy(alpha = 0f).toArgb()), floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP)
        }
        drawIntoCanvas { it.nativeCanvas.drawCircle(at.x, at.y, radius * SHINE_REACH, shine) }
    }
    drawCircle(HoleLight[strength - 1], radius, at)
    if (strength <= 2) drawCircle(HoleRim, radius, at, alpha = 0.6f, style = Stroke(RIM.dp.toPx()))
}
