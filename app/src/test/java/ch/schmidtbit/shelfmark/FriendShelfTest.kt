package ch.schmidtbit.shelfmark

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import ch.schmidtbit.shelfmark.data.model.Blocked
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.FriendBook
import ch.schmidtbit.shelfmark.data.model.LoanState
import ch.schmidtbit.shelfmark.data.model.Ownership
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.repo.ImportResult
import ch.schmidtbit.shelfmark.data.repo.RejectReason
import ch.schmidtbit.shelfmark.data.share.Envelope
import ch.schmidtbit.shelfmark.data.share.SharedBook
import ch.schmidtbit.shelfmark.data.share.SharedLibrary
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.components.LocalMotion
import ch.schmidtbit.shelfmark.ui.friends.FriendLibraryScreen
import ch.schmidtbit.shelfmark.ui.friends.FriendsScreen
import ch.schmidtbit.shelfmark.ui.friends.LoansScreen
import ch.schmidtbit.shelfmark.ui.friends.friendCodeIn
import ch.schmidtbit.shelfmark.ui.theme.ShelfmarkTheme
import ch.schmidtbit.shelfmark.util.Dates
import java.util.Locale
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowToast

/** The shelf of a friend, how one ends a friendship and how it ends by itself, and what comes in from outside: a file, a code in a message. */
class FriendShelfTest : PaperPageTest() {
    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private var backs = 0

    @Before fun noWordsYet() = ShadowToast.reset()

    private fun friends() {
        show(tab = 4) { FriendsScreen(onOpenFriend = { }, onLoans = { }) }
        waitForTag("friends")
        if (appDoes { container.social.friends.first() }.isNotEmpty()) waitForTag("friendCard")
        rest()
    }

    private fun shelfOf(id: String) {
        show { FriendLibraryScreen(id, onBack = { backs++ }) }
        // Once it says whose it is and how many books there are, both were read.
        waitFor { wordsIn("friendNote").split(" | ").let { it.size > 1 && it.first().isNotBlank() && it.last().isNotBlank() } }
        rest()
    }

    private fun open(title: String) {
        waitFor { compose.onAllNodesWithContentDescription(title).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithContentDescription(title).onFirst().performClick()
        waitForTag("friendBookSheet")
        rest()
    }

    private fun library(owner: String, vararg books: SharedBook) =
        Envelope(type = Envelope.TYPE_LIBRARY, library = SharedLibrary(ownerId = owner, ownerName = "Anna", createdAt = 1_000, includesStatus = true, includesRatings = true, books = books.toList()))

    /** Somebody with an account on the server and a friend there. Nothing is sent to it by itself. */
    private fun connected() = appDoes {
        container.launch { container.bulk { awaitCancellation() } }
        container.server.signUp("ivy@example.org", "geheim123")
        befriend(anna, "Anna", since = moment(2026, 5, 3), books = 2)
    }

    private fun toast(): String? = ShadowToast.getTextOfLatestToast()

    // ---- what comes out of a file ----

    @Test fun aFileCanSayAnyIdAndIsAFriendLikeAnyOther() {
        // These are also what the other things on the page go by.
        for (id in listOf("online", "share", "allLoans", "notifications", "noFriends", "addFriend")) assertTrue(id, appDoes { container.social.import(library(id, SharedBook(1, "Dune"))) } is ImportResult.LibraryImported)
        assertEquals(ImportResult.Rejected(RejectReason.NOT_SHELFMARK), appDoes { container.social.import(library(" ", SharedBook(1, "Dune"))) })
        friends()
        assertEquals("Anna", wordsOf("friendCard").substringBefore(" | "))
        // Down to the last of them.
        scrollTo("friends", "shareLibrary")
        assertTrue(has("shareLibrary"))
    }

    @Test fun aDayNoCalendarKnowsIsLeftOut() {
        appDoes { container.social.import(library("a-file", SharedBook(1, "Dune", rating = 4f, startedOn = 20_000, finishedOn = Long.MAX_VALUE), SharedBook(2, "Emma", startedOn = Long.MIN_VALUE, finishedOn = 20_001))) }
        assertEquals(listOf(20_000L to null, null to 20_001L), appDoes { container.social.friendBooks("a-file").first() }.map { it.startedOn to it.finishedOn })
        // One that came in before that was looked at.
        appDoes { container.database.social().insertFriendBooks(listOf(FriendBook(friendId = "a-file", remoteId = 3, title = "Momo", rating = 5f, startedOn = 20_500, finishedOn = 999_999_999_999_999))) }
        shelfOf("a-file")
        open("Momo")
        assertTrue(says(Dates.format(20_500)))
    }

    // ---- a friend who goes ----

    @Test fun removingAFriendWaitsForTheAnswerAndLeadsBackOnce() {
        connected()
        val answer = CompletableDeferred<Unit>()
        line.after("shelfmark_remove_friend") { answer.await() }
        shelfOf(anna)
        tap("friendTab")
        tap("friendRemove")
        tap("confirmDeleteYes")
        // It is on its way, and as long as it is nobody is let go: a late answer would send them back from somewhere else.
        assertTrue(has("confirmDelete"))
        compose.onNodeWithTag("confirmDeleteYes").assertIsNotEnabled()
        assertEquals(0, backs)
        answer.complete(Unit)
        waitFor { backs > 0 }
        rest()
        assertEquals(1, backs)
        assertNull(appDoes { container.social.getFriend(anna) })
        // Whoever did it knows that it is so.
        assertNull(toast())
    }

    @Test fun aFriendWhoCannotBeRemovedStaysAndItSaysWhy() {
        connected()
        shelfOf(anna)
        tap("friendTab")
        tap("friendRemove")
        server.offline = true
        tap("confirmDeleteYes")
        waitForTag("reportProblem")
        assertTrue(says("Keine Verbindung zum Server"))
        compose.onNodeWithTag("confirmDeleteYes").assertIsEnabled()
        assertEquals(0, backs)
        // Once more, now with a connection.
        server.offline = false
        tap("confirmDeleteYes")
        waitFor { backs == 1 }
    }

    @Test fun whenTheFriendGoesWhileOneLooksItIsSaidAndLeadsBackOnce() {
        connected()
        shelfOf(anna)
        appDoes { container.social.deleteFriend(anna) }
        waitFor { backs > 0 }
        rest()
        assertEquals(1, backs)
        assertEquals("Ihr seid nicht mehr verbunden.", toast())
        // Until the page is gone it is still hers.
        assertTrue(says("Anna"))
    }

    @Test fun whoBlockedSomebodyIsNotToldThatTheyAreGone() {
        connected()
        shelfOf(anna)
        appDoes {
            container.database.social().upsertBlocked(listOf(Blocked(anna, "Anna", 1)))
            container.social.deleteFriend(anna)
        }
        waitFor { backs == 1 }
        rest()
        assertNull(toast())
    }

    // ---- a wish ----

    private fun theirs(vararg books: FriendBook) = appDoes {
        befriend(anna, "Anna", since = moment(2026, 5, 3), books = 0)
        container.database.social().insertFriendBooks(books.toList())
    }

    private fun mine(title: String) = appDoes { container.library.allBooks() }.filter { it.title == title }

    @Test fun nobodyWishesForABookTwice() {
        theirs(FriendBook(friendId = anna, remoteId = 1, title = "Das Versprechen", authors = "Friedrich Dürrenmatt"))
        shelfOf(anna)
        open("Das Versprechen")
        waitFor { SemanticsProperties.Disabled !in node("friendWish").config }
        // Twice as fast as the library can say that it is there.
        compose.onNodeWithTag("friendWish").performClick()
        compose.onNodeWithTag("friendWish").performClick()
        waitForTag("friendWished")
        assertEquals(listOf(ReadingStatus.WISHLIST to Ownership.NOT_OWNED), mine("Das Versprechen").map { it.status to it.ownership })
        assertTrue(says("Auf deiner Wunschliste"))
        assertFalse(has("friendWish"))
    }

    @Test fun theNextVolumeOfASeriesCanBeWishedFor() {
        // As the catalogues gave them to an older version: one name for all volumes, and only the numbers tell them apart.
        appDoes { listOf("9783551354013", "9783551354020").forEach { container.library.addBook(Book(title = "Die Tribute von Panem", authors = "Suzanne Collins", isbn = it)) } }
        theirs(FriendBook(friendId = anna, remoteId = 1, title = "Die Tribute von Panem", authors = "Suzanne Collins", isbn = "9783551354037"))
        shelfOf(anna)
        open("Die Tribute von Panem")
        waitFor { has("friendWish") && SemanticsProperties.Disabled !in node("friendWish").config }
        assertFalse(has("friendWished"))
    }

    @Test fun aBookOfOnesOwnIsNoWish() {
        // Another edition: the title and the author say it.
        theirs(FriendBook(friendId = anna, remoteId = 1, title = "Dune", authors = "Frank Herbert", isbn = "9780441013593"))
        val before = appDoes { container.library.allBooks() }.size
        shelfOf(anna)
        open("Dune")
        waitForTag("friendWished")
        assertTrue(says("Steht schon in deinem Regal"))
        assertFalse(has("friendWish"))
        assertEquals(before, appDoes { container.library.allBooks() }.size)
    }

    @Test fun whatWasWishedBeforeIsNotOfferedAgain() {
        theirs(FriendBook(friendId = anna, remoteId = 2, title = "Das Versprechen", authors = "Friedrich Dürrenmatt, Peter Bichsel"))
        appDoes { container.library.addBook(Book(title = "Das Versprechen", authors = "Friedrich Dürrenmatt", status = ReadingStatus.WISHLIST, ownership = Ownership.NOT_OWNED)) }
        shelfOf(anna)
        open("Das Versprechen")
        waitForTag("friendWished")
        assertTrue(says("Auf deiner Wunschliste"))
    }

    // ---- what is on the shelf ----

    @Test fun aBookThatIsReadAgainHasNoEndYet() {
        theirs(
            FriendBook(friendId = anna, remoteId = 1, title = "Emma", rating = 4f, status = ReadingStatus.READING, startedOn = 20_800, finishedOn = 20_500),
            FriendBook(friendId = anna, remoteId = 2, title = "Momo", rating = 4f, status = ReadingStatus.READ, startedOn = 20_400, finishedOn = 20_410),
        )
        shelfOf(anna)
        open("Emma")
        assertTrue(compose.onAllNodesWithText(Dates.format(20_800)).fetchSemanticsNodes().isNotEmpty())
        assertFalse(says(Dates.format(20_500)))
    }

    private fun lists() = theirs(
        FriendBook(friendId = anna, remoteId = 1, title = "Emma", shelves = "Sommer\nKlassiker", status = ReadingStatus.READ, available = true),
        FriendBook(friendId = anna, remoteId = 2, title = "Momo", shelves = "Klassiker\nKlassiker", status = ReadingStatus.READING),
        FriendBook(friendId = anna, remoteId = 3, title = "Dune", ownership = Ownership.NOT_OWNED, status = ReadingStatus.WISHLIST),
    )

    @Test fun everyFilterSaysHowManyBooksItShows() {
        lists()
        shelfOf(anna)
        tap("friendTab")
        // The tab of the card can be chosen as well.
        val card = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected) and !hasTestTag("friendTab")).fetchSemanticsNodes()
            .map { node -> node.config[SemanticsProperties.Text].joinToString(" ") { it.text } }
        assertEquals(listOf("Alle 3", "Besitzt 2", "Ausleihbar 1", "Gelesen 1", "Am Lesen 1", "Wunschliste 1", "Klassiker 2", "Sommer 1"), card)
    }

    // ---- the phone is turned ----

    private fun restorable(page: @Composable () -> Unit) = StateRestorationTester(compose).apply {
        setContent { ShelfmarkTheme("paper") { CompositionLocalProvider(LocalContainer provides container, LocalMotion provides false, content = page) } }
        rest()
    }

    private fun StateRestorationTester.turnThePhone() {
        compose.mainClock.autoAdvance = true
        emulateSavedInstanceStateRestore()
        compose.mainClock.autoAdvance = false
        rest()
    }

    @Test fun whatIsShownOfAShelfStaysWhenThePhoneIsTurned() {
        lists()
        val phone = restorable { FriendLibraryScreen(anna, onBack = { backs++ }) }
        waitForTag("friendTab")
        for ((choice, count) in listOf("Klassiker" to "2 Bücher", "Ausleihbar" to "1 Buch", "Am Lesen" to "1 Buch")) {
            tap("friendTab")
            waitForText(choice)
            compose.onAllNodesWithText(choice).onFirst().performClick()
            rest()
            phone.turnThePhone()
            waitFor { has("showAll") && wordsIn("friendNote").let { choice in it && count in it } }
        }
        assertEquals(0, backs)
    }

    private fun wordsIn(tag: String): String = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text) and hasAnyAncestor(hasTestTag(tag))).fetchSemanticsNodes()
        .joinToString(" | ") { node -> node.config[SemanticsProperties.Text].joinToString(" ") { it.text } }

    @Test fun theReasonForANoIsStillThereWhenThePhoneIsTurned() {
        signIn()
        appDoes { container.database.social().upsertLoans(listOf(loan("asked", "Dune", "Frank Herbert", lender = true, anna, "Anna", due = null, state = LoanState.ASKED))) }
        val phone = restorable { LoansScreen(onBack = { }, onOpenBook = { }) }
        tap("loan_decline")
        type("loanReason", "Das lese ich gerade selbst.")
        phone.turnThePhone()
        waitForTag("loanReason")
        assertTrue(says("Das lese ich gerade selbst."))
        // The other side took the question back: there is nothing left to say no to.
        appDoes { container.database.social().upsertLoans(listOf(loan("asked", "Dune", "Frank Herbert", lender = true, anna, "Anna", due = null, state = LoanState.WITHDRAWN))) }
        waitFor { !has("loanReason") }
    }

    @Test fun theDayForAYesIsStillBeingChosenWhenThePhoneIsTurned() {
        signIn()
        appDoes { container.database.social().upsertLoans(listOf(loan("asked", "Dune", "Frank Herbert", lender = true, anna, "Anna", due = null, state = LoanState.ASKED))) }
        val phone = restorable { LoansScreen(onBack = { }, onOpenBook = { }) }
        tap("loan_agree")
        tap("dueByDate")
        waitForTag("dueDayOk")
        phone.turnThePhone()
        waitForTag("dueDayOk")
    }

    // ---- the code ----

    /** What "Share code" sends, in the language of a phone. */
    private fun message(language: String, name: String, code: String): String {
        val context: Context = app.createConfigurationContext(Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) })
        return context.getString(R.string.server_code_message, name, code)
    }

    @Test fun theCodeIsFoundInTheMessageItWasSentWith() {
        for (language in listOf("de", "en")) for (name in listOf("Anna", "Maria-Laura", "A. Müller")) assertEquals("ZJ242-5U97E", friendCodeIn(message(language, name, "ZJ242-5U97E")))
        assertEquals("ZJ242-5U97E", friendCodeIn("zj242-5u97e\n"))
        assertEquals("ZJ242-5U97E", friendCodeIn("ABCDE-FGHJK, nein: zj242-5u97e!"))
        // What is typed stays as it is typed, also in the middle of a code, and is cut where the field ends.
        for (typed in listOf("", "ZJ2", "ZJ242", "ZJ242-5U9", "ZJX242-5U97E", "ZJ242-5UX97E", "ZJ2425U97E", "ZJ242 5U97E")) assertEquals(typed, friendCodeIn(typed.lowercase()))
        assertEquals("ADD ME IN SHELFM", friendCodeIn("Add me in Shelfmark, this is Anna."))
    }

    @Test fun aMessageCanBePastedAsItIs() {
        signIn(friends = false)
        friends()
        tap("addFriend")
        type("friendCodeField", message("de", "Anna", "ZJ242-5U97E"))
        assertTrue(says("ZJ242-5U97E"))
        assertFalse(says("FÜGE"))
        compose.onNodeWithTag("friendCodeAdd").assertIsEnabled()
    }

    @Test fun aCodeIsNotHandedOnWithoutAName() {
        appDoes { container.settings.setProfileName("") }
        signIn(friends = false)
        friends()
        tap("shareCode")
        waitForText("Dein Name")
        assertNull(shadowOf(app).nextStartedActivity)
        type("nameField", "Ivy")
        tapText("Speichern")
        var sent: Intent? = null
        waitFor { shadowOf(app).nextStartedActivity?.let { sent = it } != null }
        @Suppress("DEPRECATION") val words = sent!!.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!.getStringExtra(Intent.EXTRA_TEXT)
        assertEquals("Füge mich in Shelfmark hinzu, hier ist Ivy. Mein Freundescode: K7PQM-3XTRA", words)
    }

    @Test fun whoHasAnAccountIsToldOfTheCodeAndEverybodyElseOfTheFile() {
        signIn(friends = false)
        friends()
        waitForText("Teile deinen Code")
        assertFalse(says("die Datei"))
    }

    // ---- before anything is read, and when nothing can be written ----

    /** The first moment of a page, before the database has answered. */
    private fun atFirst(page: @Composable () -> Unit) = compose.setContent { ShelfmarkTheme("paper") { CompositionLocalProvider(LocalContainer provides container, LocalMotion provides false, content = page) } }

    @Test fun nobodyIsToldForAMomentThatThereAreNoLoans() {
        signIn()
        atFirst { LoansScreen(onBack = { }, onOpenBook = { }) }
        assertTrue(says("Ausleihen"))
        assertFalse(says("Noch keine Ausleihen"))
        waitForTag("loanCard")
    }

    @Test fun nobodyIsToldForAMomentThatAShelfIsEmpty() {
        lists()
        atFirst { FriendLibraryScreen(anna, onBack = { backs++ }) }
        assertTrue(has("friendNote"))
        assertFalse(says("Hier sind keine Bücher."))
        waitForText("3 Bücher")
        assertEquals(0, backs)
    }

    @Test fun aPhoneWithoutAnyRoomLeftSaysSo() {
        signIn()
        // A file stands where the folder for shared files should be.
        val folder = java.io.File(app.cacheDir, "shared").apply { deleteRecursively() }
        folder.writeText("full")
        try {
            friends()
            scrollTo("friends", "shareLibrary")
            // Out from behind the card index.
            scrollBy("friends", 2_000f)
            tap("shareLibrary")
            waitFor { toast() == "Das liess sich nicht speichern. Ist der Speicher dieses Geräts voll?" }
        } finally {
            folder.delete()
        }
    }

    // ---- what went wrong ----

    @Test fun aProblemThatGoesAwayKeepsItsWords() {
        friends()
        type("accountEmail", "ivy@example.org")
        type("accountPassword", "falsch123")
        tap("signIn")
        waitForTag("accountProblem")
        rest()
        val words = wordsOf("accountProblem")
        assertFalse(words, words.isBlank())
        // The next try takes the words away. While they go they say what they said before.
        val answer = CompletableDeferred<Unit>()
        line.after("grant_type=password") { answer.await() }
        compose.onNodeWithTag("signIn").performClick()
        compose.turnClock(48)
        assertTrue(has("accountProblem"))
        assertEquals(words, wordsOf("accountProblem"))
        answer.complete(Unit)
    }

    @Test fun whatIsReportedCanBeReadInLargeLetters() {
        RuntimeEnvironment.setFontScale(2f)
        try {
            signIn()
            friends()
            tap("friendMenu")
            tap("friendReport")
            waitForTag("reportDialog")
            shot("paper_report_large_day")
            val reasons = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult) and hasAnyAncestor(hasTestTag("reportDialog")), useUnmergedTree = true).fetchSemanticsNodes().filter { it.inReason() }
            assertEquals(6, reasons.size)
            reasons.forEach { node ->
                val found = ArrayList<TextLayoutResult>()
                node.config[SemanticsActions.GetTextLayoutResult].action!!(found)
                val laid = found.single()
                assertFalse(laid.layoutInput.text.text, (0 until laid.lineCount).any(laid::isLineEllipsized))
            }
        } finally {
            RuntimeEnvironment.setFontScale(1f)
        }
    }

    private fun SemanticsNode.inReason(): Boolean = generateSequence(parent) { it.parent }.any { node -> SemanticsProperties.TestTag in node.config && node.config[SemanticsProperties.TestTag].startsWith("reportReason_") }
}
