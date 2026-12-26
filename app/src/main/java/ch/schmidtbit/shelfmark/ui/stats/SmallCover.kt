package ch.schmidtbit.shelfmark.ui.stats

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.ui.components.bookColor
import ch.schmidtbit.shelfmark.ui.components.contentColorOn
import ch.schmidtbit.shelfmark.ui.components.coverShape
import ch.schmidtbit.shelfmark.ui.components.surnameOf
import ch.schmidtbit.shelfmark.ui.paper.Corners
import ch.schmidtbit.shelfmark.ui.paper.Shade
import ch.schmidtbit.shelfmark.ui.paper.Shades
import ch.schmidtbit.shelfmark.ui.paper.ShadowPicture
import ch.schmidtbit.shelfmark.ui.paper.byNight
import coil3.compose.AsyncImage

/** What a cover throws on the floor and the back of its compartment. */
private val CoverShades = Shades(Color(25, 10, 2), Shade(0f, 0.8f, 0.7f, 0.55f), Shade(2f, 1.5f, 2.4f, 0.42f))

/** The measures of a drawn cover, in parts of its width and of its height. */
private const val FRAME_LEFT = 0.11f
private const val FRAME_RIGHT = 0.07f
private const val FRAME_UPDOWN = 0.05f
private const val TITLE_WIDE = 0.78f
private const val MIDDLE = 0.52f
private const val FIRST_LINE = 0.183f
private const val NAME_AT = 0.87f

/** The letters of a title, in parts of the width of its cover: as large as this, smaller by steps where a word is too long for that, down to this. */
private const val LETTERS_MOST = 0.145f
private const val LETTERS_LEAST = 0.095f
private const val LETTERS_STEP = 0.01f
private const val NAME_LETTERS = 0.10f
private const val LINES_MOST = 3

/**
 * The light of a compartment falls on the cover in it from above: so much is added at the upper edge where the light is full, and nothing any
 * more so far down the cover. At night there is no other light, so that the cover itself is darker.
 */
private val LightFromAbove = Color(58, 44, 26)
private const val LIGHT_DOWN = 0.66f
private const val DARK_AT_NIGHT = 0.24f

/**
 * A book as small as a stamp, with its shadow: its picture, or the drawn cover it has everywhere else, with its title and the surname of its
 * author in the smallest print there is. It stands in so much [light], from 0 to 1. A screen reader hears of it from what it stands in.
 */
@Composable
internal fun SmallCover(title: String, authors: String, model: Any?, modifier: Modifier = Modifier, light: Float = 0f) {
    val shape = coverShape(1.5.dp)
    val night = byNight()
    val context = LocalContext.current
    val print = remember(context, title, authors) { SmallPrint(context, title, authors) }
    Box(
        modifier.drawBehind {
            val picture = ShadowPicture.of(CoverShades, Corners(1f), size.width / density, size.height / density, density)
            drawIntoCanvas { picture.draw(it.nativeCanvas, size.width, size.height) }
        },
    ) {
        Box(
            Modifier.fillMaxSize().clip(shape).drawWithContent {
                drawContent()
                // The crease where the cover meets the spine, and the light that comes from the upper left.
                drawRect(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.05f), 0.055f to Color.Black.copy(alpha = 0.34f), 0.10f to Color.Black.copy(alpha = 0f), endX = size.width))
                drawRect(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent), end = Offset(size.width, size.height * 0.7f)))
                if (night) drawRect(Color.Black, alpha = DARK_AT_NIGHT)
                if (light > 0f) drawRect(Brush.verticalGradient(0f to LightFromAbove.copy(alpha = light), LIGHT_DOWN to LightFromAbove.copy(alpha = 0f), endY = size.height), blendMode = BlendMode.Plus)
            },
        ) {
            Spacer(Modifier.fillMaxSize().drawBehind { drawIntoCanvas { print.draw(it.nativeCanvas, size.width, size.height) } })
            if (model != null) AsyncImage(model, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

/** The drawn cover of a book in small: cloth in its colour, a frame, the title in up to three lines, a short rule, and the author at the foot. */
private class SmallPrint(context: Context, title: String, authors: String) {
    private val base = bookColor(title)
    private val ink = contentColorOn(base)
    private val name = surnameOf(authors).orEmpty()
    private val cloth = Paint().apply { color = base.toArgb() }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = ink.copy(alpha = 0.55f).toArgb() }
    private val letters = lettersOf(context, R.font.playfair_bold, Typeface.DEFAULT_BOLD, ink)
    private val small = lettersOf(context, R.font.lato_regular, Typeface.DEFAULT, ink.copy(alpha = 0.9f))
    private val words = title.trim().split(Regex("\\s+"))

    /** The lines of the title and how large they are set, for a cover this wide. */
    private var laid: Triple<Float, List<String>, Float>? = null

    private fun lettersOf(context: Context, font: Int, otherwise: Typeface, colour: Color) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = ResourcesCompat.getFont(context, font) ?: otherwise
        color = colour.toArgb()
        textAlign = Paint.Align.CENTER
    }

    /** The words in lines no wider than [room], in the letters that are set now. */
    private fun lines(room: Float): List<String> {
        val lines = ArrayList<String>()
        words.forEach { word ->
            val longer = lines.lastOrNull()?.let { "$it $word" }
            if (longer != null && letters.measureText(longer) <= room) lines[lines.lastIndex] = longer else lines += word
        }
        return lines
    }

    private fun lay(w: Float): Pair<List<String>, Float> {
        laid?.takeIf { it.first == w }?.let { return it.second to it.third }
        val room = w * TITLE_WIDE
        var size = LETTERS_MOST
        letters.textSize = size * w
        var lines = lines(room)
        while (size > LETTERS_LEAST && (lines.size > LINES_MOST || lines.any { letters.measureText(it) > room })) {
            size = (size - LETTERS_STEP).coerceAtLeast(LETTERS_LEAST)
            letters.textSize = size * w
            lines = lines(room)
        }
        fun cut(text: String): String {
            var end = text.length
            while (end > 1 && letters.measureText(text.take(end).trimEnd() + "\u2026") > room) end--
            return text.take(end).trimEnd() + "\u2026"
        }
        val kept = lines.take(LINES_MOST).mapIndexed { i, text -> if (letters.measureText(text) > room || (i == LINES_MOST - 1 && lines.size > LINES_MOST)) cut(text) else text }
        laid = Triple(w, kept, size * w)
        return kept to size * w
    }

    /** Draws it [w] by [h] pixels. Its letters are too small to be set in anything coarser. */
    fun draw(canvas: Canvas, w: Float, h: Float) {
        canvas.drawRect(0f, 0f, w, h, cloth)
        line.strokeWidth = w * 0.0125f
        canvas.drawRect(w * FRAME_LEFT, h * FRAME_UPDOWN, w * (1 - FRAME_RIGHT), h * (1 - FRAME_UPDOWN), line)
        val (lines, size) = lay(w)
        letters.textSize = size
        val middle = w * MIDDLE
        val step = size * 1.07f
        // The middle of small letters is a little above their line.
        lines.forEachIndexed { i, text -> canvas.drawText(text, middle, h * FIRST_LINE + i * step + size * 0.33f, letters) }
        val below = h * FIRST_LINE + (lines.size - 1) * step + size * 1.25f
        canvas.drawLine(middle - w * 0.09f, below, middle + w * 0.09f, below, line)
        small.textSize = w * NAME_LETTERS
        val room = w * TITLE_WIDE
        if (name.isNotEmpty() && below < h * (NAME_AT - 0.08f)) {
            val wide = small.measureText(name)
            if (wide > room) small.textSize *= room / wide
            canvas.drawText(name, middle, h * NAME_AT + small.textSize * 0.33f, small)
        }
    }
}
