@file:OptIn(ExperimentalMaterial3Api::class)

package ch.schmidtbit.shelfmark.ui.library

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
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
import ch.schmidtbit.shelfmark.ui.components.BookCover
import ch.schmidtbit.shelfmark.ui.components.BookcaseCrown
import ch.schmidtbit.shelfmark.ui.components.BookcasePlinth
import ch.schmidtbit.shelfmark.ui.components.Compartment
import ch.schmidtbit.shelfmark.ui.components.CoverShelf
import ch.schmidtbit.shelfmark.ui.components.DustMotes
import ch.schmidtbit.shelfmark.ui.components.Fireworks
import ch.schmidtbit.shelfmark.ui.components.HEADROOM_DP
import ch.schmidtbit.shelfmark.ui.components.LampLight
import ch.schmidtbit.shelfmark.ui.components.LivelyScope
import ch.schmidtbit.shelfmark.ui.components.LocalFestive
import ch.schmidtbit.shelfmark.ui.components.LocalFireworks
import ch.schmidtbit.shelfmark.ui.components.LocalOnWall
import ch.schmidtbit.shelfmark.ui.components.LocalReadingSession
import ch.schmidtbit.shelfmark.ui.components.LocalWallScroll
import ch.schmidtbit.shelfmark.ui.components.OrnamentView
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
import ch.schmidtbit.shelfmark.ui.components.litStillLife
import ch.schmidtbit.shelfmark.ui.components.paperLabel
import ch.schmidtbit.shelfmark.ui.components.quietInk
import ch.schmidtbit.shelfmark.ui.components.rememberFireworks
import ch.schmidtbit.shelfmark.ui.components.seeThrough
import ch.schmidtbit.shelfmark.ui.coverModelOf
import ch.schmidtbit.shelfmark.ui.labelRes
import ch.schmidtbit.shelfmark.ui.theme.LocalShelfColors
import ch.schmidtbit.shelfmark.util.FestiveGreeting
import ch.schmidtbit.shelfmark.util.FestivePhase
import ch.schmidtbit.shelfmark.util.FestiveSeason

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

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (searching) {
                        OutlinedTextField(
                            value = state.query,
                            onValueChange = viewModel::setQuery,
                            placeholder = { Text(stringResource(R.string.library_search_hint)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            modifier = Modifier.fillMaxWidth().testTag("librarySearch"),
                        )
                    } else {
                        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
                    }
                },
                actions = {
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
                            onDecorate = { viewModel.decorate(DecorateTab.WALL) },
                        )
                    }
                    IconButton(onClick = onSettings, modifier = Modifier.testTag("openSettings")) {
                        Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.settings_title))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        floatingActionButton = {
            // Out of the way while the shelf is being decorated.
            if (covered == null) ExtendedFloatingActionButton(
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
            // At the New Year there are fireworks in the bookcase, and the room is dark so that their light shows.
            val fireworks = if (onWall && festivePhase() == FestivePhase.NEW_YEAR) rememberFireworks(LocalFestive.current?.toEpochDay()?.toInt() ?: 0) else null
            CompositionLocalProvider(
                LocalWallScroll provides wallScroll,
                LocalFireworks provides fireworks,
                LocalReadingSession provides (state.settings.timer?.running == true),
            ) {
                Box(Modifier.fillMaxSize().padding(padding).nestedScroll(wallScroll.connection)) {
                    // The wall has a lamp of its own above it; the page has the lamplight it always had.
                    if (onWall) ShelfWall(Modifier.matchParentSize()) else LampLight(Modifier.matchParentSize())
                    // The fireworks burn close to the wall, behind the shelves, the books and their labels.
                    if (fireworks != null) Fireworks(fireworks, Modifier.matchParentSize())
                    // In the festive season a little snow falls where the dust would drift, behind the shelf: never over a book.
                    if (festive) Snow(Modifier.matchParentSize())
                    CompositionLocalProvider(LocalOnWall provides onWall) {
                        Column(Modifier.fillMaxSize()) {
                            if (state.settings.signedOutNotice && container.server.available) {
                                SignedOutNotice(onSignIn = onSignIn, onClose = { container.launch { container.settings.setSignedOutNotice(false) } })
                            }
                            FilterRow(state, viewModel::setFilter)
                            when {
                                state.loading -> Unit
                                state.all.isEmpty() -> EmptyLibrary(onAdd)
                                state.visible.isEmpty() -> NothingMatches()
                                else -> Shelves(state, viewModel, onOpenBook, covered)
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
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).testTag("signedOutNotice"),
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
    onDecorate: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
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
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(stringResource(R.string.decorate_title)) },
            onClick = { onDismiss(); onDecorate() },
            leadingIcon = { Icon(Icons.Rounded.LocalFlorist, contentDescription = null) },
            modifier = Modifier.testTag("menuDecorate"),
        )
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

@Composable
private fun FilterRow(state: LibraryState, onFilter: (LibraryFilter) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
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

@Composable
private fun Shelves(state: LibraryState, viewModel: LibraryViewModel, onOpenBook: (Long) -> Unit, covered: Dp?) {
    val onFilter = viewModel::setFilter
    val coverDir = LocalContainer.current.covers.dir
    val reading = MaterialTheme.colorScheme.secondary
    val lent = LocalShelfColors.current.spice
    val resources = LocalResources.current
    val container = LocalContainer.current
    val faceOutReading = state.settings.faceOutReading
    fun item(book: Book) = ShelfItem(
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
        faceOut = book.standsFaceOut(faceOutReading),
        canTurn = book.canTurn(faceOutReading),
    )
    // A long press turns a book in the spine view. The finger feels it, the eye reads what happened.
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val turn: (ShelfItem) -> Unit = { shelved ->
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        container.launch { container.library.modify(shelved.key) { it.copy(faceOut = !it.faceOut) } }
        Toast.makeText(context, if (shelved.faceOut) R.string.book_face_out_off else R.string.book_face_out_on, Toast.LENGTH_SHORT).show()
    }
    // With no filter the bookcase has a shelf per list, like sorting books by where they stand in life.
    val grouped = state.filter == LibraryFilter.All && state.query.isBlank()
    val labels = StatusOrder.associateWith { stringResource(it.labelRes()) }
    val emptyList = stringResource(R.string.list_empty_shelf)
    val sections = remember(state.visible, state.ornaments, state.filter, state.shelves, state.links, coverDir, grouped, labels, emptyList, resources, faceOutReading) {
        fun section(key: String, title: String, books: List<Book>, emptyHint: String? = null, onOpen: (() -> Unit)?) = ShelfSection(
            key = key,
            items = books.map(::item),
            title = title,
            onOpen = onOpen,
            ornaments = state.ornaments.filter { it.shelfKey == key }.map { it.position to it.kind },
            onDecorate = { viewModel.decorateShelf(key) },
            emptyHint = emptyHint,
        )
        when {
            grouped -> StatusOrder.mapNotNull { status ->
                val books = state.visible.filter { it.status == status }
                if (books.isEmpty()) null else section(status.name, labels.getValue(status), books) { onFilter(LibraryFilter.Status(status)) }
            } +
                // Lists of one's own are shelves of their own, below the built-in ones.
                // A book that is on a list stands there as well as on the shelf of its state.
                state.shelves.map { shelf ->
                    val ids = state.links.filter { it.shelfId == shelf.id }.mapTo(HashSet()) { it.bookId }
                    section(listKey(shelf.id), shelf.name, state.visible.filter { it.id in ids }, emptyHint = emptyList) { onFilter(LibraryFilter.OnShelf(shelf.id)) }
                }
            // A single list keeps its heading, so it can be decorated too.
            state.filter is LibraryFilter.Status && state.query.isBlank() ->
                listOf(section(state.filter.status.name, labels.getValue(state.filter.status), state.visible, onOpen = null))
            state.filter is LibraryFilter.OnShelf && state.query.isBlank() ->
                listOf(section(listKey(state.filter.shelfId), state.shelves.firstOrNull { it.id == state.filter.shelfId }?.name.orEmpty(), state.visible, onOpen = null))
            else -> listOf(ShelfSection("all", state.visible.map(::item)))
        }
    }
    // Below the last shelf there is room for the button, or for the view to decorate it, so that every shelf can be scrolled free.
    val bottomSpace = remember(covered) { PaddingValues(top = 4.dp, bottom = if (covered == null) 96.dp else covered + 16.dp) }
    val decorating by viewModel.decorating.collectAsStateWithLifecycle()
    // The book that was last read in, to pick up where one left off.
    val current = remember(state.all) { state.all.filter { it.status == ReadingStatus.READING }.maxByOrNull { it.updatedAt } }
    val header: @Composable () -> Unit = {
        if (grouped) {
            Greeting(state.settings.profileName, state.all.size)
            current?.let { book -> ContinueCard(book, coverModelOf(coverDir, book)) { onOpenBook(book.id) } }
        } else {
            Text(
                pluralStringResource(R.plurals.book_count, state.visible.size, state.visible.size),
                style = MaterialTheme.typography.labelLarge,
                color = quietInk(),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).paperLabel(),
            )
        }
    }
    when (state.settings.viewMode) {
        ViewMode.COVERS -> CoverShelf(sections, { onOpenBook(it.key) }, contentPadding = bottomSpace, header = header, lookAt = decorating?.looking)
        ViewMode.SPINES -> SpineShelf(sections, { onOpenBook(it.key) }, contentPadding = bottomSpace, header = header, onTurn = turn, lookAt = decorating?.looking)
        ViewMode.LIST -> LazyColumn(contentPadding = bottomSpace, modifier = Modifier.fillMaxSize().testTag("bookList")) {
            item(key = "header") { header() }
            items(state.visible, key = { it.id }) { book ->
                BookRow(book, coverModelOf(coverDir, book), Modifier.animateItem()) { onOpenBook(book.id) }
                HorizontalDivider(Modifier.padding(start = 84.dp), color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
fun BookRow(book: Book, cover: Any?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    // In the list a book that is away keeps its words at full strength: the dashed line goes
    // around the whole row, and only the cover is see-through.
    val words = awayWords(LocalResources.current, book)
    val amount = awayAmount(words != null)
    Row(
        modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .dashedOutline({ amount.value }, RoundedCornerShape(12.dp), awayLine())
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BookCover(book.title, book.authors, cover, Modifier.width(52.dp).seeThrough { amount.value }, elevation = 2.dp, tiny = true)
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
}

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

/** The book being read, with a bookmark of how far along it is. One tap opens it. */
@Composable
private fun ContinueCard(book: Book, cover: Any?, onOpen: () -> Unit) {
    // The book being read can be one that is not here: lent on, or given back before the end.
    // Then the card is its outline, as on the website, and only the picture is see-through.
    val words = awayWords(LocalResources.current, book)
    val amount = awayAmount(words != null)
    Card(
        onClick = onOpen,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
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
