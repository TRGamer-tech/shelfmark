package ch.schmidtbit.shelfmark.ui.library

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocalFlorist
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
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
import ch.schmidtbit.shelfmark.ui.components.BeginsAnew
import ch.schmidtbit.shelfmark.ui.components.BookCover
import ch.schmidtbit.shelfmark.ui.components.BookcaseCrown
import ch.schmidtbit.shelfmark.ui.components.BookcasePlinth
import ch.schmidtbit.shelfmark.ui.components.ChosenMark
import ch.schmidtbit.shelfmark.ui.components.Compartment
import ch.schmidtbit.shelfmark.ui.components.CoverShelf
import ch.schmidtbit.shelfmark.ui.components.DustMotes
import ch.schmidtbit.shelfmark.ui.components.Fireworks
import ch.schmidtbit.shelfmark.ui.components.HEADROOM_DP
import ch.schmidtbit.shelfmark.ui.components.LivelyScope
import ch.schmidtbit.shelfmark.ui.components.LocalFestive
import ch.schmidtbit.shelfmark.ui.components.LocalFireworks
import ch.schmidtbit.shelfmark.ui.components.LocalMotion
import ch.schmidtbit.shelfmark.ui.components.LocalOnWall
import ch.schmidtbit.shelfmark.ui.components.LocalPerspective
import ch.schmidtbit.shelfmark.ui.components.LocalReadingSession
import ch.schmidtbit.shelfmark.ui.components.LocalWallScroll
import ch.schmidtbit.shelfmark.ui.components.OrnamentView
import ch.schmidtbit.shelfmark.ui.components.Picked
import ch.schmidtbit.shelfmark.ui.components.RunsOn
import ch.schmidtbit.shelfmark.ui.components.STAND_DP
import ch.schmidtbit.shelfmark.ui.components.ShelfItem
import ch.schmidtbit.shelfmark.ui.components.ShelfSection
import ch.schmidtbit.shelfmark.ui.components.ShelfWall
import ch.schmidtbit.shelfmark.ui.components.Snow
import ch.schmidtbit.shelfmark.ui.components.SpineShelf
import ch.schmidtbit.shelfmark.ui.components.Stack
import ch.schmidtbit.shelfmark.ui.components.UNDER_BOARD_DP
import ch.schmidtbit.shelfmark.ui.components.WallScroll
import ch.schmidtbit.shelfmark.ui.components.awayAmount
import ch.schmidtbit.shelfmark.ui.components.awayLine
import ch.schmidtbit.shelfmark.ui.components.bookColor
import ch.schmidtbit.shelfmark.ui.components.dashedOutline
import ch.schmidtbit.shelfmark.ui.components.eyeOf
import ch.schmidtbit.shelfmark.ui.components.festivePhase
import ch.schmidtbit.shelfmark.ui.components.litStillLife
import ch.schmidtbit.shelfmark.ui.components.rememberAsTimeGoesBy
import ch.schmidtbit.shelfmark.ui.components.rememberFireworks
import ch.schmidtbit.shelfmark.ui.components.runsOn
import ch.schmidtbit.shelfmark.ui.components.saysPicked
import ch.schmidtbit.shelfmark.ui.components.seeThrough
import ch.schmidtbit.shelfmark.ui.components.timeNow
import ch.schmidtbit.shelfmark.ui.coverModelOf
import ch.schmidtbit.shelfmark.ui.friends.NotFetched
import ch.schmidtbit.shelfmark.ui.labelRes
import ch.schmidtbit.shelfmark.ui.paper.CardHeading
import ch.schmidtbit.shelfmark.ui.paper.CardLine
import ch.schmidtbit.shelfmark.ui.paper.CardRule
import ch.schmidtbit.shelfmark.ui.paper.Choice
import ch.schmidtbit.shelfmark.ui.paper.Choices
import ch.schmidtbit.shelfmark.ui.paper.Hand
import ch.schmidtbit.shelfmark.ui.paper.Highlighters
import ch.schmidtbit.shelfmark.ui.paper.IndexCard
import ch.schmidtbit.shelfmark.ui.paper.LeatherButton
import ch.schmidtbit.shelfmark.ui.paper.LocalIndexCard
import ch.schmidtbit.shelfmark.ui.paper.LocalUnderneath
import ch.schmidtbit.shelfmark.ui.paper.PageBar
import ch.schmidtbit.shelfmark.ui.paper.Paper
import ch.schmidtbit.shelfmark.ui.paper.PaperTheme
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.RuledField
import ch.schmidtbit.shelfmark.ui.paper.Slip
import ch.schmidtbit.shelfmark.ui.paper.Stars
import ch.schmidtbit.shelfmark.ui.paper.Tack
import ch.schmidtbit.shelfmark.ui.paper.Tacked
import ch.schmidtbit.shelfmark.ui.paper.Typed
import ch.schmidtbit.shelfmark.ui.paper.WallPage
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.covered
import ch.schmidtbit.shelfmark.ui.paper.fitted
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.paper.onSheet
import ch.schmidtbit.shelfmark.ui.paper.rememberSeveralState
import ch.schmidtbit.shelfmark.ui.paper.saidAs
import ch.schmidtbit.shelfmark.ui.paper.underlined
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
    val index = LocalIndexCard.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Several books at once. Who is chosen is only asked where it shows: a tap on a book composes nothing else (see Picked).
    val chosen = viewModel.chosen.collectAsStateWithLifecycle()
    val picked = remember(chosen) { Picked { chosen.value } }
    val choosing = picked.choosing
    val choosingCard = rememberSeveralState()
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

    // What the bars used to hold is on the card of the shelf in the index at the lower edge.
    IndexCard {
        // Whoever has said what to show wants to see it: the card goes back into its box.
        ShowOnTheShelf(state, viewModel, onChosen = index::push)
        CardRule()
        CardLine(Icons.Rounded.Checklist, stringResource(R.string.select_books), { index.push(); viewModel.beginChoosing() }, Modifier.testTag("menuSelect"), enabled = state.all.isNotEmpty())
        CardLine(Icons.Rounded.LocalFlorist, stringResource(R.string.decorate_title), { index.push(); viewModel.decorate(DecorateTab.WALL) }, Modifier.testTag("menuDecorate"))
        CardLine(Icons.Rounded.Settings, stringResource(R.string.settings_title), onSettings, Modifier.testTag("openSettings"))
    }

    // The shelf is the one place that lives: dust in the lamplight, a candle that flickers.
    LivelyScope {
        val festive = LocalFestive.current != null
        // In the views of the spines and the covers there is a bookcase in front of the wall; the list is a sheet that is pinned to it.
        val bookcase = state.settings.viewMode != ViewMode.LIST
        // The wall moves with the shelves as they scroll, a touch slower.
        val wallScroll = remember { WallScroll() }
        // At the New Year there are fireworks in the bookcase, and the room is dark so that their light shows.
        val fireworks = if (bookcase && festivePhase() == FestivePhase.NEW_YEAR) rememberFireworks(LocalFestive.current?.toEpochDay()?.toInt() ?: 0) else null
        CompositionLocalProvider(
            LocalWallScroll provides wallScroll,
            LocalFireworks provides fireworks,
            LocalReadingSession provides (state.settings.timer?.running == true),
        ) {
            // Out of the way while the shelf is being decorated and while books are being chosen.
            val free = covered == null && !choosing
            WallPage(
                title = stringResource(R.string.tab_library),
                action = if (!free) null else ({
                    LeatherButton(
                        text = { Text(stringResource(R.string.add_book)) },
                        icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                        onClick = onAdd,
                        modifier = Modifier.testTag("addBook"),
                    )
                }),
                messages = snackbar,
                // The bookcase has a lamp of its own above it.
                lamp = !bookcase,
                wall = if (bookcase) ({ ShelfWall(Modifier.matchParentSize()) }) else null,
            ) { padding ->
                // The card index covers the lower end of the shelves, or what stands there in its place: they stay where they are behind it.
                val gestures = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                val under = covered ?: (gestures + if (choosing) choosingCard.covered() else LocalUnderneath.current)
                Box(Modifier.fillMaxSize().nestedScroll(wallScroll.connection)) {
                    // The fireworks burn close to the wall, behind the shelves, the books and their labels.
                    if (fireworks != null) Fireworks(fireworks, Modifier.matchParentSize())
                    // In the festive season a little snow falls where the dust would drift, behind the shelf: never over a book.
                    if (festive) Snow(Modifier.matchParentSize())
                    CompositionLocalProvider(LocalOnWall provides true) {
                        val above = padding.calculateTopPadding()
                        // Whoever was signed out without a doing of their own should hear of it, whatever else is on the shelf.
                        val notice: (@Composable () -> Unit)? = if (!state.settings.signedOutNotice || !container.server.available) null else ({
                            SignedOutNotice(onSignIn = onSignIn, onClose = { container.launch { container.settings.setSignedOutNotice(false) } })
                        })
                        when {
                            state.loading -> Unit
                            state.all.isEmpty() -> EmptyLibrary(onAdd, above, under, notice)
                            else -> Shelves(state, viewModel, onOpenBook, above, under, picked, notice)
                        }
                    }
                    // In front of the books, where dust is. It is only drawn, so every tap goes through to the shelf.
                    if (!festive) DustMotes(Modifier.matchParentSize())
                }
            }
        }
    }
    if (choosing) ChoosingCard(viewModel, state, chosen, choosingCard, show = { ShowOnTheShelf(state, viewModel, onChosen = null) }, onDone = ::tell)
}

// ---- the card ----

/** One of the things the shelf can show: the books of a list, with its [name] and how many they are. [own]: a list of the reader's own. */
private class Shown(val filter: LibraryFilter, val name: String, val count: Int, val own: Boolean = false)

/** Everything the shelf can show now. Books that are lent or borrowed are only among it while there are any. */
@Composable
private fun shown(state: LibraryState): List<Shown> = buildList {
    add(Shown(LibraryFilter.All, stringResource(R.string.filter_all), state.all.size))
    StatusOrder.forEach { status -> add(Shown(LibraryFilter.Status(status), stringResource(status.labelRes()), state.count(status))) }
    if (state.lentOut > 0 || state.filter == LibraryFilter.LentOut) add(Shown(LibraryFilter.LentOut, stringResource(R.string.filter_lent_out), state.lentOut))
    if (state.borrowed > 0 || state.filter == LibraryFilter.Borrowed) add(Shown(LibraryFilter.Borrowed, stringResource(R.string.filter_borrowed), state.borrowed))
    state.shelves.forEach { shelf -> add(Shown(LibraryFilter.OnShelf(shelf.id), shelf.name, state.count(shelf), own = true)) }
}

/** The views in the order of the card, each with its name. */
private val Views = listOf(ViewMode.SPINES to R.string.view_spines, ViewMode.COVERS to R.string.view_covers, ViewMode.LIST to R.string.view_list)

/** What is looked for, which books are shown, and how: the upper part of the card. [onChosen] hears that something of it was chosen. */
@Composable
private fun ColumnScope.ShowOnTheShelf(state: LibraryState, viewModel: LibraryViewModel, onChosen: (() -> Unit)?) {
    val keyboard = LocalSoftwareKeyboardController.current
    val query by viewModel.query.collectAsStateWithLifecycle()
    RuledField(
        value = query,
        onValueChange = viewModel::setQuery,
        placeholder = stringResource(R.string.library_search_hint),
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = if (query.isEmpty()) null else ({
            Box(Modifier.size(40.dp, 29.dp).clickable(role = Role.Button) { viewModel.setQuery("") }.testTag("clearSearch"), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_clear), modifier = Modifier.size(20.dp))
            }
        }),
        singleLine = true,
        textStyle = Typed(14.5f, 20f, spacing = -0.4f),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); onChosen?.invoke() }),
        modifier = Modifier.fillMaxWidth().testTag("librarySearch"),
    )
    CardHeading(stringResource(R.string.library_show))
    Choices {
        shown(state).forEach { each ->
            Choice(
                state.filter == each.filter, { viewModel.setFilter(each.filter, search = true); onChosen?.invoke() },
                label = { Text(each.name) }, modifier = Modifier.testTag("filter_${each.filter.key}"), count = each.count,
            )
        }
    }
    CardHeading(stringResource(R.string.library_view))
    Choices {
        Views.forEach { (mode, name) ->
            Choice(state.settings.viewMode == mode, { viewModel.setViewMode(mode); onChosen?.invoke() }, label = { Text(stringResource(name)) }, modifier = Modifier.testTag("view_${mode.name}"))
        }
    }
    CardHeading(stringResource(R.string.library_sort))
    Choices {
        SortOrder.entries.forEach { order ->
            Choice(state.settings.sort == order, { viewModel.setSort(order); onChosen?.invoke() }, label = { Text(stringResource(order.labelRes())) }, modifier = Modifier.testTag("sort_${order.name}"))
        }
    }
}

// ---- the shelves ----

/** The books, in the view the reader likes. So much [above] them and at their lower end is [covered], and they go on behind it. */
@Composable
private fun Shelves(
    state: LibraryState, viewModel: LibraryViewModel, onOpenBook: (Long) -> Unit, above: Dp, covered: Dp, picked: Picked, notice: (@Composable () -> Unit)?,
) {
    val onFilter: (LibraryFilter) -> Unit = { viewModel.setFilter(it) }
    val coverDir = LocalContainer.current.covers.dir
    val reading = MaterialTheme.colorScheme.secondary
    val lent = LocalShelfColors.current.spice
    val resources = LocalResources.current
    val container = LocalContainer.current
    val faceOutReading = state.settings.faceOutReading
    val readingSays = stringResource(R.string.status_reading)
    // With no filter the bookcase has a shelf per list, like sorting books by where they stand in life.
    val grouped = state.filter == LibraryFilter.All && state.query.isBlank()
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
        // On the shelf of its status the heading has said it, and a lent book says so itself.
        says = readingSays.takeIf {
            book.status == ReadingStatus.READING && book.lentTo.isBlank() && (link != null || !grouped) && state.filter != LibraryFilter.Status(ReadingStatus.READING)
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
    val labels = StatusOrder.associateWith { stringResource(it.labelRes()) }
    val emptyList = stringResource(R.string.list_empty_shelf)
    val sections = remember(state.visible, state.ornaments, state.filter, state.shelves, state.links, coverDir, grouped, labels, emptyList, resources, faceOutReading) {
        fun section(key: String, title: String, items: List<ShelfItem>, emptyHint: String? = null, own: Boolean = false, onOpen: (() -> Unit)?) = ShelfSection(
            key = key,
            items = items,
            title = title,
            onOpen = onOpen,
            ornaments = state.ornaments.filter { it.shelfKey == key }.map { it.position to it.kind },
            onDecorate = { viewModel.decorateShelf(key) },
            emptyHint = emptyHint,
            own = own,
        )
        /** The visible books that are on a list of one's own, as they stand there. */
        fun onList(shelfId: Long): List<ShelfItem> {
            val here = state.links.filter { it.shelfId == shelfId }.associateBy { it.bookId }
            return state.visible.mapNotNull { book -> here[book.id]?.let { item(book, it) } }
        }
        when {
            // Then the note on the wall says so, and there is no bookcase.
            state.visible.isEmpty() -> emptyList()
            grouped -> StatusOrder.mapNotNull { status ->
                val books = state.visible.filter { it.status == status }
                if (books.isEmpty()) null else section(status.name, labels.getValue(status), books.map { item(it) }) { onFilter(LibraryFilter.Status(status)) }
            } +
                // Lists of one's own are shelves of their own, below the built-in ones.
                // A book that is on a list stands there as well as on the shelf of its state.
                state.shelves.map { shelf ->
                    section(listKey(shelf.id), shelf.name, onList(shelf.id), emptyHint = emptyList, own = true) { onFilter(LibraryFilter.OnShelf(shelf.id)) }
                }
            // A single list keeps its heading, so it can be decorated too.
            state.filter is LibraryFilter.Status && state.query.isBlank() ->
                listOf(section(state.filter.status.name, labels.getValue(state.filter.status), state.visible.map { item(it) }, onOpen = null))
            state.filter is LibraryFilter.OnShelf && state.query.isBlank() ->
                listOf(section(listKey(state.filter.shelfId), state.shelves.firstOrNull { it.id == state.filter.shelfId }?.name.orEmpty(), onList(state.filter.shelfId), own = true, onOpen = null))
            else -> listOf(ShelfSection("all", state.visible.map { item(it) }))
        }
    }
    // Below the last shelf there is room for the button, so that every shelf can be scrolled free of it.
    val foot = remember(picked.choosing) { PaddingValues(bottom = if (picked.choosing) 16.dp else 82.dp) }
    val decorating by viewModel.decorating.collectAsStateWithLifecycle()
    // The book that was last read in, to pick up where one left off.
    val current = remember(state.all) { state.all.filter { it.status == ReadingStatus.READING }.maxByOrNull { it.updatedAt } }
    val header: @Composable () -> Unit = {
        Notes(notice) {
            if (grouped) Welcome(state, current, cover = current?.let { coverModelOf(coverDir, it) }, still = picked.choosing, onOpen = onOpenBook)
            else ShownNote(state) { onFilter(LibraryFilter.All) }
        }
    }
    val chooseLabel = stringResource(R.string.select_books)
    val shown = state.filter to state.query.trim()
    when (state.settings.viewMode) {
        ViewMode.COVERS -> CoverShelf(
            sections, { tap(it.key) }, contentPadding = foot, header = header, lookAt = decorating?.looking,
            above = above, covered = covered, shown = shown, picked = picked, onHold = { hold(it.key) }, holdLabel = chooseLabel,
        )
        ViewMode.SPINES -> SpineShelf(
            sections, { tap(it.key) }, contentPadding = foot, header = header, onTurn = turn, lookAt = decorating?.looking,
            above = above, covered = covered, shown = shown, picked = picked,
        )
        ViewMode.LIST -> BookList(state.visible, { coverModelOf(coverDir, it) }, header, foot, above, covered, shown, picked, hold, chooseLabel, tap)
    }
}

// ---- the list ----

/** A line of the list is at least this high, and this much of the sheet is free above the first and below the last. */
private const val LINE_DP = 64f
private const val HEAD_DP = 28f
private const val FOOT_DP = 22f

/** On a wide screen the sheet is no wider than this. */
private val SHEET_WIDEST = 560.dp

/** The view as a list: the books stand on one long ruled sheet that is pinned to the wall, a line for each. */
@Composable
private fun BookList(
    books: List<Book>, cover: (Book) -> Any?, header: @Composable () -> Unit, foot: PaddingValues, above: Dp, covered: Dp, shown: Any, picked: Picked, onHold: (Long) -> Unit, holdLabel: String, onClick: (Long) -> Unit,
) {
    val list = rememberLazyListState()
    BeginsAnew(list, shown)
    val glides = LocalMotion.current
    val sheet = Modifier.padding(horizontal = 14.dp).widthIn(max = SHEET_WIDEST).fillMaxWidth()
    // One for all lines, so that none has to mix its inks itself.
    PaperTheme(Paper.WHITE) {
        RunsOn(list, above, covered) { place ->
            LazyColumn(Modifier.testTag("bookList").then(place), list, runsOn(foot, above, covered), horizontalAlignment = Alignment.CenterHorizontally) {
                item(key = "header") { header() }
                if (books.isNotEmpty()) item(key = "head") {
                    val red = inks().ruleRed
                    Box(sheet.onSheet(0f, first = true).height(HEAD_DP.dp).drawBehind { drawRect(red, Offset(0f, size.height - 1.2.dp.toPx()), Size(size.width, 1.2.dp.toPx()), alpha = 0.5f) }) {
                        Tack(Modifier.align(Alignment.TopStart).offset(9.dp, 7.dp))
                        Tack(Modifier.align(Alignment.TopEnd).offset((-9).dp, 6.dp))
                    }
                }
                itemsIndexed(books, key = { _, book -> book.id }) { i, book ->
                    val line = (if (glides) Modifier.animateItem() else Modifier).then(sheet).onSheet(HEAD_DP + i * LINE_DP)
                    BookLine(book, cover(book), line, picked, onHold = { onHold(book.id) }, holdLabel = holdLabel) { onClick(book.id) }
                }
                if (books.isNotEmpty()) item(key = "foot") { Spacer(sheet.onSheet(HEAD_DP + books.size * LINE_DP, last = true).height(FOOT_DP.dp)) }
            }
        }
    }
}

/** A book on its line of the list. While several are being chosen ([picked]), one that is chosen has a mark on its cover and its line is marked as with a highlighter. */
@Composable
private fun BookLine(book: Book, cover: Any?, modifier: Modifier, picked: Picked, onHold: () -> Unit, holdLabel: String, onClick: () -> Unit) {
    // In the list a book that is away keeps its words at full strength: the dashed line goes
    // around the whole line, and only the cover is see-through.
    val words = awayWords(LocalResources.current, book)
    val amount = awayAmount(words != null)
    val chosen = picked.of(book.id) == true
    val inks = inks()
    val marker = Highlighters.first().first
    Row(
        modifier
            .drawBehind {
                if (chosen) drawRect(marker, size = Size(size.width, size.height - 1.dp.toPx()), alpha = CHOSEN_TINT)
                drawRect(inks.rule, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()), alpha = 0.32f)
            }
            // The finger feels where the long press is handled.
            .combinedClickable(onLongClickLabel = holdLabel, onLongClick = onHold, hapticFeedbackEnabled = false, onClick = onClick)
            .saysPicked(picked, book.id)
            .heightIn(min = LINE_DP.dp)
            .padding(horizontal = 7.dp, vertical = 3.dp)
            .dashedOutline({ amount.value }, RoundedCornerShape(3.dp), awayLine())
            .padding(horizontal = 7.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            BookCover(book.title, book.authors, cover, Modifier.width(35.dp).seeThrough { amount.value }, cornerRadius = 2.dp, elevation = 2.dp, tiny = true)
            if (chosen) ChosenMark(book.id, Modifier.align(Alignment.BottomEnd).offset(x = 9.dp, y = 6.dp))
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(book.title, color = inks.ink, style = Print(17f, 20f, weight = 600), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (book.authors.isNotBlank()) Text(book.authors, color = inks.soft, style = Print(14f, 17f, italic = true), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (words != null) Text(words, color = inks.ink, style = Typed(11.5f, 15f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("awayWords"))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.width(LINE_END), horizontalAlignment = Alignment.End) {
            Box(Modifier.fitted()) { Text(stringResource(book.status.labelRes()), color = inks.faint, style = Typed(11.5f, 15f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            val progress = book.progress?.takeIf { book.status == ReadingStatus.READING }
            if (progress != null) PageBar(progress, Modifier.padding(top = 5.dp).width(66.dp), cover = bookColor(book.title))
            else if (book.rating > 0f) Stars(book.rating, Modifier.padding(top = 3.dp), starSize = 14.dp)
        }
    }
}

/** What stands at the end of a line: the list a book is on, and its stars or how far one is. */
private val LINE_END = 82.dp

/** How strong the highlighter is behind the line of a chosen book. */
private const val CHOSEN_TINT = 0.32f

// ---- the notes on the wall ----

/** The note hangs so far below the status bar, and so far above the bookcase. */
private val NOTE_BELOW = 24.dp
private val NOTE_ABOVE = 44.dp

/** What is pinned to the wall above the bookcase: the [notice], when there is one, and the note itself. */
@Composable
private fun Notes(notice: (@Composable () -> Unit)?, note: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 8.dp, top = NOTE_BELOW, end = 8.dp, bottom = NOTE_ABOVE), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(22.dp)) {
        notice?.invoke()
        note()
    }
}

/** A white slip held to the wall by a tack. */
@Composable
internal fun WallNote(modifier: Modifier = Modifier, tilt: Float = -0.8f, content: @Composable ColumnScope.() -> Unit) {
    Slip(modifier.widthIn(max = 312.dp).fillMaxWidth(), tilt = tilt, tack = Tacked.MIDDLE, padding = PaddingValues(start = 20.dp, top = 15.dp, end = 18.dp, bottom = 17.dp)) {
        Column(Modifier.fillMaxWidth(), content = content)
    }
}

/**
 * The sign-in ended without the reader doing anything (the password was changed elsewhere,
 * say). The shelf looks the same as before, so it says so, until this is put away or
 * somebody signs in again: changes made from here on wait on this device.
 */
@Composable
private fun SignedOutNotice(onSignIn: () -> Unit, onClose: () -> Unit) {
    WallNote(Modifier.testTag("signedOutNotice"), tilt = 0.5f) {
        Text(stringResource(R.string.signed_out_notice), style = Print(16f, 21f))
        Row(Modifier.fillMaxWidth().offset(x = 8.dp, y = 6.dp), horizontalArrangement = Arrangement.End) {
            Word(onClick = onClose, modifier = Modifier.testTag("signedOutClose"), quiet = true) { Text(stringResource(R.string.action_close)) }
            Word(onClick = onSignIn, modifier = Modifier.testTag("signedOutSignIn")) { Text(stringResource(R.string.account_sign_in)) }
        }
    }
}

/**
 * The note that welcomes the reader: a word that knows what time it is, how many books are waiting, and the book to go on with. On the
 * great days of the festive season the word is the greeting of the day.
 */
@Composable
private fun Welcome(state: LibraryState, current: Book?, cover: Any?, still: Boolean, onOpen: (Long) -> Unit) {
    val name = state.settings.profileName
    val hour by rememberAsTimeGoesBy { timeNow().hour }
    val text = when (LocalFestive.current?.let(FestiveSeason::greeting)) {
        FestiveGreeting.CHRISTMAS -> if (name.isBlank()) stringResource(R.string.greeting_christmas) else stringResource(R.string.greeting_christmas_name, name)
        FestiveGreeting.NEW_YEARS_EVE -> if (name.isBlank()) stringResource(R.string.greeting_new_years_eve) else stringResource(R.string.greeting_new_years_eve_name, name)
        FestiveGreeting.NEW_YEAR -> if (name.isBlank()) stringResource(R.string.greeting_new_year) else stringResource(R.string.greeting_new_year_name, name)
        null -> usualGreeting(hour, name)
    }
    WallNote {
        val inks = inks()
        Column(Modifier.testTag("greeting")) {
            // A long one gets smaller, down to 25, before it takes a second line.
            Box(Modifier.fitted(25f / 31f)) { Text(text, color = inks.hand, style = Hand(31f, 32f), maxLines = 2, overflow = TextOverflow.Ellipsis) }
            Text(pluralStringResource(R.plurals.greeting_books, state.all.size, state.all.size), Modifier.padding(top = 1.dp), color = inks.soft, style = CountType)
        }
        if (current != null) {
            Spacer(Modifier.padding(top = 12.dp, bottom = 13.dp).fillMaxWidth().height(1.dp).background(NoteLine))
            GoOnReading(current, cover, still) { onOpen(current.id) }
        }
    }
}

private val CountType = Typed(12.5f, 16f, spacing = -0.35f)
private val NoteLine = Color(90, 65, 40).copy(alpha = 0.32f)

@Composable
private fun usualGreeting(hour: Int, name: String): String {
    return when (hour) {
        in 5..10 -> if (name.isBlank()) stringResource(R.string.greeting_morning) else stringResource(R.string.greeting_morning_name, name)
        in 11..17 -> if (name.isBlank()) stringResource(R.string.greeting_day) else stringResource(R.string.greeting_day_name, name)
        in 18..22 -> if (name.isBlank()) stringResource(R.string.greeting_evening) else stringResource(R.string.greeting_evening_name, name)
        else -> if (name.isBlank()) stringResource(R.string.greeting_night) else stringResource(R.string.greeting_night_name, name)
    }
}

/** The book being read, with a ribbon in it where one is. One tap opens it, unless it stands [still]. */
@Composable
private fun GoOnReading(book: Book, cover: Any?, still: Boolean, onOpen: () -> Unit) {
    // The book being read can be one that is not here: lent on, or given back before the end.
    // Then this is its outline, as on the website, and only the picture is see-through.
    val words = awayWords(LocalResources.current, book)
    val amount = awayAmount(words != null)
    val inks = inks()
    Row(
        Modifier
            .fillMaxWidth()
            .dashedOutline({ amount.value }, RoundedCornerShape(3.dp), awayLine(), inset = (-6).dp)
            .clickable(enabled = !still, role = Role.Button, onClick = onOpen)
            .testTag("continueReading"),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BookCover(book.title, "", cover, Modifier.size(52.dp, 78.dp).seeThrough { amount.value }, cornerRadius = 2.dp, elevation = 2.dp, ratio = null)
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.continue_reading).uppercase(), Modifier.saidAs(stringResource(R.string.continue_reading)), color = inks.red, style = Print(10.5f, 13f, weight = 600, spacing = 1.9f))
            Text(book.title, color = inks.ink, style = Print(22f, 25f, weight = 600), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (words != null) Text(words, color = inks.soft, style = Print(14f, 17f, italic = true), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("awayWords"))
            book.progress?.let { PageBar(it, Modifier.padding(top = 7.dp), cover = bookColor(book.title), label = stringResource(R.string.continue_page, book.currentPage, book.pageCount)) }
        }
    }
}

/** What the shelf shows while it is not everything: the list, or the words that are looked for, how many books that are, and a cross that shows all of them again. */
@Composable
private fun ShownNote(state: LibraryState, onAll: () -> Unit) {
    val here = shown(state).firstOrNull { it.filter == state.filter }
    WallNote(Modifier.testTag("shownNote")) {
        val inks = inks()
        Row {
            Column(Modifier.weight(1f)) {
                if (here != null && here.filter != LibraryFilter.All) {
                    if (here.own) Text(here.name, color = inks.hand, style = Hand(31f, 32f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    else Text(here.name, color = inks.ink, style = Typed(21f, 28f, bold = true), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (state.query.isNotBlank()) Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = inks.cardHead, modifier = Modifier.size(20.dp))
                    Text(state.query.trim(), Modifier.padding(start = 8.dp).underlined(), color = inks.ink, style = Typed(16f, 21f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val count = state.visible.size
                Text(
                    if (count == 0) stringResource(R.string.library_nothing_matches) else pluralStringResource(R.plurals.book_count, count, count),
                    Modifier.padding(top = 1.dp), color = inks.soft, style = CountType,
                )
            }
            Box(Modifier.offset(x = 12.dp, y = (-9).dp).size(48.dp).clickable(role = Role.Button, onClick = onAll).testTag("showAll"), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.library_show_all), tint = inks.red, modifier = Modifier.size(24.dp))
            }
        }
    }
}

/** How far apart the things on the shelf of an empty library stand. */
private const val STILL_LIFE_SPACING_DP = 10f

/** A library without a book: what there is to do is on the note, and below it is a shelf that is ready and waiting. */
@Composable
private fun EmptyLibrary(onAdd: () -> Unit, above: Dp, covered: Dp, notice: (@Composable () -> Unit)?) {
    // The fireworks of the New Year burn in this bookcase too, so they have to know where it is and from where it is seen.
    val perspective = LocalWallScroll.current?.perspective.takeIf { LocalFireworks.current != null }
    val stack = if (perspective == null) null else remember(perspective) { Stack(listOf(0)) }
    val eye = if (perspective == null) Modifier else Modifier.eyeOf(perspective)
    // Signed in, and what is on the account never got here: then this is not all there is.
    val container = LocalContainer.current
    val look by container.server.status.collectAsStateWithLifecycle()
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
    val missing = look.error != null && settings?.let { it.signedIn && it.lastSyncAt == 0L } == true
    Column(Modifier.fillMaxSize().then(eye).verticalScroll(rememberScrollState()).padding(top = above, bottom = covered + 82.dp)) {
        Notes(if (missing) ({ WallNote(tilt = 0.5f) { NotFetched(look) { container.launch { container.syncNow() } } } }) else notice) {
            WallNote {
                val inks = inks()
                Text(stringResource(R.string.library_empty_title), Modifier.semantics { heading() }, color = inks.hand, style = Hand(29f, 31f))
                Text(stringResource(R.string.library_empty_text), Modifier.padding(top = 6.dp), color = inks.soft, style = Print(16f, 21f))
                Word(onClick = onAdd, modifier = Modifier.align(Alignment.End).offset(x = 8.dp, y = 6.dp)) { Text(stringResource(R.string.library_empty_action)) }
            }
        }
        // Light on, tea poured, the cat already asleep: a small bookcase of one compartment.
        val waiting = listOf(OrnamentKind.LAMP, OrnamentKind.BOOKSTACK, OrnamentKind.MUG, OrnamentKind.CAT)
        BookcaseCrown()
        CompositionLocalProvider(LocalPerspective provides perspective) {
            BoxWithConstraints {
                val width = maxWidth.value
                Compartment(0, stack = stack, row = remember(width) { litStillLife(waiting, STILL_LIFE_SPACING_DP, width) }) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                        Row(
                            Modifier.padding(top = (UNDER_BOARD_DP + HEADROOM_DP).dp, bottom = STAND_DP.dp).testTag("emptyStillLife"),
                            verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(STILL_LIFE_SPACING_DP.dp),
                        ) { waiting.forEachIndexed { i, kind -> OrnamentView(kind, index = i) } }
                    }
                }
            }
        }
        BookcasePlinth(stack, 1)
    }
}
