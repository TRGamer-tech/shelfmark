package ch.schmidtbit.shelfmark

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.repo.SyncStatus
import ch.schmidtbit.shelfmark.data.server.AuthApi
import ch.schmidtbit.shelfmark.data.server.HttpAnswer
import ch.schmidtbit.shelfmark.data.server.HttpPoster
import ch.schmidtbit.shelfmark.data.server.ServerApi
import ch.schmidtbit.shelfmark.data.server.ServerConfig
import ch.schmidtbit.shelfmark.data.share.ShareCodec
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** The first start, for a build that has a server, when not everything goes well: what is said, what is offered, and what is kept. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w360dp-h780dp-480dpi")
class FirstStartTest : PageScreenTest() {
    override val server = ServerConfig("https://example.supabase.co", "sb_publishable_test")

    private val real = FakeServer()
    /** Somebody can sign in, and nothing after that gets through. */
    private var down = false
    /** What the server says in place of what it would say, by the address that is asked. */
    private var answers: suspend (url: String) -> HttpAnswer? = { null }
    override val poster: HttpPoster = object : HttpPoster by real {
        override suspend fun post(url: String, headers: Map<String, String>, body: String): HttpAnswer {
            if (down && "/auth/v1/" !in url) throw IOException("no connection")
            return answers(url) ?: real.post(url, headers, body)
        }
    }
    @After fun usualLetters() = RuntimeEnvironment.setFontScale(1f)

    private val email = "ivy@example.org"
    private val password = "geheim123"

    /** An account that has been lived in, on some other device. Returns how many books are on it. */
    private fun accountWithBooks(): Int {
        val library = Json.parseToJsonElement(File("../tools/render/reference/showcase-vault.json").readText())
        appDoes {
            val session = AuthApi(server, real).signUp(email, password)!!
            ServerApi(server, real, session.accessToken).run { hello("Ivy"); vaultPush(library, 0) }
        }
        return ShareCodec.decodeVault(library)!!.books.size
    }

    private fun begin() {
        appDoes { container.settings.setMotion(false) }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor { has("onboarding") }
    }

    private fun type(tag: String, text: String) {
        waitFor { has(tag) }
        compose.onNodeWithTag(tag).performTextInput(text)
        turn(4)
    }

    private fun signIn() {
        type("accountEmail", email)
        type("accountPassword", password)
        reach("signIn")
    }

    private fun books() = appDoes { container.library.allBooks() }

    @Test fun aLibraryThatDidNotComeIsSaidOnEveryPageAndAskedForAgain() {
        val many = accountWithBooks()
        down = true
        begin()
        signIn()
        waitFor { has("notFetched") }
        assertEquals(listOf("Die Bibliothek auf deinem Konto konnte noch nicht geladen werden. Keine Verbindung zum Server."), texts("notFetched"))
        shot("page_first_not_fetched_day")
        // Whoever goes on all the same hears it there as well, and is offered no sample books: they would end up among their own.
        tap("onboardingNext")
        waitFor { has("onboardingName") }
        assertTrue(has("notFetched"))
        tap("onboardingNext")
        waitFor { has("startEmpty") }
        assertTrue(has("notFetched"))
        assertFalse(has("startSamples"))
        // Still no connection: it goes on saying so. With one the library is there, and with it the end of the introduction.
        tap("fetchAgain")
        waitFor { has("fetchAgain") }
        down = false
        tap("fetchAgain")
        waitFor { has("addBook") }
        assertEquals(many, books().size)
    }

    @Test fun aLibraryThatComesLaterByItselfEndsTheIntroduction() {
        accountWithBooks()
        down = true
        begin()
        signIn()
        waitFor { has("notFetched") }
        tap("onboardingNext")
        tap("onboardingNext")
        waitFor { has("startEmpty") }
        down = false
        appDoes { container.server.sync() }
        waitFor { has("addBook") }
    }

    @Test fun theEmptyShelfSaysThatItIsNotAllThereIs() {
        val many = accountWithBooks()
        down = true
        begin()
        signIn()
        waitFor { has("notFetched") }
        tap("onboardingNext")
        tap("onboardingNext")
        tap("startEmpty")
        waitFor { has("emptyStillLife") }
        waitFor { has("notFetched") }
        shot("page_empty_not_fetched_day")
        down = false
        tap("fetchAgain")
        waitFor { has("spineShelf") }
        assertEquals(many, books().size)
    }

    @Test fun anAppThatWasClosedRightAfterTheSignInFetchesTheLibraryWhenItIsOpenedAgain() {
        accountWithBooks()
        down = true
        appDoes { container.server.signIn(email, password) }
        down = false
        // Another process knows nothing of how the last try went.
        container.server.status.value = SyncStatus()
        begin()
        waitFor { has("addBook") }
    }

    @Test fun nobodyGoesOnWhileTheLibraryIsOnItsWay() {
        accountWithBooks()
        val gate = CompletableDeferred<Unit>()
        answers = { url -> if ("shelfmark_sync" in url || "shelfmark_hello" in url) gate.await(); null }
        begin()
        signIn()
        waitFor { has("onboardingFetching") }
        assertFalse(has("onboardingNext"))
        gate.complete(Unit)
        waitFor { has("addBook") }
    }

    @Test fun theNameIsKeptWhenSomebodyBeginsWithAFile() {
        begin()
        reach("onboardingNoAccount")
        type("onboardingName", "Ivy")
        tap("onboardingNext")
        reach("startImport")
        val list = File(folder.root, "goodreads.csv").apply { writeText("Title,Author\nMomo,Michael Ende") }
        scenario!!.onActivity {
            val asked = shadowOf(it).nextStartedActivityForResult
            shadowOf(it).receiveResult(asked.intent, Activity.RESULT_OK, Intent().setData(Uri.fromFile(list)))
        }
        waitFor { has("importBooksDialog") }
        assertEquals("Ivy", appDoes { container.settings.current() }.profileName)
    }

    @Test fun whoSignsInIsAskedWhetherNewsOfFriendsMayBeShown() {
        accountWithBooks()
        begin()
        signIn()
        waitFor { has("addBook") }
        turn(12)
        // By the page that is open now: the form they signed in with is gone, and could not ask any more.
        scenario!!.onActivity { assertEquals(listOf(Manifest.permission.POST_NOTIFICATIONS), shadowOf(it).lastRequestedPermission?.requestedPermissions?.toList()) }
    }

    // ---- a new password ----

    private fun forgotten(): String {
        type("accountEmail", email)
        reach("forgotPassword")
        waitFor { has("accountNotice") || has("accountProblem") }
        turn(10)
        return texts(if (has("accountProblem")) "accountProblem" else "accountNotice").single()
    }

    @Test fun aMailForANewPasswordIsOnlyPromisedWhereThereIsAnAccount() {
        begin()
        assertEquals("Gibt es ein Konto mit dieser Adresse, dann ist eine Mail mit einem Link für ein neues Passwort unterwegs.", forgotten())
    }

    @Test fun aSecondMailWithinAMinuteIsAMatterOfSecondsAndNotOfAnHour() {
        answers = { url -> if ("/recover" in url) HttpAnswer(429, """{"code":429,"error_code":"over_email_send_rate_limit","msg":"For security purposes, you can only request this after 42 seconds."}""") else null }
        begin()
        assertEquals("An diese Adresse ging eben erst eine Mail. In 42 Sekunden kannst du eine neue anfordern.", forgotten())
    }

    @Test fun aServerWithoutMailsOfItsOwnSaysWhoCanHelp() {
        answers = { url -> if ("/recover" in url) HttpAnswer(400, """{"code":400,"error_code":"email_address_not_authorized","msg":"Email address not authorized"}""") else null }
        begin()
        val said = forgotten()
        assertTrue(said, "kann von hier im Moment keine Mail verschickt werden" in said && "Impressum" in said && "später" !in said)
    }

    @Test fun theAnswerIsHeardAlsoWhenThePhoneWasTurnedMeanwhile() {
        val gate = CompletableDeferred<Unit>()
        answers = { url -> if ("grant_type=password" in url) gate.await(); null }
        begin()
        signIn()
        scenario!!.recreate()
        waitFor { has("accountEmail") }
        // It is still on its way: nobody can ask twice.
        assertTrue(node("signIn").config.getOrNull(SemanticsProperties.Disabled) != null)
        gate.complete(Unit)
        waitFor { has("accountProblem") }
        turn(10)
        assertEquals(listOf("E-Mail oder Passwort stimmt nicht."), texts("accountProblem"))
        scenario!!.recreate()
        waitFor { has("accountProblem") }
        // Whoever goes on and comes back has a new form before them, and nothing that was said about the last one.
        reach("onboardingNoAccount")
        waitFor { has("onboardingName") }
        back()
        waitFor { has("accountEmail") }
        turn(10)
        assertFalse(has("accountProblem"))
    }

    // ---- the first quote ----

    @Test fun aQuoteBeforeTheFirstBookLeadsToTheBookAndKeepsWhatWasTyped() {
        appDoes {
            container.settings.setMotion(false)
            container.settings.setOnboarded()
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        tap("tabQuotes")
        // Said before anybody photographs a page, with the way to a book in place of the one to a quote.
        waitFor { has("bookForQuotes") }
        assertFalse(has("newQuote"))
        tap("bookForQuotes")
        waitFor { has("addManual") }
        scenario!!.onActivity { ShadowDialog.getLatestDialog().onBackPressed() }
        waitFor { !has("addManual") }
        // A passage from another app comes without asking.
        scenario!!.onActivity { it.deliver(Intent(it, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Zeit ist Leben.")) }
        waitFor { has("quoteText") }
        tap("pickBook")
        tap("addManual")
        type("fieldTitle", "Momo")
        tap("saveBook")
        waitFor { has("quoteText") }
        assertEquals("Zeit ist Leben.", node("quoteText").config.getOrNull(SemanticsProperties.EditableText)?.text)
        // The book that was just added is the one it is from. And its form is gone: while it fades its own button lies over this one.
        waitFor { SemanticsProperties.Disabled !in node("saveQuote").config && !has("saveBook") }
        tap("saveQuote")
        waitFor { appDoes { container.library.quotes.first() }.isNotEmpty() }
        val momo: Book = books().single()
        assertEquals("Momo", momo.title)
        assertEquals(momo.id, appDoes { container.library.quotes.first() }.single().quote.bookId)
    }

    // ---- in large letters on a small phone ----

    @Config(sdk = [35], qualifiers = "de-w320dp-h569dp-320dpi")
    @Test fun theWayToTheCameraIsInSightInLettersTwiceAsLarge() {
        appDoes {
            container.settings.setMotion(false)
            container.settings.setOnboarded()
        }
        RuntimeEnvironment.setFontScale(2f)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        tap("addBook")
        tap("addScan")
        waitFor { has("allowCamera") && has("cartStraight") }
        turn(12)
        compose.bringInSight("allowCamera") { turn(12) }
        shot("page_camera_refused_large_day")
        val (button, slip) = bounds("allowCamera") to bounds("cartStraight")
        assertTrue("$button lies under $slip", button.bottom <= slip.top && button.height > 40 * 2)
        // And the number can be typed all the same.
        compose.bringInSight("isbnField") { turn(12) }
        assertTrue("${bounds("isbnField")}", bounds("isbnField").bottom <= 569 * 2)
    }

    // ---- the end of an account ----

    @Test fun deletingTheAccountSaysWhatGoesOnAndThatItIsDone() {
        appDoes {
            container.server.signUp(email, password)
            container.settings.setMotion(false)
            container.settings.setOnboarded()
        }
        val gate = CompletableDeferred<Unit>()
        answers = { url -> if ("shelfmark_delete_account" in url) gate.await(); null }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        pullCard()
        tap("openSettings")
        reach("deleteAccount")
        tap("deleteAccountConfirm")
        waitFor { texts("deleteAccountSays") == listOf("Dein Konto wird gelöscht. Das kann eine Minute dauern.") }
        // It stays while that goes on, and cannot be begun a second time.
        scenario!!.onActivity { ShadowDialog.getLatestDialog().onBackPressed() }
        turn(12)
        assertTrue(has("deleteAccountSays"))
        assertTrue(node("deleteAccountConfirm").config.getOrNull(SemanticsProperties.Disabled) != null)
        gate.complete(Unit)
        waitFor { has("deleteAccountDone") }
        assertEquals(listOf("Dein Konto ist gelöscht. Die Bücher auf diesem Gerät bleiben."), texts("deleteAccountSays"))
        assertFalse(real.hasAccount(email))
        tap("deleteAccountDone")
        waitFor { !has("deleteAccountSays") }
        assertTrue(has("accountEmail"))
    }

    @Test fun aDeletionThatBrokeOffGoesOnWithTheSameButton() {
        appDoes {
            container.server.signUp(email, password)
            container.settings.setMotion(false)
            container.settings.setOnboarded()
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        pullCard()
        tap("openSettings")
        down = true
        reach("deleteAccount")
        tap("deleteAccountConfirm")
        waitFor { has("deleteAccountProblem") }
        assertTrue(real.hasAccount(email))
        down = false
        tap("deleteAccountConfirm")
        waitFor { has("deleteAccountDone") }
        assertFalse(real.hasAccount(email))
    }
}
