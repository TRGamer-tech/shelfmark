package ch.schmidtbit.shelfmark.ui.paper

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A card that stays at the upper end of a page while the papers go away under it: the one with the search line. [padding] is what the page gave its content, and the
 * [papers] get how much of the page is covered above and below them.
 */
@Composable
fun BoxScope.CardOver(padding: PaddingValues, modifier: Modifier = Modifier, card: @Composable ColumnScope.() -> Unit, papers: @Composable BoxScope.(above: Dp, below: Dp) -> Unit) {
    // Until it has been measured it is as high as a line and what stands under it.
    var high by rememberSaveable { mutableIntStateOf(0) }
    val above = if (high > 0) with(LocalDensity.current) { high.toDp() } else padding.calculateTopPadding() + 100.dp
    papers(above, padding.calculateBottomPadding())
    Box(modifier.align(Alignment.TopCenter).onSizeChanged { high = it.height }.padding(start = 14.dp, top = padding.calculateTopPadding() + 10.dp, end = 14.dp)) {
        // The ribbon hangs over its corner: what is written on it begins beside that.
        Slip(Modifier.widthIn(max = 520.dp).fillMaxWidth(), padding = PaddingValues(start = 48.dp, top = 12.dp, end = 16.dp)) { Column(Modifier.fillMaxWidth(), content = card) }
    }
}

/** A small icon to press at the end of a line that is written on. */
@Composable
fun FieldIcon(icon: ImageVector, says: String, onClick: () -> Unit) {
    // As high as the line it stands on, and reaching out over it for the finger.
    Box(Modifier.size(40.dp, 29.dp).clickable(role = Role.Button, onClickLabel = null, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = says, tint = inks().cardHead, modifier = Modifier.size(22.dp))
    }
}
