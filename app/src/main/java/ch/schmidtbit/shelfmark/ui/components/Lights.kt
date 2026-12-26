package ch.schmidtbit.shelfmark.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import ch.schmidtbit.shelfmark.ui.theme.LocalWall
import ch.schmidtbit.shelfmark.util.FestivePhase
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

// The lights of a compartment, laid over it when it is finished. Every light that changes its
// strength by itself has a layer of its own: the lamps and the screen of the old computer
// together, each candle, each group of fairy lights, each burst of the fireworks. In the layer is
// what the light does to every surface (see LightWork.kt), put in perspective once and again only
// when the shelves scroll. A flame that flickers changes the strength of its layer: nothing is
// composed, worked out or drawn again for it.

/** How long a light takes to come up once its pictures are there. */
private const val FADE_IN_MS = 200

/** The light of a burst is soft on everything, and there may be three: its layer is half as fine. */
private const val COARSE_BURST = 2f

/** All lights of the compartment at [place]. [boardAbove]: another board is over it, whose fairy lights reach into it. */
@Composable
internal fun Lights(place: Place, boardAbove: Boolean) {
    val row = place.row
    val wallDark = LocalWall.current.dark
    val show = LocalFireworks.current
    val bulbs = festivePhase() == FestivePhase.CHRISTMAS
    val lit = row?.lit.orEmpty()
    if (lit.isEmpty() && show == null && !bulbs) return
    val counts = lampsCount(wallDark, show != null)
    val still = show?.still == true
    if (show != null) {
        DisposableEffect(show, place) {
            show.rooms += place
            onDispose { show.rooms -= place }
        }
    }
    // What never changes its strength is one light.
    val steady = remember(row) { lit.filter { !row!!.flame(it) } }
    if (steady.isNotEmpty()) {
        val sources: (LightRoom) -> List<LightSource> = remember(row, counts) { { room -> steady.map { row!!.lamp(it, room.floor, counts) } } }
        LightLayer(place, LocalLightUp.current, sources)
    }
    lit.filter { row!!.flame(it) }.forEach { at ->
        val sources: (LightRoom) -> List<LightSource> = remember(row, at, counts) { { room -> listOf(row!!.lamp(at, room.floor, counts * FLICKER_MAX)) } }
        LightLayer(place, strengthOf(row!!, at), sources)
    }
    if (bulbs) repeat(BULB_GROUPS) { group ->
        val number = place.number
        val sources: (LightRoom) -> List<LightSource> = remember(number, group, boardAbove, counts) {
            { room -> bulbLights(number, group, room.width, room.floor, counts) + if (boardAbove) bulbLights(number - 1, group, room.width, -BOARD_FRONT_DP, counts) else emptyList() }
        }
        LightLayer(place, twinkleOf(group), sources)
    }
    if (show == null) return
    if (still) {
        LightLayer(place, LocalLightUp.current, remember(show) { { room -> show.standing(room) } }, Behind(show.onWall[0]) { null })
    } else {
        repeat(MAX_BURSTS) { slot ->
            val sources: (LightRoom) -> List<LightSource> = remember(show, slot) { { room -> show.at(slot)?.lights(room).orEmpty() } }
            LightLayer(place, remember(show, slot) { { show.strength(slot) } }, sources, Behind(show.onWall[slot]) { show.at(slot) })
        }
    }
}

/** The room a light is in: a compartment so [width], with its [floor] so far down, that begins so far [below] the crown. In dp. */
@Immutable
internal class LightRoom(val width: Float, val floor: Float, val below: Float)

/** What a light of the fireworks is besides: the stars burn in front of the wall, so what lights the wall goes to [wall], to be drawn under them, and the [burst] itself waits for its light. */
private class Behind(val wall: MutableMap<Place, LightSet>, val burst: () -> Burst?)

/**
 * One light, or several of the same strength, in the compartment at [place]: [sources] says where
 * they are in it. Their pictures are
 * worked out away from the main thread when the compartment or a light has changed, and come up as
 * soon as they are there. [strength] is asked in the layer's own block. A burst of the [fireworks] is
 * announced before it begins, so its pictures are ready by then.
 */
@Composable
private fun LightLayer(place: Place, strength: () -> Float, sources: (LightRoom) -> List<LightSource>, fireworks: Behind? = null) {
    val resources = LocalContext.current.resources
    val fonts = LocalFontFamilyResolver.current
    val density = LocalDensity.current.density
    val wall = LocalWall.current
    val pace = LocalPace.current
    val workshop = remember(resources, fonts) { LightWorkshop(resources, fonts) }
    val set = remember { mutableStateOf<LightSet?>(null) }
    val fade = remember { Animatable(0f) }
    LaunchedEffect(place, sources, wall, density) {
        val sight = place.sight
        snapshotFlow {
            // Only what changes the light: where the compartment is on the screen does not.
            val width = sight.width / density
            val floor = sight.height / density - BOARD_FRONT_DP
            if (width <= 0f || floor <= 0f) return@snapshotFlow null
            val below = place.below(density)
            val lights = sources(LightRoom(width, floor, below))
            if (lights.isEmpty()) return@snapshotFlow null
            LightOrder(
                place.row, width, floor, wall, wallAt = (sight.wallAt(below, floor, density) * 4f).roundToInt() / 4f, place.number, lights, density,
                glints = pace.glints,
            )
        }.distinctUntilChanged().collectLatest { order ->
            if (order == null) {
                set.value = null
                fireworks?.wall?.remove(place)
                return@collectLatest
            }
            val coming = fireworks?.burst?.invoke()
            val known = LightCabinet[order]
            if (known == null) coming?.waitFor()
            val made = try {
                known ?: workshop.work(order, keep = coming == null)
            } finally {
                if (known == null) coming?.isThere()
            }
            val fresh = set.value == null && known == null && coming == null
            if (!fresh) fade.snapTo(1f) else fade.snapTo(0f)
            set.value = made
            fireworks?.wall?.put(place, made)
            if (fresh) fade.animateTo(1f, tween(FADE_IN_MS))
        }
    }
    val silhouettes = rememberSilhouettes(place.row)
    val drawing = remember(place.row) { arrayOfNulls<LightDrawing>(1) }
    if (fireworks != null) DisposableEffect(place, fireworks.wall) { onDispose { fireworks.wall.remove(place) } }
    val coarse = if (fireworks != null) COARSE_BURST else 1f
    Spacer(
        Modifier
            .lightLayer(coarse) { if (set.value == null) 0f else fade.value * strength() }
            .drawBehind {
                val lit = set.value ?: return@drawBehind
                ShelfStats.lightsDrawn++
                val sight = place.sight
                val width = sight.width / density
                val height = sight.height / density
                val put = drawing[0]?.takeIf { it.fits(width, height) } ?: LightDrawing(place.row, width, height).also { drawing[0] = it }
                scale(size.width / sight.width, size.height / sight.height, Offset.Zero) {
                    inDp { put.draw(it, sight.eye(height - BOARD_FRONT_DP, density), lit, wall = fireworks == null, silhouettes, place.pulled) }
                }
            },
    )
}

/**
 * Lays what it holds over everything below it as light: a layer of its own, as large as its place
 * but [coarse] times less fine, that brightens what is there. When [strength] changes, the layer
 * changes its alpha and nothing else happens.
 */
private fun Modifier.lightLayer(coarse: Float, strength: () -> Float): Modifier = layout { measurable, constraints ->
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val small = measurable.measure(Constraints.fixed(ceil(width / coarse).toInt().coerceAtLeast(1), ceil(height / coarse).toInt().coerceAtLeast(1)))
    layout(width, height) {
        small.placeWithLayer(0, 0) {
            ShelfStats.strengthsSet++
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = width.toFloat() / small.width
            scaleY = height.toFloat() / small.height
            alpha = (strength() * LightMix.here.share).coerceIn(0f, 1f)
            blendMode = LightMix.here.blend
            colorFilter = LightMix.here.filter
            compositingStrategy = CompositingStrategy.Offscreen
            clip = true
        }
    }
}

// ---- the flames ----

/** The picture loop of a flame: 4 by 4 frames, drawn [FLAME_W] by [FLAME_H] with its foot on the wick, twelve a second. */
private const val FLAME_ROW = 4
private const val FLAME_FRAMES = FLAME_ROW * FLAME_ROW
private const val FLAME_FPS = 12f
private const val FLAME_W = 12f
private const val FLAME_H = 22f

/** The frame a flame begins with, and the one that stands still. */
private const val FLAME_FIRST = 5

/** The flames of the candles in the row at [place], in front of everything they light, each with a small halo around it. */
@Composable
internal fun BoxScope.Flames(place: Place) {
    val row = place.row ?: return
    val candles = row.lit.filter { row.flame(it) }
    if (candles.isEmpty()) return
    val resources = LocalContext.current.resources
    val sheet = remember(resources) { flameSheet(resources) }
    val time = LocalShelfTime.current
    val motion = LocalMotion.current
    candles.forEach { at ->
        val strength = strengthOf(row, at)
        val candle = row.lamp(at, 0f, 1f)
        Canvas(Modifier.matchParentSize().graphicsLayer()) {
            val side = sheet.width / FLAME_ROW
            val high = sheet.height / FLAME_ROW
            val floor = size.height / density - BOARD_FRONT_DP
            val foot = Offset(candle.x, floor + candle.y + LIGHT_HIGHER_DP - place.lift(density)) * density
            val now = strength()
            val halo = foot - Offset(0f, 7f * density)
            drawCircle(
                Brush.radialGradient(
                    0f to Color(255, 170, 80).copy(alpha = 0.40f), 0.35f to Color(255, 130, 50).copy(alpha = 0.12f), 1f to Color(255, 120, 40).copy(alpha = 0f),
                    center = halo, radius = 34f * density,
                ),
                34f * density, halo, alpha = (now * FLICKER_MAX).coerceIn(0f, 1f), blendMode = BlendMode.Plus,
            )
            val t = if (motion) time() * FLAME_FPS else 0f
            val frame = floor(t).toInt()
            val between = t - floor(t)
            fun flame(n: Int, alpha: Float) {
                if (alpha <= 0f) return
                val i = (n + FLAME_FIRST).mod(FLAME_FRAMES)
                drawImage(
                    sheet, IntOffset(i % FLAME_ROW * side, i / FLAME_ROW * high), IntSize(side, high),
                    IntOffset((foot.x - FLAME_W / 2f * density).roundToInt(), (foot.y - 19f * density).roundToInt()),
                    IntSize((FLAME_W * density).roundToInt(), (FLAME_H * density).roundToInt()),
                    alpha = (alpha * now * FLICKER_MAX).coerceIn(0f, 1f), blendMode = BlendMode.Plus,
                )
            }
            flame(frame, 1f - between)
            flame(frame + 1, between)
        }
    }
}
