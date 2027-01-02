package ch.schmidtbit.shelfmark

import android.content.Intent
import android.graphics.Typeface
import android.text.SpannableString
import android.text.style.StyleSpan
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.repo.TimerState
import ch.schmidtbit.shelfmark.work.Notifier
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Where Back leads to, whoever asks for it and how often, and what comes to the app from outside while a page is open. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w360dp-h780dp-480dpi")
class WaysBackTest : PageScreenTest() {
    private val app get() = ApplicationProvider.getApplicationContext<ShelfmarkApp>()

    @After fun usualLetters() = RuntimeEnvironment.setFontScale(1f)

    private fun begin(intent: Intent? = null, before: suspend () -> Unit = {}) {
        appDoes {
            container.settings.setMotion(false)
            before()
            container.settings.setOnboarded()
        }
        scenario = if (intent == null) ActivityScenario.launch(MainActivity::class.java) else ActivityScenario.launch(intent)
    }

    private fun typed(tag: String) = node(tag).config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()

    /** Does what a tap does, so many [times], before anything of it can be seen. */
    private fun tapAtOnce(click: () -> Boolean, times: Int = 2) {
        scenario!!.onActivity { repeat(times) { click() } }
        turn(12)
    }

    private fun ribbon(): () -> Boolean = compose.onAllNodes(hasContentDescription("Zurück")).onFirst().fetchSemanticsNode().config[SemanticsActions.OnClick].action!!

    private fun deliver(intent: Intent) {
        scenario!!.onActivity { it.deliver(intent) }
        turn(12)
    }

    @Test fun twoTapsOnTheRibbonGoBackOnePage() {
        val dune = appDoes { container.library.addBook(Book(title = "Dune", authors = "Frank Herbert")) }
        begin { container.settings.setTimer(TimerState(dune, null, 60, 0, 0)) }
        // From a book on the shelf: below the shelf there is nothing.
        waitFor { has("timerStrip") }
        tapAtOnce(node("timerStrip").config[SemanticsActions.OnClick].action!!, times = 2)
        waitFor { has("timerClock") }
        tapAtOnce(ribbon())
        waitFor { has("addBook") }
        // From a page of the statistics.
        tap("tabStats")
        reach("openCalendar")
        waitFor { !has("openCalendar") }
        tapAtOnce(ribbon())
        waitFor { has("openCalendar") }
        assertFalse(has("addBook"))
    }

    @Test fun theSettingsOpenOnceHoweverOftenTheirLineIsTapped() {
        begin()
        pullCard()
        tapAtOnce(node("openSettings").config[SemanticsActions.OnClick].action!!)
        waitFor { has("openDecorate") }
        back()
        waitFor { !has("openDecorate") }
        assertTrue(has("addBook"))
    }

    @Test fun whoJoinedIsShownInFrontOfAFormAndTheFormIsStillThere() {
        begin()
        tap("addBook")
        tap("addManual")
        waitFor { has("fieldTitle") }
        compose.onNodeWithTag("fieldTitle").performTextInput("Die Wand")
        turn(6)
        deliver(Intent(app, MainActivity::class.java).setAction(Notifier.ACTION_OPEN_FRIENDS))
        waitFor { has("friends") }
        // Somebody else joins before the reader is back.
        deliver(Intent(app, MainActivity::class.java).setAction(Notifier.ACTION_OPEN_FRIENDS))
        waitFor { has("friends") }
        back()
        waitFor { has("fieldTitle") }
        assertEquals("Die Wand", typed("fieldTitle"))
        // A tab would leave the form behind, so that is asked first.
        deliver(Intent(app, MainActivity::class.java).setAction(Notifier.ACTION_OPEN_FRIENDS))
        waitFor { has("friends") }
        tap("tabStats")
        waitFor { has("discardDialog") }
        tap("discardNo")
        waitFor { has("fieldTitle") }
        assertEquals("Die Wand", typed("fieldTitle"))
        deliver(Intent(app, MainActivity::class.java).setAction(Notifier.ACTION_OPEN_FRIENDS))
        waitFor { has("friends") }
        tap("tabStats")
        tap("discardYes")
        waitFor { has("openCalendar") }
        // From there every tab leads to its page, and none to what was left.
        tap("tabLibrary")
        waitFor { has("addBook") }
        tap("tabFriends")
        waitFor { has("friends") }
    }

    @Test fun aPassageWithBoldWordsInItIsAQuoteToo() {
        val passage = SpannableString("Zeit ist Leben.").apply { setSpan(StyleSpan(Typeface.BOLD), 0, 4, 0) }
        begin(Intent(app, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, passage as CharSequence))
        waitFor { has("quoteText") }
        assertEquals("Zeit ist Leben.", typed("quoteText"))
    }

    @Test fun whatWasSharedOnceDoesNotComeAgainFromTheRecentApps() {
        begin(
            Intent(app, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Zeit ist Leben.")
                .addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY),
        )
        waitFor { has("addBook") }
        turn(20)
        assertFalse(has("quoteText"))
    }

    @Test fun whatIsSharedDuringTheIntroductionWaitsForItsEnd() {
        scenario = ActivityScenario.launch(Intent(app, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Zeit ist Leben."))
        waitFor { has("onboarding") }
        scenario!!.recreate()
        waitFor { has("onboarding") }
        appDoes { container.settings.setOnboarded() }
        waitFor { has("quoteText") }
        assertEquals("Zeit ist Leben.", typed("quoteText"))
        // And it came once: turned again, the page is the one that is open.
        scenario!!.recreate()
        waitFor { has("quoteText") }
        back()
        // It was typed by nobody and is asked about all the same.
        waitFor { has("discardDialog") }
    }

    @Test fun aTimerEndsWithItsBook() {
        val dune = appDoes { container.library.addBook(Book(title = "Dune", authors = "Frank Herbert")) }
        begin { container.settings.setTimer(TimerState(dune, System.currentTimeMillis(), 60, 0, 0)) }
        waitFor { has("timerStrip") }
        appDoes { container.library.deleteBook(dune) }
        waitFor { !has("timerStrip") }
        waitFor { appDoes { container.settings.current() }.timer == null }
    }

    @Test fun backGoesThroughTheIntroductionPageByPage() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor { has("onboardingNext") }
        tap("onboardingNext")
        waitFor { has("onboardingName") }
        compose.onNodeWithTag("onboardingName").performTextInput("Ivy")
        turn(6)
        tap("onboardingNext")
        waitFor { has("startEmpty") }
        back()
        waitFor { has("onboardingName") }
        assertEquals("Ivy", typed("onboardingName"))
        back()
        waitFor { !has("onboardingName") }
        assertTrue(has("onboarding"))
    }

    @Test fun theSampleBooksComeOnceHoweverOftenTheyAreAskedFor() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor { has("onboardingNext") }
        tap("onboardingNext")
        tap("onboardingNext")
        waitFor { has("startSamples") }
        tapAtOnce(node("startSamples").config[SemanticsActions.OnClick].action!!)
        waitFor { has("addBook") }
        val titles = appDoes { container.library.allBooks() }.map { it.title }
        assertEquals(titles.distinct().sorted(), titles.sorted())
        assertEquals(10, titles.size)
    }

    @Config(sdk = [35], qualifiers = "de-w360dp-h640dp-480dpi")
    @Test fun everyWayToAddABookIsInSightInLettersTwiceAsLarge() {
        RuntimeEnvironment.setFontScale(2f)
        begin { container.cart.change { it.put(Book(title = "Dune", authors = "Frank Herbert")) } }
        tap("addBook")
        waitFor { has("addCart") }
        turn(12)
        shot("page_add_large_day")
        // It is all the way up, and its last line can be reached.
        compose.bringInSight("addCart") { turn(12) }
        assertTrue("${bounds("addCart")}", bounds("addCart").bottom <= 640 * px)
        assertTrue("${bounds("addCart")}", bounds("addCart").height > 30 * px)
        tap("addCart")
        waitFor { has("shelveCart") }
    }
}
