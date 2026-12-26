package ch.schmidtbit.shelfmark.ui.stats

import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Two things beside each other, at both ends of the line and each in the middle of its height. In large letters, or where the first one is long, the
 * second stands below it instead, at the end of its line or where [below] says. A first one that [wraps] may go on in more lines before that:
 * it only needs room for its longest word.
 */
@Composable
internal fun Beside(modifier: Modifier = Modifier, wraps: Boolean = false, below: Alignment.Horizontal = Alignment.End, gap: Dp = 10.dp, content: @Composable () -> Unit) =
    Layout(content, modifier) { (first, second), constraints ->
        val wide = constraints.maxWidth
        val right = second.measure(Constraints(maxWidth = wide))
        val room = wide - right.width - if (right.width > 0) gap.roundToPx() else 0
        val needs = if (wraps) first.minIntrinsicWidth(Constraints.Infinity) else first.maxIntrinsicWidth(Constraints.Infinity)
        val under = needs > room
        val left = first.measure(Constraints(maxWidth = if (under) wide else room))
        val high = maxOf(constraints.minHeight, if (under) left.height + right.height else maxOf(left.height, right.height))
        layout(wide, high) {
            if (under) {
                left.place(0, 0)
                right.place(below.align(right.width, wide, layoutDirection), left.height)
            } else {
                left.place(0, (high - left.height) / 2)
                right.place(wide - right.width, (high - right.height) / 2)
            }
        }
    }
