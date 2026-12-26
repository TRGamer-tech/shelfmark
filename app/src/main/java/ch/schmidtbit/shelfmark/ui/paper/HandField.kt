package ch.schmidtbit.shelfmark.ui.paper

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

/** The reader's own words, on lines of 27. */
internal val HandLines: TextStyle = Hand(21f, 27f, weight = 500)

/** Rules what is here with a fine blue line under every line of [style]. With [pencilled] the last one is in red pencil: somebody is writing there. */
@Composable
fun Modifier.ruled(style: TextStyle, pencilled: Boolean = false): Modifier {
    val inks = inks()
    // A line of text is rounded up to whole pixels, and its rule goes with it.
    val high = ceil(with(LocalDensity.current) { style.fontSize.toPx() } * style.lineHeight.value)
    return drawBehind {
        val thin = 1.dp.toPx()
        var y = high
        while (y <= size.height + 1f) {
            drawRect(inks.rule, Offset(0f, y - thin), Size(size.width, thin), alpha = 0.28f)
            y += high
        }
        if (pencilled) drawRect(inks.pencil, Offset(0f, size.height - 1.6.dp.toPx()), Size(size.width, 1.6.dp.toPx()))
    }
}

/**
 * Lines in a book or on a slip that the reader writes on by hand, with nothing else around them: a review, a note. Where nothing is written yet the
 * [hint] stands on the first line, and it is what a screen reader calls it. The other parameters are those of [RuledField].
 */
@Composable
fun HandField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    minLines: Int = 1,
    style: TextStyle = HandLines,
    colour: Color = inks().hand,
    keyboardOptions: KeyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
) {
    val touch = remember { MutableInteractionSource() }
    val writing by touch.collectIsFocusedAsState()
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) { text = AnnotatedString(hint) },
        textStyle = style.copy(color = colour),
        keyboardOptions = keyboardOptions,
        minLines = minLines,
        interactionSource = touch,
        cursorBrush = SolidColor(inks().red),
    ) { written ->
        Box(Modifier.fillMaxWidth().ruled(style, writing)) {
            if (value.isEmpty()) Text(hint, Modifier.clearAndSetSemantics { }, color = inks().soft.copy(alpha = 0.75f), style = style, maxLines = minLines.coerceAtLeast(1), overflow = TextOverflow.Ellipsis)
            written()
        }
    }
}
