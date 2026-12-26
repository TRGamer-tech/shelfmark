package ch.schmidtbit.shelfmark.ui.paper

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Small signs that are printed right on a paper and do something: a heart, a pencil, three dots.

/** A finger needs this much room, whatever is drawn there. */
private val FINGER = 48.dp

/** What is here is [drawn] large and takes no more room than that, but a finger has 48 around it. To be put before what makes it tappable. */
fun Modifier.forAFinger(drawn: Dp): Modifier = layout { measurable, _ ->
    val room = maxOf(FINGER, drawn).roundToPx()
    val small = drawn.roundToPx()
    val placeable = measurable.measure(Constraints.fixed(room, room))
    layout(small, small) { placeable.place((small - room) / 2, (small - room) / 2) }
}

/**
 * A sign on paper to tap, in place of IconButton: it is as large as its [icon] is [drawn], so that signs can stand as close to each other and to the
 * text as print does. [says] is its name for a screen reader.
 */
@Composable
fun PrintedSign(icon: ImageVector, says: String, onClick: () -> Unit, modifier: Modifier = Modifier, drawn: Dp = 22.dp, tint: Color = inks().soft, enabled: Boolean = true) {
    Box(
        modifier.forAFinger(drawn).clickable(interactionSource = null, indication = null, enabled = enabled, role = Role.Button, onClick = onClick).alpha(if (enabled) 1f else 0.45f),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = says, tint = tint, modifier = Modifier.size(drawn)) }
}

/** Three dots with a menu behind them: [entries] get told how to close it. */
@Composable
fun PrintedDots(
    icon: ImageVector,
    says: String,
    modifier: Modifier = Modifier,
    drawn: Dp = 22.dp,
    tint: Color = inks().soft,
    tag: String = "",
    entries: @Composable (close: () -> Unit) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        PrintedSign(icon, says, { open = true }, if (tag.isEmpty()) Modifier else Modifier.testTag(tag), drawn, tint)
        PaperMenu(expanded = open, onDismissRequest = { open = false }) { entries { open = false } }
    }
}
