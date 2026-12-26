package ch.schmidtbit.shelfmark.ui.paper

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.ui.components.LocalMotion
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

// Things to press. A button is a thing that belongs where it lies: the leather label of a spine, a
// highlighter, a plate of brass, the knob of a drawer, the ribbon of a book, and on paper a word
// underlined in red pencil. They take the parameters of the parts of Material they stand in for.

// ---- pressed in, and fitted ----

/**
 * Presses what is here into leather, brass or paper: its shape is drawn once more under it for each of [edges], a hair higher or
 * lower. A layer keeps the result, so that it is put together once.
 */
fun Modifier.engraved(vararg edges: Edge): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawIntoCanvas { canvas ->
        edges.forEach { edge ->
            canvas.saveLayer(Rect(Offset.Zero, size), Paint().apply { colorFilter = ColorFilter.tint(edge.colour, BlendMode.SrcIn) })
            canvas.translate(0f, edge.dy.dp.toPx())
            drawContent()
            canvas.restore()
        }
    }
    drawContent()
}

/** What does not fit gets smaller in steps of a twentieth, down to this much, and only then it is cut. */
private const val SMALLEST = 0.75f
private const val STEPS = 20f

/** Makes words that are too long for their label smaller, down to three quarters or whatever is the [smallest] here. Cutting what is longer still is up to the words. */
fun Modifier.fitted(smallest: Float = SMALLEST): Modifier = layout { measurable, constraints ->
    if (!constraints.hasBoundedWidth) {
        val placeable = measurable.measure(constraints)
        return@layout layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
    val room = constraints.maxWidth
    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = (room / smallest).toInt()))
    val scale = if (placeable.width <= room) 1f else (floor(room / placeable.width.toFloat() * STEPS) / STEPS).coerceIn(smallest, 1f)
    val width = (placeable.width * scale).roundToInt().coerceIn(constraints.minWidth, room.coerceAtLeast(constraints.minWidth))
    layout(width, (placeable.height * scale).roundToInt()) {
        if (scale == 1f) placeable.place(0, 0)
        else placeable.placeWithLayer(0, 0) {
            scaleX = scale
            scaleY = scale
            transformOrigin = TransformOrigin(0f, 0f)
        }
    }
}

/** With very large letters a long word may not fit on a line of its own. Rather than breaking it, all of these words get smaller, down to half their size. */
fun Modifier.wholeWords(): Modifier = layout { measurable, constraints ->
    val longest = if (constraints.hasBoundedWidth) measurable.minIntrinsicWidth(constraints.maxHeight) else 0
    val scale = if (longest <= constraints.maxWidth) 1f else (constraints.maxWidth / longest.toFloat()).coerceAtLeast(HALF)
    if (scale == 1f) {
        val placeable = measurable.measure(constraints)
        return@layout layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = ceil(constraints.maxWidth / scale).toInt(), minHeight = 0))
    layout((placeable.width * scale).roundToInt().coerceIn(constraints.minWidth, constraints.maxWidth), (placeable.height * scale).roundToInt()) {
        placeable.placeWithLayer(0, 0) {
            scaleX = scale
            scaleY = scale
            transformOrigin = TransformOrigin(0f, 0f)
        }
    }
}

private const val HALF = 0.5f

/** On a label the reader's letter size counts up to a certain point: the label is as large as it is. */
@Composable
private fun LabelSized(content: @Composable () -> Unit) {
    val here = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(here.density, here.fontScale.coerceAtMost(LARGEST_TYPE)), content = content)
}

/** What lies on a thing goes down with it. */
private fun Modifier.goesWith(pressed: State<Boolean>): Modifier = graphicsLayer { translationY = if (pressed.value) GIVES_DP.dp.toPx() else 0f }

/** How much of a thing is left to see that cannot be pressed now. */
private const val ASLEEP = 0.5f

/** Words and icons on a thing: in one [colour] and one [style], an icon as large as [icon]. */
@Composable
private fun OnThing(colour: Color, style: TextStyle, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalContentColor provides colour) { ProvideTextStyle(style, content) }

/** An icon exactly [size] large, whatever size it asks for. */
@Composable
private fun Sized(size: Dp, icon: @Composable () -> Unit) = Box(Modifier.size(size), propagateMinConstraints = true) { icon() }

// ---- leather ----

private val Gold = Color(0xFFF0CD7C)
private val InLeather = arrayOf(Edge(-0.6f, Color(50, 5, 0).copy(alpha = 0.7f)), Edge(0.5f, Color(255, 240, 190).copy(alpha = 0.35f)))

/** A leather label is this wide and high with its shadow, and this much of it is shadow at the sides. */
private const val LEATHER_WIDE = 210f
private const val LEATHER_HIGH = 66f

/**
 * The title label of a book's spine, in the colour of the binding: the main action of a page or a form. It stands in for Button, with
 * its parameters. It is 210 by 66 with its shadow; with more to say it gets longer in its middle, and where there is less room shorter.
 */
@Composable
fun LeatherButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val pressed = touch.collectIsPressedAsState()
    Box(
        modifier
            .clickable(touch, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else ASLEEP)
            .defaultMinSize(LEATHER_WIDE.dp, LEATHER_HIGH.dp)
            .height(LEATHER_HIGH.dp)
            .piece("leather", binding(), over = "leather_gold", pressed = { pressed.value })
            .padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        LabelSized {
            OnThing(Gold, Cover(16f, 20f, spacing = 0.3f)) {
                Row(Modifier.goesWith(pressed).engraved(*InLeather).fitted(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = content)
            }
        }
    }
}

/** The same with an [icon] of 22 before the [text]: it stands in for ExtendedFloatingActionButton, with its parameters. */
@Composable
fun LeatherButton(text: @Composable () -> Unit, icon: @Composable () -> Unit, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) =
    LeatherButton(onClick, modifier, enabled) {
        Sized(22.dp, icon)
        // An icon weighs less than words: both together stand a little to the left of the middle.
        Box(Modifier.padding(end = 6.dp)) { text() }
    }

// ---- the highlighter ----

/** What the highlighter throws to the right and below it beyond where it is hung up. */
private const val MARKER_RIGHT = 3f
private const val MARKER_BELOW = 12f

/** The highlighter that lies on the desk: a new quote. It has the parameters of ExtendedFloatingActionButton; the [text] stands on its barrel, the [icon] on its cap. */
@Composable
fun MarkerButton(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit = { Icon(Icons.Rounded.Add, contentDescription = null) },
) {
    val touch = remember { MutableInteractionSource() }
    val pressed = touch.collectIsPressedAsState()
    val part = Parts.getValue("marker")
    Box(
        modifier
            .clickable(touch, indication = null, role = Role.Button, onClick = onClick)
            .layout { measurable, constraints ->
                val whole = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0, maxWidth = part.width.dp.roundToPx(), maxHeight = part.height.dp.roundToPx()))
                layout((part.width - MARKER_RIGHT).dp.roundToPx(), (part.height - MARKER_BELOW).dp.roundToPx()) { whole.place(0, 0) }
            }
            .size(part.width.dp, part.height.dp)
            .goesWith(pressed)
            .piece("marker"),
    ) {
        val scope = FurnitureScope(part, this)
        LabelSized {
            with(scope) {
                CompositionLocalProvider(LocalContentColor provides Color(0xFFF3EFE6)) {
                    Box(Modifier.at("cap"), contentAlignment = Alignment.Center) { Sized(24.dp, icon) }
                }
                OnThing(Color(0xFF231A05), Label(14.5f, 18f, bold = true, spacing = 0f)) {
                    Box(Modifier.at("text"), contentAlignment = Alignment.CenterStart) { Box(Modifier.fitted()) { text() } }
                }
            }
        }
    }
}

// ---- brass ----

private val Engraving = Color(0xFF2B1C07)
private val InBrass = Edge(0.7f, Color(255, 232, 170).copy(alpha = 0.6f))

/** A plate of brass to press, for smaller things on wood, engraved. It gets longer with what stands on it. The parameters are those of Button. */
@Composable
fun BrassPlate(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val pressed = touch.collectIsPressedAsState()
    val part = Parts.getValue("press")
    Box(
        modifier
            .clickable(touch, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else ASLEEP)
            .defaultMinSize(part.width.dp, part.height.dp)
            .height(part.height.dp)
            .piece("press", pressed = { pressed.value })
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        LabelSized {
            OnThing(Engraving, Cover(13f, 17f, spacing = 0.3f)) {
                Row(Modifier.goesWith(pressed).engraved(InBrass).fitted(), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically, content = content)
            }
        }
    }
}

/** On the shelves a label is this much larger than its piece: 182 by 64. */
const val SHELF_LABEL = 1.11f

/**
 * A label in a frame of brass: the heading of a shelf, with the [count] of what stands there, and a chevron when it leads somewhere ([onClick]). It is
 * typed for a shelf that is always there; the reader's [own] are written by hand. A longer name makes it longer. While it is not [enabled] it looks the same.
 */
@Composable
fun BrassLabel(text: String, modifier: Modifier = Modifier, count: Int? = null, own: Boolean = false, scale: Float = SHELF_LABEL, enabled: Boolean = true, onClick: (() -> Unit)? = null) {
    val touch = remember { MutableInteractionSource() }
    val pressed = touch.collectIsPressedAsState()
    val part = Parts.getValue("holder")
    val paper = part.places.getValue("text")
    Box(
        modifier
            .then(if (onClick != null) Modifier.clickable(touch, indication = null, enabled = enabled, role = Role.Button, onClick = onClick) else Modifier)
            .widthIn(min = (part.width * scale).dp)
            .width(IntrinsicSize.Max)
            .height((part.height * scale).dp)
            .piece("holder", scale = scale, pressed = { pressed.value })
            .padding(start = (paper.left * scale).dp, end = ((part.width - paper.right) * scale).dp, top = (paper.top * scale).dp, bottom = ((part.height - paper.bottom) * scale).dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        LabelSized {
            Row(
                Modifier.fillMaxWidth().goesWith(pressed).padding(start = 8.dp, end = if (onClick == null) 8.dp else 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f, fill = false).fitted()) {
                    Text(
                        text, Modifier.semantics { heading() }, color = if (own) Color(0xFF1D2B4D) else Color(0xFF241D18),
                        style = if (own) Hand(21f, 24f) else Typed(15f, 18f, bold = true, spacing = -0.4f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(Modifier.padding(start = 14.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (count != null) Text(count.toString(), color = Color(0xFF5A4A3C), style = Typed(13f, 18f, spacing = 0f), maxLines = 1)
                    if (onClick != null) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = Color(0xFF5A4A3C), modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

/** The knob on a shelf is this much larger than its piece: 62 across. */
private const val SHELF_KNOB = 1.24f

/** A knob of brass with an icon on it, in place of IconButton and with its parameters. One that cannot be turned now [fades], unless told not to. */
@Composable
fun Knob(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, scale: Float = SHELF_KNOB, fades: Boolean = true, content: @Composable () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val pressed = touch.collectIsPressedAsState()
    val part = Parts.getValue("knob")
    Box(
        modifier
            .clickable(touch, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .then(if (enabled || !fades) Modifier else Modifier.alpha(ASLEEP))
            .size((part.width * scale).dp, (part.height * scale).dp)
            .piece("knob", scale = scale, pressed = { pressed.value }),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides Color(0xFF2F1E06)) {
            Box(Modifier.goesWith(pressed).engraved(Edge(0.7f, Color(255, 236, 180).copy(alpha = 0.6f)))) { Sized(23.dp, content) }
        }
    }
}

// ---- the ribbon ----

private val RibbonGold = Color(0xFFF3D491)
private val InSilk = arrayOf(Edge(-0.6f, Color(60, 0, 0).copy(alpha = 0.8f)), Edge(0.6f, Color(255, 235, 180).copy(alpha = 0.35f)))

/** How long the ribbon takes to wind itself up or to fall down again. */
private const val WIND_MS = 180

/** The tails of the ribbon end here, in dp from its upper edge, and wound up it ends right below its arrow, in a roll so high. */
private const val TAILS_END = 69f
private const val WOUND_END = 47f
private const val ROLL = 6f

/** Where the silk is on its piece, from side to side. */
private const val SILK_LEFT = 10.2f
private const val SILK_RIGHT = 40f

/**
 * The silk ribbon of a book in the colour of the binding, held by a tack: the way back. It stands in for BackButton. While it is [wound] up only the arrow
 * is left of it: that is so where papers pass below it, whose words it would lie on.
 */
@Composable
fun Ribbon(onBack: () -> Unit, modifier: Modifier = Modifier, wound: Boolean = false) {
    val touch = remember { MutableInteractionSource() }
    val pressed = touch.collectIsPressedAsState()
    val part = Parts.getValue("ribbon")
    val held = part.places.getValue("tack")
    val back = stringResource(R.string.action_back)
    val up = animateFloatAsState(if (wound) 1f else 0f, if (LocalMotion.current) tween(WIND_MS) else snap(), label = "ribbon")
    val silk = Finish.silk(byNight()).of(binding())
    // What it does not cover any more belongs to the page again.
    Box(modifier.clickable(touch, indication = null, role = Role.Button, onClickLabel = null, onClick = onBack).size(part.width.dp, if (wound) 48.dp else part.height.dp).wrapContentSize(Alignment.TopStart, unbounded = true)) {
        val scope = FurnitureScope(part, this)
        with(scope) {
            Spacer(Modifier.windsUp(silk) { up.value }.size(part.width.dp, part.height.dp).piece("ribbon", binding()))
            Box(Modifier.at("arrow").goesWith(pressed), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = back, tint = RibbonGold, modifier = Modifier.engraved(*InSilk).size(23.dp))
            }
            Box(Modifier.at(held), contentAlignment = Alignment.Center) { Tack(scale = RIBBON_TACK) }
        }
    }
}

/** Shows the ribbon as far as it hangs down, and at its end the roll of what is wound [up] of it, in the colour of the [silk]. */
private fun Modifier.windsUp(silk: Color, up: () -> Float): Modifier = drawWithContent {
    val far = up()
    if (far <= 0f) return@drawWithContent drawContent()
    val end = (TAILS_END + (WOUND_END - TAILS_END) * far).dp.toPx()
    val roll = ROLL.dp.toPx()
    clipRect(bottom = end - roll / 2f) { this@drawWithContent.drawContent() }
    // It is there soon: the first bit of the tails makes a roll already.
    val there = (far * 4f).coerceAtMost(1f)
    val left = SILK_LEFT.dp.toPx() - 0.6.dp.toPx()
    val wide = SILK_RIGHT.dp.toPx() + 0.6.dp.toPx() - left
    val round = CornerRadius(1.6.dp.toPx())
    for (i in 1..4) drawRoundRect(Color(30, 10, 5), Offset(left + i * 0.9f.dp.toPx(), end - roll + i * 0.8f.dp.toPx()), Size(wide, roll), round, alpha = 0.16f * there)
    drawRoundRect(
        Brush.verticalGradient(
            0f to lerp(silk, Color.Black, 0.30f), 0.30f to lerp(silk, Color.White, 0.26f), 0.62f to silk, 1f to lerp(silk, Color.Black, 0.48f), startY = end - roll, endY = end,
        ),
        Offset(left, end - roll), Size(wide, roll), round, alpha = there,
    )
}

private const val RIBBON_TACK = 0.72f

// ---- words ----

/** In the corner of a dialog the word that does not go ahead is quiet: in plain ink, without a line. */
internal val LocalQuiet = staticCompositionLocalOf { false }

/**
 * A word underlined in red pencil: everything on paper that would be a text button elsewhere. It stands in for TextButton and OutlinedButton, with their
 * parameters. The [quiet] one is in plain ink and has no line.
 */
@Composable
fun Word(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, quiet: Boolean = LocalQuiet.current, content: @Composable RowScope.() -> Unit) {
    val inks = inks()
    Row(
        modifier
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else ASLEEP)
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OnThing(if (quiet) inks.soft else inks.red, Print(16f, 20f, weight = 600)) {
            Row(Modifier.wholeWords().underlined(on = !quiet), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically, content = content)
        }
    }
}

/** Words to choose from stand beside each other, 17 apart, in lines 29 high. Of these one is chosen, or with [several] as many as one likes. */
@Composable
fun Choices(modifier: Modifier = Modifier, several: Boolean = false, content: @Composable FlowRowScope.() -> Unit) {
    CompositionLocalProvider(LocalSeveral provides several) {
        FlowRow(modifier.then(if (several) Modifier else Modifier.selectableGroup()), horizontalArrangement = Arrangement.spacedBy(17.dp), content = content)
    }
}

/** Whether several of the words around can be chosen. */
private val LocalSeveral = staticCompositionLocalOf { false }

/**
 * A word to choose, in place of FilterChip and with its parameters: the chosen one has a circle in red pencil around it, and the [count] of what it
 * stands for is typed behind it. To a screen reader it is a radio button, or a check box where [several] can be chosen.
 */
@Composable
fun Choice(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    count: Int? = null,
    several: Boolean = LocalSeveral.current,
) {
    val inks = inks()
    Row(
        modifier
            .selectable(selected, interactionSource = null, indication = null, enabled = enabled, role = if (several) Role.Checkbox else Role.RadioButton, onClick = onClick)
            .heightIn(min = 29.dp)
            .alpha(if (enabled) 1f else ASLEEP)
            .circled(selected, high = 29.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            CompositionLocalProvider(LocalContentColor provides inks.cardHead) { Sized(18.dp, leadingIcon) }
            Spacer(Modifier.width(5.dp))
        }
        OnThing(inks.ink, Print(17f, 29f)) { Box(Modifier.alignByBaseline()) { label() } }
        if (count != null) Text(count.toString(), Modifier.padding(start = 3.4.dp).narrower(0.7.dp).alignByBaseline(), color = inks.faint, style = Typed(11.5f, 12f, spacing = -0.3f), maxLines = 1)
    }
}

/** What stands here counts as [by] less wide than it is: a typewriter leaves room behind its last letter, which nothing should be measured from. */
private fun Modifier.narrower(by: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout((placeable.width - by.roundToPx()).coerceAtLeast(0), placeable.height) { placeable.place(0, 0) }
}

/** A box to tick with a word beside it, both one target: for a few of them in a line. */
@Composable
fun TickWord(text: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Row(
        modifier.toggleable(checked, interactionSource = null, indication = null, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange).heightIn(min = 30.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        TickBox(checked, null, enabled = enabled)
        Text(text, Modifier.alpha(if (enabled) 1f else ASLEEP), color = inks().ink, style = Print(17f, 30f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * What was a switch with its hint: a box to tick before a line. The whole line is the switch, so that it is as large to tap as it looks and is
 * heard with its name. The parameters are those of ToggleRow.
 */
@Composable
fun TickLine(title: String, hint: String?, checked: Boolean, tag: String, modifier: Modifier = Modifier, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val inks = inks()
    Row(
        modifier.fillMaxWidth().toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange).defaultMinSize(minHeight = 48.dp).padding(vertical = 6.dp).testTag(tag),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        TickBox(checked, null, enabled = enabled)
        Column(Modifier.weight(1f).alpha(if (enabled) 1f else ASLEEP)) {
            Text(title, color = inks.ink, style = Print(17f, 21f))
            if (hint != null) Text(hint, color = inks.soft, style = Print(13.5f, 17f))
        }
    }
}

// ---- lines to write on ----

/** What a line is like while nobody writes on it, and how thick it is in red pencil while somebody does. */
private const val LINE_REST = 1.2f
private const val LINE_WRITING = 1.6f

/**
 * A ruled line to write on, in place of OutlinedTextField and with its parameters, except that the words around it are plain text: the [label] stands
 * above it in small capitals. What is written is typed, or in a pen where it is the reader's own words ([byHand]), on lines of 27.
 */
@Composable
fun RuledField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    byHand: Boolean = false,
    textStyle: TextStyle = if (byHand) Hand(21f, 27f, weight = 500) else Typed(15f, 22f, spacing = -0.4f),
    label: String? = null,
    placeholder: String? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    supportingText: String? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    interactionSource: MutableInteractionSource? = null,
) {
    val inks = inks()
    val touch = interactionSource ?: remember { MutableInteractionSource() }
    val writing by touch.collectIsFocusedAsState()
    val lineHigh = with(LocalDensity.current) { textStyle.fontSize.toPx() } * textStyle.lineHeight.value
    // Beside an icon both stand a little above the rule, else what is written stands right on it.
    val above = if (leadingIcon != null) 7.dp else 0.dp
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        // As one with its label, so that a screen reader says what is to be written here.
        modifier = modifier
            .semantics(mergeDescendants = true) { if (isError) error(supportingText.orEmpty()) }
            .alpha(if (enabled) 1f else ASLEEP),
        enabled = enabled,
        readOnly = readOnly,
        textStyle = textStyle.copy(color = if (byHand) inks.hand else inks.ink),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        visualTransformation = visualTransformation,
        interactionSource = touch,
        cursorBrush = SolidColor(inks.red),
    ) { written ->
        Column {
            if (label != null) Text(label.uppercase(), Modifier.saidAs(label), color = if (isError) inks.red else inks.faint, style = Label(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(
                Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        val pencilled = writing || isError
                        val thick = (if (pencilled) LINE_WRITING else LINE_REST).dp.toPx()
                        val below = size.height - thick / 2f
                        // Every line of a longer text has its own.
                        if (!singleLine) {
                            var y = below - lineHigh
                            while (y > lineHigh * 0.5f) {
                                drawLine(inks.rule, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), alpha = 0.28f)
                                y -= lineHigh
                            }
                        }
                        drawLine(if (pencilled) inks.pencil else inks.rule, Offset(0f, below), Offset(size.width, below), thick, alpha = if (pencilled) 1f else 0.5f)
                    }
                    .heightIn(min = 29.2.dp)
                    .padding(bottom = above),
                verticalAlignment = if (leadingIcon != null) Alignment.CenterVertically else Alignment.Bottom,
            ) {
                CompositionLocalProvider(LocalContentColor provides inks.soft) {
                    if (leadingIcon != null) {
                        Sized(21.dp, leadingIcon)
                        Spacer(Modifier.width(10.dp))
                    }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.TopStart) {
                        if (value.isEmpty() && placeholder != null) Text(placeholder, color = inks.soft, style = textStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        written()
                    }
                    if (trailingIcon != null) trailingIcon()
                }
            }
            if (supportingText != null) Text(supportingText, Modifier.padding(top = 4.dp), color = if (isError) inks.red else inks.soft, style = Print(13.5f, 17f))
        }
    }
}

// ---- a line to move along ----

/** How large the tack on the line is, compared with its piece: 18 across. */
private const val SLIDER_TACK = 1.28f

/** So many small ticks are on the line, and each fourth of them is longer. */
private const val TICKS = 20

/**
 * A ruled line with ticks and a tack of brass that is moved along it, in place of Slider and with its parameters. The way that lies behind it is drawn over
 * in red pencil.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RuledSlider(value: Float, onValueChange: (Float) -> Unit, modifier: Modifier = Modifier, valueRange: ClosedFloatingPointRange<Float> = 0f..1f) {
    val inks = inks()
    val state = remember(valueRange) { SliderState(value, 0, valueRange) }
    state.value = value
    Slider(
        state, onValueChange, modifier,
        thumb = { Box(Modifier.size(20.dp, 44.dp), contentAlignment = Alignment.Center) { Tack(scale = SLIDER_TACK) } },
        track = { at ->
            Spacer(
                Modifier.fillMaxWidth().height(26.dp).drawBehind {
                    val y = size.height / 2f
                    for (i in 0..TICKS) {
                        val x = size.width * i / TICKS
                        drawLine(inks.ink, Offset(x, y), Offset(x, y + (if (i % 4 == 0) 8f else 5f).dp.toPx()), 1.dp.toPx(), alpha = 0.45f)
                    }
                    drawLine(inks.rule, Offset(0f, y), Offset(size.width, y), 1.4.dp.toPx(), alpha = 0.7f)
                    val along = (at.value - valueRange.start) / (valueRange.endInclusive - valueRange.start)
                    drawLine(inks.pencil, Offset(0f, y), Offset(size.width * along.coerceIn(0f, 1f), y), 2.2.dp.toPx(), StrokeCap.Round)
                },
            )
        },
    )
}

// ---- on a card ----

/** A heading on a card that is pulled up. */
@Composable
fun CardHeading(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), Modifier.saidAs(text).then(modifier).padding(top = 15.dp, bottom = 3.dp).semantics { heading() }, color = inks().cardHead, style = Print(11f, 13f, weight = 600, spacing = 2f))
}

/** Something to do on a card: a line with an [icon], ruled in blue below it. The words may have more to them under them ([hint]). */
@Composable
fun CardLine(icon: ImageVector, text: String, onClick: () -> Unit, modifier: Modifier = Modifier, hint: String? = null, enabled: Boolean = true) {
    val inks = inks()
    Row(
        modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .drawBehind { drawLine(inks.rule, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx(), alpha = 0.32f) }
            .heightIn(min = 40.dp)
            .padding(vertical = if (hint == null) 0.dp else 7.dp)
            .alpha(if (enabled) 1f else ASLEEP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = inks.cardHead, modifier = Modifier.size(21.dp))
        Spacer(Modifier.width(13.dp))
        Column {
            Text(text, color = inks.ink, style = Print(17f, 22f))
            if (hint != null) Text(hint, color = inks.soft, style = Print(13.5f, 17f))
        }
    }
}

/** The line in red above the things to do on a card. */
@Composable
fun CardRule(modifier: Modifier = Modifier) {
    val inks = inks()
    Spacer(modifier.fillMaxWidth().padding(top = 15.dp).height(1.2.dp).drawBehind { drawRect(inks.ruleRed, alpha = 0.5f) })
}
