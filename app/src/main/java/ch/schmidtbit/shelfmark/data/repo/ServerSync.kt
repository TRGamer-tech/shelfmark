package ch.schmidtbit.shelfmark.data.repo

import androidx.room.withTransaction
import ch.schmidtbit.shelfmark.BuildConfig
import ch.schmidtbit.shelfmark.data.db.AppDatabase
import ch.schmidtbit.shelfmark.data.db.Change
import ch.schmidtbit.shelfmark.data.model.Blocked
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.Friend
import ch.schmidtbit.shelfmark.data.model.FriendBook
import ch.schmidtbit.shelfmark.data.model.Loan
import ch.schmidtbit.shelfmark.data.model.LoanAction
import ch.schmidtbit.shelfmark.data.model.LoanNews
import ch.schmidtbit.shelfmark.data.model.LoanRules
import ch.schmidtbit.shelfmark.data.model.Report
import ch.schmidtbit.shelfmark.data.model.finishedElsewhere
import ch.schmidtbit.shelfmark.data.server.AuthApi
import ch.schmidtbit.shelfmark.data.server.AuthException
import ch.schmidtbit.shelfmark.data.server.HttpPoster
import ch.schmidtbit.shelfmark.data.server.RemoteFriend
import ch.schmidtbit.shelfmark.data.server.ServerApi
import ch.schmidtbit.shelfmark.data.server.ServerConfig
import ch.schmidtbit.shelfmark.data.server.ServerException
import ch.schmidtbit.shelfmark.data.server.Session
import ch.schmidtbit.shelfmark.data.server.SyncAnswer
import ch.schmidtbit.shelfmark.data.server.VaultAnswer
import ch.schmidtbit.shelfmark.data.server.VaultVersion
import ch.schmidtbit.shelfmark.data.share.BackupPayload
import ch.schmidtbit.shelfmark.data.share.DocumentPatch
import ch.schmidtbit.shelfmark.data.share.Envelope
import ch.schmidtbit.shelfmark.data.share.ShareCodec
import ch.schmidtbit.shelfmark.data.share.VaultPrefs
import ch.schmidtbit.shelfmark.util.Dates
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

sealed interface SyncResult {
    /** No server is built in, or nobody is signed in. */
    data object Off : SyncResult

    /**
     * [news] are the loans the other side changed since this device last looked. [due] are
     * the books that should be back by now and that this device has not yet reminded of.
     * [joined] are the friends who came by the reader's friend code since the last look:
     * they typed it in and were connected at once, without the reader being asked. [reports] is
     * for whoever runs the server: how many reports are waiting when there are more than before,
     * 0 when what was said about them before is no longer so, and null when there is nothing to say.
     * [answered] and [back] are the ids of loans of which something was said that is no longer so: the
     * reader has answered, here or elsewhere, and a book that was due has come back.
     */
    data class Done(
        val news: List<LoanNews> = emptyList(),
        val due: List<Loan> = emptyList(),
        val libraries: Int = 0,
        val joined: List<RemoteFriend> = emptyList(),
        val reports: Int? = null,
        val answered: List<String> = emptyList(),
        val back: List<String> = emptyList(),
    ) : SyncResult {
        /** Whether there is anything the reader should be told, or no longer be told. */
        val tells: Boolean get() = news.isNotEmpty() || due.isNotEmpty() || joined.isNotEmpty() || reports != null || answered.isNotEmpty() || back.isNotEmpty()

        operator fun plus(other: Done) = Done(news + other.news, due + other.due, libraries + other.libraries, joined + other.joined, other.reports ?: reports, answered + other.answered, back + other.back)
    }

    /** [reason] is "network" or one of the reasons of [ServerException] and [AuthException]. */
    data class Failed(val reason: String) : SyncResult

    /**
     * The first time an account meets this device, and both already hold books. They were
     * never the same library, so there is nothing to merge by: the user says which one counts.
     */
    data class Choose(val onAccount: Int, val onDevice: Int) : SyncResult
}

/** Which library to go on with when an account and a device both have one: one of them, or the two put together. */
enum class Keep { ACCOUNT, DEVICE, BOTH }

/** What the server says about the earlier versions of the library it kept. */
sealed interface History {
    /** The newest first. Empty when none was kept yet. */
    data class Versions(val versions: List<VaultVersion>) : History

    /** The server is one from before it kept earlier versions. */
    data object Unavailable : History

    data class Failed(val reason: String) : History
}

/** [at] is when a look last went through since the app was started, 0 before that. [error] stays until one does. */
data class SyncStatus(val running: Boolean = false, val error: String? = null, val at: Long = 0)

/**
 * Everything that involves the account: signing in, keeping the library the same on every
 * device and on the website (the "vault"), and friends.
 *
 * A friend's shelf arrives as it would in a file: the server holds the snapshot each person
 * shares, and it goes through [SocialRepository.import] as if the file had been opened by
 * hand. Loans are different. A loan is one record on the server that lender and borrower
 * both read, this device only remembers what it last heard, and the books of the library
 * follow from it (see [LoanBooks]).
 */
class ServerSync(
    private val db: AppDatabase,
    private val settings: SettingsRepository,
    private val social: SocialRepository,
    private val backup: BackupManager,
    private val covers: CoverStore,
    /** The server this build talks to, if any. */
    private val config: ServerConfig?,
    private val poster: HttpPoster,
    /** Where the library is kept as it was when this device and the server last agreed. */
    private val baseFile: File,
    /** Lies there when the database was made anew, see [AppDatabase.anew]. */
    private val anew: File? = null,
    private val now: () -> Long = System::currentTimeMillis,
    private val today: () -> Long = { LocalDate.now().toEpochDay() },
    /**
     * Where the work is done. Not on the main thread: writing a whole library as a
     * document, comparing two of them and reading pictures takes long enough to be felt.
     */
    private val work: CoroutineDispatcher = Dispatchers.Default,
    /** The address of the website, without a slash at the end. Empty when the build knows none. */
    private val website: String = "",
    /**
     * Hears what a look at the server brought that the reader should be told: news about
     * loans, and books that are due. Every look reports here, whoever started it and
     * whatever they do with its result, so that nothing is said twice and nothing is lost.
     */
    private val announce: (SyncResult.Done) -> Unit = {},
    /**
     * Where a library is put aside before it is replaced as a whole, which only happens when
     * an account and a device that both hold books meet and the reader says which one counts.
     */
    private val replacedDir: File? = null,
) {
    val status = MutableStateFlow(SyncStatus())

    /** Whether this build has a server at all. Without one the app works with files only. */
    val available: Boolean get() = config != null

    private val mutex = Mutex()

    /**
     * Who is signed in here, and with which token. Held for a moment only: while a token is renewed, which the server does
     * once for each of them, and while what a single call brought is written down. A look holds [mutex] for as long as it
     * takes, minutes on a slow line with many photos, and nobody who taps on a loan or types in a friend code waits for
     * that. Whoever needs both takes [mutex] first.
     */
    private val account = Mutex()

    /** Counts what the reader did to a loan, a block or the friend code. What a look was told before the last of it is older than what is here. */
    private val steps = AtomicInteger()

    // ---- the account ----

    /** Signs in and brings this device in step with the account. */
    suspend fun signIn(email: String, password: String): SyncResult = withContext(work) {
        safely({ SyncResult.Failed(it) }) { signInNow(email, password) }
    }

    private suspend fun signInNow(email: String, password: String): SyncResult {
        val config = config ?: return SyncResult.Failed(NO_SERVER)
        val session = try {
            AuthApi(config, poster, now).signIn(email, password)
        } catch (e: Exception) {
            return SyncResult.Failed(reasonOf(e))
        }
        welcome(session)
        return sync()
    }

    /**
     * Creates an account. Returns null when the address has to be confirmed by a link in a
     * mail first: nobody is signed in then, and signing in works once that is done.
     */
    suspend fun signUp(email: String, password: String): SyncResult? = withContext(work) {
        safely<SyncResult?>({ SyncResult.Failed(it) }) { signUpNow(email, password) }
    }

    private suspend fun signUpNow(email: String, password: String): SyncResult? {
        val config = config ?: return SyncResult.Failed(NO_SERVER)
        val session = try {
            // The link in the confirmation mail should end on the page that says "confirmed".
            AuthApi(config, poster, now).signUp(email, password, website.takeIf { it.startsWith("http") }?.let { "$it/confirmed" }) ?: return null
        } catch (e: Exception) {
            return SyncResult.Failed(reasonOf(e))
        }
        welcome(session)
        return sync()
    }

    private suspend fun welcome(session: Session) = mutex.withLock {
        account.withLock {
            val sameAccount = settings.current().userId == session.userId && baseFile.exists()
            // Another account, or the first one: what this device knew about a server was about somebody else.
            if (!sameAccount) {
                baseFile.delete()
                sharedFile.delete()
                // So were the friends. Those whose shelf came as a file are this phone's own and stay.
                db.social().throughServer().forEach { db.social().deleteFriend(it.id) }
                db.social().markAllOffline()
                db.social().clearLoans()
                db.social().clearBlocked()
            }
            settings.setSession(session.accessToken, session.refreshToken, session.expiresAt, session.email, session.userId.takeIf { !sameAccount })
            status.value = SyncStatus()
        }
    }

    /** Has a mail sent with a link for choosing a new password. Null when it worked, else the reason. */
    suspend fun recover(email: String): String? {
        val config = config ?: return NO_SERVER
        return try {
            AuthApi(config, poster, now).recover(email, website.takeIf { it.startsWith("http") }?.let { "$it/reset" })
            null
        } catch (e: Exception) {
            reasonOf(e)
        }
    }

    /** Signs out on this device. The library stays here, and it stays on the account. */
    suspend fun signOut() = withContext(work) { safely({ }) { signOutNow() } }

    private suspend fun signOutNow() = mutex.withLock {
        val s = settings.current()
        val server = config
        if (server != null && s.accessToken.isNotBlank()) {
            // Telling the server is good manners, not a condition for signing out here.
            runCatching { AuthApi(server, poster, now).signOut(s.accessToken) }
        }
        forget()
    }

    /** Deletes the account and everything of it on the server. This device keeps its library. Null when it is done, otherwise the reason it is not. */
    suspend fun deleteAccount(): String? = withContext(work) { safely<String?>({ it }) { deleteAccountNow() } }

    private suspend fun deleteAccountNow(): String? = mutex.withLock {
        val config = config ?: return@withLock NO_SERVER
        if (!settings.current().signedIn) return@withLock "signed_out"
        val me = settings.current().userId
        val folder = config.coverAddress("$me/")
        // The books on this phone stay, and with their covers. What was photographed on another device is only an address here, in the
        // folder that goes now, so it is fetched while it is there. From here on the files are what this phone goes by: should anything
        // further down fail, the account is still there and the next sync puts the pictures back.
        for (book in db.books().all()) {
            if (!book.coverUrl.startsWith(folder)) continue
            val name = book.coverPath.ifBlank { book.coverUrl.substringAfterLast('/') }
            if (!covers.file(name).exists() && !fetchCover(book.coverUrl, name)) continue
            changeBook(book.id) { if (it.coverUrl == book.coverUrl) it.copy(coverUrl = "", coverPath = name) else it }
        }
        val api = ServerApi(config, poster, token() ?: return@withLock "signed_out")
        // The pictures first, while there is still somebody who may remove them: everything
        // in the account's own folder, also the pictures of books that are long gone. What the
        // folder does not name (a server that cannot list) is at least what the books still show.
        val listed = quietly { api.listCovers(me).map { "$me/$it" } }.orEmpty()
        val shown = db.books().withPhoto().map { "$me/${it.coverPath}" }
        // A picture that will not go must not keep the account from going.
        (listed + shown).distinct().forEach { path -> quietly { api.deleteCover(path) } }
        api.deleteAccount()
        forget()
        baseFile.delete()
        sharedFile.delete()
        settings.setVault(0, "")
        null
    }

    /** Keeps the picture at [address] under [name] among the covers of this phone. False when there is none to be had. Throws [NoRoom], and leaves nothing behind. */
    private suspend fun fetchCover(address: String, name: String): Boolean {
        if (!CoverName.matches(name)) return false
        val picture = poster.fetch(address)?.takeIf { it.isNotEmpty() } ?: return false
        val file = covers.take(picture.inputStream())
        try {
            covers.keep(file, name)
        } finally {
            file.delete()
        }
        return true
    }

    /** Changes a book as it is now, whatever happened to it since it was looked at. Nothing the reader did: the moment of their last change stays. */
    private suspend fun changeBook(id: Long, change: (Book) -> Book) = db.withTransaction {
        val current = db.books().get(id) ?: return@withTransaction
        val changed = change(current)
        if (changed != current) db.books().update(changed)
    }

    private suspend fun forget() = account.withLock {
        settings.clearSession()
        db.social().markAllOffline()
        // Loans are read from the server by whoever is signed in. Signed out, a book that was
        // lent or borrowed through one is a book lent or borrowed by hand.
        db.social().clearLoans()
        db.social().clearBlocked()
        status.value = SyncStatus()
    }

    /** A token the server accepts right now, renewed when the old one is about to run out. Null when signed out. For whoever holds [mutex]. */
    private suspend fun token(): String? = try {
        renewed()
    } catch (e: AuthException) {
        if (!e.endsSignIn) throw e
        signedOutElsewhere()
        null
    }

    /**
     * The same for a single call outside of any look, which does not wait for one that is on its way. Only when the sign-in turns
     * out to be over the look has to end first: it would go on writing down what it hears for somebody who is not here any more.
     */
    private suspend fun tokenNow(): String? {
        val mine = settings.current().refreshToken
        return try {
            renewed()
        } catch (e: AuthException) {
            if (!e.endsSignIn) throw e
            mutex.withLock { if (settings.current().refreshToken == mine) signedOutElsewhere() }
            null
        }
    }

    private suspend fun renewed(): String? = account.withLock {
        val config = config ?: return null
        val s = settings.current()
        if (!s.signedIn) return null
        if (s.accessToken.isNotBlank() && s.tokenExpiresAt - 60 > now() / 1000) return s.accessToken
        // Asked for and written down in one go, whatever becomes of whoever asked. The server
        // trades the old sign-in for a new one once. A look that is called off between the answer
        // and the writing (the reader leaves the app at that moment) would leave this device
        // holding the old one, and the next look would find itself signed out.
        withContext(NonCancellable) {
            val fresh = AuthApi(config, poster, now).refresh(s.refreshToken)
            settings.setSession(fresh.accessToken, fresh.refreshToken, fresh.expiresAt, fresh.email)
            fresh.accessToken
        }
    }

    /**
     * Writes down what a single call for the account [me] brought. Not when the reader signed out or deleted the account while it
     * was on its way: then it is about somebody who is not here any more, and nothing of them stays. False in that case.
     */
    private suspend fun takeIn(me: String, write: suspend () -> Unit): Boolean = account.withLock {
        val s = settings.current()
        if (!s.signedIn || s.userId != me) return false
        write()
        true
    }

    /** This sign-in is over without the reader having ended it here, and they may not be looking: the shelf says that it happened. */
    private suspend fun signedOutElsewhere() {
        forget()
        settings.setSignedOutNotice(true)
    }

    /**
     * What went wrong, as a reason that can be shown. Whatever happens while this class is
     * at work ends here as a failed step with a reason: it never takes the app down.
     */
    private fun reasonOf(e: Exception): String = when (e) {
        is CancellationException -> throw e
        is ServerException -> e.reason
        is AuthException -> e.reason
        is NoRoom -> NO_ROOM
        is IOException -> NETWORK
        else -> {
            runCatching { android.util.Log.w("Shelfmark", "The sync stopped on something unexpected", e) }
            UNEXPECTED
        }
    }

    /** Runs one of the things this class offers. What it throws becomes what [failed] makes of the reason. */
    private suspend fun <T> safely(failed: (String) -> T, step: suspend () -> T): T = try {
        step()
    } catch (e: Exception) {
        failed(reasonOf(e))
    }

    /** Does something that may fail without anything depending on it. Null when it failed. */
    private suspend fun <T> quietly(step: suspend () -> T): T? = try {
        step()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    // ---- keeping everything in step ----

    suspend fun sync(): SyncResult = withContext(work) {
        safely({ reason -> status.value = status.value.copy(running = false, error = reason); SyncResult.Failed(reason) }) { syncNow() }
    }

    private suspend fun syncNow(): SyncResult = mutex.withLock {
        val config = config ?: return@withLock SyncResult.Off
        if (!settings.current().signedIn) return@withLock SyncResult.Off
        // What went wrong the last time is said until a look goes through, and not taken back with every try.
        status.value = status.value.copy(running = true)
        var result: SyncResult? = null
        try {
            result = try {
                forgetWhatIsGone()
                exchangeAgain(config)
            } catch (e: Exception) {
                SyncResult.Failed(reasonOf(e))
            }
        } finally {
            // Also when it was called off in the middle: then nothing is running any more, and that is all there is to say.
            status.value = when (val how = result) {
                null, SyncResult.Off -> status.value.copy(running = false)
                is SyncResult.Failed -> status.value.copy(running = false, error = how.reason)
                is SyncResult.Choose -> status.value.copy(running = false, error = CHOOSE)
                is SyncResult.Done -> SyncStatus(at = now())
            }
        }
        result
    }

    /**
     * Android takes a damaged database away and puts an empty one in its place. Compared with what was agreed on before, that one would say that the
     * reader has deleted every book, and so the account would be empty as well, and with it every other device. It has never met the account, so they
     * meet now, and the library comes back.
     */
    private suspend fun forgetWhatIsGone() {
        // Whether it was there is known once it was opened.
        db.changes().library()
        if (anew?.exists() != true) return
        if (settings.current().vaultRevision != 0L) {
            baseFile.delete()
            sharedFile.delete()
            settings.forgetVault()
        }
        anew.delete()
    }

    /** One look, and another one where the first only found out how things stand. */
    private suspend fun exchangeAgain(config: ServerConfig): SyncResult = try {
        exchange(config)
    } catch (e: ServerException) {
        when {
            // The token ran out a moment early, by the server's clock. A fresh one, once.
            e.reason == "expired" -> {
                account.withLock {
                    val s = settings.current()
                    // Unless a single call had it renewed meanwhile: the new sign-in must not be written over with the one from before.
                    if (s.accessToken == lookingWith) settings.setSession("", s.refreshToken, 0, s.accountEmail)
                }
                exchange(config)
            }
            // The server no longer knows something it said it knew. So it is asked as one that never did.
            e.reason == "setup" && settings.marks().schema > 0 -> {
                settings.forgetServer()
                exchange(config)
            }
            // The account was deleted on another device. The token is good for a while longer, the sign-in is not.
            e.reason == "signed_out" && e.status != 0 -> {
                signedOutElsewhere()
                SyncResult.Off
            }
            else -> throw e
        }
    }

    /** Answers the question of [SyncResult.Choose] and goes on from there. */
    suspend fun choose(keep: Keep): SyncResult = withContext(work) { safely({ SyncResult.Failed(it) }) { chooseNow(keep) } }

    private suspend fun chooseNow(keep: Keep): SyncResult {
        val config = config ?: return SyncResult.Off
        val failed = mutex.withLock {
            try {
                val api = ServerApi(config, poster, token() ?: return@withLock SyncResult.Off)
                replaceOne(api, keep)
                null
            } catch (e: Exception) {
                SyncResult.Failed(reasonOf(e))
            }
        }
        return failed ?: sync()
    }

    /**
     * A library is replaced as a whole here, and only here: one of the two by the other, or
     * both by the two put together. Whatever is replaced is put aside as a backup file
     * first, so that one tap cannot lose it for good.
     */
    private suspend fun replaceOne(api: ServerApi, keep: Keep) {
        // Putting both together replaces the library here first and the one on the account
        // after it. Once the first is done, the two that were put aside are the originals.
        var joined = false
        repeat(TRIES) {
            val remote = api.vaultPull(0)
            val theirs = read(remote, known = 0)
            val seen = look()
            val local = seen.library
            try {
                when {
                    // Nothing on the account to choose from or to put together with: what is here goes there.
                    theirs == null || keep == Keep.DEVICE -> {
                        if (theirs != null && !joined) putAside(theirs, BackupManager.OF_ACCOUNT)
                        push(api, Document(local), remote.revision, before = null)
                    }
                    keep == Keep.ACCOUNT -> {
                        // Put aside first: a phone that is switched off in between has lost nothing.
                        val aside = putAside(local, BackupManager.OF_DEVICE)
                        if (aside == null && !local.isEmpty() && replacedDir != null) throw ServerException(NOT_PUT_ASIDE, 0)
                        try {
                            adopt(theirs, remote.revision, seen)
                        } catch (e: ChangedMeanwhile) {
                            aside?.delete()
                            throw e
                        }
                    }
                    else -> {
                        // Both are put aside: neither is what it was afterwards.
                        val aside = if (joined) emptyList() else listOfNotNull(putAside(theirs, BackupManager.OF_ACCOUNT), putAside(local, BackupManager.OF_DEVICE))
                        // A book that is being timed may go by the number of the account from here on, and its timer goes along.
                        val timer = settings.current().timer
                        var timed = timer?.bookId
                        try {
                            replace(LibraryJoin.join(account = theirs, device = local) { was, now -> if (was == timer?.bookId) timed = now }, seen)
                            if (timer != null && timed != null && timed != timer.bookId) settings.setTimer(timer.copy(bookId = timed!!))
                        } catch (e: ChangedMeanwhile) {
                            aside.forEach { it.delete() }
                            throw e
                        }
                        joined = true
                        push(api, Document(look().library), remote.revision, before = null)
                    }
                }
                return
            } catch (e: ChangedMeanwhile) {
                // What is put aside has to be what is replaced. Once more, with the library as it is now.
            } catch (e: ServerException) {
                // Somebody saved to the account between the look and the save. The two are put
                // together once more, with what is there now: everything of this device is in it already.
                if (!joined || e.reason != "conflict") throw e
            }
        }
        // The account did not hold still. What is here now holds both, and the next sync asks again.
        if (joined) throw ServerException("conflict", 400)
    }

    private suspend fun putAside(library: BackupPayload, whose: String): File? {
        val dir = replacedDir ?: return null
        return if (library.isEmpty()) null else backup.keepReplaced(library, dir, now(), whose)
    }

    // ---- earlier versions ----

    /** The earlier versions of the library that the server kept: when each was saved and how many books it held. */
    suspend fun history(): History = withContext(work) { safely<History>({ History.Failed(it) }) { historyNow() } }

    private suspend fun historyNow(): History {
        val config = config ?: return History.Failed(NO_SERVER)
        val token = tokenNow() ?: return History.Failed("signed_out")
        return try {
            History.Versions(ServerApi(config, poster, token).vaultHistory())
        } catch (e: ServerException) {
            // The server has no such function: it is one from before it kept earlier versions.
            if (e.reason == "setup") History.Unavailable else throw e
        }
    }

    /**
     * Makes the earlier version [revision] the library again, on the account and with it on
     * every device. Returns null when this device shows it, otherwise the reason it does not.
     *
     * The server does the replacing: the earlier version becomes a new revision there, and
     * it reaches this device through the sync like any change from elsewhere, with all that
     * guards one. So what the reader changes while this is on its way is not run over.
     */
    suspend fun restoreVersion(revision: Long): String? = withContext(work) { safely<String?>({ it }) { restoreVersionNow(revision) } }

    private suspend fun restoreVersionNow(revision: Long): String? {
        val config = config ?: return NO_SERVER
        // What is on this device goes to the account first. The server keeps what it replaces
        // as an earlier version in turn, and that should be the library as the reader sees it now.
        when (val before = sync()) {
            is SyncResult.Done -> Unit
            is SyncResult.Failed -> return before.reason
            is SyncResult.Choose -> return NOT_IN_STEP
            SyncResult.Off -> return "signed_out"
        }
        val token = tokenNow() ?: return "signed_out"
        ServerApi(config, poster, token).vaultRestore(revision)
        return (sync() as? SyncResult.Failed)?.reason
    }

    /**
     * How this device stands towards the server: how often its library and the loans it knows of have changed so far (see
     * [ch.schmidtbit.shelfmark.data.db.Change]), the settings that travel with the library, and the version of the app, because
     * another one may write the same library in other words.
     */
    private class Standing(val library: String, loans: Long) {
        /** As long as this is what it was at the end of a look that left nothing undone, there is nothing here the server was not told. */
        val mark = "$library.$loans"
    }

    /** Null where nobody counts: then every look is a close one. */
    private suspend fun standing(): Standing? {
        val times = db.changes().all().associate { it.what to it.times }
        val library = times[Change.LIBRARY] ?: return null
        val loans = times[Change.LOANS] ?: return null
        return Standing("${BuildConfig.VERSION_CODE}.$library.${fingerprint(settings.current().vaultPrefs().toString())}", loans)
    }

    private suspend fun exchange(config: ServerConfig): SyncResult {
        val token = token() ?: return SyncResult.Off
        lookingWith = token
        val api = ServerApi(config, poster, token)
        val marks = settings.marks()
        removedWhile.clear()
        addedWhile.clear()
        missed = false

        // Most looks find nothing new, here or there, and there is one every minute while the app is open and every quarter of
        // an hour while it is not. So they cost next to nothing: what has not changed since the last look is not read.
        val quiet = standing()?.takeIf { it.mark == marks.settled }

        // What is new from friends, where the loans stand, and which revision my library has there: a server that says
        // all of this at once is asked first, and when it says that nothing is new, and nothing is new here, that was all.
        var asked = steps.get()
        var answer = if (marks.schema >= SyncAnswer.SAVES_IN_PARTS) api.sync(known(), marks.tag, parts = true) else null
        if (answer?.same == true) {
            if (quiet != null) return allQuiet(quiet)
            // Nothing is new there: what it said the last time is how things stand.
            answer = answer.copy(shared = marks.sharedThere)
        }

        // 0. Covers photographed here get an address, so that they can be seen elsewhere.
        val covered = quiet != null || uploadCovers(api, config)

        // 1. My own library, between this device and the account.
        val there = answer?.let { if (it.same) settings.current().vaultRevision else it.vault }
        val inStep = there != null && there == settings.current().vaultRevision
        var met = vault(api, quiet, there)
        met.question?.let { return it }

        // 2. My profile for friends, whenever my name changed.
        var s = settings.current()
        if (s.helloName != s.profileName || s.friendCode.isBlank()) {
            val profile = api.hello(s.profileName)
            settings.setHello(s.profileName, profile.code)
            s = settings.current()
        }

        // 3. The friends and the loans. The first look at the loans of an account has nothing to compare with, and tells no news.
        if (answer == null) asked = steps.get()
        val news = answer ?: api.sync(known())
        answer = news
        var done = if (news.same) SyncResult.Done(due = dueNow(db.social().loans())) else takeAndTell(news, first = !s.loansSeen, asked)
        if (!s.loansSeen && !missed) settings.setLoansSeen()
        if (news.same && done.tells) announce(done)
        // The shelves of friends come twenty at a time. For somebody with more of them it goes on right away.
        var last = news
        while (last.libraries.size >= SyncAnswer.SHELVES_AT_ONCE && last.schema >= SyncAnswer.SAVES_IN_PARTS) {
            val before = known()
            asked = steps.get()
            last = api.sync(before, parts = true)
            done += takeAndTell(last, first = !settings.current().loansSeen, asked)
            if (known() == before) break
        }

        // 4. The books follow the loans. That is a change to the library like any other,
        // and goes to the account so that the other devices do not have to work it out again.
        if (standing().let { it == null || it.mark != marks.settled } && (followLoans() or mendLastDays())) met = vault(api, quiet = null, there = null)

        // 5. The part of the library friends may see, when it differs from what the server has.
        // After the loans, because a book that is promised to somebody cannot be asked for.
        val stands = standing()
        // Another device was slow: the shelf it handed out came after the one of this device and was made before it. Nobody else would put that
        // right, and for this device nothing is new. So friends get the shelf of this one again, once: should the other one come with its own
        // after that as well, it stays like that until something changes, and the two do not answer each other for ever.
        val again = inStep && marks.sharedAt > 0 && !marks.sharedTwice && last.shared - marks.sharedAt in 1..TWO_LOOKS_MS
        if (stands == null || stands.mark != marks.settled || again) publish(api, s, marks, last, met, again)

        // What the reader changed while this was on its way was not told yet: then the next look is a close one again. And
        // what was not taken in because the reader had gone on is not to be called the same the next time.
        settings.setLooked(now(), stands?.takeIf { covered && it.library == met.at }?.mark.orEmpty(), if (missed) "" else last.tag, last.schema, last.shared)
        return done
    }

    /** The libraries of friends this phone has, and the version of each. */
    private suspend fun known(): Map<String, Long> = db.social().onlineFriends().associate { it.id to it.serverAt }

    /** There is nothing new, neither here nor there. What can still be is a book that is due since midnight. */
    private suspend fun allQuiet(quiet: Standing): SyncResult {
        val s = settings.current()
        val due = dueNow(db.social().loans())
        if (due.isNotEmpty()) announce(SyncResult.Done(due = due))
        // Written down now and then and not each time: writing wakes the phone's storage up, and everybody who waits for the settings.
        if (due.isNotEmpty() || now() - s.lastSyncAt !in 0 until WRITTEN_DOWN_MS) {
            val marks = settings.marks()
            settings.setLooked(now(), if (due.isEmpty()) quiet.mark else standing()?.takeIf { it.library == quiet.library }?.mark.orEmpty(), marks.tag, marks.schema, marks.sharedThere)
        }
        return SyncResult.Done(due = due)
    }

    /**
     * Hands out the part of the library friends may see, when it is another one than the last time. [news] is the last answer of
     * the server and [met] how the library and the account came together in this look. With [again] also when it is the same.
     */
    private suspend fun publish(api: ServerApi, s: Settings, marks: SyncMarks, news: SyncAnswer, met: Met, again: Boolean) {
        var shared = social.exportLibrary(s.shareStatus, s.shareRatings)
        var shelf = handoutOf(shared)
        if (shelf.text.toByteArray().size > SHELF_MOST) {
            // Too much for the server, and nearly all of it are the texts from the backs of the books. Friends can do without those.
            shared = shared.copy(library = shared.library?.let { library -> library.copy(books = library.books.map { it.copy(description = "") }) })
            shelf = handoutOf(shared)
        }
        val same = shelf.print == s.publishedHash
        if ((same && !again) || shelf.print in marks.refused) return

        // The change came from another device of the account, and that one has handed it out already, after it had saved it. Unless it was this one that
        // handed something out since, or a book that is asked for or free again was none yet when the other one did: then friends have to be told.
        val lent = db.social().loans().filter { it.lender }
        if (met.adoptedAt in 1..news.shared && news.shared > marks.sharedAt && lent.none { it.updatedAt > news.shared - TWO_LOOKS_MS }) {
            val kept = writeWhole(sharedFile, shelf.text)
            // With loans under way the other one may have put it together a little differently. Then the next change of this device goes as a whole, and is the ground for the ones after it.
            settings.setPublished(shelf.print, if (kept && lent.all { it.over }) news.shared else 0, twice = true)
            return
        }
        val fields = shelf.tree["library"] as JsonObject
        val moment = JsonPrimitive(now())
        val before = if (news.schema >= SyncAnswer.SAVES_IN_PARTS && marks.sharedAt != 0L && marks.sharedAt == news.shared) readTree(sharedFile)?.get("library") as? JsonObject else null
        val patch = before?.let { DocumentPatch.between(it, fields, SHELF_LISTS) }?.takeIf { it.isLight(shelf.text) }
        val at = try {
            val part = patch?.let {
                try {
                    api.publishPatch(DocumentPatch(it.set, it.gone, JsonObject(it.rest + ("createdAt" to moment))), marks.sharedAt)
                } catch (e: ServerException) {
                    // Another device was faster, or the server cannot make anything of these parts. Then all of it is sent.
                    if (e.reason != "conflict" && e.reason != BAD_REQUEST) throw e
                    null
                }
            }
            if (part != null && part.holds == DocumentPatch.holds(fields, SHELF_LISTS)) part.at
            else api.publish(JsonObject(shelf.tree + ("library" to JsonObject(fields + ("createdAt" to moment)))))
        } catch (e: ServerException) {
            if (e.reason != TOO_LARGE) throw e
            // Friends see the shelf as it was. Sending the same once more, every minute, would change nothing.
            settings.setRefused(shelf.print)
            return
        }
        // The shelf first and then the mark, as in [agreeOn]: should the phone go off in between, the next look hands out all of it.
        val kept = writeWhole(sharedFile, shelf.text)
        settings.setPublished(shelf.print, if (kept) at else 0, twice = same)
    }

    /** What friends get, as a document. The time it was made is left at zero in it, as with [Document]. */
    private class Handout(val tree: JsonObject, val text: String, val print: String)

    private fun handoutOf(shared: Envelope): Handout {
        val tree = ShareCodec.encodeElement(shared.copy(library = shared.library?.copy(createdAt = 0))) as JsonObject
        val text = tree.toString()
        return Handout(tree, text, fingerprint(text))
    }

    /**
     * A cover that was photographed is a file on this phone. Uploaded, it is a picture with
     * an address like any other cover, which the website, other devices and friends can show.
     * False when the server could not take one just now, so that it is worth another try.
     */
    private suspend fun uploadCovers(api: ServerApi, config: ServerConfig): Boolean {
        val me = settings.current().userId
        var all = true
        // The cover of a borrowed book, or of a wish from a friend's shelf, lies in the folder of that friend, who can take it away at
        // any time. So the picture is fetched once and becomes the reader's own, like one they photographed themselves.
        for (book in db.books().withCoverOfOthers(config.coverAddress(""), config.coverAddress("$me/"))) {
            if (book.coverUrl in outOfReach) continue
            val name = "${UUID.randomUUID()}.jpg"
            // Without room for it the book keeps the address. Nothing else has to wait for that.
            val fetched = try {
                fetchCover(book.coverUrl, name)
            } catch (e: NoRoom) {
                false
            }
            if (fetched) changeBook(book.id) { if (it.coverUrl == book.coverUrl && it.coverPath.isBlank()) it.copy(coverPath = name) else it }
            else outOfReach += book.coverUrl
        }
        // An address is no proof that there is a picture at it: another device may have taken it off the storage, or the library
        // came out of a backup. What the account showed the last time is.
        val address = Regex(Regex.escape(config.coverAddress("$me/")) + "[^\"]+")
        val there by lazy { runCatching { baseFile.readText() }.getOrNull()?.let { text -> address.findAll(text).mapTo(HashSet()) { it.value } }.orEmpty() }
        // What lies in the folder of the account, asked once and only when it matters. Null when the server does not say it.
        var asked = false
        var lying: Set<String>? = null
        for (book in db.books().withPhoto()) {
            if (fullFor == me) break
            val path = "$me/${book.coverPath}"
            val address = config.coverAddress(path)
            if (path in refusedPictures) continue
            if (book.coverUrl == address) {
                if (address in there) continue
                // Sent by a look that did not get as far as the library, on a slow line or because the reader has to be asked first. The folder says what is there.
                if (!asked) {
                    asked = true
                    lying = quietly { api.listCovers(me) }?.toHashSet()
                }
                if (lying?.contains(book.coverPath) != false) continue
            }
            // Taken on another device: the file is not here, and its address came with the book.
            val file = covers.file(book.coverPath).takeIf { it.exists() } ?: continue
            try {
                api.uploadCover(path, file.readBytes())
            } catch (e: ServerException) {
                // One picture that is refused must not keep the library from being saved.
                if (e.reason == "expired") throw e
                when {
                    e.reason == ServerApi.COVERS_FULL -> fullFor = me
                    e.status >= 500 || e.status == TOO_MANY -> all = false
                    else -> refusedPictures += path
                }
                continue
            }
            // Onto the book as it is now: the reader may have changed it while the picture was on its way. That the picture has an
            // address now is nothing the reader did, so the moment of their last change stays.
            db.withTransaction {
                val current = db.books().get(book.id)
                if (current != null && current.coverPath == book.coverPath && current.coverUrl != address) db.books().update(current.copy(coverUrl = address))
            }
        }
        return all
    }

    /**
     * How the library here and the one on the account met: with a [question] for the user, or in step, and then with the
     * library of this device as it stood [at] that moment (see [Standing.library]). [adoptedAt] is when the library was
     * saved by another device whose state this one took over as it is, by the clock of the server, otherwise 0.
     */
    private class Met(val at: String? = null, val question: SyncResult? = null, val adoptedAt: Long = 0)

    /**
     * Brings the library on this device and the one on the account together. [quiet] is how this
     * device stands when nothing has changed here since the two were last in step, and [there] the
     * revision the account has, where the server has said it already.
     */
    private suspend fun vault(api: ServerApi, quiet: Standing?, there: Long?): Met {
        var conflict = false
        repeat(TRIES) { turn ->
            try {
                return vaultOnce(api, quiet.takeIf { turn == 0 }, there.takeIf { turn == 0 })
            } catch (e: ServerException) {
                // Somebody else saved between our look and our save. Look again.
                if (e.reason != "conflict") throw e
                conflict = true
            } catch (e: ChangedMeanwhile) {
                // The reader changed something between our look and our write. Look again, with that in it.
                conflict = false
            }
        }
        if (conflict) throw ServerException("conflict", 400)
        // The library does not hold still. The next sync, a moment after the last change, finds it at rest.
        return Met(question = SyncResult.Done())
    }

    /** The library or the settings were changed between the look at them and the write over them. */
    private class ChangedMeanwhile : Exception()

    private suspend fun vaultOnce(api: ServerApi, quiet: Standing?, there: Long?): Met {
        val s = settings.current()
        val parts = settings.marks().schema >= SyncAnswer.SAVES_IN_PARTS
        if (s.vaultRevision == 0L) return meet(api)

        // Nothing new there, and nothing here: that is all there is to it, nearly always.
        val inStep = there == s.vaultRevision
        if (inStep && quiet != null) return Met(quiet.library)
        var remote = if (inStep) VaultAnswer(s.vaultRevision, null) else api.vaultPull(s.vaultRevision, parts)
        val base by lazy { readTree(baseFile) }
        // What changed there is put onto what the two last agreed on. Should that not come out as the server has it, all of it is fetched.
        var theirTree = remote.payload as? JsonObject
        remote.patches?.let { patches ->
            val from = base?.takeIf { (it[REVISION] as? JsonPrimitive)?.longOrNull == s.vaultRevision }
            theirTree = from?.let { patches.fold(JsonObject(it - REVISION)) { document, patch -> patch.on(document) } }?.takeIf { DocumentPatch.holds(it, LISTS) == remote.holds.filterKeys { name -> name in LISTS } }
            if (theirTree == null) {
                remote = api.vaultPull(0)
                theirTree = remote.payload as? JsonObject
            }
        }
        val theirs = read(VaultAnswer(remote.revision, theirTree ?: remote.payload), known = s.vaultRevision)
        if (quiet != null && theirs == null && remote.revision == s.vaultRevision) return Met(quiet.library)

        val at = standing()?.library
        val seen = look()
        val local = Document(seen.library)
        val changedHere = local.print != s.vaultHash
        return when {
            // The server has what we last saw (or lost it altogether): only our own changes matter.
            theirs == null -> {
                val known = remote.revision == s.vaultRevision
                if (changedHere || !known) push(api, local, remote.revision, before = if (known) base?.takeIf { (it[REVISION] as? JsonPrimitive)?.longOrNull == remote.revision } else null)
                Met(at)
            }
            !changedHere -> Met(adopt(theirs, remote.revision, seen), adoptedAt = remote.at)
            else -> {
                replace(VaultMerge.merge(loadBase(), local.library, theirs), seen)
                val merged = standing()?.library
                push(api, Document(look().library), remote.revision, before = theirTree, showed = listOf(local.library, theirs))
                Met(merged)
            }
        }
    }

    /** The account and this device have never been in step. */
    private suspend fun meet(api: ServerApi): Met {
        val remote = api.vaultPull(0)
        val theirs = read(remote, known = 0)
        val at = standing()?.library
        val seen = look()
        val local = seen.library
        return when {
            theirs == null -> {
                push(api, Document(local), remote.revision, before = null)
                Met(at)
            }
            // One of the two has no books, so there is nothing to choose between. The name, the looks and the themes of an account
            // count even if it has no book yet, and those of this device where the account still has what everybody starts with.
            local.isEmpty() || theirs.isEmpty() -> {
                val wanted = (if (local.isEmpty()) theirs else local).copy(prefs = together(theirs.prefs, local.prefs))
                if (wanted == theirs) Met(adopt(theirs, remote.revision, seen), adoptedAt = remote.at)
                else {
                    replace(wanted, seen)
                    val together = standing()?.library
                    push(api, Document(look().library), remote.revision, before = null)
                    Met(together)
                }
            }
            else -> {
                settings.setUndecided()
                Met(question = SyncResult.Choose(onAccount = theirs.books.size, onDevice = local.books.size))
            }
        }
    }

    /** The settings of an account and of a device that meet for the first time. */
    private fun together(account: VaultPrefs?, device: VaultPrefs?): VaultPrefs? {
        if (account == null || device == null) return account ?: device
        val start = VaultPrefs()
        fun <T> pick(of: (VaultPrefs) -> T): T = if (of(account) == of(start)) of(device) else of(account)
        val themes = account.customThemes.mapTo(HashSet()) { it.id }
        return VaultPrefs(
            profileName = pick { it.profileName }, shareStatus = pick { it.shareStatus }, shareRatings = pick { it.shareRatings }, minutesPerPage = pick { it.minutesPerPage },
            theme = pick { it.theme }, customThemes = account.customThemes + device.customThemes.filter { it.id !in themes }, viewMode = pick { it.viewMode }, sort = pick { it.sort },
            motion = pick { it.motion }, faceOutReading = pick { it.faceOutReading }, festive = pick { it.festive }, wallpaper = pick { it.wallpaper }, wall = pick { it.wall },
        )
    }

    /**
     * Puts [library] in the place of the one on this device, but only while that one is still
     * the one that was looked at ([seen]): the look and the write are a moment
     * apart, and a star given or a session logged in between must not be run over.
     * Returns the library as it stands here afterwards, and how this device stands with it.
     */
    private suspend fun replace(library: BackupPayload, seen: BackupManager.Seen): Pair<BackupPayload, String?> {
        var prefs = seen.library.prefs
        var at: String? = null
        val written = backup.restore(library, onlyIf = seen) {
            // The settings go the same way, and with the library or not at all.
            library.prefs?.let { wanted -> prefs = settings.applyPrefs(wanted, onlyIf = seen.library.prefs) ?: return@restore false }
            // Before anybody else can write again.
            at = standing()?.library
            true
        } ?: throw ChangedMeanwhile()
        return written.copy(prefs = prefs) to at
    }

    /**
     * The library the account holds, or null where there is nothing to read: the account has
     * none yet, or this device has that very revision already. A library that is there and
     * that this version cannot read stops everything: it is never taken for an empty one,
     * and nothing is written over it (see "A library a client cannot read is never
     * replaced" in supabase/README.md).
     */
    private fun read(remote: VaultAnswer, known: Long): BackupPayload? {
        val payload = remote.payload
        if (payload == null) {
            if (remote.revision != 0L && remote.revision != known) throw ServerException(UNREADABLE, 200)
            return null
        }
        return ShareCodec.decodeVault(payload) ?: throw ServerException(UNREADABLE, 200)
    }

    /** The library of this device as it is now, with the settings that travel with it. */
    private suspend fun look(): BackupManager.Seen = backup.look(settings.current().vaultPrefs())

    /** A [library] as the document it becomes. The time of saving is left at zero in it: the same library is the same [text], and has the same [print]. */
    private inner class Document(val library: BackupPayload) {
        val tree = ShareCodec.encodeVault(library.copy(exportedAt = 0)) as JsonObject
        val text = tree.toString()
        val print = fingerprint(text)

        fun savedAt(moment: Long): JsonObject = JsonObject(LinkedHashMap(tree).also { it["exportedAt"] = JsonPrimitive(moment) })
    }

    /**
     * Saves [local] to the account. [before] is the document the account holds at revision [expected], where this device knows
     * it: then only what changed since is sent. [showed] are libraries that went into [local] besides the one
     * the two last agreed on: what they showed and [local] does not is a picture nobody shows any more.
     */
    private suspend fun push(api: ServerApi, local: Document, expected: Long, before: JsonObject?, showed: List<BackupPayload> = emptyList()) {
        if (local.print in settings.marks().refused) throw ServerException(TOO_LARGE, 400)
        // Before the save: it takes the place of what the two agreed on until now.
        val agreed = runCatching { baseFile.readText() }.getOrNull()
        val parts = settings.marks().schema >= SyncAnswer.SAVES_IN_PARTS
        val moment = now()
        val patch = if (parts && before != null) DocumentPatch.between(JsonObject(before - REVISION - MOMENT), JsonObject(local.tree - MOMENT), LISTS)?.takeIf { it.isLight(local.text) } else null
        val revision = try {
            if (patch == null) api.vaultPush(local.savedAt(moment), expected)
            else {
                val saved = try {
                    api.vaultPatch(DocumentPatch(patch.set, patch.gone, JsonObject(patch.rest + (MOMENT to JsonPrimitive(moment)))), expected)
                } catch (e: ServerException) {
                    // A server that cannot make anything of these parts would say so to every look from now on. It gets the whole.
                    if (e.reason != BAD_REQUEST) throw e
                    null
                }
                // Something differed that neither side knew of. All of it, once, and both have the same again.
                if (saved != null && saved.holds.filterKeys { it in LISTS } == DocumentPatch.holds(local.tree, LISTS)) saved.revision
                else api.vaultPush(local.savedAt(moment), saved?.revision ?: expected)
            }
        } catch (e: ServerException) {
            // The same library is as large the next time. It is not sent every minute to hear that again.
            if (e.reason == TOO_LARGE) settings.setRefused(local.print)
            throw e
        }
        agreeOn(local, revision)
        removeCoversNobodyShows(api, agreed, showed, local.library)
    }

    /** A patch is of use as long as it is much lighter than the [whole] thing. */
    private fun DocumentPatch.isLight(whole: String): Boolean = set.toString().length + gone.toString().length + rest.toString().length < whole.length / 2

    /**
     * From here on [library] is what this device and the account last had in common. The document first, then the revision: should
     * the phone go off in between, the document is the newer one, and that is what the server has as well.
     */
    private suspend fun agreeOn(library: Document, revision: Long) {
        writeWhole(baseFile, "{\"$REVISION\":$revision," + library.text.drop(1))
        settings.setVault(revision, library.print)
    }

    /**
     * A cover photo has an address that anybody who knows it can open. Once no book shows it
     * any more (the book was deleted, or got another cover), it is taken off the storage, unless an
     * earlier version of the library shows it: that one can be brought back, and with its pictures.
     * [before] is the document the account held until this save and [showed] what else went into it, [saved] what it holds now.
     * Only pictures of the account's own folder are touched, and one that will not go is
     * left: the save has happened, and a picture is no reason to call it failed.
     */
    private suspend fun removeCoversNobodyShows(api: ServerApi, before: String?, showed: List<BackupPayload>, saved: BackupPayload) {
        val config = config ?: return
        val mine = config.coverAddress(settings.current().userId + "/")
        val shown = saved.books.mapTo(HashSet()) { it.coverUrl }
        // Most accounts have no photo of their own. Whether the address of one is in it shows before the document is taken apart.
        val agreed = before?.takeIf { mine in it }?.let(::readBase)
        val unseen = (listOfNotNull(agreed) + showed).flatMap { it.books }.map { it.coverUrl }.filter { it.startsWith(mine) && it !in shown }.map { it.removePrefix(mine) }.distinct()
        if (unseen.isEmpty()) return
        // A server that cannot say what its earlier versions show keeps them all.
        val kept = quietly { api.coversShown() } ?: return
        unseen.filter { it !in kept }.forEach { name -> quietly { api.deleteCover(config.coverAddress("").let { all -> (mine + name).removePrefix(all) }) } }
    }

    /**
     * Once a week the folder of the account is looked through for pictures that neither the library nor an earlier version of it
     * shows: a version that showed them is no longer kept, say. One goes when it was like that the week before as well. So a picture
     * another device has just put there, whose book is still on its way, is safe.
     */
    private suspend fun tidyPictures(api: ServerApi) {
        val marks = settings.marks()
        val day = today()
        if (marks.schema < SyncAnswer.SAVES_IN_PARTS || day - marks.picturesDay in 0 until TIDY_DAYS) return
        val me = settings.current().userId
        quietly {
            val shown = api.coversShown()
            val idle = api.listCovers(me).filterTo(HashSet()) { it !in shown }
            val gone = idle.filter { it in marks.idlePictures }
            gone.forEach { name -> quietly { api.deleteCover("$me/$name") } }
            settings.setIdlePictures(idle - gone.toSet(), day)
        }
    }

    /** Takes over the library of the account, unless the one here has changed since it was looked at ([seen]). Returns how this device stands with it. */
    private suspend fun adopt(theirs: BackupPayload, revision: Long, seen: BackupManager.Seen): String? {
        // What is here now, as this app writes it, is what later changes are measured against.
        val (library, at) = replace(theirs, seen)
        agreeOn(Document(library), revision)
        return at
    }

    private fun BackupPayload.isEmpty(): Boolean = books.isEmpty() && shelves.isEmpty() && quotes.isEmpty() && goals.isEmpty()

    /** What the friends of this account were last handed out. It stands next to the document of the library. */
    private val sharedFile = File(baseFile.path + ".shared")

    /** Writes a document so that there is always a whole one: under another name first, and that one takes its place once it is on the disk. False when there was no room for it. */
    private fun writeWhole(file: File, document: String): Boolean =
        runCatching {
            val fresh = File(file.path + ".new")
            FileOutputStream(fresh).use { out ->
                out.write(document.toByteArray())
                out.fd.sync()
            }
            fresh.renameTo(file) || (file.delete() && fresh.renameTo(file))
        }.getOrDefault(false)

    private fun readTree(file: File): JsonObject? = runCatching { Json.parseToJsonElement(file.readText()) as? JsonObject }.getOrNull()

    private fun loadBase(): BackupPayload? = runCatching { baseFile.readText() }.getOrNull()?.let(::readBase)

    private fun readBase(document: String): BackupPayload? = runCatching { ShareCodec.decodeVault(Json.parseToJsonElement(document)) }.getOrNull()

    /** Covers of friends that could not be fetched. They are not asked for again until the app is started anew. */
    private val outOfReach = ConcurrentHashMap.newKeySet<String>()

    /** Photos the server does not take, one that is too heavy for instance, and the account whose folder is full. Both are tried once more when the app is started the next time. */
    private val refusedPictures = ConcurrentHashMap.newKeySet<String>()
    @Volatile private var fullFor: String? = null

    /** Friends the reader removed or blocked while a look was on its way. What it brings of them is not taken in. And those who were added: it does not know them yet. */
    private val removedWhile = ConcurrentHashMap.newKeySet<String>()
    private val addedWhile = ConcurrentHashMap.newKeySet<String>()

    /** The last answer was older than what the reader did in the meantime, so not all of it was taken in. And the token this look goes by. Both belong to whoever holds [mutex]. */
    private var missed = false
    private var lookingWith = ""

    /**
     * Takes in what the server said and has the reader told right away: whatever goes wrong further down, they have heard it, and
     * it will not be news again. The two belong together also when the look is called off at this very moment.
     */
    private suspend fun takeAndTell(answer: SyncAnswer, first: Boolean, asked: Int): SyncResult.Done = withContext(NonCancellable) {
        take(answer, first, asked).also { if (it.tells) announce(it) }
    }

    /** The books that should be back by now. A reminder is given once per loan and day it was due on. Another day is another reminder. */
    private suspend fun dueNow(loans: List<Loan>): List<Loan> {
        val day = today()
        return loans.filter { it.dueBy(day) && it.dueSaid != it.dueOn }.onEach { db.social().markDueSaid(it.id) }
    }

    /** [asked] is how many [steps] the reader had taken when the server was asked. */
    private suspend fun take(answer: SyncAnswer, first: Boolean, asked: Int): SyncResult.Done {
        // Whoever is a friend through the server on this device already, before anything of this answer is taken in.
        val seen = db.social().onlineFriends().mapTo(HashSet()) { it.id }
        var libraries = 0
        for (entry in answer.libraries) {
            if (entry.owner in removedWhile) continue
            if (entry.patches != null) {
                // What changed on a shelf this device has. Should that not come out as it stands there, all of it comes with the next look.
                val understood = social.update(entry.owner, entry.patches, entry.holds)
                db.social().markOnline(entry.owner, if (understood) entry.at else 0)
                if (understood) libraries++
                continue
            }
            val envelope = entry.payload?.let(ShareCodec::decodeElement) ?: continue
            // A library counts only for the person the server says it came from.
            if (envelope.library?.ownerId != entry.owner) continue
            if (social.import(envelope, fromServer = true) is ImportResult.LibraryImported) {
                db.social().markOnline(entry.owner, entry.at)
                libraries++
            }
        }

        val (before, friends, loans) = account.withLock {
            // Friends without a library yet still show up, and friends who left disappear.
            val friends = answer.friends.filter { it.id !in removedWhile }
            val serverIds = friends.map { it.id }.toSet() + addedWhile
            friends.forEach { meetFriend(it.id, it.name, it.since) }
            // Also those who left while nobody was signed in here. Only a shelf that came as a file is this phone's own.
            db.social().throughServer().filter { it.id !in serverIds }.forEach { db.social().deleteFriend(it.id) }

            // The loans are what the server says, no more and no less. What only this phone
            // knows about one (that it reminded of the day) stays with it. Unless the reader took a step
            // while this was on its way: then it is older than what is here, and the next look says the rest.
            missed = steps.get() != asked
            val before = db.social().loans().associateBy { it.id }
            val loans = if (missed) before.values.toList() else answer.loans.map { it.copy(dueSaid = before[it.id]?.dueSaid) }
            if (loans.toSet() != before.values.toSet()) {
                db.withTransaction {
                    db.social().clearLoans()
                    db.social().upsertLoans(loans)
                }
            }
            // Whom the reader blocked is what the server says as well, and so is the friend code.
            if (!missed && answer.blocked.toSet() != db.social().blocked().toSet()) {
                db.withTransaction {
                    db.social().clearBlocked()
                    db.social().upsertBlocked(answer.blocked)
                }
            }
            if (!missed && answer.code.isNotBlank() && answer.code != settings.current().friendCode) settings.setFriendCode(answer.code)
            Triple(before, friends, loans)
        }
        val news = if (first) emptyList() else loans
            .filter { !it.byMe && it.updatedAt > (before[it.id]?.updatedAt ?: 0) }
            .map { LoanNews(it, LoanRules.news(it, before[it.id])) }
        // What was said about a loan is no longer so once the reader has taken the next step themselves, here or on
        // another device, and when there is no such loan any more.
        val current = loans.associateBy { it.id }
        val answered = if (first) emptyList() else before.values.filter { was -> current[was.id].let { it == null || (it.byMe && it.updatedAt > was.updatedAt) } }.map { it.id }
        // A reminder goes when the book is back, and when the reader says that they gave it back.
        val back = before.values.filter { was ->
            val loan = current[was.id]
            was.state.out && (loan?.state?.out != true || (was.stillDue != null && loan.dueOn != null && loan.stillDue == null))
        }.map { it.id }
        val due = dueNow(loans)
        // Somebody who typed in the reader's code is a friend at once, and nobody asked the reader.
        // So they are told, once: from now on this device knows the friend. Whoever typed in a
        // code themselves needs no telling, and the first look at an account is quiet as with loans.
        val joined = if (first) emptyList() else friends.filter { it.joined && it.id !in seen }

        // Reports wait for whoever runs the server, and nobody else hears of them. More of them than at
        // the last look is news, also at the first look: that is how things stand. Those that were
        // dealt with are forgotten, so that the next one is news again.
        val waiting = answer.reports ?: 0
        val known = settings.current().reports
        if (waiting != known) settings.setReports(waiting)
        val reports = if (waiting == known) null else waiting.takeIf { it > known } ?: 0
        return SyncResult.Done(news, due, libraries, joined, reports, answered, back)
    }

    /** Somebody is a friend through the server. They are on the page also before anything of their shelf is here. */
    private suspend fun meetFriend(id: String, name: String, since: Long) {
        if (db.social().getFriend(id) != null) return db.social().setSince(id, since)
        db.social().upsertFriend(Friend(id = id, name = name.ifBlank { "?" }, sharedAt = 0, importedAt = now(), includesStatus = false, includesRatings = false, online = true, since = since))
    }

    /** Brings the books in line with the loans (see [LoanBooks]). True when a book had to change. */
    private suspend fun followLoans(): Boolean {
        val loans = db.social().loans()
        if (loans.isEmpty()) return false
        val shared = loans.filter { !it.lender && it.state.out }.mapNotNull { db.social().findFriendBook(it.peerId, it.bookId) }
        // Read and written in one go, so that nothing the reader does to a book falls in between.
        return db.withTransaction {
            val changed = LoanBooks.follow(db.books().all(), loans, shared, now(), server = config?.url.orEmpty())
            changed.forEach { book -> if (db.books().get(book.id) == null) db.books().insert(book) else db.books().update(book) }
            changed.isNotEmpty()
        }
    }

    /** Gives books the last day of a reading that an older app finished (see [finishedElsewhere]). True when there was one. */
    private suspend fun mendLastDays(): Boolean = db.withTransaction {
        val mended = db.books().endingBeforeTheyBegin().mapNotNull { book -> book.finishedElsewhere { Dates.dayOf(it) }.takeIf { it != book } }
        db.books().updateAll(mended)
        mended.isNotEmpty()
    }

    // ---- loans ----

    /**
     * Asks a friend for one of the books on their shelf. Returns null when the question
     * is with them, otherwise the reason it is not: "taken" when the book went to somebody
     * else in the meantime, "network", or what else the server said. Without [look] it returns as soon as
     * the server has answered, and a [sync] has to follow: friends are to hear of it, and one may be on its way.
     */
    suspend fun loanAsk(book: FriendBook, note: String, look: Boolean = true): String? = withContext(work) {
        safely<String?>({ it }) { loanStep(look) { api -> api.loanAsk(book, note.trim()) } }
    }

    /**
     * Takes one step of a loan (see [LoanRules.actions] for which are open). [due] goes with
     * a yes and with another day: the epoch day the book is wanted back by, or null for no
     * fixed date. Returns null when it is done, otherwise the reason it is not: "not_allowed"
     * when the loan has moved on in the meantime, in which case the loans were fetched again
     * and show where it stands. [look] as with [loanAsk].
     */
    suspend fun loanAct(loanId: String, action: LoanAction, due: Long? = null, reason: String = "", look: Boolean = true): String? = withContext(work) {
        safely<String?>({ it }) { loanStep(look, putAway = action == LoanAction.HIDE) { api -> api.loanAct(loanId, action, due, reason.trim()) } }
    }

    private suspend fun loanStep(look: Boolean, putAway: Boolean = false, step: suspend (ServerApi) -> Loan): String? {
        val config = config ?: return NO_SERVER
        val failed = try {
            val me = settings.current().userId
            val token = tokenNow() ?: return "signed_out"
            val loan = step(ServerApi(config, poster, token))
            // The screens show the step at once, before the rest has caught up. So do the books: a loan that is put away is gone
            // from here, and nothing would free its book any more if the sync below did not get through.
            val mine = takeIn(me) {
                steps.incrementAndGet()
                db.social().upsertLoans(listOf(loan.copy(dueSaid = db.social().getLoan(loan.id)?.dueSaid)))
                followLoans()
                if (putAway) db.social().deleteLoan(loan.id)
            }
            if (mine) announce(SyncResult.Done(answered = listOf(loan.id), back = if (loan.state.out && loan.stillDue == loan.dueOn) emptyList() else listOf(loan.id)))
            null
        } catch (e: Exception) {
            reasonOf(e)
        }
        // The books follow the loan, and what friends may ask for changes with it. After a
        // refusal too: the loan is not where this device thought it was.
        if (look && failed != NETWORK) sync()
        return failed
    }

    // ---- friends ----

    /**
     * Connects with the owner of [code]. Returns their name, or the reason it did not work. Without [look] it returns as soon as the
     * server has answered: the friend is on the page then, and their shelf comes with the [sync] that has to follow.
     */
    suspend fun addFriend(code: String, look: Boolean = true): Result<String> = withContext(work) {
        safely({ Result.failure(ServerException(it, 0)) }) { addFriendNow(code, look) }
    }

    private suspend fun addFriendNow(code: String, look: Boolean): Result<String> {
        val config = config ?: return Result.failure(ServerException(NO_SERVER, 0))
        return try {
            val me = settings.current().userId
            val token = tokenNow() ?: return Result.failure(ServerException("signed_out", 0))
            val friend = ServerApi(config, poster, token).addFriend(code)
            takeIn(me) {
                removedWhile -= friend.id
                addedWhile += friend.id
                if (db.social().getFriend(friend.id)?.online != true) meetFriend(friend.id, friend.name, now())
            }
            if (look) sync()
            Result.success(friend.name)
        } catch (e: Exception) {
            Result.failure(e as? ServerException ?: ServerException(reasonOf(e), 0))
        }
    }

    /** Ends the friendship, on the server too when it lives there. Returns null when it is done, otherwise the reason it is not. What the loans say then comes with the next [sync]. */
    suspend fun removeFriend(id: String): String? = withContext(work) { safely<String?>({ it }) { removeFriendNow(id) } }

    private suspend fun removeFriendNow(id: String): String? {
        val friend = db.social().getFriend(id) ?: return null
        val config = config
        if (friend.online && config != null && settings.current().signedIn) {
            val token = tokenNow() ?: return "signed_out"
            ServerApi(config, poster, token).removeFriend(id)
        }
        // A look that is on its way may have been answered before this.
        account.withLock {
            removedWhile += id
            addedWhile -= id
            db.social().deleteFriend(id)
        }
        return null
    }

    /**
     * Blocks somebody the reader has to do with: a friend, or the other side of a loan. The friendship
     * ends for both, neither can come back by a code, and nothing the other one writes is shown any
     * more. Their shelf goes from this device like that of a friend who is removed, and the reader gets
     * a new friend code. Returns null when it is done, otherwise the reason it is not. What the loans
     * with them say from now on comes with the next [sync], which nobody has to wait for.
     */
    suspend fun block(id: String, name: String): String? = withContext(work) { safely<String?>({ it }) { blockNow(id, name) } }

    private suspend fun blockNow(id: String, name: String): String? {
        val config = config ?: return NO_SERVER
        val me = settings.current().userId
        val token = tokenNow() ?: return "signed_out"
        val code = ServerApi(config, poster, token).block(id)
        takeIn(me) {
            steps.incrementAndGet()
            if (code.isNotBlank()) settings.setFriendCode(code)
            removedWhile += id
            addedWhile -= id
            db.withTransaction {
                db.social().deleteFriend(id)
                db.social().upsertBlocked(listOf(Blocked(id, name, now())))
            }
        }
        return null
    }

    /** Takes a block back. They are no friends again by that. Returns null when it is done, otherwise the reason it is not. */
    suspend fun unblock(id: String): String? = withContext(work) { safely<String?>({ it }) { unblockNow(id) } }

    private suspend fun unblockNow(id: String): String? {
        val config = config ?: return NO_SERVER
        val me = settings.current().userId
        val token = tokenNow() ?: return "signed_out"
        ServerApi(config, poster, token).unblock(id)
        takeIn(me) {
            steps.incrementAndGet()
            db.social().deleteBlocked(id)
        }
        return null
    }

    /** Hands a report to whoever runs the server. Returns null when it is with them, otherwise the reason it is not. */
    suspend fun report(report: Report): String? = withContext(work) { safely<String?>({ it }) { reportNow(report) } }

    private suspend fun reportNow(report: Report): String? {
        val config = config ?: return NO_SERVER
        val token = tokenNow() ?: return "signed_out"
        ServerApi(config, poster, token).report(report.copy(words = report.words.trim()))
        return null
    }

    /** Replaces my friend code, so the old one stops working. Returns null when it is done, otherwise the reason it is not. */
    suspend fun newCode(): String? = withContext(work) { safely<String?>({ it }) { newCodeNow() } }

    private suspend fun newCodeNow(): String? {
        val config = config ?: return NO_SERVER
        val me = settings.current().userId
        val token = tokenNow() ?: return "signed_out"
        val code = ServerApi(config, poster, token).newCode()
        takeIn(me) {
            steps.incrementAndGet()
            settings.setFriendCode(code)
        }
        return null
    }

    /**
     * Once a day the app says hello to its server. A free Supabase project is paused when
     * its database sees no activity for a week, and this is that activity. Nothing about
     * the user is sent, and it happens whether or not anybody is signed in. Somebody who
     * is signed in is brought up to date as well. Without [ask] not where that would end in
     * the question which library counts.
     */
    suspend fun dailyCheck(ask: Boolean = true): SyncResult = withContext(work) { safely({ SyncResult.Failed(it) }) { dailyCheckNow(ask) } }

    private suspend fun dailyCheckNow(ask: Boolean): SyncResult {
        val config = config ?: return SyncResult.Off
        val day = today()
        if (settings.current().lastPingDay != day) {
            try {
                ServerApi(config, poster).ping()
                settings.setLastPingDay(day)
            } catch (e: Exception) {
                // No connection right now. The next start of the app or the next run in the background tries again.
                reasonOf(e)
            }
        }
        // Nobody is there to say which library counts, or they want to say it later. To ask again would fetch the whole library each time.
        if (!ask && settings.marks().undecided) return SyncResult.Off
        val result = sync()
        if (result is SyncResult.Done) mutex.withLock { token()?.let { tidyPictures(ServerApi(config, poster, it)) } }
        return result
    }

    private fun fingerprint(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    companion object {
        const val NETWORK = "network"
        const val NO_SERVER = "no_server"

        /** The library on the account is one this version cannot read. Nothing is written until an update can. */
        const val UNREADABLE = "unreadable"

        /** Earlier versions cannot be brought back while the account and this device still have to be told which library counts. */
        const val NOT_IN_STEP = "not_in_step"

        /** The account and this device both hold books, and the reader has not said yet which count. Until then nothing is kept in step. */
        const val CHOOSE = "choose"

        /** The library that was to be replaced could not be put aside first. So it was not replaced. */
        const val NOT_PUT_ASIDE = "not_put_aside"

        /** The library, or the shelf for friends, is larger than the server takes. */
        const val TOO_LARGE = "too_large"

        /** The phone is full. */
        const val NO_ROOM = "no_room"

        /** Every device that is open looks once a minute. What happened within two of them another one may not have known. */
        private const val TWO_LOOKS_MS = 120_000L
        private const val BAD_REQUEST = "bad_request"

        /** Something went wrong that nobody foresaw. The step is given up, the app goes on. */
        const val UNEXPECTED = "unexpected"

        /** What a server answers that is asked too often. */
        private const val TOO_MANY = 429

        /** A shelf for friends of more than this leaves the texts from the backs of the books out. The server takes 4,000,000 bytes. */
        private const val SHELF_MOST = 3_600_000

        /** How old the written down time of the last look may get while nothing is new. */
        private const val WRITTEN_DOWN_MS = 10 * 60_000L

        /** So often the folder with the pictures is looked through. */
        private const val TIDY_DAYS = 7L

        /** In the document of the library on this device: which revision of the account it is. And when it was saved, which is in every one. */
        private const val REVISION = "revision"
        private const val MOMENT = "exportedAt"

        /** The lists of a library, as [BackupPayload] has them, and the one of a shelf for friends. */
        private val LISTS = setOf("books", "shelves", "links", "quotes", "sessions", "notes", "goals", "purchases", "ornaments")
        private val SHELF_LISTS = setOf("books")

        /** What a picture may be called. It comes from an address, and becomes a file. */
        private val CoverName = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,120}")

        /** How often a step is started over when the library, here or on the account, changed under it. */
        private const val TRIES = 4
    }
}
