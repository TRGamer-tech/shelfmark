package ch.schmidtbit.shelfmark

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import ch.schmidtbit.shelfmark.data.repo.ViewMode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The frame and the pages of the shelf on a narrow phone and with letters twice as large: everything can still be read and reached. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w320dp-h568dp-480dpi")
class SmallAndLargeTest : PageScreenTest() {
    @After fun usualLetters() = RuntimeEnvironment.setFontScale(1f)

    /** The card of the shelf scrolls where it has no room for all of its lines. */
    private fun toTheEndOfTheCard() {
        val card = generateSequence(node("openSettings").parent) { it.parent }.first { SemanticsActions.ScrollBy in it.config }
        card.config[SemanticsActions.ScrollBy].action!!(0f, 9_000f)
        turn(12)
    }

    private fun through(name: String) {
        start(night = false) { container.settings.setMotion(false) }
        picture("${name}_shelf", false)
        pullCard()
        picture("${name}_card", false)
        // The last line of the card can be reached: the card scrolls.
        toTheEndOfTheCard()
        assertTrue("${bounds("openSettings")}", bounds("openSettings").bottom <= (568 - 27) * px + 1f)
        picture("${name}_card_lower", false)
        tap("openSettings")
        waitFor { has("openDecorate") }
        turn(12)
        picture("${name}_settings", false)
        back()
        waitFor { has("spineShelf") }
        view(ViewMode.LIST)
        picture("${name}_list", false)
        tap("addBook")
        tap("addManual")
        waitFor { has("fieldTitle") }
        compose.onNodeWithTag("fieldTitle").performTextInput("Donaudampfschifffahrtsgesellschaft")
        turn(12)
        picture("${name}_edit", false)
    }

    @Test fun aNarrowPhone() = through("narrow")

    @Config(sdk = [35], qualifiers = "de-w1280dp-h800dp-320dpi")
    @Test fun aTablet() = wide("tablet")

    @Config(sdk = [35], qualifiers = "de-w780dp-h360dp-land-320dpi")
    @Test fun aPhoneOnItsSide() = wide("side")

    /** On its side a phone may have its camera at the left and the bar with the three keys at the right. The wall goes on behind them, but nothing to press is there. */
    @Config(sdk = [35], qualifiers = "de-w640dp-h360dp-land-320dpi")
    @Test fun nothingToPressIsUnderTheCameraOrTheKeysAtTheSides() {
        open("paper", library = "showcase-pages") { container.settings.setMotion(false) }
        bars(camera = 32, keys = 48)
        fun clear(where: String) {
            shot("page_sides_$where")
            val screen = compose.onAllNodes(isRoot()).fetchSemanticsNodes().maxOf { it.boundsInRoot.right }
            val covered = compose.onAllNodes(hasClickAction(), useUnmergedTree = true).fetchSemanticsNodes()
                .map { it.config.getOrNull(SemanticsProperties.TestTag) to it.boundsInRoot }
                .filter { (_, at) -> at.width > 0f && (at.left < 32 * 2f - 1f || at.right > screen - 48 * 2f + 1f) }
            assertTrue("$where: $covered", covered.isEmpty())
        }
        clear("shelf")
        pullCard()
        clear("card")
        toTheEndOfTheCard()
        tap("menuDecorate")
        waitFor { has("decorateTab_WALL") }
        clear("decorate")
        back()
        pullCard()
        toTheEndOfTheCard()
        tap("openSettings")
        clear("settings")
        back()
        view(ViewMode.LIST)
        clear("list")
        tap("addBook")
        tap("addManual")
        clear("edit")
    }

    /** Where there is room for more, papers and furniture keep their size and stand in the middle, and the index does too. */
    private fun wide(name: String) {
        open("paper", library = "showcase-pages") { container.settings.setMotion(false) }
        shot("page_${name}_shelf")
        pullCard()
        shot("page_${name}_card")
        toTheEndOfTheCard()
        tap("openSettings")
        waitFor { has("openDecorate") }
        turn(12)
        shot("page_${name}_settings")
        // The ribbon hangs where the slip with the title leaves room for it, as on a phone: 10 further to the left than the slip.
        val density = compose.density.density
        val ribbon = compose.onNode(hasContentDescription("Zurück")).fetchSemanticsNode().boundsInRoot
        val title = compose.onNode(hasText("Einstellungen") and isHeading()).fetchSemanticsNode().boundsInRoot
        assertEquals("$ribbon $title", 58f, (title.left - ribbon.left) / density, 1f)
        back()
        waitFor { has("spineShelf") }
        view(ViewMode.LIST)
        shot("page_${name}_list")
    }

    @Test fun lettersTwiceAsLarge() {
        RuntimeEnvironment.setFontScale(2f)
        through("large")
    }
}
