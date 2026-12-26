package ch.schmidtbit.shelfmark.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import ch.schmidtbit.shelfmark.ui.theme.Serif
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlin.math.absoluteValue

/** Cloth and leather tones for books that have no cover picture. */
internal val BookColors = listOf(
    Color(0xFF1F4D46), Color(0xFF7B2D26), Color(0xFF2F3E5C), Color(0xFF8A6529),
    Color(0xFF4A3B52), Color(0xFF3F5D3A), Color(0xFFA6522F), Color(0xFF22475E),
    Color(0xFF6B4226), Color(0xFF5C2A44), Color(0xFF39524F), Color(0xFF8C7A3B),
)

/** Stable colour for a book, derived from its title so it never changes between launches. */
fun bookColor(seed: String): Color = BookColors[(seed.hashCode().absoluteValue) % BookColors.size]

fun contentColorOn(background: Color): Color =
    if (background.luminance() > 0.45f) Color(0xFF211D17) else Color(0xFFF8F1E1)

/**
 * A book's front. Shows the cover picture when there is one and it loads, otherwise
 * a drawn cloth cover with title and author, so every book looks like a book.
 */
@Composable
fun BookCover(
    title: String,
    authors: String,
    model: Any?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 4.dp,
    elevation: Dp = 3.dp,
    /** For covers the size of a thumbnail: a drawn cover then shows one letter instead of small print. */
    tiny: Boolean = false,
    /** Drawn as a book that is away (see Away.kt). What a screen reader hears of it is the caller's to say. */
    away: Boolean = false,
    /** Width to height of a cover. Null where the caller gives the cover its size. */
    ratio: Float? = 2f / 3f,
    /** In front of the painted wall: the page's colour, laid under the dashes of a cover that is away (see Away.kt). */
    backing: Color = Color.Unspecified,
    /** How bright the room is that the bookcase stands in (see [roomLight]). */
    room: Float = 1f,
    /** A ribbon hangs over its upper corner, or the mark of a chosen book is there: the title of a drawn cover begins below it. */
    ribbon: Boolean = false,
) {
    val shape = coverShape(cornerRadius)
    Box(
        modifier
            .awayLook(away, shape, backing)
            .then(if (ratio != null) Modifier.aspectRatio(ratio) else Modifier)
            .then(if (elevation > 0.dp) Modifier.shadow(elevation, shape) else Modifier)
            .clip(shape),
    ) {
        GeneratedCover(title, authors, Modifier.fillMaxSize(), tiny, ribbon)
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // The crease where the cover meets the spine.
        Box(
            Modifier
                .fillMaxHeight()
                .width(7.dp)
                .background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.22f), Color.Transparent))),
        )
        if (room < 1f) Box(Modifier.fillMaxSize().background(Night.copy(alpha = 1f - room)))
    }
}

/** The outline of a cover: nearly square at the spine, rounder at the fore-edge. */
fun coverShape(cornerRadius: Dp = 4.dp): Shape = RoundedCornerShape(topStart = 2.dp, bottomStart = 2.dp, topEnd = cornerRadius, bottomEnd = cornerRadius)

@Composable
fun GeneratedCover(title: String, authors: String, modifier: Modifier = Modifier, tiny: Boolean = false, ribbon: Boolean = false) {
    val base = remember(title) { bookColor(title) }
    val ink = remember(base) { contentColorOn(base) }
    if (tiny) {
        Box(modifier.background(Brush.verticalGradient(listOf(base, lerpDark(base, 0.22f)))), contentAlignment = Alignment.Center) {
            Text(title.trim().take(1).uppercase(), color = ink.copy(alpha = 0.9f), fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
        return
    }
    Box(
        modifier.background(Brush.verticalGradient(listOf(base, lerpDark(base, 0.22f)))),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(start = 9.dp, top = 6.dp, end = 6.dp, bottom = 6.dp)
                .border(1.dp, ink.copy(alpha = 0.35f), RoundedCornerShape(2.dp)),
        )
        Column(
            Modifier
                .fillMaxSize()
                .padding(start = 14.dp, top = if (ribbon) 26.dp else 12.dp, end = 10.dp, bottom = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = title,
                color = ink,
                fontFamily = Serif,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                lineHeight = 14.sp,
                textAlign = TextAlign.Center,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Box(Modifier.width(18.dp).height(1.dp).background(ink.copy(alpha = 0.5f)))
            Spacer(Modifier.weight(1f))
            if (authors.isNotBlank()) {
                Text(
                    text = authors,
                    color = ink.copy(alpha = 0.85f),
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

internal fun lerpDark(color: Color, amount: Float): Color = Color(
    red = color.red * (1 - amount),
    green = color.green * (1 - amount),
    blue = color.blue * (1 - amount),
    alpha = color.alpha,
)

internal fun lerpLight(color: Color, amount: Float): Color = Color(
    red = color.red + (1 - color.red) * amount,
    green = color.green + (1 - color.green) * amount,
    blue = color.blue + (1 - color.blue) * amount,
    alpha = color.alpha,
)
