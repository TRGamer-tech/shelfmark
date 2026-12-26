package ch.schmidtbit.shelfmark

import android.graphics.Insets
import android.view.WindowInsets
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import ch.schmidtbit.shelfmark.data.repo.ViewMode
import ch.schmidtbit.shelfmark.ui.components.clockTime
import ch.schmidtbit.shelfmark.ui.components.frozen
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Before

/**
 * A page of the app as the approved pictures have it (tools/render/reference/PAGES.md): on a phone 360 wide with a status
 * bar, with the library of showcase-pages.json, on 26 December 2026 at 14:49. The website takes its pictures of the same.
 */
abstract class PageScreenTest : ShelfScreenTest() {
    /** Pixels to the dp. */
    protected val px = 3f

    @Before fun standStill() {
        frozen = 0f
        day = LocalDate.of(2026, 12, 26)
        clockTime = LocalTime.of(14, 49)
    }

    protected fun has(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    protected fun node(tag: String): SemanticsNode = compose.onAllNodesWithTag(tag).onFirst().fetchSemanticsNode()
    protected fun bounds(tag: String): Rect = node(tag).boundsInRoot
    protected fun texts(tag: String): List<String> = node(tag).config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }

    protected fun tap(tag: String) {
        waitFor { has(tag) }
        compose.onAllNodesWithTag(tag).onFirst().performClick()
        turn(12)
    }

    /** Brings a thing into sight before it is tapped. */
    protected fun reach(tag: String) {
        waitFor { has(tag) }
        compose.bringInSight(tag) { turn(12) }
        tap(tag)
    }

    protected fun back() {
        scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        turn(12)
    }

    /**
     * Gives the screen a status bar of 28, and a bar for gestures and a keyboard of so many dp, as a phone has them. On its side it may have its
     * [camera] at the left and the bar with the three [keys] at the right.
     */
    protected fun bars(gestures: Int = 0, keyboard: Int = 0, camera: Int = 0, keys: Int = 0) {
        scenario!!.onActivity {
            val dp = it.resources.displayMetrics.density
            fun inset(left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0) = Insets.of((left * dp).toInt(), (top * dp).toInt(), (right * dp).toInt(), (bottom * dp).toInt())
            val insets = WindowInsets.Builder()
                .setInsets(WindowInsets.Type.statusBars(), inset(top = 28))
                .setInsets(WindowInsets.Type.navigationBars(), inset(bottom = gestures, right = keys))
                .setInsets(WindowInsets.Type.displayCutout(), inset(left = camera))
                .setInsets(WindowInsets.Type.ime(), inset(bottom = keyboard))
                .setVisible(WindowInsets.Type.ime(), keyboard > 0)
                .build()
            it.window.decorView.dispatchApplyWindowInsets(insets)
        }
        turn(6)
    }

    /** The app at its shelf: by day in Paper before the willow, at night in Ember before the night sky, as in the pictures. */
    protected fun start(night: Boolean, change: suspend () -> Unit = {}) {
        open(if (night) "ember" else "paper", library = "showcase-pages") {
            container.settings.setWall(if (night) "night_sky" else "")
            change()
        }
        bars()
        lit()
    }

    protected fun view(mode: ViewMode) {
        val tag = when (mode) {
            ViewMode.SPINES -> "spineShelf"
            ViewMode.COVERS -> "coverShelf"
            ViewMode.LIST -> "bookList"
        }
        appDoes { container.settings.setViewMode(mode) }
        waitFor { has(tag) }
        lit()
    }

    /** A picture of the page, by day or at night. */
    protected fun picture(name: String, night: Boolean) {
        turn(4)
        shot("page_${name}_${if (night) "night" else "day"}")
    }
}
