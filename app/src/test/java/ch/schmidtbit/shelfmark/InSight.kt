package ch.schmidtbit.shelfmark

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst

private fun SemanticsNode.place(): Rect = Rect(positionInRoot, Size(size.width.toFloat(), size.height.toFloat()))

/**
 * Scrolls everything that holds the node with [tag] until all of it is in sight, as performScrollTo
 * does. That waits for a screen that comes to rest, which a lively shelf behind it never does, so
 * here the clock goes on by hand, with [turn].
 */
internal fun ComposeTestRule.bringInSight(tag: String, turn: () -> Unit) = repeat(4) {
    val node = onAllNodesWithTag(tag).onFirst().fetchSemanticsNode()
    generateSequence(node.parent) { it.parent }.filter { SemanticsActions.ScrollBy in it.config }.forEach { holder ->
        val here = node.place()
        val seen = holder.place()
        val upright = SemanticsProperties.VerticalScrollAxisRange in holder.config
        val by = if (upright) by(here.top, here.bottom, seen.top, seen.bottom) else by(here.left, here.right, seen.left, seen.right)
        if (by != 0f) {
            holder.config[SemanticsActions.ScrollBy].action!!(if (upright) 0f else by, if (upright) by else 0f)
            turn()
        }
    }
}

private fun by(from: Float, to: Float, seenFrom: Float, seenTo: Float): Float = when {
    from < seenFrom -> from - seenFrom
    to > seenTo -> to - seenTo
    else -> 0f
}
