package ch.schmidtbit.shelfmark

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.LoanAction
import ch.schmidtbit.shelfmark.data.model.LoanNewsKind
import ch.schmidtbit.shelfmark.data.model.LoanState
import ch.schmidtbit.shelfmark.data.repo.SyncResult
import ch.schmidtbit.shelfmark.data.server.HttpPoster
import ch.schmidtbit.shelfmark.data.server.ServerApi
import ch.schmidtbit.shelfmark.data.server.ServerConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What the reader does while a look at the server is on its way, and two devices of one account of which one is slow. */
@RunWith(RobolectricTestRunner::class)
class TwoAtOnceTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = FakeServer()
    private val config = ServerConfig("https://example.supabase.co", "sb_publishable_test")
    private val phones = ArrayList<Phone>()

    private fun phone(name: String, poster: HttpPoster = server, clock: () -> Long = System::currentTimeMillis) =
        Phone(ApplicationProvider.getApplicationContext<Context>(), folder, name, poster, config, clock = clock).also { phones += it }

    @After fun closePhones() = phones.forEach { it.close() }

    /** Everybody has an account, and Anna is a friend of all the [others]. */
    private suspend fun friends(anna: Phone, vararg others: Phone) {
        (listOf(anna) + others).forEach { assertTrue(it.join() is SyncResult.Done) }
        others.forEach { it.server.addFriend(anna.settings.current().friendCode).getOrThrow() }
        assertTrue(anna.server.sync() is SyncResult.Done)
    }

    private suspend fun code(phone: Phone) = phone.settings.current().friendCode

    @Test fun nobodyWaitsForALookThatTakesLongAndItTakesNothingBack() = runBlocking {
        val (anna, ben) = phone("Anna") to phone("Ben")
        val (cleo, dora) = phone("Cleo") to phone("Dora")
        ben.library.addBook(Book(title = "Momo"))
        friends(anna, ben, dora)
        cleo.join()
        // The library of Anna goes up on a very slow line. The server has said how things stand before that.
        val (sending, arrived) = CompletableDeferred<Unit>() to CompletableDeferred<Unit>()
        anna.library.addBook(Book(title = "Emma"))
        anna.line.before = { url -> if (url.endsWith("vault_push") || url.endsWith("vault_patch")) { sending.complete(Unit); arrived.await() } }
        val look = anna.scope.async { anna.server.sync() }
        sending.await()
        withTimeout(20_000) {
            assertEquals("Cleo", anna.server.addFriend(code(cleo), look = false).getOrThrow())
            // On the page at once, though nothing of the shelf is here yet.
            assertTrue(anna.social.getFriend(cleo.id)!!.online)
            assertNull(anna.server.loanAsk(anna.social.friendBooks(ben.id).first().single(), "", look = false))
            assertEquals(LoanState.ASKED, anna.social.loans.first().single().state)
            assertNull(anna.server.block(dora.id, "Dora"))
            assertNull(anna.server.newCode())
        }
        assertFalse(look.isCompleted)
        val fresh = code(anna)
        suspend fun asSheLeftIt() {
            assertTrue(anna.social.getFriend(cleo.id)!!.online)
            assertNotNull(anna.social.getFriend(ben.id))
            assertNull(anna.social.getFriend(dora.id))
            assertEquals(listOf("Dora"), anna.social.blocked.first().map { it.name })
            assertEquals(LoanState.ASKED, anna.social.loans.first().single().state)
            assertEquals(fresh, code(anna))
        }
        arrived.complete(Unit)
        // What the server said at the beginning of that look is older than all of this.
        assertTrue(look.await() is SyncResult.Done)
        asSheLeftIt()
        assertTrue(anna.server.sync() is SyncResult.Done)
        asSheLeftIt()
        assertEquals(1, (ben.server.sync() as SyncResult.Done).news.size)
    }

    @Test fun whatAnOlderAnswerHadToSayIsSaidByTheNextLook() = runBlocking {
        val (anna, ben) = phone("Anna") to phone("Ben")
        anna.library.addBook(Book(title = "Emma"))
        friends(anna, ben)
        ben.server.sync()
        assertNull(ben.server.loanAsk(ben.social.friendBooks(anna.id).first().single(), ""))
        // The question is in the answer, and Anna gets herself a new code before it is taken in.
        anna.line.after("shelfmark_sync") { assertNull(anna.server.newCode()) }
        assertTrue((anna.server.sync() as SyncResult.Done).news.isEmpty())
        assertEquals(listOf(LoanNewsKind.ASKED), (anna.server.sync() as SyncResult.Done).news.map { it.kind })
        assertTrue((anna.server.sync() as SyncResult.Done).news.isEmpty())
    }

    @Test fun callsThatNeedAFreshTokenAtTheSameTimeRenewItOnce() = runBlocking {
        var clock = System.currentTimeMillis()
        val anna = phone("Anna", clock = { clock })
        anna.join()
        clock += 2 * 3_600_000
        server.time += 2 * 3_600_000
        val before = server.calls["token"] ?: 0
        // The server takes its time, so that all of them have asked before the first one has the new token.
        anna.line.before = { url -> if ("refresh_token" in url) delay(300) }
        val answers = listOf(
            anna.scope.async { anna.server.newCode() },
            anna.scope.async { (anna.server.sync() as? SyncResult.Failed)?.reason },
            anna.scope.async { anna.server.unblock("nobody") },
            anna.scope.async { anna.server.removeFriend("nobody") },
        ).awaitAll()
        assertEquals(listOf(null, null, null, null), answers)
        assertEquals(before + 1, server.calls["token"])
        // A sign-in that the server has ended is over here as well, whoever notices.
        server.revokeAll()
        clock += 2 * 3_600_000
        assertEquals("signed_out", anna.server.newCode())
        assertFalse(anna.settings.current().signedIn)
    }

    @Test fun whatComesInAfterSigningOutIsNotTakenIn() = runBlocking {
        val leaving = listOf<suspend (Phone) -> Unit>({ it.server.signOut() }, { assertNull(it.server.deleteAccount()) })
        leaving.forEachIndexed { n, leave ->
            for (call in listOf("shelfmark_loan_ask", "shelfmark_add_friend", "shelfmark_new_code", "shelfmark_block")) {
                val (anna, ben) = phone("Anna$n") to phone("Ben$n")
                val cleo = phone("Cleo$n")
                ben.library.addBook(Book(title = "Momo"))
                friends(anna, ben)
                cleo.join()
                val momo = anna.social.friendBooks(ben.id).first().single()
                // The server has answered, and Anna is gone before it is heard here.
                val (said, gone) = CompletableDeferred<Unit>() to CompletableDeferred<Unit>()
                anna.line.after(call) { said.complete(Unit); gone.await() }
                val tap = anna.scope.async {
                    when (call) {
                        "shelfmark_loan_ask" -> anna.server.loanAsk(momo, "", look = false)
                        "shelfmark_add_friend" -> anna.server.addFriend(code(cleo), look = false).getOrThrow()
                        "shelfmark_new_code" -> anna.server.newCode()
                        else -> anna.server.block(ben.id, "Ben")
                    }
                }
                said.await()
                leave(anna)
                gone.complete(Unit)
                tap.await()
                assertEquals(call, emptyList<Any>(), anna.social.loans.first() + anna.social.blocked.first())
                assertNull(call, anna.social.getFriend(cleo.id))
                assertEquals(call, "", code(anna))
                assertFalse(call, anna.settings.current().signedIn)
            }
        }
    }

    @Test fun theReminderGoesFromEveryDeviceOnceTheBookWasGivenBack() = runBlocking {
        val (anna, ben) = phone("Anna") to phone("Ben")
        anna.library.addBook(Book(title = "Emma"))
        friends(anna, ben)
        ben.server.sync()
        assertNull(ben.server.loanAsk(ben.social.friendBooks(anna.id).first().single(), ""))
        val id = ben.social.loans.first().single().id
        assertNull(anna.server.loanAct(id, LoanAction.AGREE, due = 20_000))
        assertNull(anna.server.loanAct(id, LoanAction.HAND))
        assertNull(ben.server.loanAct(id, LoanAction.RECEIVE))
        // Due today, and both devices of Ben have said so.
        val tablet = phone("Tablet")
        assertEquals(listOf(id), (tablet.server.signIn(ben.email, ben.password) as SyncResult.Done).due.map { it.id })
        // What he says on the phone takes the reminder off the tablet as well, and once is enough.
        assertNull(ben.server.loanAct(id, LoanAction.GIVE_BACK))
        assertEquals(listOf(id), (tablet.server.sync() as SyncResult.Done).back)
        assertEquals(emptyList<String>(), (tablet.server.sync() as SyncResult.Done).back)
        assertEquals(emptyList<String>(), (anna.server.sync() as SyncResult.Done).back)
    }

    /** How often this phone hands out its shelf from now on, as a whole or in parts. */
    private fun handouts(phone: Phone): () -> Int {
        var times = 0
        phone.line.before = { url -> if (url.endsWith("shelfmark_publish") || url.endsWith("shelfmark_publish_patch")) times++ }
        return { times }
    }

    @Test fun anOlderShelfThatArrivesLastIsPutRight() = runBlocking {
        val (anna, ben) = phone("Anna") to phone("Ben")
        val emma = anna.library.addBook(Book(title = "Emma", rating = 5f, review = "Nur für mich"))
        friends(anna, ben)
        val tablet = phone("Tablet")
        assertTrue(tablet.server.signIn(anna.email, anna.password) is SyncResult.Done)
        suspend fun seen() = ben.run { server.sync(); social.friendBooks(anna.id).first().single() }
        // The tablet is on a slow line: its star is saved, and the shelf for friends still on its way.
        val (sending, arrived) = CompletableDeferred<Unit>() to CompletableDeferred<Unit>()
        tablet.line.before = { url -> if ("shelfmark_publish" in url) { sending.complete(Unit); arrived.await() } }
        tablet.library.modify(emma) { it.copy(rating = 4f) }
        val slow = tablet.scope.async { tablet.server.sync() }
        sending.await()
        // On the phone Anna decides that friends see no ratings and reviews any more.
        anna.settings.setShareOptions(status = true, ratings = false)
        assertTrue(anna.server.sync() is SyncResult.Done)
        assertEquals("", seen().review)
        arrived.complete(Unit)
        assertTrue(slow.await() is SyncResult.Done)
        assertEquals("Nur für mich", seen().review)
        // The phone has nothing new of its own, and still sees to it that friends have what it handed out.
        val (byPhone, byTablet) = handouts(anna) to handouts(tablet)
        assertTrue(anna.server.sync() is SyncResult.Done)
        assertEquals("", seen().review)
        assertEquals(1, byPhone())
        // And then both are quiet.
        repeat(4) {
            tablet.server.sync()
            anna.server.sync()
        }
        assertEquals(1, byPhone())
        assertEquals(0, byTablet())
        assertEquals("", seen().review)
    }

    @Test fun twoDevicesDoNotAnswerEachOtherForEver() = runBlocking {
        val (anna, ben) = phone("Anna") to phone("Ben")
        val emma = anna.library.addBook(Book(title = "Emma"))
        friends(anna, ben)
        val byPhone = handouts(anna)
        // Another device that always has the last word, with a shelf that is never quite the same.
        var words = 0
        suspend fun other() = ServerApi(config, server, anna.settings.current().accessToken).publish(
            buildJsonObject { put("app", "shelfmark"); put("v", 1); put("type", "library"); putJsonObject("library") { put("ownerId", anna.id); put("words", ++words) } },
        )
        repeat(5) {
            other()
            assertTrue(anna.server.sync() is SyncResult.Done)
        }
        assertEquals(1, byPhone())
        // A change of her own goes out as always, and may be put right once again.
        anna.library.modify(emma) { it.copy(rating = 3f) }
        assertTrue(anna.server.sync() is SyncResult.Done)
        assertEquals(2, byPhone())
        repeat(5) {
            other()
            assertTrue(anna.server.sync() is SyncResult.Done)
        }
        assertEquals(3, byPhone())
        // What comes much later was not under way at the same time. It is nothing to answer.
        anna.library.modify(emma) { it.copy(rating = 4f) }
        assertTrue(anna.server.sync() is SyncResult.Done)
        server.time += 10 * 60_000
        other()
        assertTrue(anna.server.sync() is SyncResult.Done)
        assertEquals(4, byPhone())
    }
}
