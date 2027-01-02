package ch.schmidtbit.shelfmark.ui.friends

import android.graphics.Path
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.ui.paper.CountFlag
import ch.schmidtbit.shelfmark.ui.paper.Hand
import ch.schmidtbit.shelfmark.ui.paper.Label
import ch.schmidtbit.shelfmark.ui.paper.Paper
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.Shade
import ch.schmidtbit.shelfmark.ui.paper.Shades
import ch.schmidtbit.shelfmark.ui.paper.Slip
import ch.schmidtbit.shelfmark.ui.paper.Stamp
import ch.schmidtbit.shelfmark.ui.paper.appLanguage
import ch.schmidtbit.shelfmark.ui.paper.byNight
import ch.schmidtbit.shelfmark.ui.paper.fitted
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.paper.ledgerColumns
import ch.schmidtbit.shelfmark.ui.paper.saidAs
import ch.schmidtbit.shelfmark.ui.paper.shapedPaper
import ch.schmidtbit.shelfmark.ui.paper.stampDay

// The way to the loans: a pocket of brown card, as it is glued into the books of a library, and the due-date
// slip that looks out of it (tools/render/reference/PAGES.md, "Friends"). What stands on the slip is worked out in DueSlip.kt.

// Measures in dp, as in the picture.

/** The heading of the slip, what the columns are called below its first line, and from line to line. What is filled in stands on the lines. */
private const val HEAD = 34f
private const val COLUMNS = 10f
private const val LINE = 33f

/** What looks out of the pocket below the last entry, and how much of the slip is inside of it. The stamp goes that far up from the pocket. */
private const val BELOW = 26f
private const val INSIDE = 40f
private const val STAMP_UP = 16f

/** The slip begins so far from the sides of the pocket, its words so far from its own edge, and its columns are so wide, but for the first. */
private val SLIP_SIDE = 20.dp
private const val WORDS_FROM = 16f
private const val WITH_WIDE = 66f
private const val DUE_WIDE = 113f

/** On a narrow phone the titles need more than what those leave them, and the names get only what they need. */
private const val TITLES_NEED = 90f
private const val WITH_LEAST = 36f

private const val POCKET_HIGH = 88f
private const val NOTCH = 25f
private const val BACK_HIGH = 32f
private val InThePocket = Color(60, 30, 5)

private val PocketShade = Shades(Color(42, 21, 5), Shade(0f, -1.2f, 1.3f, 0.42f), Shade(0f, 3f, 5f, 0.34f), Shade(2f, 9f, 11f, 0.25f))

/** Print on brown card: darker at night, when the card is. */
private val PrintDay = Color(0xFF5B3C17)
private val PrintNight = Color(0xFF3F280E)

/** The pocket with the loans: all of it opens them. [byHand] is whether books are lent or borrowed without a loan between friends: they are not on the slip, but then it is not true that there is nothing. */
@Composable
internal fun LoanPocket(slip: DueSlip, byHand: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val resources = LocalResources.current
    val inside = hereAndAway(slip).ifEmpty { if (byHand) "" else stringResource(R.string.slip_none) }
    // What a screen reader hears of the slip are the sentences the loans themselves have.
    val said = slip.lines.map { line ->
        val what = stringResource(if (line.mine) R.string.loan_line_borrower else R.string.loan_line_lender, line.loan.title, loanPeer(resources, line.loan))
        // What I gave back has a date on its loan still, and none on the slip.
        val due = if (line.due == null && line.loan.dueOn != null) null else loanDue(resources, line.loan, today = if (line.late) (line.due ?: 0) + 1 else (line.due ?: 1) - 1)
        listOfNotNull(what, due?.text).joinToString(": ")
    }
    val late = slip.lines.any { it.late }
    val shown = HEAD + COLUMNS + LINE * slip.lines.size + BELOW
    // It is a printed form: with large letters all of it grows, but only so far that everything still has its place on it.
    val here = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(here.density * here.fontScale.coerceIn(1f, 1.15f), fontScale = 1f)) {
        Box(modifier.fillMaxWidth().testTag("allLoans").clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onOpen)) {
            if (slip.lines.isNotEmpty()) PaperOut(slip, late, shown + INSIDE, Modifier.padding(horizontal = SLIP_SIDE).clearAndSetSemantics { text = AnnotatedString(said.joinToString(". ")) })
            Pocket(inside, empty = slip.lines.isEmpty(), Modifier.padding(top = if (slip.lines.isEmpty()) 0.dp else shown.dp))
            if (slip.waiting > 0) {
                val waiting = stringResource(R.string.loans_waiting)
                CountFlag(slip.waiting, Modifier.align(Alignment.TopEnd).offset(x = if (slip.lines.isEmpty()) (-6).dp else (-14).dp, y = (-6).dp).testTag("loansWaiting").clearAndSetSemantics { text = AnnotatedString("$waiting: ${slip.waiting}") })
            }
        }
    }
}

/** How many books of others are here, and how many of the reader's own are out. Nothing where there is neither. */
@Composable
internal fun hereAndAway(slip: DueSlip): String = listOfNotNull(
    if (slip.here > 0) pluralStringResource(R.plurals.slip_here, slip.here, slip.here) else null,
    if (slip.away > 0) pluralStringResource(R.plurals.slip_away, slip.away, slip.away) else null,
).joinToString(", ")

/** Whom a book is with is written by hand. */
private val WithStyle = Hand(19f, 24f)

/** The slip itself, [high] dp high: a form with a line for every book. What is filled in stands on the lines, between two rules in red. */
@Composable
private fun PaperOut(slip: DueSlip, late: Boolean, high: Float, modifier: Modifier) {
    val inks = inks()
    val language = appLanguage()
    val resources = LocalResources.current
    val names = slip.lines.map { line -> if (line.mine) stringResource(R.string.slip_me) else loanPeer(resources, line.loan) }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    Slip(modifier.fillMaxWidth().height(high.dp), tilt = 0.7f) {
        Column(
            Modifier.fillMaxWidth().drawBehind {
                // Its lines go on into the pocket.
                var y = HEAD.dp.toPx()
                while (y < high.dp.toPx()) {
                    drawRect(Color(110, 80, 60), Offset(0f, y), Size(size.width, 1.dp.toPx()), alpha = 0.36f)
                    y += LINE.dp.toPx()
                }
            },
        ) {
            Text(
                stringResource(R.string.slip_title).uppercase(), Modifier.fillMaxWidth().height(HEAD.dp).padding(top = 13.dp),
                color = inks.ink, style = Print(13f, 16f, weight = 600, spacing = 2.6f), textAlign = TextAlign.Center, maxLines = 1,
            )
            BoxWithConstraints(Modifier.fillMaxWidth().height((high - HEAD).dp)) {
                val withWide = if (maxWidth.value - DUE_WIDE - WITH_WIDE >= TITLES_NEED) WITH_WIDE else {
                    remember(names, density) { with(density) { names.maxOf { measurer.measure(it, WithStyle, maxLines = 1).size.width }.toDp().value } + 11f }.coerceIn(WITH_LEAST, WITH_WIDE)
                }
                val with = maxWidth.value - DUE_WIDE - withWide
                val due = maxWidth.value - DUE_WIDE
                Column(Modifier.fillMaxWidth().height((high - HEAD).dp).ledgerColumns(with, due)) {
                    Row(Modifier.height(COLUMNS.dp)) {
                        val label: @Composable (Int, Modifier) -> Unit = { text, place -> Text(stringResource(text).uppercase(), place.wrapContentHeight(unbounded = true), color = inks.faint, style = Label(spacing = 0.9f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        label(R.string.quote_book, Modifier.width(with.dp).padding(start = WORDS_FROM.dp, end = 4.dp))
                        label(R.string.slip_with, Modifier.width(withWide.dp).padding(start = 5.dp, end = 4.dp))
                        label(R.string.loan_due_date, Modifier.width(DUE_WIDE.dp).padding(start = 5.dp))
                    }
                    slip.lines.forEachIndexed { i, line ->
                        Row(Modifier.height(LINE.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(line.loan.title, Modifier.width(with.dp).padding(start = WORDS_FROM.dp, end = 5.dp), color = inks.ink, style = Print(15f, 20f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Box(Modifier.width(withWide.dp).padding(start = 5.dp, end = 4.dp)) {
                                Text(names[i], Modifier.fitted(), color = inks.hand, style = WithStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Box(Modifier.width(DUE_WIDE.dp).padding(start = 5.dp)) {
                                if (line.due != null) Stamp(stampDay(line.due, language), colour = if (line.late) inks.stampRed else inks.stamp, size = 12.5f)
                                // No date was agreed on: a dash with the pen.
                                else Spacer(Modifier.padding(start = 18.dp).size(22.dp, 4.dp).graphicsLayer { rotationZ = -3f }.drawBehind { drawRoundRect(inks.hand, size = Size(size.width, 1.8.dp.toPx()), cornerRadius = CornerRadius(1.dp.toPx())) })
                            }
                        }
                    }
                }
            }
        }
        // Below the last line there is room for it, so that it covers nothing.
        if (late) Stamp(
            stringResource(R.string.slip_overdue), Modifier.offset(x = 14.dp, y = (high - INSIDE - STAMP_UP).dp), colour = inks.stampRed, size = 14.5f, tilt = -7f, boxed = true,
        )
    }
}

/** The pocket: brown card, folded and glued, with a piece cut out of its upper edge so that one can take the slip. [inside] says what it holds. */
@Composable
private fun Pocket(inside: String, empty: Boolean, modifier: Modifier) {
    val print = if (byNight()) PrintNight else PrintDay
    val card = Paper.MANILA.colour(byNight())
    val dp = LocalDensity.current.density
    Column(
        modifier
            .fillMaxWidth()
            .heightIn(min = POCKET_HIGH.dp)
            .graphicsLayer { rotationZ = -0.3f }
            // Without a slip one sees its back through the notch, in the shade.
            .then(if (empty) Modifier.drawBehind { drawRect(Brush.verticalGradient(listOf(lerp(card, InThePocket, 0.16f), lerp(card, InThePocket, 0.42f)), 0f, BACK_HIGH.dp.toPx()), Offset(size.width * 0.05f, 1.dp.toPx()), Size(size.width * 0.9f, BACK_HIGH.dp.toPx())) } else Modifier)
            .shapedPaper(
                Paper.MANILA, PocketShade,
                sheen = { high -> Brush.verticalGradient(listOf(Color(255, 245, 215).copy(alpha = 0.40f), Color(255, 240, 200).copy(alpha = 0f)), endY = high * 0.3f) },
            ) { w, h ->
                val notch = NOTCH * dp
                Path().apply {
                    moveTo(0f, 0f)
                    lineTo(0.07f * w, 0f)
                    lineTo(0.17f * w, notch)
                    lineTo(0.83f * w, notch)
                    lineTo(0.93f * w, 0f)
                    lineTo(w, 0f)
                    lineTo(w, h)
                    lineTo(0f, h)
                    close()
                }
            }
            .padding(top = 41.dp, start = 12.dp, end = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val title = stringResource(R.string.loans_title)
        Text(title.uppercase(), Modifier.saidAs(title), color = print, style = Print(15f, 18f, weight = 600, spacing = 2.2f), maxLines = 1)
        if (inside.isNotEmpty()) Text(inside, Modifier.fitted(), color = print, style = Label(11f, 14f, spacing = 0f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
