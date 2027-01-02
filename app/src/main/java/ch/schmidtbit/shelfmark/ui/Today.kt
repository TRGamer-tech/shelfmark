package ch.schmidtbit.shelfmark.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlinx.coroutines.delay

/**
 * Today, for a page that counts by it. The [calendar] is looked at again whenever the app comes to the front, and at
 * midnight while it is there: an app that was left open in the evening would go on counting by the day before.
 */
@Composable
fun rememberToday(calendar: () -> LocalDate = LocalDate::now): LocalDate {
    val look by rememberUpdatedState(calendar)
    val lifecycle = LocalLifecycleOwner.current
    var day by remember { mutableStateOf(calendar()) }
    LifecycleResumeEffect(Unit) {
        day = look()
        onPauseOrDispose { }
    }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(untilMidnight(ZonedDateTime.now()))
                day = look()
            }
        }
    }
    return day
}

/** How long it is until the next day has begun where the reader is, in milliseconds, and a second more so that it has for sure. */
internal fun untilMidnight(now: ZonedDateTime): Long = Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay(now.zone)).toMillis() + 1_000
