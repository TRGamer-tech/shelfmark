@file:OptIn(ExperimentalMaterial3Api::class)

package ch.schmidtbit.shelfmark.ui.library

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocalFlorist
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.BookShelf
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.model.canTurn
import ch.schmidtbit.shelfmark.data.model.progress
import ch.schmidtbit.shelfmark.data.model.standsFaceOut
import ch.schmidtbit.shelfmark.data.repo.SortOrder
import ch.schmidtbit.shelfmark.data.repo.ViewMode
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.awayWords
import ch.schmidtbit.shelfmark.ui.components.AnimatedProgress
import ch.schmidtbit.shelfmark.ui.components.BehindLabels
import ch.schmidtbit.shelfmark.ui.components.BookCover
import ch.schmidtbit.shelfmark.ui.components.BookcaseCrown
import ch.schmidtbit.shelfmark.ui.components.BookcasePlinth
import ch.schmidtbit.shelfmark.ui.components.ChosenMark
import ch.schmidtbit.shelfmark.ui.components.Compartment
import ch.schmidtbit.shelfmark.ui.components.CoverShelf
import ch.schmidtbit.shelfmark.ui.components.DustMotes
import ch.schmidtbit.shelfmark.ui.components.Fireworks
import ch.schmidtbit.shelfmark.ui.components.HEADROOM_DP
import ch.schmidtbit.shelfmark.ui.components.LabelRow
import ch.schmidtbit.shelfmark.ui.components.LampLight
import ch.schmidtbit.shelfmark.ui.components.LivelyScope
import ch.schmidtbit.shelfmark.ui.components.LocalFestive
import ch.schmidtbit.shelfmark.ui.components.LocalFireworks
import ch.schmidtbit.shelfmark.ui.components.LocalOnWall
import ch.schmidtbit.shelfmark.ui.components.LocalReadingSession
import ch.schmidtbit.shelfmark.ui.components.LocalWallScroll
import ch.schmidtbit.shelfmark.ui.components.OrnamentView
import ch.schmidtbit.shelfmark.ui.components.Overhang
import ch.schmidtbit.shelfmark.ui.components.Picked
import ch.schmidtbit.shelfmark.ui.components.RatingBar
import ch.schmidtbit.shelfmark.ui.components.STAND_DP
import ch.schmidtbit.shelfmark.ui.components.ShelfBoard
import ch.schmidtbit.shelfmark.ui.components.ShelfItem
import ch.schmidtbit.shelfmark.ui.components.ShelfSection
import ch.schmidtbit.shelfmark.ui.components.ShelfWall
import ch.schmidtbit.shelfmark.ui.components.Snow
import ch.schmidtbit.shelfmark.ui.components.SpineShelf
import ch.schmidtbit.shelfmark.ui.components.UNDER_BOARD_DP
import ch.schmidtbit.shelfmark.ui.components.WallScroll
import ch.schmidtbit.shelfmark.ui.components.accentInk
import ch.schmidtbit.shelfmark.ui.components.awayAmount
import ch.schmidtbit.shelfmark.ui.components.awayLine
import ch.schmidtbit.shelfmark.ui.components.clockTime
import ch.schmidtbit.shelfmark.ui.components.dashedOutline
import ch.schmidtbit.shelfmark.ui.components.festivePhase
import ch.schmidtbit.shelfmark.ui.components.firstRead
import ch.schmidtbit.shelfmark.ui.components.litStillLife
import ch.schmidtbit.shelfmark.ui.components.paperLabel
import ch.schmidtbit.shelfmark.ui.components.quietInk
import ch.schmidtbit.shelfmark.ui.components.rememberFireworks
import ch.schmidtbit.shelfmark.ui.components.rememberOverhang
import ch.schmidtbit.shelfmark.ui.components.saysPicked
import ch.schmidtbit.shelfmark.ui.components.seeThrough
import ch.schmidtbit.shelfmark.ui.coverModelOf
import ch.schmidtbit.shelfmark.ui.labelRes
import ch.schmidtbit.shelfmark.ui.theme.LocalShelfColors
import ch.schmidtbit.shelfmark.util.FestiveGreeting
import ch.schmidtbit.shelfmark.util.FestivePhase
import ch.schmidtbit.shelfmark.util.FestiveSeason
import kotlinx.coroutines.launch

/** The order the built-in lists appear in, from what is on the nightstand to what was given up. */
val StatusOrder = listOf(ReadingStatus.READING, ReadingStatus.NONE, ReadingStatus.READ, ReadingStatus.WISHLIST, ReadingStatus.ABANDONED)

@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onOpenBook: (Long) -> Unit,
    onAdd: () -> Unit,
    onSettings: () -> Unit,
    onSignIn: () -> Unit = {},
    /** While the shelf is being decorated: how much of this screen the view for that covers from below. */
    covered: Dp? = null,
) {
    val container = LocalContainer.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    var searching by rememberSaveable { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    // Several books at once. Who is chosen is only asked where it shows: a tap on a book composes nothing else (see Picked).
    val chosen = viewModel.chosen.collectAsStateWithLifecycle()
    val picked = remember(chosen) { Picked { chosen.value } }
    val choosing = picked.choosing
    BackHandler(enabled = choosing) { viewModel.endChoosing() }
    val snackbar = remember { SnackbarHostState() }
    val screen = rememberCoroutineScope()
    val undoLabel = stringResource(R.string.action_undo)
    /** Says what was done to several books, and offers the way back where there is one. */
    fun tell(text: String, undo: (suspend () -> Unit)?) {
        screen.launch {
            // Only the last of them can be taken back.
            snackbar.currentSnackbarData?.dismiss()
            val answer = snackbar.showSnackbar(text, actionLabel = undoLabel.takeIf { undo != null }, duration = SnackbarDuration.Long)
            if (answer == SnackbarResult.ActionPerformed && undo != null) container.launch { undo() }
        }
    }

    val search: @Composable (Modifier) -> Unit = { modifier ->
        OutlinedTextField(
            value = state.query,
            onValueChange = viewModel::setQuery,
            placeholder = { Text(stringResource(R.string.library_search_hint)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = modifier.fillMaxWidth().testTag("librarySearch"),
        )
    }
    // What is looked for and how the shelf is shown and sorted can also be changed while books are being chosen.
    val searchAndView: @Composable () -> Unit = {
        IconButton(onClick = {
            if (searching) viewModel.setQuery("")
            searching = !searching
        }) {
            Icon(
                if (searching) Icons.Rounded.Close else Icons.Rounded.Search,
                contentDescription = stringResource(if (searching) R.string.action_close else R.string.library_search_hint),
            )
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.library_view_options))
            }
            ViewMenu(
                expanded = menuOpen,
                onDismiss = { menuOpen = false },
                viewMode = state.settings.viewMode,
                sort = state.settings.sort,
                onViewMode = viewModel::setViewMode,
                onSort = viewModel::setSort,
                onChoose = if (choosing) null else { { viewModel.beginChoosing() } },
                canChoose = state.all.isNotEmpty(),
                onDecorate = if (choosing) null else { { viewModel.decorate(DecorateTab.WALL) } },
            )
        }
    }

    Scaffold(
        topBar = {
            if (choosing) {
                // The search has a line of its own below what is said about the books.
                val line: (@Composable () -> Unit)? = if (searching) { { search(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) } } else null
                ChoosingHead(viewModel, state, chosen, more = { searchAndView() }, below = line)
            } else {
                TopAppBar(
                    title = { if (searching) search(Modifier) else Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall) },
                    actions = {
                        searchAndView()
                        IconButton(onClick = onSettings, modifier = Modifier.testTag("openSettings")) {
                            Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.settings_title))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                )
            }
        },
        bottomBar = { if (choosing) ChoosingBar(viewModel, state, chosen, onDone = ::tell) },
        snackbarHost = { SnackbarHost(snackbar, Modifier.testTag("librarySnackbar")) },
        floatingActionButton = {
            // Out of the way while the shelf is being decorated and while books are being chosen.
            if (covered == null && !choosing) ExtendedFloatingActionButton(
                onClick = onAdd,
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.add_book)) },
                modifier = Modifier.testTag("addBook"),
            )
        },
    ) { padding ->
        // The shelf is the one place that lives: lamplight from above, dust in it, a candle that flickers.
        LivelyScope {
            val festive = LocalFestive.current != null
            // The shelves of the spine and the covers view hang on the painted wall; the list keeps its page.
            val onWall = state.settings.viewMode != ViewMode.LIST
            // The wall moves with the shelves as they scroll, a touch slower.
            val wallScroll = remember { WallScroll() }
            val overhang = rememberOverhang()
            // At the New Year there are fireworks in the bookcase, and the room is dark so that their light shows.
            val fireworks = if (onWall && festivePhase() == FestivePhase.NEW_YEAR) rememberFireworks(LocalFestive.current?.toEpochDay()?.toInt() ?: 0) else null
            // The bar for the chosen books lies over the shelves, as the view to decorate them does: the shelves stay where they are.
            val under = covered ?: if (choosing) padding.calculateBottomPadding() else null
            val beside = LocalLayoutDirection.current
            val place = Modifier.padding(
                start = padding.calculateStartPadding(beside), top = padding.calculateTopPadding(), end = padding.calculateEndPadding(beside),
                bottom = if (choosing) 0.dp else padding.calculateBottomPadding(),
            )
            CompositionLocalProvider(
                LocalWallScroll provides wallScroll,
                LocalFireworks provides fireworks,
                LocalReadingSession provides (state.settings.timer?.running == true),
            ) {
                Box(Modifier.fillMaxSize().then(place).nestedScroll(wallScroll.connection)) {
                    // The wall has a lamp of its own above it; the page has the lamplight it always had.
                    if (onWall) ShelfWall(Modifier.matchParentSize()) else LampLight(Modifier.matchParentSize())
                    // The fireworks burn close to the wall, behind the shelves, the books and their labels.
                    if (fireworks != null) Fireworks(fireworks, Modifier.matchParentSize())
                    // In the festive season a little snow falls where the dust would drift, behind the shelf: never over a book.
                    if (festive) Snow(Modifier.matchParentSize())
                    CompositionLocalProvider(LocalOnWall provides onWall) {
                        BehindLabels(
                            overhang,
                            over = {
                                if (state.settings.signedOutNotice && container.server.available) {
                                    SignedOutNotice(onSignIn = onSignIn, onClose = { container.launch { container.settings.setSignedOutNotice(false) } })
                                }
                                Labels(overhang, state, viewModel::setFilter)
                            },
                        ) {
                            when {
                                state.loading -> Unit
                                state.all.isEmpty() -> EmptyLibrary(onAdd)
                                state.visible.isEmpty() -> NothingMatches()
                                else -> Shelves(state, viewModel, onOpenBook, overhang, under, picked)
                            }
                        }
                    }
                    // In front of the books, where dust is. It is only drawn, so every tap goes through to the shelf.
                    if (!festive) DustMotes(Modifier.matchParentSize())
                }
            }
        }
    }
}

/**
 * The sign-in ended without the reader doing anything (the password was changed elsewhere,
 * say). The shelf looks the same as before, so it says so, until this is put away or
 * somebody signs in again: changes made from here on wait on this device.
 */
@Composable
private fun SignedOutNotice(onSignIn: () -> Unit, onClose: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).firstRead().testTag("signedOutNotice"),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            Text(stringResource(R.string.signed_out_notice), style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onClose, modifier = Modifier.testTag("signedOutClose")) { Text(stringResource(R.string.action_close)) }
                TextButton(onClick = onSignIn, modifier = Modifier.testTag("signedOutSignIn")) { Text(stringResource(R.string.account_sign_in)) }
            }
        }
    }
}

@Composable
private fun ViewMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    viewMode: ViewMode,
    sort: SortOrder,
    onViewMode: (ViewMode) -> Unit,
    onSort: (SortOrder) -> Unit,
    /** Begins to choose several books, or null while that is going on: then there is no decorating either. */
    onChoose: (() -> Unit)?,
    canChoose: Boolean,
    onDecorate: (() -> Unit)?,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (onChoose != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.select_books)) },
                onClick = { onDismiss(); onChoose() },
                enabled = canChoose,
                leadingIcon = { Icon(Icons.Rounded.Checklist, contentDescription = null) },
                modifier = Modifier.testTag("menuSelect"),
            )
            HorizontalDivider()
        }
        MenuHeading(stringResource(R.string.library_view))
        ViewMode.entries.forEach { mode ->
            val label = when (mode) {
                ViewMode.COVERS -> R.string.view_covers
                ViewMode.SPINES -> R.string.view_spines
                ViewMode.LIST -> R.string.view_list
            }
            CheckItem(stringResource(label), mode == viewMode) { onViewMode(mode); onDismiss() }
        }
        HorizontalDivider()
        MenuHeading(stringResource(R.string.library_sort))
        SortOrder.entries.forEach { order ->
            CheckItem(stringResource(order.labelRes()), order == sort) { onSort(order); onDismiss() }
        }
        if (onDecorate != null) {
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.decorate_title)) },
                onClick = { onDismiss(); onDecorate() },
                leadingIcon = { Icon(Icons.Rounded.LocalFlorist, contentDescription = null) },
                modifier = Modifier.testTag("menuDecorate"),
            )
        }
    }
}

@Composable
private fun MenuHeading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun CheckItem(text: String, checked: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text) },
        onClick = onClick,
        leadingIcon = {
            if (checked) Icon(Icons.Rounded.Check, contentDescription = null) else Spacer(Modifier.size(24.dp))
        },
    )
}

/** The lists to choose from, each with how many books are on it. They hang in front of the bookcase. */
@Composable
private fun Labels(overhang: Overhang, state: LibraryState, onFilter: (LibraryFilter) -> Unit) {
    LabelRow(overhang) {
        Chip(stringResource(R.string.filter_all), state.all.size, state.filter == LibraryFilter.All) { onFilter(LibraryFilter.All) }
        StatusOrder.forEach { status ->
            val filter = LibraryFilter.Status(status)
            Chip(stringResource(status.labelRes()), state.count(status), state.filter == filter) { onFilter(filter) }
        }
        if (state.lentOut > 0 || state.filter == LibraryFilter.LentOut) {
            Chip(stringResource(R.string.filter_lent_out), state.lentOut, state.filter == LibraryFilter.LentOut) { onFilter(LibraryFilter.LentOut) }
        }
        if (state.borrowed > 0 || state.filter == LibraryFilter.Borrowed) {
            Chip(stringResource(R.string.filter_borrowed), state.borrowed, state.filter == LibraryFilter.Borrowed) { onFilter(LibraryFilter.Borrowed) }
        }
        state.shelves.forEach { shelf ->
            val filter = LibraryFilter.OnShelf(shelf.id)
            Chip(shelf.name, state.count(shelf), state.filter == filter) { onFilter(filter) }
        }
    }
}

@Composable
private fun Chip(label: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text("$label  $count", maxLines = 1) },
        // On the wall a chip is filled, so that the picture does not show through behind its words.
        colors = if (LocalOnWall.current) FilterChipDefaults.filterChipColors(containerColor = MaterialTheme.colorScheme.surface, labelColor = quietInk()) else FilterChipDefaults.filterChipColors(),
    )
}

/** The books, in the view the reader likes. The lower end of it is [covered] so high, or nothing covers it. */
@Composable
private fun Shelves(state: LibraryState, viewModel: LibraryViewModel, onOpenBook: (Long) -> Unit, overhang: Overhang, covered: Dp?, picked: Picked) {
    val onFilter = viewModel::setFilter
    val coverDir = LocalContainer.current.covers.dir
    val reading = MaterialTheme.colorScheme.secondary
    val lent = LocalShelfColors.current.spice
    val resources = LocalResources.current
    val container = LocalContainer.current
    val faceOutReading = state.settings.faceOutReading
    /** A book as it stands on the shelf of its status, or on the list that [link] puts it on: each shelf has a say of its own whether it shows its cover there. */
    fun item(book: Book, link: BookShelf? = null) = ShelfItem(
        key = book.id,
        title = book.title,
        authors = book.authors,
        cover = coverModelOf(coverDir, book),
        pageCount = book.pageCount,
        format = book.format,
        ribbon = when {
            book.lentTo.isNotBlank() -> lent
            book.status == ReadingStatus.READING -> reading
            else -> null
        },
        // A book that is lent, or was given back unfinished, stands on its shelf as an outline of itself.
        away = awayWords(resources, book),
        faceOut = if (link == null) book.standsFaceOut(faceOutReading) else book.standsFaceOut(link, faceOutReading),
        canTurn = link != null || book.canTurn(faceOutReading),
    )
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    // A long press turns a book in the spine view, on the shelf it is pressed on. The finger feels it, the eye reads what happened.
    val turn: (ShelfSection, ShelfItem) -> Unit = { section, shelved ->
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        container.launch { container.library.turn(shelved.key, listIdOf(section.key), out = !shelved.faceOut, faceOutReading) }
        // Without a shelf, among what a search found say, a book stands as on the shelf of its status.
        val shelf = section.title ?: state.all.firstOrNull { it.id == shelved.key }?.let { resources.getString(it.status.labelRes()) }.orEmpty()
        Toast.makeText(context, resources.getString(if (shelved.faceOut) R.string.book_face_out_off_shelf else R.string.book_face_out_on_shelf, shelf), Toast.LENGTH_SHORT).show()
    }
    // In the covers and in the list it begins to choose several books, with this one.
    val hold: (Long) -> Unit = { book ->
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        if (picked.choosing) viewModel.choose(book) else viewModel.beginChoosing(book)
    }
    // While books are being chosen a tap on one chooses it or lets it go, and nothing opens.
    val tap: (Long) -> Unit = { book -> if (picked.choosing) viewModel.choose(book) else onOpenBook(book) }
    // With no filter the bookcase has a shelf per list, like sorting books by where they stand in life.
    val grouped = state.filter == LibraryFilter.All && state.query.isBlank()
    val labels = StatusOrder.associateWith { stringResource(it.labelRes()) }
    val emptyList = stringResource(R.string.list_empty_shelf)
    val sections = remember(state.visible, state.ornaments, state.filter, state.shelves, state.links, coverDir, grouped, labels, emptyList, resources, faceOutReading) {
        fun section(key: String, title: String, items: List<ShelfItem>, emptyHint: String? = null, onOpen: (() -> Unit)?) = ShelfSection(
            key = key,
            items = items,
            title = title,
            onOpen = onOpen,
            ornaments = state.ornaments.filter { it.shelfKey == key }.map { it.position to it.kind },
            onDecorate = { viewModel.decorateShelf(key) },
            emptyHint = emptyHint,
        )
        /** The visible books that are on a list of one's own, as they stand there. */
        fun onList(shelfId: Long): List<ShelfItem> {
            val here = state.links.filter { it.shelfId == shelfId }.associateBy { it.bookId }
            return state.visible.mapNotNull { book -> here[book.id]?.let { item(book, it) } }
        }
        when {
            grouped -> StatusOrder.mapNotNull { status ->
                val books = state.visible.filter { it.status == status }
                if (books.isEmpty()) null else section(status.name, labels.getValue(status), books.map { item(it) }) { onFilter(LibraryFilter.Status(status)) }
            } +
                // Lists of one's own are shelves of their own, below the built-in ones.
                // A book that is on a list stands there as well as on the shelf of its state.
                state.shelves.map { shelf ->
                    section(listKey(shelf.id), shelf.name, onList(shelf.id), emptyHint = emptyList) { onFilter(LibraryFilter.OnShelf(shelf.id)) }
                }
            // A single list keeps its heading, so it can be decorated too.
            state.filter is LibraryFilter.Status && state.query.isBlank() ->
                listOf(section(state.filter.status.name, labels.getValue(state.filter.status), state.visible.map { item(it) }, onOpen = null))
            state.filter is LibraryFilter.OnShelf && state.query.isBlank() ->
                listOf(section(listKey(state.filter.shelfId), state.shelves.firstOrNull { it.id == state.filter.shelfId }?.name.orEmpty(), onList(state.filter.shelfId), onOpen = null))
            else -> listOf(ShelfSection("all", state.visible.map { item(it) }))
        }
    }
    // Below the last shelf there is room for the button, or for what covers the shelves there, so that every shelf can be scrolled free.
    val bottomSpace = remember(covered) { PaddingValues(top = 4.dp, bottom = if (covered == null) 96.dp else covered + 16.dp) }
    val decorating by viewModel.decorating.collectAsStateWithLifecycle()
    // The book that was last read in, to pick up where one left off.
    val current = remember(state.all) { state.all.filter { it.status == ReadingStatus.READING }.maxByOrNull { it.updatedAt } }
    val header: @Composable () -> Unit = {
        if (grouped) {
            Greeting(state.settings.profileName, state.all.size)
            current?.let { book -> ContinueCard(book, coverModelOf(coverDir, book), still = picked.choosing) { onOpenBook(book.id) } }
        } else {
            Text(
                pluralStringResource(R.plurals.book_count, state.visible.size, state.visible.size),
                style = MaterialTheme.typography.labelLarge,
                color = quietInk(),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).paperLabel(),
            )
        }
    }
    val chooseLabel = stringResource(R.string.select_books)
    when (state.settings.viewMode) {
        ViewMode.COVERS -> CoverShelf(
            sections, { tap(it.key) }, contentPadding = bottomSpace, header = header, lookAt = decorating?.looking,
            overhang = overhang, covered = covered ?: 0.dp, picked = picked, onHold = { hold(it.key) }, holdLabel = chooseLabel,
        )
        ViewMode.SPINES -> SpineShelf(
            sections, { tap(it.key) }, contentPadding = bottomSpace, header = header, onTurn = turn, lookAt = decorating?.looking,
            overhang = overhang, covered = covered ?: 0.dp, picked = picked,
        )
        // The list has no wall and no bookcase that would go on behind anything: it ends at the labels, and at what covers its lower end.
        ViewMode.LIST -> LazyColumn(
            contentPadding = PaddingValues(top = 4.dp, bottom = if (covered == null) 96.dp else 16.dp),
            modifier = Modifier.fillMaxSize().padding(bottom = covered ?: 0.dp).testTag("bookList"),
        ) {
            item(key = "header") { header() }
            items(state.visible, key = { it.id }) { book ->
                BookRow(book, coverModelOf(coverDir, book), Modifier.animateItem(), picked, onHold = { hold(book.id) }, holdLabel = chooseLabel) { tap(book.id) }
            }
        }
    }
}

/** A book in the list, and the line below it. While several are being chosen ([picked]), one that is chosen has a mark on its cover and a tint behind it. */
@Composable
private fun BookRow(book: Book, cover: Any?, modifier: Modifier = Modifier, picked: Picked, onHold: () -> Unit, holdLabel: String, onClick: () -> Unit) {
    // In the list a book that is away keeps its words at full strength: the dashed line goes
    // around the whole row, and only the cover is see-through.
    val words = awayWords(LocalResources.current, book)
    val amount = awayAmount(words != null)
    val chosen = picked.of(book.id) == true
    Column(modifier.then(if (chosen) Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = CHOSEN_TINT)) else Modifier)) {
        Row(
            Modifier
                .fillMaxWidth()
                // The finger feels where the long press is handled.
                .combinedClickable(onLongClickLabel = holdLabel, onLongClick = onHold, hapticFeedbackEnabled = false, onClick = onClick)
                .saysPicked(picked, book.id)
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .dashedOutline({ amount.value }, RoundedCornerShape(12.dp), awayLine())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                BookCover(book.title, book.authors, cover, Modifier.width(52.dp).seeThrough { amount.value }, elevation = 2.dp, tiny = true)
                if (chosen) ChosenMark(book.id, Modifier.align(Alignment.BottomEnd).offset(x = 10.dp, y = 8.dp))
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (book.authors.isNotBlank()) {
                    Text(book.authors, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (words != null) {
                    Text(words, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("awayWords"))
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(book.status.labelRes()), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    if (book.rating > 0f) {
                        Spacer(Modifier.width(10.dp))
                        RatingBar(book.rating, starSize = 14.dp)
                    }
                }
                book.progress?.takeIf { book.status == ReadingStatus.READING }?.let {
                    Spacer(Modifier.height(6.dp))
                    AnimatedProgress(it, Modifier.fillMaxWidth())
                }
            }
        }
        HorizontalDivider(Modifier.padding(start = 84.dp), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** How much of the accent colour lies behind the row of a chosen book. */
private const val CHOSEN_TINT = 0.12f

/**
 * A word of welcome that knows what time it is, and how many books are waiting. On the
 * great days of the festive season it is the greeting of the day.
 */
@Composable
private fun Greeting(name: String, bookCount: Int) {
    val hour = remember { (clockTime ?: java.time.LocalTime.now()).hour }
    val text = when (LocalFestive.current?.let(FestiveSeason::greeting)) {
        FestiveGreeting.CHRISTMAS -> if (name.isBlank()) stringResource(R.string.greeting_christmas) else stringResource(R.string.greeting_christmas_name, name)
        FestiveGreeting.NEW_YEARS_EVE -> if (name.isBlank()) stringResource(R.string.greeting_new_years_eve) else stringResource(R.string.greeting_new_years_eve_name, name)
        FestiveGreeting.NEW_YEAR -> if (name.isBlank()) stringResource(R.string.greeting_new_year) else stringResource(R.string.greeting_new_year_name, name)
        null -> usualGreeting(hour, name)
    }
    Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 4.dp).testTag("greeting")) {
        // On the wall the greeting and what it says about the books are on one label.
        Column(Modifier.paperLabel()) {
            Text(text, style = MaterialTheme.typography.headlineSmall)
            Text(
                pluralStringResource(R.plurals.greeting_books, bookCount, bookCount),
                style = MaterialTheme.typography.bodyMedium,
                color = quietInk(),
            )
        }
    }
}

@Composable
private fun usualGreeting(hour: Int, name: String): String {
    return when (hour) {
        in 5..10 -> if (name.isBlank()) stringResource(R.string.greeting_morning) else stringResource(R.string.greeting_morning_name, name)
        in 11..17 -> if (name.isBlank()) stringResource(R.string.greeting_day) else stringResource(R.string.greeting_day_name, name)
        in 18..22 -> if (name.isBlank()) stringResource(R.string.greeting_evening) else stringResource(R.string.greeting_evening_name, name)
        else -> if (name.isBlank()) stringResource(R.string.greeting_night) else stringResource(R.string.greeting_night_name, name)
    }
}

/** The book being read, with a bookmark of how far along it is. One tap opens it, unless it stands [still]. */
@Composable
private fun ContinueCard(book: Book, cover: Any?, still: Boolean, onOpen: () -> Unit) {
    // The book being read can be one that is not here: lent on, or given back before the end.
    // Then the card is its outline, as on the website, and only the picture is see-through.
    val words = awayWords(LocalResources.current, book)
    val amount = awayAmount(words != null)
    val scheme = MaterialTheme.colorScheme
    Card(
        onClick = onOpen,
        enabled = !still,
        // It looks the same either way: nothing is wrong with the book.
        colors = CardDefaults.cardColors(scheme.surfaceContainer, scheme.onSurface, disabledContainerColor = scheme.surfaceContainer, disabledContentColor = scheme.onSurface),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .dashedOutline({ amount.value }, CardDefaults.shape, awayLine(), inset = 4.dp)
            .testTag("continueReading"),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            BookCover(book.title, book.authors, cover, Modifier.width(44.dp).seeThrough { amount.value }, elevation = 2.dp, tiny = true)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.continue_reading), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (words != null) {
                    Text(words, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("awayWords"))
                }
                book.progress?.let { progress ->
                    Spacer(Modifier.height(6.dp))
                    AnimatedProgress(progress, Modifier.fillMaxWidth().height(6.dp))
                    if (book.pageCount > 0) {
                        Text(
                            stringResource(R.string.continue_page, book.currentPage, book.pageCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

/** How far apart the things on the shelf of an empty library stand. */
private const val STILL_LIFE_SPACING_DP = 10f

@Composable
private fun EmptyLibrary(onAdd: () -> Unit) {
    val onWall = LocalOnWall.current
    Column(
        Modifier.fillMaxSize().padding(vertical = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // A shelf that is ready and waiting: light on, tea poured, the cat already asleep.
        val waiting = listOf(OrnamentKind.LAMP, OrnamentKind.BOOKSTACK, OrnamentKind.MUG, OrnamentKind.CAT)
        val stillLife: @Composable (Modifier) -> Unit = { modifier ->
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(STILL_LIFE_SPACING_DP.dp), modifier = modifier.testTag("emptyStillLife")) {
                waiting.forEachIndexed { i, kind -> OrnamentView(kind, index = if (onWall) i else -1) }
            }
        }
        if (onWall) {
            // On the wall it is a small bookcase of one compartment, and the words below are on a label.
            BookcaseCrown()
            BoxWithConstraints {
                val width = maxWidth.value
                Compartment(0, row = remember(width) { litStillLife(waiting, STILL_LIFE_SPACING_DP, width) }) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                        stillLife(Modifier.padding(top = (UNDER_BOARD_DP + HEADROOM_DP).dp, bottom = STAND_DP.dp))
                    }
                }
            }
            BookcasePlinth(null, 1)
        } else {
            stillLife(Modifier)
            ShelfBoard(Modifier.padding(horizontal = 32.dp))
        }
        Spacer(Modifier.height(20.dp))
        Column(Modifier.padding(horizontal = 32.dp).paperLabel(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.library_empty_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.library_empty_text),
                style = MaterialTheme.typography.bodyLarge,
                color = quietInk(),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            TextButton(onClick = onAdd, colors = ButtonDefaults.textButtonColors(contentColor = accentInk())) { Text(stringResource(R.string.library_empty_action)) }
        }
    }
}

@Composable
private fun NothingMatches() {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(
            stringResource(R.string.library_nothing_matches),
            style = MaterialTheme.typography.bodyLarge,
            color = quietInk(),
            textAlign = TextAlign.Center,
            modifier = Modifier.paperLabel(),
        )
    }
}
