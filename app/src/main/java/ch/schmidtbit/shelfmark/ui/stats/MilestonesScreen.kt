package ch.schmidtbit.shelfmark.ui.stats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.repo.Settings
import ch.schmidtbit.shelfmark.data.stats.Milestone
import ch.schmidtbit.shelfmark.data.stats.MilestoneCategory
import ch.schmidtbit.shelfmark.data.stats.MilestoneEvent
import ch.schmidtbit.shelfmark.data.stats.Milestones
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.paper.Cover
import ch.schmidtbit.shelfmark.ui.paper.DeskPage
import ch.schmidtbit.shelfmark.ui.paper.Hand
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.Seal
import ch.schmidtbit.shelfmark.ui.paper.Slip
import ch.schmidtbit.shelfmark.ui.paper.Stamp
import ch.schmidtbit.shelfmark.ui.paper.appLanguage
import ch.schmidtbit.shelfmark.ui.paper.fitted
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.paper.saidAs
import ch.schmidtbit.shelfmark.ui.paper.stampDay
import java.time.LocalDate

private fun MilestoneCategory.labelRes(): Int = when (this) {
    MilestoneCategory.BOOKS -> R.string.milestone_books
    MilestoneCategory.PAGES -> R.string.milestone_pages
    MilestoneCategory.SESSIONS -> R.string.milestone_sessions
    MilestoneCategory.HOURS -> R.string.milestone_hours
    MilestoneCategory.REVIEWS -> R.string.milestone_reviews
    MilestoneCategory.QUOTES -> R.string.milestone_quotes
    MilestoneCategory.STREAK -> R.string.milestone_streak
    MilestoneCategory.LONG_BOOKS -> R.string.milestone_long_books
}

/** The pass lies so far from the edges of the screen and below the status bar, and is no wider than this. */
private val PASS_SIDE = 14.dp
private val PASS_BELOW = 6.dp
private val PASS_WIDEST = 420.dp

/** From the edge of the pass to its frame, and from there to what is printed on it. */
private const val FRAME_IN = 9f
private val PRINT_IN = 24.dp

/** A row of seals reaches a little further out than its name. */
private val SEALS_OUT = 5.dp
private const val SEAL_WIDE = 58f

/** How far the reader has come in each discipline, as a printed pass with seals, and when the big moments happened. [today] is only given by tests. */
@Composable
fun MilestonesScreen(onBack: () -> Unit, onOpenBook: (Long) -> Unit, today: LocalDate = remember { LocalDate.now() }) {
    val container = LocalContainer.current
    val books by container.library.books.collectAsStateWithLifecycle(initialValue = emptyList())
    val sessions by container.library.sessions.collectAsStateWithLifecycle(initialValue = emptyList())
    val quotes by container.library.quotes.collectAsStateWithLifecycle(initialValue = emptyList())
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = Settings())
    val milestones = remember(books, sessions, quotes.size, today) { Milestones.compute(books, sessions, quotes.size, today).associateBy { it.category } }
    val journey = remember(books) { Milestones.timeline(books) }

    DeskPage(stringResource(R.string.milestones_title), back = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag("milestones")
                .padding(start = PASS_SIDE, end = PASS_SIDE, top = padding.calculateTopPadding() + PASS_BELOW, bottom = padding.calculateBottomPadding() + 32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Slip(Modifier.widthIn(max = PASS_WIDEST).fillMaxWidth(), tilt = -0.3f, corner = 3.dp) {
                Column(Modifier.fillMaxWidth().drawBehind { doubleFrame() }.padding(start = PRINT_IN, end = PRINT_IN, top = 25.dp, bottom = 30.dp)) {
                    // In large letters, or with a long name, that stands below the title.
                    FlowRow(Modifier.fillMaxWidth().padding(start = 34.dp), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.Bottom) {
                        Text(stringResource(R.string.milestones_pass), Modifier.padding(end = 12.dp).semantics { heading() }, color = inks().green, style = Cover(27f, 30f))
                        if (settings.profileName.isNotBlank()) {
                            Box(Modifier.fitted()) { Text(settings.profileName, color = inks().hand, style = Hand(25f, 28f, weight = 600), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                    PassRows.forEach { kind -> milestones[kind]?.let { PassRow(it) } }
                }
            }
            if (journey.isNotEmpty()) Journey(journey, onOpenBook)
        }
    }
}

/** The frame that is printed around the pass: a thin line, and inside of it a wider and paler one. */
private fun DrawScope.doubleFrame() {
    val green = Color(24, 92, 76)
    var from = FRAME_IN.dp.toPx()
    for ((wide, alpha) in listOf(1.6f to 0.55f, 3.2f to 0.40f)) {
        val line = wide.dp.toPx()
        drawRect(green, Offset(from + line / 2, from + line / 2), Size(size.width - 2 * from - line, size.height - 2 * from - line), alpha = alpha, style = Stroke(line))
        from += line
    }
}

/** A row of the pass: what is counted, how far the reader is by hand, and five seals, those reached in gold. */
@Composable
private fun PassRow(milestone: Milestone) {
    val inks = inks()
    val name = stringResource(milestone.category.labelRes())
    val next = milestone.next?.let { stringResource(R.string.milestone_next, it) } ?: stringResource(R.string.milestone_all_done)
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).testTag("milestone_${milestone.category.name}")) {
        // What comes next can be seen by the seals. Whoever cannot see them hears it with the number.
        Beside(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { stateDescription = next }, wraps = true, gap = 8.dp) {
            Text(name.uppercase(), Modifier.saidAs(name), color = inks.faint, style = Print(12f, 15f, weight = 600, spacing = 1.9f))
            Text(valueOf(milestone), Modifier.padding(end = 2.dp), color = inks.hand, style = Hand(24f, 21f, weight = 600), maxLines = 1, softWrap = false)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // On a narrow screen the seals are smaller.
            val room = maxWidth + SEALS_OUT * 2
            val scale = (room.value / (SEALS_IN_A_ROW * SEAL_WIDE)).coerceAtMost(1f)
            Spread(room) { milestone.seals().forEach { Seal(it.tier, it.gold, scale = scale) } }
        }
    }
}

/** What is spread over [wide], evenly, and reaches out of its place by the same on both sides. */
@Composable
private fun Spread(wide: Dp, content: @Composable () -> Unit) = Layout(content) { things, constraints ->
    val laid = things.map { it.measure(Constraints()) }
    val out = (wide.roundToPx() - constraints.maxWidth) / 2
    val free = wide.roundToPx() - laid.sumOf { it.width }
    layout(constraints.maxWidth, laid.maxOf { it.height }) {
        var x = -out
        laid.forEachIndexed { i, thing ->
            thing.place(x + free * i / (laid.size - 1), 0)
            x += thing.width
        }
    }
}

/** The number of a row by hand, and for a streak its days, which are written smaller. */
@Composable
private fun valueOf(milestone: Milestone) = if (milestone.category != MilestoneCategory.STREAK) buildAnnotatedString { append(spaced(milestone.value)) } else {
    val words = pluralStringResource(R.plurals.days, milestone.value, milestone.value)
    buildAnnotatedString {
        words.split(milestone.value.toString()).let { parts ->
            withStyle(SpanStyle(fontSize = SMALLER)) { append(parts.first()) }
            append(milestone.value.toString())
            withStyle(SpanStyle(fontSize = SMALLER)) { append(parts.drop(1).joinToString(milestone.value.toString())) }
        }
    }
}

private val SMALLER = 0.8.em

/** The way so far on a second sheet: each moment with its book and the stamped date. */
@Composable
private fun Journey(events: List<MilestoneEvent>, onOpenBook: (Long) -> Unit) {
    val inks = inks()
    Slip(Modifier.widthIn(max = PASS_WIDEST).fillMaxWidth().testTag("journey"), tilt = 0.35f, toRead = true) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 16.dp)) {
            Text(stringResource(R.string.milestones_journey), Modifier.semantics { heading() }, color = inks.green, style = Cover(20f, 26f))
            Spacer(Modifier.height(4.dp))
            events.forEachIndexed { i, event ->
                val book = event.book
                Beside(
                    Modifier
                        .fillMaxWidth()
                        .then(if (book == null) Modifier else Modifier.clickable(role = Role.Button) { onOpenBook(book.id) })
                        .testTag("journey_${event.category}_${event.tier}")
                        .drawBehind { if (i < events.lastIndex) drawRect(inks.rule, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()), alpha = 0.3f) }
                        .heightIn(min = 52.dp)
                        .padding(vertical = 6.dp),
                    wraps = true, below = Alignment.Start,
                ) {
                    Column {
                        Text(stringResource(if (event.category == MilestoneCategory.LONG_BOOKS) R.string.milestone_event_long else R.string.milestone_event_book, event.tier), color = inks.ink, style = Print(16f, 20f, weight = 600))
                        if (book != null) Text(book.title, color = inks.soft, style = Print(14.5f, 18f, italic = true), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Stamp(stampDay(event.day, appLanguage()), size = 12f)
                }
            }
        }
    }
}
