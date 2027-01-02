package ch.schmidtbit.shelfmark.data.repo

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import ch.schmidtbit.shelfmark.data.share.VaultPrefs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.UUID

/** How the library is drawn: covers on shelf boards, spines side by side, or a plain list. */
enum class ViewMode { COVERS, SPINES, LIST }

enum class SortOrder { ADDED, TITLE, AUTHOR, RATING }

data class Settings(
    /** "system" follows the phone (Ember in the dark, Paper in the light), otherwise a theme key. */
    val theme: String = THEME_SYSTEM,
    val viewMode: ViewMode = ViewMode.COVERS,
    val sort: SortOrder = SortOrder.ADDED,
    val profileName: String = "",
    /** Stable random id that identifies this library to friends. Empty until first needed. */
    val userId: String = "",
    val shareStatus: Boolean = true,
    val shareRatings: Boolean = true,
    /** Reading speed in minutes per page, used to estimate the time left in a book. */
    val minutesPerPage: Float = DEFAULT_SPEED,
    /** The first-run introduction has been seen. */
    val onboarded: Boolean = false,
    val timer: TimerState? = null,
    /** Themes the user built from four colours. Selected with the key "custom:" plus the id. */
    val customThemes: List<CustomTheme> = emptyList(),
    /** Gentle movement on the shelf: flickering candles, drifting dust, books settling in. */
    val motion: Boolean = true,
    /** In the spine view, books being read stand with their cover to the front. */
    val faceOutReading: Boolean = false,
    /** Fairy lights and snow in the festive season. Outside it this changes nothing. */
    val festive: Boolean = true,
    /**
     * The wall behind the shelves, a key of ui.theme.Wall, or "" for the wall the theme comes
     * with. Kept as it came: a key from a newer app is written back unchanged and means "".
     */
    val wallpaper: String = "",
    /** The kind of wall behind the shelves, or "" for the wallpaper with the willow. */
    val wall: String = "",
    /** What a friend types in to connect with me. Known once signed in. */
    val friendCode: String = "",
    /** The sign-in: a short-lived token for the server, and the one that gets a new one. Empty when signed out. */
    val accessToken: String = "",
    val refreshToken: String = "",
    /** When the access token stops working, in seconds since 1970. */
    val tokenExpiresAt: Long = 0,
    val accountEmail: String = "",
    /** The name the server was last told. */
    val helloName: String? = null,
    /** Fingerprint of the shared library the server has. */
    val publishedHash: String = "",
    /** Revision of the library on the server that this device last brought itself in step with. 0: never. */
    val vaultRevision: Long = 0,
    /** Fingerprint of the library as it was at that moment, to notice changes made here since. */
    val vaultHash: String = "",
    val lastSyncAt: Long = 0,
    /** This device has looked at the loans of the account before, so a change to one can be told from one that was always there. */
    val loansSeen: Boolean = false,
    /**
     * How many reports were waiting when the server was last asked: only whoever runs it is told. It
     * is also how many they have been told of, so that only more of them is news.
     */
    val reports: Int = 0,
    /** Epoch day of the last daily check that keeps the server awake. */
    val lastPingDay: Long = 0,
    /**
     * The sign-in on this device ended without the reader ending it (the server would not
     * renew it). The shelf says so until the reader puts the notice away or signs in again:
     * what changes here from now on stays here, and nobody should find that out by chance.
     */
    val signedOutNotice: Boolean = false,
    /**
     * Android was asked for the permission to show notifications and said no without showing
     * its question, as it does once somebody declined twice. From then on only the system
     * settings switch them on, and the app offers the way there instead of asking in vain.
     */
    val notifyNoDialog: Boolean = false,
    /** How often the card of the shelf has looked out of the index by itself, to show that it can be pulled. It is about this phone, not about the account. */
    val cardPeeks: Int = 0,
    /** Books for adults are among the hits of a search: whoever has this phone in hand said to be 18. It never travels to another device, and signing out takes it back. */
    val adultBooks: Boolean = false,
) {
    val signedIn: Boolean get() = refreshToken.isNotBlank()

    /** The settings that belong to the person and travel with the account. */
    fun vaultPrefs(): VaultPrefs =
        VaultPrefs(profileName, shareStatus, shareRatings, minutesPerPage, theme, customThemes, viewMode.name, sort.name, motion, faceOutReading, festive, wallpaper, wall)

    companion object {
        const val THEME_SYSTEM = "system"
        const val DEFAULT_SPEED = 1.5f
    }
}

/**
 * A theme made by the user. Colours are ARGB integers. [wallpaper] is the wall it comes with,
 * a key of ui.theme.Wall, or "" for the default of a light or a dark theme.
 */
@Serializable
data class CustomTheme(
    val id: String,
    val name: String,
    val background: Int,
    val card: Int,
    val accent: Int,
    val text: Int,
    val wallpaper: String = "",
) {
    val key: String get() = PREFIX + id

    companion object {
        const val PREFIX = "custom:"
    }
}

/** A running or paused reading timer. It survives closing the app. */
data class TimerState(
    val bookId: Long,
    /** Set while running: when the current run began (epoch ms). */
    val runningSince: Long?,
    /** Seconds collected in earlier runs, before pauses. */
    val accumulatedSeconds: Long,
    val startedAt: Long,
    val startPage: Int,
) {
    fun elapsedSeconds(now: Long = System.currentTimeMillis()): Long =
        accumulatedSeconds + (runningSince?.let { ((now - it) / 1000).coerceAtLeast(0) } ?: 0)

    val running: Boolean get() = runningSince != null
}

/**
 * What the sync writes down for itself. Nobody else has to hear of it, so it is no part of [Settings]: those are
 * watched by every page, and these change with many a look at the server.
 */
data class SyncMarks(
    /** How this device stood at the end of the last look that left nothing undone (see ServerSync.standing). Empty when one has to look closely. */
    val settled: String = "",
    /** The tag of the last answer that was taken in completely. */
    val tag: String = "",
    /** What the server can do, as it said itself. 0 until it has. */
    val schema: Int = 0,
    /** When the shelf this device last handed out for friends was published, by the clock of the server. */
    val sharedAt: Long = 0,
    /** When the newest one was published, by whichever device, as the answer with the [tag] said it. */
    val sharedThere: Long = 0,
    /** The shelf this device handed out last is not handed out once more, should another one come after it: it was already, or another device had done it. */
    val sharedTwice: Boolean = false,
    /** Fingerprints of what the server would not take because it is too large. The same thing is not sent again. */
    val refused: Set<String> = emptySet(),
    /** Pictures in the folder of the account that nothing showed when it was last looked through, and the day that was. */
    val idlePictures: Set<String> = emptySet(),
    val picturesDay: Long = 0,
    /** The account and this device both hold books, and nobody has said yet which count. */
    val undecided: Boolean = false,
)

/**
 * What becomes of a settings file that cannot be read: it begins anew. Without this every look at the settings
 * fails, and the app closes at every start, with a library in it that nothing is wrong with. The reader signs in again.
 */
val unreadableSettings = ReplaceFileCorruptionHandler { emptyPreferences() }

class SettingsRepository(private val store: DataStore<Preferences>) {
    val settings: Flow<Settings> = store.data.map(::read).distinctUntilChanged()

    suspend fun marks(): SyncMarks = store.data.first().let { p ->
        SyncMarks(
            p[SETTLED].orEmpty(), p[SYNC_TAG].orEmpty(), p[SERVER_SCHEMA] ?: 0, p[SHARED_AT] ?: 0, p[SHARED_THERE] ?: 0, p[SHARED_TWICE] ?: false, p[REFUSED].orEmpty(), p[IDLE_PICTURES].orEmpty(), p[PICTURES_DAY] ?: 0,
            p[UNDECIDED] ?: false,
        )
    }

    /** The server took [what] for too large. So it is not sent again as long as it is the same. */
    suspend fun setRefused(what: String) { store.edit { p -> p[REFUSED] = (p[REFUSED].orEmpty().toList().takeLast(3) + what).toSet() } }

    /** The server is not the one it was: nothing of what it said about itself counts any more. */
    suspend fun forgetServer() { store.edit { p -> listOf(SETTLED, SYNC_TAG).forEach { p.remove(it) }; p.remove(SERVER_SCHEMA) } }

    suspend fun setUndecided() { store.edit { p -> p[UNDECIDED] = true } }

    suspend fun setIdlePictures(names: Set<String>, day: Long) { store.edit { p -> p[IDLE_PICTURES] = names; p[PICTURES_DAY] = day } }

    private fun read(p: Preferences): Settings =
        Settings(
            theme = p[THEME] ?: Settings.THEME_SYSTEM,
            viewMode = p[VIEW].toEnum(ViewMode.COVERS),
            sort = p[SORT].toEnum(SortOrder.ADDED),
            profileName = p[NAME].orEmpty(),
            userId = p[USER_ID].orEmpty(),
            shareStatus = p[SHARE_STATUS] ?: true,
            shareRatings = p[SHARE_RATINGS] ?: true,
            minutesPerPage = speed(p[SPEED] ?: Settings.DEFAULT_SPEED),
            onboarded = p[ONBOARDED] ?: false,
            timer = p[TIMER_BOOK]?.let { bookId ->
                TimerState(
                    bookId = bookId,
                    runningSince = p[TIMER_SINCE]?.takeIf { it > 0 },
                    accumulatedSeconds = p[TIMER_ACC] ?: 0,
                    startedAt = p[TIMER_STARTED] ?: 0,
                    startPage = p[TIMER_PAGE] ?: 0,
                )
            },
            customThemes = decodeThemes(p[CUSTOM_THEMES]),
            motion = p[MOTION] ?: true,
            faceOutReading = p[FACE_OUT_READING] ?: false,
            festive = p[FESTIVE] ?: true,
            wallpaper = p[WALLPAPER].orEmpty(),
            wall = p[WALL].orEmpty(),
            friendCode = p[FRIEND_CODE].orEmpty(),
            accessToken = p[ACCESS_TOKEN].orEmpty(),
            refreshToken = p[REFRESH_TOKEN].orEmpty(),
            tokenExpiresAt = p[TOKEN_EXPIRES] ?: 0,
            accountEmail = p[ACCOUNT_EMAIL].orEmpty(),
            helloName = p[HELLO_NAME],
            publishedHash = p[PUBLISHED_HASH].orEmpty(),
            vaultRevision = p[VAULT_REVISION] ?: 0,
            vaultHash = p[VAULT_HASH].orEmpty(),
            lastSyncAt = p[LAST_SYNC] ?: 0,
            loansSeen = p[LOANS_SEEN] ?: false,
            reports = p[REPORTS] ?: 0,
            lastPingDay = p[LAST_PING] ?: 0,
            signedOutNotice = p[SIGNED_OUT_NOTICE] ?: false,
            notifyNoDialog = p[NOTIFY_NO_DIALOG] ?: false,
            cardPeeks = p[CARD_PEEKS] ?: 0,
            adultBooks = p[ADULT_BOOKS] ?: false,
        )

    suspend fun current(): Settings = settings.first()

    /** Returns the profile id, creating it on first use. */
    suspend fun ensureUserId(): String {
        var id = ""
        store.edit { p ->
            id = p[USER_ID].orEmpty().ifBlank { UUID.randomUUID().toString() }
            p[USER_ID] = id
        }
        return id
    }

    suspend fun setMotion(value: Boolean) { store.edit { it[MOTION] = value } }
    suspend fun setFaceOutReading(value: Boolean) { store.edit { it[FACE_OUT_READING] = value } }
    suspend fun setFestive(value: Boolean) { store.edit { it[FESTIVE] = value } }

    /** The wall behind the shelves, by its key, or "" for the wall of the theme. */
    suspend fun setWallpaper(key: String) { store.edit { it[WALLPAPER] = key } }

    /** The kind of wall behind the shelves, by its key. */
    suspend fun setWall(key: String) { store.edit { it[WALL] = key } }

    /**
     * Stores a sign-in. With [userId] given (a fresh sign-in, not a renewed token) the
     * account becomes who this library belongs to, and everything this device remembered
     * about the server is forgotten, because it was about somebody else or nobody.
     */
    suspend fun setSession(accessToken: String, refreshToken: String, expiresAt: Long, email: String, userId: String? = null) {
        store.edit { p ->
            p[ACCESS_TOKEN] = accessToken
            p[REFRESH_TOKEN] = refreshToken
            p[TOKEN_EXPIRES] = expiresAt
            if (email.isNotBlank()) p[ACCOUNT_EMAIL] = email
            // Signed in again: whatever was said about being signed out is over.
            if (refreshToken.isNotBlank()) p.remove(SIGNED_OUT_NOTICE)
            if (userId != null) {
                p[USER_ID] = userId
                listOf(FRIEND_CODE, HELLO_NAME, PUBLISHED_HASH, VAULT_HASH, LAST_SYNC, SETTLED, SYNC_TAG, SHARED_AT, SHARED_TWICE, REFUSED, IDLE_PICTURES, PICTURES_DAY, UNDECIDED).forEach { p.remove(it) }
                p.remove(VAULT_REVISION)
                p.remove(LOANS_SEEN)
                p.remove(REPORTS)
            }
        }
    }

    /**
     * Signs out on this device. The library stays, and so does the memory of which account
     * it was in step with: signing in to the same account again simply carries on.
     */
    suspend fun clearSession() {
        store.edit { p ->
            listOf(ACCESS_TOKEN, REFRESH_TOKEN, ACCOUNT_EMAIL, FRIEND_CODE, HELLO_NAME, PUBLISHED_HASH, SETTLED, SYNC_TAG, SHARED_AT, SHARED_TWICE).forEach { p.remove(it) }
            listOf(TOKEN_EXPIRES, LAST_SYNC).forEach { p.remove(it) }
            p.remove(LOANS_SEEN)
            p.remove(REPORTS)
            // The next reader at this phone may be younger.
            p.remove(ADULT_BOOKS)
        }
    }

    suspend fun setHello(name: String, code: String) {
        store.edit { p ->
            p[HELLO_NAME] = name
            p[FRIEND_CODE] = code
        }
    }

    suspend fun setVault(revision: Long, hash: String) {
        store.edit { p ->
            p[VAULT_REVISION] = revision
            p[VAULT_HASH] = hash
            listOf(SETTLED, SYNC_TAG, UNDECIDED).forEach { p.remove(it) }
        }
    }

    /** The library on this device is another one than the account knows it to be. They meet as if for the first time. */
    suspend fun forgetVault() {
        store.edit { p ->
            listOf(PUBLISHED_HASH, VAULT_HASH, SETTLED, SYNC_TAG, SHARED_AT, REFUSED, UNDECIDED).forEach { p.remove(it) }
            p.remove(VAULT_REVISION)
            p.remove(LOANS_SEEN)
        }
    }

    /** Whether books for adults are among the hits of a search. Only after somebody said to be 18. */
    suspend fun setAdultBooks(shown: Boolean) {
        store.edit { p -> if (shown) p[ADULT_BOOKS] = true else p.remove(ADULT_BOOKS) }
    }

    /** The card of the shelf has looked out of the index once more. */
    suspend fun countCardPeek() {
        store.edit { p -> p[CARD_PEEKS] = (p[CARD_PEEKS] ?: 0) + 1 }
    }

    /** Remembers, or forgets, that Android no longer shows its question about notifications. */
    suspend fun setNotifyNoDialog(gone: Boolean) {
        store.edit { p -> if (gone) p[NOTIFY_NO_DIALOG] = true else p.remove(NOTIFY_NO_DIALOG) }
    }

    /** Says, or stops saying, that the sign-in on this device ended by itself. */
    suspend fun setSignedOutNotice(shown: Boolean) {
        store.edit { p -> if (shown) p[SIGNED_OUT_NOTICE] = true else p.remove(SIGNED_OUT_NOTICE) }
    }

    /**
     * Takes over the settings that travel with the account. With [onlyIf] given, only while
     * they are still what they were when that was read: a setting the reader changed in the
     * meantime is not run over. Returns the settings as they stand afterwards, or null
     * when they had changed and nothing was written.
     */
    suspend fun applyPrefs(prefs: VaultPrefs, onlyIf: VaultPrefs? = null): VaultPrefs? {
        var applied: VaultPrefs? = null
        store.edit { p ->
            if (onlyIf != null && read(p).vaultPrefs() != onlyIf) return@edit
            p[NAME] = prefs.profileName
            p[SHARE_STATUS] = prefs.shareStatus
            p[SHARE_RATINGS] = prefs.shareRatings
            p[SPEED] = speed(prefs.minutesPerPage)
            p[THEME] = prefs.theme
            p[CUSTOM_THEMES] = themeJson.encodeToString(ListSerializer(CustomTheme.serializer()), prefs.customThemes)
            // Words this app does not know (from a newer one, say) leave things as they are.
            enumValues<ViewMode>().firstOrNull { it.name == prefs.viewMode }?.let { p[VIEW] = it.name }
            enumValues<SortOrder>().firstOrNull { it.name == prefs.sort }?.let { p[SORT] = it.name }
            p[MOTION] = prefs.motion
            p[FACE_OUT_READING] = prefs.faceOutReading
            p[FESTIVE] = prefs.festive
            p[WALLPAPER] = prefs.wallpaper
            p[WALL] = prefs.wall
            applied = read(p).vaultPrefs()
        }
        return applied
    }

    suspend fun setFriendCode(code: String) { store.edit { it[FRIEND_CODE] = code } }
    suspend fun setPublished(hash: String, at: Long, twice: Boolean = false) { store.edit { it[PUBLISHED_HASH] = hash; it[SHARED_AT] = at; it[SHARED_TWICE] = twice } }

    /**
     * A look at the server went through. [settled] is how this device stood when it had nothing left to tell, or empty when
     * something was left. [tag], [schema] and [shared] are what the answer said.
     */
    suspend fun setLooked(at: Long, settled: String, tag: String = "", schema: Int = 0, shared: Long = 0) {
        store.edit { p ->
            p[LAST_SYNC] = at
            if (settled.isEmpty()) p.remove(SETTLED) else p[SETTLED] = settled
            if (tag.isEmpty()) p.remove(SYNC_TAG) else p[SYNC_TAG] = tag
            p[SERVER_SCHEMA] = schema
            p[SHARED_THERE] = shared
        }
    }

    suspend fun setLoansSeen() { store.edit { it[LOANS_SEEN] = true } }
    suspend fun setReports(waiting: Int) { store.edit { p -> if (waiting > 0) p[REPORTS] = waiting else p.remove(REPORTS) } }
    suspend fun setLastPingDay(day: Long) { store.edit { it[LAST_PING] = day } }

    suspend fun setTheme(key: String) { store.edit { it[THEME] = key } }
    suspend fun setViewMode(value: ViewMode) { store.edit { it[VIEW] = value.name } }
    suspend fun setSort(value: SortOrder) { store.edit { it[SORT] = value.name } }
    suspend fun setProfileName(value: String) { store.edit { it[NAME] = value.trim() } }
    suspend fun setShareOptions(status: Boolean, ratings: Boolean) {
        store.edit {
            it[SHARE_STATUS] = status
            it[SHARE_RATINGS] = ratings
        }
    }
    suspend fun setMinutesPerPage(value: Float) { store.edit { it[SPEED] = speed(value) } }

    // A speed that is no number (from a damaged file, say) is the speed nobody has set.
    private fun speed(value: Float): Float = (value.takeIf { it.isFinite() } ?: Settings.DEFAULT_SPEED).coerceIn(0.3f, 10f)
    suspend fun setOnboarded() { store.edit { it[ONBOARDED] = true } }

    /** Adds the theme, or replaces the one with the same id. */
    suspend fun saveCustomTheme(theme: CustomTheme) {
        store.edit { p ->
            val themes = decodeThemes(p[CUSTOM_THEMES]).filter { it.id != theme.id } + theme
            p[CUSTOM_THEMES] = themeJson.encodeToString(ListSerializer(CustomTheme.serializer()), themes)
        }
    }

    suspend fun deleteCustomTheme(id: String) {
        store.edit { p ->
            val themes = decodeThemes(p[CUSTOM_THEMES]).filter { it.id != id }
            p[CUSTOM_THEMES] = themeJson.encodeToString(ListSerializer(CustomTheme.serializer()), themes)
            if (p[THEME] == CustomTheme.PREFIX + id) p[THEME] = Settings.THEME_SYSTEM
        }
    }

    /** Stops the timer of a book that is gone, unless another one is being timed by now. */
    suspend fun stopTimerOf(bookId: Long) {
        if (current().timer?.bookId == bookId) setTimer(null)
    }

    suspend fun setTimer(timer: TimerState?) {
        store.edit { p ->
            if (timer == null) {
                listOf(TIMER_BOOK, TIMER_SINCE, TIMER_ACC, TIMER_STARTED).forEach { p.remove(it) }
                p.remove(TIMER_PAGE)
            } else {
                p[TIMER_BOOK] = timer.bookId
                p[TIMER_SINCE] = timer.runningSince ?: 0
                p[TIMER_ACC] = timer.accumulatedSeconds
                p[TIMER_STARTED] = timer.startedAt
                p[TIMER_PAGE] = timer.startPage
            }
        }
    }

    private fun decodeThemes(text: String?): List<CustomTheme> =
        text?.let { runCatching { themeJson.decodeFromString(ListSerializer(CustomTheme.serializer()), it) }.getOrNull() }.orEmpty()

    private inline fun <reified T : Enum<T>> String?.toEnum(default: T): T =
        this?.let { name -> enumValues<T>().firstOrNull { it.name == name } } ?: default

    private companion object {
        val THEME = stringPreferencesKey("theme")
        val VIEW = stringPreferencesKey("view_mode")
        val SORT = stringPreferencesKey("sort")
        val NAME = stringPreferencesKey("profile_name")
        val USER_ID = stringPreferencesKey("user_id")
        val SHARE_STATUS = booleanPreferencesKey("share_status")
        val SHARE_RATINGS = booleanPreferencesKey("share_ratings")
        val SPEED = floatPreferencesKey("minutes_per_page")
        val ONBOARDED = booleanPreferencesKey("onboarded")
        val TIMER_BOOK = longPreferencesKey("timer_book")
        val TIMER_SINCE = longPreferencesKey("timer_since")
        val TIMER_ACC = longPreferencesKey("timer_accumulated")
        val TIMER_STARTED = longPreferencesKey("timer_started")
        val TIMER_PAGE = intPreferencesKey("timer_page")
        val CUSTOM_THEMES = stringPreferencesKey("custom_themes")
        val MOTION = booleanPreferencesKey("motion")
        val FACE_OUT_READING = booleanPreferencesKey("face_out_reading")
        val FESTIVE = booleanPreferencesKey("festive")
        val WALLPAPER = stringPreferencesKey("wallpaper")
        val WALL = stringPreferencesKey("wall")
        val FRIEND_CODE = stringPreferencesKey("friend_code")
        val ACCESS_TOKEN = stringPreferencesKey("access_token")
        val REFRESH_TOKEN = stringPreferencesKey("refresh_token")
        val TOKEN_EXPIRES = longPreferencesKey("token_expires_at")
        val ACCOUNT_EMAIL = stringPreferencesKey("account_email")
        val HELLO_NAME = stringPreferencesKey("hello_name")
        val PUBLISHED_HASH = stringPreferencesKey("published_hash")
        val VAULT_REVISION = longPreferencesKey("vault_revision")
        val VAULT_HASH = stringPreferencesKey("vault_hash")
        val LAST_SYNC = longPreferencesKey("last_sync")
        val SETTLED = stringPreferencesKey("settled")
        val SYNC_TAG = stringPreferencesKey("sync_tag")
        val SERVER_SCHEMA = intPreferencesKey("server_schema")
        val SHARED_AT = longPreferencesKey("shared_at")
        val SHARED_TWICE = booleanPreferencesKey("shared_twice")
        val SHARED_THERE = longPreferencesKey("shared_there")
        val REFUSED = stringSetPreferencesKey("refused")
        val IDLE_PICTURES = stringSetPreferencesKey("idle_pictures")
        val PICTURES_DAY = longPreferencesKey("pictures_day")
        val UNDECIDED = booleanPreferencesKey("undecided")
        val LOANS_SEEN = booleanPreferencesKey("loans_seen")
        val REPORTS = intPreferencesKey("reports_waiting")
        val LAST_PING = longPreferencesKey("last_ping_day")
        val SIGNED_OUT_NOTICE = booleanPreferencesKey("signed_out_notice")
        val NOTIFY_NO_DIALOG = booleanPreferencesKey("notify_no_dialog")
        val CARD_PEEKS = intPreferencesKey("card_peeks")
        val ADULT_BOOKS = booleanPreferencesKey("adult_books")
        val themeJson = Json { ignoreUnknownKeys = true }
    }
}
