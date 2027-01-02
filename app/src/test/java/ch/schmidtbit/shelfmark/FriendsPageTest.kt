package ch.schmidtbit.shelfmark

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import ch.schmidtbit.shelfmark.data.model.LoanState
import ch.schmidtbit.shelfmark.data.model.Ownership
import ch.schmidtbit.shelfmark.data.repo.SyncResult
import ch.schmidtbit.shelfmark.ui.friends.FriendsScreen
import ch.schmidtbit.shelfmark.ui.friends.LoansScreen
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** The cards of the friends, the pocket with the loans, and the page of the loans behind it (tools/render/reference/PAGES.md, "Friends", "Loans"). */
class FriendsPageTest : PaperPageTest() {
    private var went = ""

    private fun friends(night: Boolean = false, letters: Float = 1f) {
        show(night, tab = 4, letters = letters) { FriendsScreen(onOpenFriend = { went = "friend $it" }, onLoans = { went = "loans" }, onSettings = { went = "settings" }) }
        waitForTag("friends")
        // The cards come from the database, which takes its time on a busy machine.
        if (appDoes { container.social.friends.first() }.isNotEmpty()) waitForTag("friendCard")
        rest()
    }

    private fun loans(night: Boolean = false, letters: Float = 1f) {
        show(night, letters = letters) { LoansScreen(onBack = { went = "back" }, onOpenBook = { went = "book $it" }) }
        waitForTag("loans")
        rest()
    }

    // ---- as in the pictures ----

    @Test fun theFriendsByDay() {
        signIn()
        friends()
        shot("paper_friends_day")
        scrollBy("friends", 2000f)
        shot("paper_friends_day_2")
        tap("tabFriends")
        shot("paper_friends_card_day")
    }

    @Test fun theFriendsAtNight() {
        signIn()
        friends(night = true)
        shot("paper_friends_night")
        scrollBy("friends", 2000f)
        shot("paper_friends_night_2")
    }

    @Test fun nobodyIsSignedInByDay() {
        friends()
        shot("paper_friends_signed_out_day")
        // Without an account there is no code, and nobody to add by it.
        assertTrue(has("accountCard"))
        assertFalse(has("friendCode") || has("addFriend") || has("onlineCard"))
        compose.onNodeWithTag("signIn").assertIsNotEnabled()
        type("accountEmail", "ivy@example.org")
        type("accountPassword", "geheim123")
        compose.onNodeWithTag("signIn").assertIsEnabled()
        compose.onNodeWithTag("signUp").assertIsEnabled()
    }

    @Test fun nobodyIsSignedInAtNight() { friends(night = true); shot("paper_friends_signed_out_night") }

    private fun allKindsOfLoans() {
        signIn()
        appDoes {
            container.database.social().upsertLoans(
                listOf(
                    loan("asked", "Dune", "Frank Herbert", lender = true, anna, "Anna", due = null, state = LoanState.ASKED).copy(note = "Für die Ferien?"),
                    loan("agreed", "Emma", "Jane Austen", lender = false, anna, "Anna", due = LocalDate.of(2027, 1, 20), state = LoanState.AGREED),
                    loan("over", "Der Process", "Franz Kafka", lender = false, jonas, "Jonas", due = null, state = LoanState.DECLINED).copy(reason = "Das lese ich gerade selbst."),
                ),
            )
        }
    }

    @Test fun theLoansByDay() {
        allKindsOfLoans()
        loans()
        shot("paper_loans_day")
        scrollBy("loans", 700f)
        shot("paper_loans_day_2")
    }

    @Test fun theLoansAtNight() { allKindsOfLoans(); loans(night = true); shot("paper_loans_night") }

    // ---- a friend ----

    @Test fun aCardOpensTheLibraryOfItsFriendAndItsDotsDoNot() {
        signIn()
        friends()
        val card = node("friendCard").config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" | ") { it.text }
        assertTrue(card, card.startsWith("Anna | 48 Bücher | "))
        assertTrue(card, "Mai 2026" in card || "MAI 2026" in card)
        tap("friendCard")
        assertEquals("friend $anna", went)
        went = ""
        tap("friendMenu")
        waitForTag("friendRemove")
        shot("paper_friend_menu_day")
        assertTrue(has("friendBlock") && has("friendReport"))
        assertEquals("", went)
        tap("friendBlock")
        waitForTag("blockDialog")
        shot("paper_block_day")
    }

    @Test fun aFriendWhoseShelfCameAsAFileHasADateAndCannotBeBlocked() {
        signIn(friends = false)
        appDoes { befriend("a-file", "Clara", since = 0, books = 7, online = false) }
        friends()
        val card = wordsOf("friendCard")
        assertTrue(card, "7 Bücher" in card && "geteilt am 20.12.2026" in card)
        assertFalse(has("friendSince", unmerged = true) || has("friendOnline", unmerged = true))
        tap("friendMenu")
        waitForTag("friendRemove")
        assertFalse(has("friendBlock") || has("friendReport"))
    }

    // ---- the loans in their pocket ----

    @Test fun thePocketSaysWhatIsOnItsSlipAndOpensTheLoans() {
        signIn()
        friends()
        val said = wordsOf("allLoans")
        // The nearest day first, and what a screen reader hears are the sentences of the loans.
        assertTrue(said, said.indexOf("«Stiller» von Jonas") in 0 until said.indexOf("«Babel» für Anna"))
        assertTrue(said, "War am 23.12.2026 fällig" in said && "1 Buch bei dir, 1 bei Freunden" in said)
        assertFalse(has("loansWaiting", unmerged = true))
        tap("allLoans")
        assertEquals("loans", went)
    }

    @Test fun whatWaitsForAnAnswerIsAFlagOnThePocket() {
        allKindsOfLoans()
        friends()
        waitFor { has("loansWaiting", unmerged = true) }
        assertTrue(wordsOf("allLoans"), "Wartet auf deine Antwort: 1" in wordsOf("allLoans"))
    }

    @Test fun anEmptyPocketSaysSoUnlessABookIsLentByHand() {
        appDoes {
            container.library.allBooks().filter { it.lentTo.isNotBlank() || it.ownership == Ownership.BORROWED }.forEach { book ->
                container.library.modify(book.id) { it.copy(ownership = Ownership.OWNED, lentTo = "", lentSince = null, borrowedFrom = "", loanId = "") }
            }
        }
        signIn(friends = false)
        friends()
        scrollTo("friends", "allLoans")
        waitForText("Nichts verliehen, nichts geliehen")
        shot("paper_friends_none_day")
        val dune = book("Dune").id
        appDoes { container.library.modify(dune) { it.copy(lentTo = "Mama", lentSince = today) } }
        waitFor { !says("Nichts verliehen, nichts geliehen") }
    }

    // ---- the reader's own card ----

    @Test fun aNewCodeIsAskedForAndThenStandsOnTheCard() {
        val joined = appDoes { container.server.signUp("ivy@example.org", "geheim123") }
        assertTrue(joined.toString(), joined is SyncResult.Done)
        friends()
        waitForTag("friendCode")
        waitFor { "-" in wordsOf("friendCode") }
        val before = wordsOf("friendCode")
        assertTrue(before, before.startsWith("Dein Freundescode | "))
        tap("codeMenu")
        tap("newCode")
        waitForTag("newCodeDialog")
        shot("paper_new_code_day")
        tap("newCodeConfirm")
        waitFor { wordsOf("friendCode") != before }
        val stored = appDoes { container.settings.settings.first().friendCode }
        assertEquals(stored.chunked(5).joinToString("-"), wordsOf("friendCode").substringAfterLast(" | "))
    }

    @Test fun beforeTheFirstFriendThereHasToBeAName() {
        appDoes { container.settings.setProfileName("") }
        signIn(friends = false)
        friends()
        tap("addFriend")
        waitForText("Dein Name")
        type("nameField", "Ivy")
        tapText("Speichern")
        waitForTag("friendCodeField")
        assertEquals("Ivy", appDoes { container.settings.settings.first().profileName })
        shot("paper_add_friend_day")
        compose.onNodeWithTag("friendCodeAdd").assertIsNotEnabled()
        type("friendCodeField", "k7pqm-3xtra")
        compose.onNodeWithTag("friendCodeAdd").assertIsEnabled()
    }

    // ---- nothing is cut off ----

    @Test @Config(qualifiers = "+w320dp-h640dp") fun longNamesOnANarrowPhone() {
        signIn()
        appDoes {
            befriend(anna, "Annamarie-Charlotte von Hohenlohe-Langenburg", since = moment(2026, 9, 3), books = 1248)
            container.database.social().upsertLoans(listOf(loan("long", "Die unglaubliche Reise des Fakirs, der in einem Schrank feststeckte", "Romain Puértolas", lender = true, anna, "Annamarie-Charlotte von Hohenlohe-Langenburg", due = LocalDate.of(2026, 12, 20))))
        }
        friends()
        shot("paper_friends_narrow_day")
        scrollTo("friends", "allLoans")
        shot("paper_friends_narrow_day_2")
    }

    @Test fun lettersTwiceAsLarge() {
        signIn()
        friends(letters = 2f)
        shot("paper_friends_large_day")
        scrollTo("friends", "allLoans")
        shot("paper_friends_large_day_2")
        assertEquals(2, compose.onAllNodesWithTag("friendCard").fetchSemanticsNodes().size)
    }

    @Test @Config(qualifiers = "+w320dp-h640dp") fun theLoansInLargeLettersOnANarrowPhone() { allKindsOfLoans(); loans(letters = 2f); shot("paper_loans_large_day") }

    // ---- the page of the loans ----

    @Test fun aLoanSaysHowItStandsAndWhatIsExpectedOfTheReader() {
        allKindsOfLoans()
        loans()
        waitForText("Wartet auf dich")
        waitForText("Anna möchte dieses Buch ausleihen.")
        tap("loan_agree")
        waitForTag("dueDialog")
        shot("paper_due_day")
    }

    @Test fun aNoCanBeExplained() {
        allKindsOfLoans()
        loans()
        tap("loan_decline")
        waitForTag("loanReason")
        type("loanReason", "Das lese ich gerade selbst.")
        shot("paper_reason_day")
    }

    @Test fun wordsOfTheOtherSideCanBeReported() {
        allKindsOfLoans()
        loans()
        tap("friendReport")
        waitForTag("reportDialog")
        tap("reportReason_abuse")
        compose.onNodeWithTag("reportSend").assertIsEnabled()
        shot("paper_report_day")
    }
}
