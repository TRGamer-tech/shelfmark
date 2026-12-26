package ch.schmidtbit.shelfmark.ui.paper

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp

// Little flags: the sticky ones that mark a passage, and the red ones that say how much waits somewhere.

/** A sticky flag is this wide and this high. The first part of it is the clear film that sticks. */
const val FLAG_WIDE = 44f
const val FLAG_HIGH = 15f
private const val FILM = 0.28f

private val FlagShade = Shades(Color(40, 20, 5), Shade(0f, 1f, 0.75f, 0.35f))

/** A sticky flag in the [colour] that goes with a highlighter, a little askew, at the right edge of a page. It is only there to be seen. */
@Composable
fun StickyFlag(colour: Color, modifier: Modifier = Modifier) {
    Spacer(
        modifier.size(FLAG_WIDE.dp, FLAG_HIGH.dp).drawWithCache {
            val shadow = ShadowPicture.of(FlagShade, Corners(1f), FLAG_WIDE, FLAG_HIGH, density)
            val paper = Brush.horizontalGradient(0f to Color.White.copy(alpha = 0.16f), FILM to Color.White.copy(alpha = 0.16f), FILM + 0.02f to colour, 1f to colour)
            onDrawBehind {
                rotate(0.8f) {
                    drawIntoCanvas {
                        // Through the film one sees the page, not the shadow of the flag.
                        val canvas = it.nativeCanvas
                        val saved = canvas.save()
                        canvas.clipOutRect(0f, 0f, size.width, size.height)
                        shadow.draw(canvas, size.width, size.height)
                        canvas.restoreToCount(saved)
                    }
                    drawRect(paper)
                    drawRect(Color.White, Offset.Zero, Size(size.width, 0.7.dp.toPx()), alpha = 0.5f)
                }
            }
        },
    )
}

private val CountShade = Shades(Color(20, 8, 2), Shade(0.5f, 1f, 1f, 0.45f))

/** How many things wait here, on a small red flag of paper, 16 high. Nothing where nothing does. */
@Composable
fun CountFlag(count: Int, modifier: Modifier = Modifier) {
    if (count <= 0) return
    OnFurniture(1f) {
        Box(
            modifier
                .graphicsLayer { rotationZ = 4f }
                .defaultMinSize(minWidth = 16.dp)
                .height(16.dp)
                .paper(Paper.CARD, Corners(1.5f), inks().stampRed, CountShade, light = false)
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center,
        ) { Text(count.toString(), color = Color.White, style = Label(10.5f, 13f, bold = true, spacing = 0f), maxLines = 1) }
    }
}
