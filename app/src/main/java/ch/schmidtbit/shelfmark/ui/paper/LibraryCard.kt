package ch.schmidtbit.shelfmark.ui.paper

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.R

/** The band along the upper edge of a library card is so high. */
private val BAND = 31.dp

/** Its green, from its upper to its lower edge, and how much of it the paper takes. It is printed: the fibres show through. */
private val BandGreen = lerp(Color.White, Color(20, 72, 60), 0.93f) to lerp(Color.White, Color(20, 66, 56), 0.90f)

/** What is left free in the band is the paper itself. */
private val BandPrint = Color(0xFFF4EAD2)

/**
 * A library card: a green band across cream card stock, and whatever is filled in below it. The reader's own card on the friends page is one, and so is
 * the form for whoever has none yet: signing in there, and at the first start.
 */
@Composable
fun LibraryCard(modifier: Modifier = Modifier, tilt: Float = 0f, content: @Composable ColumnScope.() -> Unit) {
    val paper = Paper.CARD.colour(byNight())
    val print = Color(BandPrint.red * paper.red, BandPrint.green * paper.green, BandPrint.blue * paper.blue)
    Slip(modifier, Paper.CARD, tilt = tilt) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .drawWithCache {
                        val round = CornerRadius(Paper.CARD.corner.toPx())
                        val shape = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), topLeft = round, topRight = round)) }
                        val green = Brush.verticalGradient(listOf(BandGreen.first, BandGreen.second))
                        onDrawBehind { drawPath(shape, green, blendMode = BlendMode.Multiply) }
                    }
                    .heightIn(min = BAND)
                    .padding(horizontal = 16.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    val title = stringResource(R.string.friends_card_title)
                    Text(title.uppercase(), Modifier.fitted().semantics { heading() }.saidAs(title), color = print, style = Label(11f, 13f, bold = true, spacing = 1.6f), maxLines = 1, softWrap = false)
                }
                Text("Shelfmark", Modifier.clearAndSetSemantics { }, color = print, style = Cover(14f, 17f, italic = true, spacing = 0.3f), maxLines = 1)
            }
            content()
        }
    }
}
