package ch.schmidtbit.shelfmark.ui.paper

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.ui.components.mix
import kotlin.math.roundToInt

// A card with tabs of its own at its upper edge, in place of a sheet with a row of tabs: the view to
// decorate the shelf is one.

/** The open tab is so high and goes so far over the edge of the card, the others stand behind it and are lower. */
private const val OPEN_TAB_HIGH = 42f
private const val TAB_OVER_EDGE = 4f
private const val CLOSED_TAB_HIGH = 34f
private const val TABS_INSET = 10f
private const val TABS_APART = 5f

/** How much darker the paper of a card is that stands behind the open one. */
private const val BEHIND = 0.15f

/**
 * A card in cream with a tab for each of the [names] at its upper edge: the [selected] one is of one piece with the card, the others are cards behind it.
 * It is as large as it is told to be. [tab] is what else a tab wears, its test tag say; the [content] is what the open card has on it.
 */
@Composable
fun TabbedCard(names: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, tab: (Int) -> Modifier = { Modifier }, content: @Composable ColumnScope.() -> Unit) {
    val paper = TabColour.CREAM.of(byNight())
    @Composable
    fun one(i: Int) {
        val open = i == selected
        Box(
            Modifier
                .selectable(open, interactionSource = null, indication = null, role = Role.Tab) { onSelect(i) }
                .then(tab(i))
                .paper(Paper.CARD, Corners(9f, 0f), if (open) paper else mix(paper, Color(60, 30, 8), BEHIND), if (open) Shades.OPEN_TAB else Shades.TAB, light = false)
                .lit(9f, above = if (open) 0.8f else 0.6f, shaded = !open)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.fitted()) { Text(names[i], color = if (open) OnOpenTab else OnTab, style = Cover(if (open) 15f else 14f, 18f, spacing = 0.1f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
    PaperTheme(Paper.CARD) {
        Layout(
            contents = listOf(
                { names.indices.forEach { if (it != selected) one(it) } },
                {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .paper(Paper.CARD, Corners(8f, 0f), paper, Shades.PULLED, light = false)
                            .lit(8f, above = 0.8f, shaded = false)
                            // A tap on the card is not one on the shelf behind it.
                            .pointerInput(Unit) { detectTapGestures { } },
                        content = content,
                    )
                },
                { one(selected) },
            ),
            modifier = modifier.selectableGroup(),
        ) { (behind, card, open), constraints ->
            val w = constraints.maxWidth
            val h = constraints.maxHeight
            val inset = TABS_INSET.dp.roundToPx()
            val apart = TABS_APART.dp.roundToPx()
            val wide = ((w - 2 * inset - apart * (names.size - 1)) / names.size.toFloat()).roundToInt()
            val edge = (OPEN_TAB_HIGH - TAB_OVER_EDGE).dp.roundToPx()
            fun x(i: Int) = inset + i * (wide + apart)
            // They reach a little behind the card, whose edge is rounded.
            val closed = CLOSED_TAB_HIGH.dp.roundToPx()
            val others = behind.map { it.measure(Constraints.fixed(wide, closed)) }
            val sheet = card.map { it.measure(Constraints.fixed(w, (h - edge).coerceAtLeast(0))) }
            val front = open.map { it.measure(Constraints.fixed(wide, OPEN_TAB_HIGH.dp.roundToPx())) }
            layout(w, h) {
                names.indices.filter { it != selected }.zip(others).forEach { (i, it) -> it.place(x(i), edge - closed + 3.dp.roundToPx()) }
                sheet.forEach { it.place(0, edge) }
                front.forEach { it.place(x(selected), 0) }
            }
        }
    }
}
