package ch.schmidtbit.shelfmark.data.repo

import androidx.room.withTransaction
import ch.schmidtbit.shelfmark.data.db.AppDatabase
import ch.schmidtbit.shelfmark.data.model.Blocked
import ch.schmidtbit.shelfmark.data.model.Friend
import ch.schmidtbit.shelfmark.data.model.FriendBook
import ch.schmidtbit.shelfmark.data.model.FriendWithCount
import ch.schmidtbit.shelfmark.data.model.Loan
import ch.schmidtbit.shelfmark.data.share.DocumentPatch
import ch.schmidtbit.shelfmark.data.share.Envelope
import ch.schmidtbit.shelfmark.data.share.ShareCodec
import ch.schmidtbit.shelfmark.data.share.SharedLibrary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/** What happened when a Shelfmark file was opened. */
sealed interface ImportResult {
    data class LibraryImported(val friendId: String, val name: String, val bookCount: Int) : ImportResult
    data class BackupFound(val envelope: Envelope) : ImportResult
    data class Rejected(val reason: RejectReason) : ImportResult
}

enum class RejectReason {
    NOT_SHELFMARK, OWN_LIBRARY, NEWER_VERSION, OLD_REQUEST,

    /** A library file of somebody whose shelf comes through the server. */
    CONNECTED_FRIEND,
}

/** Friends' shared libraries, and the loans between friends as the server last told them. */
class SocialRepository(private val db: AppDatabase, private val settings: SettingsRepository) {
    val friends: Flow<List<FriendWithCount>> = db.social().observeFriends()

    /** Every loan I am part of and have not put away, the newest question first. */
    val loans: Flow<List<Loan>> = db.social().observeLoans()

    /** How many loans wait for a tap of mine: an answer, or confirming that a book changed hands. */
    val waitingLoans: Flow<Int> = loans.map { all -> all.count { it.waitsForMe } }.distinctUntilChanged()

    /** Whom the reader has blocked, as the server last said it. */
    val blocked: Flow<List<Blocked>> = db.social().observeBlocked()

    fun friend(id: String): Flow<Friend?> = db.social().observeFriend(id)
    fun friendBooks(id: String): Flow<List<FriendBook>> = db.social().observeFriendBooks(id)
    suspend fun getFriendBook(localId: Long): FriendBook? = db.social().getFriendBook(localId)

    /** Snapshot of my library for friends. */
    suspend fun exportLibrary(includeStatus: Boolean, includeRatings: Boolean): Envelope {
        val userId = settings.ensureUserId()
        val name = settings.current().profileName
        val library = ShareCodec.buildLibrary(
            ownerId = userId,
            ownerName = name,
            books = db.books().all(),
            shelves = db.shelves().all(),
            links = db.shelves().allLinks(),
            includeStatus = includeStatus,
            includeRatings = includeRatings,
            // A book that is promised to somebody is taken, though it still stands on my shelf.
            held = db.social().loans().filter { it.lender && it.state.holdsBook }.mapTo(HashSet()) { it.bookId },
        )
        return Envelope(type = Envelope.TYPE_LIBRARY, library = library)
    }

    suspend fun import(text: String): ImportResult {
        val envelope = ShareCodec.decode(text) ?: return ImportResult.Rejected(RejectReason.NOT_SHELFMARK)
        return import(envelope)
    }

    /**
     * Takes in what a Shelfmark file or the server brought. [fromServer] says that the server
     * handed it over, which vouches for whose library it is. A file vouches for nothing:
     * anybody can write any id into one.
     */
    suspend fun import(envelope: Envelope, fromServer: Boolean = false): ImportResult {
        if (envelope.v > Envelope.VERSION) return ImportResult.Rejected(RejectReason.NEWER_VERSION)
        val me = settings.ensureUserId()
        envelope.library?.let { library ->
            // Every version writes who it belongs to. Without that there is nobody to open the shelf of.
            if (library.ownerId.isBlank()) return ImportResult.Rejected(RejectReason.NOT_SHELFMARK)
            if (library.ownerId == me) return ImportResult.Rejected(RejectReason.OWN_LIBRARY)
            // The shelf of a friend who is connected through the server is what the server says.
            // A file with their id would put other books on it, and loans are asked from that shelf.
            if (!fromServer && db.social().getFriend(library.ownerId)?.online == true) return ImportResult.Rejected(RejectReason.CONNECTED_FRIEND)
            val friend = ShareCodec.toFriend(library)
            val books = ShareCodec.toFriendBooks(library)
            db.withTransaction {
                // Replacing the friend row cascades to the old snapshot of their books.
                // Whether the friend is connected through the server, and since when, is not part of a library and stays. A shelf out of a file is
                // the reader's own from here on: it is not for the server to take it away again because it does not name that friend any more.
                val before = db.social().getFriend(friend.id)
                db.social().upsertFriend(friend.copy(online = before?.online ?: false, serverAt = before?.serverAt ?: 0, since = if (fromServer) before?.since ?: 0 else 0))
                db.social().clearFriendBooks(friend.id)
                db.social().insertFriendBooks(books)
            }
            return ImportResult.LibraryImported(friend.id, friend.name, books.size)
        }
        if (envelope.backup != null) return ImportResult.BackupFound(envelope)
        // A borrow request or its answer, written by a version from before the loans.
        if (envelope.type in Envelope.OLD_REQUEST_TYPES) return ImportResult.Rejected(RejectReason.OLD_REQUEST)
        return ImportResult.Rejected(RejectReason.NOT_SHELFMARK)
    }

    /**
     * Puts [patches], one after the other, onto the shelf of a friend that is here already: what changed in it since this device
     * last had it, as the server handed it out. False, and nothing of it is kept, when something in them cannot be read or the
     * shelf does not have as many books afterwards as the server says ([holds]).
     */
    suspend fun update(friendId: String, patches: List<DocumentPatch>, holds: Map<String, Int>): Boolean = try {
        db.withTransaction {
            var friend = db.social().getFriend(friendId) ?: throw NotUnderstood()
            for (patch in patches) {
                fun ids(list: JsonElement?) = (list as? JsonArray).orEmpty().map { (it as? JsonPrimitive)?.longOrNull ?: throw NotUnderstood() }
                ids(patch.gone[BOOKS]).chunked(AT_ONCE).forEach { db.social().deleteFriendBooks(friendId, it) }
                val books = patch.set[BOOKS]?.let { ShareCodec.sharedBooks(it) ?: throw NotUnderstood() }.orEmpty()
                val rows = ShareCodec.toFriendBooks(SharedLibrary(friendId, friend.name, 0, friend.includesStatus, friend.includesRatings, books))
                // A book keeps its row, so whoever has it open goes on reading.
                val known = HashMap<Long, Long>()
                rows.map { it.remoteId }.chunked(AT_ONCE).forEach { some -> db.social().rowsOf(friendId, some).forEach { known[it.remoteId] = it.localId } }
                db.social().updateFriendBooks(rows.mapNotNull { row -> known[row.remoteId]?.let { row.copy(localId = it) } })
                db.social().insertFriendBooks(rows.filter { it.remoteId !in known })
                fun field(name: String) = (patch.rest[name] as? JsonPrimitive)?.content
                friend = friend.copy(
                    name = field("ownerName")?.ifBlank { "?" } ?: friend.name,
                    sharedAt = field("createdAt")?.toLongOrNull() ?: friend.sharedAt,
                    includesStatus = field("includesStatus")?.toBooleanStrictOrNull() ?: friend.includesStatus,
                    includesRatings = field("includesRatings")?.toBooleanStrictOrNull() ?: friend.includesRatings,
                )
            }
            if (db.social().countFriendBooks(friendId) != (holds[BOOKS] ?: 0)) throw NotUnderstood()
            db.social().updateFriend(friend.copy(importedAt = System.currentTimeMillis()))
            true
        }
    } catch (e: NotUnderstood) {
        false
    }

    /** Leaves the transaction without keeping what it wrote. */
    private class NotUnderstood : Exception()

    private companion object {
        const val BOOKS = "books"

        /** So many ids fit into one question to the database on every phone. */
        const val AT_ONCE = 500
    }

    suspend fun deleteFriend(id: String) = db.social().deleteFriend(id)
    suspend fun getFriend(id: String): Friend? = db.social().getFriend(id)
}
