package ch.schmidtbit.shelfmark.ui.stats

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.ui.components.LeatherGold
import ch.schmidtbit.shelfmark.ui.paper.Cover
import ch.schmidtbit.shelfmark.ui.paper.Drawer
import ch.schmidtbit.shelfmark.ui.paper.Furniture
import ch.schmidtbit.shelfmark.ui.paper.FurnitureScope
import ch.schmidtbit.shelfmark.ui.paper.Label
import ch.schmidtbit.shelfmark.ui.paper.Paper
import ch.schmidtbit.shelfmark.ui.paper.Part
import ch.schmidtbit.shelfmark.ui.paper.Parts
import ch.schmidtbit.shelfmark.ui.paper.PieceDrawing
import ch.schmidtbit.shelfmark.ui.paper.Place
import ch.schmidtbit.shelfmark.ui.paper.Slip
import ch.schmidtbit.shelfmark.ui.paper.Typed
import ch.schmidtbit.shelfmark.ui.paper.WoodText
import ch.schmidtbit.shelfmark.ui.paper.byNight
import ch.schmidtbit.shelfmark.ui.paper.circled
import ch.schmidtbit.shelfmark.ui.paper.fitted
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.paper.onLabel
import ch.schmidtbit.shelfmark.ui.paper.woodRed
import ch.schmidtbit.shelfmark.util.Dates
import java.time.Month
import java.time.format.TextStyle

/** A drawer of the case: what its label says, and what a tap on it does. */
internal class CaseDrawer(val label: String, val tag: String, val onClick: () -> Unit)

/** The uprights of the case begin here, in dp: what lies on its boards throws no shadow on them. */
private const val UPRIGHT_FROM = 340f

/** From the place of a label to the edges of its drawer, in dp. */
private const val DRAWER_BESIDE = 10.5f
private const val DRAWER_ABOVE = 12f
private const val DRAWER_BELOW = 37.5f

private fun frontOf(label: Place) = Place(label.left - DRAWER_BESIDE, label.top - DRAWER_ABOVE, label.right + DRAWER_BESIDE, label.bottom + DRAWER_BELOW)

/** How thick the spine of a lying book is, and where its foot is on its picture, in dp. */
internal fun thickOf(piece: Int): Float = Parts.getValue("lying_$piece").places.getValue("spine").let { it.bottom - it.top }

/** The place of a [month], counted from 0: all the room above its board, and its name on the edge of that. */
private fun placeOf(case: Part, month: Int): Place {
    val names = case.places.getValue("months${month / 6}")
    val wide = (names.right - names.left) / 6f
    val left = names.left + month % 6 * wide
    return Place(left, case.places.getValue(if (month < 6) "year" else "months0").bottom, left + wide, names.bottom)
}

internal fun monthName(month: Int, style: TextStyle = TextStyle.FULL_STANDALONE): String =
    Month.of(month + 1).getDisplayName(style, Dates.locale()).removeSuffix(".").replaceFirstChar(Char::uppercase)

/**
 * The case with the books of a [year]: every book lies on the board of the month it was finished in, and below are the [drawers]. All
 * of a month is one thing to tap and one thing for a screen reader. [now] is the month that is running and [chosen] the one whose books are on a slip,
 * both counted from 0.
 */
@Composable
internal fun YearCase(year: Int, piles: List<MonthPile>, now: Int?, chosen: Int?, onMonth: (Int) -> Unit, drawers: List<CaseDrawer>, modifier: Modifier = Modifier) {
    Furniture("year_case", modifier.testTag("yearCase")) {
        val books = stringResource(R.string.stats_books_per_month)
        Box(Modifier.at("year").semantics { heading(); contentDescription = "$books, $year" }, contentAlignment = Alignment.Center) {
            WoodText(year.toString(), Cover(12f, 13f, spacing = 3f), Modifier.clearAndSetSemantics { })
        }
        Piles(piles)
        piles.forEachIndexed { month, pile -> MonthOf(month, pile, month == now, month == chosen) { onMonth(month) } }
        drawers.forEachIndexed { i, drawer ->
            val label = part.places.getValue("label$i")
            val front = frontOf(label)
            Drawer("year_case", front, drawer.onClick, Modifier.testTag(drawer.tag)) {
                Box(Modifier.padding(start = DRAWER_BESIDE.dp, end = DRAWER_BESIDE.dp, top = DRAWER_ABOVE.dp).fillMaxWidth().height((label.bottom - label.top).dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.fitted()) { Text(drawer.label, color = onLabel(inks().ink), style = Typed(11.5f, 14f, bold = true, spacing = -0.45f), maxLines = 1, softWrap = false) }
                }
            }
        }
    }
}

/** The room of a month with its name on the board. Nothing lies there in one without a book, so there is nothing to tap. */
@Composable
private fun FurnitureScope.MonthOf(month: Int, pile: MonthPile, now: Boolean, chosen: Boolean, onClick: () -> Unit) {
    val place = placeOf(part, month)
    val names = part.places.getValue("months${month / 6}")
    val deck = part.lines.getValue("deck")[month / 6] - place.top
    // That it is the one that is running is red for the eye.
    val running = if (now) ", " + stringResource(R.string.calendar_this_month) else ""
    val says = monthName(month) + running + ": " + pluralStringResource(R.plurals.book_count, pile.books.size, pile.books.size)
    Box(
        Modifier
            .at(place)
            .testTag("month_${month + 1}")
            .then(if (pile.books.isEmpty()) Modifier else Modifier.selectable(chosen, interactionSource = null, indication = null, role = Role.Button, onClick = onClick))
            .semantics { contentDescription = says },
    ) {
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height((names.bottom - names.top).dp).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
            Box(Modifier.circled(chosen, high = 21.dp)) { WoodText(monthName(month, TextStyle.SHORT_STANDALONE).uppercase(), Label(10.5f, 15f, bold = true, spacing = 0.9f), colour = if (now) woodRed() else inks().onWood) }
        }
        if (pile.more > 0) More(pile, deck, Modifier.align(Alignment.TopCenter))
    }
}

/** How far to the right of the middle of a pile its tag looks out, and how far below the top of the pile, in dp. */
private const val TAG_BESIDE = 16f
private const val TAG_BELOW = 3f

/** The tag that looks out of a pile of which not every book is drawn: so many [MonthPile.more] there are. [deck] is where the pile stands. */
@Composable
private fun More(pile: MonthPile, deck: Float, modifier: Modifier) {
    Slip(modifier.offset(TAG_BESIDE.dp, (deck - pile.high + TAG_BELOW).dp).clearAndSetSemantics { }, kind = Paper.CARD, tilt = 5f, corner = 2.dp) {
        Text("+${pile.more}", Modifier.padding(horizontal = 4.dp, vertical = 1.dp), color = inks().ink, style = Typed(10.5f, 13f, bold = true, spacing = -0.4f), maxLines = 1, softWrap = false)
    }
}

/** Everything that lies in the case. What it is drawn with is put together once: a page that scrolls only moves it. */
@Composable
private fun FurnitureScope.Piles(piles: List<MonthPile>) {
    val context = LocalContext.current
    val night = byNight()
    val px = LocalDensity.current.density
    val drawing = remember(context, night, px, part, piles) { PilesDrawing(context, part, piles, night, px) }
    Spacer(Modifier.matchParentSize().drawBehind { drawIntoCanvas { drawing.draw(it.nativeCanvas) } })
}

/** Gold on the back of a book, by day: foil that catches some light here and there. It is darker at night, as everything on the boards is. */
private val TitleGold = listOf(Color(0xFFC9A468), Color(0xFFE6CC96), Color(0xFFD2AE72), Color(0xFFE8D09E), Color(0xFFC6A063))
private const val NIGHT_ON_TITLES = 0.84f

/** The edge of letters that are pressed in: so dark, and so much higher than the letters, in dp. */
private const val PRESSED_DARK = 0.55f
private const val PRESSED_UP = 0.45f

/**
 * The middle of its capitals is so far down the spine of a book, which is round and seen from above, and so much higher still, in dp: what one
 * sees of a spine ends a little above its foot. Capitals are so high in parts of the size of the letters.
 */
private const val TITLE_AT = 0.565f
private const val TITLE_UP = 0.7f
private const val CAPITALS = 0.708f

/** The line a book throws on the one below it: so high, in dp, and so dark where they touch. */
private const val TOUCH_HIGH = 1.2f
private const val TOUCH_DARK = 0.3f

/** The [piles] of a year on the boards of their case, ready to be drawn, [px] pixels to one of its dp. */
private class PilesDrawing(context: Context, case: Part, piles: List<MonthPile>, private val night: Boolean, private val px: Float) {
    private val resources = context.resources
    private val face = ResourcesCompat.getFont(context, R.font.playfair_bold) ?: Typeface.DEFAULT_BOLD
    private val measuring = Paint().apply { typeface = face; textSize = 100f }

    private val shadow = Parts.getValue("lying_shadow")
    private val shade = PieceDrawing(resources, "lying_shadow", night, Color.Unspecified, px)
    private val golds = HashMap<Int, PieceDrawing>()

    /** The title of a book, with the middle of its capitals at 0, 0: paint for its pressed edge, where it has one, and for itself. */
    private inner class Words(private val laid: LyingTitle, ink: Color) {
        private val gold = ink == LeatherGold
        private val wide = measuring.measureText(laid.text) * laid.size / 100f * px
        private val paint = letters().apply {
            if (gold) shader = LinearGradient(-wide / 2f, 0f, wide / 2f, 0f, TitleGold.map { it.asSeen().toArgb() }.toIntArray(), null, Shader.TileMode.CLAMP) else color = ink.asSeen().toArgb()
        }
        private val edge = if (gold) letters().apply { color = Color.Black.copy(alpha = PRESSED_DARK).toArgb() } else null
        private val base = CAPITALS / 2f * laid.size * px

        private fun letters() = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = face; textSize = laid.size * px }

        fun draw(canvas: Canvas, x: Float, y: Float) {
            val saved = canvas.save()
            canvas.translate(x, y)
            canvas.scale(1f, laid.stretch)
            edge?.let { canvas.drawText(laid.text, -wide / 2f, base - PRESSED_UP * px / laid.stretch, it) }
            canvas.drawText(laid.text, -wide / 2f, base, paint)
            canvas.restoreToCount(saved)
        }
    }

    /** One book: its picture in its colour, the gold on it and its title, how far to the right it is and where its foot is, in dp. */
    private inner class Drawn(lying: LyingBook, middle: Float, deck: Float) {
        private val part = Parts.getValue("lying_${lying.piece}")
        private val spine = part.places.getValue("spine")

        /** How much of its height it keeps in its pile. */
        private val flat = lying.high / (spine.bottom - spine.top)
        private val book = PieceDrawing(resources, "lying_${lying.piece}", night, lying.look.colour, px)
        private val gold = golds.getOrPut(lying.piece) { PieceDrawing(resources, "lying_gold_${lying.piece}", night, Color.Unspecified, px) }
        private val left = middle - part.width / 2f + lying.aside
        private val words = Words(lyingTitle(lying.book.title.trim(), lying.high, spine.right - spine.left) { text, size -> measuring.measureText(text) * size / 100f }, lying.look.ink)

        val foot = deck - lying.foot
        val from = left + spine.left
        val to = left + spine.right

        fun draw(canvas: Canvas) {
            val saved = canvas.save()
            canvas.translate(left * px, (foot - spine.bottom * flat) * px)
            book.draw(canvas, part.width * px, part.height * flat * px)
            gold.draw(canvas, part.width * px, part.height * flat * px)
            words.draw(canvas, (spine.left + spine.right) / 2f * px, (spine.top + (spine.bottom - spine.top) * TITLE_AT - TITLE_UP) * flat * px)
            canvas.restoreToCount(saved)
        }
    }

    private class DrawnPile(val middle: Float, val deck: Float, val books: List<Drawn>)

    private val lie = piles.mapIndexedNotNull { month, pile ->
        if (pile.lying.isEmpty()) return@mapIndexedNotNull null
        val place = placeOf(case, month)
        val middle = (place.left + place.right) / 2f
        val deck = case.lines.getValue("deck")[month / 6]
        DrawnPile(middle, deck, pile.lying.map { Drawn(it, middle, deck) })
    }

    private val touch = Paint().apply {
        shader = LinearGradient(0f, 0f, 0f, TOUCH_HIGH * px, Color.Black.copy(alpha = TOUCH_DARK).toArgb(), Color.Black.copy(alpha = 0f).toArgb(), Shader.TileMode.CLAMP)
    }

    /** A colour the way it looks in the light that falls into the case. */
    private fun Color.asSeen() = if (night) Color(red * NIGHT_ON_TITLES, green * NIGHT_ON_TITLES, blue * NIGHT_ON_TITLES, alpha) else this

    fun draw(canvas: Canvas) {
        // What all of them throw on the boards and on each other comes first, and ends at the upright.
        val all = canvas.save()
        canvas.clipRect(0f, 0f, UPRIGHT_FROM * px, lie.maxOfOrNull { it.deck + shadow.height }?.times(px) ?: 0f)
        lie.forEach { pile ->
            val one = canvas.save()
            canvas.translate((pile.middle - Parts.getValue("lying_0").width / 2f) * px, (pile.deck - shadow.lines.getValue("foot").first()) * px)
            shade.draw(canvas, shadow.width * px, shadow.height * px)
            canvas.restoreToCount(one)
        }
        canvas.restoreToCount(all)
        lie.forEach { pile ->
            pile.books.forEachIndexed { i, book ->
                book.draw(canvas)
                val below = pile.books.getOrNull(i - 1) ?: return@forEachIndexed
                val one = canvas.save()
                canvas.translate(0f, book.foot * px)
                canvas.drawRect(maxOf(book.from, below.from) * px, 0f, minOf(book.to, below.to) * px, TOUCH_HIGH * px, touch)
                canvas.restoreToCount(one)
            }
        }
    }
}
