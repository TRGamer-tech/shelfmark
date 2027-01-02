package ch.schmidtbit.shelfmark.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import ch.schmidtbit.shelfmark.AppContainer
import ch.schmidtbit.shelfmark.ui.LocalContainer
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// An app stays in memory for days, and its pages with it: what one of them has once asked about the
// time it goes on believing, in the evening that it is morning and on Tuesday that it is Monday.

/** What the clock on the shelf and the greeting go by. Only tests set it. */
@Volatile internal var clockTime: LocalTime? = null

internal fun timeNow(): LocalTime = clockTime ?: LocalTime.now()

/**
 * What [look] says about the time. It is asked again whenever the app comes to the front, as no clock in here counts the hours a phone sleeps, and at every
 * full minute while the app is there. Whoever reads it hears of it only when the answer is another one.
 */
@Composable
internal fun <T> rememberAsTimeGoesBy(look: () -> T): State<T> {
    val answer = remember { mutableStateOf(look()) }
    val ask by rememberUpdatedState(look)
    val scope = rememberCoroutineScope()
    LifecycleStartEffect(Unit) {
        answer.value = ask()
        val minutes = scope.launch {
            while (true) {
                delay(60_000L - (LocalTime.now().toNanoOfDay() / 1_000_000L) % 60_000L)
                answer.value = ask()
            }
        }
        onStopOrDispose { minutes.cancel() }
    }
    LifecycleResumeEffect(Unit) {
        answer.value = ask()
        onPauseOrDispose { }
    }
    return answer
}

/** The day it is, for every page that counts from it: one that stays open over midnight, or comes back the next morning, goes on with the new day. */
@Composable
fun rememberToday(container: AppContainer = LocalContainer.current): State<LocalDate> = rememberAsTimeGoesBy(container::calendarDay)
