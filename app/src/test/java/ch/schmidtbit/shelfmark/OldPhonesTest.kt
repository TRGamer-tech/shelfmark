package ch.schmidtbit.shelfmark

import android.content.Intent
import android.graphics.Color
import android.os.Parcel
import android.os.Parcelable
import android.view.View
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ActivityScenario
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What is different on the Android of some years ago. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [28], qualifiers = "de-w360dp-h780dp-480dpi")
class OldPhonesTest : PageScreenTest() {
    private fun begin(theme: String = "paper") {
        appDoes {
            container.settings.setMotion(false)
            container.settings.setTheme(theme)
            container.settings.setOnboarded()
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor { has("addBook") }
        turn(6)
    }

    // ---- the three buttons of the phone ----

    /** Whether the bar with them is bright, and whether their signs are dark. */
    @Suppress("DEPRECATION")
    private fun bar(): Pair<Boolean, Boolean> {
        var seen = false to false
        scenario!!.onActivity {
            val ground = it.window.navigationBarColor
            seen = (Color.alpha(ground) > 128 && Color.luminance(ground) > 0.5f) to (it.window.decorView.systemUiVisibility and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR != 0)
        }
        return seen
    }

    @Test fun theThreeButtonsCanBeToldFromTheirBar() {
        begin()
        assertEquals("by day", true to true, bar())
        // The pages of the camera are black, whatever the theme. There the signs were white on a white bar.
        tap("addBook")
        tap("addScan")
        waitFor { bar() == false to false }
        back()
        waitFor { bar() == true to true }
        appDoes { container.settings.setTheme("ember") }
        waitFor { bar() == false to false }
    }

    // ---- what other apps send along ----

    /** Something of its own that another app sends along. */
    class Theirs : Parcelable {
        override fun describeContents() = 0
        override fun writeToParcel(to: Parcel, flags: Int) = to.writeInt(1)

        companion object {
            @JvmField val CREATOR = object : Parcelable.Creator<Theirs> {
                override fun createFromParcel(from: Parcel) = Theirs().also { from.readInt() }
                override fun newArray(size: Int) = arrayOfNulls<Theirs>(size)
            }
        }
    }

    /** A passage as it arrives here: packed, and with a thing under the name [odd] whose class this app does not have. */
    private fun passage(odd: String): Intent {
        val packed = Parcel.obtain()
        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Die Furcht tötet das Bewusstsein.").putExtra(odd, Theirs()).writeToParcel(packed, 0)
        packed.setDataPosition(0)
        return Intent.CREATOR.createFromParcel(packed).apply { setExtrasClassLoader(object : ClassLoader(null) {}) }
    }

    /** A name that is unpacked before the text, or after it: they come in the order of their hashes. */
    private fun named(before: Boolean): String = generateSequence(0) { it + 1 }.map { "theirs$it" }.first { it.hashCode() < Intent.EXTRA_TEXT.hashCode() == before }

    @Test fun aPassageWithSomethingOddAfterItBecomesAQuote() {
        begin()
        scenario!!.onActivity { it.deliver(passage(named(before = false))) }
        waitFor { has("quoteText") }
        assertEquals("Die Furcht tötet das Bewusstsein.", node("quoteText").config.getOrNull(SemanticsProperties.EditableText)?.text)
    }

    @Test fun aPassageThatCannotBeUnpackedIsSaidToBeOne() {
        begin()
        scenario!!.onActivity { it.deliver(passage(named(before = true))) }
        waitFor { compose.layOutDialog(); has("importDialog") }
        assertEquals(1, compose.onAllNodesWithText("Die Datei konnte nicht gelesen werden.").fetchSemanticsNodes().size)
    }
}
