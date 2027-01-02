package ch.schmidtbit.shelfmark

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import ch.schmidtbit.shelfmark.data.cart.CartStore
import ch.schmidtbit.shelfmark.data.cart.ShelfCheck
import ch.schmidtbit.shelfmark.data.cart.shelvedBook
import ch.schmidtbit.shelfmark.data.db.AppDatabase
import ch.schmidtbit.shelfmark.data.remote.BookLookup
import ch.schmidtbit.shelfmark.data.remote.CoverFinder
import ch.schmidtbit.shelfmark.data.remote.ITunesApi
import ch.schmidtbit.shelfmark.data.remote.ImageProbe
import ch.schmidtbit.shelfmark.data.remote.LobidApi
import ch.schmidtbit.shelfmark.data.remote.OkHttpImageProbe
import ch.schmidtbit.shelfmark.data.remote.SruCatalogue
import ch.schmidtbit.shelfmark.data.remote.GoogleBooksApi
import ch.schmidtbit.shelfmark.data.remote.OkHttpFetcher
import ch.schmidtbit.shelfmark.data.remote.OpenLibraryApi
import ch.schmidtbit.shelfmark.data.remote.RemoteBook
import ch.schmidtbit.shelfmark.data.repo.BackupManager
import ch.schmidtbit.shelfmark.data.repo.CoverStore
import ch.schmidtbit.shelfmark.data.repo.LibraryRepository
import ch.schmidtbit.shelfmark.data.repo.ServerSync
import ch.schmidtbit.shelfmark.data.repo.SyncResult
import ch.schmidtbit.shelfmark.data.server.HttpPoster
import ch.schmidtbit.shelfmark.data.server.LazyPoster
import ch.schmidtbit.shelfmark.data.server.OkHttpPoster
import ch.schmidtbit.shelfmark.data.server.ServerConfig
import ch.schmidtbit.shelfmark.data.repo.SettingsRepository
import ch.schmidtbit.shelfmark.data.repo.SocialRepository
import ch.schmidtbit.shelfmark.data.repo.unreadableSettings
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.ui.ImportController
import ch.schmidtbit.shelfmark.util.Dates
import ch.schmidtbit.shelfmark.work.Notifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger
import ch.schmidtbit.shelfmark.data.repo.Keep

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings", corruptionHandler = unreadableSettings)

/** Hand-rolled dependency container. One instance lives in [ShelfmarkApp]. */
@OptIn(FlowPreview::class)
class AppContainer(
    context: Context,
    val database: AppDatabase = AppDatabase.create(context),
    lookupOverride: BookLookup? = null,
    settingsStore: DataStore<Preferences>? = null,
    private val coverProbeOverride: ImageProbe? = null,
    /** The server this build talks to. Tests pass their own, a real build takes it from the build settings. */
    serverConfig: ServerConfig? = ServerConfig.of(BuildConfig.SERVER_URL, BuildConfig.SERVER_KEY),
    serverPoster: HttpPoster? = null,
    /** Where the website is published, if the build knows. */
    websiteUrl: String = BuildConfig.WEBSITE_URL,
    /** Where the book cart is kept. On a phone a file next to the database, in a test wherever it likes. */
    cartFile: java.io.File? = null,
    /** Whether the app may show around the first times it comes up (see Root.kt). Only a real phone has somebody to show it to. */
    val showsAround: Boolean = false,
    /** The reader's calendar day, for what depends on the time of year. A test names a day of its own. */
    private val calendar: () -> java.time.LocalDate = { java.time.LocalDate.now() },
) {
    private val appContext = context.applicationContext

    /** The address of the website without a slash at the end, or empty. */
    val website: String = websiteUrl.trim().trimEnd('/').takeIf { it.startsWith("http") }.orEmpty()

    val settings = SettingsRepository(settingsStore ?: appContext.dataStore)
    val covers = CoverStore(appContext)
    val library = LibraryRepository(database, covers)
    val social = SocialRepository(database, settings)
    val backup = BackupManager(database, covers)

    /** Takes in the files and texts that come from outside. It is the app's and not the screen's: a phone that is turned makes a new one of those. */
    val importer by lazy { ImportController(this, appContext) }

    /** Today, in the reader's own calendar. */
    fun calendarDay(): java.time.LocalDate = calendar()

    /** The book cart: books found and waiting to be shelved. Kept on this phone only. */
    val cart = CartStore(cartFile ?: java.io.File(appContext.filesDir, "cart.json"))

    val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    val lookup: BookLookup by lazy {
        lookupOverride ?: run {
            val fetcher = OkHttpFetcher(httpClient)
            // Ordered by how much a hit is worth: full records with covers first,
            // then the library catalogues that fill in what those do not know.
            BookLookup(
                listOf(
                    OpenLibraryApi(fetcher),
                    // Without a key of its own Google answers some of the time. The other catalogues cover the rest.
                    GoogleBooksApi(fetcher) { "" },
                    ITunesApi(fetcher),
                    LobidApi(fetcher),
                    SruCatalogue.dnb(fetcher),
                    SruCatalogue.k10plus(fetcher),
                    SruCatalogue.swisscovery(fetcher),
                ),
            )
        }
    }

    /** How the server is reached: with every kind of call, a picture as well as a question. */
    val poster: HttpPoster = serverPoster ?: LazyPoster { OkHttpPoster(httpClient) }

    /** Where a library is put aside before the reader's choice replaces it as a whole. */
    val replacedDir = java.io.File(appContext.filesDir, "replaced")

    /** The account: one library on every device and on the website, and friends. Does nothing until somebody signs in. */
    val server = ServerSync(
        db = database,
        settings = settings,
        social = social,
        backup = backup,
        covers = covers,
        config = serverConfig,
        poster = poster,
        baseFile = java.io.File(appContext.filesDir, "vault_base.json"),
        anew = AppDatabase.anew(appContext),
        replacedDir = replacedDir,
        website = website,
        // Whoever looked at the server (the screen, a tap, the check in the background),
        // what a friend did to a loan is said in one place.
        announce = { Notifier.announce(appContext, it) },
    )

    /** What was last asked of the user about an account and a device that both hold books. */
    val choice = MutableStateFlow<SyncResult.Choose?>(null)

    val coverFinder: CoverFinder by lazy { CoverFinder(lookup, coverProbeOverride ?: OkHttpImageProbe(httpClient)) }

    /** Somebody has just signed in. The form they did it in is gone by the time their account has answered: the page that is open then asks what is to be asked. */
    val justSignedIn = MutableStateFlow(false)

    /** Something that was to be saved was not. For whatever screen is open to say so. */
    val problems = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /**
     * Scope for writes started from the UI. It outlives any screen, so a save is not
     * cut short when the user navigates away right after tapping the button.
     */
    val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate +
            // Work that goes on behind the screens has nobody to report to. What it trips over
            // is written down, and the app stays open with everything the reader was doing.
            // Most of it writes what somebody has just typed or tapped, so they are told that it did not work.
            CoroutineExceptionHandler { _, problem ->
                runCatching { android.util.Log.e("Shelfmark", "Work in the background failed", problem) }
                problems.tryEmit(Unit)
            },
    )

    fun launch(block: suspend CoroutineScope.() -> Unit): Job = scope.launch(block = block)

    // How many jobs are running that change many books in a row, and a sign for when one of them ends.
    private val bulkJobs = MutableStateFlow(0)
    private val bulkEnded = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /**
     * Runs a job that changes many books one after the other (an import, the search for
     * covers). The library goes to the account once when it is through, not after every
     * book: each time would send the whole library again.
     */
    suspend fun <T> bulk(job: suspend () -> T): T {
        bulkJobs.update { it + 1 }
        try {
            return job()
        } finally {
            bulkJobs.update { it - 1 }
            bulkEnded.tryEmit(Unit)
        }
    }

    init {
        // A change to the library goes to the account a few seconds after the last one, so that
        // the website and other devices see it without anybody pressing a button.
        if (serverConfig != null) {
            scope.launch {
                merge(
                    database.invalidationTracker.createFlow("books", "shelves", "book_shelf", "quotes", "sessions", "notes", "goals", "purchases", "ornaments", emitInitialState = false).map { },
                    settings.settings.map { it.vaultPrefs() }.distinctUntilChanged().drop(1).map { },
                    bulkEnded,
                ).debounce(AUTO_SYNC_MS).collect {
                    // One sync that goes wrong must not be the last one that is tried.
                    try {
                        if (bulkJobs.value == 0 && !later && settings.current().signedIn) remember(server.sync())
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        android.util.Log.w("Shelfmark", "The sync after a change failed", e)
                    }
                }
            }
        }
    }

    /**
     * The reader was asked which library counts and has put the answer off. They are left in peace until they ask for a sync
     * themselves, sign in again or start the app anew: the same question once a minute is no "later".
     */
    @Volatile private var later = false

    init {
        // Once the app is up and nobody waits for it any more, and only where somebody uses it.
        if (showsAround) scope.launch {
            delay(CLEAR_MS)
            withContext(Dispatchers.IO) { library.clearCovers(cart.cart.value.items.map { it.book.coverPath }) }
        }
    }

    /** Whether Android has taken a damaged library away and the reader does not know yet. */
    suspend fun libraryWasDamaged(): Boolean = withContext(Dispatchers.IO) {
        // That turns out when it is opened.
        database.changes().library()
        AppDatabase.damaged(appContext).exists()
    }

    suspend fun damageIsKnown() { withContext(Dispatchers.IO) { AppDatabase.damaged(appContext).delete() } }

    /** The reader has said which library counts, and that is being done. */
    @Volatile private var answering = false

    /** Keeps a question the sync could not answer by itself, for the screen to ask. */
    fun remember(result: SyncResult): SyncResult {
        if (result is SyncResult.Choose && !later && !answering) choice.value = result
        return result
    }

    /** The answer to that question. A look that was on its way may still end with it while this waits for its turn, and nobody is asked twice. */
    suspend fun choose(keep: Keep): SyncResult {
        choice.value = null
        answering = true
        val result = try {
            server.choose(keep)
        } finally {
            answering = false
        }
        return remember(result)
    }

    /** The question which library counts is put off. */
    fun decideLater() {
        later = true
        choice.value = null
    }

    /** The reader wants to be brought up to date now, and is asked what has to be asked for that. */
    suspend fun syncNow(): SyncResult {
        later = false
        return refreshFriends(force = true)
    }

    init {
        // Somebody signs in: whatever was put off before was about somebody else.
        scope.launch { settings.settings.map { it.signedIn }.distinctUntilChanged().collect { later = false } }
    }

    private var lastRefresh = 0L

    /**
     * Looks for news from friends and does the daily check-in. It holds back when it ran
     * within the last minute, unless [force] is set.
     */
    suspend fun refreshFriends(force: Boolean = false): SyncResult {
        val now = android.os.SystemClock.elapsedRealtime()
        if (!force && lastRefresh != 0L && now - lastRefresh < WATCH_MS) return SyncResult.Off
        lastRefresh = now
        return try {
            remember(server.dailyCheck(ask = !later))
        } catch (e: CancellationException) {
            // Called off in the middle, because the app was left: whoever comes back does not wait for the rest of the minute.
            lastRefresh = 0
            throw e
        } catch (e: Exception) {
            // The look once a minute goes on, whatever one of them ran into.
            SyncResult.Failed(ServerSync.UNEXPECTED)
        }
    }

    /**
     * Asks the server for news once a minute, for as long as the caller lets it run. A loan
     * takes two people tapping in turn, and neither should have to leave the app and come
     * back to see that the other one did. The screen starts this when the app comes to the
     * front and cancels it when the app leaves: in the background nothing is asked, that is
     * what the daily check is for.
     */
    suspend fun watchServer() {
        if (!server.available) return
        while (true) {
            // Coming to the front again and again (a rotation, a glance at another app) does not ask more often.
            val wait = lastRefresh + WATCH_MS - android.os.SystemClock.elapsedRealtime()
            if (lastRefresh != 0L && wait > 0) delay(wait)
            refreshFriends(force = true)
        }
    }

    /** How far the search for missing covers has come: (books checked, books to check), or null when idle. */
    val coverJob = MutableStateFlow<Pair<Int, Int>?>(null)

    /** Looks for a cover for a freshly added book that came without one. Runs in the background. */
    fun findCoverLater(bookId: Long) {
        launch {
            val url = coverFor(bookId) ?: return@launch
            library.coverFound(bookId, url)
        }
    }

    /**
     * The same for books that were added together. What is found is written ten at a time, so
     * that it does not reach the account with a sync for each book.
     */
    fun findCoversLater(bookIds: List<Long>) {
        if (bookIds.isEmpty()) return
        launch {
            // Piece by piece: for many books this takes minutes, and whoever leaves the app in between keeps what was found until then.
            bookIds.chunked(COVERS_A_SAVE).forEach { some ->
                val found = coroutineScope { some.map { id -> async { coverTurn.withPermit { coverFor(id) }?.let { id to it } } }.awaitAll() }.filterNotNull()
                if (found.isNotEmpty()) bulk {
                    found.forEach { (id, url) -> library.coverFound(id, url) }
                }
            }
        }
    }

    /** Several covers are looked for at a time, but few enough that no catalogue is asked more than a handful of things at once. */
    private val coverTurn = Semaphore(COVERS_AT_ONCE)

    /** The cover the catalogues offer for a book that has none, or null. */
    private suspend fun coverFor(bookId: Long): String? {
        val book = library.getBook(bookId) ?: return null
        if (book.coverUrl.isNotBlank() || book.coverPath.isNotBlank()) return null
        return bestCover(book)
    }

    /** What the catalogues have for it. A book for adults gets no cover unless such books are wanted. */
    private suspend fun bestCover(book: Book): String? =
        runCatching { coverFinder.best(book.title, book.authors, book.isbn, Locale.getDefault().language.ifBlank { "en" }, settings.current().adultBooks) }.getOrNull()

    // One shelving at a time: a second tap must not shelve the same books twice.
    private val shelving = Mutex()

    /**
     * Shelves the book cart: every book on it goes onto the shelf as adding it alone would
     * put it there, with its own settings or those for all, except the books that stand on
     * the shelf already and are not wanted twice. It is one job, so the account gets the new
     * books with one sync. The books that were on the cart leave it, those left out as well.
     * Returns how many books went onto the shelf.
     */
    suspend fun shelveCart(): Int = shelving.withLock {
        val loaded = cart.cart.value
        if (loaded.items.isEmpty()) return@withLock 0
        val today = Dates.today()
        val ids = bulk {
            val check = ShelfCheck(library.allBooks())
            library.addBooks(
                check.toShelve(loaded).map { item ->
                    val settings = loaded.settingsOf(item)
                    shelvedBook(item.book, settings, today) to settings.listIds
                },
            )
        }
        // A book put on the cart while this ran stays there.
        val shelved = loaded.items.mapTo(HashSet()) { it.key }
        cart.change { now -> now.copy(items = now.items.filter { it.key !in shelved }) }
        findCoversLater(ids)
        ids.size
    }

    /** When the catalogues were last asked for the cover of a book, by its number. Only for the order in which [findMissingCovers] goes through the books. */
    private val coversAskedFor by lazy { context.getSharedPreferences("covers_asked_for", Context.MODE_PRIVATE) }

    /** Goes through every book without a cover, e.g. after importing a list from another app. */
    fun findMissingCovers() {
        if (coverJob.value != null) return
        // Taken at once, so that a second tap does not start a second search.
        coverJob.value = 0 to 0
        launch {
            try {
                bulk {
                    // A search over a long list ends with the app. The next one goes on where that was, and comes last to the books nobody had a cover of.
                    val books = library.booksWithoutCover().sortedBy { coversAskedFor.getLong(it.id.toString(), 0) }
                    coverJob.value = 0 to books.size
                    val done = AtomicInteger()
                    coroutineScope {
                        books.forEach { book ->
                            coverTurn.acquire()
                            launch {
                                try {
                                    val url = bestCover(book)
                                    if (url != null) library.coverFound(book.id, url)
                                    coversAskedFor.edit().putLong(book.id.toString(), System.currentTimeMillis()).apply()
                                } finally {
                                    coverTurn.release()
                                }
                                coverJob.value = done.incrementAndGet() to books.size
                            }
                        }
                    }
                }
            } finally {
                coverJob.value = null
            }
        }
    }

    /** Hands a book from the scanner or the search to the edit form without squeezing it through a route. */
    var draft: Book? = null

    /** Text shared into the app from elsewhere, waiting to become a quote. */
    var pendingQuoteText: String? = null

    /** The last catalogue hit the user looked at, kept for the preview sheet across rotation. */
    var lastPreview: RemoteBook? = null

    companion object {
        /** So many books are looked for side by side. */
        private const val COVERS_AT_ONCE = 4
        private const val WATCH_MS = 60_000L

        /** So many covers are looked for before what was found is written down. */
        private const val COVERS_A_SAVE = 10

        /** How long after the start pictures that nothing shows are cleared away. */
        private const val CLEAR_MS = 30_000L

        /** How long after the last change the library goes to the account. */
        const val AUTO_SYNC_MS = 4_000L
    }
}
