@file:OptIn(ExperimentalMaterial3Api::class)

package ch.schmidtbit.shelfmark.ui.library

import android.content.res.Resources
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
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
import ch.schmidtbit.shelfmark.ui.paper.CardAction
import ch.schmidtbit.shelfmark.ui.paper.CardHeading
import ch.schmidtbit.shelfmark.ui.paper.CardRule
import ch.schmidtbit.shelfmark.ui.paper.CardState
import ch.schmidtbit.shelfmark.ui.paper.Choice
import ch.schmidtbit.shelfmark.ui.paper.Choices
import ch.schmidtbit.shelfmark.ui.paper.Hand
import ch.schmidtbit.shelfmark.ui.paper.LeatherButton
import ch.schmidtbit.shelfmark.ui.paper.PulledCard
import ch.schmidtbit.shelfmark.ui.paper.SeveralCard
import ch.schmidtbit.shelfmark.ui.paper.TickBox
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.util.Ids

// Several books at once: the card that stands in place of the index while books are being chosen, with
// how many there are, the way out, and what can be done to all of them. Each of the four is one change
// to the library (see LibraryRepository). Afterwards nothing is chosen any more, a slip says what
// happened, and it can be taken back there, all but deleting. The website does the same (Selecting.tsx).

/** What is asked before something is done to the chosen books. */
private enum class Asking { LIST, OWNERSHIP, DELETE }

/**
 * The card while books are being chosen. Its [state] knows how high it is. What is looked for and how the shelf is shown and sorted can
 * be changed meanwhile, with what the card of the shelf has for that ([show]): it unfolds here. [onDone] hears what was done, in words, and the way back
 * where there is one.
 */
@Composable
internal fun ChoosingCard(viewModel: LibraryViewModel, state: LibraryState, chosen: State<Set<Long>?>, card: CardState, show: @Composable ColumnScope.() -> Unit, onDone: (String, (suspend () -> Unit)?) -> Unit) {
    val container = LocalContainer.current
    val library = container.library
    val resources = LocalResources.current
    val visible = remember(state.visible) { state.visible.map { it.id } }
    val books = remember(state.all, chosen.value) { state.chosenBooks(chosen.value.orEmpty()) }
    val ids = remember(books) { books.mapTo(LinkedHashSet()) { it.id } }
    var asking by rememberSaveable { mutableStateOf<Asking?>(null) }
    var showing by rememberSaveable { mutableStateOf(false) }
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

    SeveralCard(
        count = pluralStringResource(R.plurals.selected_count, books.size, books.size),
        onClose = viewModel::endChoosing,
        state = card,
        words = {
            Word(
                onClick = { showing = !showing },
                modifier = Modifier.semantics { if (showing) collapse { showing = false; true } else expand { showing = true; true } }.testTag("selectShow"),
                quiet = true,
            ) {
                Text(stringResource(R.string.library_show))
                Icon(if (showing) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.weight(1f))
            Word(onClick = { viewModel.chooseAll(visible) }, enabled = visible.isNotEmpty(), modifier = Modifier.testTag("selectAll")) {
                Text(stringResource(if (visible.isNotEmpty() && ids.containsAll(visible)) R.string.select_none else R.string.select_all))
            }
        },
        more = if (showing) ({ show(); CardRule() }) else null,
    ) {
        val any = books.isNotEmpty()
        CardAction(Icons.Rounded.Bookmarks, stringResource(R.string.book_section_list), { asking = Asking.LIST }, Modifier.testTag("selectList"), any)
        CardAction(Icons.Rounded.Person, stringResource(R.string.book_section_ownership), { asking = Asking.OWNERSHIP }, Modifier.testTag("selectOwnership"), any)
        CardAction(
            if (favourites) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, stringResource(R.string.book_favorite),
            { act({ count -> resources.getQuantityString(if (favourites) R.plurals.select_favourite_off else R.plurals.select_favourite_on, count, count) }) { library.favourBooks(ids, !favourites) } },
            Modifier.semantics { toggleableState = ToggleableState(favourites) }.testTag("selectFavourite"), any, on = favourites,
        )
        CardAction(Icons.Rounded.Delete, stringResource(R.string.action_delete), { asking = Asking.DELETE }, Modifier.testTag("selectDelete"), any)
    }

    when (asking) {
        Asking.LIST -> ListSheet(
            state, books,
            onDismiss = { asking = null },
            onMove = { status -> act({ count -> resources.getQuantityString(R.plurals.select_moved, count, count, resources.getString(status.labelRes())) }) { library.moveBooks(ids, status) } },
            onSave = { wanted, made -> act({ count -> resources.getQuantityString(R.plurals.select_lists_changed, count, count) }) { library.listBooks(ids, wanted, made) } },
        )
        Asking.OWNERSHIP -> ChoosingSheet(stringResource(R.string.book_section_ownership), onDismiss = { asking = null }) {
            Choices {
                val shared = books.shared { it.ownership }
                Ownership.entries.forEach { ownership ->
                    Choice(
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

/** A card with a [title], about the chosen books. [foot] stays in sight below what scrolls. */
@Composable
private fun ChoosingSheet(title: String, onDismiss: () -> Unit, foot: @Composable ColumnScope.() -> Unit = {}, content: @Composable () -> Unit) {
    PulledCard(onDismiss, Modifier.testTag("selectSheet"), rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            CardHeading(title)
            content()
        }
        foot()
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
            LeatherButton(
                onClick = {
                    val now = System.currentTimeMillis()
                    onSave(made.associate { (id, _) -> id to true } + ticked, made.map { (id, name) -> Shelf(id = id, name = name, createdAt = now) })
                },
                enabled = ticked.isNotEmpty() || made.isNotEmpty(),
                modifier = Modifier.align(Alignment.End).padding(top = 6.dp).testTag("selectSave"),
            ) { Text(stringResource(R.string.action_save)) }
        },
    ) {
        Choices {
            val shared = books.shared { it.status }
            // In the order of the page of a book.
            listOf(ReadingStatus.WISHLIST, ReadingStatus.NONE, ReadingStatus.READING, ReadingStatus.READ, ReadingStatus.ABANDONED).forEach { status ->
                Choice(
                    selected = shared == status,
                    onClick = { onMove(status) },
                    label = { Text(stringResource(status.labelRes())) },
                    modifier = Modifier.testTag("selectStatus_${status.name}"),
                )
            }
        }
        CardHeading(stringResource(R.string.book_section_lists))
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
                    .heightIn(min = 44.dp)
                    .testTag("selectOnList_$id"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TickBox(now)
                // A list of the reader's own is written by hand, here as everywhere.
                Text(name, Modifier.padding(start = 12.dp), color = inks().hand, style = Hand(22f, 26f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Word(onClick = { naming = true }, modifier = Modifier.offset(x = (-8).dp).testTag("selectNewList")) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.lists_new))
        }
    }
    if (naming) {
        NameDialog(stringResource(R.string.lists_new), "", { naming = false }) { name ->
            naming = false
            made = made + (Ids.next() to name)
        }
    }
}
