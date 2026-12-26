@file:OptIn(ExperimentalMaterial3Api::class)

package ch.schmidtbit.shelfmark.ui.paper

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SheetState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import ch.schmidtbit.shelfmark.ui.components.LocalMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Slips that come and go: a question, a card from below, a menu, a word that passes. How they open,
// close and tell a screen reader of it is Material's and Android's, as it was; what one sees is paper.

/** The page behind a question is darkened by this much, behind a card that is pulled up by this much. */
private const val DARK_BEHIND_A_DIALOG = 0.45f
internal const val DARK_BEHIND_A_CARD = 0.18f

/** A dialog is this wide. */
private val DIALOG_WIDE = 312.dp

/** Room for the shadow of a slip that has a window of its own: nothing can be drawn outside of that. */
private val DialogRoom = PaddingValues(start = 22.dp, top = 14.dp, end = 26.dp, bottom = 34.dp)

/**
 * A question on a white slip held by a tack, in place of AlertDialog and with its parameters. The actions are words (see [Word]) at the lower right;
 * the [dismissButton] is a quiet one without having to say so.
 */
@Composable
fun PaperDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    wide: Dp = DIALOG_WIDE,
) {
    BasicAlertDialog(onDismissRequest, properties = DialogProperties(usePlatformDefaultWidth = false, scrimAlpha = DARK_BEHIND_A_DIALOG)) {
        val dismiss by rememberUpdatedState(onDismissRequest)
        // A tap on the shadow is a tap beside the slip, one on the slip itself is not.
        Box(Modifier.pointerInput(Unit) { detectTapGestures { dismiss() } }.padding(DialogRoom)) {
            Slip(modifier.widthIn(max = wide).fillMaxWidth().pointerInput(Unit) { detectTapGestures { } }, tack = Tacked.MIDDLE, toRead = true) {
                Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 8.dp)) {
                    if (icon != null) Box(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 10.dp)) { CompositionLocalProvider(LocalContentColor provides inks().cardHead, content = icon) }
                    if (title != null) Box(Modifier.padding(bottom = 10.dp).semantics { heading() }) { ProvideTextStyle(Cover(20f, 25f), title) }
                    if (text != null) Box(Modifier.weight(1f, fill = false).padding(bottom = 6.dp)) { ProvideTextStyle(Print(16f, 22f), text) }
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
                        if (dismissButton != null) CompositionLocalProvider(LocalQuiet provides true, content = dismissButton)
                        confirmButton()
                    }
                }
            }
        }
    }
}

/** From the edge of a card that is pulled up to what is on it. */
internal val CardInside = PaddingValues(start = 20.dp, top = 22.dp, end = 18.dp)

/**
 * A card pulled up from below, in cream, in place of ModalBottomSheet and with its parameters. It is pushed down again with a swipe, a tap beside it or
 * Back.
 */
@Composable
fun PulledCard(onDismissRequest: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = PulledCard(onDismissRequest, modifier, rememberModalBottomSheetState(), content)

/** The same with a [sheetState] of the caller's. */
@ExperimentalMaterial3Api
@Composable
fun PulledCard(onDismissRequest: () -> Unit, modifier: Modifier = Modifier, sheetState: SheetState, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = RectangleShape,
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        scrimColor = Color.Black.copy(alpha = DARK_BEHIND_A_CARD),
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        // The shadow needs room above the card: a sheet cuts off what is beyond its edge.
        val scope = rememberCoroutineScope()
        val gone by rememberUpdatedState(onDismissRequest)
        PaperTheme(Paper.CARD) {
            Column(
                // Material offers this at the handle of a sheet, which a card does not have.
                Modifier
                    .semantics { dismiss { scope.launch { sheetState.hide() }.invokeOnCompletion { if (!sheetState.isVisible) gone() }; true } }
                    .then(modifier)
                    .padding(start = 6.dp, end = 6.dp, top = 28.dp)
                    .fillMaxWidth()
                    .paper(Paper.CARD, Corners(8f, 0f), TabColour.CREAM.of(byNight()), Shades.PULLED, light = false)
                    .lit(8f, above = 0.8f, shaded = false)
                    .padding(CardInside)
                    .windowInsetsPadding(WindowInsets.navigationBars.union(AtTheSides))
                    .padding(bottom = 18.dp),
                content = content,
            )
        }
    }
}

/** A menu is this much smaller than its window, whose rest is there for its shadow. */
private val MenuRoom = PaddingValues(start = 14.dp, end = 28.dp, top = 6.dp, bottom = 30.dp)

/** A slip of card stock with a line per entry (see [PaperMenuItem]), in place of DropdownMenu and with its parameters. */
@Composable
fun PaperMenu(expanded: Boolean, onDismissRequest: () -> Unit, modifier: Modifier = Modifier, offset: DpOffset = DpOffset.Zero, content: @Composable ColumnScope.() -> Unit) {
    val night = byNight()
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier.padding(MenuRoom).paper(Paper.CARD, Corners(3f)),
        offset = offset,
        shape = RectangleShape,
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        val scope = this
        PaperTheme(Paper.CARD) { with(scope) { Column(Modifier.widthIn(min = 150.dp)) { content() } } }
    }
}

/** One line of a menu, in place of DropdownMenuItem and with its parameters. */
@Composable
fun PaperMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    enabled: Boolean = true,
) {
    val inks = inks()
    Row(
        modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .drawBehind { drawLine(inks.rule, Offset(14.dp.toPx(), size.height), Offset(size.width - 14.dp.toPx(), size.height), 1.dp.toPx(), alpha = 0.32f) }
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = 16.dp)
            .alpha(if (enabled) 1f else 0.5f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            CompositionLocalProvider(LocalContentColor provides inks.cardHead) { Box(Modifier.size(21.dp), propagateMinConstraints = true) { leadingIcon() } }
            Spacer(Modifier.width(13.dp))
        }
        Box(Modifier.weight(1f)) { ProvideTextStyle(Print(17f, 22f), text) }
        if (trailingIcon != null) CompositionLocalProvider(LocalContentColor provides inks.cardHead) {
            Spacer(Modifier.width(13.dp))
            Box(Modifier.size(21.dp), propagateMinConstraints = true) { trailingIcon() }
        }
    }
}

// ---- a word that passes ----

private const val SLIDE_MS = 220
private const val SHORT_MS = 4000L
private const val LONG_MS = 10000L

/**
 * What [hostState] has to say, on a white slip that slides up from below and goes again by itself, with what can be done about it in red. It
 * stands in for SnackbarHost.
 */
@Composable
fun PassingSlip(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    val said = hostState.currentSnackbarData
    val accessibility = LocalAccessibilityManager.current
    val motion = LocalMotion.current
    LaunchedEffect(said) {
        val visuals = said?.visuals ?: return@LaunchedEffect
        val usual = when (visuals.duration) {
            SnackbarDuration.Short -> SHORT_MS
            SnackbarDuration.Long -> LONG_MS
            SnackbarDuration.Indefinite -> return@LaunchedEffect
        }
        // Whoever needs longer to read has said so in the settings of the phone.
        delay(accessibility?.calculateRecommendedTimeoutMillis(usual, containsIcons = false, containsText = true, containsControls = visuals.actionLabel != null) ?: usual)
        said.dismiss()
    }
    // What it says while it goes away.
    var last by remember { mutableStateOf(said) }
    if (said != null) last = said
    AnimatedVisibility(
        visible = said != null,
        modifier = modifier,
        enter = if (motion) slideInVertically(tween(SLIDE_MS)) { it } + fadeIn(tween(SLIDE_MS)) else EnterTransition.None,
        exit = if (motion) slideOutVertically(tween(SLIDE_MS)) { it } + fadeOut(tween(SLIDE_MS)) else ExitTransition.None,
    ) {
        val shown = last ?: return@AnimatedVisibility
        Slip(
            Modifier
                .padding(horizontal = PAGE_SIDE, vertical = 10.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    dismiss { shown.dismiss(); true }
                },
        ) {
            Row(Modifier.defaultMinSize(minHeight = 48.dp).padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(shown.visuals.message, Modifier.weight(1f).padding(vertical = 10.dp), style = Typed(13f, 17f))
                shown.visuals.actionLabel?.let { action -> Word(onClick = { shown.performAction() }) { Text(action) } }
            }
        }
    }
}
