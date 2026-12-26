package ch.schmidtbit.shelfmark.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

// Several books at once: a book that is chosen is pulled out of its shelf by a finger's width and
// carries a mark. A tap on one book must not cost anything for the others. So nobody hands the
// chosen books down through the shelves: every book asks for itself, and only what looks different
// afterwards is composed or drawn again. That is the marks of its row, and the light on that row,
// which has to follow the book; what the light does to it has not changed and is not worked out again.

/** Which books are chosen while several are being chosen: [now] says so, or null while none are being chosen. */
@Stable
class Picked(private val now: () -> Set<Long>?) {
    /** Whether books are being chosen. A tap on one chooses it then, and nothing else on the shelves does anything. */
    val choosing: Boolean by derivedStateOf { now() != null }

    private val each = HashMap<Long, State<Boolean?>>()

    /** Whether the book with this [key] is chosen, or null while none are being chosen. Whoever asks hears again only when that changes. */
    fun of(key: Long): Boolean? = each.getOrPut(key) { derivedStateOf { now()?.contains(key) } }.value
}

/** For a book that can be chosen: a screen reader says whether it is, while books are being chosen. */
fun Modifier.saysPicked(picked: Picked?, key: Long): Modifier =
    if (picked == null) this else semantics { picked.of(key)?.let { selected = it } }

/** How far a chosen book is pulled out, and how long that takes. */
internal const val PULLED_DP = 10f
private const val PULL_MS = 150

/** How far each thing of a row is pulled out at the moment. [keys] are the books in it by their place, null where something else stands. */
@Stable
internal class Pulled(val keys: List<Long?>, val picked: Picked) {
    // A book that was chosen before it was scrolled to is out already. That is asked once, and nobody
    // composes a shelf again because the answer has changed.
    private val out = Snapshot.withoutReadObservation { keys.map { Animatable(if (isPicked(it)) 1f else 0f) } }

    fun isPicked(key: Long?): Boolean = key != null && picked.of(key) == true

    /** How far out the thing at this place is, in dp. Read it while placing or drawing, never while composing. */
    fun by(at: Int): Float = out[at].value * PULLED_DP

    /** Pulls out what is [chosen] now, and puts back what is not any more. */
    suspend fun follow(chosen: List<Boolean>, motion: Boolean) = coroutineScope {
        chosen.forEachIndexed { at, isChosen ->
            val to = if (isChosen) 1f else 0f
            when {
                out[at].value == to && !out[at].isRunning -> Unit
                motion -> launch { out[at].animateTo(to, tween(PULL_MS, easing = FastOutSlowInEasing)) }
                else -> out[at].snapTo(to)
            }
        }
    }
}

/** Pulls the thing at this place in its row out of the shelf, as far as it is chosen. */
@Composable
internal fun Modifier.pulledOut(at: Int): Modifier {
    val pulled = LocalPlace.current?.pulled ?: return this
    return layout { measurable, constraints ->
        val thing = measurable.measure(constraints)
        layout(thing.width, thing.height) {
            // Only a book that is out has a layer of its own for it: the others stay as light as they are.
            if (pulled.by(at) == 0f) thing.place(0, 0) else thing.placeWithLayer(0, 0) { translationY = -pulled.by(at) * density }
        }
    }
}

/** A chosen book carries a round mark this large at the middle of its upper edge, within the book, with a ring around it. */
private const val MARK_DP = 22f
private const val RING_DP = 2f

/**
 * The marks of the chosen books in the row at [place]. They lie in front of everything, and no light
 * falls on them: their colours say something. This is also where the books are told to come out.
 */
@Composable
internal fun Marks(place: Place) {
    val pulled = place.pulled ?: return
    val motion = LocalMotion.current
    val density = LocalDensity.current.density
    val chosen = pulled.keys.map { pulled.isPicked(it) }
    LaunchedEffect(pulled, chosen, motion) { pulled.follow(chosen, motion) }
    Box(Modifier.fillMaxSize()) {
        chosen.forEachIndexed { at, isChosen ->
            if (isChosen) key(at) {
                ChosenMark(
                    pulled.keys[at]!!,
                    Modifier.graphicsLayer {
                        val thing = place.row!!.items[at]
                        // Right below the middle of its upper edge, also on a book that leans on its lower left corner.
                        val turn = Math.toRadians(thing.lean.toDouble())
                        val high = thing.h - MARK_DP / 2f
                        val x = thing.x + thing.w / 2f * cos(turn).toFloat() - high * sin(turn).toFloat()
                        val up = thing.w / 2f * sin(turn).toFloat() + high * cos(turn).toFloat() + pulled.by(at)
                        translationX = x * density - size.width / 2f
                        translationY = (place.floor(density) - place.lift(density) - up) * density - size.height / 2f
                    },
                )
            }
        }
    }
}

/** The mark of a chosen book: a check on the accent colour, in a ring of the colour of the page, so that it stands out on every cover. */
@Composable
fun ChosenMark(book: Long, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier
            .size((MARK_DP + 2 * RING_DP).dp)
            .drawBehind {
                drawCircle(scheme.background)
                drawCircle(scheme.primary, radius = MARK_DP.dp.toPx() / 2f)
            }
            // The book says that it is chosen.
            .clearAndSetSemantics { testTag = "chosen_$book" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.Check, contentDescription = null, tint = scheme.onPrimary, modifier = Modifier.size(16.dp))
    }
}
