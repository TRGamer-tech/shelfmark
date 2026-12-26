package ch.schmidtbit.shelfmark.ui.paper

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// The lines of a printed table: thin brown ones between its rows, thin red ones between its columns.

private val Between = Color(110, 80, 60)
private val Down = Color(170, 60, 50)

/** A thin line along the lower edge of a row, or along its [upper] one. */
fun Modifier.ledgerRow(upper: Boolean = false): Modifier = drawBehind {
    val thin = 1.dp.toPx()
    drawRect(Between, Offset(0f, if (upper) 0f else size.height - thin), Size(size.width, thin), alpha = 0.36f)
}

/** Thin red lines from the upper to the lower edge, [at] so many dp from the left one. */
fun Modifier.ledgerColumns(vararg at: Float): Modifier = drawBehind {
    at.forEach { drawRect(Down, Offset(it.dp.toPx(), 0f), Size(1.dp.toPx(), size.height), alpha = 0.45f) }
}
