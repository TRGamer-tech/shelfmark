package ch.schmidtbit.shelfmark

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.test.core.app.ActivityScenario
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.Collections

/** The tests of the screens stand on this: a screen hears of a change on the main thread, wherever the change was made. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppOnScreenTest {
    @get:Rule val compose = appRule()

    @Test fun aScreenHearsOfAChangeOnTheMainThread() {
        val heardOnMain = Collections.synchronizedList(ArrayList<Boolean>())
        val news = flow {
            repeat(20) {
                emit(it)
                delay(5)
            }
        }.flowOn(Dispatchers.IO)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    var last by remember { mutableStateOf(-1) }
                    LaunchedEffect(Unit) {
                        news.collect {
                            heardOnMain += Looper.myLooper() == Looper.getMainLooper()
                            last = it
                        }
                    }
                    Text("$last")
                }
            }
            compose.waitUntil(10_000) {
                ShadowLooper.idleMainLooper()
                compose.mainClock.advanceTimeByFrame()
                heardOnMain.size == 20
            }
        }
        assertEquals(List(20) { true }, heardOnMain.toList())
    }
}
