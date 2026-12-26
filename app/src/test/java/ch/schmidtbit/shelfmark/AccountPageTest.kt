package ch.schmidtbit.shelfmark

import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import ch.schmidtbit.shelfmark.data.server.ServerConfig
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Signing in at the first start, for a build that has a server: the form for a library card. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w360dp-h780dp-480dpi")
class AccountPageTest : PageScreenTest() {
    override val server = ServerConfig("https://example.supabase.co", "sb_publishable_test")

    private fun signingIn(night: Boolean) {
        appDoes { container.settings.setTheme(if (night) "ember" else "paper") }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor { has("accountEmail") }
        bars()
        compose.onNodeWithTag("accountEmail").performTextInput("ivy@example.org")
        turn(12)
        picture("sign_in", night)
        compose.bringInSight("onboardingNoAccount") { turn(12) }
        picture("sign_in_lower", night)
    }

    @Test fun signingInByDay() = signingIn(false)

    @Test fun signingInAtNight() = signingIn(true)
}
