package ch.schmidtbit.shelfmark.ui.paper

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

// What the furniture of several pages has in common: words that are pressed into the wood itself or stand
// on the labels in their brass frames, drawers to pull at, and pieces that go on downwards.

/** The one of several that counts now, among words on the wood: this month among the others. */
@Composable
fun woodRed(): Color = if (byNight()) Color(0xFFFFB36B) else Color(0xFFA5341F)

/**
 * Words on the wood itself: pressed in, so that their edge catches the light by day and lies in shade at night. With less than all of their
 * [strength] the wood shows through. They have one line.
 */
@Composable
fun WoodText(text: String, style: TextStyle, modifier: Modifier = Modifier, colour: Color = inks().onWood, strength: Float = 1f) {
    // Larger letters have a higher line than their board has room for. They stand in its middle, and nothing of them is cut off.
    Text(text, modifier.wrapContentHeight(unbounded = true), color = colour.copy(alpha = colour.alpha * strength), style = style.pressedIn(inks().woodEdge, strength), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
}

/** Letters with the [edge] of something pressed in. It is their own shadow without any blur, so that many of them cost no more than plain ones. */
@Composable
fun TextStyle.pressedIn(edge: Edge, strength: Float = 1f): TextStyle =
    copy(shadow = Shadow(edge.colour.copy(alpha = edge.colour.alpha * strength), Offset(0f, edge.dy * LocalDensity.current.density), 0f))

/** The card behind the brass frames of the furniture, by day and at night. It darkens every ink on it. */
private val LabelPaper = Color(229, 215, 187)
private val LabelPaperAtNight = Color(199, 176, 136)

/** An [ink] as it looks on the label of a drawer, whose paper shows through it. */
@Composable
fun onLabel(ink: Color): Color {
    val paper = if (byNight()) LabelPaperAtNight else LabelPaper
    return Color(ink.red * paper.red, ink.green * paper.green, ink.blue * paper.blue, ink.alpha)
}

/** A drawer comes out by this much of its size while a finger is on it, and throws this much shade around it then. */
private const val PULLED = 1.018f
private const val PULLED_SHADE = 0.30f

/**
 * A drawer of the piece of furniture called [name], whose [front] is there. All of it is one thing to press: while a finger is on it, it
 * comes out a little, with the [content] that stands on it. A plate that is [pushed] goes in instead.
 */
@Composable
fun FurnitureScope.Drawer(name: String, front: Place, onClick: () -> Unit, modifier: Modifier = Modifier, pushed: Boolean = false, content: @Composable BoxScope.() -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val pressed = touch.collectIsPressedAsState()
    val resources = LocalContext.current.resources
    val night = byNight()
    val px = LocalDensity.current.density
    val piece = remember(resources, night, px, name) { PieceDrawing(resources, name, night, Color.Unspecified, px) }
    Box(
        modifier
            .at(front)
            .clickable(touch, indication = null, role = Role.Button, onClick = onClick)
            .graphicsLayer {
                scaleX = if (pressed.value && !pushed) PULLED else 1f
                scaleY = scaleX
                translationY = if (pressed.value && pushed) GIVES_DP.dp.toPx() else 0f
            }
            .drawBehind { if (pressed.value) moved(piece, part, front, shaded = !pushed) },
        content = content,
    )
}

/** The front of a drawer once more over the piece it belongs to, [shaded] all around it: the layer it is in draws it larger. */
private fun DrawScope.moved(piece: PieceDrawing, part: Part, front: Place, shaded: Boolean) {
    if (shaded) for (i in 1..3) {
        val by = i.dp.toPx()
        drawRect(Color.Black, Offset(-by, 0f), size.copy(width = size.width + 2 * by, height = size.height + by), alpha = PULLED_SHADE / 3)
    }
    clipRect { translate(-front.left.dp.toPx(), -front.top.dp.toPx()) { drawIntoCanvas { piece.draw(it.nativeCanvas, part.width.dp.toPx(), part.height.dp.toPx()) } } }
}

/** The piece called [name], which repeats downwards, behind something that hangs below another piece: [above] dp of it are up there, so that the grain of its wood goes on without a joint. */
@Composable
fun Modifier.goingOn(name: String, above: Float): Modifier {
    val resources = LocalContext.current.resources
    val night = byNight()
    val px = LocalDensity.current.density
    val piece = remember(resources, night, px, name) { PieceDrawing(resources, name, night, Color.Unspecified, px) }
    return drawBehind { drawIntoCanvas { piece.draw(it.nativeCanvas, size.width, size.height, down = -above * px) } }
}

/** From the left edge of the furniture to its two uprights, in dp, and how wide each is. Their edges are soft: they reach a little behind what is between them, or the wall would shine through there. */
private const val LEFT_AT = 5.6f
private const val RIGHT_AT = 339.4f
private const val SIDE_WIDE = 15f

/**
 * The two uprights of a piece of furniture behind a part of it that is as wide as the furniture. They go on from one part to the next:
 * [from] says how many pixels of them are above this one.
 */
@Composable
fun Modifier.uprights(from: Int): Modifier {
    val resources = LocalContext.current.resources
    val night = byNight()
    val px = LocalDensity.current.density
    val sides = remember(resources, night, px) { listOf("side_left" to LEFT_AT, "side_right" to RIGHT_AT).map { (name, at) -> PieceDrawing(resources, name, night, Color.Unspecified, px) to at } }
    return drawBehind {
        sides.forEach { (side, at) -> translate(at * px, 0f) { drawIntoCanvas { side.draw(it.nativeCanvas, SIDE_WIDE * px, size.height, down = -from.toFloat()) } } }
    }
}
