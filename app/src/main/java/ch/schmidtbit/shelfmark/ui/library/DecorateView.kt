package ch.schmidtbit.shelfmark.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.Ornament
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import ch.schmidtbit.shelfmark.data.repo.Settings
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.components.KIND_SIDE
import ch.schmidtbit.shelfmark.ui.components.LocalMotion
import ch.schmidtbit.shelfmark.ui.components.LookAt
import ch.schmidtbit.shelfmark.ui.components.OrnamentPicture
import ch.schmidtbit.shelfmark.ui.components.WallSwatch
import ch.schmidtbit.shelfmark.ui.components.WallpaperPicker
import ch.schmidtbit.shelfmark.ui.components.labelRes
import ch.schmidtbit.shelfmark.ui.friends.ToggleRow
import ch.schmidtbit.shelfmark.ui.labelRes
import ch.schmidtbit.shelfmark.ui.theme.ThemePreset
import ch.schmidtbit.shelfmark.ui.theme.ThemePresets
import ch.schmidtbit.shelfmark.ui.theme.Wall
import ch.schmidtbit.shelfmark.ui.theme.WallKind
import ch.schmidtbit.shelfmark.ui.theme.presetFor
import ch.schmidtbit.shelfmark.ui.theme.toPreset
import ch.schmidtbit.shelfmark.ui.theme.wallFor
import ch.schmidtbit.shelfmark.util.FestiveSeason
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

// "Regal einrichten": the one place for everything that changes how the shelf looks, opened at the
// shelf, which stays in view, scrolls and changes with every tap (see
// tools/render/reference/DECORATE.md). On a phone it is a sheet over the lower part of the screen,
// on a wide screen a panel at its right edge. The website has the same view.

/** What the view shows: the things on one shelf, the wall, or the mood of the whole. */
enum class DecorateTab { SHELF, WALL, MOOD }

/** The view while it is open: its [tab], the shelf it is about ([shelfKey], or null for the first one) and where on the shelves it wants to look. */
data class Decorating(val tab: DecorateTab, val shelfKey: String? = null, val looking: LookAt? = null)

/** From this width on the view is a panel beside the bookcase, this wide. */
private val PANEL_FROM = 900.dp
val PANEL_WIDTH = 380.dp

/** How much of the screen the sheet covers, and pulled up. */
private const val SHEET_SHARE = 0.46f
private const val SHEET_PULLED_UP = 0.88f

/** Whether the screen is wide enough for the panel. */
@Composable
fun decoratesBeside(): Boolean = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } >= PANEL_FROM

/** How much of the screen, from its lower edge, the sheet covers. */
@Composable
fun decorateSheetHeight(): Dp = with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.height * SHEET_SHARE).toDp() }

private const val SLIDE_MS = 220

/** The view, over the whole screen but only as large as it is: while [open], with nothing darkened beside it. */
@Composable
fun BoxScope.DecorateView(viewModel: LibraryViewModel, open: Decorating?) {
    val beside = decoratesBeside()
    val motion = LocalMotion.current
    // What it shows while it slides away.
    var last by remember { mutableStateOf(open) }
    if (open != null) last = open
    BackHandler(enabled = open != null) { viewModel.closeDecorate() }
    AnimatedVisibility(
        visible = open != null,
        enter = when {
            !motion -> EnterTransition.None
            beside -> slideInHorizontally(tween(SLIDE_MS)) { it }
            else -> slideInVertically(tween(SLIDE_MS)) { it }
        },
        exit = when {
            !motion -> ExitTransition.None
            beside -> slideOutHorizontally(tween(SLIDE_MS)) { it }
            else -> slideOutVertically(tween(SLIDE_MS)) { it }
        },
        modifier = Modifier.align(if (beside) Alignment.CenterEnd else Alignment.BottomCenter),
    ) {
        val shown = last ?: return@AnimatedVisibility
        if (beside) Panel(viewModel::closeDecorate) { Contents(viewModel, shown) } else Sheet(viewModel::closeDecorate) { Contents(viewModel, shown) }
    }
}

/** What the sheet and the panel have in common: their name for a screen reader, and Escape closes them. */
@Composable
private fun Modifier.decorating(onClose: () -> Unit): Modifier {
    val title = stringResource(R.string.decorate_title)
    return testTag("decorateView").semantics { paneTitle = title }.focusGroup().onKeyEvent { event ->
        (event.key == Key.Escape).also { if (it && event.type == KeyEventType.KeyUp) onClose() }
    }
}

/** The view as a panel at the right edge of a wide screen, as high as the screen. */
@Composable
private fun Panel(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shadowElevation = 6.dp, modifier = Modifier.width(PANEL_WIDTH).fillMaxHeight().decorating(onClose)) {
        Column(Modifier.statusBarsPadding().padding(top = 8.dp)) {
            Title(Modifier, onClose)
            content()
        }
    }
}

/** The view as a sheet over the lower part of a phone. Pulled at its head it gets larger, or goes. */
@Composable
private fun Sheet(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val screen = LocalWindowInfo.current.containerSize.height.toFloat()
    val low = screen * SHEET_SHARE
    val high = screen * SHEET_PULLED_UP
    val height = remember(screen) { Animatable(low) }
    val scope = rememberCoroutineScope()
    val motion = LocalMotion.current
    val far = with(LocalDensity.current) { 500.dp.toPx() }
    fun goTo(where: Float) {
        scope.launch { height.animateTo(where, if (motion) tween(SLIDE_MS) else snap()) }
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        shadowElevation = 12.dp,
        modifier = Modifier
            .fillMaxWidth()
            // Read where it is measured, so that pulling composes nothing.
            .layout { measurable, constraints ->
                val now = height.value.roundToInt().coerceIn(0, constraints.maxHeight)
                val placeable = measurable.measure(constraints.copy(minHeight = now, maxHeight = now))
                layout(placeable.width, now) { placeable.place(0, 0) }
            }
            .decorating(onClose),
    ) {
        Column {
            Column(
                Modifier
                    .testTag("decorateHandle")
                    .draggable(
                        rememberDraggableState { by -> scope.launch { height.snapTo((height.value - by).coerceIn(0f, high)) } },
                        Orientation.Vertical,
                        onDragStopped = { speed ->
                            val at = height.value
                            when {
                                speed > far -> if (at > low) goTo(low) else onClose()
                                speed < -far -> goTo(high)
                                at < low * 0.7f -> onClose()
                                else -> goTo(if (at > (low + high) / 2f) high else low)
                            }
                        },
                    ),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp).size(32.dp, 4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outline))
                // What a finger does with the handle, a screen reader offers by name at the title.
                Title(
                    Modifier.semantics {
                        if (height.targetValue < high) expand { goTo(high); true } else collapse { goTo(low); true }
                        dismiss { onClose(); true }
                    },
                    onClose,
                )
            }
            content()
        }
    }
}

@Composable
private fun Title(modifier: Modifier, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.decorate_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).then(modifier).semantics { heading() })
        IconButton(onClick = onClose, modifier = Modifier.testTag("decorateClose")) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColumnScope.Contents(viewModel: LibraryViewModel, shown: Decorating) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val first = remember { FocusRequester() }
    PrimaryTabRow(shown.tab.ordinal, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        DecorateTab.entries.forEach { tab ->
            val name = when (tab) {
                DecorateTab.SHELF -> R.string.decorate_tab_shelf
                DecorateTab.WALL -> R.string.decorate_tab_wall
                DecorateTab.MOOD -> R.string.decorate_tab_mood
            }
            Tab(
                selected = shown.tab == tab,
                onClick = { viewModel.decorate(tab) },
                text = { Text(stringResource(name), maxLines = 1) },
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.then(if (shown.tab == tab) Modifier.focusRequester(first) else Modifier).testTag("decorateTab_${tab.name}"),
            )
        }
    }
    // Whoever comes with a keyboard goes on from here.
    LaunchedEffect(Unit) { first.requestFocus() }
    key(shown.tab) {
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).testTag("decorateContents").padding(horizontal = SIDE)) {
            when (shown.tab) {
                DecorateTab.SHELF -> OnTheShelf(viewModel, state, shown)
                DecorateTab.WALL -> TheWall(state.settings)
                DecorateTab.MOOD -> TheMood(state.settings)
            }
            Spacer(Modifier.height(20.dp))
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}

private val SIDE = 16.dp

@Composable
private fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp).semantics { heading() })
}

// ---- on the shelf ----

/** How many things to choose from stand beside each other. */
private const val THINGS_ACROSS = 4

/** Which shelf, what stands on it, and everything that can. */
@Composable
private fun OnTheShelf(viewModel: LibraryViewModel, state: LibraryState, shown: Decorating) {
    val container = LocalContainer.current
    val names = StatusOrder.associateWith { stringResource(it.labelRes()) }
    val shelves = remember(state.all, state.shelves, state.links, names) { state.toDecorate(names) }
    if (shelves.isEmpty()) {
        Text(stringResource(R.string.library_empty_title), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 20.dp))
        return
    }
    val shelf = shelves.firstOrNull { it.key == shown.shelfKey } ?: shelves.first()
    val which = stringResource(R.string.decorate_which_shelf)
    // The shelf that is decorated can always be seen among the others.
    val chosen = remember { BringIntoViewRequester() }
    LaunchedEffect(shelf.key) { chosen.bringIntoView() }
    Heading(which)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup().semantics { contentDescription = which },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        shelves.forEach { each ->
            FilterChip(
                selected = each == shelf,
                onClick = { viewModel.decorateShelf(each.key) },
                label = { Text(each.name, maxLines = 1) },
                modifier = Modifier.then(if (each == shelf) Modifier.bringIntoViewRequester(chosen) else Modifier).testTag("decorateShelf_${each.key}"),
            )
        }
    }
    val standing = state.ornaments.filter { it.shelfKey == shelf.key }.sortedBy { it.position }
    if (standing.isEmpty()) {
        Text(
            stringResource(R.string.decorate_nothing_here),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
    standing.forEach { ornament ->
        key(ornament.id) {
            StandingThing(
                ornament, shelf.books,
                onMove = { to ->
                    container.launch { container.library.moveOrnament(ornament, to) }
                    viewModel.lookAt(shelf.key, to)
                },
                onRemove = { container.launch { container.library.deleteOrnament(ornament.id) } },
            )
        }
    }
    Heading(stringResource(R.string.ornament_add))
    OrnamentKind.entries.chunked(THINGS_ACROSS).forEach { row ->
        Row(Modifier.fillMaxWidth()) {
            row.forEach { kind ->
                val name = stringResource(kind.labelRes())
                Box(
                    Modifier
                        .weight(1f)
                        .height(78.dp)
                        .clip(RoundedCornerShape(12.dp))
                        // A new thing goes to the end of the shelf, where it is seen to appear, and can be moved from there.
                        .clickable(onClickLabel = stringResource(R.string.ornament_add), role = Role.Button) {
                            container.launch { container.library.addOrnament(shelf.key, kind, shelf.books) }
                            viewModel.lookAt(shelf.key, shelf.books)
                        }
                        .semantics { contentDescription = name }
                        .testTag("addOrnament_${kind.name}")
                        .padding(bottom = 6.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    OrnamentPicture(kind, scale = 0.75f)
                }
            }
            repeat(THINGS_ACROSS - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** A thing on the shelf: its picture, its name, where it stands, and the ways to move it or put it away. [books] stand on the shelf. */
@Composable
private fun StandingThing(ornament: Ornament, books: Int, onMove: (Int) -> Unit, onRemove: () -> Unit) {
    val name = stringResource(ornament.kind.labelRes())
    val at = ornament.position.coerceIn(0, books)
    Row(Modifier.fillMaxWidth().padding(top = 4.dp).testTag("ornamentRow"), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(44.dp).height(48.dp), contentAlignment = Alignment.Center) { OrnamentPicture(ornament.kind, scale = 0.5f) }
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            Text(
                if (at == 0) stringResource(R.string.ornament_at_start) else pluralStringResource(R.plurals.ornament_after, at, at),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // Each button says what it is about, there is one of each in every row.
        IconButton(onClick = { onMove(at - 1) }, enabled = at > 0, modifier = Modifier.testTag("moveLeft")) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "$name: ${stringResource(R.string.ornament_move_left)}")
        }
        IconButton(onClick = { onMove(at + 1) }, enabled = at < books, modifier = Modifier.testTag("moveRight")) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "$name: ${stringResource(R.string.ornament_move_right)}")
        }
        IconButton(onClick = onRemove, modifier = Modifier.testTag("removeOrnament")) {
            Icon(Icons.Rounded.Delete, contentDescription = "$name: ${stringResource(R.string.action_delete)}")
        }
    }
}

// ---- the wall ----

/** What hangs or stands behind the shelves, and the colour of a wallpaper. */
@Composable
private fun TheWall(settings: Settings) {
    val container = LocalContainer.current
    val theme = presetFor(settings.theme, isSystemInDarkTheme(), settings.customThemes)
    val colour = wallFor(settings.wallpaper, theme)
    val chosen = WallKind.of(settings.wall)
    val name = stringResource(R.string.decorate_tab_wall)
    @Composable
    fun kinds(paper: Boolean) = WallKind.entries.filter { it.paper == paper }.chunked(WALLS_ACROSS).forEach { row ->
        Row(Modifier.fillMaxWidth()) {
            row.forEach { kind ->
                WallSwatch(kind, colour, stringResource(kind.label), chosen == kind, KIND_SIDE, "wall_${kind.key}", Modifier.weight(1f)) { container.launch { container.settings.setWall(kind.key) } }
            }
            repeat(WALLS_ACROSS - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    // Two headings, but one choice out of all of them.
    Column(Modifier.selectableGroup().semantics { contentDescription = name }.testTag("wallRow")) {
        Heading(stringResource(R.string.wall_papers))
        kinds(paper = true)
        Heading(stringResource(R.string.wall_others))
        kinds(paper = false)
    }
    if (chosen.paper) {
        Heading(stringResource(R.string.wall_colour))
        WallpaperPicker(
            Wall.of(settings.wallpaper), theme.wall, stringResource(R.string.wall_colour), kind = chosen,
            onPick = { wall -> container.launch { container.settings.setWallpaper(wall?.key.orEmpty()) } },
        )
    }
}

private const val WALLS_ACROSS = 4

// ---- the mood ----

/** The theme, what moves, which books show their front, and the festive season while there is one. */
@Composable
private fun TheMood(settings: Settings) {
    val container = LocalContainer.current
    val title = stringResource(R.string.settings_theme)
    val system = stringResource(R.string.settings_theme_system)
    val dark = isSystemInDarkTheme()
    Heading(title)
    val themes = listOf(presetFor(Settings.THEME_SYSTEM, dark).copy(key = Settings.THEME_SYSTEM, name = system)) + ThemePresets + settings.customThemes.map { it.toPreset() }
    // It begins where the chosen one can be seen.
    val before = with(LocalDensity.current) { (THEME_STEP * (themes.indexOfFirst { it.key == settings.theme } - 2).coerceAtLeast(0)).toPx().roundToInt() }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState(before)).selectableGroup().semantics { contentDescription = title }.testTag("moodThemes"),
        horizontalArrangement = Arrangement.spacedBy(THEME_STEP - THEME_SIDE),
    ) {
        themes.forEach { theme -> ThemeDot(theme, settings.theme == theme.key) { container.launch { container.settings.setTheme(theme.key) } } }
    }
    Text(themes.firstOrNull { it.key == settings.theme }?.name ?: system, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp).testTag("moodTheme"))
    ToggleRow(stringResource(R.string.settings_motion_switch), stringResource(R.string.settings_motion_hint), settings.motion, "motion") {
        container.launch { container.settings.setMotion(it) }
    }
    ToggleRow(stringResource(R.string.settings_face_out_reading), stringResource(R.string.settings_face_out_reading_hint), settings.faceOutReading, "faceOutReading") {
        container.launch { container.settings.setFaceOutReading(it) }
    }
    // Only while there is something to switch: the rest of the year it would be a switch that does nothing.
    if (FestiveSeason.contains(container.calendarDay())) {
        ToggleRow(stringResource(R.string.settings_festive), stringResource(R.string.settings_festive_hint), settings.festive, "festive") {
            container.launch { container.settings.setFestive(it) }
        }
    }
}

private val THEME_SIDE = 48.dp
private val THEME_STEP = 52.dp

/** A theme as a small round swatch: its background, and in it a dot in its accent colour. */
@Composable
private fun ThemeDot(theme: ThemePreset, selected: Boolean, onClick: () -> Unit) {
    val ring = MaterialTheme.colorScheme.primary
    val quiet = MaterialTheme.colorScheme.outlineVariant
    Box(
        Modifier
            .size(THEME_SIDE)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = theme.name }
            .testTag("mood_${theme.key}"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(38.dp)
                .border(if (selected) 3.dp else 1.dp, if (selected) ring else quiet, CircleShape)
                .padding(if (selected) 5.dp else 1.dp)
                .clip(CircleShape)
                .background(theme.background)
                .drawBehind { drawCircle(theme.accent, size.minDimension * 0.24f) },
        )
    }
}
