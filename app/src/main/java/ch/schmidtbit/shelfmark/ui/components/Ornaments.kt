package ch.schmidtbit.shelfmark.ui.components

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import ch.schmidtbit.shelfmark.ui.theme.LocalWall
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// Little things that stand between the books. Each is a picture rendered once per direction of
// light (tools/render/ornaments.py): how it looks in the light of the room, lit from the left, from
// the right and from behind, and for a light of its own how it lights itself. The picture of the
// room is drawn, and the light that falls on it is added in the colour of the light. A few are
// alive: the flame and the cursor, the steam over the tea, the cat, the clock, and the sand while
// somebody is reading. Measures are in dp.

/**
 * An ornament: its box on the shelf, [width] by [height], where its picture sits in it ([at] and
 * [size]), the pictures, and the points on it that live, all from ornaments.json.
 */
internal class OrnamentSpec(
    val width: Float, val height: Float, val at: Offset, val size: Size,
    @DrawableRes val room: Int, @DrawableRes val left: Int, @DrawableRes val right: Int, @DrawableRes val back: Int,
    /** How it lights itself, for one that gives light. */
    @DrawableRes val own: Int? = null,
    val flame: Offset = Offset.Unspecified,
    val bulb: Offset = Offset.Unspecified,
    val screen: Offset = Offset.Unspecified,
    val cursor: Rect = Rect.Zero,
    val steam: Offset = Offset.Unspecified,
    val dial: Offset = Offset.Unspecified, val radius: Float = 0f,
    /** The falling sand: at x, from y, to y. */
    val sand: FloatArray? = null,
)

private fun specOf(kind: OrnamentKind): OrnamentSpec = when (kind) {
    OrnamentKind.PLANT -> OrnamentSpec(
        46f, 78f, Offset(8.5f, 4.25f), Size(29f, 76f),
        R.drawable.orn_plant_room, R.drawable.orn_plant_left, R.drawable.orn_plant_right, R.drawable.orn_plant_back,
    )
    OrnamentKind.CACTUS -> OrnamentSpec(
        36f, 68f, Offset(3.25f, 1f), Size(29.5f, 68.75f),
        R.drawable.orn_cactus_room, R.drawable.orn_cactus_left, R.drawable.orn_cactus_right, R.drawable.orn_cactus_back,
    )
    OrnamentKind.CANDLE -> OrnamentSpec(
        22f, 58f, Offset(-0.5f, 13.75f), Size(22.75f, 45.5f),
        R.drawable.orn_candle_room, R.drawable.orn_candle_left, R.drawable.orn_candle_right, R.drawable.orn_candle_back,
        own = R.drawable.orn_candle_self,
        flame = Offset(11.5f, 15.1f),
    )
    OrnamentKind.MUG -> OrnamentSpec(
        42f, 40f, Offset(0.25f, 0f), Size(41.75f, 42f),
        R.drawable.orn_mug_room, R.drawable.orn_mug_left, R.drawable.orn_mug_right, R.drawable.orn_mug_back,
        steam = Offset(15.8f, 6.1f),
    )
    OrnamentKind.VASE -> OrnamentSpec(
        36f, 84f, Offset(2.5f, 1f), Size(31f, 84.25f),
        R.drawable.orn_vase_room, R.drawable.orn_vase_left, R.drawable.orn_vase_right, R.drawable.orn_vase_back,
    )
    OrnamentKind.LAMP -> OrnamentSpec(
        48f, 92f, Offset(-0.5f, 1f), Size(49f, 93f),
        R.drawable.orn_lamp_room, R.drawable.orn_lamp_left, R.drawable.orn_lamp_right, R.drawable.orn_lamp_back,
        own = R.drawable.orn_lamp_self,
        bulb = Offset(24f, 33.1f),
    )
    OrnamentKind.GLOBE -> OrnamentSpec(
        46f, 70f, Offset(3f, 2.25f), Size(42.25f, 69.75f),
        R.drawable.orn_globe_room, R.drawable.orn_globe_left, R.drawable.orn_globe_right, R.drawable.orn_globe_back,
    )
    OrnamentKind.CLOCK -> OrnamentSpec(
        44f, 50f, Offset(0f, 1.5f), Size(44f, 50f),
        R.drawable.orn_clock_room, R.drawable.orn_clock_left, R.drawable.orn_clock_right, R.drawable.orn_clock_back,
        dial = Offset(22f, 22.4f), radius = 13.6f,
    )
    OrnamentKind.TROPHY -> OrnamentSpec(
        42f, 72f, Offset(0f, -1.5f), Size(42f, 75.75f),
        R.drawable.orn_trophy_room, R.drawable.orn_trophy_left, R.drawable.orn_trophy_right, R.drawable.orn_trophy_back,
    )
    OrnamentKind.FRAME -> OrnamentSpec(
        50f, 62f, Offset(0f, 0.5f), Size(50f, 62f),
        R.drawable.orn_frame_room, R.drawable.orn_frame_left, R.drawable.orn_frame_right, R.drawable.orn_frame_back,
    )
    OrnamentKind.PUMPKIN -> OrnamentSpec(
        52f, 42f, Offset(0.25f, -0.5f), Size(52f, 44.25f),
        R.drawable.orn_pumpkin_room, R.drawable.orn_pumpkin_left, R.drawable.orn_pumpkin_right, R.drawable.orn_pumpkin_back,
    )
    OrnamentKind.BOOKEND -> OrnamentSpec(
        28f, 74f, Offset(-0.25f, -0.5f), Size(28.5f, 76f),
        R.drawable.orn_bookend_room, R.drawable.orn_bookend_left, R.drawable.orn_bookend_right, R.drawable.orn_bookend_back,
    )
    OrnamentKind.CAT -> OrnamentSpec(
        74f, 40f, Offset(2.5f, 4.75f), Size(76f, 38.5f),
        R.drawable.orn_cat_room, R.drawable.orn_cat_left, R.drawable.orn_cat_right, R.drawable.orn_cat_back,
    )
    OrnamentKind.BOOKSTACK -> OrnamentSpec(
        64f, 44f, Offset(0.75f, 0.5f), Size(62.75f, 46.75f),
        R.drawable.orn_bookstack_room, R.drawable.orn_bookstack_left, R.drawable.orn_bookstack_right, R.drawable.orn_bookstack_back,
    )
    OrnamentKind.HOURGLASS -> OrnamentSpec(
        26f, 50f, Offset(0f, -1.5f), Size(26f, 53.5f),
        R.drawable.orn_hourglass_room, R.drawable.orn_hourglass_left, R.drawable.orn_hourglass_right, R.drawable.orn_hourglass_back,
        sand = floatArrayOf(13f, 25.2f, 35.02f),
    )
    OrnamentKind.GLASSES -> OrnamentSpec(
        48f, 22f, Offset(0f, -0.25f), Size(48f, 22.25f),
        R.drawable.orn_glasses_room, R.drawable.orn_glasses_left, R.drawable.orn_glasses_right, R.drawable.orn_glasses_back,
    )
    OrnamentKind.CARDBOX -> OrnamentSpec(
        54f, 38f, Offset(-0.5f, 1.75f), Size(55f, 38.75f),
        R.drawable.orn_cardbox_room, R.drawable.orn_cardbox_left, R.drawable.orn_cardbox_right, R.drawable.orn_cardbox_back,
    )
    OrnamentKind.COMPUTER -> OrnamentSpec(
        58f, 54f, Offset(0.75f, 1.25f), Size(56.5f, 57.5f),
        R.drawable.orn_computer_room, R.drawable.orn_computer_left, R.drawable.orn_computer_right, R.drawable.orn_computer_back,
        own = R.drawable.orn_computer_self,
        screen = Offset(29f, 25.21f),
        cursor = Rect(Offset(16.18f, 33.47f), Size(1.7f, 2.9f)),
    )
    OrnamentKind.CRANE -> OrnamentSpec(
        44f, 38f, Offset(2f, 5.25f), Size(40.75f, 33f),
        R.drawable.orn_crane_room, R.drawable.orn_crane_left, R.drawable.orn_crane_right, R.drawable.orn_crane_back,
    )
    OrnamentKind.CRYSTAL -> OrnamentSpec(
        42f, 34f, Offset(0.5f, 2f), Size(43.5f, 34f),
        R.drawable.orn_crystal_room, R.drawable.orn_crystal_left, R.drawable.orn_crystal_right, R.drawable.orn_crystal_back,
    )
}

private val Specs: Map<OrnamentKind, OrnamentSpec> = OrnamentKind.entries.associateWith(::specOf)

internal fun ornamentSpec(kind: OrnamentKind): OrnamentSpec = Specs.getValue(kind)

/** Width and height of an ornament in dp. They are sized to sit among book spines. */
fun ornamentSize(kind: OrnamentKind): Pair<Float, Float> = ornamentSpec(kind).let { it.width to it.height }

/** The name of an ornament. */
fun OrnamentKind.labelRes(): Int = when (this) {
    OrnamentKind.PLANT -> R.string.ornament_plant
    OrnamentKind.CACTUS -> R.string.ornament_cactus
    OrnamentKind.CANDLE -> R.string.ornament_candle
    OrnamentKind.MUG -> R.string.ornament_mug
    OrnamentKind.VASE -> R.string.ornament_vase
    OrnamentKind.LAMP -> R.string.ornament_lamp
    OrnamentKind.GLOBE -> R.string.ornament_globe
    OrnamentKind.CLOCK -> R.string.ornament_clock
    OrnamentKind.TROPHY -> R.string.ornament_trophy
    OrnamentKind.FRAME -> R.string.ornament_frame
    OrnamentKind.PUMPKIN -> R.string.ornament_pumpkin
    OrnamentKind.BOOKEND -> R.string.ornament_bookend
    OrnamentKind.CAT -> R.string.ornament_cat
    OrnamentKind.BOOKSTACK -> R.string.ornament_bookstack
    OrnamentKind.HOURGLASS -> R.string.ornament_hourglass
    OrnamentKind.GLASSES -> R.string.ornament_glasses
    OrnamentKind.CARDBOX -> R.string.ornament_cardbox
    OrnamentKind.COMPUTER -> R.string.ornament_computer
    OrnamentKind.CRANE -> R.string.ornament_crane
    OrnamentKind.CRYSTAL -> R.string.ornament_crystal
}

// ---- the pictures ----

/** The light an ornament is pictured in. */
internal enum class Pass { ROOM, LEFT, RIGHT, BACK, SELF }

@DrawableRes
private fun OrnamentSpec.picture(pass: Pass): Int = when (pass) {
    Pass.ROOM -> room
    Pass.LEFT -> left
    Pass.RIGHT -> right
    Pass.BACK -> back
    Pass.SELF -> own ?: room
}

/** Where a picture sits in the box of its ornament, in whole pixels, drawn [px] pixels to the dp. */
internal fun OrnamentSpec.corner(px: Float) = IntOffset((at.x * px).roundToInt(), (at.y * px).roundToInt())
internal fun OrnamentSpec.pixels(px: Float) = IntSize((size.width * px).roundToInt().coerceAtLeast(1), (size.height * px).roundToInt().coerceAtLeast(1))

/**
 * The pictures of the ornaments, decoded when one is put on a shelf, at the size it is drawn at,
 * and kept while they are in use, up to [KEEP_BYTES]: fifty or so on a phone.
 */
internal object OrnamentPictures {
    private const val KEEP_BYTES = 6 * 1024 * 1024

    private data class Key(@param:DrawableRes val picture: Int, val size: IntSize)

    private val kept = object : LruCache<Key, ImageBitmap>(KEEP_BYTES) {
        override fun sizeOf(key: Key, value: ImageBitmap) = value.width * value.height * 4
    }

    /** What was decoded since the last [forget], for the tests. */
    val decoded: MutableSet<Pair<OrnamentKind, Pass>> = java.util.Collections.synchronizedSet(LinkedHashSet())

    /** The picture of [kind] in the light of [pass], [px] pixels to the dp. */
    fun get(resources: Resources, kind: OrnamentKind, pass: Pass, px: Float): ImageBitmap {
        val spec = ornamentSpec(kind)
        val key = Key(spec.picture(pass), spec.pixels(px))
        synchronized(kept) { kept[key] }?.let { return it }
        decoded += kind to pass
        val image = decode(resources, key.picture, key.size)
        return synchronized(kept) { kept[key] ?: image.also { kept.put(key, it) } }
    }

    fun forget() {
        synchronized(kept) { kept.evictAll() }
        decoded.clear()
    }

    private fun decode(resources: Resources, @DrawableRes picture: Int, size: IntSize): ImageBitmap {
        val options = BitmapFactory.Options().apply {
            inScaled = false
            // Four pixels to the dp as they come: for something half as large, half of them are read.
            inJustDecodeBounds = true
            BitmapFactory.decodeResource(resources, picture, this)
            inSampleSize = if (outWidth >= 2 * size.width) 2 else 1
            inJustDecodeBounds = false
        }
        val whole = BitmapFactory.decodeResource(resources, picture, options)
        if (whole.width == size.width && whole.height == size.height) return whole.asImageBitmap()
        return Bitmap.createScaledBitmap(whole, size.width, size.height, true).also { if (it !== whole) whole.recycle() }.asImageBitmap()
    }

    /**
     * Decodes what the ornaments of a shelf need before they are scrolled to: away from the main
     * thread, so that no frame waits for it. [lights]: which of them have a light in their row.
     */
    fun prepare(resources: Resources, kinds: Set<OrnamentKind>, lights: Set<OrnamentKind>, night: Boolean, px: Float) {
        kinds.forEach { kind ->
            get(resources, kind, Pass.ROOM, px)
            if (ornamentSpec(kind).own != null) get(resources, kind, Pass.SELF, px)
            if (kind in lights || night) {
                get(resources, kind, Pass.LEFT, px)
                get(resources, kind, Pass.RIGHT, px)
            }
            if (night) get(resources, kind, Pass.BACK, px)
        }
    }
}

@Composable
private fun rememberPicture(kind: OrnamentKind, pass: Pass, px: Float): ImageBitmap {
    val resources = LocalContext.current.resources
    return remember(kind, pass, px, resources) { OrnamentPictures.get(resources, kind, pass, px) }
}

/** Dims a picture to a room [room] bright, as the veil of the night over the books does. */
internal fun roomFilter(room: Float): ColorFilter? {
    if (room >= 1f) return null
    val veil = (1f - room) * 255f
    return ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                room, 0f, 0f, 0f, Night.red * veil,
                0f, room, 0f, 0f, Night.green * veil,
                0f, 0f, room, 0f, Night.blue * veil,
                0f, 0f, 0f, 1f, 0f,
            ),
        ),
    )
}

// ---- one ornament ----

/** Whether a reading session is running: then the sand in the hourglass does too. */
val LocalReadingSession = staticCompositionLocalOf { false }

/** A light that shines on itself does it in this colour: the shade of a lamp less than the wax of a candle, a screen as it is. */
private fun ownLight(kind: OrnamentKind): LightColour = when (kind) {
    OrnamentKind.LAMP -> LightColour(0.62f, 0.56f, 0.46f)
    OrnamentKind.CANDLE -> LightColour(1f, 0.92f, 0.8f)
    else -> LightColour(1f, 1f, 1f)
}

/** In daylight a lamp hardly lights itself, half as much. A screen can still be read. */
private const val OWN_IN_DAYLIGHT = 0.5f

/**
 * Draws an ornament. In the bookcase ([index] is its place in the row, see [LocalPlace]) it stands in
 * the light of the room and takes the light that falls on it from the side it comes from.
 */
@Composable
fun OrnamentView(kind: OrnamentKind, modifier: Modifier = Modifier, scale: Float = 1f, index: Int = -1) {
    SideEffect { ShelfStats.composed++ }
    val spec = ornamentSpec(kind)
    val px = LocalDensity.current.density * scale
    val place = LocalPlace.current.takeIf { index >= 0 }
    val row = place?.row
    val item = row?.items?.getOrNull(index)
    val room = if (place == null) 1f else roomLight()
    val counts = if (place == null) 1f else lampsCount(LocalWall.current.dark, isNight())
    val picture = rememberPicture(kind, Pass.ROOM, px)
    val veil = remember(room) { roomFilter(room) }
    val corner = spec.corner(px)
    Box(modifier.size((spec.width * scale).dp, (spec.height * scale).dp)) {
        // A layer of its own: a moving ornament repaints itself, not the bookcase it stands in.
        Box(Modifier.matchParentSize().then(if (kind == OrnamentKind.CAT) breath() else Modifier.graphicsLayer())) {
            Spacer(Modifier.matchParentSize().drawBehind { drawImage(picture, dstOffset = corner, colorFilter = veil) })
            if (spec.own != null) {
                // It lights itself, standing in a row or by itself.
                val alone = remember(kind) { LitRow(listOf(Standing(0f, spec.width, spec.height, kind)), 0f) }
                val strength = if (row != null) strengthOf(row, index) else strengthOf(alone, 0)
                val share = if (counts < 1f && kind != OrnamentKind.COMPUTER) OWN_IN_DAYLIGHT else 1f
                LitPicture(kind, px, strength, listOf(Pass.SELF to ownLight(kind).tint(share)))
            }
            if (place != null && item != null) {
                // The lamps of its row, each from its side, where no book stands between.
                row.lit.forEach { at ->
                    val lamp = row.lamp(at, 0f, counts)
                    if (at == index || row.hides(lamp.x, item)) return@forEach
                    val light = lightOn(item, lamp)
                    if (light < 0.01f) return@forEach
                    LitPicture(kind, px, strengthOf(row, at), listOf((if (lamp.x < item.middle) Pass.LEFT else Pass.RIGHT) to lamp.colour.tint(light)))
                }
                LocalFireworks.current?.let { show ->
                    if (show.still) StillBurstsOn(kind, px, item, place, show) else repeat(MAX_BURSTS) { BurstOn(kind, px, item, place, show, it) }
                }
            }
            when (kind) {
                OrnamentKind.CLOCK -> Hands(spec, px, room)
                OrnamentKind.COMPUTER -> Cursor(spec, px)
                OrnamentKind.HOURGLASS -> if (LocalReadingSession.current) Sand(spec, px, room)
                else -> Unit
            }
        }
        if (kind == OrnamentKind.MUG) {
            val near = if (row == null || item == null) 0f else row.lit.maxOfOrNull { row.lamp(it, 0f, counts).let { lamp -> if (row.hides(lamp.x, item)) 0f else lightOn(item, lamp) } } ?: 0f
            Steam(spec, px, near, room)
        }
    }
}

/** Only the picture of an ornament, to choose it by: decoded away from the main thread, its place is empty until it is there. */
@Composable
fun OrnamentPicture(kind: OrnamentKind, modifier: Modifier = Modifier, scale: Float = 1f) {
    val spec = ornamentSpec(kind)
    val px = LocalDensity.current.density * scale
    val resources = LocalContext.current.resources
    val picture by produceState<ImageBitmap?>(null, kind, px, resources) { value = withContext(Dispatchers.Default) { OrnamentPictures.get(resources, kind, Pass.ROOM, px) } }
    val corner = spec.corner(px)
    Spacer(modifier.size((spec.width * scale).dp, (spec.height * scale).dp).drawBehind { picture?.let { drawImage(it, dstOffset = corner) } })
}

/**
 * The light on an ornament, added to its picture: [passes] are the sides it comes from, each in
 * its colour. Drawn once into a layer, whose strength then follows [strength].
 */
@Composable
private fun BoxScope.LitPicture(kind: OrnamentKind, px: Float, strength: () -> Float, passes: List<Pair<Pass, Color>>) {
    val pictures = passes.map { (pass, _) -> rememberPicture(kind, pass, px) }
    PictureLayer(ornamentSpec(kind), px, strength) {
        passes.forEachIndexed { i, (_, colour) -> drawImage(pictures[i], colorFilter = ColorFilter.tint(colour, BlendMode.Modulate), blendMode = BlendMode.Plus) }
    }
}

/** How much of a burst at [light] an ornament [item] on a floor at [floor] gets, by how far away it is. */
internal fun burstOn(item: Standing, light: LightSource, floor: Float): Float =
    falloff((hypot(item.middle - light.x, floor - item.h / 2f - light.y) - 30f).coerceAtLeast(0f), 170f)

/** The light of the burst in [slot] on an ornament: from behind, and some from its side. */
@Composable
private fun BoxScope.BurstOn(kind: OrnamentKind, px: Float, item: Standing, place: Place, show: FireworkShow, slot: Int) {
    val back = rememberPicture(kind, Pass.BACK, px)
    val left = rememberPicture(kind, Pass.LEFT, px)
    val right = rememberPicture(kind, Pass.RIGHT, px)
    val screen = LocalDensity.current.density
    val strength = remember(show, slot) { { show.strengthOnThings(slot) } }
    PictureLayer(ornamentSpec(kind), px, strength) {
        val burst = show.at(slot) ?: return@PictureLayer
        val floor = place.floor(screen)
        val light = burst.lights(LightRoom(0f, floor, place.below(screen))).firstOrNull() ?: return@PictureLayer
        burst(light.colour, burstOn(item, light, floor), light.x < item.middle, back, left, right)
    }
}

/** The light of the bursts that stand still on an ornament. */
@Composable
private fun BoxScope.StillBurstsOn(kind: OrnamentKind, px: Float, item: Standing, place: Place, show: FireworkShow) {
    val back = rememberPicture(kind, Pass.BACK, px)
    val left = rememberPicture(kind, Pass.LEFT, px)
    val right = rememberPicture(kind, Pass.RIGHT, px)
    val screen = LocalDensity.current.density
    PictureLayer(ornamentSpec(kind), px, LocalLightUp.current) {
        val floor = place.floor(screen)
        show.standing(LightRoom(0f, floor, place.below(screen))).filter { it.kind == LightKind.FIRE }.forEach { light ->
            burst(light.colour, minOf(1f, light.k * 0.75f) * burstOn(item, light, floor), light.x < item.middle, back, left, right)
        }
    }
}

private fun DrawScope.burst(colour: LightColour, k: Float, fromLeft: Boolean, back: ImageBitmap, left: ImageBitmap, right: ImageBitmap) {
    if (k < 0.01f) return
    fun lit(picture: ImageBitmap, k: Float) = drawImage(picture, colorFilter = ColorFilter.tint(colour.tint(k), BlendMode.Modulate), blendMode = BlendMode.Plus)
    lit(back, k)
    lit(if (fromLeft) left else right, 0.42f * k)
}

/** A layer exactly as large as the picture of an ornament, where it sits, added to what is there. */
@Composable
private fun BoxScope.PictureLayer(spec: OrnamentSpec, px: Float, strength: () -> Float, draw: DrawScope.() -> Unit) {
    val corner = spec.corner(px)
    val size = spec.pixels(px)
    Spacer(
        Modifier
            .matchParentSize()
            .layout { measurable, constraints ->
                val picture = measurable.measure(Constraints.fixed(size.width, size.height))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    picture.placeWithLayer(corner.x, corner.y) {
                        ShelfStats.strengthsSet++
                        alpha = strength().coerceIn(0f, 1f)
                        blendMode = BlendMode.Plus
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                }
            }
            .drawBehind {
                ShelfStats.lightsDrawn++
                draw()
            },
    )
}

// ---- what lives ----

/** The cat breathes: a little taller and back, from its feet. */
@Composable
private fun breath(): Modifier {
    if (!LocalMotion.current) return Modifier.graphicsLayer()
    val time = LocalShelfTime.current
    return Modifier.graphicsLayer {
        transformOrigin = TransformOrigin(0.5f, 1f)
        scaleY = 1f + 0.012f * (0.5f - 0.5f * cos(2f * PI.toFloat() * time() / 3.4f))
    }
}

private val Steel = Color(0xFF23252B)

/** What the clock on the shelf goes by. Only tests set it. */
@Volatile internal var clockTime: LocalTime? = null

/** The hands of the clock. It tells the time; standing still it shows ten past ten, as clocks in shops do. */
@Composable
private fun BoxScope.Hands(spec: OrnamentSpec, px: Float, room: Float) {
    val live = LocalMotion.current
    var now by remember(live) { mutableStateOf(clockTime ?: if (live) LocalTime.now() else LocalTime.of(10, 10)) }
    if (live) {
        LaunchedEffect(Unit) {
            while (true) {
                // Once a minute, on the minute.
                delay(60_000L - (LocalTime.now().toNanoOfDay() / 1_000_000L) % 60_000L)
                now = clockTime ?: LocalTime.now()
            }
        }
    }
    Canvas(Modifier.matchParentSize()) {
        val centre = spec.dial * px
        val steel = Steel.inRoom(room)
        fun hand(turns: Float, length: Float, wide: Float) {
            val angle = 2f * PI.toFloat() * turns
            val direction = Offset(sin(angle), -cos(angle)) * (spec.radius * px)
            val from = centre - direction * 0.14f
            val to = centre + direction * length
            val shadow = Offset(0.6f * px, 0.6f * px)
            drawLine(Color.Black.copy(alpha = 0.14f), from + shadow, to + shadow, (wide + 0.9f) * px, StrokeCap.Round)
            drawLine(Color.Black.copy(alpha = 0.22f), from + shadow, to + shadow, wide * px, StrokeCap.Round)
            drawLine(steel, from, to, wide * px, StrokeCap.Round)
        }
        val minutes = (now.minute + now.second / 60f) / 60f
        hand((now.hour % 12 + minutes) / 12f, 0.50f, 1.5f)
        hand(minutes, 0.76f, 1.0f)
        drawCircle(steel, 1.3f * px, centre)
    }
}

/** The cursor of the old computer: on and off for half a second and a bit. Without movement it stays on. */
@Composable
private fun BoxScope.Cursor(spec: OrnamentSpec, px: Float) {
    val time = LocalShelfTime.current
    val motion = LocalMotion.current
    // Only its change is heard, not every frame.
    val on by remember(time, motion) { derivedStateOf { !motion || floor(time() / 0.53f).toInt() % 2 == 0 } }
    Canvas(Modifier.matchParentSize().graphicsLayer { alpha = if (on) 1f else 0f }) {
        drawRect(Color(120, 255, 150), spec.cursor.topLeft * px, spec.cursor.size * px)
    }
}

/** A thread of sand that falls from the neck of the hourglass to its heap, its brightness trembling a little. */
@Composable
private fun BoxScope.Sand(spec: OrnamentSpec, px: Float, room: Float) {
    val (x, from, to) = spec.sand ?: return
    val time = LocalShelfTime.current
    val motion = LocalMotion.current
    Canvas(Modifier.matchParentSize().graphicsLayer { alpha = if (motion) 0.88f + 0.08f * sin(time() * 11f) + 0.04f * sin(time() * 27f) else 0.92f }) {
        drawLine(Color(205, 148, 84).inRoom(room), Offset(x * px, from * px), Offset(x * px, to * px), 0.5f * px)
    }
}

/** A soft round spot of white, for steam. */
private val Puff: ImageBitmap by lazy {
    val side = 32
    val pixels = IntArray(side * side) { i ->
        val dx = (i % side + 0.5f) / side * 2f - 1f
        val dy = (i / side + 0.5f) / side * 2f - 1f
        val near = (1f - (dx * dx + dy * dy)).coerceAtLeast(0f)
        ((near * near * 255f).roundToInt() shl 24) or 0xFFFFFF
    }
    Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888).asImageBitmap()
}

private const val WISPS = 3
private const val PUFFS = 14
private const val STEAM_HIGH_DP = 30f
private const val STEAM_S = 4f

/** The steam over the tea: three thin wisps that rise, sway and are gone, a little brighter in the light of a lamp ([near], 0 to 1). */
@Composable
private fun BoxScope.Steam(spec: OrnamentSpec, px: Float, near: Float, room: Float) {
    val motion = LocalMotion.current
    val time = LocalShelfTime.current
    Canvas(Modifier.matchParentSize().graphicsLayer()) {
        val t = if (motion) time() else 1.3f
        // Many puffs lie on each other in a wisp, so each is a good deal fainter than the wisp.
        val strongest = 0.052f * (0.55f + 0.45f * room + 0.6f * near).coerceAtMost(1.35f)
        repeat(WISPS) { w ->
            repeat(PUFFS) { p ->
                val age = (t / STEAM_S + p.toFloat() / PUFFS + w * 0.37f).mod(1f)
                val sway = sin(age * 5.2f - t * 0.9f + w * 2.1f) * (0.6f + 3.4f * age)
                val x = spec.steam.x + (w - 1) * 4.2f + sway
                val y = spec.steam.y + 1f - age * STEAM_HIGH_DP
                val radius = 1.5f + 3.2f * age
                val alpha = strongest * minOf(1f, age * 7f) * (1f - age) * (1f - 0.3f * age)
                drawImage(
                    Puff, dstOffset = IntOffset(((x - radius) * px).roundToInt(), ((y - 1.7f * radius) * px).roundToInt()),
                    dstSize = IntSize((2f * radius * px).roundToInt(), (3.4f * radius * px).roundToInt()), alpha = alpha,
                )
            }
        }
    }
}

/** The picture loop of a flame, at half its pixels: plenty for a flame 12 dp wide. */
internal fun flameSheet(resources: Resources): ImageBitmap = FlameLoop.get(resources)

private object FlameLoop {
    private var sheet: ImageBitmap? = null

    fun get(resources: Resources): ImageBitmap = synchronized(this) {
        sheet ?: BitmapFactory.decodeResource(
            resources, R.drawable.shelf_flame,
            BitmapFactory.Options().apply {
                inScaled = false
                inSampleSize = 2
            },
        ).asImageBitmap().also { sheet = it }
    }
}
