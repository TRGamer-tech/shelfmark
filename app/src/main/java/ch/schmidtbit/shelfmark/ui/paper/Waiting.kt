package ch.schmidtbit.shelfmark.ui.paper

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.ui.components.LocalMotion
import ch.schmidtbit.shelfmark.ui.components.mix
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** How long one page takes to turn. */
private const val TURN_MS = 1100

/** The book is drawn in this measure, whatever size it has. */
private const val BOOK_WIDE = 44f
private const val BOOK_HIGH = 30f

/**
 * A small open book whose pages turn while something takes its time, in place of CircularProgressIndicator. It is [wide] so much.
 * Without gentle movement it only lies there open.
 */
@Composable
fun TurningPages(modifier: Modifier = Modifier, wide: Dp = BOOK_WIDE.dp) {
    val cover = binding()
    val paper = Paper.BOOK.colour(night = false)
    val ink = inks().ink
    val turn = if (LocalMotion.current) rememberInfiniteTransition(label = "pages").animateFloat(0f, 1f, infiniteRepeatable(tween(TURN_MS, easing = FastOutSlowInEasing)), label = "turn") else null
    Spacer(
        modifier.semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate }.size(wide, wide * (BOOK_HIGH / BOOK_WIDE)).drawBehind {
            scale(size.width / BOOK_WIDE, Offset.Zero) {
                drawRoundRect(cover, Offset(0.5f, 6f), Size(43f, 22f), CornerRadius(1.6f))
                page(-1f, 0f, paper, ink)
                page(1f, 0f, paper, ink)
                val angle = (turn?.value ?: return@scale) * PI.toFloat()
                page(cos(angle), sin(angle), mix(paper, ink, 0.10f * sin(angle)), ink)
            }
        },
    )
}

/** A page that reaches to the right (1), to the left (-1) or anywhere between, and is [lifted] so much. */
private fun DrawScope.page(across: Float, lifted: Float, paper: Color, ink: Color) {
    val x = 22f + 19.5f * across
    val y = 4.5f - 3.5f * lifted
    val page = Path().apply {
        moveTo(22f, 6.4f)
        quadraticTo(22f + 9f * across, 2.6f - 3f * lifted, x, y)
        lineTo(x, y + 19.6f)
        quadraticTo(22f + 9f * across, 22.2f - 3f * lifted, 22f, 26f)
        close()
    }
    drawPath(page, paper)
    drawPath(page, ink, alpha = 0.55f, style = Stroke(0.7f))
}
