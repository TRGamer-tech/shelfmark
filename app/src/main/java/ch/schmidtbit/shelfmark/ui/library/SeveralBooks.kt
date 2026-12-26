@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package ch.schmidtbit.shelfmark.ui.library

import android.content.res.Resources
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.Ownership
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.model.Shelf
import ch.schmidtbit.shelfmark.data.repo.Deed
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.components.ConfirmDelete
import ch.schmidtbit.shelfmark.ui.labelRes
import ch.schmidtbit.shelfmark.ui.lists.NameDialog
import ch.schmidtbit.shelfmark.util.Ids

// Several books at once: what the title bar shows while books are being chosen, and the bar at the
// foot of the shelf with what can be done to all of them. Each of the four is one change to the
// library (see LibraryRepository). Afterwards nothing is chosen any more, a line says what happened,
// and it can be taken back there, all but deleting. The website does the same (Selecting.tsx).

/** The title bar while books are being chosen: the way out, how many there are, and all or none of those to be seen. What else belongs into it comes after that, and [below] it a line of its own. */
@Composable
internal fun ChoosingHead(viewModel: LibraryViewModel, state: LibraryState, chosen: State<Set<Long>?>, more: @Composable RowScope.() -> Unit, below: (@Composable () -> Unit)?) {
    val ids = chosen.value.orEmpty()
    val visible = remember(state.visible) { state.visible.map { it.id } }
    val count = remember(state.all, ids) { state.chosenBooks(ids).size }
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column {
            TopAppBar(
                title = {
                    Text(
                        pluralStringResource(R.plurals.selected_count, count, count),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        // Said again with every book that joins them or goes.
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("selectCount"),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = viewModel::endChoosing, modifier = Modifier.testTag("selectEnd")) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.select_end))
                    }
                },
                actions = {
                    TextButton(onClick = { viewModel.chooseAll(visible) }, enabled = visible.isNotEmpty(), modifier = Modifier.testTag("selectAll")) {
                        Text(stringResource(if (visible.isNotEmpty() && ids.containsAll(visible)) R.string.select_none else R.string.select_all))
                    }
                    more()
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
            below?.invoke()
        }
    }
}

/** What is asked before something is done to the chosen books. */
private enum class Asking { LIST, OWNERSHIP, DELETE }

private val BAR_HEIGHT = 72.dp

/**
 * What can be done to the chosen books, at the foot of the shelf in place of the button that adds
 * one. [onDone] hears what was done, in words, and the way back where there is one.
 */
@Composable
internal fun ChoosingBar(viewModel: LibraryViewModel, state: LibraryState, chosen: State<Set<Long>?>, onDone: (String, (suspend () -> Unit)?) -> Unit) {
    val container = LocalContainer.current
    val library = container.library
    val resources = LocalResources.current
    val books = remember(state.all, chosen.value) { state.chosenBooks(chosen.value.orEmpty()) }
    val ids = remember(books) { books.mapTo(LinkedHashSet()) { it.id } }
    var asking by rememberSaveable { mutableStateOf<Asking?>(null) }
    val favourites = books.isNotEmpty() && books.all { it.favorite }

    fun act(words: (Int) -> String, deed: suspend () -> Deed) {
        asking = null
        // Of two quick taps the second finds nothing chosen any more: it would do nothing, and take the way back with it.
        if (viewModel.chosen.value == null) return
        viewModel.endChoosing()
        container.launch {
            val done = deed()
            onDone(sayDeed(resources, done, words), done.undo.takeIf { done.count > 0 })
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        val title = stringResource(R.string.select_books)
        Row(Modifier.height(BAR_HEIGHT).padding(horizontal = 4.dp).semantics { paneTitle = title }.testTag("selectBar")) {
            val any = books.isNotEmpty()
            BarButton(Icons.Rounded.Bookmarks, stringResource(R.string.book_section_list), "selectList", any) { asking = Asking.LIST }
            BarButton(Icons.Rounded.Person, stringResource(R.string.book_section_ownership), "selectOwnership", any) { asking = Asking.OWNERSHIP }
            BarButton(if (favourites) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, stringResource(R.string.book_favorite), "selectFavourite", any, on = favourites) {
                act({ count -> resources.getQuantityString(if (favourites) R.plurals.select_favourite_off else R.plurals.select_favourite_on, count, count) }) { library.favourBooks(ids, !favourites) }
            }
            BarButton(Icons.Rounded.Delete, stringResource(R.string.action_delete), "selectDelete", any) { asking = Asking.DELETE }
        }
    }

    when (asking) {
        Asking.LIST -> ListSheet(
            state, books,
            onDismiss = { asking = null },
            onMove = { status -> act({ count -> resources.getQuantityString(R.plurals.select_moved, count, count, resources.getString(status.labelRes())) }) { library.moveBooks(ids, status) } },
            onSave = { wanted, made -> act({ count -> resources.getQuantityString(R.plurals.select_lists_changed, count, count) }) { library.listBooks(ids, wanted, made) } },
        )
        Asking.OWNERSHIP -> ChoosingSheet(stringResource(R.string.book_section_ownership), onDismiss = { asking = null }) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val shared = books.shared { it.ownership }
                Ownership.entries.forEach { ownership ->
                    FilterChip(
                        selected = shared == ownership,
                        onClick = { act({ count -> resources.getQuantityString(R.plurals.select_owned, count, count, resources.getString(ownership.labelRes())) }) { library.ownBooks(ids, ownership) } },
                        label = { Text(stringResource(ownership.labelRes())) },
                        modifier = Modifier.testTag("selectOwn_${ownership.name}"),
                    )
                }
            }
        }
        Asking.DELETE -> ConfirmDelete(
            title = pluralStringResource(R.plurals.select_delete_title, books.size, books.size),
            text = stringResource(R.string.select_delete_text),
            onDismiss = { asking = null },
        ) { act({ count -> resources.getQuantityString(R.plurals.select_deleted, count, count) }) { library.deleteBooks(ids) } }
        null -> Unit
    }
}

/** What happened, in words: [words] for the books it was done to, and how many were left alone. */
private fun sayDeed(resources: Resources, deed: Deed, words: (Int) -> String): String = listOfNotNull(
    words(deed.count).takeIf { deed.count > 0 || deed.leftAlone == 0 },
    deed.leftAlone.takeIf { it > 0 }?.let { resources.getQuantityString(R.plurals.select_left_alone, it, it) },
).joinToString("\n")

/** One of the four buttons of the bar, its icon over its word. [on]: what it does is done already, so it takes it back. */
@Composable
private fun RowScope.BarButton(icon: ImageVector, label: String, tag: String, enabled: Boolean, on: Boolean? = null, onClick: () -> Unit) {
    Column(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .then(if (on != null) Modifier.semantics { toggleableState = ToggleableState(on) } else Modifier)
            .testTag(tag)
            .alpha(if (enabled) 1f else DISABLED_ALPHA),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = if (on == true) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private const val DISABLED_ALPHA = 0.38f

/** A sheet with a [title], about the chosen books. [foot] stays in sight below what scrolls. */
@Composable
private fun ChoosingSheet(title: String, onDismiss: () -> Unit, foot: @Composable () -> Unit = {}, content: @Composable () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 16.dp).testTag("selectSheet")) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 8.dp).semantics { heading() })
                content()
            }
            foot()
        }
    }
}

/**
 * Where the books are to stand: on which of the built-in lists, which moves them at once, and on
 * which lists of the reader's own. A box is half when only some of the books are on the list. The
 * boxes count when they are saved, and one that was not touched changes nothing.
 */
@Composable
private fun ListSheet(state: LibraryState, books: List<Book>, onDismiss: () -> Unit, onMove: (ReadingStatus) -> Unit, onSave: (Map<Long, Boolean>, List<Shelf>) -> Unit) {
    // What was ticked by hand, where it is not what it was anyway, and the lists that are made here: with everything else, once this is saved.
    var ticked by rememberSaveable { mutableStateOf(emptyMap<Long, Boolean>()) }
    var made by rememberSaveable { mutableStateOf(emptyList<Pair<Long, String>>()) }
    var naming by rememberSaveable { mutableStateOf(false) }
    val lists = state.shelves.map { it.id to it.name } + made
    fun was(id: Long): ToggleableState = if (made.any { it.first == id }) ToggleableState.On else state.onList(id, books)
    ChoosingSheet(
        stringResource(R.string.book_section_list),
        onDismiss,
        foot = {
            Button(
                onClick = {
                    val now = System.currentTimeMillis()
                    onSave(made.associate { (id, _) -> id to true } + ticked, made.map { (id, name) -> Shelf(id = id, name = name, createdAt = now) })
                },
                enabled = ticked.isNotEmpty() || made.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("selectSave"),
            ) { Text(stringResource(R.string.action_save)) }
        },
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val shared = books.shared { it.status }
            // In the order of the page of a book.
            listOf(ReadingStatus.WISHLIST, ReadingStatus.NONE, ReadingStatus.READING, ReadingStatus.READ, ReadingStatus.ABANDONED).forEach { status ->
                FilterChip(
                    selected = shared == status,
                    onClick = { onMove(status) },
                    label = { Text(stringResource(status.labelRes())) },
                    modifier = Modifier.testTag("selectStatus_${status.name}"),
                )
            }
        }
        Text(
            stringResource(R.string.book_section_lists),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp).semantics { heading() },
        )
        lists.forEach { (id, name) ->
            val before = was(id)
            val now = ticked[id]?.let { ToggleableState(it) } ?: before
            Row(
                Modifier
                    .fillMaxWidth()
                    .triStateToggleable(now, role = Role.Checkbox) {
                        val next = nextTick(before, now)
                        ticked = if (next == before) ticked - id else ticked + (id to (next == ToggleableState.On))
                    }
                    .padding(vertical = 10.dp)
                    .testTag("selectOnList_$id"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TriStateCheckbox(now, onClick = null)
                Spacer(Modifier.width(14.dp))
                Text(name, style = MaterialTheme.typography.bodyLarge)
            }
        }
        FilterChip(
            selected = false,
            onClick = { naming = true },
            label = { Text(stringResource(R.string.lists_new)) },
            leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
            modifier = Modifier.testTag("selectNewList"),
        )
    }
    if (naming) {
        NameDialog(stringResource(R.string.lists_new), "", { naming = false }) { name ->
            naming = false
            made = made + (Ids.next() to name)
        }
    }
}
