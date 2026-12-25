package ch.schmidtbit.shelfmark

import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import java.util.concurrent.TimeUnit
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper

/**
 * The rule for every test that drives the app on a screen. What a screen listens to (the database, the
 * settings) it hears on the main thread, as on a phone. The older rule of the same name let it hear
 * that on whatever thread the news came from: the screen was then told of a change in the middle of
 * drawing the one before it, and now and then a list went on showing what was no longer true.
 */
internal fun appRule(): ComposeTestRule = createEmptyComposeRule()

/**
 * A little time goes by, [ms] of it, on the phone and in the app, whose clock these tests turn by hand.
 * On a phone Compose hands on by itself what has changed. Here that cannot be relied on: a dialog that
 * closed when its test ran alone stayed open when others had run before it. So every turn does it.
 */
internal fun ComposeTestRule.turnClock(ms: Long) {
    ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)
    Snapshot.sendApplyNotifications()
    mainClock.advanceTimeBy(ms)
}

/**
 * Lays an open dialog out. What changes in a screen is laid out when it is next drawn, and Robolectric
 * does not always draw a dialog again: a text field that takes the focus once the dialog stands
 * leaves it with a layout still to do, and a screen like that never reads as at rest.
 */
internal fun ComposeTestRule.layOutDialog() {
    val window = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window ?: return
    turnClock(0)
    fun layOut(view: View) {
        if (view is ViewRootForTest) view.measureAndLayoutForTest()
        if (view is ViewGroup) (0 until view.childCount).forEach { layOut(view.getChildAt(it)) }
    }
    layOut(window.decorView)
}
