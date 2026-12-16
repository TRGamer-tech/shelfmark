package ch.schmidtbit.shelfmark.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.ui.theme.LocalShelfColors
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

// The festive season on the shelf (see "The festive season" in supabase/README.md): fairy
// lights along the front edge of the boards and a little snow where the dust drifts the rest
// of the year. It is decoration and nothing else: no screen reader hears it, nothing in it
// can be tapped, and it stays off the books and their words. The lights hang from the front
// of a board and the snow falls behind the shelf, never in front of what stands on it: on
// the page behind everything, and in the bookcase in front of its wall but behind its books.

/**
 * The day, when the shelf is festive: in the season, and with the decoration switched on.
 * Null the rest of the year, and for a reader who switched it off.
 */
val LocalFestive = staticCompositionLocalOf<LocalDate?> { null }

/** A few soft, warm colours, as a string of lights has them. */
private val Bulbs = listOf(Color(0xFFFFE7AE), Color(0xFFFFBE69), Color(0xFFF59A8C), Color(0xFFB5D99C))

/** How far apart the wire is fastened to the board, and how deep it sags in between. */
private const val SPAN_DP = 76f
private const val SAG_DP = 5f

/** One bulb every this many dp along the board. */
private const val BULB_STEP_DP = 25.3f

/**
 * A string of lights along the front edge of a board. [top] is where the front of the board
 * begins, in this drawing's space; the wire is fastened just below it and the bulbs hang down
 * into the shadow under the board. They twinkle slowly and each in a time of its own, never
 * faster than twice a second. Without movement they glow and stand still.
 */
@Composable
fun FairyLights(top: Dp, modifier: Modifier = Modifier) {
    val motion = LocalMotion.current
    val time = LocalShelfTime.current
    // A layer of its own, so that a twinkle repaints the lights and not the board behind them.
    Canvas(modifier.testTag("fairyLights").graphicsLayer()) {
        val t = if (motion) time() else 0f
        val span = SPAN_DP.dp.toPx()
        val sag = SAG_DP.dp.toPx()
        val anchor = top.toPx() + 1.5.dp.toPx()
        // The wire hangs between the points it is fastened to, a flat curve each time.
        fun wireAt(x: Float): Float {
            val within = ((x % span) + span) % span / span
            return anchor + sag * 4f * within * (1f - within)
        }
        val wire = Path().apply {
            moveTo(0f, anchor)
            var x = 0f
            while (x < size.width) {
                quadraticTo(x + span / 2f, anchor + 2f * sag, x + span, anchor)
                x += span
            }
        }
        drawPath(wire, Color(0xFF2F3A2A).copy(alpha = 0.75f), style = Stroke(width = 1.2.dp.toPx()))
        val step = BULB_STEP_DP.dp.toPx()
        var i = 0
        var x = step / 2f
        while (x < size.width) {
            val colour = Bulbs[i % Bulbs.size]
            // Each bulb has a slow time of its own, between two and a half and five seconds for a
            // breath, and starts somewhere else in it: they never light up all at once.
            val seed = (i * 0.618034f) % 1f
            val period = 2.5f + 2.5f * ((i * 0.381966f + 0.17f) % 1f)
            val glow = if (motion) 0.62f + 0.38f * sin(2f * PI.toFloat() * (t / period + seed)) else 0.85f
            val y = wireAt(x)
            val socket = 2.dp.toPx()
            val bulbW = 4.4.dp.toPx()
            val bulbH = 6.dp.toPx()
            val bulbTop = y + socket
            val centre = Offset(x, bulbTop + bulbH / 2f)
            drawCircle(
                Brush.radialGradient(listOf(colour.copy(alpha = 0.42f * glow), Color.Transparent), center = centre, radius = 9.dp.toPx()),
                radius = 9.dp.toPx(),
                center = centre,
            )
            drawRect(Color(0xFF2F3A2A).copy(alpha = 0.85f), topLeft = Offset(x - bulbW * 0.3f, y), size = Size(bulbW * 0.6f, socket))
            drawOval(colour.copy(alpha = 0.55f + 0.45f * glow), topLeft = Offset(x - bulbW / 2f, bulbTop), size = Size(bulbW, bulbH))
            // A spark of light where the glass is thinnest.
            drawCircle(Color.White.copy(alpha = 0.55f * glow), radius = 0.9.dp.toPx(), center = Offset(x - bulbW * 0.15f, bulbTop + bulbH * 0.35f))
            i++
            x += step
        }
    }
}

/**
 * A little snow behind the shelf, in place of the dust in the lamplight. As restrained as the
 * dust: a few slow flakes. Without movement there is none.
 */
@Composable
fun Snow(modifier: Modifier = Modifier) {
    if (!LocalMotion.current) return
    val time = LocalShelfTime.current
    // White is lost on a light page: there the flakes are a cool grey that still reads as snow.
    val light = MaterialTheme.colorScheme.background.luminance() > 0.5f
    Canvas(modifier.testTag("snow")) {
        // A whole screen in about half a minute to a minute: slow enough to be calm.
        flakes(FLAKES, seed = 0, time(), light, fall = { 0.018f + it * 0.016f }, sway = 0.03f * size.width)
    }
}

/**
 * The snow in a bay of the bookcase: in front of its painted wall, behind its books. As much
 * of it for the size of the wall as falls on the rest of the page, and as slowly. [seed] keeps
 * the flakes of one bay from falling in step with those of the next.
 */
@Composable
fun WallSnow(seed: Int, modifier: Modifier = Modifier) {
    if (!LocalMotion.current) return
    val time = LocalShelfTime.current
    val light = !LocalShelfColors.current.dark
    Canvas(modifier.testTag("snow")) {
        val area = size.width * size.height / (density * density)
        val count = (area / WALL_AREA_PER_FLAKE_DP).roundToInt().coerceIn(2, 12)
        // The same pace as on the page, in dp a second: about 16 to 31.
        flakes(count, seed, time(), light, fall = { (16f + it * 15f) * density / size.height }, sway = 12f * density)
    }
}

/**
 * Draws [count] flakes at [t] seconds. [fall] gives how much of the height a flake falls in a
 * second, from a number between 0 and 1 that is its own; [sway] how far it drifts to the sides.
 */
private fun DrawScope.flakes(count: Int, seed: Int, t: Float, light: Boolean, fall: (Float) -> Float, sway: Float) {
    val flake = if (light) Color(0xFF8FA3B8) else Color(0xFFF4F7FB)
    val alpha = if (light) 0.5f else 0.65f
    repeat(count) { i ->
        val golden = (i + seed * 0.37f) * 0.618034f
        val x0 = ((golden * 7.13f) % 1f + 1f) % 1f
        val y0 = ((golden * 3.71f) % 1f + 1f) % 1f
        val pace = ((golden * 5.3f) % 1f + 1f) % 1f
        val x = x0 * size.width + sway * sin(t * (0.35f + 0.1f * (i % 3)) + i * 1.7f)
        val y = (((y0 + t * fall(pace)) % 1f) + 1f) % 1f * size.height
        val radius = (1.3f + (i % 4) * 0.4f).dp.toPx()
        drawCircle(flake.copy(alpha = alpha), radius = radius, center = Offset(x, y))
    }
}

private const val FLAKES = 18

/** On the page 18 flakes fall over about 400 by 800 dp: one for every this many square dp. */
private const val WALL_AREA_PER_FLAKE_DP = 17_000f
