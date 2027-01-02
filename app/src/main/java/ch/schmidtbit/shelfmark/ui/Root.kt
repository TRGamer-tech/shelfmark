package ch.schmidtbit.shelfmark.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import ch.schmidtbit.shelfmark.AppContainer
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.repo.ImportResult
import ch.schmidtbit.shelfmark.data.repo.Keep
import ch.schmidtbit.shelfmark.data.repo.RejectReason
import ch.schmidtbit.shelfmark.data.repo.SyncResult
import ch.schmidtbit.shelfmark.data.repo.TimerState
import ch.schmidtbit.shelfmark.ui.add.CartIcon
import ch.schmidtbit.shelfmark.ui.add.CartScreen
import ch.schmidtbit.shelfmark.ui.add.ScanScreen
import ch.schmidtbit.shelfmark.ui.add.SearchScreen
import ch.schmidtbit.shelfmark.ui.components.DiscardDialog
import ch.schmidtbit.shelfmark.ui.components.LocalFestive
import ch.schmidtbit.shelfmark.ui.components.LocalMotion
import ch.schmidtbit.shelfmark.ui.components.systemAnimationsOff
import ch.schmidtbit.shelfmark.ui.detail.BookScreen
import ch.schmidtbit.shelfmark.ui.detail.TimerScreen
import ch.schmidtbit.shelfmark.ui.detail.formatClock
import ch.schmidtbit.shelfmark.ui.edit.EditScreen
import ch.schmidtbit.shelfmark.ui.friends.ChooseLibraryDialog
import ch.schmidtbit.shelfmark.ui.friends.FriendLibraryScreen
import ch.schmidtbit.shelfmark.ui.friends.FriendsScreen
import ch.schmidtbit.shelfmark.ui.friends.LoansScreen
import ch.schmidtbit.shelfmark.ui.friends.serverProblemRes
import ch.schmidtbit.shelfmark.ui.library.DecorateView
import ch.schmidtbit.shelfmark.ui.library.LibraryScreen
import ch.schmidtbit.shelfmark.ui.library.PANEL_WIDTH
import ch.schmidtbit.shelfmark.ui.library.decorateSheetHeight
import ch.schmidtbit.shelfmark.ui.library.decoratesBeside
import ch.schmidtbit.shelfmark.ui.library.libraryViewModel
import ch.schmidtbit.shelfmark.ui.lists.ListsScreen
import ch.schmidtbit.shelfmark.ui.nav.BookRoute
import ch.schmidtbit.shelfmark.ui.nav.CalendarRoute
import ch.schmidtbit.shelfmark.ui.nav.CartRoute
import ch.schmidtbit.shelfmark.ui.nav.EditRoute
import ch.schmidtbit.shelfmark.ui.nav.FriendRoute
import ch.schmidtbit.shelfmark.ui.nav.FriendsRoute
import ch.schmidtbit.shelfmark.ui.nav.GoalsRoute
import ch.schmidtbit.shelfmark.ui.nav.LibraryRoute
import ch.schmidtbit.shelfmark.ui.nav.ListsRoute
import ch.schmidtbit.shelfmark.ui.nav.LoansRoute
import ch.schmidtbit.shelfmark.ui.nav.MilestonesRoute
import ch.schmidtbit.shelfmark.ui.nav.QuoteRoute
import ch.schmidtbit.shelfmark.ui.nav.QuotesRoute
import ch.schmidtbit.shelfmark.ui.nav.RecapRoute
import ch.schmidtbit.shelfmark.ui.nav.ScanRoute
import ch.schmidtbit.shelfmark.ui.nav.SearchRoute
import ch.schmidtbit.shelfmark.ui.nav.SettingsRoute
import ch.schmidtbit.shelfmark.ui.nav.StatsRoute
import ch.schmidtbit.shelfmark.ui.nav.TimerRoute
import ch.schmidtbit.shelfmark.ui.paper.AtTheSides
import ch.schmidtbit.shelfmark.ui.paper.CardHeading
import ch.schmidtbit.shelfmark.ui.paper.CardIndex
import ch.schmidtbit.shelfmark.ui.paper.CardLine
import ch.schmidtbit.shelfmark.ui.paper.INDEX_HIGH
import ch.schmidtbit.shelfmark.ui.paper.IndexCardSlot
import ch.schmidtbit.shelfmark.ui.paper.IndexTab
import ch.schmidtbit.shelfmark.ui.paper.LocalIndexCard
import ch.schmidtbit.shelfmark.ui.paper.LocalStrip
import ch.schmidtbit.shelfmark.ui.paper.LocalUnderneath
import ch.schmidtbit.shelfmark.ui.paper.PaperDialog
import ch.schmidtbit.shelfmark.ui.paper.PulledCard
import ch.schmidtbit.shelfmark.ui.paper.STRIP_ABOVE
import ch.schmidtbit.shelfmark.ui.paper.STRIP_ALONE
import ch.schmidtbit.shelfmark.ui.paper.TabColour
import ch.schmidtbit.shelfmark.ui.paper.TimerStrip
import ch.schmidtbit.shelfmark.ui.paper.TurningPages
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.rememberCardState
import ch.schmidtbit.shelfmark.ui.quotes.QuoteEditScreen
import ch.schmidtbit.shelfmark.ui.quotes.QuotesScreen
import ch.schmidtbit.shelfmark.ui.settings.SettingsScreen
import ch.schmidtbit.shelfmark.ui.stats.CalendarScreen
import ch.schmidtbit.shelfmark.ui.stats.GoalsScreen
import ch.schmidtbit.shelfmark.ui.stats.MilestonesScreen
import ch.schmidtbit.shelfmark.ui.stats.RecapScreen
import ch.schmidtbit.shelfmark.ui.stats.StatsScreen
import ch.schmidtbit.shelfmark.ui.theme.ShelfmarkTheme
import ch.schmidtbit.shelfmark.util.FestiveSeason
import ch.schmidtbit.shelfmark.work.Notifier
import kotlin.reflect.KClass
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

private const val TRANSITION_MS = 180

private data class TopTab(val route: Any, val type: KClass<*>, val label: Int, val icon: ImageVector, val colour: TabColour, val tag: String)

private val TopTabs = listOf(
    TopTab(LibraryRoute, LibraryRoute::class, R.string.tab_library, Icons.AutoMirrored.Rounded.MenuBook, TabColour.CREAM, "tabLibrary"),
    TopTab(ListsRoute, ListsRoute::class, R.string.tab_lists, Icons.Rounded.Bookmarks, TabColour.SAGE, "tabLists"),
    TopTab(StatsRoute, StatsRoute::class, R.string.tab_stats, Icons.Rounded.BarChart, TabColour.BLUE, "tabStats"),
    TopTab(QuotesRoute, QuotesRoute::class, R.string.tab_quotes, Icons.Rounded.FormatQuote, TabColour.OCHRE, "tabQuotes"),
    TopTab(FriendsRoute, FriendsRoute::class, R.string.tab_friends, Icons.Rounded.Group, TabColour.ROSE, "tabFriends"),
)

/** So often the card of the shelf looks out by itself, so high, and so long after the app came up. */
private const val PEEKS = 2
private val PEEK_HIGH = 40.dp
private const val PEEK_AFTER_MS = 1400L

/** What stands at the lower edge of a page. */
private enum class Edge {
    /** The card index of the app: the page is one of the five main ones. */
    INDEX,

    /** An index of its own. */
    OWN_INDEX,

    /** Nothing, but a strip of paper while a book is being timed. */
    FREE,

    /** Not even that: the page is about the timing itself, or needs all of its lower edge. */
    CLOSED,
}

/** The whole app: theme, first-run introduction, then the card index and all pages. */
@Composable
fun ShelfmarkRoot(container: AppContainer, incoming: MutableStateFlow<Intent?>) {
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
    val current = settings ?: return
    val importer = container.importer
    // What could not be saved is said, whatever page is open: whoever typed it takes it for done otherwise.
    val context = LocalContext.current
    LaunchedEffect(Unit) { container.problems.collect { Toast.makeText(context, R.string.save_failed, Toast.LENGTH_LONG).show() } }
    // The festive season is decided from the calendar day: an app left open over 6 January packs the lights away by itself.
    val day = rememberToday(container::calendarDay)
    val festive = day.takeIf { current.festive && FestiveSeason.contains(it) }
    CompositionLocalProvider(LocalContainer provides container, LocalImporter provides importer) {
        ShelfmarkTheme(current.theme, current.customThemes, current.wallpaper, current.wall) {
            // Movement is the user's choice, and off where the phone has animations switched off.
            CompositionLocalProvider(LocalMotion provides (current.motion && !systemAnimationsOff()), LocalFestive provides festive) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    if (current.onboarded) MainNav(incoming, current.timer) else Onboarding(current)
                }
            }
        }
    }
}

@Composable
private fun MainNav(incoming: MutableStateFlow<Intent?>, timer: TimerState?) {
    val motion = LocalMotion.current
    val container = LocalContainer.current
    val context = LocalContext.current
    val importer = LocalImporter.current
    val nav = rememberNavController()
    val libraryViewModel = libraryViewModel()
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination
    // Loans in which the next tap is the reader's own.
    val waitingLoans by container.social.waitingLoans.collectAsStateWithLifecycle(initialValue = 0)
    var adding by rememberSaveable { mutableStateOf(false) }
    val cart by container.cart.cart.collectAsStateWithLifecycle()
    val swipe = remember { BackSwipe() }
    // The way back of a page is its own. A page that leaves is still drawn on top for a moment and takes the taps, and an answer from the server may come long after the reader
    // went on: neither may take away the page that is open now. And the last page stays, whoever asks, for there is nothing below it.
    fun isOpen(page: NavBackStackEntry) = nav.currentBackStackEntry?.id == page.id
    fun backFrom(page: NavBackStackEntry): () -> Unit = { if (isOpen(page) && nav.previousBackStackEntry != null) nav.popBackStack() }
    // A second tap on the same thing, before the page it leads to is there, does not open that page twice.
    fun open(route: Any) = nav.navigate(route) { launchSingleTop = true }

    // Whether nothing but the shelf lies below the page that is open. A notification can put the page of the friends in front of any other.
    fun rightOnTheShelf() = nav.previousBackStackEntry?.destination?.hasRoute(LibraryRoute::class) != false
    fun openTab(route: Any) {
        // What a tab had open is there again when it is opened the next time. A tab that came in front of some other page leaves that page for good.
        val keep = rightOnTheShelf()
        nav.navigate(route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = keep }
            launchSingleTop = true
            // The shelf lies below all of them and has nothing to get back. What navigation keeps under its name is what was taken from above it, and that would come up
            // instead of the shelf.
            restoreState = route != LibraryRoute
        }
    }
    // A form that is filled in may lie below the page of the friends, when a notification led there. Another tab would throw it away, so that is asked first, with the
    // number of that tab.
    var leavingFor by rememberSaveable { mutableStateOf<Int?>(null) }
    fun overAForm() = nav.previousBackStackEntry?.destination?.let { it.hasRoute(EditRoute::class) || it.hasRoute(QuoteRoute::class) } == true
    // A book of a pile that no catalogue knows was typed in. The scanner goes on with the others, and with what it still has to ask about them.
    fun fromThePile() = container.cart.straight.value && nav.previousBackStackEntry?.destination?.hasRoute(ScanRoute::class) == true
    // After adding a book the add screens are dropped, so Back leads to the shelf.
    // A quote that was begun before there was a book for it is what the book was added for, and goes on with it.
    fun openNewBook(id: Long) { if (!nav.popBackStack<QuoteRoute>(inclusive = false)) nav.navigate(BookRoute(id)) { popUpTo<LibraryRoute>() } }
    fun openEditor(draft: Book) {
        container.draft = draft
        nav.navigate(EditRoute())
    }
    fun openCart() = open(CartRoute)

    fun openSettings() = open(SettingsRoute)

    // The view to decorate the shelf belongs to the shelf: another page covers it.
    val decorated by libraryViewModel.decorating.collectAsStateWithLifecycle()
    val chosen by libraryViewModel.chosen.collectAsStateWithLifecycle()
    val shelf = destination?.hasRoute(LibraryRoute::class) == true
    val decorating = decorated.takeIf { shelf }
    val beside = decoratesBeside()

    // The card index. It stands in front of the pages and stays while they change; each of the main ones lays what belongs on its card into the slot.
    val card = rememberCardState()
    val slot = remember(card) { IndexCardSlot(card) }
    val tab = TopTabs.indexOfFirst { destination?.hasRoute(it.type) == true }
    // Another page has another card, and that stands in the box.
    var cardOf by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(entry?.id) {
        if (cardOf != null && cardOf != entry?.id) card.push()
        cardOf = entry?.id
    }
    // The first times the app comes up the card of the shelf looks out for a moment: nothing else says that there is something to pull. How often it did is kept on this phone.
    var shownAround by rememberSaveable { mutableStateOf(false) }
    val peek = with(LocalDensity.current) { PEEK_HIGH.toPx() }
    LaunchedEffect(Unit) {
        if (shownAround || !container.showsAround || !motion) return@LaunchedEffect
        shownAround = true
        if (container.settings.current().cardPeeks >= PEEKS) return@LaunchedEffect
        // Once the shelf stands and its lights are up, and nobody has gone on already.
        delay(PEEK_AFTER_MS)
        val waiting = nav.currentDestination?.hasRoute(LibraryRoute::class) == true && libraryViewModel.decorating.value == null && libraryViewModel.chosen.value == null
        if (!waiting || card.up || adding) return@LaunchedEffect
        container.launch { container.settings.countCardPeek() }
        card.peek(peek)
    }
    // A book that is gone, here or on another device, takes its timer along: there is nothing left to write the time down for.
    LaunchedEffect(timer?.bookId) {
        val timed = timer?.bookId ?: return@LaunchedEffect
        container.library.book(timed).first { it == null }
        container.launch { container.settings.stopTimerOf(timed) }
    }
    // While a book is being timed a strip of paper says so: behind the tabs of the index, or at the lower edge of a page without one.
    val strip: (@Composable () -> Unit)? = timer?.let { timed -> { TimedBook(timed) { open(TimerRoute(timed.bookId)) } } }
    /** How much of a page is covered at its lower edge, without the bar for gestures. */
    fun underneath(edge: Edge): Dp = when (edge) {
        Edge.INDEX, Edge.OWN_INDEX -> INDEX_HIGH + if (strip != null) STRIP_ABOVE else 0.dp
        Edge.FREE -> if (strip != null) STRIP_ALONE else 0.dp
        Edge.CLOSED -> 0.dp
    }
    @Composable
    fun Framed(edge: Edge, content: @Composable () -> Unit) = CompositionLocalProvider(LocalUnderneath provides underneath(edge), LocalStrip provides strip, LocalIndexCard provides slot, content = content)

    Box(Modifier.fillMaxSize()) {
        // Beside a panel everything else makes room.
        Box(if (decorating != null && beside) Modifier.padding(end = PANEL_WIDTH) else Modifier) {
            // Short fades: during a transition the screen that leaves still covers the new one
            // and takes its taps, so a long crossfade makes buttons feel dead.
            NavHost(
                navController = nav,
                startDestination = LibraryRoute,
                // A new page rises into place, the old one sinks back. A book comes forward
                // out of the shelf (see its route below). How the page below comes in is chosen
                // for every change of page, so that is where the app notes whether a swipe uncovers it.
                enterTransition = { swipe.revealing = false; fadeIn(tween(TRANSITION_MS)) + if (motion) slideInVertically(tween(TRANSITION_MS)) { it / 36 } else EnterTransition.None },
                exitTransition = { fadeOut(tween(TRANSITION_MS)) },
                popEnterTransition = { swipe.revealing = false; fadeIn(tween(TRANSITION_MS)) },
                popExitTransition = { fadeOut(tween(TRANSITION_MS)) + if (motion) slideOutVertically(tween(TRANSITION_MS)) { it / 36 } else ExitTransition.None },
                // Going back with a swipe from the edge (see BackSwipe.kt). The back button of the
                // three-button bar is no swipe: it takes the two pop transitions above.
                predictivePopEnterTransition = { _ -> swipe.revealing = motion; backSwipeEnter() },
                predictivePopExitTransition = { edge -> backSwipeExit(backSwipeMove(motion, edge)) },
            ) {
                page<LibraryRoute>(swipe, { Framed(Edge.INDEX, it) }) {
                    LibraryScreen(
                        libraryViewModel,
                        onOpenBook = { open(BookRoute(it)) },
                        onAdd = { adding = true },
                        onSettings = ::openSettings,
                        // The account, with the form for signing in, is at the top of the friends' tab.
                        onSignIn = { openTab(FriendsRoute) },
                        covered = if (decorating == null) null else if (beside) 0.dp else decorateSheetHeight(),
                    )
                }
                page<ListsRoute>(swipe, { Framed(Edge.INDEX, it) }) {
                    ListsScreen(
                        libraryViewModel,
                        onSettings = ::openSettings,
                        onOpenList = { filter ->
                            libraryViewModel.setFilter(filter)
                            openTab(LibraryRoute)
                        },
                    )
                }
                page<StatsRoute>(swipe, { Framed(Edge.INDEX, it) }) {
                    StatsScreen(
                        onSettings = ::openSettings,
                        onOpenBook = { open(BookRoute(it)) },
                        onGoals = { open(GoalsRoute) },
                        onCalendar = { open(CalendarRoute) },
                        onRecap = { open(RecapRoute) },
                        onMilestones = { open(MilestonesRoute) },
                    )
                }
                page<CalendarRoute>(swipe, { Framed(Edge.FREE, it) }) { stackEntry -> CalendarScreen(onBack = backFrom(stackEntry), onOpenBook = { open(BookRoute(it)) }) }
                page<RecapRoute>(swipe, { Framed(Edge.FREE, it) }) { stackEntry -> RecapScreen(onBack = backFrom(stackEntry), onOpenBook = { open(BookRoute(it)) }) }
                page<MilestonesRoute>(swipe, { Framed(Edge.FREE, it) }) { stackEntry -> MilestonesScreen(onBack = backFrom(stackEntry), onOpenBook = { open(BookRoute(it)) }) }
                page<QuotesRoute>(swipe, { Framed(Edge.INDEX, it) }) {
                    QuotesScreen(
                        onSettings = ::openSettings,
                        onAdd = { open(QuoteRoute()) },
                        onAddBook = { adding = true },
                        onEdit = { open(QuoteRoute(quoteId = it)) },
                        onOpenBook = { open(BookRoute(it)) },
                    )
                }
                page<FriendsRoute>(swipe, { Framed(Edge.INDEX, it) }) {
                    FriendsScreen(
                        onSettings = ::openSettings,
                        onOpenFriend = { open(FriendRoute(it)) },
                        onLoans = { open(LoansRoute) },
                    )
                }
                page<BookRoute>(
                    swipe, { Framed(Edge.FREE, it) },
                    enterTransition = { fadeIn(tween(TRANSITION_MS)) + if (motion) scaleIn(tween(TRANSITION_MS), initialScale = 0.93f) else EnterTransition.None },
                    popExitTransition = { fadeOut(tween(TRANSITION_MS)) + if (motion) scaleOut(tween(TRANSITION_MS), targetScale = 0.93f) else ExitTransition.None },
                ) { stackEntry ->
                    val route = stackEntry.toRoute<BookRoute>()
                    BookScreen(
                        bookId = route.id,
                        onBack = backFrom(stackEntry),
                        onEdit = { open(EditRoute(route.id)) },
                        onAddQuote = { open(QuoteRoute(bookId = route.id)) },
                        onEditQuote = { open(QuoteRoute(quoteId = it)) },
                        onTimer = { open(TimerRoute(route.id)) },
                    )
                }
                page<EditRoute>(swipe, { Framed(Edge.FREE, it) }) { stackEntry ->
                    val route = stackEntry.toRoute<EditRoute>()
                    EditScreen(route.id, onBack = backFrom(stackEntry), onSaved = { id -> if (route.id == id || fromThePile()) backFrom(stackEntry)() else if (isOpen(stackEntry)) openNewBook(id) }, onOpenCart = ::openCart)
                }
                page<ScanRoute>(swipe, { Framed(Edge.CLOSED, it) }) { stackEntry -> ScanScreen(onBack = backFrom(stackEntry), onOpenBook = { if (isOpen(stackEntry)) openNewBook(it) }, onManual = ::openEditor, onOpenCart = ::openCart) }
                page<SearchRoute>(swipe, { Framed(Edge.FREE, it) }) { stackEntry ->
                    SearchScreen(stackEntry.toRoute<SearchRoute>().query, onBack = backFrom(stackEntry), onOpenBook = { if (isOpen(stackEntry)) openNewBook(it) }, onManual = ::openEditor, onScan = { open(ScanRoute) }, onOpenCart = ::openCart)
                }
                page<CartRoute>(swipe, { Framed(Edge.FREE, it) }) { stackEntry ->
                    CartScreen(onBack = backFrom(stackEntry)) { count ->
                        Toast.makeText(context, context.resources.getQuantityString(R.plurals.cart_shelved, count, count), Toast.LENGTH_LONG).show()
                        // The books are on the shelf, and so is the reader, unless they went on already. The screens that found them are done.
                        if (isOpen(stackEntry) && !nav.popBackStack<QuoteRoute>(inclusive = false) && !nav.popBackStack<LibraryRoute>(inclusive = false)) openTab(LibraryRoute)
                    }
                }
                page<QuoteRoute>(swipe, { Framed(Edge.FREE, it) }) { stackEntry ->
                    val route = stackEntry.toRoute<QuoteRoute>()
                    QuoteEditScreen(route.quoteId, route.bookId, onAddBook = { adding = true }, onBack = backFrom(stackEntry))
                }
                page<TimerRoute>(swipe, { Framed(Edge.CLOSED, it) }) { stackEntry -> TimerScreen(stackEntry.toRoute<TimerRoute>().bookId, onBack = backFrom(stackEntry)) }
                page<GoalsRoute>(swipe, { Framed(Edge.FREE, it) }) { stackEntry -> GoalsScreen(onBack = backFrom(stackEntry)) }
                page<FriendRoute>(swipe, { Framed(Edge.OWN_INDEX, it) }) { stackEntry -> FriendLibraryScreen(stackEntry.toRoute<FriendRoute>().id, onBack = backFrom(stackEntry)) }
                page<LoansRoute>(swipe, { Framed(Edge.FREE, it) }) { stackEntry -> LoansScreen(onBack = backFrom(stackEntry), onOpenBook = { open(BookRoute(it)) }) }
                page<SettingsRoute>(swipe, { Framed(Edge.FREE, it) }) { stackEntry ->
                    SettingsScreen(
                        onBack = backFrom(stackEntry),
                        // The shelf is decorated where it stands.
                        onDecorate = {
                            libraryViewModel.decorate()
                            if (!nav.popBackStack<LibraryRoute>(inclusive = false)) openTab(LibraryRoute)
                        },
                    )
                }
            }
            // In front of the pages, so that Back pushes its card down before it leaves a page.
            Rising(tab >= 0 && decorating == null && !(shelf && chosen != null), INDEX_HIGH + STRIP_ABOVE) {
                // The index that goes down stays at the page it was at.
                var at by remember { mutableIntStateOf(tab.coerceAtLeast(0)) }
                if (tab >= 0) at = tab
                CardIndex(
                    TopTabs.map { each ->
                        val flag = when (each.route) {
                            FriendsRoute -> waitingLoans
                            LibraryRoute -> cart.count
                            else -> 0
                        }
                        IndexTab(stringResource(each.label), each.icon, each.colour, each.tag, flag, if (each.route == FriendsRoute) "loansBadge" else "cartBadge")
                    },
                    selected = at,
                    onSelect = { if (overAForm()) leavingFor = it else openTab(TopTabs[it].route) },
                    state = card,
                    strip = strip,
                    card = slot.content,
                )
            }
            val alone = tab < 0 && destination != null && listOf(FriendRoute::class, ScanRoute::class, TimerRoute::class).none { destination.hasRoute(it) }
            Rising(alone && timer != null, STRIP_ALONE, Modifier.align(Alignment.BottomCenter)) {
                // It goes on under the bar for gestures.
                val gestures = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                timer?.let { timed -> TimedBook(timed, Modifier.windowInsetsPadding(AtTheSides).padding(horizontal = 13.dp).widthIn(max = 480.dp).fillMaxWidth(), gestures) { open(TimerRoute(timed.bookId)) } }
            }
        }
        DecorateView(libraryViewModel, decorating)
    }

    if (adding) {
        AddSheet(
            cartCount = cart.count,
            onDismiss = { adding = false },
            onScan = { adding = false; nav.navigate(ScanRoute) },
            onSearch = { adding = false; nav.navigate(SearchRoute()) },
            onManual = { adding = false; openEditor(Book(title = "")) },
            onCart = { adding = false; openCart() },
        )
    }

    ImportDialogs(nav)

    leavingFor?.let { to ->
        DiscardDialog(onKeep = { leavingFor = null; if (overAForm()) nav.popBackStack() }) { leavingFor = null; openTab(TopTabs[to].route) }
    }

    // An empty shelf that was full yesterday is not left without a word.
    var damaged by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(Unit) { if (container.libraryWasDamaged()) damaged = if (container.settings.current().signedIn) R.string.damaged_text_account else R.string.damaged_text }
    damaged?.let { words ->
        fun known() { damaged = null; container.launch { container.damageIsKnown() } }
        PaperDialog(
            onDismissRequest = ::known,
            title = { Text(stringResource(R.string.damaged_title)) },
            text = { Text(stringResource(words)) },
            confirmButton = { Word(onClick = ::known, modifier = Modifier.testTag("damagedKnown")) { Text(stringResource(R.string.action_ok)) } },
            modifier = Modifier.testTag("damagedDialog"),
        )
    }

    // Signing in on a device that already has books, with an account that has books too.
    val choice by container.choice.collectAsState()
    choice?.let { open ->
        ChooseLibraryDialog(open) { keep ->
            if (keep == null) container.decideLater()
            else container.launch {
                val result = container.choose(keep)
                // Two libraries became one: how large it is now is the first thing anybody wants to know.
                if (keep == Keep.BOTH && result is SyncResult.Done) {
                    Toast.makeText(context, context.getString(R.string.choose_merged, container.library.allBooks().size.let { context.resources.getQuantityString(R.plurals.book_count, it, it) }), Toast.LENGTH_LONG).show()
                }
                // An answer that did not get through is said, whichever it was. The question comes again with the next sync.
                if (result is SyncResult.Failed) Toast.makeText(context, context.getString(serverProblemRes(result.reason), result.reason), Toast.LENGTH_LONG).show()
            }
        }
    }

    // Somebody signed in: what a friend does to a loan should not have to wait until the app is opened.
    val askForNews = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val justSignedIn by container.justSignedIn.collectAsState()
    LaunchedEffect(justSignedIn) {
        if (!justSignedIn) return@LaunchedEffect
        container.justSignedIn.value = false
        if (Build.VERSION.SDK_INT >= 33 && !Notifier.allowed(context)) runCatching { askForNews.launch(Manifest.permission.POST_NOTIFICATIONS) }
    }

    // In front, the app looks at the server right away and then once a minute: the other
    // side of a loan may tap at any time. Out of sight it asks nothing.
    LifecycleResumeEffect(Unit) {
        val watching = container.launch { container.watchServer() }
        onPauseOrDispose { watching.cancel() }
    }

    // Files and text that other apps hand to Shelfmark. The work runs in the app scope:
    // clearing the slot restarts this effect, and that must not cancel a running import.
    val intent by incoming.collectAsState()
    LaunchedEffect(intent) {
        val received = intent ?: return@LaunchedEffect
        incoming.value = null
        fun asQuote(text: String) {
            container.pendingQuoteText = text
            nav.navigate(QuoteRoute())
        }
        // Up to Android 12 the first look at what was sent along unpacks all of it, and fails at a thing only the other app knows. What lay before that is there at the second look.
        var odd = false
        fun <T> sent(look: () -> T?): T? = try { look() } catch (e: RuntimeException) { odd = true; runCatching(look).getOrNull() }
        when (received.action) {
            Notifier.ACTION_OPEN_LOANS -> open(LoansRoute)
            // Somebody joined: the list of friends is where they stand, and where they can be removed. In front of a page that is no tab, which may be a form half filled in, it is
            // one page more, and Back leads to that page again.
            Notifier.ACTION_OPEN_FRIENDS -> if (rightOnTheShelf() && TopTabs.any { nav.currentDestination?.hasRoute(it.type) == true }) openTab(FriendsRoute) else open(FriendsRoute)
            Intent.ACTION_VIEW -> received.data?.let(importer::open)
            Intent.ACTION_SEND -> {
                val stream = sent { IntentCompat.getParcelableExtra(received, Intent.EXTRA_STREAM, Uri::class.java) }
                // It may be styled, and then it is no String.
                val text = sent { received.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() }
                when {
                    stream != null -> importer.open(stream)
                    // Plain text that is not Shelfmark data is meant as a quote.
                    !text.isNullOrBlank() -> container.launch { if (!importer.openText(text, reportUnknown = false)) asQuote(text) }
                    odd -> importer.outcome = ImportOutcome.Unreadable()
                }
            }
            Intent.ACTION_PROCESS_TEXT -> {
                val text = sent { received.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString() }
                if (!text.isNullOrBlank()) asQuote(text) else if (odd) importer.outcome = ImportOutcome.Unreadable()
            }
        }
    }
}

/**
 * A destination of the app. Like NavHost's own `composable`, with the one thing every page
 * shares: what it looks like while a swipe uncovers it.
 */
private inline fun <reified T : Any> NavGraphBuilder.page(
    swipe: BackSwipe,
    noinline framed: @Composable (@Composable () -> Unit) -> Unit,
    noinline enterTransition: (AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition?)? = null,
    noinline popExitTransition: (AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition?)? = null,
    noinline content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
) = composable<T>(
    // NavHost asks a page with a way in of its own instead of the way in for all pages, so it notes the same.
    enterTransition = enterTransition?.let { enter -> { swipe.revealing = false; enter() } },
    popExitTransition = popExitTransition,
) { entry -> Revealed(swipe) { framed { content(entry) } } }

/** Something at the lower edge of the screen that comes up from below while it is [there] and goes down again, by so much as is [high] of it and the bar for gestures under it. */
@Composable
private fun Rising(there: Boolean, high: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val motion = LocalMotion.current
    val gestures = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val by = with(LocalDensity.current) { (high + gestures + 8.dp).roundToPx() }
    AnimatedVisibility(
        visible = there,
        modifier = modifier,
        enter = if (motion) slideInVertically(tween(TRANSITION_MS)) { by } else EnterTransition.None,
        exit = if (motion) slideOutVertically(tween(TRANSITION_MS)) { by } else ExitTransition.None,
    ) { content() }
}

/** The book that is being timed, on its strip, with the time so far. */
@Composable
private fun TimedBook(timer: TimerState, modifier: Modifier = Modifier, below: Dp = 0.dp, onOpen: () -> Unit) {
    val container = LocalContainer.current
    val book by remember(timer.bookId) { container.library.book(timer.bookId) }.collectAsStateWithLifecycle(initialValue = null)
    var now by remember(timer) { mutableLongStateOf(System.currentTimeMillis()) }
    if (timer.running) LaunchedEffect(timer) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    TimerStrip(book?.title.orEmpty(), formatClock(timer.elapsedSeconds(now)), onOpen, modifier, below)
}

/** The three ways to add a book, and the cart where books wait that were found before. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddSheet(cartCount: Int, onDismiss: () -> Unit, onScan: () -> Unit, onSearch: () -> Unit, onManual: () -> Unit, onCart: () -> Unit) {
    // It comes up all the way, and what has no room on a small screen or in large letters is scrolled to.
    PulledCard(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            CardHeading(stringResource(R.string.add_book), Modifier.padding(bottom = 2.dp))
            CardLine(Icons.Rounded.QrCodeScanner, stringResource(R.string.add_scan), onScan, Modifier.testTag("addScan"), stringResource(R.string.add_scan_hint))
            CardLine(Icons.Rounded.Search, stringResource(R.string.add_search), onSearch, Modifier.testTag("addSearch"), stringResource(R.string.add_search_hint))
            CardLine(Icons.Rounded.EditNote, stringResource(R.string.add_manual), onManual, Modifier.testTag("addManual"), stringResource(R.string.add_manual_hint))
            // The cart stays when the app is closed. This is the way back to it from the shelf.
            if (cartCount > 0) CardLine(CartIcon, stringResource(R.string.cart_open), onCart, Modifier.testTag("addCart"), pluralStringResource(R.plurals.cart_count, cartCount, cartCount))
        }
    }
}

/** So long something may take before it is said that it is being worked on. Most files are through by then. */
private const val AT_WORK_MS = 400L

/** Says that [what] is going on. It can be put away: the work goes on, and what came of it is said all the same. */
@Composable
private fun AtWork(what: String, onHide: () -> Unit) {
    var late by remember(what) { mutableStateOf(false) }
    LaunchedEffect(what) {
        delay(AT_WORK_MS)
        late = true
    }
    if (late) PaperDialog(
        onDismissRequest = onHide,
        title = { Text(what) },
        text = {
            Column {
                Text(stringResource(R.string.import_working_text))
                TurningPages(Modifier.padding(top = 14.dp).align(Alignment.CenterHorizontally))
            }
        },
        confirmButton = {},
        dismissButton = { Word(onClick = onHide) { Text(stringResource(R.string.action_close)) } },
        modifier = Modifier.testTag("atWork"),
    )
}

/** Tells the user what an opened file was, and asks where an answer is needed. */
@Composable
private fun ImportDialogs(nav: NavHostController) {
    val container = LocalContainer.current
    val importer = LocalImporter.current
    val outcome = importer.outcome ?: return
    val close = { importer.outcome = null }

    @Composable
    fun info(title: String, text: String, action: String? = null, onAction: () -> Unit = {}) {
        PaperDialog(
            onDismissRequest = close,
            title = { Text(title) },
            text = { Text(text) },
            confirmButton = {
                if (action != null) Word(onClick = { close(); onAction() }, modifier = Modifier.testTag("importAction")) { Text(action) }
                else Word(onClick = close) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = { if (action != null) Word(onClick = close) { Text(stringResource(R.string.action_close)) } },
            modifier = Modifier.testTag("importDialog"),
        )
    }

    when (outcome) {
        is ImportOutcome.Done -> when (val result = outcome.result) {
            is ImportResult.LibraryImported -> info(
                stringResource(R.string.import_library_title),
                stringResource(R.string.import_library_text, result.name, pluralStringResource(R.plurals.book_count, result.bookCount, result.bookCount)),
                stringResource(R.string.import_library_open),
            ) { nav.navigate(FriendRoute(result.friendId)) }
            is ImportResult.BackupFound -> close()
            is ImportResult.Rejected -> info(
                stringResource(R.string.import_failed_title),
                stringResource(
                    when (result.reason) {
                        RejectReason.NOT_SHELFMARK -> R.string.import_not_shelfmark
                        RejectReason.OWN_LIBRARY -> R.string.import_own_library
                        RejectReason.NEWER_VERSION -> R.string.import_newer_version
                        RejectReason.OLD_REQUEST -> R.string.import_old_request
                        RejectReason.CONNECTED_FRIEND -> R.string.import_connected_friend
                    },
                ),
            )
        }
        is ImportOutcome.ConfirmRestore -> PaperDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.restore_title)) },
            text = {
                Text(
                    stringResource(R.string.restore_text) +
                        (outcome.bookCount?.let { "\n\n" + pluralStringResource(R.plurals.book_count, it, it) } ?: ""),
                )
            },
            confirmButton = { Word(onClick = { importer.confirmRestore(outcome) }, modifier = Modifier.testTag("restoreConfirm")) { Text(stringResource(R.string.restore_confirm)) } },
            dismissButton = { Word(onClick = close) { Text(stringResource(R.string.action_cancel)) } },
        )
        is ImportOutcome.ConfirmImport -> PaperDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.import_books_title, outcome.plan.source)) },
            text = {
                Text(
                    pluralStringResource(R.plurals.import_new_books, outcome.newBooks, outcome.newBooks) + "\n" +
                        pluralStringResource(R.plurals.import_known_books, outcome.known, outcome.known) +
                        (outcome.plan.unreadDates.takeIf { it > 0 }?.let { "\n" + pluralStringResource(R.plurals.import_unread_dates, it, it) } ?: ""),
                )
            },
            confirmButton = { Word(onClick = { importer.confirmImport(outcome) }, modifier = Modifier.testTag("importConfirm")) { Text(stringResource(R.string.import_books_confirm)) } },
            dismissButton = { Word(onClick = close) { Text(stringResource(R.string.action_cancel)) } },
            modifier = Modifier.testTag("importBooksDialog"),
        )
        is ImportOutcome.Imported -> info(
            stringResource(R.string.import_books_done),
            pluralStringResource(R.plurals.import_added, outcome.added, outcome.added) + "\n" +
                pluralStringResource(R.plurals.import_completed, outcome.completed, outcome.completed) + "\n\n" + stringResource(R.string.import_books_covers),
            stringResource(R.string.cover_find_missing),
        ) { container.findMissingCovers() }
        is ImportOutcome.Restored -> info(
            stringResource(R.string.restore_done_title),
            pluralStringResource(R.plurals.book_count, outcome.books, outcome.books),
        )
        is ImportOutcome.Unreadable -> info(stringResource(R.string.import_failed_title), stringResource(outcome.text))
        is ImportOutcome.Working -> AtWork(stringResource(outcome.text), onHide = close)
    }
}
