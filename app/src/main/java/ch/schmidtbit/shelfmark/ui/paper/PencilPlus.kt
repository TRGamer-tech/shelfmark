package ch.schmidtbit.shelfmark.ui.paper

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A circle and a plus drawn by hand, in a box of 34, and the tick that stands in their place once it is done, in a box of 19. */
private const val BOX = 34f
private const val TICK_BOX = 19f
private val Around: Path = PathParser().parsePathString("M8 8C13 2 25 2 29 10c4 9-1 19-11 20C8 31 2 24 4 15c1-5 5-9 11-10").toPath()
private val Plus: Path = PathParser().parsePathString("M17 10.5V24M10.3 17.3h13.6").toPath()
private val Done: Path = PathParser().parsePathString("M3.5 9.5c1.5 1.8 2.6 3.2 3.6 5C9 9.5 12 5 17.5 1.5").toPath()

/** A plus in a circle, in red pencil: here goes something new. Once it is there a tick stands in its place ([done]). It is only drawn, what a tap does is up to what it lies on. */
@Composable
fun PencilPlus(modifier: Modifier = Modifier, size: Dp = 34.dp, done: Boolean = false) {
    val pencil = inks().pencil
    Spacer(
        modifier.size(size).drawBehind {
            // The strokes stay as thick as a pencil draws them, however large the drawing is.
            val box = if (done) TICK_BOX else BOX
            val k = this.size.width / box
            fun stroke(wide: Float) = Stroke(wide.dp.toPx() / k, cap = StrokeCap.Round, join = StrokeJoin.Round)
            scale(k, k, Offset.Zero) {
                if (done) drawPath(Done, pencil, style = stroke(2f))
                else {
                    drawPath(Around, pencil, style = stroke(1.8f))
                    drawPath(Plus, pencil, style = stroke(2.2f))
                }
            }
        },
    )
}

/** The dotted line beside it, along the lower edge of what is written there. What is written by hand begins a little before it. */
fun Modifier.dotted(): Modifier = drawBehind {
    val dot = 1.dp.toPx()
    val y = size.height + 1.5.dp.toPx()
    drawLine(Color(80, 60, 40), Offset(1.2f * dot, y), Offset(size.width + 1.2f * dot, y), dot, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dot, dot)), alpha = 0.6f)
}
