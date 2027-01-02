package ch.schmidtbit.shelfmark.ui.components

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import ch.schmidtbit.shelfmark.ui.theme.LocalShelfColors
import kotlin.math.sin
import kotlinx.coroutines.delay

/**
 * Whether gentle movement is wanted. It is the user's choice in the settings, and it is
 * off on phones where animations are switched off altogether.
 */
val LocalMotion = staticCompositionLocalOf { true }

/**
 * Seconds that keep running while a lively screen is shown, zero and standing still
 * everywhere else. Read it while drawing, not while composing: then a flickering candle
 * redraws one small picture and nothing else.
 */
val LocalShelfTime = staticCompositionLocalOf<() -> Float> { { 0f } }

/** True for the first moments after a shelf appears, when the books are still finding their place. */
val LocalSettling = staticCompositionLocalOf { false }

/**
 * True when the phone has animations switched off in its settings (or the developer options). Whoever goes there and comes
 * back finds the shelf standing still: an app stays in memory for days.
 */
@Composable
fun systemAnimationsOff(): Boolean {
    val resolver = LocalContext.current.contentResolver
    fun ask() = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    var off by remember(resolver) { mutableStateOf(ask()) }
    DisposableEffect(resolver) {
        val watch = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { off = ask() }
        }
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, watch)
        onDispose { resolver.unregisterContentObserver(watch) }
    }
    // Android may keep the news from an app in the background, so it is looked at on the way back as well.
    LifecycleResumeEffect(resolver) {
        off = ask()
        onPauseOrDispose { }
    }
    return off
}

/**
 * The clock of the shelf. With each of its ticks everything that moves is drawn again, the dust all over the screen, and a screen that has nothing to draw
 * costs next to nothing. So it does not tick with every frame, but as often as what moves there needs (see [Ticks]), and rests in between.
 */
@Stable
internal class ShelfClock {
    private val asked = ArrayList<Long>()

    /** How long it rests after a tick, in milliseconds. 0: it goes with every frame. */
    val rest: Long get() = asked.minOrNull() ?: CALM_REST_MS

    fun hurry(rest: Long) { asked += rest }
    fun calmDown(rest: Long) { asked -= rest }
}

/** The clock that runs here, or null where everything stands still. */
internal val LocalShelfClock = staticCompositionLocalOf<ShelfClock?> { null }

/**
 * After a tick the clock waits for the next frame, so a rest is a little shorter than the time between two ticks: twenty to twenty-four a second, as in a film.
 * Dust, steam and the breath of the cat go about a pixel in that time and seem to glide. A flame has twelve pictures a second and would need no more.
 */
private const val CALM_REST_MS = 40L

/** About thirty ticks a second. Snow falls up to thirty dp in one. */
internal const val SNOW_REST_MS = 25L

/** A tick with every frame, for the stars of the fireworks. */
internal const val NO_REST = 0L

/** As long as this is there the clock of the shelf rests no longer than [rest] milliseconds. */
@Composable
internal fun Ticks(rest: Long) {
    val clock = LocalShelfClock.current ?: return
    DisposableEffect(clock, rest) {
        clock.hurry(rest)
        onDispose { clock.calmDown(rest) }
    }
}

/** Everything inside can move: the clock for flames and dust runs here, and only while this is on screen. */
@Composable
fun LivelyScope(content: @Composable () -> Unit) {
    val motion = LocalMotion.current
    val seconds = remember { mutableFloatStateOf(0f) }
    val settling = remember { mutableFloatStateOf(if (motion) 1f else 0f) }
    val pace = remember { Pace() }
    val clock = remember { ShelfClock() }
    // The lights come up once the books are in place.
    val up = remember { Animatable(if (motion) 0f else 1f) }
    if (motion) {
        LaunchedEffect(Unit) {
            val start = withFrameNanos { it }
            while (true) {
                val rest = clock.rest
                withFrameNanos {
                    ShelfStats.ticks++
                    seconds.floatValue = frozen ?: ((it - start) / 1_000_000_000f)
                    // How long a frame takes is only to be seen when one follows right upon the other.
                    if (rest == NO_REST) pace.frame(it, seconds.floatValue) else pace.rested()
                }
                if (rest > 0) delay(rest)
            }
        }
        LaunchedEffect(Unit) {
            delay(SETTLE_WINDOW_MS)
            settling.floatValue = 0f
        }
        LaunchedEffect(Unit) { up.animateTo(1f, tween(LIGHT_UP_MS, delayMillis = LIGHT_UP_AFTER_MS, easing = FastOutSlowInEasing)) }
    } else {
        // Without movement they are on.
        LaunchedEffect(Unit) { up.snapTo(1f) }
    }
    // The same two functions all the time: a new one would compose everything that asks them again.
    val time = remember { { seconds.floatValue } }
    val lightUp = remember { { up.value } }
    CompositionLocalProvider(
        LocalShelfTime provides time,
        LocalLightUp provides lightUp,
        LocalPace provides pace,
        LocalShelfClock provides clock.takeIf { motion },
        LocalSettling provides (settling.floatValue > 0f),
        content = content,
    )
}

/** The clock of the shelf stands at this moment. Only tests set it, for pictures that can be laid over each other. */
@Volatile internal var frozen: Float? = null

private const val SETTLE_WINDOW_MS = 700L
private const val LIGHT_UP_AFTER_MS = 250
private const val LIGHT_UP_MS = 600

/**
 * A book taking its place: it comes down the last bit and fades in, each one a moment after
 * its neighbour. Only books that are there when the shelf appears do this, not the ones
 * scrolled to later.
 */
fun Modifier.settleIn(index: Int): Modifier = composed {
    if (!LocalMotion.current || !LocalSettling.current) return@composed this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(30L * index.coerceAtMost(14))
        progress.animateTo(1f, tween(340, easing = FastOutSlowInEasing))
    }
    graphicsLayer {
        alpha = progress.value
        translationY = -(1f - progress.value) * 14.dp.toPx()
    }
}

/**
 * A book that can be taken out: it rises a little under the finger and springs back. With
 * [onLongClick] a long press does something else with it, labelled [onLongClickLabel] for a
 * screen reader. The phone says it with a buzz of its own where the long press is handled.
 */
fun Modifier.bookPress(onLongClick: (() -> Unit)? = null, onLongClickLabel: String? = null, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val lift by animateFloatAsState(
        targetValue = if (pressed && LocalMotion.current) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "lift",
    )
    graphicsLayer {
        translationY = -lift * 7.dp.toPx()
        scaleX = 1f + lift * 0.03f
        scaleY = 1f + lift * 0.03f
    }.combinedClickable(
        interactionSource = source,
        indication = LocalIndication.current,
        onLongClickLabel = onLongClickLabel,
        onLongClick = onLongClick,
        hapticFeedbackEnabled = false,
        onClick = onClick,
    )
}

/** A few specks of dust that drift through the light of the lamp above the shelf. Without movement there are none. */
@Composable
fun DustMotes(modifier: Modifier = Modifier) {
    if (!LocalMotion.current) return
    val warm = LocalShelfColors.current.star
    val time = LocalShelfTime.current
    Canvas(modifier) {
        val t = time()
        // Where the light is: a cone below the lamp. Outside of it dust is not seen.
        val reach = size.width * 0.9f
        repeat(MOTES) { i ->
            val seed = i * 0.618034f
            val x0 = (seed * 7.13f) % 1f
            val y0 = (seed * 3.71f) % 1f
            val speed = 0.006f + ((seed * 5.3f) % 1f) * 0.010f
            val x = (x0 + 0.035f * sin(t * (0.11f + 0.05f * (i % 3)) + i * 1.3f)) * size.width
            // Drifting upwards, as dust does over a warm lamp, and starting over below.
            val y = (((y0 - t * speed) % 1f) + 1f) % 1f * reach
            val distance = (Offset(x, y) - Offset(size.width * 0.5f, 0f)).getDistance() / reach
            val light = (1f - distance).coerceIn(0f, 1f)
            val twinkle = 0.55f + 0.45f * sin(t * (0.5f + 0.13f * (i % 5)) + i * 2.1f)
            drawCircle(warm.copy(alpha = 0.34f * light * twinkle), radius = (0.9f + (i % 3) * 0.55f).dp.toPx(), center = Offset(x, y))
        }
    }
}

private const val MOTES = 16
