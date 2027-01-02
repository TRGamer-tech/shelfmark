package ch.schmidtbit.shelfmark.ui.components

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * How much the phone can keep up with. When frames take too long, the shelf steps down: first two
 * bursts at a time with half their stars, then fireworks that stand still, then light without
 * glints. It never steps up again while the shelf is open, so that nothing goes back and forth.
 * It only looks while there are fireworks: without them the clock of the shelf rests between its ticks.
 */
@Stable
internal class Pace {
    var step by mutableIntStateOf(0)
        private set

    val halfFireworks: Boolean get() = step >= 1
    val stillFireworks: Boolean get() = step >= 2
    val glints: Boolean get() = step < 3

    private val watch = FrameWatch()

    /** A frame at [nanos], [seconds] after the shelf appeared: the first moments, while it is being put up, are not held against it. */
    fun frame(nanos: Long, seconds: Float) {
        if (watch.frame(nanos) && seconds > WATCH_FROM_S && step < 3) step++
    }

    /** There was no frame for a while because none was asked for. */
    fun rested() = watch.forget()

    private companion object {
        const val WATCH_FROM_S = 2f
    }
}

/** The pace of the shelf that is drawn. */
internal val LocalPace = staticCompositionLocalOf { Pace() }

/**
 * Watches how long the frames take. When they take longer than [LIMIT_MS] on average over a second,
 * [frame] says so once.
 */
internal class FrameWatch {
    private var last = 0L
    private var sum = 0L
    private var count = 0

    /** A frame at [nanos]. True when the last second was too slow. */
    fun frame(nanos: Long): Boolean {
        val took = nanos - last
        val first = last == 0L
        last = nanos
        // The first frame, and one after a pause (the app was in the background), say nothing.
        if (first || took <= 0L || took > PAUSE_NS) {
            sum = 0L
            count = 0
            return false
        }
        sum += took
        count++
        if (sum < SECOND_NS) return false
        val slow = sum / count > LIMIT_MS * 1_000_000L
        sum = 0L
        count = 0
        return slow
    }

    /** The next frame is the first again. */
    fun forget() {
        last = 0L
        sum = 0L
        count = 0
    }

    companion object {
        const val LIMIT_MS = 20L
        private const val SECOND_NS = 1_000_000_000L
        private const val PAUSE_NS = 500_000_000L
    }
}
