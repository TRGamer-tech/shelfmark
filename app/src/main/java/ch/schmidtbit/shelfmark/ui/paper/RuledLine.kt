package ch.schmidtbit.shelfmark.ui.paper

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * A ruled line that is filled in by choosing and not by writing: it looks like a [RuledField], with a small arrow at its end. As long as nothing is
 * chosen ([filled]) the [text] on it asks for that, in red.
 */
@Composable
fun RuledLine(label: String, text: String, filled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val inks = inks()
    Column(modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp), verticalArrangement = Arrangement.Bottom) {
        Text(label.uppercase(), Modifier.saidAs(label), color = inks.faint, style = Label(), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 29.2.dp).drawBehind {
                val thick = 1.2.dp.toPx()
                drawLine(inks.rule, Offset(0f, size.height - thick / 2f), Offset(size.width, size.height - thick / 2f), thick, alpha = 0.5f)
            },
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text, Modifier.weight(1f), color = if (filled) inks.ink else inks.red,
                style = if (filled) Typed(15f, 22f, spacing = -0.4f) else Print(16f, 22f, weight = 600), maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = inks.soft, modifier = Modifier.size(22.dp))
        }
    }
}
