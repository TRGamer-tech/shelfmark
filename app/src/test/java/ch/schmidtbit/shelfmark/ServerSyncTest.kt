package ch.schmidtbit.shelfmark

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import ch.schmidtbit.shelfmark.data.db.AppDatabase
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.BookFormat
import ch.schmidtbit.shelfmark.data.model.BookShelf
import ch.schmidtbit.shelfmark.data.model.FriendBook
import ch.schmidtbit.shelfmark.data.model.Loan
import ch.schmidtbit.shelfmark.data.model.LoanAction
import ch.schmidtbit.shelfmark.data.model.LoanNewsKind
import ch.schmidtbit.shelfmark.data.model.LoanRules
import ch.schmidtbit.shelfmark.data.model.LoanState
import ch.schmidtbit.shelfmark.data.model.Ownership
import ch.schmidtbit.shelfmark.data.model.Purchase
import ch.schmidtbit.shelfmark.data.model.Quote
import ch.schmidtbit.shelfmark.data.model.ReadingSession
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.model.Report
import ch.schmidtbit.shelfmark.data.model.ReportReason
import ch.schmidtbit.shelfmark.data.repo.BackupManager
import ch.schmidtbit.shelfmark.data.repo.CoverStore
import ch.schmidtbit.shelfmark.data.repo.History
import ch.schmidtbit.shelfmark.data.repo.ImportResult
import ch.schmidtbit.shelfmark.data.repo.Keep
import ch.schmidtbit.shelfmark.data.repo.RejectReason
import ch.schmidtbit.shelfmark.data.repo.LibraryRepository
import ch.schmidtbit.shelfmark.data.repo.LoanBooks
import ch.schmidtbit.shelfmark.data.repo.ServerSync
import ch.schmidtbit.shelfmark.data.repo.CustomTheme
import ch.schmidtbit.shelfmark.data.repo.SettingsRepository
import ch.schmidtbit.shelfmark.data.repo.SocialRepository
import ch.schmidtbit.shelfmark.data.repo.SyncResult
import ch.schmidtbit.shelfmark.data.repo.TimerState
import ch.schmidtbit.shelfmark.data.server.AuthApi
import ch.schmidtbit.shelfmark.data.server.AuthException
import ch.schmidtbit.shelfmark.data.server.HttpAnswer
import ch.schmidtbit.shelfmark.data.server.HttpPoster
import ch.schmidtbit.shelfmark.data.server.OkHttpPoster
import ch.schmidtbit.shelfmark.data.server.ServerApi
import ch.schmidtbit.shelfmark.data.server.ServerConfig
import ch.schmidtbit.shelfmark.data.server.ServerException
import ch.schmidtbit.shelfmark.data.share.DocumentPatch
import ch.schmidtbit.shelfmark.data.share.ShareCodec
import ch.schmidtbit.shelfmark.data.share.SharedLibrary
import ch.schmidtbit.shelfmark.data.share.SharedBook
import ch.schmidtbit.shelfmark.data.share.Envelope
import ch.schmidtbit.shelfmark.data.share.VaultPrefs
import ch.schmidtbit.shelfmark.ui.friends.loanProblemRes
import ch.schmidtbit.shelfmark.ui.friends.serverProblemRes
import ch.schmidtbit.shelfmark.util.Dates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * The server, rebuilt in memory with the rules of supabase/schema.sql and of Supabase's
 * sign-in, so the app's side can be tested without a network. [LiveServerTest] runs the
 * same stories against the real SQL.
 */
class FakeServer : HttpPoster {
    private class User(val id: String, val password: String, var confirmed: Boolean)
    private class Profile(var name: String, var code: String)
    private class Vault(var revision: Long, var payload: JsonElement, var savedAt: Long)

    /** A row of shelfmark.vault_history: a library as it was before something replaced it. */
    private class Kept(val revision: Long, val payload: JsonElement, val savedAt: Long)

    /** A row of shelfmark.loans. */
    private class LoanRow(
        val id: String,
        val lender: String,
        val borrower: String,
        val bookId: Long,
        val book: JsonObject,
        val note: String,
        val askedAt: Long,
        var state: String = "asked",
        var reason: String = "",
        var dueOn: Long? = null,
        var agreedAt: Long? = null,
        var handedAt: Long? = null,
        var receivedAt: Long? = null,
        var givenBackAt: Long? = null,
        var closedAt: Long? = null,
        var updatedAt: Long = askedAt,
        var updatedBy: String? = null,
        var hiddenByLender: Boolean = false,
        var hiddenByBorrower: Boolean = false,
    )

    /** A row of shelfmark.reports that nobody has dealt with yet: who reported whom, what of theirs, and why. */
    data class Reported(val from: String, val person: String, val kind: String, val ref: String, val reason: String, val words: String)

    private val users = LinkedHashMap<String, User>()
    private val tokens = HashMap<String, Pair<String, Long>>()
    private val refreshTokens = HashMap<String, String>()
    /** Which refresh token came with which access token: the two are one sign-in on one device. */
    private val sessions = HashMap<String, String>()
    private val profiles = LinkedHashMap<String, Profile>()
    private val friendships = HashSet<Pair<String, String>>()
    /** Since when two are friends, and on whose side the other one came by the friend code. */
    private val friendsSince = HashMap<Pair<String, String>, Long>()
    private val joined = HashSet<Pair<String, String>>()
    private val history = HashMap<String, MutableList<Kept>>()
    private val libraries = HashMap<String, Pair<Long, JsonElement>>()
    private val loans = ArrayList<LoanRow>()
    private val vaults = HashMap<String, Vault>()
    /** Who blocked whom, the name they had at that moment, and when that was. */
    private val blocks = HashMap<Pair<String, String>, Pair<String, Long>>()
    /** What is waiting for whoever runs the server. */
    val reports = ArrayList<Reported>()
    private val operators = HashSet<String>()
    /** Cover photos by their path, "<user id>/<file name>". */
    val pictures = HashMap<String, ByteArray>()
    private var stamp = 1_000L
    private var codes = 0

    /** Set to make every call fail the way a phone without reception does. */
    var offline = false
    /** New accounts have to confirm their address before they can sign in, as on a project that asks for it. */
    var confirmEmail = false
    /** The clock of the server, in milliseconds. Tokens run out by it. */
    var time = 1_795_400_000_000L
    var tokenSeconds = 3600L
    val calls = HashMap<String, Int>()
    /** The server has sent all the mails it may for now: a new account that needs one is refused. */
    var mailsSpent = false
    /** Where the last sign-up asked the confirmation mail to lead back to, if it named a page. */
    var returnTo: String? = null
    /** A project whose schema.sql is the one from before the loans: it has no functions for them, and its sync names none. */
    var beforeLoans = false
    /** A project whose schema.sql is the one from before earlier versions were kept and before it said who joined by whose code. */
    var beforeHistory = false
    /** A project whose schema.sql is the one from before somebody could be blocked or reported. */
    var beforeBlocking = false
    /** A project whose schema.sql is the one that takes and gives the library as a whole only. */
    var beforePatches = false
    /** How many bytes the app has sent to the functions, and how many it got, since this was last set to 0. */
    var sent = 0L
    var received = 0L
    /** Saves of the whole library in between end the row of these. */
    private val patches = HashMap<String, MutableMap<Long, JsonObject>>()
    /** What changed on the shelves for friends: when it was published, when the one before was, and the change. */
    private val shelfPatches = HashMap<String, MutableList<Triple<Long, Long, JsonObject>>>()
    /** Takes no single changes, whatever is in them. */
    var refusesParts = false
    private val inParts: Boolean get() = !beforePatches && !beforeLoans && !beforeHistory && !beforeBlocking
    /** What the server would not take for its size. */
    var mostBytes = 12_000_000
    var mostShelf = 4_000_000
    /** The storage refuses to remove anything, as it does while it is down. */
    var storageStuck = false
    /** So many pictures the folder of an account holds. What comes after that is refused. */
    var mostPictures = Int.MAX_VALUE
    /** A picture of more bytes than this is refused. */
    var heaviest = Int.MAX_VALUE
    /** The line breaks when so many pictures have gone up. */
    var breaksAfter = Int.MAX_VALUE

    fun knows(email: String): Boolean = users[email.lowercase()]?.let { it.id in profiles } == true
    fun hasAccount(email: String): Boolean = email.lowercase() in users
    fun idOf(email: String): String = users.getValue(email.lowercase()).id
    /** The states of the loans somebody is part of, hidden ones included, in the order they were asked. */
    fun loanStatesOf(email: String): List<String> = users[email.lowercase()]?.let { user -> loans.filter { it.lender == user.id || it.borrower == user.id }.map { it.state } }.orEmpty()
    fun revisionOf(email: String): Long = users[email.lowercase()]?.let { vaults[it.id]?.revision } ?: 0
    fun confirm(email: String) { users.getValue(email.lowercase()).confirmed = true }
    /** This account is entered as that of whoever runs the server. */
    fun runBy(email: String) { operators += idOf(email) }
    /** Ends every sign-in, as changing the password would. */
    fun revokeAll() { tokens.clear(); refreshTokens.clear(); sessions.clear() }

    private class Refusal(val reason: String) : Exception()
    private class AuthRefusal(val status: Int, val code: String) : Exception()
    private fun refuse(reason: String): Nothing = throw Refusal(reason)

    /** Looks random, but is the same in every run. */
    private fun newCode(): String = java.util.Random(7L + ++codes).let { random -> (1..10).map { "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"[random.nextInt(32)] }.joinToString("") }

    private fun session(email: String, user: User): JsonObject {
        val access = "access-" + UUID.randomUUID()
        val refresh = "refresh-" + UUID.randomUUID()
        tokens[access] = user.id to time / 1000 + tokenSeconds
        refreshTokens[refresh] = email
        sessions[access] = refresh
        return buildJsonObject {
            put("access_token", access)
            put("refresh_token", refresh)
            put("expires_in", tokenSeconds)
            put("expires_at", time / 1000 + tokenSeconds)
            put("user", buildJsonObject { put("id", user.id); put("email", email) })
        }
    }

    override suspend fun post(url: String, headers: Map<String, String>, body: String): HttpAnswer {
        if (offline) throw IOException("no connection")
        if (headers["apikey"].isNullOrBlank()) return HttpAnswer(401, """{"message":"No API key found in request"}""")
        val args = Json.parseToJsonElement(body.ifBlank { "{}" }).jsonObject
        fun text(name: String) = (args[name] as? JsonPrimitive)?.content.orEmpty()
        return synchronized(this) {
            try {
                if ("/auth/v1/" in url) return@synchronized auth(url.substringAfter("/auth/v1/"), ::text, headers["Authorization"]?.removePrefix("Bearer "))
                if ("/storage/v1/object/list/" in url) return@synchronized list(args, headers)
                val function = url.substringAfterLast("/rpc/")
                calls[function] = (calls[function] ?: 0) + 1
                val bearer = headers["Authorization"]?.removePrefix("Bearer ")
                val caller = when {
                    bearer == null || bearer == headers["apikey"] -> null
                    else -> tokens[bearer]?.takeIf { it.second > time / 1000 }?.first
                        ?: return@synchronized HttpAnswer(401, """{"code":"PGRST301","message":"JWT expired"}""")
                }
                sent += body.toByteArray().size
                HttpAnswer(200, run(function, args, ::text, caller).toString()).also { received += it.body.toByteArray().size }
            } catch (e: Refusal) {
                when (e.reason) {
                    "missing" -> HttpAnswer(404, """{"code":"PGRST202","message":"Could not find the function"}""")
                    "denied" -> HttpAnswer(401, """{"code":"42501","message":"permission denied for function"}""")
                    else -> HttpAnswer(400, buildJsonObject { put("code", "P0001"); put("message", "shelfmark:" + e.reason) }.toString())
                }
            } catch (e: AuthRefusal) {
                HttpAnswer(e.status, buildJsonObject { put("code", e.status); put("error_code", e.code); put("msg", e.code) }.toString())
            }
        }
    }

    /** What is in a folder of the storage. Everybody sees their own folder and nothing of anybody else's. */
    private fun list(args: JsonObject, headers: Map<String, String>): HttpAnswer {
        calls["storage_list"] = (calls["storage_list"] ?: 0) + 1
        val caller = headers["Authorization"]?.removePrefix("Bearer ")?.let { tokens[it] }?.takeIf { it.second > time / 1000 }?.first
        val folder = (args["prefix"] as? JsonPrimitive)?.content.orEmpty().trim('/')
        val limit = (args["limit"] as? JsonPrimitive)?.longOrNull?.toInt() ?: 100
        val offset = (args["offset"] as? JsonPrimitive)?.longOrNull?.toInt() ?: 0
        val names = if (caller == null || folder != caller) emptyList() else pictures.keys.filter { it.startsWith("$folder/") }.map { it.removePrefix("$folder/") }.sorted()
        return HttpAnswer(200, JsonArray(names.drop(offset).take(limit).map { buildJsonObject { put("name", it) } }).toString())
    }

    override suspend fun fetch(url: String): ByteArray? {
        if (offline) throw IOException("no connection")
        return synchronized(this) { pictures[url.substringAfter("/storage/v1/object/public/shelfmark-covers/", "")] }
    }

    override suspend fun send(method: String, url: String, headers: Map<String, String>, body: ByteArray?): HttpAnswer {
        if (offline) throw IOException("no connection")
        // The address everybody can open. It needs no sign-in, only the address.
        url.substringAfter("/storage/v1/object/public/shelfmark-covers/", "").takeIf { it.isNotBlank() && method == "GET" }?.let { open ->
            return synchronized(this) { if (open in pictures) HttpAnswer(200, "") else HttpAnswer(400, """{"statusCode":"404","message":"Object not found"}""") }
        }
        val path = url.substringAfter("/storage/v1/object/shelfmark-covers/", "").ifBlank { return HttpAnswer(404, "{}") }
        return synchronized(this) {
            val caller = headers["Authorization"]?.removePrefix("Bearer ")?.let { tokens[it] }?.takeIf { it.second > time / 1000 }?.first
            // Everybody writes below a folder named after their own user id, and nowhere else.
            if (caller == null || path.substringBefore('/') != caller) return@synchronized HttpAnswer(400, """{"statusCode":"403","message":"new row violates row-level security policy"}""")
            if (method == "DELETE") {
                calls["storage_delete"] = (calls["storage_delete"] ?: 0) + 1
                if (storageStuck) return@synchronized HttpAnswer(500, """{"message":"Internal Server Error"}""")
                pictures.remove(path)
            } else {
                val sent = (calls["storage_upload"] ?: 0) + 1
                if (sent > breaksAfter) throw IOException("the line broke")
                calls["storage_upload"] = sent
                if (path !in pictures && pictures.keys.count { it.startsWith("$caller/") } >= mostPictures) return@synchronized HttpAnswer(400, """{"statusCode":"403","message":"new row violates row-level security policy"}""")
                if ((body?.size ?: 0) > heaviest) return@synchronized HttpAnswer(400, """{"statusCode":"413","error":"Payload too large","message":"The object exceeded the maximum allowed size"}""")
                pictures[path] = body ?: ByteArray(0)
            }
            HttpAnswer(200, "{}")
        }
    }

    private fun auth(path: String, text: (String) -> String, bearer: String?): HttpAnswer {
        calls[path.substringBefore('?')] = (calls[path.substringBefore('?')] ?: 0) + 1
        val email = text("email").trim().lowercase()
        return when {
            path.substringBefore('?') == "signup" -> {
                returnTo = path.substringAfter("redirect_to=", "").takeIf { it.isNotEmpty() }?.let { java.net.URLDecoder.decode(it, "UTF-8") }
                if ("@" !in email) throw AuthRefusal(400, "validation_failed")
                if (text("password").length < 6) throw AuthRefusal(422, "weak_password")
                if (email in users) throw AuthRefusal(422, "user_already_exists")
                // The mail service that comes with Supabase sends very few mails per hour.
                if (confirmEmail && mailsSpent) throw AuthRefusal(429, "over_email_send_rate_limit")
                val user = User(UUID.randomUUID().toString(), text("password"), confirmed = !confirmEmail)
                users[email] = user
                // With confirmation asked for, Supabase answers with the user and signs nobody in.
                HttpAnswer(200, (if (confirmEmail) buildJsonObject { put("id", user.id); put("email", email) } else session(email, user)).toString())
            }
            path == "token?grant_type=password" -> {
                val user = users[email]?.takeIf { it.password == text("password") } ?: throw AuthRefusal(400, "invalid_credentials")
                if (!user.confirmed) throw AuthRefusal(400, "email_not_confirmed")
                HttpAnswer(200, session(email, user).toString())
            }
            path == "token?grant_type=refresh_token" -> {
                // A refresh token works once: the next sign-in comes with a new one.
                val owner = refreshTokens.remove(text("refresh_token")) ?: throw AuthRefusal(400, "refresh_token_not_found")
                val user = users[owner] ?: throw AuthRefusal(400, "refresh_token_not_found")
                HttpAnswer(200, session(owner, user).toString())
            }
            path.substringBefore('?') == "logout" -> {
                // Supabase ends every sign-in of the account unless it is told that only this one is meant.
                val user = tokens[bearer]?.first
                val local = path.substringAfter("scope=", "global") == "local"
                val ended = if (local) setOfNotNull(bearer) else tokens.filterValues { it.first == user }.keys.toSet()
                ended.forEach { access -> tokens.remove(access); sessions.remove(access)?.let(refreshTokens::remove) }
                HttpAnswer(204, "")
            }
            path.substringBefore('?') == "recover" -> {
                returnTo = path.substringAfter("redirect_to=", "").takeIf { it.isNotEmpty() }?.let { java.net.URLDecoder.decode(it, "UTF-8") }
                HttpAnswer(200, "{}")
            }
            else -> HttpAnswer(404, "{}")
        }
    }

    /** shelfmark.knows: whether two have anything to do with each other. Nobody can block or report a stranger. */
    private fun knows(me: String, person: String): Boolean = me != person &&
        ((me to person) in friendships || (me to person) in blocks || loans.any { (it.lender == me && it.borrower == person) || (it.lender == person && it.borrower == me) })

    private fun endFriendship(me: String, other: String, moment: Long) {
        for (pair in listOf(me to other, other to me)) {
            friendships -= pair
            friendsSince -= pair
            joined -= pair
        }
        // Whoever ends the friendship ends the open questions with it: their own are taken back,
        // the friend's are answered with a no. A book that is reserved or out stays a loan.
        loans.filter { it.state == "asked" && ((it.lender == me && it.borrower == other) || (it.lender == other && it.borrower == me)) }.forEach {
            it.state = if (it.borrower == me) "withdrawn" else "declined"
            it.closedAt = moment; it.updatedAt = moment; it.updatedBy = me
        }
    }

    /**
     * A loan as one of its two sides sees it, like shelfmark.loan_json: without a word of somebody
     * that side blocked, and with the name they had before.
     */
    private fun loanJson(loan: LoanRow, me: String): JsonObject {
        val peer = if (loan.lender == me) loan.borrower else loan.lender
        val blocked = blocks[me to peer]
        return buildJsonObject {
            put("id", loan.id)
            put("role", if (loan.lender == me) "lender" else "borrower")
            put("peer", peer)
            put("peerName", blocked?.first ?: profiles[peer]?.name.orEmpty())
            put("bookId", loan.bookId)
            put("book", loan.book)
            put("note", if (blocked != null && loan.lender == me) "" else loan.note)
            put("state", loan.state)
            put("reason", if (blocked != null && loan.lender != me && loan.reason != "taken") "" else loan.reason)
            put("dueOn", loan.dueOn)
            put("askedAt", loan.askedAt)
            put("agreedAt", loan.agreedAt)
            put("handedAt", loan.handedAt)
            put("receivedAt", loan.receivedAt)
            put("givenBackAt", loan.givenBackAt)
            put("closedAt", loan.closedAt)
            put("updatedAt", loan.updatedAt)
            put("byMe", loan.updatedBy == me)
        }
    }

    /** shelfmark_loan_act: who may take which step, and from where. Everything else is "not_allowed". */
    private fun loanAct(me: String, args: JsonObject, text: (String) -> String, moment: Long): JsonObject {
        val loan = loans.firstOrNull { it.id == text("p_loan") && (it.lender == me || it.borrower == me) } ?: refuse("unknown_loan")
        val lender = loan.lender == me
        val due = (args["p_due"] as? JsonPrimitive)?.longOrNull
        if (due != null && (due < 0 || due > 100_000)) refuse("invalid")
        val reason = text("p_reason").trim().take(200)
        val action = text("p_action")
        if (action == "hide" && loan.state in OVER) {
            if (lender) loan.hiddenByLender = true else loan.hiddenByBorrower = true
            return loanJson(loan, me)
        }
        when {
            lender && action == "agree" && loan.state == "asked" -> {
                // A book can be promised to one person at a time.
                if (loans.any { it.lender == me && it.bookId == loan.bookId && it.id != loan.id && it.state in HOLDING }) refuse("taken")
                loan.state = "agreed"; loan.agreedAt = moment; loan.dueOn = due
                // Whoever else asked for it is told that it went to somebody else.
                loans.filter { it.lender == me && it.bookId == loan.bookId && it.id != loan.id && it.state == "asked" }.forEach {
                    it.state = "declined"; it.reason = "taken"; it.closedAt = moment; it.updatedAt = moment; it.updatedBy = me
                }
            }
            lender && action == "decline" && loan.state == "asked" -> { loan.state = "declined"; loan.reason = reason; loan.closedAt = moment }
            lender && action == "cancel" && loan.state in setOf("agreed", "handed") -> { loan.state = "cancelled"; loan.reason = reason; loan.closedAt = moment }
            lender && action == "hand" && loan.state == "agreed" -> { loan.state = "handed"; loan.handedAt = moment }
            lender && action == "undo_hand" && loan.state == "handed" -> { loan.state = "agreed"; loan.handedAt = null }
            lender && action == "take_back" && loan.state == "given_back" -> { loan.state = "returned"; loan.closedAt = moment }
            lender && action == "not_returned" && loan.state == "given_back" -> { loan.state = "on_loan"; loan.givenBackAt = null }
            lender && action == "close" && loan.state == "on_loan" -> { loan.state = "returned"; loan.closedAt = moment }
            lender && action == "set_due" && loan.state in HOLDING -> loan.dueOn = due
            !lender && action == "withdraw" && loan.state in setOf("asked", "agreed") -> { loan.state = "withdrawn"; loan.closedAt = moment }
            !lender && action == "receive" && loan.state == "handed" -> { loan.state = "on_loan"; loan.receivedAt = moment }
            !lender && action == "not_received" && loan.state == "handed" -> { loan.state = "agreed"; loan.handedAt = null }
            !lender && action == "give_back" && loan.state == "on_loan" -> { loan.state = "given_back"; loan.givenBackAt = moment }
            !lender && action == "undo_give_back" && loan.state == "given_back" -> { loan.state = "on_loan"; loan.givenBackAt = null }
            else -> refuse("not_allowed")
        }
        loan.updatedAt = moment
        loan.updatedBy = me
        return loanJson(loan, me)
    }

    private fun run(function: String, args: JsonObject, text: (String) -> String, caller: String?): JsonElement {
        stamp += 10
        // The moment of this call. Every call has one of its own, as on a server that is not asked twice in a millisecond.
        val moment = time + stamp
        if (function == "shelfmark_ping") {
            // Housekeeping on the way: loans that are over and that both sides have put away.
            loans.removeAll { it.hiddenByLender && it.hiddenByBorrower }
            return buildJsonObject { put("ok", true); put("schema", if (beforeLoans) 2 else if (beforeHistory) 3 else if (beforeBlocking) 4 else if (beforePatches) 5 else 6); put("time", moment) }
        }
        if (beforeLoans && function.startsWith("shelfmark_loan_")) refuse("missing")
        if ((beforeLoans || beforeHistory) && (function == "shelfmark_vault_history" || function == "shelfmark_vault_restore")) refuse("missing")
        if (!inParts && (function in setOf("shelfmark_vault_patch", "shelfmark_publish_patch", "shelfmark_covers_shown") || "p_tag" in args || "p_patches" in args || "p_parts" in args)) refuse("missing")
        val canBlock = !beforeLoans && !beforeHistory && !beforeBlocking
        if (!canBlock && function in setOf("shelfmark_block", "shelfmark_unblock", "shelfmark_report")) refuse("missing")
        // Everything else is for somebody who is signed in.
        val me = caller ?: refuse("denied")
        val profile = profiles.getOrPut(me) { Profile("", newCode()) }
        return when (function) {
            "shelfmark_hello" -> {
                (args["p_name"] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.let { profile.name = it.content }
                buildJsonObject { put("id", me); put("code", profile.code); put("name", profile.name) }
            }
            "shelfmark_new_code" -> { profile.code = newCode(); buildJsonObject { put("code", profile.code) } }
            "shelfmark_add_friend" -> {
                val wanted = text("p_code").uppercase().filter { it.isLetterOrDigit() }
                val friend = profiles.entries.firstOrNull { it.value.code == wanted } ?: refuse("unknown_code")
                if (friend.key == me) refuse("own_code")
                // Whoever was blocked is not told: it looks like a code nobody has. Whoever blocked is.
                if ((friend.key to me) in blocks) refuse("unknown_code")
                if ((me to friend.key) in blocks) refuse("blocked")
                // Friends already: nothing changes, least of all who came by whose code.
                if (friendships.add(me to friend.key)) {
                    friendships += friend.key to me
                    friendsSince[me to friend.key] = moment
                    friendsSince[friend.key to me] = moment
                    // For the owner of the code, the one who typed it in is somebody who joined.
                    joined += friend.key to me
                }
                buildJsonObject { put("id", friend.key); put("name", friend.value.name) }
            }
            "shelfmark_remove_friend" -> { endFriendship(me, text("p_friend"), moment); buildJsonObject { put("ok", true) } }
            "shelfmark_block" -> {
                val person = text("p_person")
                if (!knows(me, person)) refuse("unknown_person")
                // Asked a second time, because the first answer got lost: nothing left to do.
                if ((me to person) !in blocks) {
                    blocks[me to person] = profiles.getValue(person).name to moment
                    endFriendship(me, person, moment)
                    // What is over between the two goes from the caller's list in one go.
                    if (inParts) loans.filter { it.state in OVER && setOf(it.lender, it.borrower) == setOf(me, person) }.forEach { if (it.lender == me) it.hiddenByLender = true else it.hiddenByBorrower = true }
                    profile.code = newCode()
                }
                buildJsonObject { put("ok", true); put("code", profile.code) }
            }
            "shelfmark_unblock" -> { blocks -= me to text("p_person"); buildJsonObject { put("ok", true) } }
            "shelfmark_report" -> {
                val person = text("p_person")
                val loan = text("p_loan")
                val book = text("p_book")
                if (!knows(me, person)) refuse("unknown_person")
                if (text("p_reason") !in setOf("abuse", "hate", "sexual", "spam", "impostor", "other")) refuse("invalid")
                if (loan.isNotEmpty() && loans.none { it.id == loan && setOf(it.lender, it.borrower) == setOf(me, person) }) refuse("unknown_loan")
                val report = Reported(me, person, if (loan.isNotEmpty()) "loan" else if (book.isNotEmpty()) "book" else "person", loan.ifEmpty { book }, text("p_reason"), text("p_words").trim().take(1000))
                val same = reports.indexOfFirst { it.from == me && it.person == person && it.kind == report.kind && it.ref == report.ref }
                if (same < 0 && reports.count { it.from == me } >= 50) refuse("full")
                if (same < 0) reports += report else reports[same] = report
                buildJsonObject { put("ok", true) }
            }
            "shelfmark_publish" -> {
                val library = args.getValue("p_library")
                if (library.toString().toByteArray().size > mostShelf) refuse("too_large")
                fun said(tree: JsonElement?) = (tree as? JsonObject)?.let { JsonObject(it + ("library" to JsonObject((it["library"] as? JsonObject).orEmpty() - "createdAt"))) }
                // Another device of the account hands out the same shelf: that is no news for friends.
                val before = libraries[me]
                if (!inParts || before == null || said(before.second) != said(library)) {
                    libraries[me] = moment to library
                    shelfPatches.remove(me)
                }
                buildJsonObject { put("at", libraries.getValue(me).first) }
            }
            "shelfmark_publish_patch" -> {
                if (refusesParts) refuse("bad_request")
                val (at, library) = libraries[me] ?: refuse("conflict")
                if (at != args["p_at"]?.jsonPrimitive?.longOrNull) refuse("conflict")
                val patch = patchOf(args)
                val fields = patch.on(library.jsonObject.getValue("library").jsonObject)
                libraries[me] = moment to JsonObject(library.jsonObject + ("library" to fields))
                shelfPatches.getOrPut(me) { ArrayList() } += Triple(moment, at, buildJsonObject { put("set", patch.set); put("gone", patch.gone); put("rest", patch.rest) })
                buildJsonObject { put("at", moment); put("holds", holds(fields)) }
            }
            // The mailbox of the borrow requests is closed. A version of the app from before is told that it is too old.
            "shelfmark_send" -> refuse("outdated")
            "shelfmark_loan_ask" -> {
                val friend = text("p_friend")
                val bookId = (args["p_book"] as? JsonPrimitive)?.longOrNull
                if (friend.isBlank() || bookId == null || friend == me) refuse("invalid")
                if ((me to friend) !in friendships) refuse("not_friends")
                val info = args["p_info"] as? JsonObject ?: JsonObject(emptyMap())
                fun word(name: String, limit: Int) = (info[name] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content.orEmpty().take(limit)
                val title = word("title", 10_000).trim().take(300)
                if (title.isEmpty()) refuse("invalid")
                // Asking twice for the same book gives back the question that is still open.
                loans.firstOrNull { it.lender == friend && it.borrower == me && it.bookId == bookId && it.state !in OVER }?.let { return loanJson(it, me) }
                // Reserved for somebody, or in somebody's hands.
                if (loans.any { it.lender == friend && it.bookId == bookId && it.state in HOLDING }) refuse("taken")
                if (loans.count { it.borrower == me && it.state == "asked" } >= 50) refuse("full")
                // Questions that were taken back count as well: each of them stays in the lender's list.
                if (inParts && loans.count { it.borrower == me && it.lender == friend && it.askedAt > moment - 30 * DAY } >= 100) refuse("full")
                val loan = LoanRow(
                    id = UUID.randomUUID().toString(),
                    lender = friend,
                    borrower = me,
                    bookId = bookId,
                    // Only what is known to be there, and no longer than a book needs.
                    book = buildJsonObject {
                        put("title", title)
                        put("authors", word("authors", 300))
                        put("isbn", word("isbn", 20))
                        put("coverUrl", word("coverUrl", 600))
                        put("pageCount", (word("pageCount", 20).toIntOrNull() ?: 0).coerceIn(0, 100_000))
                        put("format", word("format", 20).ifEmpty { "UNKNOWN" })
                    },
                    note = text("p_note").trim().take(300),
                    askedAt = moment,
                    updatedBy = me,
                )
                loans += loan
                loanJson(loan, me)
            }
            "shelfmark_loan_act" -> loanAct(me, args, text, moment)
            "shelfmark_sync" -> {
                val known = (args["p_known"] as? JsonObject).orEmpty()
                val friends = friendships.filter { it.first == me }.map { it.second }.sorted()
                val answer = buildJsonObject {
                    put("id", me)
                    put("code", profile.code)
                    put("name", profile.name)
                    put("friends", buildJsonArray {
                        friends.forEach { f ->
                            add(buildJsonObject {
                                put("id", f)
                                put("name", profiles.getValue(f).name)
                                if (!beforeLoans && !beforeHistory) {
                                    put("joined", (me to f) in joined)
                                    put("since", friendsSince[me to f] ?: 0)
                                }
                            })
                        }
                    })
                    put("libraries", buildJsonArray {
                        val fresh = friends.mapNotNull { f -> libraries[f]?.takeIf { it.first > (known[f]?.jsonPrimitive?.long ?: 0) }?.let { f to it } }
                        // Twenty at a time, the oldest first.
                        (if (inParts) fresh.sortedBy { it.second.first }.take(20).sortedBy { it.first } else fresh).forEach { (f, library) ->
                            val has = known[f]?.jsonPrimitive?.long ?: 0
                            val since = if (text("p_parts") == "true") shelfPatches[f].orEmpty().filter { it.first > has } else emptyList()
                            add(buildJsonObject {
                                put("owner", f)
                                put("at", library.first)
                                if (since.any { it.second == has } && since.sumOf { it.third.toString().length } < library.second.toString().length) {
                                    put("patches", JsonArray(since.map { it.third }))
                                    put("holds", holds(library.second.jsonObject.getValue("library").jsonObject))
                                } else put("payload", library.second)
                            })
                        }
                    })
                    // The newest question first, and nothing the caller has put away.
                    if (!beforeLoans) put("loans", buildJsonArray {
                        loans.filter { (it.lender == me && !it.hiddenByLender) || (it.borrower == me && !it.hiddenByBorrower) }
                            .sortedWith(compareByDescending<LoanRow> { it.askedAt }.thenBy { it.id })
                            .forEach { add(loanJson(it, me)) }
                    })
                    if (canBlock) {
                        put("blocked", buildJsonArray {
                            blocks.filterKeys { it.first == me }.map { (pair, about) -> Triple(pair.second, about.first, about.second) }.sortedWith(compareBy({ it.second }, { it.first }))
                                .forEach { (id, name, at) -> add(buildJsonObject { put("id", id); put("name", name); put("at", at) }) }
                        })
                        // Nobody else gets the field at all.
                        if (me in operators) put("reports", reports.size)
                    }
                    // A leftover of the mailbox, always empty.
                    put("messages", buildJsonArray { })
                    if (inParts) {
                        put("vault", vaults[me]?.revision ?: 0)
                        put("shared", libraries[me]?.first ?: 0)
                        put("schema", 6)
                    }
                }
                val tag = "tag-" + answer.toString().hashCode()
                when {
                    !inParts -> answer
                    tag == text("p_tag") -> buildJsonObject { put("same", true); put("tag", tag); put("time", moment) }
                    else -> JsonObject(answer + mapOf("tag" to JsonPrimitive(tag), "time" to JsonPrimitive(moment)))
                }
            }
            "shelfmark_vault_pull" -> {
                val vault = vaults[me]
                val known = (args["p_known"] as? JsonPrimitive)?.longOrNull ?: 0
                buildJsonObject {
                    put("revision", vault?.revision ?: 0)
                    put("at", vault?.savedAt ?: 0)
                    val since = if (text("p_patches") == "true" && vault != null && known in 1 until vault.revision) (known + 1..vault.revision).map { patches[me]?.get(it) } else listOf(null)
                    if (vault != null && since.none { it == null } && since.sumOf { it.toString().length } < vault.payload.toString().length) {
                        put("payload", JsonNull)
                        put("patches", JsonArray(since.filterNotNull()))
                        put("holds", holds(vault.payload.jsonObject))
                    } else {
                        put("payload", if (vault == null || vault.revision == known) JsonNull else vault.payload)
                    }
                }
            }
            "shelfmark_vault_patch" -> {
                if (refusesParts) refuse("bad_request")
                val vault = vaults[me] ?: refuse("conflict")
                if (vault.revision != (args["p_expected"] as? JsonPrimitive)?.longOrNull) refuse("conflict")
                val patch = patchOf(args)
                val document = patch.on(vault.payload.jsonObject)
                if (document.toString().toByteArray().size > mostBytes) refuse("too_large")
                keepVersion(me, always = false, now = moment)
                vaults[me] = Vault(vault.revision + 1, document, moment)
                patches.getOrPut(me) { HashMap() }[vault.revision + 1] = buildJsonObject { put("set", patch.set); put("gone", patch.gone); put("rest", patch.rest) }
                buildJsonObject { put("revision", vault.revision + 1); put("at", moment); put("holds", holds(document)) }
            }
            "shelfmark_covers_shown" -> {
                val folder = "/shelfmark-covers/$me/"
                val shown = (listOfNotNull(vaults[me]?.payload) + history[me].orEmpty().map { it.payload }).flatMap { ((it as? JsonObject)?.get("books") as? JsonArray).orEmpty() }
                    .mapNotNull { ((it as? JsonObject)?.get("coverUrl") as? JsonPrimitive)?.content?.takeIf { url -> folder in url }?.substringAfter(folder) }
                buildJsonObject { put("names", JsonArray(shown.distinct().map { JsonPrimitive(it) })) }
            }
            "shelfmark_vault_push" -> {
                val expected = (args["p_expected"] as? JsonPrimitive)?.longOrNull
                val current = vaults[me]?.revision ?: 0
                if (expected != null && expected != current) refuse("conflict")
                if (args.getValue("p_payload").toString().toByteArray().size > mostBytes) refuse("too_large")
                keepVersion(me, always = false, now = moment)
                patches.remove(me)
                vaults[me] = Vault(current + 1, args.getValue("p_payload"), moment)
                buildJsonObject { put("revision", current + 1); put("at", stamp) }
            }
            "shelfmark_vault_history" -> buildJsonObject {
                put("versions", buildJsonArray {
                    history[me].orEmpty().sortedByDescending { it.revision }.forEach { kept ->
                        add(buildJsonObject {
                            put("revision", kept.revision)
                            put("at", kept.savedAt)
                            put("books", ((kept.payload as? JsonObject)?.get("books") as? JsonArray)?.size ?: 0)
                        })
                    }
                })
            }
            "shelfmark_vault_restore" -> {
                val vault = vaults[me] ?: refuse("unknown_version")
                val wanted = (args["p_revision"] as? JsonPrimitive)?.longOrNull
                val earlier = history[me].orEmpty().firstOrNull { it.revision == wanted } ?: refuse("unknown_version")
                // What is replaced is kept in turn, so that bringing something back can be taken back.
                keepVersion(me, always = true, now = moment)
                patches.remove(me)
                vaults[me] = Vault(vault.revision + 1, earlier.payload, moment)
                buildJsonObject { put("revision", vault.revision + 1); put("at", moment) }
            }
            "shelfmark_delete_account" -> {
                profiles.remove(me)
                vaults.remove(me)
                history.remove(me)
                libraries.remove(me)
                friendships.removeAll { it.first == me || it.second == me }
                friendsSince.keys.removeAll { it.first == me || it.second == me }
                joined.removeAll { it.first == me || it.second == me }
                loans.removeAll { it.lender == me || it.borrower == me }
                blocks.keys.removeAll { it.first == me || it.second == me }
                reports.removeAll { it.from == me || it.person == me }
                operators -= me
                users.entries.removeAll { it.value.id == me }
                tokens.entries.removeAll { it.value.first == me }
                buildJsonObject { put("ok", true); put("login_kept", false) }
            }
            else -> refuse("missing")
        }
    }

    /** What a save in parts says. Lists by their names, every entry with an id, or it is refused. */
    private fun patchOf(args: JsonObject): DocumentPatch {
        fun part(name: String) = args[name] as? JsonObject ?: JsonObject(emptyMap())
        val set = part("p_set")
        if (set.values.any { list -> list !is JsonArray || list.any { (it as? JsonObject)?.get("id")?.jsonPrimitive?.longOrNull == null } } || part("p_gone").values.any { it !is JsonArray }) refuse("bad_request")
        return DocumentPatch(set, part("p_gone"), part("p_rest"))
    }

    private fun holds(document: JsonObject) = JsonObject(document.filterValues { it is JsonArray }.mapValues { JsonPrimitive((it.value as JsonArray).size) })

    /**
     * shelfmark.keep_version: puts the library as it is among the earlier versions before
     * something replaces it. Not more often than once an hour unless [always], and then
     * tidies up: the five newest stay, and of the older ones the last of each of the five
     * most recent days.
     */
    private fun keepVersion(me: String, always: Boolean, now: Long) {
        val vault = vaults[me] ?: return
        val kept = history.getOrPut(me) { ArrayList() }
        if (!always && kept.any { it.savedAt > now - 3_600_000L }) return
        if (kept.none { it.revision == vault.revision }) kept += Kept(vault.revision, vault.payload, vault.savedAt)
        val newestFirst = kept.sortedWith(compareByDescending<Kept> { it.savedAt }.thenByDescending { it.revision })
        val newest = newestFirst.take(5).map { it.revision }
        val lastOfDay = newestFirst.map { it.savedAt / DAY }.distinct().take(5).map { day -> newestFirst.first { it.savedAt / DAY == day }.revision }
        kept.retainAll { it.revision in newest || it.revision in lastOfDay }
    }

    private companion object {
        const val DAY = 86_400_000L
        val OVER = setOf("returned", "declined", "withdrawn", "cancelled")
        /** The book is reserved or out. */
        val HOLDING = setOf("agreed", "handed", "on_loan", "given_back")
    }
}

/**
 * Stands between a phone and its server, so that a test can have something happen at one
 * exact moment of a sync: right after the server answered a certain call, before the
 * phone goes on with the answer. That is where a reader's tap falls in real life.
 */
class Between(private val real: HttpPoster) : HttpPoster {
    private var function = ""
    private var times = 0
    private var then: suspend () -> Unit = {}

    /** Hears of every call before it goes out. */
    var before: suspend (url: String) -> Unit = {}

    /** After each of the next [times] answers to [function], or to the one that does the same in parts, [then] happens. */
    fun after(function: String, times: Int = 1, then: suspend () -> Unit) {
        this.function = function
        this.times = times
        this.then = then
    }

    override suspend fun post(url: String, headers: Map<String, String>, body: String): HttpAnswer {
        before(url)
        val answer = real.post(url, headers, body)
        if (times > 0 && (url.endsWith(function) || url.endsWith(function.removeSuffix("_push") + "_patch"))) {
            times--
            then()
        }
        return answer
    }

    override suspend fun fetch(url: String): ByteArray? = real.fetch(url)

    override suspend fun send(method: String, url: String, headers: Map<String, String>, body: ByteArray?): HttpAnswer {
        val answer = real.send(method, url, headers, body)
        if (times > 0 && (url.endsWith(function) || url.endsWith(function.removeSuffix("_push") + "_patch"))) {
            times--
            then()
        }
        return answer
    }
}

/** One simulated device with its own database and settings, talking to a shared server. */
class Phone(
    context: Context,
    folder: TemporaryFolder,
    val name: String,
    poster: HttpPoster,
    config: ServerConfig?,
    clockDay: () -> Long = { 20_000 },
    clock: () -> Long = System::currentTimeMillis,
    /** The same device, whose database was damaged: Android has put an empty one in its place, and everything beside it is as it was. */
    before: Phone? = null,
) {
    private val tag: String = before?.tag ?: "${name}_${UUID.randomUUID()}"
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val db = AppDatabase.inMemory(context)
    val settings: SettingsRepository = before?.settings ?: SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "$tag.preferences_pb") })
    /** Every device keeps its photos in a folder of its own, as real phones do. */
    val covers = object : CoverStore(context) {
        override val dir: File get() = File(folder.root, "$tag.covers").apply { mkdirs() }
    }
    val library = LibraryRepository(db, covers)
    val social = SocialRepository(db, settings)
    /** What happens right after the library was looked at, before anything is written over it. */
    var afterLook: suspend () -> Unit = {}
    val backup = object : BackupManager(db, covers) {
        override suspend fun look(prefs: VaultPrefs?): Seen = super.look(prefs).also { afterLook() }
    }
    /** Where a library goes that the choice between account and device replaces. */
    val replacedDir = File(folder.root, "$tag.replaced")
    /** What happens between this phone and its server can be arranged here. */
    val line = Between(poster)
    private val anew = File(folder.root, "$tag.anew").apply { createNewFile() }
    val server = ServerSync(db, settings, social, backup, covers, config, line, File(folder.root, "$tag.base.json"), anew, now = clock, today = clockDay, replacedDir = replacedDir)
    /** An address nobody else has, also on a real server that other test runs use. */
    val email: String = before?.email ?: "${name.lowercase()}-${UUID.randomUUID().toString().take(8)}@shelfmark.test"
    val password = "geheim-$name"
    val id: String get() = runBlocking { settings.current().userId }

    init {
        runBlocking { settings.setProfileName(name) }
    }

    suspend fun join(): SyncResult = server.signUp(email, password) ?: error("$name was asked to confirm an e-mail address")
    suspend fun titles(): List<String> = library.allBooks().map { it.title }.sorted()

    fun close() {
        db.close()
        scope.cancel()
    }
}

/** Stories told once and run against whatever server [poster] reaches. */
abstract class ServerStory {
    @get:Rule val folder = TemporaryFolder()
    protected val context: Context get() = ApplicationProvider.getApplicationContext()
    protected abstract val poster: HttpPoster
    protected abstract val config: ServerConfig
    /** Whether the server has the newest schema.sql. One from before keeps every picture and every loan that is over. */
    protected open val newest: Boolean get() = true
    private val phones = ArrayList<Phone>()

    protected fun phone(name: String, day: () -> Long = { 20_000 }, clock: () -> Long = System::currentTimeMillis) =
        Phone(context, folder, name, poster, config, day, clock).also { phones += it }

    /** The same device after its database was damaged and Android has made an empty one. */
    protected fun withoutItsDatabase(of: Phone) = Phone(context, folder, of.name, poster, config, before = of).also { phones += it }

    /** A second device of the same person: nothing on it yet, signed in to the same account. */
    protected suspend fun secondDevice(of: Phone, name: String): Phone = phone(name).also { device ->
        val arrived = device.server.signIn(of.email, of.password)
        assertTrue(arrived is SyncResult.Done)
        // A device that is new to an account has nothing to compare with: it starts quietly.
        assertFalse((arrived as SyncResult.Done).tells)
    }

    /** Signs both up and makes them friends. Afterwards each has what the other shares. */
    protected suspend fun befriend(owner: Phone, vararg others: Phone) {
        if (!owner.settings.current().signedIn) assertTrue(owner.join() is SyncResult.Done)
        for (other in others) {
            if (!other.settings.current().signedIn) assertTrue(other.join() is SyncResult.Done)
            other.server.addFriend(owner.settings.current().friendCode).getOrThrow()
        }
        owner.server.sync()
    }

    /** Whether a cover photo can still be opened under the address everybody has. [path] is "<user id>/<file name>". */
    protected suspend fun isThere(path: String): Boolean = poster.send("GET", config.coverAddress(path), mapOf("apikey" to config.key), null).code == 200

    /** The titles in a library that was put aside as a backup file. */
    protected suspend fun Phone.titlesIn(file: File): List<String> = file.inputStream().use { backup.inspect(it) }.first!!.books.map { it.title }.sorted()

    protected suspend fun Phone.loans(): List<Loan> = social.loans.first()
    protected suspend fun Phone.loan(): Loan = loans().single()
    protected suspend fun Phone.loan(id: String): Loan = loans().first { it.id == id }
    /** A book as it stands on a friend's shelf. */
    protected suspend fun Phone.onShelfOf(friend: Phone, title: String): FriendBook = social.friendBooks(friend.id).first().first { it.title == title }
    protected suspend fun Phone.news(): List<LoanNewsKind?> = (server.sync() as SyncResult.Done).news.map { it.kind }

    /** Takes a loan from the question to "on loan" by the shortest way, and returns its id. */
    protected suspend fun lend(lender: Phone, borrower: Phone, title: String, due: Long? = null): String {
        assertNull(borrower.server.loanAsk(borrower.onShelfOf(lender, title), ""))
        val id = borrower.loans().first { it.title == title && !it.over }.id
        lender.server.sync()
        assertNull(lender.server.loanAct(id, LoanAction.AGREE, due = due))
        assertNull(lender.server.loanAct(id, LoanAction.HAND))
        borrower.server.sync()
        assertNull(borrower.server.loanAct(id, LoanAction.RECEIVE))
        lender.server.sync()
        return id
    }

    @After fun closePhones() {
        // Leaves a real server as it was found.
        phones.forEach { runBlocking { runCatching { it.server.deleteAccount() } }; it.close() }
    }

    @Test fun aBookFaceOutAndHowTheShelfLooksInItsSeasonAreTheSameOnEveryDevice() = runBlocking {
        val phone = phone("Anna")
        val dune = phone.library.addBook(Book(title = "Dune", authors = "Frank Herbert"))
        val emma = phone.library.addBook(Book(title = "Emma", authors = "Jane Austen", status = ReadingStatus.READING))
        phone.library.modify(dune) { it.copy(faceOut = true) }
        phone.settings.setFaceOutReading(true)
        phone.settings.setFestive(false)
        assertTrue(phone.join() is SyncResult.Done)

        // A second device has the turned book and both settings.
        val tablet = secondDevice(phone, "Tablet")
        assertTrue(tablet.library.getBook(dune)!!.faceOut)
        assertFalse(tablet.library.getBook(emma)!!.faceOut)
        assertTrue(tablet.settings.current().faceOutReading)
        assertFalse(tablet.settings.current().festive)

        // The tablet turns Dune back and Emma out, the phone switches the festive shelf on again: all of it arrives.
        tablet.library.modify(dune) { it.copy(faceOut = false) }
        tablet.library.modify(emma) { it.copy(faceOut = true) }
        phone.settings.setFestive(true)
        assertTrue(tablet.server.sync() is SyncResult.Done)
        assertTrue(phone.server.sync() is SyncResult.Done)
        assertTrue(tablet.server.sync() is SyncResult.Done)
        for (device in listOf(phone, tablet)) {
            assertFalse(device.name, device.library.getBook(dune)!!.faceOut)
            assertTrue(device.name, device.library.getBook(emma)!!.faceOut)
            assertTrue(device.name, device.settings.current().faceOutReading)
            assertTrue(device.name, device.settings.current().festive)
        }

        // One device changes one setting and the other the other, while neither is looking: both stay.
        phone.settings.setFaceOutReading(false)
        tablet.settings.setFestive(false)
        assertTrue(phone.server.sync() is SyncResult.Done)
        assertTrue(tablet.server.sync() is SyncResult.Done)
        assertTrue(phone.server.sync() is SyncResult.Done)
        for (device in listOf(phone, tablet)) {
            assertFalse(device.name, device.settings.current().faceOutReading)
            assertFalse(device.name, device.settings.current().festive)
        }
    }

    @Test fun aBookThatIsTurnedOnOneShelfIsTurnedThereOnEveryDevice() = runBlocking {
        val phone = phone("Anna")
        val (fantasy, holidays) = listOf("Fantasy", "Ferien").map { phone.library.createShelf(it) }
        val dune = phone.library.addBook(Book(title = "Dune", authors = "Frank Herbert"), listOf(fantasy))
        // A place on a list from before lists had a say of their own.
        phone.db.shelves().link(BookShelf(dune, holidays))
        assertTrue(phone.join() is SyncResult.Done)
        val tablet = secondDevice(phone, "Tablet")
        /** How the book stands: on the shelf of its status, on "Fantasy" and on "Ferien". */
        suspend fun Phone.stands(): List<Boolean?> = listOf(library.getBook(dune)!!.faceOut) + listOf(fantasy, holidays).map { list -> db.shelves().linksOf(dune).firstOrNull { it.shelfId == list }?.faceOut }
        suspend fun everywhere(vararg stands: Boolean?) {
            for (device in listOf(phone, tablet, phone)) assertTrue(device.server.sync() is SyncResult.Done)
            for (device in listOf(phone, tablet)) assertEquals(device.name, stands.toList(), device.stands())
        }
        everywhere(false, false, null)

        // The owner's wish: the cover on "Ungelesen", the spine on "Fantasy". The list that said nothing keeps what it showed.
        phone.library.turn(dune, shelfId = null, out = true, faceOutReading = false)
        everywhere(true, false, false)
        // On one list from one device, on the other from the other, while neither is looking.
        phone.library.turn(dune, fantasy, out = true, faceOutReading = false)
        tablet.library.turn(dune, holidays, out = true, faceOutReading = false)
        everywhere(true, true, true)
        // Taken off a list here and turned on the shelf of its status there: it is off that list, and turned.
        phone.library.setOnShelf(dune, holidays, false)
        tablet.library.turn(dune, shelfId = null, out = false, faceOutReading = false)
        everywhere(false, true, null)
        assertEquals(listOf(fantasy), tablet.db.shelves().linksOf(dune).map { it.shelfId })
    }

    @Test fun whoeverIsBlockedIsGoneAndDoesNotComeBackByACode() = runBlocking {
        val anna = phone("Anna")
        val ben = phone("Ben")
        listOf("Emma", "Persuasion").forEach { anna.library.addBook(Book(title = it, authors = "Jane Austen")) }
        ben.library.addBook(Book(title = "Dune"))
        befriend(anna, ben)
        val oldCode = anna.settings.current().friendCode
        // Ben has one of Anna's books, and asks for the other in a way that has no place among friends.
        val out = lend(anna, ben, "Emma", due = 20_100)
        assertNull(ben.server.loanAsk(ben.onShelfOf(anna, "Persuasion"), "Her damit, sonst..."))
        anna.server.sync()
        assertEquals("Her damit, sonst...", anna.loans().first { it.title == "Persuasion" }.note)

        assertNull(anna.server.block(ben.id, "Ben"))
        // At once, before the next look: his shelf is gone, he is on the list, and Anna has another code.
        assertTrue(anna.social.friends.first().isEmpty())
        assertTrue(anna.social.friendBooks(ben.id).first().isEmpty())
        assertEquals(listOf("Ben"), anna.social.blocked.first().map { it.name })
        val newCode = anna.settings.current().friendCode
        assertNotEquals(oldCode, newCode)

        // After it: the question is answered with a no and is off her list, and nothing of what he wrote is left. The book that is out stays a loan.
        assertTrue(anna.server.sync() is SyncResult.Done)
        val question = anna.loans().firstOrNull { it.title == "Persuasion" }
        assertEquals(newest, question == null)
        if (question != null) assertEquals(LoanState.DECLINED to "", question.state to question.note)
        assertEquals(LoanState.ON_LOAN, anna.loan(out).state)
        assertEquals("Ben", anna.library.allBooks().first { it.title == "Emma" }.lentTo)
        assertEquals(listOf(ben.id to "Ben"), anna.social.blocked.first().map { it.id to it.name })
        assertTrue(anna.social.blocked.first().single().at > 0)

        // Ben is no friend any more either, and is told nothing: no code of Anna's leads anywhere for him.
        assertTrue(ben.server.sync() is SyncResult.Done)
        assertTrue(ben.social.friends.first().isEmpty())
        assertTrue(ben.social.blocked.first().isEmpty())
        assertEquals(LoanState.DECLINED, ben.loans().first { it.title == "Persuasion" }.state)
        for (code in listOf(oldCode, newCode)) assertEquals("unknown_code", (ben.server.addFriend(code).exceptionOrNull() as ServerException).reason)
        // Anna is reminded why his does not work.
        assertEquals("blocked", (anna.server.addFriend(ben.settings.current().friendCode).exceptionOrNull() as ServerException).reason)
        // Whatever he calls himself now, she reads the name from before. The loan can still be ended.
        ben.settings.setProfileName("Böser Ben")
        ben.server.sync()
        assertNull(ben.server.loanAct(out, LoanAction.GIVE_BACK))
        anna.server.sync()
        assertEquals("Ben", anna.loan(out).peerName)
        assertNull(anna.server.loanAct(out, LoanAction.TAKE_BACK))
        assertEquals("", anna.library.allBooks().first { it.title == "Emma" }.lentTo)

        // Her other device knows whom she blocked, and blocking him once more changes nothing.
        val tablet = secondDevice(anna, "Tablet")
        assertEquals(listOf("Ben"), tablet.social.blocked.first().map { it.name })
        assertNull(tablet.server.block(ben.id, "Ben"))
        assertEquals(newCode, tablet.settings.current().friendCode)

        // Taken back on the tablet, it is taken back everywhere. Friends again they are only by a code.
        assertNull(tablet.server.unblock(ben.id))
        assertTrue(tablet.social.blocked.first().isEmpty())
        anna.server.sync()
        assertTrue(anna.social.blocked.first().isEmpty())
        assertTrue(anna.social.friends.first().isEmpty())
        ben.server.addFriend(newCode).getOrThrow()
        anna.server.sync()
        assertEquals(listOf("Böser Ben"), anna.social.friends.first().map { it.friend.name })

        // Signed out, nobody is on the list, and nobody can be blocked.
        assertNull(anna.server.block(ben.id, "Ben"))
        anna.server.signOut()
        assertTrue(anna.social.blocked.first().isEmpty())
        assertEquals("signed_out", anna.server.block(ben.id, "Ben"))
    }

    @Test fun aReportIsTakenFromWhoeverHasToDoWithThem() = runBlocking {
        val anna = phone("Anna")
        val ben = phone("Ben")
        val cleo = phone("Cleo")
        anna.library.addBook(Book(title = "Emma"))
        ben.library.addBook(Book(title = "Dune", review = "Ganz schlimm."))
        befriend(anna, ben)
        cleo.join()
        val dune = anna.onShelfOf(ben, "Dune")
        assertNull(anna.server.report(Report(ben.id, ReportReason.IMPOSTOR)))
        assertNull(anna.server.report(Report(ben.id, ReportReason.HATE, "  Das hat hier keinen Platz. ", bookId = dune.remoteId)))
        // The same once more, in other words.
        assertNull(anna.server.report(Report(ben.id, ReportReason.ABUSE, "Schlimmer noch.", bookId = dune.remoteId)))
        val loan = lend(anna, ben, "Emma")
        assertNull(anna.server.report(Report(ben.id, ReportReason.SPAM, loanId = loan)))
        // Ben learns nothing of it, and nothing changes between the two.
        assertFalse((ben.server.sync() as SyncResult.Done).tells)
        assertEquals(listOf("Anna"), ben.social.friends.first().map { it.friend.name })

        // Somebody Anna has nothing to do with cannot be reported or blocked, nor can a loan of others.
        assertEquals("unknown_person", anna.server.report(Report(cleo.id, ReportReason.OTHER)))
        assertEquals("unknown_person", anna.server.block(cleo.id, "Cleo"))
        assertTrue(anna.social.blocked.first().isEmpty())
        assertEquals("unknown_loan", anna.server.report(Report(ben.id, ReportReason.OTHER, loanId = "00000000-0000-4000-8000-000000000000")))
        // After a block it still works: first one, then the other, in whichever order.
        assertNull(anna.server.block(ben.id, "Ben"))
        assertNull(anna.server.report(Report(ben.id, ReportReason.ABUSE)))
        // Nobody who does not run the server hears that reports are waiting.
        assertNull((anna.server.sync() as SyncResult.Done).reports)
        assertEquals(0, anna.settings.current().reports)
    }

    @Test fun twoFriendsFindEachOtherAndSeeEachOthersShelves() = runBlocking {
        val anna = phone("Anna")
        val ben = phone("Ben")
        // Nothing happens before somebody signs in.
        assertEquals(SyncResult.Off, anna.server.sync())

        anna.library.addBook(Book(title = "Emma", authors = "Jane Austen", status = ReadingStatus.READ, rating = 4.5f, lendable = true))
        anna.library.addBook(Book(title = "Persuasion", authors = "Jane Austen", lendable = false))
        assertTrue(anna.join() is SyncResult.Done)
        val annaCode = anna.settings.current().friendCode
        assertTrue("code: $annaCode", Regex("[A-HJ-NP-Z2-9]{10}").matches(annaCode))
        assertTrue(anna.settings.current().signedIn)
        assertEquals(anna.email, anna.settings.current().accountEmail)

        ben.library.addBook(Book(title = "Dune", authors = "Frank Herbert"))
        assertTrue(ben.join() is SyncResult.Done)

        // Ben types in Anna's code, the way people do.
        val typed = annaCode.lowercase().chunked(5).joinToString(" - ")
        assertEquals("Anna", ben.server.addFriend(typed).getOrThrow())
        val annaAtBen = ben.social.friends.first().single()
        assertEquals("Anna", annaAtBen.friend.name)
        assertEquals(anna.id, annaAtBen.friend.id)
        assertTrue(annaAtBen.friend.online)
        assertEquals(2, annaAtBen.bookCount)
        val emmaAtBen = ben.onShelfOf(anna, "Emma")
        assertTrue(emmaAtBen.available)
        assertEquals(4.5f, emmaAtBen.rating)
        assertFalse(ben.onShelfOf(anna, "Persuasion").available)

        // Anna did nothing, and has Ben as a friend all the same.
        assertTrue(anna.server.sync() is SyncResult.Done)
        val benAtAnna = anna.social.friends.first().single()
        assertEquals("Ben", benAtAnna.friend.name)
        assertEquals(1, benAtAnna.bookCount)
        assertTrue(benAtAnna.friend.online)

        // A file that claims to be Anna's library does not get onto her shelf: what stands there
        // is what the server says, and a loan is asked for from that shelf.
        val forged = ShareCodec.encode(anna.social.exportLibrary(includeStatus = true, includeRatings = true).let { real ->
            real.copy(library = real.library!!.copy(books = real.library!!.books.map { it.copy(title = "Gefälscht", available = true) }))
        })
        assertEquals(ImportResult.Rejected(RejectReason.CONNECTED_FRIEND), ben.social.import(forged))
        assertEquals(listOf("Emma", "Persuasion"), ben.social.friendBooks(anna.id).first().map { it.title }.sorted())
        assertEquals(
            "This library belongs to a friend who is connected with you through your accounts. Their shelf comes from the server, so a file cannot replace it.",
            context.getString(R.string.import_connected_friend),
        )

        // Wrong codes are told apart.
        assertEquals("unknown_code", (ben.server.addFriend("ZZZZZ-ZZZZZ").exceptionOrNull() as ServerException).reason)
        assertEquals("own_code", (ben.server.addFriend(ben.settings.current().friendCode).exceptionOrNull() as ServerException).reason)

        // A new code replaces the old one.
        assertNull(anna.server.newCode())
        val fresh = anna.settings.current().friendCode
        assertNotEquals(annaCode, fresh)
        assertEquals(fresh, anna.settings.current().friendCode)

        // Questions that nobody answered end with the friendship. Each of the two has one open, and Ben ends it.
        assertNull(ben.server.loanAsk(emmaAtBen, ""))
        assertNull(anna.server.loanAsk(anna.onShelfOf(ben, "Dune"), ""))
        assertNull(ben.server.removeFriend(anna.id))
        assertTrue(ben.social.friends.first().isEmpty())
        // He who ended it is not told about it: his own question he took back, hers he answered with a no.
        assertTrue(ben.news().isEmpty())
        assertEquals(LoanState.WITHDRAWN, ben.loans().first { it.title == "Emma" }.state)
        assertEquals(LoanState.DECLINED, ben.loans().first { it.title == "Dune" }.state)
        // It ends for Anna too. She hears the no to her question, and that he no longer asks for her book.
        val heard = (anna.server.sync() as SyncResult.Done).news.associate { it.loan.title to it.kind }
        assertEquals(mapOf<String, LoanNewsKind?>("Dune" to LoanNewsKind.DECLINED, "Emma" to LoanNewsKind.WITHDRAWN), heard)
        assertEquals(LoanState.DECLINED, anna.loans().first { it.title == "Dune" }.state)
        assertFalse(anna.loans().first { it.title == "Dune" }.taken)
        assertEquals(LoanState.WITHDRAWN, anna.loans().first { it.title == "Emma" }.state)
        assertTrue(anna.social.friends.first().isEmpty())
        assertEquals("not_friends", ben.server.loanAsk(emmaAtBen, ""))

        // Deleting the account takes everything off the server. The books on the phone stay.
        assertNull(anna.server.deleteAccount())
        assertFalse(anna.settings.current().signedIn)
        assertEquals("", anna.settings.current().friendCode)
        assertEquals(SyncResult.Off, anna.server.sync())
        assertEquals(listOf("Emma", "Persuasion"), anna.titles())
        assertEquals("unknown_code", (ben.server.addFriend(fresh).exceptionOrNull() as ServerException).reason)
        assertEquals(SyncResult.Failed("invalid_credentials"), anna.server.signIn(anna.email, anna.password))
    }

    @Test fun aBookIsLentFromTheQuestionToTheDayItIsBack() = runBlocking {
        val anna = phone("Anna")
        val ben = phone("Ben")
        val emma = anna.library.addBook(
            Book(title = "Emma", authors = "Jane Austen", isbn = "9780141439587", pageCount = 474, format = BookFormat.PAPERBACK, description = "Handsome, clever, and rich.", lendable = true),
        )
        befriend(anna, ben)

        // Ben asks, with a few words. No file, no messenger.
        assertNull(ben.server.loanAsk(ben.onShelfOf(anna, "Emma"), " Über die Feiertage? "))
        val asked = ben.loan()
        val id = asked.id
        assertEquals(LoanState.ASKED, asked.state)
        assertFalse(asked.lender)
        assertEquals(anna.id, asked.peerId)
        assertEquals("Anna", asked.peerName)
        assertEquals("Über die Feiertage?", asked.note)
        assertTrue(asked.byMe)
        assertEquals(listOf(LoanAction.WITHDRAW), LoanRules.actions(asked))
        // Asking again is the same question, not a second one.
        assertNull(ben.server.loanAsk(ben.onShelfOf(anna, "Emma"), ""))
        assertEquals(id, ben.loan().id)

        // Anna hears of it, once, and it waits for her.
        assertEquals(listOf<LoanNewsKind?>(LoanNewsKind.ASKED), anna.news())
        assertTrue(anna.news().isEmpty())
        val question = anna.loan()
        assertTrue(question.lender)
        assertTrue(question.waitsForMe)
        assertEquals(emma, question.bookId)
        assertEquals("Ben", question.peerName)
        assertEquals("Emma", question.title)
        assertEquals("9780141439587", question.isbn)
        assertEquals(474, question.pageCount)
        assertEquals(BookFormat.PAPERBACK, question.format)
        assertFalse(question.byMe)
        assertEquals(1, anna.social.waitingLoans.first())

        // She says yes, back by a day. The book is reserved: not lent yet, but nobody else can ask for it.
        val due = 20_030L
        assertNull(anna.server.loanAct(id, LoanAction.AGREE, due = due))
        assertEquals(LoanState.AGREED, anna.loan().state)
        assertEquals(0, anna.social.waitingLoans.first())
        assertEquals("", anna.library.getBook(emma)!!.lentTo)
        assertEquals(listOf<LoanNewsKind?>(LoanNewsKind.AGREED), ben.news())
        assertEquals(due, ben.loan().dueOn)
        assertFalse(ben.onShelfOf(anna, "Emma").available)
        assertTrue(ben.titles().isEmpty())

        // Handing over takes both, the lender first.
        assertEquals("not_allowed", ben.server.loanAct(id, LoanAction.RECEIVE))
        assertNull(anna.server.loanAct(id, LoanAction.HAND))
        assertEquals(listOf<LoanNewsKind?>(LoanNewsKind.HANDED), ben.news())
        assertTrue(ben.loan().waitsForMe)
        assertEquals(1, ben.social.waitingLoans.first())
        // Until Ben says that he has it, it is not lent.
        assertEquals("", anna.library.getBook(emma)!!.lentTo)
        assertTrue(ben.titles().isEmpty())
        assertNull(ben.server.loanAct(id, LoanAction.RECEIVE))

        // Now it is on loan, and the books say so on both sides. Ben got a copy on his shelf.
        val onLoan = ben.loan()
        assertEquals(LoanState.ON_LOAN, onLoan.state)
        val copy = ben.library.allBooks().single()
        assertEquals(LoanBooks.loanBookId(id), copy.id)
        assertEquals("Emma", copy.title)
        assertEquals("Jane Austen", copy.authors)
        assertEquals("9780141439587", copy.isbn)
        assertEquals(474, copy.pageCount)
        assertEquals(BookFormat.PAPERBACK, copy.format)
        // What the loan does not say about the book, the friend's shelf does.
        assertEquals("Handsome, clever, and rich.", copy.description)
        assertEquals(Ownership.BORROWED, copy.ownership)
        assertEquals("Anna", copy.borrowedFrom)
        assertEquals(id, copy.loanId)
        assertEquals(ReadingStatus.NONE, copy.status)
        assertEquals(onLoan.receivedAt, copy.addedAt)
        assertEquals(listOf<LoanNewsKind?>(LoanNewsKind.ON_LOAN), anna.news())
        val lent = anna.library.getBook(emma)!!
        assertEquals("Ben", lent.lentTo)
        assertEquals(Dates.dayOf(onLoan.receivedAt!!), lent.lentSince)
        assertEquals(id, lent.loanId)
        // Anna's shelf does not show a borrowed book of Ben's as one of hers to lend.
        anna.server.sync()
        assertFalse(anna.onShelfOf(ben, "Emma").available)

        // Looking again changes nothing, and nothing is saved again.
        val saved = anna.settings.current().vaultRevision to ben.settings.current().vaultRevision
        assertTrue(anna.news().isEmpty())
        assertTrue(ben.news().isEmpty())
        assertEquals(saved, anna.settings.current().vaultRevision to ben.settings.current().vaultRevision)

        // Ben's tablet, the same account: the copy is there, once.
        val tablet = secondDevice(ben, "Tablet")
        assertEquals(copy.id, tablet.library.allBooks().single().id)
        assertEquals(LoanState.ON_LOAN, tablet.loan().state)
        tablet.server.sync()
        ben.server.sync()
        assertEquals(1, ben.library.allBooks().size)
        assertEquals(1, tablet.library.allBooks().size)
        // What he notes in it is his, whatever happens to the loan.
        tablet.library.modify(copy.id) { it.copy(rating = 4f, review = "Gern gelesen.") }
        tablet.server.sync()

        // Anna gives him more time, and then no fixed day at all.
        assertNull(anna.server.loanAct(id, LoanAction.SET_DUE, due = due + 14))
        assertEquals(listOf<LoanNewsKind?>(LoanNewsKind.DUE_CHANGED), ben.news())
        assertEquals(due + 14, ben.loan().dueOn)
        assertNull(anna.server.loanAct(id, LoanAction.SET_DUE, due = null))
        assertEquals(listOf<LoanNewsKind?>(LoanNewsKind.DUE_CHANGED), ben.news())
        assertNull(ben.loan().dueOn)

        // Giving back takes both too, the borrower first.
        assertEquals("not_allowed", anna.server.loanAct(id, LoanAction.TAKE_BACK))
        assertNull(ben.server.loanAct(id, LoanAction.GIVE_BACK))
        assertEquals(LoanState.GIVEN_BACK, ben.loan().state)
        assertEquals(listOf<LoanNewsKind?>(LoanNewsKind.GIVEN_BACK), anna.news())
        assertTrue(anna.loan().waitsForMe)
        // Until Anna says that she has it back, it is lent.
        assertEquals("Ben", anna.library.getBook(emma)!!.lentTo)
        assertEquals(Ownership.BORROWED, ben.library.getBook(copy.id)!!.ownership)
        assertNull(anna.server.loanAct(id, LoanAction.TAKE_BACK))

        // Her book is free again, and friends can ask for it.
        val free = anna.library.getBook(emma)!!
        assertEquals("", free.lentTo)
        assertNull(free.lentSince)
        assertEquals("", free.loanId)
        assertEquals(listOf<LoanNewsKind?>(LoanNewsKind.RETURNED), ben.news())
        assertTrue(ben.onShelfOf(anna, "Emma").available)
        // His copy stays: read, not mine, with everything he noted in it.
        tablet.server.sync()
        for (device in listOf(ben, tablet)) {
            val kept = device.library.getBook(copy.id)!!
            assertEquals(device.name, Ownership.NOT_OWNED, kept.ownership)
            assertEquals(device.name, "Anna", kept.borrowedFrom)
            assertEquals(device.name, id, kept.loanId)
            assertEquals(device.name, 4f, kept.rating)
            assertEquals(device.name, "Gern gelesen.", kept.review)
        }
        assertEquals(listOf(LoanAction.HIDE), LoanRules.actions(ben.loan()))

        // Put away, it is gone for the one who put it away, and the book stays as it is.
        assertNull(ben.server.loanAct(id, LoanAction.HIDE))
        assertTrue(ben.loans().isEmpty())
        anna.server.sync()
        assertEquals(LoanState.RETURNED, anna.loan().state)
        assertEquals(Ownership.NOT_OWNED, ben.library.getBook(copy.id)!!.ownership)
        // And he can ask for it again.
        assertNull(ben.server.loanAsk(ben.onShelfOf(anna, "Emma"), ""))
        assertNotEquals(id, ben.loan().id)
    }

    @Test fun aNoCanSayWhyAndAQuestionOrAYesCanBeTakenBack() = runBlocking {
        val anna = phone("Anna")
        val ben = phone("Ben")
        anna.library.addBook(Book(title = "Emma", authors = "Jane Austen"))
        anna.library.addBook(Book(title = "Persuasion", authors = "Jane Austen"))
        befriend(anna, ben)

        // No, and why.
        assertNull(ben.server.loanAsk(ben.onShelfOf(anna, "Emma"), ""))
        val first = ben.loan().id
        anna.server.sync()
        assertNull(anna.server.loanAct(first, LoanAction.DECLINE, reason = "  Das lese ich gerade selbst. "))
        assertEquals(listOf<LoanNewsKind?>(LoanNewsKind.DECLINED), ben.news())
        val no = ben.loan()
        assertEquals(LoanState.DECLINED, no.state)
        assertEquals("Das lese ich gerade selbst.", no.reason)
        assertFalse(no.taken)
        assertTrue(no.over)

        // The book is still to be had. Ben asks once more, thinks better of it, and takes the question back.
        assertNull(ben.server.loanAsk(ben.onShelfOf(anna, "Emma"), "Und jetzt?"))
        val again = ben.loans()
        assertEquals(2, again.size)
        // The newest question comes first.
        assertEquals(LoanState.ASKED, again.first().state)
        val second = again.first().id
        assertNotEquals(first, second)
        assertEquals(listOf<LoanNewsKind?>(LoanNewsKind.ASKED), anna.news())
        assertNull(ben.server.loanAct(second, LoanAction.WITHDRAW))
        assertEquals(LoanState.WITHDRAWN, ben.loan(second).state)
        assertEquals(listOf<LoanNewsKind?>(LoanNewsKind.WITHDRAWN), anna.news())
        assertEquals(0, anna.social.waitingLoans.first())

        // A yes with no fixed date, and the yes taken back: the book is free again.
        assertNull(ben.server.loanAsk(ben.onShelfOf(anna, "Persuasion"), ""))
        val third = ben.loans().first().id
        anna.server.sync()
        assertNull(anna.server.loanAct(third, LoanAction.AGREE))
        assertEquals(listOf<LoanNewsKind?>(LoanNewsKind.AGREED), ben.news())
        assertNull(ben.loan(third).dueOn)
        assertFalse(ben.onShelfOf(anna, "Persuasion").available)
        assertNull(anna.server.loanAct(third, LoanAction.HAND))
        assertNull(anna.server.loanAct(third, LoanAction.CANCEL, reason = "Ich brauche es doch selbst."))
        assertEquals(listOf<LoanNewsKind?>(LoanNewsKind.CANCELLED), ben.news())
        assertEquals(LoanState.CANCELLED, ben.loan(third).state)
        assertEquals("Ich brauche es doch selbst.", ben.loan(third).reason)
        assertTrue(ben.onShelfOf(anna, "Persuasion").available)

        // None of this moved a book.
        assertTrue(ben.titles().isEmpty())
        assertTrue(anna.library.allBooks().all { it.lentTo.isBlank() && it.loanId.isBlank() })

        // Each side puts away what it has seen enough of.
        ben.loans().forEach { assertNull(ben.server.loanAct(it.id, LoanAction.HIDE)) }
        assertTrue(ben.loans().isEmpty())
        anna.server.sync()
        assertEquals(3, anna.loans().size)
    }

    @Test fun whoAsksSecondIsToldThatTheBookIsTaken() = runBlocking {
        val anna = phone("Anna")
        val ben = phone("Ben")
        val cleo = phone("Cleo")
        anna.library.addBook(Book(title = "Emma", authors = "Jane Austen"))
        befriend(anna, ben, cleo)

        // Two people can ask for one book.
        assertNull(ben.server.loanAsk(ben.onShelfOf(anna, "Emma"), ""))
        assertNull(cleo.server.loanAsk(cleo.onShelfOf(anna, "Emma"), ""))
        val forBen = ben.loan().id
        val forCleo = cleo.loan().id
        assertEquals(listOf<LoanNewsKind?>(LoanNewsKind.ASKED, LoanNewsKind.ASKED), anna.news())
        assertEquals(2, anna.social.waitingLoans.first())

        // Anna says yes to Ben. Cleo is told that it went to somebody else: there is no waiting list.
        assertNull(anna.server.loanAct(forBen, LoanAction.AGREE))
        assertEquals(LoanState.AGREED, anna.loan(forBen).state)
        assertTrue(anna.loan(forCleo).taken)
        assertEquals(0, anna.social.waitingLoans.first())
        assertEquals(listOf<LoanNewsKind?>(LoanNewsKind.TAKEN), cleo.news())
        assertTrue(cleo.loan().taken)
        assertTrue(cleo.loan().over)
        // Her shelf of Anna's books says so, and so does asking again.
        assertFalse(cleo.onShelfOf(anna, "Emma").available)
        assertEquals("taken", cleo.server.loanAsk(cleo.onShelfOf(anna, "Emma"), ""))
        assertEquals(1, cleo.loans().size)
        // What is over cannot be answered any more.
        assertEquals("not_allowed", anna.server.loanAct(forCleo, LoanAction.AGREE))

        // "I handed it over", "I did not get it": back to reserved, and Anna hears it.
        assertNull(anna.server.loanAct(forBen, LoanAction.HAND))
        ben.server.sync()
        assertNull(ben.server.loanAct(forBen, LoanAction.NOT_RECEIVED))
        assertEquals(LoanState.AGREED, ben.loan().state)
        assertNull(ben.loan().handedAt)
        assertEquals(listOf<LoanNewsKind?>(LoanNewsKind.NOT_RECEIVED), anna.news())
        // A tap taken back is news without words: what was said before is no longer so.
        assertNull(anna.server.loanAct(forBen, LoanAction.HAND))
        assertEquals(listOf<LoanNewsKind?>(LoanNewsKind.HANDED), ben.news())
        assertNull(anna.server.loanAct(forBen, LoanAction.UNDO_HAND))
        assertEquals(listOf<LoanNewsKind?>(null), ben.news())
        assertEquals(LoanState.AGREED, ben.loan().state)
        // A book that is reserved has not moved.
        assertTrue(ben.titles().isEmpty())
        assertEquals("", anna.library.allBooks().single().lentTo)
    }

    @Test fun aWishBecomesTheBorrowedCopyAndTheLenderCanCloseALoan() = runBlocking {
        val anna = phone("Anna")
        val ben = phone("Ben")
        val emma = anna.library.addBook(Book(title = "Emma", authors = "Jane Austen", isbn = "9780141439587"))
        val persuasion = anna.library.addBook(Book(title = "Persuasion", authors = "Jane Austen"))
        // Ben has wanted to read Emma for a while.
        val wish = ben.library.addBook(Book(title = "Emma", authors = "Jane Austen", status = ReadingStatus.WISHLIST, ownership = Ownership.NOT_OWNED, tags = "Empfehlung von Clara"))
        befriend(anna, ben)

        // The wish is the copy: no second "Emma" appears.
        val id = lend(anna, ben, "Emma")
        val borrowed = ben.library.allBooks().single()
        assertEquals(wish, borrowed.id)
        assertEquals(Ownership.BORROWED, borrowed.ownership)
        assertEquals("Anna", borrowed.borrowedFrom)
        assertEquals(id, borrowed.loanId)
        assertEquals("Empfehlung von Clara", borrowed.tags)

        // "I gave it back", "I did not get it back": on loan again.
        assertNull(ben.server.loanAct(id, LoanAction.GIVE_BACK))
        anna.server.sync()
        assertNull(anna.server.loanAct(id, LoanAction.NOT_RETURNED))
        assertEquals(listOf<LoanNewsKind?>(LoanNewsKind.NOT_RETURNED), ben.news())
        assertEquals(LoanState.ON_LOAN, ben.loan().state)
        assertNull(ben.loan().givenBackAt)
        assertEquals("Ben", anna.library.getBook(emma)!!.lentTo)
        // "I gave it back" can be taken back as well, and that makes no noise.
        assertNull(ben.server.loanAct(id, LoanAction.GIVE_BACK))
        assertEquals(listOf<LoanNewsKind?>(LoanNewsKind.GIVEN_BACK), anna.news())
        assertNull(ben.server.loanAct(id, LoanAction.UNDO_GIVE_BACK))
        assertEquals(listOf<LoanNewsKind?>(null), anna.news())

        // The book is back on Anna's shelf and Ben never said so: she closes the loan herself.
        assertEquals("not_allowed", anna.server.loanAct(id, LoanAction.TAKE_BACK))
        assertNull(anna.server.loanAct(id, LoanAction.CLOSE))
        assertEquals(LoanState.RETURNED, anna.loan().state)
        assertEquals("", anna.library.getBook(emma)!!.lentTo)
        assertEquals(listOf<LoanNewsKind?>(LoanNewsKind.RETURNED), ben.news())
        val after = ben.library.getBook(wish)!!
        assertEquals(Ownership.NOT_OWNED, after.ownership)
        assertEquals(ReadingStatus.WISHLIST, after.status)
        assertEquals(id, after.loanId)

        // Ben liked the next one so much that he bought it before giving Anna's copy back.
        // What he says about his book is not overruled by the return.
        val next = lend(anna, ben, "Persuasion")
        val second = ben.library.allBooks().first { it.loanId == next }
        assertNull(ben.server.loanAct(next, LoanAction.GIVE_BACK))
        ben.library.modify(second.id) { it.copy(ownership = Ownership.OWNED) }
        anna.server.sync()
        assertNull(anna.server.loanAct(next, LoanAction.TAKE_BACK))
        assertEquals("", anna.library.getBook(persuasion)!!.loanId)
        ben.server.sync()
        assertEquals(Ownership.OWNED, ben.library.getBook(second.id)!!.ownership)
        assertEquals(2, ben.library.allBooks().size)
    }

    @Test fun aBookThatIsDueIsRemindedOfOncePerDayItWasDueOn() = runBlocking {
        var day = 20_000L
        val anna = phone("Anna", day = { day })
        val ben = phone("Ben", day = { day })
        anna.library.addBook(Book(title = "Emma", authors = "Jane Austen"))
        befriend(anna, ben)
        val id = lend(anna, ben, "Emma", due = 20_010)

        // Before the day nobody is reminded of anything.
        day = 20_009
        assertTrue((anna.server.sync() as SyncResult.Done).due.isEmpty())
        assertTrue((ben.server.sync() as SyncResult.Done).due.isEmpty())
        // On the day both are, once.
        day = 20_010
        assertEquals(listOf(id), (ben.server.sync() as SyncResult.Done).due.map { it.id })
        assertEquals(listOf(id), (anna.server.sync() as SyncResult.Done).due.map { it.id })
        assertTrue(ben.loan().dueBy(day))
        assertTrue((ben.server.sync() as SyncResult.Done).due.isEmpty())
        day = 20_015
        assertTrue((ben.server.sync() as SyncResult.Done).due.isEmpty())
        assertTrue((anna.server.sync() as SyncResult.Done).due.isEmpty())

        // Another day is another reminder, when it has come.
        assertNull(anna.server.loanAct(id, LoanAction.SET_DUE, due = 20_020))
        assertTrue((ben.server.sync() as SyncResult.Done).due.isEmpty())
        day = 20_021
        assertEquals(listOf(id), (ben.server.sync() as SyncResult.Done).due.map { it.id })
        assertEquals(listOf(id), (anna.server.sync() as SyncResult.Done).due.map { it.id })
        // Given back but not confirmed, it still counts as out for the lender. The borrower has done their part. Once it is back, nothing is due.
        assertNull(ben.server.loanAct(id, LoanAction.GIVE_BACK))
        assertFalse(ben.loan().dueBy(day))
        anna.server.sync()
        assertTrue(anna.loan().dueBy(day))
        assertNull(anna.server.loanAct(id, LoanAction.TAKE_BACK))
        assertFalse(anna.loan().dueBy(day))
        assertTrue((ben.server.sync() as SyncResult.Done).due.isEmpty())
    }

    @Test fun whenTheOtherAccountIsGoneTheBookIsLentOrBorrowedByHand() = runBlocking {
        val anna = phone("Anna")
        val ben = phone("Ben")
        val cleo = phone("Cleo")
        val emma = anna.library.addBook(Book(title = "Emma", authors = "Jane Austen"))
        cleo.library.addBook(Book(title = "Dune", authors = "Frank Herbert"))
        befriend(anna, ben)
        befriend(cleo, anna)
        val lent = lend(anna, ben, "Emma")
        val borrowed = lend(cleo, anna, "Dune")
        val dune = anna.library.allBooks().first { it.loanId == borrowed }
        assertEquals(2, anna.loans().size)

        // Signed out, the loans cannot be read. The books stay as they were.
        anna.server.signOut()
        assertTrue(anna.loans().isEmpty())
        assertEquals("Ben", anna.library.getBook(emma)!!.lentTo)
        assertEquals(Ownership.BORROWED, anna.library.getBook(dune.id)!!.ownership)
        // Signed in again they are back, and none of it is news.
        val back = anna.server.signIn(anna.email, anna.password) as SyncResult.Done
        assertTrue(back.news.isEmpty())
        assertEquals(2, anna.loans().size)
        assertEquals(2, anna.library.allBooks().size)

        // Ben deletes his account, and the loan goes with it. Anna's book is still with him:
        // it stays lent, and from here on she looks after that by hand.
        assertNull(ben.server.deleteAccount())
        anna.server.sync()
        assertEquals(listOf(borrowed), anna.loans().map { it.id })
        val stillLent = anna.library.getBook(emma)!!
        assertEquals("Ben", stillLent.lentTo)
        assertEquals(lent, stillLent.loanId)
        assertNull(anna.db.social().getLoan(stillLent.loanId))
        assertEquals("unknown_loan", anna.server.loanAct(lent, LoanAction.CLOSE))

        // The same from the other side: Cleo is gone, her book is still on Anna's shelf as borrowed.
        assertNull(cleo.server.deleteAccount())
        anna.server.sync()
        assertTrue(anna.loans().isEmpty())
        val stillBorrowed = anna.library.getBook(dune.id)!!
        assertEquals(Ownership.BORROWED, stillBorrowed.ownership)
        assertEquals("Cleo", stillBorrowed.borrowedFrom)
        assertNull(anna.db.social().getLoan(stillBorrowed.loanId))
    }

    @Test fun aStepThatNoLongerFitsShowsWhereTheLoanStands() = runBlocking {
        val anna = phone("Anna")
        val ben = phone("Ben")
        val cleo = phone("Cleo")
        val emma = anna.library.addBook(Book(title = "Emma", authors = "Jane Austen"))
        befriend(anna, ben)
        cleo.join()

        // Anna sees the question. Before she answers, Ben takes it back.
        assertNull(ben.server.loanAsk(ben.onShelfOf(anna, "Emma"), ""))
        val id = ben.loan().id
        anna.server.sync()
        assertNull(ben.server.loanAct(id, LoanAction.WITHDRAW))
        assertEquals(LoanState.ASKED, anna.loan().state)
        assertEquals("not_allowed", anna.server.loanAct(id, LoanAction.AGREE))
        // Her phone looked again right away, and shows what became of it.
        assertEquals(LoanState.WITHDRAWN, anna.loan().state)

        // A loan is nobody's business but the two it is between.
        assertEquals("unknown_loan", cleo.server.loanAct(id, LoanAction.HIDE))
        assertEquals("unknown_loan", anna.server.loanAct(UUID.randomUUID().toString(), LoanAction.HIDE))
        // Only friends can ask, and only for a book that has a name.
        assertEquals("not_friends", cleo.server.loanAsk(FriendBook(friendId = anna.id, remoteId = emma, title = "Emma"), ""))
        assertEquals("invalid", ben.server.loanAsk(FriendBook(friendId = anna.id, remoteId = emma, title = " "), ""))
        // A day that is none is refused, and the question stays open.
        assertNull(ben.server.loanAsk(ben.onShelfOf(anna, "Emma"), ""))
        val next = ben.loans().first().id
        anna.server.sync()
        assertEquals("invalid", anna.server.loanAct(next, LoanAction.AGREE, due = -5))
        assertEquals(LoanState.ASKED, anna.loan(next).state)
    }

    @Test fun aVaultFromBeforeTheLoansIsReadWithoutItsRequests() = runBlocking {
        val anna = phone("Anna")
        assertTrue(anna.join() is SyncResult.Done)
        // What a version of the app from before left on the account: a book lent by hand, and the borrow requests.
        val old = Json.parseToJsonElement(
            """{"exportedAt":1,"books":[{"id":7,"title":"Emma","lentTo":"Ben","lentSince":20000}],"shelves":[],"links":[],"quotes":[],
               "requests":[{"id":"req-1","incoming":true,"bookRemoteId":7,"bookTitle":"Emma","peerId":"p","peerName":"Ben","status":"ACCEPTED","createdAt":5,"answeredAt":9}]}""",
        )
        val api = ServerApi(config, poster, anna.settings.current().accessToken)
        api.vaultPush(old, anna.settings.current().vaultRevision)
        assertTrue(anna.server.sync() is SyncResult.Done)
        val emma = anna.library.allBooks().single()
        assertEquals("Emma", emma.title)
        assertEquals("Ben", emma.lentTo)
        assertEquals("", emma.loanId)
        assertTrue(anna.loans().isEmpty())
        // The next save writes the library as it is now: the requests are not carried along.
        anna.library.modify(emma.id) { it.copy(rating = 4f) }
        assertTrue(anna.server.sync() is SyncResult.Done)
        val saved = api.vaultPull(0).payload!!.jsonObject
        assertFalse("requests" in saved)
        assertEquals("Emma", saved.getValue("books").jsonArray.single().jsonObject.getValue("title").jsonPrimitive.content)
    }

    @Test fun aLibraryThisVersionCannotReadIsNeverReplaced() = runBlocking {
        val anna = phone("Anna")
        val emma = anna.library.addBook(Book(title = "Emma"))
        assertTrue(anna.join() is SyncResult.Done)
        val api = ServerApi(config, poster, anna.settings.current().accessToken)
        val strange = listOf(
            // Saved in a format that a newer version introduced.
            """{"format":2,"exportedAt":1,"books":[{"id":1,"title":"Dune"}],"shelves":[],"links":[],"quotes":[]}""",
            // A word this version does not have: it could only drop the book or call it something else.
            """{"exportedAt":1,"books":[{"id":1,"title":"Dune","status":"LISTENING"}],"shelves":[],"links":[],"quotes":[]}""",
            // No library at all.
            """{"exportedAt":1,"books":"all of them"}""",
        ).map { Json.parseToJsonElement(it) }
        var rating = 1f
        for (document in strange) {
            api.vaultPush(document, api.vaultPull(0).revision)
            // Whether or not something changed here in the meantime: the sync stops, and says why.
            for (changedHere in listOf(false, true)) {
                if (changedHere) anna.library.modify(emma) { it.copy(rating = rating++) }
                assertEquals(SyncResult.Failed(ServerSync.UNREADABLE), anna.server.sync())
                assertEquals(ServerSync.UNREADABLE, anna.server.status.value.error)
                // Nothing was written over it, and the library on the phone is what it was.
                assertEquals(document, api.vaultPull(0).payload)
                assertEquals(listOf("Emma"), anna.titles())
            }
            // A device that is new to the account does not take it for an empty library either,
            // whether it has books of its own or none.
            val full = phone("Voll")
            full.library.addBook(Book(title = "Momo"))
            assertEquals(SyncResult.Failed(ServerSync.UNREADABLE), full.server.signIn(anna.email, anna.password))
            assertEquals(SyncResult.Failed(ServerSync.UNREADABLE), full.server.choose(Keep.DEVICE))
            assertEquals(listOf("Momo"), full.titles())
            val empty = phone("Leer")
            assertEquals(SyncResult.Failed(ServerSync.UNREADABLE), empty.server.signIn(anna.email, anna.password))
            assertTrue(empty.titles().isEmpty())
            assertEquals(document, api.vaultPull(0).payload)
            // Signed out again, so that only Anna's phone is left to tidy up after the test.
            full.server.signOut()
            empty.server.signOut()
        }
        assertEquals("This version of Shelfmark cannot read the library on your account: a newer version saved it, or it is damaged. Nothing was changed. Please update the app.", context.getString(loanProblemRes(ServerSync.UNREADABLE), ""))

        // Once there is a library it can read, the phone goes on, and what changed here meanwhile is not lost.
        val readable = Json.parseToJsonElement("""{"exportedAt":1,"books":[{"id":1,"title":"Dune"}],"shelves":[],"links":[],"quotes":[]}""")
        api.vaultPush(readable, api.vaultPull(0).revision)
        assertTrue(anna.server.sync() is SyncResult.Done)
        assertEquals(listOf("Dune", "Emma"), anna.titles())
        assertEquals(rating - 1, anna.library.getBook(emma)!!.rating)
    }

    @Test fun oneLibraryOnEveryDevice() = runBlocking {
        val phone = phone("Anna")
        val emma = phone.library.addBook(Book(title = "Emma", authors = "Jane Austen", pageCount = 474))
        val dune = phone.library.addBook(Book(title = "Dune", authors = "Frank Herbert"))
        val list = phone.library.createShelf("Lieblinge")
        phone.library.setOnShelf(emma, list, true)
        phone.library.saveQuote(Quote(bookId = emma, text = "It is a truth universally acknowledged.", page = 1))
        phone.settings.setShareOptions(status = true, ratings = false)
        assertTrue(phone.join() is SyncResult.Done)

        // A new tablet, the same account: everything is simply there, the name and the settings too.
        val tablet = secondDevice(phone, "Tablet")
        assertEquals(listOf("Dune", "Emma"), tablet.titles())
        assertEquals("Lieblinge", tablet.library.shelves.first().single().name)
        assertEquals(1, tablet.library.links.first().size)
        assertEquals("It is a truth universally acknowledged.", tablet.library.quotes.first().single().quote.text)
        assertEquals("Anna", tablet.settings.current().profileName)
        assertFalse(tablet.settings.current().shareRatings)
        assertEquals(phone.id, tablet.id)

        // A change on the tablet shows up on the phone, without either being asked anything.
        tablet.library.modify(emma) { it.copy(rating = 5f, status = ReadingStatus.READ) }
        assertTrue(tablet.server.sync() is SyncResult.Done)
        assertTrue(phone.server.sync() is SyncResult.Done)
        assertEquals(5f, phone.library.getBook(emma)!!.rating)

        // Both change something while the other is not looking: neither change is lost.
        phone.library.modify(dune) { it.copy(review = "Sand.") }
        val added = phone.library.addBook(Book(title = "Momo", authors = "Michael Ende"))
        tablet.library.modify(emma) { it.copy(review = "Wunderbar.") }
        tablet.library.addBook(Book(title = "Persuasion", authors = "Jane Austen"))
        tablet.library.createShelf("Urlaub")
        assertTrue(tablet.server.sync() is SyncResult.Done)
        assertTrue(phone.server.sync() is SyncResult.Done)
        assertTrue(tablet.server.sync() is SyncResult.Done)
        for (device in listOf(phone, tablet)) {
            assertEquals(device.name, listOf("Dune", "Emma", "Momo", "Persuasion"), device.titles())
            assertEquals(device.name, "Sand.", device.library.getBook(dune)!!.review)
            assertEquals(device.name, "Wunderbar.", device.library.getBook(emma)!!.review)
            assertEquals(device.name, setOf("Lieblinge", "Urlaub"), device.library.shelves.first().map { it.name }.toSet())
            assertEquals(device.name, 1, device.library.quotes.first().size)
        }

        // Deleted on one device, untouched on the other: gone. Deleted here, changed there: it stays.
        phone.library.deleteBook(added)
        tablet.library.modify(dune) { it.copy(rating = 3f) }
        phone.library.deleteBook(dune)
        assertTrue(phone.server.sync() is SyncResult.Done)
        assertTrue(tablet.server.sync() is SyncResult.Done)
        assertTrue(phone.server.sync() is SyncResult.Done)
        for (device in listOf(phone, tablet)) {
            assertEquals(device.name, listOf("Dune", "Emma", "Persuasion"), device.titles())
            assertEquals(device.name, 3f, device.library.getBook(dune)!!.rating)
        }

        // Nothing to do means nothing is sent.
        assertTrue(phone.server.sync() is SyncResult.Done)
        assertTrue(tablet.server.sync() is SyncResult.Done)

        // Signing out leaves the books where they are, and signing in again carries on.
        tablet.server.signOut()
        assertEquals(SyncResult.Off, tablet.server.sync())
        assertEquals(3, tablet.titles().size)
        tablet.library.modify(emma) { it.copy(spice = 2) }
        assertTrue(tablet.server.signIn(phone.email, phone.password) is SyncResult.Done)
        phone.server.sync()
        assertEquals(2, phone.library.getBook(emma)!!.spice)
    }

    @Test fun anAccountAndADeviceThatBothHaveBooksAskWhichCounts() = runBlocking {
        val first = phone("Anna")
        first.library.addBook(Book(title = "Emma"))
        first.library.addBook(Book(title = "Dune"))
        assertTrue(first.join() is SyncResult.Done)

        // Another phone that has been in use for a while signs in to that account.
        val second = phone("Zweit")
        second.library.addBook(Book(title = "Momo"))
        assertEquals(SyncResult.Choose(onAccount = 2, onDevice = 1), second.server.signIn(first.email, first.password))
        // Until that is answered nothing is touched, on either side.
        assertEquals(listOf("Momo"), second.titles())
        assertEquals(SyncResult.Choose(onAccount = 2, onDevice = 1), second.server.sync())
        assertTrue(second.backup.replaced(second.replacedDir).isEmpty())
        // A book that is added while the answer is on its way is part of what gets replaced, and so of what is put aside.
        second.line.after("shelfmark_vault_pull") { second.library.addBook(Book(title = "Krabat")) }
        assertTrue(second.server.choose(Keep.ACCOUNT) is SyncResult.Done)
        assertEquals(listOf("Dune", "Emma"), second.titles())
        // The library that had to go was put aside first, as a backup file of the usual kind.
        val gone = second.backup.replaced(second.replacedDir).single()
        assertEquals(listOf("Krabat", "Momo"), second.titlesIn(gone))

        // The other answer: this device's library replaces the one on the account.
        val third = phone("Dritt")
        third.library.addBook(Book(title = "Faust"))
        assertTrue(third.server.signIn(first.email, first.password) is SyncResult.Choose)
        assertTrue(third.server.choose(Keep.DEVICE) is SyncResult.Done)
        first.server.sync()
        second.server.sync()
        assertEquals(listOf("Faust"), first.titles())
        assertEquals(listOf("Faust"), second.titles())
        // Here it is the account's library that was put aside, on the device that replaced it.
        val replaced = third.backup.replaced(third.replacedDir).single()
        assertEquals(listOf("Dune", "Emma"), third.titlesIn(replaced))

        // Whoever chose wrongly gets it back the way any backup is restored, and it goes to the account from there.
        assertEquals(2, replaced.inputStream().use { third.backup.restore(it) })
        assertTrue(third.server.sync() is SyncResult.Done)
        first.server.sync()
        assertEquals(listOf("Dune", "Emma"), first.titles())
    }

    @Test fun twoLibrariesThatWereNeverInStepArePutTogether() = runBlocking {
        val first = phone("Anna")
        val emma = first.library.addBook(Book(title = "Emma", authors = "Jane Austen", isbn = "9780141439587", rating = 5f))
        first.library.addBook(Book(title = "Dune", authors = "Frank Herbert"))
        val favourites = first.library.createShelf("Lieblinge")
        first.library.setOnShelf(emma, favourites, true)
        first.library.saveQuote(Quote(bookId = emma, text = "Emma Woodhouse, handsome, clever, and rich.", page = 1))
        first.settings.setTheme("midnight")
        assertTrue(first.join() is SyncResult.Done)

        // Another phone has been in use for a while, with the same novel typed in by hand and read half way.
        val second = phone("Zweit")
        val emmaHere = second.library.addBook(Book(title = "Emma", authors = "Jane Austen, Fiona Stafford", review = "Wunderbar.", pageCount = 474))
        val momo = second.library.addBook(Book(title = "Momo", authors = "Michael Ende"))
        val here = second.library.createShelf("lieblinge")
        second.library.setOnShelf(emmaHere, here, true)
        second.library.setOnShelf(momo, here, true)
        second.library.saveQuote(Quote(bookId = emmaHere, text = "Emma Woodhouse, handsome, clever, and rich.", page = 1))
        second.library.saveQuote(Quote(bookId = emmaHere, text = "Seldom, very seldom, does complete truth belong to any human disclosure.", page = 400))
        second.library.logSession(ReadingSession(bookId = emmaHere, startPage = 0, endPage = 50, minutes = 40f))
        // It is being read at this moment, and goes on being timed under the number the account knows it by.
        second.settings.setTimer(TimerState(emmaHere, runningSince = 5, accumulatedSeconds = 60, startedAt = 1, startPage = 50))
        assertEquals(SyncResult.Choose(onAccount = 2, onDevice = 2), second.server.signIn(first.email, first.password))
        assertTrue(second.server.choose(Keep.BOTH) is SyncResult.Done)
        assertEquals(TimerState(emma, runningSince = 5, accumulatedSeconds = 60, startedAt = 1, startPage = 50), second.settings.current().timer)
        // The app stops the timer of a book that is gone. By then it is another book that is being timed.
        second.settings.stopTimerOf(emmaHere)
        assertEquals(emma, second.settings.current().timer?.bookId)
        second.settings.stopTimerOf(emma)
        assertNull(second.settings.current().timer)

        // Both phones show the same afterwards: three books, and Emma once.
        assertTrue(first.server.sync() is SyncResult.Done)
        for (device in listOf(second, first)) {
            assertEquals(device.name, listOf("Dune", "Emma", "Momo"), device.titles())
            // The copy that was changed last stays, under the number the account knows the book by, and takes what it lacked from the other.
            val one = device.library.getBook(emma)!!
            assertEquals(device.name, "Wunderbar.", one.review)
            assertEquals(device.name, 50, one.currentPage)
            assertEquals(device.name, ReadingStatus.READING, one.status)
            assertEquals(device.name, 5f, one.rating)
            assertEquals(device.name, "9780141439587", one.isbn)
            // What belonged to either copy belongs to the one book. The quote both had is there once.
            assertEquals(device.name, listOf(1, 400), device.library.quotesOf(emma).first().map { it.page }.sorted())
            assertEquals(device.name, 50, device.library.sessionsOf(emma).first().single().endPage)
            // The two lists of the same name are one, with the books of both.
            val list = device.library.shelves.first().single()
            assertEquals(device.name, "Lieblinge", list.name)
            assertEquals(device.name, setOf("Emma", "Momo"), device.library.links.first().filter { it.shelfId == list.id }.map { link -> device.library.getBook(link.bookId)!!.title }.toSet())
            // The settings are the account's.
            assertEquals(device.name, "midnight", device.settings.current().theme)
        }
        // Neither library is what it was, so both were put aside, and one did not push the other out.
        val aside = second.backup.replaced(second.replacedDir)
        assertEquals(setOf(BackupManager.OF_ACCOUNT, BackupManager.OF_DEVICE), aside.map { BackupManager.replacedOf(it) }.toSet())
        assertEquals(listOf("Dune", "Emma"), second.titlesIn(aside.first { BackupManager.replacedOf(it) == BackupManager.OF_ACCOUNT }))
        assertEquals(listOf("Emma", "Momo"), second.titlesIn(aside.first { BackupManager.replacedOf(it) == BackupManager.OF_DEVICE }))
        // The question is answered: the next sync does not ask again.
        assertTrue(second.server.sync() is SyncResult.Done)

        // Somebody saves to the account while a third phone is putting its books in. Nothing of that is lost.
        val third = phone("Dritt")
        third.library.addBook(Book(title = "Faust", authors = "Johann Wolfgang von Goethe"))
        assertTrue(third.server.signIn(first.email, first.password) is SyncResult.Choose)
        third.line.after("shelfmark_vault_pull") {
            first.library.addBook(Book(title = "Krabat", authors = "Otfried Preussler"))
            assertTrue(first.server.sync() is SyncResult.Done)
        }
        assertTrue(third.server.choose(Keep.BOTH) is SyncResult.Done)
        assertTrue(first.server.sync() is SyncResult.Done)
        assertEquals(listOf("Dune", "Emma", "Faust", "Krabat", "Momo"), third.titles())
        assertEquals(listOf("Dune", "Emma", "Faust", "Krabat", "Momo"), first.titles())
        // What was put aside there are the two libraries as they were before, not what came of them on the way.
        val kept = third.backup.replaced(third.replacedDir)
        assertEquals(2, kept.size)
        assertEquals(listOf("Faust"), third.titlesIn(kept.first { BackupManager.replacedOf(it) == BackupManager.OF_DEVICE }))
        assertEquals(listOf("Dune", "Emma", "Momo"), third.titlesIn(kept.first { BackupManager.replacedOf(it) == BackupManager.OF_ACCOUNT }))
    }

    @Test fun anEarlierVersionOfTheLibraryCanBeBroughtBack() = runBlocking {
        val phone = phone("Anna")
        val emma = phone.library.addBook(Book(title = "Emma"))
        assertTrue(phone.join() is SyncResult.Done)
        // Nothing was replaced yet, so nothing was kept.
        assertEquals(History.Versions(emptyList()), phone.server.history())

        // The first change replaces the library the account had, and that one is kept.
        phone.library.addBook(Book(title = "Dune"))
        assertTrue(phone.server.sync() is SyncResult.Done)
        val first = (phone.server.history() as History.Versions).versions.single()
        assertEquals(1, first.books)
        assertEquals(1L, first.revision)
        assertTrue(first.at > 1_600_000_000_000)
        // Not every save is kept: within an hour of a version that is, the next ones are not.
        phone.library.addBook(Book(title = "Momo"))
        phone.library.modify(emma) { it.copy(rating = 5f) }
        assertTrue(phone.server.sync() is SyncResult.Done)
        assertEquals(listOf(first), (phone.server.history() as History.Versions).versions)
        val tablet = secondDevice(phone, "Tablet")

        // The first version is brought back. A quote written a moment before had not reached
        // the account yet: it goes there first, so that what is replaced is the library as it is now.
        phone.library.saveQuote(Quote(bookId = emma, text = "Emma Woodhouse, handsome, clever, and rich.", page = 1))
        assertNull(phone.server.restoreVersion(first.revision))
        assertEquals(listOf("Emma"), phone.titles())
        assertEquals(0f, phone.library.getBook(emma)!!.rating)
        assertTrue(phone.library.quotes.first().isEmpty())
        // Every other device takes it over like any change from elsewhere.
        assertTrue(tablet.server.sync() is SyncResult.Done)
        assertEquals(listOf("Emma"), tablet.titles())

        // What it replaced is kept in turn, the newest first, so bringing something back can be taken back.
        val versions = (tablet.server.history() as History.Versions).versions
        assertEquals(listOf(3, 1), versions.map { it.books })
        assertNull(tablet.server.restoreVersion(versions.first().revision))
        assertTrue(phone.server.sync() is SyncResult.Done)
        for (device in listOf(tablet, phone)) {
            assertEquals(device.name, listOf("Dune", "Emma", "Momo"), device.titles())
            assertEquals(device.name, 5f, device.library.getBook(emma)!!.rating)
            assertEquals(device.name, 1, device.library.quotes.first().size)
        }

        // What the reader does while the earlier version is on its way is not run over by it.
        phone.line.after("shelfmark_vault_restore") { phone.library.modify(emma) { it.copy(review = "Noch einmal gelesen.") } }
        assertNull(phone.server.restoreVersion(first.revision))
        assertEquals(listOf("Emma"), phone.titles())
        assertEquals("Noch einmal gelesen.", phone.library.getBook(emma)!!.review)
        assertTrue(tablet.server.sync() is SyncResult.Done)
        assertEquals(listOf("Emma"), tablet.titles())
        assertEquals("Noch einmal gelesen.", tablet.library.getBook(emma)!!.review)

        // A version the server does not keep (any more) is said to be gone, and nothing changes.
        assertEquals("unknown_version", phone.server.restoreVersion(987_654_321))
        assertEquals(listOf("Emma"), phone.titles())
    }

    @Test fun aFriendWhoComesByMyCodeIsNewsOnce() = runBlocking {
        val anna = phone("Anna")
        val ben = phone("Ben")
        val cleo = phone("Cleo")
        val dora = phone("Dora")
        anna.library.addBook(Book(title = "Emma"))
        for (somebody in listOf(anna, ben, cleo, dora)) assertTrue(somebody.join() is SyncResult.Done)
        val code = anna.settings.current().friendCode

        // Ben types in Anna's code. He did that himself and needs no telling.
        ben.server.addFriend(code).getOrThrow()
        assertTrue((ben.server.sync() as SyncResult.Done).joined.isEmpty())
        // Anna was not asked. She is told, once.
        assertEquals(listOf("Ben"), (anna.server.sync() as SyncResult.Done).joined.map { it.name })
        assertTrue((anna.server.sync() as SyncResult.Done).joined.isEmpty())

        // A device that is new to the account takes everybody who is there as seen...
        val tablet = secondDevice(anna, "Tablet")
        assertTrue((tablet.server.sync() as SyncResult.Done).joined.isEmpty())
        // ...and hears of whoever comes after that, as the phone does. Each device says it once.
        cleo.server.addFriend(code).getOrThrow()
        assertEquals(listOf("Cleo"), (tablet.server.sync() as SyncResult.Done).joined.map { it.name })
        assertEquals(listOf("Cleo"), (anna.server.sync() as SyncResult.Done).joined.map { it.name })
        assertTrue((tablet.server.sync() as SyncResult.Done).joined.isEmpty())

        // The other way round: Anna types in Dora's code. Now Dora is the one who is told.
        anna.server.addFriend(dora.settings.current().friendCode).getOrThrow()
        assertTrue((anna.server.sync() as SyncResult.Done).joined.isEmpty())
        assertTrue((tablet.server.sync() as SyncResult.Done).joined.isEmpty())
        assertEquals(listOf("Anna"), (dora.server.sync() as SyncResult.Done).joined.map { it.name })

        // Somebody who was removed and comes again is news again.
        assertNull(anna.server.removeFriend(ben.id))
        ben.server.sync()
        ben.server.addFriend(code).getOrThrow()
        assertEquals(listOf("Ben"), (anna.server.sync() as SyncResult.Done).joined.map { it.name })
    }

    @Test fun sinceWhenAFriendIsOneComesFromTheServerAndStays() = runBlocking {
        val anna = phone("Anna")
        val ben = phone("Ben")
        befriend(anna, ben)
        suspend fun Phone.since(friend: Phone) = social.getFriend(friend.id)!!.since
        val since = ben.since(anna)
        assertTrue("$since", since > 0)
        // It is the same moment for both.
        assertEquals(since, anna.since(ben))

        // A library of hers that is newer replaces what is known of her, but not that.
        anna.library.addBook(Book(title = "Emma"))
        assertTrue(anna.server.sync() is SyncResult.Done)
        assertTrue(ben.server.sync() is SyncResult.Done)
        assertEquals("Emma", ben.onShelfOf(anna, "Emma").title)
        assertEquals(since, ben.since(anna))

        // A friend from before the app remembered it: the next look at the server tells.
        ben.db.social().setSince(anna.id, 0)
        assertTrue(ben.server.sync() is SyncResult.Done)
        assertEquals(since, ben.since(anna))

        // Signed out, her shelf is one that was brought here once. That it came through the server is not forgotten.
        ben.server.signOut()
        assertFalse(ben.social.getFriend(anna.id)!!.online)
        assertEquals(since, ben.since(anna))
        // Signed in again they are what they were, and nobody who joined is announced a second time.
        val back = ben.server.signIn(ben.email, ben.password) as SyncResult.Done
        assertTrue(back.joined.isEmpty())
        assertTrue((ben.server.sync() as SyncResult.Done).joined.isEmpty())
        assertTrue(ben.social.getFriend(anna.id)!!.online)
    }

    @Test fun whoLeavesWhileNobodyIsSignedInIsGoneAfterwards() = runBlocking {
        val anna = phone("Anna")
        val ben = phone("Ben")
        val cleo = phone("Cleo")
        ben.library.addBook(Book(title = "Momo"))
        befriend(anna, ben, cleo)
        anna.server.sync()
        // A shelf that came as a file, from somebody without an account.
        val dora = UUID.randomUUID().toString()
        anna.social.import(ShareCodec.encode(Envelope(type = Envelope.TYPE_LIBRARY, library = SharedLibrary(dora, "Dora", 1, includesStatus = true, includesRatings = true, books = listOf(SharedBook(1, "Ronja"))))))
        anna.server.signOut()
        assertNull(ben.server.removeFriend(anna.id))
        assertTrue(anna.server.signIn(anna.email, anna.password) is SyncResult.Done)
        assertNull(anna.social.getFriend(ben.id))
        assertNotNull(anna.social.getFriend(cleo.id))
        assertNotNull(anna.social.getFriend(dora))

        // Somebody else signs in on this phone: their friends are other people.
        anna.server.signOut()
        assertTrue(anna.server.signIn(ben.email, ben.password) is SyncResult)
        assertNull(anna.social.getFriend(cleo.id))
        assertNotNull(anna.social.getFriend(dora))
    }

    @Test fun aVersionThatIsBroughtBackHasItsPictures() = runBlocking {
        val anna = phone("Anna")
        anna.covers.file("emma.jpg").writeBytes(byteArrayOf(1, 2, 3, 4))
        val emma = anna.library.addBook(Book(title = "Emma", coverPath = "emma.jpg"))
        anna.library.addBook(Book(title = "Dune"))
        assertTrue(anna.join() is SyncResult.Done)
        // Deleted by mistake, here and with its file.
        anna.library.deleteBook(emma)
        assertTrue(anna.server.sync() is SyncResult.Done)
        assertTrue(isThere("${anna.id}/emma.jpg"))
        val version = (anna.server.history() as History.Versions).versions.single { it.books == 2 }
        assertNull(anna.server.restoreVersion(version.revision))
        assertEquals(listOf("Dune", "Emma"), anna.titles())
        assertEquals(config.coverAddress("${anna.id}/emma.jpg"), anna.library.getBook(emma)!!.coverUrl)
        assertTrue(isThere("${anna.id}/emma.jpg"))
    }

    @Test fun aBorrowedBookKeepsItsCoverWhateverTheLenderDoes() = runBlocking {
        val anna = phone("Anna")
        val ben = phone("Ben")
        anna.covers.file("dune.jpg").writeBytes(byteArrayOf(1, 2, 3, 4))
        val dune = anna.library.addBook(Book(title = "Dune", coverPath = "dune.jpg"))
        befriend(anna, ben)
        anna.server.sync(); ben.server.sync()
        lend(anna, ben, "Dune")
        val theirs = config.coverAddress("${anna.id}/dune.jpg")
        ben.server.sync()
        ben.server.sync()
        val copy = ben.library.allBooks().single()
        assertEquals("Dune", copy.title)
        assertTrue(copy.coverUrl, copy.coverUrl.startsWith(config.coverAddress("${ben.id}/")) && copy.coverUrl != theirs)
        assertTrue(ben.covers.file(copy.coverPath).exists())
        assertTrue(isThere(copy.coverUrl.removePrefix(config.coverAddress(""))))
        assertNotNull(anna.library.getBook(dune))
    }

    @Test fun anAccountWithoutABookKeepsItsNameAndItsLooks() = runBlocking {
        val anna = phone("Anna")
        anna.settings.setTheme("midnight")
        anna.settings.saveCustomTheme(CustomTheme("moor", "Moor", 1, 2, 3, 4))
        assertTrue(anna.join() is SyncResult.Done)
        // A new phone, nothing on it and nothing set.
        val fresh = phone("")
        assertTrue(fresh.server.signIn(anna.email, anna.password) is SyncResult.Done)
        for (device in listOf(fresh, anna)) {
            anna.server.sync()
            assertEquals("Anna", device.settings.current().profileName)
            assertEquals("midnight", device.settings.current().theme)
            assertEquals(listOf("moor"), device.settings.current().customThemes.map { it.id })
        }
        // One with books and a name of its own: the books go to the account, the looks come from there.
        val filled = phone("Änni")
        filled.library.addBook(Book(title = "Emma"))
        filled.settings.setFestive(false)
        assertTrue(filled.server.signIn(anna.email, anna.password) is SyncResult.Done)
        assertEquals("Anna" to "midnight", filled.settings.current().profileName to filled.settings.current().theme)
        assertFalse(filled.settings.current().festive)
        anna.server.sync()
        assertEquals(listOf("Emma"), anna.titles())
        assertFalse(anna.settings.current().festive)
    }

    @Test fun theBooksOfAPhoneKeepTheirCoversWhenTheAccountGoes() = runBlocking {
        val anna = phone("Anna")
        anna.covers.file("emma.jpg").writeBytes(byteArrayOf(1, 2, 3, 4))
        anna.library.addBook(Book(title = "Emma", coverPath = "emma.jpg"))
        anna.join()
        // The tablet knows the picture by its address only.
        val tablet = secondDevice(anna, "Tablet")
        assertFalse(tablet.covers.file("emma.jpg").exists())
        assertNull(tablet.server.deleteAccount())
        assertFalse(isThere("${anna.id}/emma.jpg"))
        val left = tablet.library.allBooks().single()
        assertEquals("" to "emma.jpg", left.coverUrl to left.coverPath)
        assertEquals(listOf<Byte>(1, 2, 3, 4), tablet.covers.file("emma.jpg").readBytes().toList())
    }

    @Test fun whatTheReaderDoesWhileASyncIsOnItsWayIsNotRunOver() = nothingIsRunOver { phone, then -> phone.line.after("shelfmark_vault_pull", then = then) }

    /** The same in the moment between the look at the library and the write over it. */
    @Test fun whatTheReaderDoesBetweenLookAndWriteIsNotRunOver() = nothingIsRunOver { phone, then ->
        phone.afterLook = {
            phone.afterLook = {}
            then()
        }
    }

    private fun nothingIsRunOver(meanwhile: (Phone, suspend () -> Unit) -> Unit) = runBlocking {
        val phone = phone("Anna")
        val emma = phone.library.addBook(Book(title = "Emma"))
        val dune = phone.library.addBook(Book(title = "Dune"))
        assertTrue(phone.join() is SyncResult.Done)
        val tablet = secondDevice(phone, "Tablet")

        // The tablet gave Emma stars. The phone has nothing new, and would take over what the account holds.
        tablet.library.modify(emma) { it.copy(rating = 5f) }
        assertTrue(tablet.server.sync() is SyncResult.Done)
        // But while the answer is on its way, the reader writes a line about Dune and keeps a quote.
        meanwhile(phone) {
            phone.library.modify(dune) { it.copy(review = "Sand.") }
            phone.library.saveQuote(Quote(bookId = dune, text = "Fear is the mind-killer."))
        }
        assertTrue(phone.server.sync() is SyncResult.Done)
        assertEquals(5f, phone.library.getBook(emma)!!.rating)
        assertEquals("Sand.", phone.library.getBook(dune)!!.review)
        assertEquals(1, phone.library.quotes.first().size)
        // It went to the account with the same sync.
        assertTrue(tablet.server.sync() is SyncResult.Done)
        assertEquals("Sand.", tablet.library.getBook(dune)!!.review)
        assertEquals(1, tablet.library.quotes.first().size)

        // The same when both have something new and the two libraries are put together.
        tablet.library.modify(emma) { it.copy(spice = 3) }
        assertTrue(tablet.server.sync() is SyncResult.Done)
        phone.library.modify(dune) { it.copy(rating = 4f) }
        meanwhile(phone) {
            phone.library.addBook(Book(title = "Momo"))
            phone.library.logSession(ReadingSession(bookId = dune, startPage = 0, endPage = 30, minutes = 25f))
        }
        assertTrue(phone.server.sync() is SyncResult.Done)
        assertTrue(tablet.server.sync() is SyncResult.Done)
        for (device in listOf(phone, tablet)) {
            assertEquals(device.name, listOf("Dune", "Emma", "Momo"), device.titles())
            assertEquals(device.name, 3, device.library.getBook(emma)!!.spice)
            assertEquals(device.name, 4f, device.library.getBook(dune)!!.rating)
            assertEquals(device.name, 30, device.library.getBook(dune)!!.currentPage)
            assertEquals(device.name, 1, device.library.sessions.first().size)
        }

        // The settings go the same way. A name from the tablet does not undo a theme picked here meanwhile.
        tablet.settings.setProfileName("Anna B.")
        assertTrue(tablet.server.sync() is SyncResult.Done)
        meanwhile(phone) { phone.settings.setTheme("midnight") }
        assertTrue(phone.server.sync() is SyncResult.Done)
        assertEquals("Anna B.", phone.settings.current().profileName)
        assertEquals("midnight", phone.settings.current().theme)
        assertTrue(tablet.server.sync() is SyncResult.Done)
        assertEquals("midnight", tablet.settings.current().theme)

        // A library that does not hold still at all is left alone after a few tries. Nothing is run
        // over to get done, and the next sync finds it at rest.
        tablet.library.modify(emma) { it.copy(rating = 2f) }
        assertTrue(tablet.server.sync() is SyncResult.Done)
        var page = 100
        phone.afterLook = { phone.library.modify(dune) { it.copy(currentPage = ++page) } }
        assertTrue(phone.server.sync() is SyncResult.Done)
        assertTrue(page > 101)
        assertEquals(page, phone.library.getBook(dune)!!.currentPage)
        assertEquals(5f, phone.library.getBook(emma)!!.rating)
        phone.afterLook = {}
        assertTrue(phone.server.sync() is SyncResult.Done)
        assertEquals(2f, phone.library.getBook(emma)!!.rating)
        assertEquals(page, phone.library.getBook(dune)!!.currentPage)
        assertTrue(tablet.server.sync() is SyncResult.Done)
        assertEquals(page, tablet.library.getBook(dune)!!.currentPage)
    }

    @Test fun aCoverPhotoNobodyShowsAnyMoreIsTakenOffTheStorage() = runBlocking {
        val anna = phone("Anna")
        for (name in listOf("emma.jpg", "dune.jpg", "momo.jpg")) anna.covers.file(name).writeBytes(byteArrayOf(1, 2, 3, 4))
        val emma = anna.library.addBook(Book(title = "Emma", coverPath = "emma.jpg"))
        val dune = anna.library.addBook(Book(title = "Dune", coverPath = "dune.jpg"))
        val momo = anna.library.addBook(Book(title = "Momo", coverPath = "momo.jpg"))
        assertTrue(anna.join() is SyncResult.Done)
        val me = anna.id
        for (name in listOf("emma.jpg", "dune.jpg", "momo.jpg")) assertTrue(name, isThere("$me/$name"))

        // A picture that was there for less than an hour is in no earlier version: nobody will see it again, and it goes.
        anna.covers.file("dune2.jpg").writeBytes(byteArrayOf(5))
        anna.library.modify(dune) { it.copy(coverPath = "dune2.jpg") }
        assertTrue(anna.server.sync() is SyncResult.Done)
        assertTrue(isThere("$me/dune2.jpg"))
        anna.library.modify(dune) { it.copy(coverPath = "", coverUrl = "https://catalogue.example/dune.jpg") }
        assertTrue(anna.server.sync() is SyncResult.Done)
        assertEquals(!newest, isThere("$me/dune2.jpg"))
        // One that an earlier version shows stays: that version can be brought back. So does one that another book shows.
        anna.library.deleteBook(emma)
        val twin = anna.library.addBook(Book(title = "Momo, das zweite Exemplar", coverUrl = config.coverAddress("$me/momo.jpg")))
        assertTrue(anna.server.sync() is SyncResult.Done)
        assertTrue(isThere("$me/emma.jpg"))
        assertTrue(isThere("$me/dune.jpg"))
        val tablet = secondDevice(anna, "Tablet")
        tablet.library.deleteBook(momo)
        tablet.library.deleteBook(twin)
        assertTrue(tablet.server.sync() is SyncResult.Done)
        assertTrue(isThere("$me/momo.jpg"))
        assertTrue(anna.server.sync() is SyncResult.Done)
        assertEquals(listOf("Dune"), anna.titles())

        // Before an account is deleted its folder is emptied, also of pictures that no book knows of any more.
        val api = ServerApi(config, poster, anna.settings.current().accessToken)
        api.uploadCover("$me/vergessen.jpg", byteArrayOf(5, 6))
        anna.covers.file("neu.jpg").writeBytes(byteArrayOf(7, 8))
        anna.library.addBook(Book(title = "Krabat", coverPath = "neu.jpg"))
        assertTrue(anna.server.sync() is SyncResult.Done)
        assertEquals(setOf("emma.jpg", "dune.jpg", "momo.jpg", "neu.jpg", "vergessen.jpg"), api.listCovers(me).toSet() - "dune2.jpg")
        assertNull(anna.server.deleteAccount())
        assertFalse(isThere("$me/vergessen.jpg"))
        assertFalse(isThere("$me/neu.jpg"))
    }

    @Test fun signingInGoesWrongInPlainWords() = runBlocking {
        val anna = phone("Anna")
        assertEquals(SyncResult.Failed("invalid_credentials"), anna.server.signIn(anna.email, anna.password))
        assertFalse(anna.settings.current().signedIn)
        assertTrue(anna.join() is SyncResult.Done)
        val other = phone("Doppelt")
        assertEquals(SyncResult.Failed("user_already_exists"), other.server.signUp(anna.email, "ein-anderes-passwort"))
        assertEquals(SyncResult.Failed("invalid_credentials"), other.server.signIn(anna.email, "falsches-passwort"))
        assertFalse(other.settings.current().signedIn)
        assertNull(anna.server.recover(anna.email))
    }

    @Test fun aStrangerLearnsNothing() = runBlocking {
        val anna = phone("Anna")
        val cleo = phone("Cleo")
        anna.library.addBook(Book(title = "Emma"))
        anna.join()
        cleo.join()
        // Without the code Cleo sees nobody, and cannot ask Anna for anything.
        assertTrue(cleo.social.friends.first().isEmpty())
        val asCleo = ServerApi(config, poster, cleo.settings.current().accessToken)
        val refused = runCatching { asCleo.loanAsk(FriendBook(friendId = anna.id, remoteId = 1, title = "Emma"), "") }
        assertEquals("not_friends", (refused.exceptionOrNull() as ServerException).reason)
        assertTrue(asCleo.sync(emptyMap()).loans.isEmpty())
        // Her library is her own: Cleo's is empty of Anna's books, whatever she asks for.
        assertNull(asCleo.vaultPull(0).payload?.toString()?.takeIf { "Emma" in it })
        // Without a sign-in there is no library, no friends, nothing but the daily check.
        val nobody = ServerApi(config, poster)
        nobody.ping()
        assertEquals("signed_out", (runCatching { nobody.vaultPull(0) }.exceptionOrNull() as ServerException).reason)
        val forged = runCatching { ServerApi(config, poster, "not-a-real-token").sync(emptyMap()) }.exceptionOrNull() as ServerException
        assertTrue(forged.reason, forged.reason in setOf("expired", "signed_out", "key"))
    }
}

@RunWith(RobolectricTestRunner::class)
class ServerSyncTest : ServerStory() {
    private val server = FakeServer()
    override val poster: HttpPoster get() = server
    override val config = ServerConfig("https://example.supabase.co", "sb_publishable_test")

    /** How often something went to the server, as a whole or in parts. */
    private fun calls(function: String) = (server.calls["shelfmark_$function"] ?: 0) + (server.calls["shelfmark_${function.removeSuffix("_push")}_patch"] ?: 0)

    @Test fun nothingIsSentThatDidNotChange() = runBlocking {
        val anna = phone("Anna")
        val bookId = anna.library.addBook(Book(title = "Emma"))
        anna.join()
        assertEquals(1, calls("publish"))
        assertEquals(1, calls("vault_push"))
        assertEquals(1L, server.revisionOf(anna.email))
        anna.server.sync()
        anna.server.sync()
        assertEquals(1, calls("publish"))
        assertEquals(1, calls("vault_push"))
        assertEquals(1, server.calls["shelfmark_hello"])
        anna.library.modify(bookId) { it.copy(rating = 5f) }
        anna.server.sync()
        assertEquals(2, calls("publish"))
        assertEquals(2L, server.revisionOf(anna.email))
        // Sharing less is a change too, and a new name is told to the server.
        anna.settings.setShareOptions(status = true, ratings = false)
        anna.server.sync()
        assertEquals(3, calls("publish"))
        anna.settings.setProfileName("Anna B.")
        anna.server.sync()
        assertEquals(2, server.calls["shelfmark_hello"])
    }

    /** A library with as many books as somebody has who reads a lot, and a friend and a second device that want to hear of it. */
    private fun shelfOf(count: Int): List<Pair<Book, List<Long>>> = (1..count).map { i ->
        Book(title = "Band $i", authors = "Autor ${i % 40}", pageCount = 200 + i, coverUrl = "https://covers.openlibrary.org/b/id/$i-L.jpg", description = "Ein Mann geht durch den Regen und findet ein Buch. ".repeat(12)) to emptyList()
    }

    @Test fun aServerThatCannotReadTheChangesGetsAllOfIt() = runBlocking {
        val anna = phone("Anna")
        anna.library.addBooks(shelfOf(40))
        anna.join()
        val tablet = secondDevice(anna, "Tablet")
        val ben = phone("Ben")
        befriend(anna, ben)
        repeat(2) { anna.server.sync(); tablet.server.sync(); ben.server.sync() }
        server.refusesParts = true
        val book = anna.library.allBooks().first { it.title == "Band 20" }.id
        anna.library.modify(book) { it.copy(rating = 5f) }
        assertTrue(anna.server.sync() is SyncResult.Done)
        tablet.server.sync()
        ben.server.sync()
        assertEquals(5f, tablet.library.allBooks().first { it.title == "Band 20" }.rating)
        assertEquals(5f, ben.social.friendBooks(anna.id).first().first { it.title == "Band 20" }.rating)
    }

    @Test fun oneStarIsOneBookAndNotTheWholeLibrary() = runBlocking {
        val anna = phone("Anna")
        anna.library.addBooks(shelfOf(300))
        anna.join()
        anna.server.sync()
        val whole = server.sent
        assertTrue("$whole", whole > 300_000)
        val tablet = secondDevice(anna, "Tablet")
        tablet.server.sync()
        val book = anna.library.allBooks()[150].id
        val ben = phone("Ben")
        befriend(anna, ben)
        repeat(2) { anna.server.sync(); ben.server.sync() }
        assertEquals(300, ben.social.friendBooks(anna.id).first().size)

        suspend fun costs(device: Phone): Pair<Long, Long> {
            server.sent = 0
            server.received = 0
            assertTrue(device.server.sync() is SyncResult.Done)
            return server.sent to server.received
        }
        // The library and what friends see of it, up in three short messages.
        anna.library.modify(book) { it.copy(rating = 5f) }
        val (up, _) = costs(anna)
        assertTrue("a star of mine: $up bytes", up < 4_000)
        // Down to the other device of the account, which has nothing to publish: that was done.
        val (answer, down) = costs(tablet)
        assertTrue("a star from elsewhere: $down bytes", down < 4_000)
        assertTrue("$answer", answer < 600)
        assertEquals(5f, tablet.library.getBook(book)!!.rating)
        assertEquals(anna.backup.snapshot(at = 0), tablet.backup.snapshot(at = 0))
        // And to a friend, for whom the book keeps its place.
        val row = ben.social.friendBooks(anna.id).first().first { it.remoteId == book }.localId
        val (_, toFriend) = costs(ben)
        assertTrue("a star of a friend: $toFriend bytes", toFriend < 5_000)
        assertEquals(5f, ben.social.getFriendBook(row)!!.rating)
        // And back: a book that goes, a new one, a quote, a list with a book on it, a setting.
        tablet.library.deleteBook(anna.library.allBooks()[3].id)
        tablet.library.addBook(Book(title = "Ronja"))
        tablet.library.saveQuote(Quote(bookId = book, text = "Jemand musste ihn verleumdet haben."))
        tablet.library.setOnShelf(book, tablet.library.createShelf("Ferien"), member = true)
        tablet.settings.setTheme("midnight")
        assertTrue(costs(tablet).first < 6_000)
        assertTrue(costs(anna).second < 6_000)
        assertEquals(tablet.backup.snapshot(at = 0), anna.backup.snapshot(at = 0))
        assertEquals("midnight", anna.settings.current().theme)
        // The friend has the same shelf as somebody who is a friend only now and gets all of it.
        anna.settings.setShareOptions(status = true, ratings = false)
        anna.server.sync()
        ben.server.sync()
        val cleo = phone("Cleo")
        befriend(anna, cleo)
        repeat(2) { cleo.server.sync() }
        suspend fun Phone.sees() = social.friendBooks(anna.id).first().map { it.copy(localId = 0) }.sortedBy { it.remoteId } to social.getFriend(anna.id)!!.let { Triple(it.name, it.includesRatings, it.sharedAt) }
        assertEquals(cleo.sees(), ben.sees())
        assertEquals(300, ben.sees().first.size)
        // What the server holds is what both have: somebody who starts anew gets the same library.
        val fresh = secondDevice(anna, "Neu")
        assertEquals(anna.backup.snapshot(at = 0), fresh.backup.snapshot(at = 0))
        // Everything else went in parts: three people saved a library and handed out a shelf for the first time, and that was it.
        assertEquals(3, server.calls["shelfmark_vault_push"])
        assertEquals(3, server.calls["shelfmark_publish"])
    }

    @Test fun aLookThatFindsNothingNewIsOneShortQuestion() = runBlocking {
        val anna = phone("Anna")
        val ben = phone("Ben")
        anna.library.addBooks(shelfOf(50))
        befriend(anna, ben)
        repeat(3) { anna.server.sync(); ben.server.sync() }
        server.calls.clear()
        server.sent = 0
        server.received = 0
        repeat(5) { assertTrue(anna.server.sync() is SyncResult.Done) }
        assertEquals(mapOf("shelfmark_sync" to 5), server.calls.toMap())
        assertTrue("${server.sent} up, ${server.received} down", server.sent < 5 * 250 && server.received < 5 * 120)
        // A reminder that is due since midnight is said all the same. That is a matter of the day and not of the server.
    }

    @Test fun somebodyWithManyFriendsGetsAllTheirShelvesWithOneLook() = runBlocking {
        val anna = phone("Anna")
        anna.join()
        anna.server.sync()
        repeat(45) { n ->
            val friend = phone("Freund$n")
            friend.library.addBook(Book(title = "Band $n"))
            friend.join()
            friend.server.addFriend(anna.settings.current().friendCode).getOrThrow()
        }
        assertEquals(45, (anna.server.sync() as SyncResult.Done).libraries)
        assertEquals(45, anna.social.friends.first().count { it.bookCount == 1 })
    }

    @Test fun twoDevicesThatSaveAtTheSameTimeLoseNothingInParts() = runBlocking {
        val anna = phone("Anna")
        anna.library.addBooks(shelfOf(60))
        anna.join()
        anna.server.sync()
        val tablet = secondDevice(anna, "Tablet")
        tablet.server.sync()
        val (first, second) = anna.library.allBooks().map { it.id }.take(2)
        anna.library.modify(first) { it.copy(rating = 5f) }
        tablet.library.modify(first) { it.copy(currentPage = 30) }
        tablet.library.modify(second) { it.copy(rating = 2f) }
        // The tablet saves between the look of the phone and its save.
        anna.line.after("shelfmark_sync") { assertTrue(tablet.server.sync() is SyncResult.Done) }
        assertTrue(anna.server.sync() is SyncResult.Done)
        assertTrue(tablet.server.sync() is SyncResult.Done)
        for (device in listOf(anna, tablet)) {
            assertEquals(5f to 30, device.library.getBook(first)!!.let { it.rating to it.currentPage })
            assertEquals(2f, device.library.getBook(second)!!.rating)
        }
        assertEquals(anna.backup.snapshot(at = 0), tablet.backup.snapshot(at = 0))
    }

    @Test fun aServerThatForgetsWhatItCouldIsAskedTheOldWay() = runBlocking {
        val anna = phone("Anna")
        anna.library.addBooks(shelfOf(30))
        anna.join()
        anna.server.sync()
        assertEquals(6, anna.settings.marks().schema)
        server.beforePatches = true
        anna.library.modify(anna.library.allBooks().first().id) { it.copy(rating = 5f) }
        assertTrue(anna.server.sync() is SyncResult.Done)
        assertEquals(0, anna.settings.marks().schema)
        assertEquals(2, server.calls["shelfmark_vault_push"])
        server.beforePatches = false
        anna.server.sync()
        assertEquals(6, anna.settings.marks().schema)
    }

    @Test fun whatIsTooLargeIsSentOnceAndNotEveryMinute() = runBlocking {
        val anna = phone("Anna")
        anna.library.addBooks(shelfOf(40))
        anna.join()
        // The shelf for friends does not fit any more. That is no reason to call the sync failed.
        server.mostShelf = 2_000
        val book = anna.library.allBooks().first().id
        anna.library.modify(book) { it.copy(rating = 5f) }
        val before = calls("publish")
        repeat(4) { assertTrue(anna.server.sync() is SyncResult.Done) }
        assertTrue("${calls("publish") - before}", calls("publish") - before <= 2)
        // The library itself: said in words, and not sent again as it is.
        server.mostBytes = 3_000
        anna.library.modify(book) { it.copy(rating = 1f) }
        val saves = calls("vault_push")
        repeat(4) { assertEquals(SyncResult.Failed("too_large"), anna.server.sync()) }
        assertEquals(saves + 1, calls("vault_push"))
        assertEquals("Your library is larger than the server takes. It is safe on this device.", context.getString(serverProblemRes("too_large"), ""))
        // Another library is another try.
        server.mostBytes = 12_000_000
        anna.library.modify(book) { it.copy(rating = 2f) }
        assertTrue(anna.server.sync() is SyncResult.Done)
    }

    @Test fun whoeverStandsInFrontOfTheServerSignsNobodyOut() = runBlocking {
        val anna = phone("Anna")
        anna.library.addBook(Book(title = "Emma"))
        anna.join()
        // The project is over its quota, its key is being replaced, or a firewall does not like the address: not the sign-in service.
        for ((code, body) in listOf(402 to """{"message":"exceed_egress_quota"}""", 401 to """{"message":"Invalid API key"}""", 403 to "<html>no</html>", 404 to "")) {
            val closed = HttpPoster { url, headers, text -> if ("/auth/v1/token" in url) HttpAnswer(code, body) else server.post(url, headers, text) }
            val s = anna.settings.current()
            anna.settings.setSession("", s.refreshToken, 0, s.accountEmail)
            val sync = ServerSync(anna.db, anna.settings, anna.social, anna.backup, anna.covers, config, closed, File(folder.root, "closed.json"))
            assertTrue("$code", sync.sync() is SyncResult.Failed)
            assertTrue("$code", anna.settings.current().signedIn)
            assertFalse("$code", anna.settings.current().signedOutNotice)
        }
        // The account was deleted on another device. The token is good for a while, the sign-in is over.
        val gone = HttpPoster { url, headers, text -> if ("/rpc/" in url) HttpAnswer(400, """{"code":"P0001","message":"shelfmark:signed_out"}""") else server.post(url, headers, text) }
        val sync = ServerSync(anna.db, anna.settings, anna.social, anna.backup, anna.covers, config, gone, File(folder.root, "gone.json"))
        assertEquals(SyncResult.Off, sync.sync())
        assertFalse(anna.settings.current().signedIn)
        assertTrue(anna.settings.current().signedOutNotice)
    }

    @Test fun aPhoneWhoseClockIsFastSignsInOnce() = runBlocking {
        val anna = phone("Anna", clock = { System.currentTimeMillis() + 3 * 3_600_000L })
        anna.library.addBook(Book(title = "Emma"))
        anna.join()
        repeat(3) { assertTrue(anna.server.sync() is SyncResult.Done) }
        assertNull(server.calls["token"])
    }

    @Test fun aLookThatIsCalledOffLeavesNothingRunning() = runBlocking {
        val anna = phone("Anna")
        anna.library.addBook(Book(title = "Emma"))
        anna.join()
        anna.line.after("shelfmark_sync") { throw kotlinx.coroutines.CancellationException("the app was left") }
        runCatching { anna.server.sync() }
        assertFalse(anna.server.status.value.running)
        // An error stays until a look goes through. It does not go and come back with every try.
        server.offline = true
        assertTrue(anna.server.sync() is SyncResult.Failed)
        val seen = ArrayList<String?>()
        val watching = anna.scope.launch { anna.server.status.collect { seen += it.error } }
        repeat(3) { anna.server.sync() }
        watching.cancel()
        assertTrue("$seen", seen.all { it == "network" })
        server.offline = false
        assertTrue(anna.server.sync() is SyncResult.Done)
        assertNull(anna.server.status.value.error)
        assertTrue(anna.server.status.value.at > 0)
    }

    @Test fun aLoanThatIsPutAwayFreesItsBookWithoutASync() = runBlocking {
        val anna = phone("Anna")
        val ben = phone("Ben")
        val dune = anna.library.addBook(Book(title = "Dune"))
        befriend(anna, ben)
        anna.server.sync(); ben.server.sync()
        lend(anna, ben, "Dune")
        ben.server.sync(); anna.server.sync()
        assertEquals("Ben", anna.library.getBook(dune)!!.lentTo)
        assertNull(ben.server.loanAct(ben.loan().id, LoanAction.GIVE_BACK))
        anna.server.sync()
        // "I have it back" gets through, and nothing after it does.
        fun breaks() = anna.line.after("shelfmark_sync", times = 9) { throw IOException("no connection") }
        breaks()
        assertNull(anna.server.loanAct(anna.loan().id, LoanAction.TAKE_BACK))
        assertEquals("", anna.library.getBook(dune)!!.lentTo)
        assertNull(anna.server.loanAct(anna.loan().id, LoanAction.HIDE))
        assertTrue(anna.loans().isEmpty())
        assertEquals("" to "", anna.library.getBook(dune)!!.let { it.lentTo to it.loanId })
    }

    @Test fun whatTheReaderHasAnsweredIsNoLongerAskedOfThem() = runBlocking {
        val anna = phone("Anna")
        val ben = phone("Ben")
        anna.library.addBook(Book(title = "Dune"))
        befriend(anna, ben)
        anna.server.sync(); ben.server.sync()
        val tablet = secondDevice(anna, "Tablet")
        assertNull(ben.server.loanAsk(ben.onShelfOf(anna, "Dune"), ""))
        assertEquals(1, (anna.server.sync() as SyncResult.Done).news.size)
        tablet.server.sync()
        // Answered on the tablet: the phone takes its notification away.
        val loan = anna.loan().id
        assertNull(tablet.server.loanAct(loan, LoanAction.AGREE))
        val heard = anna.server.sync() as SyncResult.Done
        assertTrue(heard.news.isEmpty())
        assertEquals(listOf(loan), heard.answered)
        assertTrue(heard.tells)
        assertFalse((anna.server.sync() as SyncResult.Done).tells)
    }

    @Test fun aFriendWhoIsRemovedWhileALookIsOnItsWayStaysRemoved() = runBlocking {
        val anna = phone("Anna")
        val ben = phone("Ben")
        ben.library.addBook(Book(title = "Momo"))
        befriend(anna, ben)
        anna.server.sync()
        ben.library.addBook(Book(title = "Ronja"))
        ben.server.sync()
        // The look is answered while Ben is still a friend, and takes the answer in when he no longer is.
        val answered = CompletableDeferred<Unit>()
        val removed = CompletableDeferred<Unit>()
        var look: Deferred<SyncResult>? = null
        anna.line.after("shelfmark_sync") { answered.complete(Unit); removed.await() }
        anna.line.before = { url ->
            if (url.endsWith("shelfmark_remove_friend")) {
                look = anna.scope.async { anna.server.sync() }
                answered.await()
            }
        }
        assertNull(anna.server.removeFriend(ben.id))
        removed.complete(Unit)
        assertTrue((look!!.await() as SyncResult.Done).joined.isEmpty())
        assertNull(anna.social.getFriend(ben.id))
    }

    @Test fun picturesNoVersionShowsAnyMoreGoAfterAWhile() = runBlocking {
        var day = 20_000L
        val anna = phone("Anna", day = { day })
        for (name in listOf("old.jpg", "new.jpg")) anna.covers.file(name).writeBytes(byteArrayOf(1))
        val emma = anna.library.addBook(Book(title = "Emma", coverPath = "old.jpg"))
        anna.join()
        anna.library.modify(emma) { it.copy(coverPath = "new.jpg") }
        anna.server.dailyCheck()
        assertEquals(2, server.pictures.size)
        // Every day something is read, and the version with the old picture is one day too old to be kept.
        repeat(30) { n ->
            day++
            server.time += 86_400_000L
            anna.library.modify(emma) { it.copy(currentPage = n + 1) }
            assertTrue(anna.server.dailyCheck() is SyncResult.Done)
        }
        assertEquals(setOf("${anna.id}/new.jpg"), server.pictures.keys)
    }

    @Test fun aTextWithASignNoDatabaseKeepsIsSaved() = runBlocking {
        val anna = phone("Anna")
        val emma = anna.library.addBook(Book(title = "Emma", description = "Aus\u0000dem Katalog"))
        assertTrue(anna.join() is SyncResult.Done)
        assertEquals("Ausdem Katalog", secondDevice(anna, "Tablet").library.getBook(emma)!!.description)
        val saves = calls("vault_push")
        repeat(2) { anna.server.sync() }
        assertEquals(saves, calls("vault_push"))
    }

    /** Counts how often the library is looked at from here on. */
    private fun Phone.looks(): () -> Int {
        var looks = 0
        afterLook = { looks++ }
        return { looks }
    }

    @Test fun aLookThatFindsNothingNewDoesNotEvenReadTheLibrary() = runBlocking {
        val anna = phone("Anna")
        val ben = phone("Ben")
        val emma = anna.library.addBook(Book(title = "Emma"))
        ben.library.addBook(Book(title = "Momo"))
        anna.join(); ben.join()
        befriend(anna, ben)
        anna.server.sync(); ben.server.sync()
        val tablet = secondDevice(anna, "Tablet")
        anna.server.sync()
        val looks = anna.looks()
        repeat(3) { assertTrue(anna.server.sync() is SyncResult.Done) }
        assertEquals(0, looks())

        // Whatever belongs to the library is seen at once, wherever it is written: a star, a quote, an ornament, a list, a setting.
        suspend fun changes(what: String, change: suspend () -> Unit) {
            val before = looks()
            val revision = server.revisionOf(anna.email)
            change()
            assertTrue(what, anna.server.sync() is SyncResult.Done)
            assertTrue(what, looks() > before)
            assertEquals(what, revision + 1, server.revisionOf(anna.email))
            // And the next look is a quiet one again.
            val after = looks()
            anna.server.sync()
            assertEquals(what, after, looks())
        }
        changes("a star") { anna.library.modify(emma) { it.copy(rating = 5f) } }
        changes("a quote") { anna.library.saveQuote(Quote(bookId = emma, text = "It is a truth universally acknowledged.")) }
        changes("a session") { anna.db.sessions().insert(ReadingSession(bookId = emma, startPage = 0, endPage = 20)) }
        changes("a setting") { anna.settings.setTheme("midnight") }
        changes("a book that goes") { anna.db.books().delete(emma) }

        // Something that is written and is the same as before makes it look, and tells nobody.
        val dune = anna.library.addBook(Book(title = "Dune"))
        anna.server.sync()
        val saved = server.revisionOf(anna.email)
        val before = looks()
        anna.db.books().update(anna.library.getBook(dune)!!)
        anna.server.sync()
        assertEquals(before + 1, looks())
        assertEquals(saved, server.revisionOf(anna.email))
        anna.server.sync()
        assertEquals(before + 1, looks())

        // What another device of the account does arrives all the same, and so does a loan.
        tablet.server.sync()
        tablet.library.modify(dune) { it.copy(rating = 4f) }
        tablet.server.sync()
        anna.server.sync()
        assertEquals(4f, anna.library.getBook(dune)!!.rating)
        ben.server.sync()
        assertNull(ben.server.loanAsk(ben.onShelfOf(anna, "Dune"), ""))
        assertEquals(1, (anna.server.sync() as SyncResult.Done).news.size)
        assertNull(anna.server.loanAct(anna.loan().id, LoanAction.AGREE))
        assertNull(anna.server.loanAct(anna.loan().id, LoanAction.HAND))
        ben.server.sync()
        assertNull(ben.server.loanAct(ben.loan().id, LoanAction.RECEIVE))
        anna.server.sync()
        assertEquals("Ben", anna.library.getBook(dune)!!.lentTo)
    }

    @Test fun whatTheReaderChangesWhileALookIsOnItsWayIsFoundByTheNextOne() = runBlocking {
        val anna = phone("Anna")
        val emma = anna.library.addBook(Book(title = "Emma"))
        anna.join()
        // After the library went to the account, and before the look is through.
        anna.library.modify(emma) { it.copy(rating = 3f) }
        anna.line.after("shelfmark_publish") { anna.library.modify(emma) { it.copy(rating = 5f) } }
        anna.server.sync()
        assertEquals(2L, server.revisionOf(anna.email))
        anna.server.sync()
        assertEquals(3L, server.revisionOf(anna.email))
        // The same in a look that had nothing to do.
        anna.server.sync()
        anna.line.after("shelfmark_sync") { anna.library.modify(emma) { it.copy(rating = 1f) } }
        anna.server.sync()
        anna.server.sync()
        assertEquals(4L, server.revisionOf(anna.email))
        val tablet = secondDevice(anna, "Tablet")
        assertEquals(1f, tablet.library.allBooks().single().rating)
    }

    @Test fun whatAnotherDeviceChangedIsWrittenRowByRow() = runBlocking {
        val anna = phone("Anna")
        val emma = anna.library.addBook(Book(title = "Emma"))
        val dune = anna.library.addBook(Book(title = "Dune"))
        repeat(200) { anna.library.addBook(Book(title = "Band $it")) }
        anna.library.saveQuote(Quote(bookId = emma, text = "It is a truth universally acknowledged."))
        anna.library.saveQuote(Quote(bookId = dune, text = "Fear is the mind-killer."))
        anna.join()
        val tablet = secondDevice(anna, "Tablet")
        suspend fun writtenBy(change: suspend () -> Unit): Long {
            change()
            assertTrue(tablet.server.sync() is SyncResult.Done)
            val before = anna.db.changes().library()!!
            assertTrue(anna.server.sync() is SyncResult.Done)
            val written = anna.db.changes().library()!! - before
            assertEquals(tablet.backup.snapshot(at = 0), anna.backup.snapshot(at = 0))
            return written
        }
        assertEquals("one star", 1, writtenBy { tablet.library.modify(emma) { it.copy(rating = 5f) } })
        assertEquals("one quote", 1, writtenBy { tablet.library.saveQuote(Quote(bookId = dune, text = "I must not fear.")) })
        assertEquals("a book with its quotes", 3, writtenBy { tablet.db.books().delete(dune) })
        assertEquals("nothing", 0, writtenBy { })
    }

    private suspend fun Phone.photograph(count: Int) = repeat(count) { i ->
        covers.file("photo$i.jpg").writeBytes(byteArrayOf(1, 2, 3))
        library.addBook(Book(title = "Buch $i", coverPath = "photo$i.jpg"))
    }

    @Test fun aLibraryThatWasLostOnThePhoneComesBackFromTheAccount() = runBlocking {
        val (anna, ben) = phone("Anna") to phone("Ben")
        repeat(3) { anna.library.addBook(Book(title = "Buch $it")) }
        ben.library.addBook(Book(title = "Bens Buch"))
        befriend(anna, ben)
        assertTrue(anna.server.sync() is SyncResult.Done)
        // Compared with what was agreed on, the empty database would say that she has deleted every book.
        val after = withoutItsDatabase(anna)
        assertTrue(after.server.sync() is SyncResult.Done)
        assertEquals(listOf("Buch 0", "Buch 1", "Buch 2"), after.titles())
        assertEquals(listOf("Buch 0", "Buch 1", "Buch 2"), secondDevice(anna, "Tablet").titles())
        // Her friend and his shelf were in it as well.
        assertEquals(listOf("Bens Buch"), after.social.friendBooks(ben.id).first().map { it.title })
        // From here on all is as before: a book she deletes is gone.
        after.library.deleteBook(after.library.allBooks().first { it.title == "Buch 1" }.id)
        assertTrue(after.server.sync() is SyncResult.Done)
        assertEquals(listOf("Buch 0", "Buch 2"), secondDevice(anna, "Zweites Tablet").titles())

        // Somebody who adds a book before the first look is asked, as on a new phone.
        val again = withoutItsDatabase(after)
        again.library.addBook(Book(title = "Neu"))
        assertEquals(SyncResult.Choose(onAccount = 2, onDevice = 1), again.server.sync())
        assertTrue(again.server.choose(Keep.BOTH) is SyncResult.Done)
        assertEquals(listOf("Buch 0", "Buch 2", "Neu"), again.titles())
    }

    @Test fun aFirstSyncGoesOnWithThePhotosWhereTheLineBroke() = runBlocking {
        val anna = phone("Anna")
        anna.photograph(5)
        server.breaksAfter = 3
        assertTrue(anna.join() is SyncResult.Failed)
        server.breaksAfter = Int.MAX_VALUE
        assertTrue(anna.server.sync() is SyncResult.Done)
        // The other two, and not all of them from the first one again.
        assertEquals(5, server.calls["storage_upload"])
        assertEquals(5, server.pictures.size)
        // While the reader is asked which library counts they wait in the folder as well.
        val other = phone("Zweites")
        other.photograph(3)
        assertTrue(other.server.signIn(anna.email, anna.password) is SyncResult.Choose)
        other.library.addBook(Book(title = "Noch eins"))
        assertTrue(other.server.sync() is SyncResult.Choose)
        assertEquals(8, server.calls["storage_upload"])
    }

    @Test fun photosThatHaveNoPlaceAreNotSentWithEveryStar() = runBlocking {
        server.mostPictures = 2
        val anna = phone("Anna")
        anna.photograph(8)
        assertTrue(anna.join() is SyncResult.Done)
        // One was refused: the folder is full, and the others are not tried.
        assertEquals(2 + 1, server.calls["storage_upload"])
        anna.library.modify(anna.library.allBooks().first().id) { it.copy(rating = 5f) }
        assertTrue(anna.server.sync() is SyncResult.Done)
        assertEquals(2 + 1, server.calls["storage_upload"])
        // It is the folder of that account. Another one on the same phone has its own.
        anna.server.signOut()
        anna.library.allBooks().forEach { anna.library.modify(it.id) { book -> book.copy(coverUrl = "") } }
        assertTrue(anna.server.signUp("zweite@example.org", "geheim123") is SyncResult.Done)
        assertEquals(3 + 3, server.calls["storage_upload"])
    }

    @Test fun aPhotoThatIsTooHeavyKeepsNoOtherOneBack() = runBlocking {
        server.heaviest = 2
        val anna = phone("Anna")
        anna.photograph(2)
        anna.covers.file("leicht.jpg").writeBytes(byteArrayOf(1))
        anna.library.addBook(Book(title = "Leicht", coverPath = "leicht.jpg"))
        assertTrue(anna.join() is SyncResult.Done)
        assertEquals(listOf("${anna.id}/leicht.jpg"), server.pictures.keys.toList())
        assertEquals(3, server.calls["storage_upload"])
        anna.library.modify(anna.library.allBooks().first().id) { it.copy(rating = 5f) }
        assertTrue(anna.server.sync() is SyncResult.Done)
        assertEquals(3, server.calls["storage_upload"])
    }

    @Test fun friendsAreToldThatABookIsFreeAgainAlsoWhenAnotherDeviceHandedOutTheShelf() = runBlocking {
        val (anna, ben) = phone("Anna") to phone("Ben")
        anna.library.addBooks(listOf(Book(title = "Momo") to emptyList(), Book(title = "Emma") to emptyList()))
        befriend(anna, ben)
        val tablet = secondDevice(anna, "Tablet")
        suspend fun free() = ben.social.friendBooks(anna.id).first().first { it.title == "Momo" }.available
        assertNull(ben.server.loanAsk(ben.social.friendBooks(anna.id).first().first { it.title == "Momo" }, ""))
        anna.server.sync()
        val loan = anna.social.loans.first().single().id
        assertNull(anna.server.loanAct(loan, LoanAction.AGREE))
        // The tablet sees the yes, gives a star and hands out the shelf with it. Then Ben takes his question back.
        tablet.server.sync()
        tablet.library.modify(tablet.library.allBooks().first { it.title == "Emma" }.id) { it.copy(rating = 5f) }
        assertTrue(tablet.server.sync() is SyncResult.Done)
        ben.server.sync()
        assertFalse(free())
        assertNull(ben.server.loanAct(loan, LoanAction.WITHDRAW))
        // The phone hears of the star and of that at once. The tablet has told friends of the star, and not that the book is free.
        assertTrue(anna.server.sync() is SyncResult.Done)
        ben.server.sync()
        assertTrue(free())
        assertEquals(5f, ben.social.friendBooks(anna.id).first().first { it.title == "Emma" }.rating)
    }

    @Test fun aShelfOutOfAFileStaysWhenTheServerNamesThatFriendNoMore() = runBlocking {
        val (anna, ben) = phone("Anna") to phone("Ben")
        ben.library.addBook(Book(title = "Bens Buch"))
        befriend(anna, ben)
        anna.server.sync()
        anna.server.signOut()
        // Ben gives up his account and sends his shelf as a file.
        val file = ShareCodec.encode(ben.social.exportLibrary(includeStatus = true, includeRatings = true))
        val id = ben.id
        assertNull(ben.server.deleteAccount())
        assertTrue(anna.social.import(file) is ImportResult.LibraryImported)
        assertTrue(anna.server.signIn(anna.email, anna.password) is SyncResult.Done)
        anna.server.sync()
        assertEquals(listOf("Bens Buch"), anna.social.friendBooks(id).first().map { it.title })
    }

    @Test fun aPhotographedCoverIsSeenOnEveryDevice() = runBlocking {
        val phone = phone("Anna")
        phone.covers.file("mine.jpg").writeBytes(byteArrayOf(1, 2, 3, 4))
        val photographed = phone.library.addBook(Book(title = "Emma", coverPath = "mine.jpg", coverUrl = "https://catalogue.example/emma.jpg"))
        phone.library.addBook(Book(title = "Dune", coverUrl = "https://catalogue.example/dune.jpg"))
        // Stars given while the picture is on its way are not written over with the book as it was before.
        phone.line.after("/mine.jpg") { phone.library.modify(photographed) { it.copy(rating = 4f) } }
        phone.join()
        assertEquals(4f, phone.library.getBook(photographed)!!.rating)

        // The photo was uploaded below the account's own folder, and the book now carries its address.
        val address = config.coverAddress(phone.id + "/mine.jpg")
        assertEquals(address, phone.library.getBook(photographed)!!.coverUrl)
        assertEquals(listOf<Byte>(1, 2, 3, 4), server.pictures.getValue(phone.id + "/mine.jpg").toList())
        // A cover from a catalogue is left alone, and nothing is uploaded twice.
        assertEquals(1, server.pictures.size)
        phone.server.sync()
        assertEquals(1, server.pictures.size)

        // On the tablet the file does not exist. The book shows the picture from its address.
        val tablet = secondDevice(phone, "Tablet")
        val there = tablet.library.getBook(photographed)!!
        assertEquals(address, there.coverUrl)
        assertEquals(address, ch.schmidtbit.shelfmark.ui.coverModelOf(tablet.covers.dir, there))
        assertEquals(phone.covers.file("mine.jpg"), ch.schmidtbit.shelfmark.ui.coverModelOf(phone.covers.dir, phone.library.getBook(photographed)!!))
        tablet.server.sync()
        assertEquals(1, server.pictures.size)

        // A new photo replaces the address, and the old picture stays for the earlier version that shows it. Deleting the account removes them all.
        phone.covers.file("better.jpg").writeBytes(byteArrayOf(9))
        phone.library.modify(photographed) { it.copy(coverPath = "better.jpg") }
        phone.server.sync()
        assertEquals(config.coverAddress(phone.id + "/better.jpg"), phone.library.getBook(photographed)!!.coverUrl)
        assertEquals(setOf(phone.id + "/mine.jpg", phone.id + "/better.jpg"), server.pictures.keys)
        assertNull(phone.server.deleteAccount())
        assertTrue(server.pictures.isEmpty())
    }

    @Test fun aServerFromBeforeEarlierVersionsSaysSoAndNamesNobodyWhoJoined() = runBlocking {
        server.beforeHistory = true
        val anna = phone("Anna")
        val ben = phone("Ben")
        anna.library.addBook(Book(title = "Emma"))
        assertTrue(anna.join() is SyncResult.Done)
        assertTrue(ben.join() is SyncResult.Done)
        anna.library.addBook(Book(title = "Dune"))
        assertTrue(anna.server.sync() is SyncResult.Done)
        // No list of earlier versions, and no pretending there is one.
        assertEquals(History.Unavailable, anna.server.history())
        assertEquals("setup", anna.server.restoreVersion(1))
        assertEquals(listOf("Dune", "Emma"), anna.titles())
        assertEquals("This server does not keep earlier versions yet.", context.getString(R.string.history_unavailable))
        // Such a server does not say who came by whose code. Nobody is announced, and nothing breaks.
        ben.server.addFriend(anna.settings.current().friendCode).getOrThrow()
        val heard = anna.server.sync() as SyncResult.Done
        assertTrue(heard.joined.isEmpty())
        assertEquals("Ben", anna.social.friends.first().single().friend.name)

        // Signed out, there is nothing to ask the server for.
        anna.server.signOut()
        assertEquals(History.Failed("signed_out"), anna.server.history())
    }

    @Test fun aServerFromBeforeBlockingSaysSoAndNamesNobody() = runBlocking {
        server.beforeBlocking = true
        val anna = phone("Anna")
        val ben = phone("Ben")
        befriend(anna, ben)
        val code = anna.settings.current().friendCode
        assertEquals("setup", anna.server.block(ben.id, "Ben"))
        assertEquals("setup", anna.server.report(Report(ben.id, ReportReason.SPAM)))
        assertEquals("setup", anna.server.unblock(ben.id))
        // Nothing of it happened on this device either.
        assertEquals(listOf("Ben"), anna.social.friends.first().map { it.friend.name })
        assertTrue(anna.social.blocked.first().isEmpty())
        assertEquals(code, anna.settings.current().friendCode)
        assertEquals("The server is not ready for this version of the app yet.", context.getString(serverProblemRes("setup"), "setup"))
        // And the rest goes on working, without a word about any of this.
        assertNull((anna.server.sync() as SyncResult.Done).reports)
        // Once schema.sql was run there, it works.
        server.beforeBlocking = false
        assertNull(anna.server.block(ben.id, "Ben"))
    }

    @Test fun whoeverRunsTheServerIsToldWhenMoreReportsWait() = runBlocking {
        val anna = phone("Anna")
        val ben = phone("Ben")
        val owner = phone("Omar")
        ben.library.addBook(Book(title = "Dune"))
        befriend(anna, ben)
        assertNull(anna.server.report(Report(ben.id, ReportReason.SPAM)))
        // Already at the first look there is one waiting, and that is news: nobody else will say it.
        owner.join()
        server.runBy(owner.email)
        assertEquals(1, (owner.server.sync() as SyncResult.Done).reports)
        assertEquals(1, owner.settings.current().reports)
        // Said once. The same thing reported again is no new report.
        assertNull((owner.server.sync() as SyncResult.Done).reports)
        assertNull(anna.server.report(Report(ben.id, ReportReason.ABUSE, "Schon wieder.")))
        assertNull((owner.server.sync() as SyncResult.Done).reports)
        assertEquals(FakeServer.Reported(anna.id, ben.id, "person", "", "abuse", "Schon wieder."), server.reports.single())
        // Another one, and one more: it says how many there are by now.
        assertNull(anna.server.report(Report(ben.id, ReportReason.HATE, bookId = 7)))
        assertNull(ben.server.report(Report(anna.id, ReportReason.OTHER)))
        assertEquals(3, (owner.server.sync() as SyncResult.Done).reports)
        // Dealt with some of them: what was said is no longer so, and that is worth a word to the notification.
        server.reports.removeAll { it.from == anna.id }
        val after = owner.server.sync() as SyncResult.Done
        assertEquals(0, after.reports)
        assertTrue(after.tells)
        assertEquals(1, owner.settings.current().reports)
        assertNull((owner.server.sync() as SyncResult.Done).reports)
        server.reports.clear()
        owner.server.sync()
        assertEquals(0, owner.settings.current().reports)
        // The next one is news again.
        assertNull(anna.server.report(Report(ben.id, ReportReason.SPAM)))
        assertEquals(1, (owner.server.sync() as SyncResult.Done).reports)
        // Nobody else ever hears of it, and signed out it is forgotten.
        for (other in listOf(anna, ben)) {
            assertNull((other.server.sync() as SyncResult.Done).reports)
            assertEquals(0, other.settings.current().reports)
        }
        owner.server.signOut()
        assertEquals(0, owner.settings.current().reports)
    }

    @Test fun aBlockWhoseAnswerGotLostIsDoneAtTheNextTry() = runBlocking {
        val anna = phone("Anna")
        val ben = phone("Ben")
        befriend(anna, ben)
        val code = anna.settings.current().friendCode
        // The server did it, and the phone never heard of that.
        anna.line.after("shelfmark_block") { throw IOException("the train went into a tunnel") }
        assertEquals("network", anna.server.block(ben.id, "Ben"))
        assertEquals(1, anna.social.friends.first().size)
        assertNull(anna.server.block(ben.id, "Ben"))
        assertTrue(anna.social.friends.first().isEmpty())
        assertNotEquals(code, anna.settings.current().friendCode)
        // An answer that was on its way while Cleo was blocked still brings her. The next one knows better.
        val cleo = phone("Cleo")
        befriend(anna, cleo)
        anna.line.after("shelfmark_sync") {
            ServerApi(config, poster, anna.settings.current().accessToken).block(cleo.id)
            anna.db.social().deleteFriend(cleo.id)
        }
        anna.server.sync()
        assertEquals(listOf("Cleo"), anna.social.friends.first().map { it.friend.name })
        anna.server.sync()
        assertTrue(anna.social.friends.first().isEmpty())
        assertEquals(setOf("Ben", "Cleo"), anna.social.blocked.first().map { it.name }.toSet())
    }

    @Test fun whatIsDoneToSeveralBooksIsSavedOnce() = runBlocking {
        val anna = phone("Anna")
        val ids = (1..12).map { anna.library.addBook(Book(title = "Band $it")) }.toSet()
        val list = anna.library.createShelf("Reihe")
        anna.join()
        assertEquals(1L, server.revisionOf(anna.email))
        // Twelve books, one version of the library, one step in its history, and so for each of the four.
        val moved = anna.library.moveBooks(ids, ReadingStatus.READ)
        anna.server.sync()
        assertEquals(2L, server.revisionOf(anna.email))
        anna.library.ownBooks(ids, Ownership.BORROWED)
        anna.server.sync()
        anna.library.favourBooks(ids, true)
        anna.server.sync()
        anna.library.listBooks(ids, mapOf(list to true))
        anna.server.sync()
        assertEquals(5L, server.revisionOf(anna.email))
        moved.undo!!()
        anna.server.sync()
        assertEquals(6L, server.revisionOf(anna.email))
        val tablet = secondDevice(anna, "Tablet")
        assertTrue(tablet.library.allBooks().all { it.status == ReadingStatus.NONE && it.finishedOn == null && it.readCount == 0 && it.ownership == Ownership.BORROWED && it.favorite })
        assertEquals(12, tablet.library.links.first().size)
        // What stands as wanted already is not saved again.
        anna.library.favourBooks(ids, true)
        anna.server.sync()
        assertEquals(6L, server.revisionOf(anna.email))
        anna.library.deleteBooks(ids)
        anna.server.sync()
        assertEquals(7L, server.revisionOf(anna.email))
        tablet.server.sync()
        assertTrue(tablet.titles().isEmpty())
    }

    @Test fun theListOfEarlierVersionsStaysShortHoweverOftenIsSaved() = runBlocking {
        val anna = phone("Anna", clock = { server.time })
        val book = anna.library.addBook(Book(title = "Emma"))
        anna.join()
        fun versions() = runBlocking { (anna.server.history() as History.Versions).versions }
        // Twenty saves, half an hour apart. Not every one is kept: a version is put aside once an hour at most.
        repeat(20) { n ->
            server.time += 30 * 60_000L
            anna.library.modify(book) { it.copy(currentPage = n + 1) }
            assertTrue(anna.server.sync() is SyncResult.Done)
        }
        assertTrue(versions().size in 5..10)
        // And over many days: the newest few and one for each of the last days, ten at the very most, the newest first.
        repeat(40) { n ->
            server.time += 13 * 3_600_000L
            anna.library.modify(book) { it.copy(currentPage = 100 + n) }
            assertTrue(anna.server.sync() is SyncResult.Done)
            assertTrue(versions().size in 5..10)
        }
        assertEquals(versions().sortedByDescending { it.revision }, versions())
        assertEquals(versions().sortedByDescending { it.at }, versions())
        // Every one of them holds the one book, and can be brought back.
        assertTrue(versions().all { it.books == 1 })
        assertNull(anna.server.restoreVersion(versions().last().revision))
    }

    @Test fun aPictureThatWillNotGoKeepsNothingFromBeingDeleted() = runBlocking {
        val anna = phone("Anna")
        anna.covers.file("emma.jpg").writeBytes(byteArrayOf(1))
        val emma = anna.library.addBook(Book(title = "Emma", coverPath = "emma.jpg"))
        anna.library.addBook(Book(title = "Dune"))
        anna.join()
        val picture = anna.id + "/emma.jpg"
        assertTrue(picture in server.pictures)

        // The storage is down. The book is deleted all the same, on the account too, and so is a picture no version shows.
        server.storageStuck = true
        anna.covers.file("other.jpg").writeBytes(byteArrayOf(2))
        anna.library.modify(emma) { it.copy(coverPath = "other.jpg") }
        assertTrue(anna.server.sync() is SyncResult.Done)
        anna.library.deleteBook(emma)
        assertTrue(anna.server.sync() is SyncResult.Done)
        assertEquals(1, server.calls["storage_delete"])
        assertTrue(picture in server.pictures)
        assertEquals(listOf("Dune"), secondDevice(anna, "Tablet").titles())
        // And so is the account.
        assertNull(anna.server.deleteAccount())
        assertFalse(server.hasAccount(anna.email))
        assertFalse(anna.settings.current().signedIn)
    }

    @Test fun aFolderWithManyPicturesIsEmptiedPageByPage() = runBlocking {
        val anna = phone("Anna")
        anna.join()
        repeat(250) { server.pictures["${anna.id}/alt-$it.jpg"] = byteArrayOf(1) }
        server.pictures["somebody-else/theirs.jpg"] = byteArrayOf(2)
        // What the folder holds is the caller's to see, and nobody else's.
        val api = ServerApi(config, poster, anna.settings.current().accessToken)
        assertEquals(250, api.listCovers(anna.id).size)
        assertTrue(api.listCovers("somebody-else").isEmpty())
        val asked = server.calls["storage_list"] ?: 0
        assertNull(anna.server.deleteAccount())
        assertEquals(setOf("somebody-else/theirs.jpg"), server.pictures.keys)
        // Two full pages and the rest.
        assertEquals(3, (server.calls["storage_list"] ?: 0) - asked)
    }

    @Test fun signingOutOnOneDeviceLeavesTheOthersSignedIn() = runBlocking {
        val phone = phone("Anna", clock = { server.time })
        phone.library.addBook(Book(title = "Emma"))
        phone.join()
        val tablet = phone("Tablet", clock = { server.time })
        assertTrue(tablet.server.signIn(phone.email, phone.password) is SyncResult.Done)

        // The phone signs out. The tablet's sign-in is another one, and it goes on being renewed.
        phone.server.signOut()
        assertFalse(phone.settings.current().signedIn)
        // Who signs out themselves does not have to be told.
        assertFalse(phone.settings.current().signedOutNotice)
        server.time += 2 * 3600_000L
        assertTrue(tablet.server.sync() is SyncResult.Done)
        assertTrue(tablet.settings.current().signedIn)
        assertFalse(tablet.settings.current().signedOutNotice)

        // A sign-in that ends by itself (a new password, say) is another matter: the shelf says so.
        server.time += 2 * 3600_000L
        server.revokeAll()
        assertEquals(SyncResult.Off, tablet.server.sync())
        assertFalse(tablet.settings.current().signedIn)
        assertTrue(tablet.settings.current().signedOutNotice)
        // It stays through further tries, and what is changed meanwhile stays on the device.
        tablet.library.addBook(Book(title = "Dune"))
        assertEquals(SyncResult.Off, tablet.server.sync())
        assertTrue(tablet.settings.current().signedOutNotice)
        assertEquals(listOf("Dune", "Emma"), tablet.titles())
        // Signing in again takes it away, and brings the change to the account.
        assertTrue(tablet.server.signIn(phone.email, phone.password) is SyncResult.Done)
        assertFalse(tablet.settings.current().signedOutNotice)
        assertTrue(phone.server.signIn(phone.email, phone.password) is SyncResult.Done)
        assertEquals(listOf("Dune", "Emma"), phone.titles())

        // Or the reader puts it away.
        server.time += 2 * 3600_000L
        server.revokeAll()
        assertEquals(SyncResult.Off, tablet.server.sync())
        assertTrue(tablet.settings.current().signedOutNotice)
        tablet.settings.setSignedOutNotice(false)
        assertFalse(tablet.settings.current().signedOutNotice)
        assertEquals(
            "You were signed out on this device. Your changes stay here until you sign in again.",
            context.getString(R.string.signed_out_notice),
        )
    }

    @Test fun whatNobodyForesawEndsASyncAndNotTheApp() = runBlocking {
        val anna = phone("Anna")
        val ben = phone("Ben")
        anna.library.addBook(Book(title = "Emma"))
        ben.library.addBook(Book(title = "Momo"))
        befriend(anna, ben)

        // Something breaks in the middle of a sync that is neither the network nor a no from the server.
        anna.library.addBook(Book(title = "Dune"))
        anna.line.after("shelfmark_vault_push") { throw IllegalStateException("a mistake nobody has found yet") }
        assertEquals(SyncResult.Failed(ServerSync.UNEXPECTED), anna.server.sync())
        assertEquals(ServerSync.UNEXPECTED, anna.server.status.value.error)
        assertFalse(anna.server.status.value.running)
        assertEquals(
            "Something unexpected went wrong while syncing. Nothing on this device was lost, and the next sync tries again.",
            context.getString(serverProblemRes(ServerSync.UNEXPECTED), ""),
        )
        // Nothing is lost by it, and the next sync goes through.
        assertEquals(listOf("Dune", "Emma"), anna.titles())
        assertTrue(anna.server.sync() is SyncResult.Done)
        assertNull(anna.server.status.value.error)

        // The same for everything else that talks to the server: it says no, it does not throw.
        fun broken(function: String) = anna.line.after(function) { throw IllegalStateException("broken") }
        broken("shelfmark_sync")
        assertEquals(SyncResult.Failed(ServerSync.UNEXPECTED), anna.server.dailyCheck())
        broken("shelfmark_loan_ask")
        assertEquals(ServerSync.UNEXPECTED, anna.server.loanAsk(anna.onShelfOf(ben, "Momo"), ""))
        broken("shelfmark_add_friend")
        assertEquals(ServerSync.UNEXPECTED, (anna.server.addFriend("ABCDE-FGHJK").exceptionOrNull() as ServerException).reason)
        broken("shelfmark_new_code")
        assertEquals(ServerSync.UNEXPECTED, anna.server.newCode())
        broken("shelfmark_remove_friend")
        assertNotNull(anna.server.removeFriend(ben.id))
        broken("token?grant_type=password")
        assertEquals(SyncResult.Failed(ServerSync.UNEXPECTED), anna.server.signIn(anna.email, anna.password))
        broken("shelfmark_delete_account")
        assertNotNull(anna.server.deleteAccount())
        assertTrue(anna.settings.current().signedIn)
    }

    @Test fun aNumberThatIsNoneStopsNeitherSyncNorBackup() = runBlocking {
        val anna = phone("Anna")
        // Typed as "1e39" into the field for the place in a series, before that field knew better.
        val odd = anna.library.addBook(Book(title = "Dune", series = "Dune", seriesPosition = Float.POSITIVE_INFINITY))
        anna.library.savePurchase(Purchase(bookId = odd, day = 20_000, price = Double.POSITIVE_INFINITY))
        assertTrue(anna.join() is SyncResult.Done)
        assertTrue(anna.server.sync() is SyncResult.Done)
        // On the account, and from there on every other device, it is "not set".
        val tablet = secondDevice(anna, "Tablet")
        assertEquals(0f, tablet.library.getBook(odd)!!.seriesPosition)
        assertEquals(0.0, tablet.library.purchases.first().single().price, 0.0)
        // A backup can be written, and what friends get as well.
        assertTrue(anna.backup.exportTo { java.io.ByteArrayOutputStream() })
        ShareCodec.encode(anna.social.exportLibrary(includeStatus = true, includeRatings = true))

        // A library on the account that carries such a number (written by something else) is read, not refused.
        val api = ServerApi(config, poster, anna.settings.current().accessToken)
        val strange = """{"exportedAt":1,"books":[{"id":1,"title":"Momo","seriesPosition":1e39,"rating":1e999}],"shelves":[],"links":[],"quotes":[],"prefs":{"minutesPerPage":1e99}}"""
        api.vaultPush(Json.parseToJsonElement(strange), api.vaultPull(0).revision)
        assertTrue(anna.server.sync() is SyncResult.Done)
        val momo = anna.library.allBooks().single { it.title == "Momo" }
        assertEquals(0f, momo.seriesPosition)
        assertEquals(0f, momo.rating)
        assertTrue(anna.settings.current().minutesPerPage in 0.3f..10f)
    }

    @Test fun theShelfLooksTheSameEverywhere() = runBlocking {
        val phone = phone("Anna")
        phone.library.addBook(Book(title = "Emma"))
        phone.library.addOrnament("NONE", ch.schmidtbit.shelfmark.data.model.OrnamentKind.CAT, 1)
        phone.settings.setViewMode(ch.schmidtbit.shelfmark.data.repo.ViewMode.SPINES)
        phone.settings.setSort(ch.schmidtbit.shelfmark.data.repo.SortOrder.TITLE)
        phone.settings.setMotion(false)
        phone.settings.setTheme("midnight")
        phone.join()
        val tablet = secondDevice(phone, "Tablet")
        val there = tablet.settings.current()
        assertEquals(ch.schmidtbit.shelfmark.data.repo.ViewMode.SPINES, there.viewMode)
        assertEquals(ch.schmidtbit.shelfmark.data.repo.SortOrder.TITLE, there.sort)
        assertFalse(there.motion)
        assertEquals("midnight", there.theme)
        assertEquals(ch.schmidtbit.shelfmark.data.model.OrnamentKind.CAT, tablet.library.ornaments.first().single().kind)
        // Changing the view on the tablet changes it on the phone.
        tablet.settings.setViewMode(ch.schmidtbit.shelfmark.data.repo.ViewMode.LIST)
        tablet.server.sync()
        phone.server.sync()
        assertEquals(ch.schmidtbit.shelfmark.data.repo.ViewMode.LIST, phone.settings.current().viewMode)
    }

    @Test fun aSignInIsRenewedQuietly() = runBlocking {
        val anna = phone("Anna", clock = { server.time })
        anna.library.addBook(Book(title = "Emma"))
        anna.join()
        val first = anna.settings.current().accessToken
        // An hour later the token has run out. Nobody notices.
        server.time += 2 * 3600_000L
        assertTrue(anna.server.sync() is SyncResult.Done)
        assertNotEquals(first, anna.settings.current().accessToken)
        assertEquals(1, server.calls["token"]?.minus(0)?.coerceAtMost(1))

        // A sign-in that was ended elsewhere (a new password, say) signs this phone out. The books stay.
        server.time += 2 * 3600_000L
        server.revokeAll()
        assertEquals(SyncResult.Off, anna.server.sync())
        assertFalse(anna.settings.current().signedIn)
        assertEquals(listOf("Emma"), anna.titles())
        assertTrue(anna.server.signIn(anna.email, anna.password) is SyncResult.Done)
    }

    @Test fun aLookThatIsCalledOffWhileTheSignInIsRenewedDoesNotSignOut() = runBlocking {
        val anna = phone("Anna", clock = { server.time })
        anna.library.addBook(Book(title = "Emma"))
        anna.join()
        // The token has run out, so the next look renews the sign-in first. The server trades the
        // old one for a new one once. Right after its answer the look is called off, as it is
        // when the reader leaves the app at that moment.
        server.time += 2 * 3600_000L
        val look = launch(Dispatchers.Default, start = CoroutineStart.LAZY) { anna.server.sync() }
        anna.line.after("token?grant_type=refresh_token") { look.cancel() }
        look.start()
        look.join()
        assertTrue(look.isCancelled)
        // The new sign-in was written down all the same: the next look goes through, and nobody was signed out.
        assertTrue(anna.server.sync() is SyncResult.Done)
        assertTrue(anna.settings.current().signedIn)
        assertFalse(anna.settings.current().signedOutNotice)
    }

    @Test fun aNewAccountMayHaveToConfirmItsAddress() = runBlocking {
        server.confirmEmail = true
        val anna = phone("Anna")
        anna.library.addBook(Book(title = "Emma"))
        assertNull(anna.server.signUp(anna.email, anna.password))
        assertFalse(anna.settings.current().signedIn)
        assertEquals(SyncResult.Failed("email_not_confirmed"), anna.server.signIn(anna.email, anna.password))
        server.confirm(anna.email)
        assertTrue(anna.server.signIn(anna.email, anna.password) is SyncResult.Done)
        assertEquals(1L, server.revisionOf(anna.email))
    }

    @Test fun withoutReceptionNothingIsLostAndNothingIsPretended() = runBlocking {
        val anna = phone("Anna")
        val ben = phone("Ben")
        anna.library.addBook(Book(title = "Emma", lendable = true))
        befriend(anna, ben)
        val emma = ben.onShelfOf(anna, "Emma")

        server.offline = true
        // A question cannot be put without the server: it says so, and nothing is kept to be sent behind the reader's back.
        assertEquals(ServerSync.NETWORK, ben.server.loanAsk(emma, ""))
        assertTrue(ben.loans().isEmpty())
        assertEquals(SyncResult.Failed(ServerSync.NETWORK), ben.server.sync())
        assertEquals(ServerSync.NETWORK, ben.server.status.value.error)
        // Without reception a friend on the server cannot be removed either, and stays.
        assertNotNull(ben.server.removeFriend(anna.id))
        assertEquals(1, ben.social.friends.first().size)
        assertEquals("network", (ben.server.addFriend("ABCDE-FGHJK").exceptionOrNull() as ServerException).reason)
        assertNotNull(ben.server.deleteAccount())
        assertTrue(ben.settings.current().signedIn)
        assertEquals(SyncResult.Failed(ServerSync.NETWORK), phone("Offline").let { it.server.signIn(anna.email, anna.password) })
        // What was changed in the library without reception waits.
        ben.library.addBook(Book(title = "Im Funkloch"))

        server.offline = false
        assertTrue(ben.server.sync() is SyncResult.Done)
        assertNull(ben.server.status.value.error)
        assertTrue(server.loanStatesOf(anna.email).isEmpty())
        assertNull(ben.server.loanAsk(emma, ""))
        assertEquals(listOf("asked"), server.loanStatesOf(anna.email))
        // A step that was not taken for want of reception leaves the loan where it was.
        val id = ben.loan().id
        server.offline = true
        assertEquals(ServerSync.NETWORK, ben.server.loanAct(id, LoanAction.WITHDRAW))
        assertEquals(LoanState.ASKED, ben.loan().state)
        server.offline = false
        val tablet = secondDevice(ben, "Tablet")
        assertEquals(listOf("Im Funkloch"), tablet.titles())
        // The loan is on the server, so his tablet knows it without anything having been passed on.
        assertEquals(LoanState.ASKED, tablet.loan().state)
    }

    @Test fun theDailyCheckRunsOnceADay() = runBlocking {
        var day = 20_000L
        val anna = phone("Anna", day = { day })
        // The check does not wait for anybody to sign in, and tells the server nothing about them.
        assertEquals(SyncResult.Off, anna.server.dailyCheck())
        assertEquals(1, server.calls["shelfmark_ping"])
        assertFalse(server.hasAccount(anna.email))
        anna.server.dailyCheck()
        assertEquals(1, server.calls["shelfmark_ping"])
        day++
        // A day without reception is made up for as soon as there is some.
        server.offline = true
        anna.server.dailyCheck()
        server.offline = false
        assertEquals(1, server.calls["shelfmark_ping"])
        anna.server.dailyCheck()
        assertEquals(2, server.calls["shelfmark_ping"])
        // Once signed in, the check also brings everything up to date.
        anna.join()
        day++
        assertTrue(anna.server.dailyCheck() is SyncResult.Done)
        assertEquals(3, server.calls["shelfmark_ping"])
    }

    @Test fun nobodyCanSpeakInAnotherName() = runBlocking {
        val anna = phone("Anna")
        val ben = phone("Ben")
        val mallory = phone("Mallory")
        anna.library.addBook(Book(title = "Emma", lendable = true))
        befriend(anna, ben)
        befriend(ben, mallory)

        // Mallory uploads a "library" that claims to be Anna's.
        val asMallory = ServerApi(config, server, mallory.settings.current().accessToken)
        val forged = anna.social.exportLibrary(includeStatus = true, includeRatings = true).let { it.copy(library = it.library!!.copy(books = emptyList())) }
        asMallory.publish(ShareCodec.encodeElement(forged))
        assertTrue(ben.server.sync() is SyncResult.Done)
        // Anna's shelf at Ben's is untouched, and Mallory has not become Anna.
        assertEquals(1, ben.social.friends.first().first { it.friend.id == anna.id }.bookCount)
        assertEquals(0, ben.social.friends.first().first { it.friend.id == mallory.id }.bookCount)

        // A loan between Anna and Ben is theirs. Mallory cannot answer it, in whoever's name.
        assertNull(ben.server.loanAsk(ben.onShelfOf(anna, "Emma"), ""))
        val id = ben.loan().id
        assertEquals("unknown_loan", (runCatching { asMallory.loanAct(id, LoanAction.AGREE) }.exceptionOrNull() as ServerException).reason)
        // And the one who asked cannot say yes for the one who was asked.
        assertEquals("not_allowed", ben.server.loanAct(id, LoanAction.AGREE))
        assertEquals(listOf("asked"), server.loanStatesOf(anna.email))
    }

    @Test fun aServerFromBeforeTheLoansSaysSoInsteadOfBreaking() = runBlocking {
        server.beforeLoans = true
        val anna = phone("Anna")
        val ben = phone("Ben")
        anna.library.addBook(Book(title = "Emma"))
        befriend(anna, ben)
        // Everything that the old server can do still works.
        assertTrue(ben.server.sync() is SyncResult.Done)
        assertTrue(ben.loans().isEmpty())
        // What it cannot do is said as what it is: the server is not ready for this version.
        assertEquals("setup", ben.server.loanAsk(ben.onShelfOf(anna, "Emma"), ""))
        assertEquals("The server is not ready for this version of the app yet.", context.getString(loanProblemRes("setup"), "setup"))
        assertNull(ben.server.status.value.error)
        // Once schema.sql was run there, asking works.
        server.beforeLoans = false
        assertNull(ben.server.loanAsk(ben.onShelfOf(anna, "Emma"), ""))
    }

    @Test fun everyRefusalOfALoanHasWordsOfItsOwn() = runBlocking {
        val reasons = listOf("taken", "not_allowed", "unknown_loan", "invalid", "outdated", "not_friends", "full")
        // What the server says arrives as the reason, whatever the function.
        for (reason in reasons) {
            val refusing = HttpPoster { _, _, _ -> HttpAnswer(400, """{"code":"P0001","message":"shelfmark:$reason"}""") }
            val refused = runCatching { ServerApi(config, refusing, "token").loanAct("loan", LoanAction.AGREE) }.exceptionOrNull() as ServerException
            assertEquals(reason, refused.reason)
        }
        fun words(reason: String) = context.getString(loanProblemRes(reason), reason)
        assertEquals("This book is reserved for somebody else or on loan.", words("taken"))
        assertEquals("That is no longer possible, the loan has moved on. Here is where it stands now.", words("not_allowed"))
        assertEquals("This loan no longer exists.", words("unknown_loan"))
        assertEquals("This version of Shelfmark is too old for its server. Please update the app.", words("outdated"))
        assertEquals("The server is not ready for this version of the app yet.", words("setup"))
        assertEquals("No connection to the server.", words("network"))
        // Blocking and reporting have words of their own too.
        assertEquals("You have blocked this person. Take that back first, further down on this page.", words("blocked"))
        assertEquals("You have nothing to do with this person any more. They cannot reach you.", words("unknown_person"))
        // What has no words of its own is at least named.
        assertEquals("The server reported a problem (invalid).", words("invalid"))
        // An answer that is no loan is not taken for one.
        val odd = HttpPoster { _, _, _ -> HttpAnswer(200, """{"id":"x","role":"lender","state":"something_new","bookId":1}""") }
        assertEquals("bad_answer", (runCatching { ServerApi(config, odd, "token").loanAct("x", LoanAction.HIDE) }.exceptionOrNull() as ServerException).reason)
    }

    @Test fun keysOfBothKindsAreSentTheWayTheServerWantsThem() = runBlocking {
        val modern = ServerConfig.of("https://abc.supabase.co/", " sb_publishable_xyz ")!!
        assertEquals("https://abc.supabase.co/rest/v1/rpc/shelfmark_ping", modern.rpc("shelfmark_ping"))
        assertEquals("https://abc.supabase.co/auth/v1/signup", modern.auth("signup"))
        assertEquals("sb_publishable_xyz", modern.headers()["apikey"])
        assertNull(modern.headers()["Authorization"])
        // Somebody who is signed in is named by their token, whatever kind the project key is.
        assertEquals("Bearer my-token", modern.headers("my-token")["Authorization"])
        // The older kind of key is a token itself and stands in while nobody is signed in.
        val legacy = ServerConfig.of("https://abc.supabase.co", "eyJhbGciOi.payload.signature")!!
        assertEquals("Bearer eyJhbGciOi.payload.signature", legacy.headers()["Authorization"])
        assertEquals("Bearer my-token", legacy.headers("my-token")["Authorization"])
        assertNull(ServerConfig.of("", "key"))
        assertNull(ServerConfig.of("https://abc.supabase.co", ""))
        assertNull(ServerConfig.of("abc.supabase.co", "key"))

        // A project without the Shelfmark functions, a wrong key and a broken answer are told apart.
        val missing = runCatching { ServerApi(modern, HttpPoster { _, _, _ -> HttpAnswer(404, """{"code":"PGRST202","message":"Could not find the function"}""") }).ping() }
        assertEquals("setup", (missing.exceptionOrNull() as ServerException).reason)
        val denied = runCatching { ServerApi(modern, HttpPoster { _, _, _ -> HttpAnswer(401, """{"message":"Invalid API key"}""") }).ping() }
        assertEquals("key", (denied.exceptionOrNull() as ServerException).reason)
        val broken = runCatching { ServerApi(modern, HttpPoster { _, _, _ -> HttpAnswer(500, "<html>oops</html>") }).ping() }
        assertEquals("http_500", (broken.exceptionOrNull() as ServerException).reason)
        // Too many attempts is something the user can be told.
        val limited = runCatching { AuthApi(modern, HttpPoster { _, _, _ -> HttpAnswer(429, """{"code":429,"error_code":"over_request_rate_limit","msg":"slow down"}""") }).signIn("a@b.c", "x") }
        assertEquals("over_request_rate_limit", (limited.exceptionOrNull() as ch.schmidtbit.shelfmark.data.server.AuthException).reason)
    }

    @Test fun withoutAServerThereIsNoAccountToHave() = runBlocking {
        val lonely = Phone(context, folder, "Lonely", server, config = null)
        try {
            assertFalse(lonely.server.available)
            assertEquals(SyncResult.Failed(ServerSync.NO_SERVER), lonely.server.signIn("a@b.c", "geheim1"))
            assertEquals(SyncResult.Off, lonely.server.dailyCheck())
            assertTrue(server.calls.isEmpty())
        } finally {
            lonely.close()
        }
    }

    @Test fun theLinkInTheMailForANewPasswordLeadsToThePageForIt() = runBlocking {
        val api = AuthApi(config, server)
        api.recover("anna@example.org", "https://shelfmark.example/reset")
        assertEquals("https://shelfmark.example/reset", server.returnTo)
        // A build that knows no website leaves it to the server where the link goes.
        api.recover("anna@example.org")
        assertNull(server.returnTo)
        // One mail a minute to the same address is another matter than no more mails for an hour, and the server has one code for the two.
        suspend fun refused(words: String) = runCatching {
            AuthApi(config, { _, _, _ -> HttpAnswer(429, """{"code":429,"error_code":"over_email_send_rate_limit","msg":"$words"}""") }).recover("anna@example.org")
        }.exceptionOrNull()?.let { (it as AuthException).reason }
        assertEquals("mail_wait:42", refused("For security purposes, you can only request this after 42 seconds."))
        assertEquals("over_email_send_rate_limit", refused("email rate limit exceeded"))
    }
}

/**
 * The same stories against the real SQL of supabase/schema.sql and a real sign-in, over
 * HTTP. Runs only when a server is named:
 * SHELFMARK_SERVER_URL=http://127.0.0.1:54330 SHELFMARK_SERVER_KEY=... (see supabase/dev_server.py).
 * Not for a server where new accounts have to confirm their address: these accounts are made up.
 */
/** The same stories with a server whose schema.sql is from before it took and gave only what changed. */
@RunWith(RobolectricTestRunner::class)
class OlderServerTest : ServerStory() {
    private val server = FakeServer().apply { beforePatches = true }
    override val poster: HttpPoster get() = server
    override val newest get() = false
    override val config = ServerConfig("https://example.supabase.co", "sb_publishable_test")
}

@RunWith(RobolectricTestRunner::class)
class LiveServerTest : ServerStory() {
    private val url = System.getenv("SHELFMARK_SERVER_URL").orEmpty()
    override val poster: HttpPoster = OkHttpPoster(OkHttpClient())
    override val config = ServerConfig(url, System.getenv("SHELFMARK_SERVER_KEY").orEmpty())

    @org.junit.Before fun onlyWithAServer() = assumeTrue("set SHELFMARK_SERVER_URL to run", url.isNotBlank())

    @Test fun theServerAnswersTheDailyCheck() = runBlocking {
        ServerApi(config, poster).ping()
    }
}
