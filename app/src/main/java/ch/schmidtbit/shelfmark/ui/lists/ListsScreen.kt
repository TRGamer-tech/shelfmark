package ch.schmidtbit.shelfmark.ui.lists

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.model.Shelf
import ch.schmidtbit.shelfmark.data.model.progress
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.components.ConfirmDelete
import ch.schmidtbit.shelfmark.ui.components.RunsOn
import ch.schmidtbit.shelfmark.ui.labelRes
import ch.schmidtbit.shelfmark.ui.library.LibraryFilter
import ch.schmidtbit.shelfmark.ui.library.LibraryViewModel
import ch.schmidtbit.shelfmark.ui.paper.CardLine
import ch.schmidtbit.shelfmark.ui.paper.Cover
import ch.schmidtbit.shelfmark.ui.paper.Drawer
import ch.schmidtbit.shelfmark.ui.paper.Edge
import ch.schmidtbit.shelfmark.ui.paper.Furniture
import ch.schmidtbit.shelfmark.ui.paper.FurnitureScope
import ch.schmidtbit.shelfmark.ui.paper.Hand
import ch.schmidtbit.shelfmark.ui.paper.IndexCard
import ch.schmidtbit.shelfmark.ui.paper.LocalIndexCard
import ch.schmidtbit.shelfmark.ui.paper.OnFurniture
import ch.schmidtbit.shelfmark.ui.paper.PaperDialog
import ch.schmidtbit.shelfmark.ui.paper.PaperMenu
import ch.schmidtbit.shelfmark.ui.paper.PaperMenuItem
import ch.schmidtbit.shelfmark.ui.paper.Part
import ch.schmidtbit.shelfmark.ui.paper.Parts
import ch.schmidtbit.shelfmark.ui.paper.Place
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.RuledField
import ch.schmidtbit.shelfmark.ui.paper.Slip
import ch.schmidtbit.shelfmark.ui.paper.Tacked
import ch.schmidtbit.shelfmark.ui.paper.Typed
import ch.schmidtbit.shelfmark.ui.paper.WallPage
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.fitted
import ch.schmidtbit.shelfmark.ui.paper.furnitureScale
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.paper.onLabel
import ch.schmidtbit.shelfmark.ui.paper.piece
import ch.schmidtbit.shelfmark.ui.paper.pressedIn
import ch.schmidtbit.shelfmark.ui.paper.uprights

/** The catalogue stands this far below the status bar. */
private val CATALOGUE_BELOW = 32.dp

/** The first drawers begin this far below the upper edge of the piece with the box, which throws its shadow on them, in dp. */
private const val DRAWERS_AT = 147f

/** From the left edge of the catalogue to its drawers, in dp. */
private const val ROW_AT = 20f

/** The lists as a card catalogue: the box of the books being read, a drawer for every list of the library, and below the strip those of the reader's own. Tapping one opens it on the shelf. */
@Composable
fun ListsScreen(viewModel: LibraryViewModel, onSettings: () -> Unit = {}, onOpenList: (LibraryFilter) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val container = LocalContainer.current
    var creating by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }
    val card = LocalIndexCard.current
    IndexCard {
        CardLine(Icons.Rounded.Add, stringResource(R.string.lists_new), { card.push(); creating = true }, Modifier.testTag("cardNewList"))
        CardLine(Icons.Rounded.Settings, stringResource(R.string.settings_title), onSettings, Modifier.testTag("openSettings"))
    }

    WallPage(stringResource(R.string.tab_lists)) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val scale = furnitureScale()
            val measure = LocalDensity.current
            // As many drawers as it takes to reach the lower edge of the screen, and below the last list one that the index covers.
            val rowHigh = Parts.getValue("cat_row_0").height * scale
            val above = padding.calculateTopPadding() + CATALOGUE_BELOW
            val top = (DRAWERS_AT + LIBRARY_ROWS * Parts.getValue("cat_row_0").height + Parts.getValue("cat_strip").height) * scale
            val rows = maxOf(
                ownRows(state.shelves.size, room = (maxHeight - above).value - top, high = rowHigh),
                ownRows(state.shelves.size, room = 0f, high = rowHigh) + ownRows(0, room = padding.calculateBottomPadding().value, high = rowHigh),
            )
            // Every row is as high as the next one, down to the pixel, so that the uprights go on without a joint.
            val pixels = with(measure) { Measures(Parts.getValue("cat_row_0").pixels(scale, measure), Parts.getValue("cat_strip").pixels(scale, measure)) }
            val list = rememberLazyListState()
            RunsOn(list, padding.calculateTopPadding(), padding.calculateBottomPadding()) { runs ->
                LazyColumn(runs.testTag("lists"), list, PaddingValues(top = above), horizontalAlignment = Alignment.CenterHorizontally) {
                    item(key = "library") {
                        OnFurniture(scale) {
                            Box(Modifier.width(360.dp).zIndex(1f)) {
                                Column(Modifier.padding(top = DRAWERS_AT.dp)) {
                                    repeat(LIBRARY_ROWS) { row ->
                                        DrawerRow(row, from = row * pixels.row, over = if (row == 0) stringResource(R.string.lists_standard) else null) { place ->
                                            val status = LibraryDrawers[row * DRAWERS_IN_A_ROW + place]
                                            if (!state.loading) LibraryDrawer(rowName(row), place, stringResource(status.labelRes()), state.count(status), "list_${status.name}") { onOpenList(LibraryFilter.Status(status)) }
                                        }
                                    }
                                    Strip(from = LIBRARY_ROWS * pixels.row) { creating = true }
                                }
                                Box { ReadingBox(if (state.loading) null else state.all) { onOpenList(LibraryFilter.Status(it)) } }
                            }
                        }
                    }
                    items(rows, key = { "row$it" }) { own ->
                        val row = LIBRARY_ROWS + own
                        val empty = own == 0 && !state.loading && state.shelves.isEmpty()
                        Box(Modifier.zIndex(if (empty) 1f else 0f)) {
                            OnFurniture(scale) {
                                DrawerRow(row, from = row * pixels.row + pixels.strip) { place ->
                                    state.shelves.getOrNull(own * DRAWERS_IN_A_ROW + place)?.let { shelf ->
                                        OwnDrawer(rowName(row), place, shelf, state.count(shelf), onOpen = { onOpenList(LibraryFilter.OnShelf(shelf.id)) }, onRename = { renaming = shelf.id }, onDelete = { deleting = shelf.id })
                                    }
                                }
                            }
                            if (empty) {
                                // It hangs down over the next drawers and takes no room between them. The hint is paper: it is as large as the
                                // drawers, and letters as large as the reader likes find room on it.
                                Box(Modifier.matchParentSize().wrapContentHeight(Alignment.Top, unbounded = true), contentAlignment = Alignment.TopCenter) {
                                    CompositionLocalProvider(LocalDensity provides Density(measure.density * scale, measure.fontScale)) { NoLists() }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (creating) {
        NameDialog(
            title = stringResource(R.string.lists_new),
            initial = "",
            onDismiss = { creating = false },
            onConfirm = { name ->
                creating = false
                container.launch { container.library.createShelf(name) }
            },
        )
    }
    state.shelves.firstOrNull { it.id == renaming }?.let { shelf ->
        NameDialog(
            title = stringResource(R.string.lists_rename),
            initial = shelf.name,
            onDismiss = { renaming = null },
            onConfirm = { name ->
                renaming = null
                container.launch { container.library.renameShelf(shelf, name) }
            },
        )
    }
    state.shelves.firstOrNull { it.id == deleting }?.let { shelf ->
        ConfirmDelete(stringResource(R.string.lists_delete_title, shelf.name), onDismiss = { deleting = null }, text = stringResource(R.string.lists_delete_text)) {
            deleting = null
            container.launch { container.library.deleteShelf(shelf.id) }
        }
    }
}

/** How many pixels a row of drawers is high, and the strip. */
private class Measures(val row: Int, val strip: Int)

/** How many pixels a piece takes that is drawn [scale] times as large as it is: the same as its place gets when it is laid out. */
private fun Part.pixels(scale: Float, measure: Density): Int = with(Density(measure.density * scale)) { height.dp.roundToPx() }

private fun rowName(row: Int) = "cat_row_${rowPiece(row)}"

/** Two drawers side by side, and beside them the uprights of the catalogue, of which [from] pixels are above this row. [drawer] puts something on the left one (0) and on the right one (1). */
@Composable
private fun DrawerRow(row: Int, from: Int, over: String? = null, drawer: @Composable FurnitureScope.(Int) -> Unit) {
    val name = rowName(row)
    val part = Parts.getValue(name)
    Box(Modifier.size(360.dp, part.height.dp).uprights(from).testTag("drawers_$row")) {
        // What stood over the lists of the library before: the wood says it to nobody's eyes, so a screen reader hears it.
        if (over != null) Spacer(Modifier.size(1.dp).semantics { heading(); contentDescription = over })
        Furniture(name, Modifier.offset(ROW_AT.dp)) { repeat(DRAWERS_IN_A_ROW) { drawer(it) } }
    }
}

/** From the place of a label to the edges of its drawer, in dp. */
private const val DRAWER_BESIDE = 21f
private const val DRAWER_ABOVE = 14.7f
private const val DRAWER_BELOW = 32f

private fun frontOf(label: Place) = Place(label.left - DRAWER_BESIDE, label.top - DRAWER_ABOVE, label.right + DRAWER_BESIDE, label.bottom + DRAWER_BELOW)

/** Dots for more on a label stand so far from its right edge, and what a finger has to hit is this large, in dp. */
private const val DOTS_IN = 6f
private const val TOUCH = 48f

/** A drawer of the library: its label is typed. */
@Composable
private fun FurnitureScope.LibraryDrawer(piece: String, place: Int, name: String, count: Int, tag: String, onOpen: () -> Unit) {
    val label = part.places.getValue("label$place")
    Drawer(piece, frontOf(label), onOpen, Modifier.testTag(tag)) { OnLabel(label) { LabelWords(name, count, own = false) } }
}

/** One of the reader's own: its name is written by hand, and the three dots lead to a menu. */
@Composable
private fun FurnitureScope.OwnDrawer(piece: String, place: Int, shelf: Shelf, count: Int, onOpen: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    val label = part.places.getValue("label$place")
    var menu by remember { mutableStateOf(false) }
    Drawer(piece, frontOf(label), onOpen, Modifier.testTag("list_custom_${shelf.id}")) { OnLabel(label) { LabelWords(shelf.name, count, own = true) } }
    Box(Modifier.offset((label.right - DOTS_IN - TOUCH / 2).dp, ((label.top + label.bottom - TOUCH) / 2).dp)) {
        Box(Modifier.size(TOUCH.dp).clickable(interactionSource = null, indication = null, role = Role.Button) { menu = true }.testTag("listMenu_${shelf.id}"), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.action_more) + ": " + shelf.name, tint = OnCard.copy(alpha = 0.62f), modifier = Modifier.size(18.dp))
        }
        PaperMenu(expanded = menu, onDismissRequest = { menu = false }) {
            PaperMenuItem(text = { Text(stringResource(R.string.lists_rename)) }, onClick = { menu = false; onRename() })
            PaperMenuItem(text = { Text(stringResource(R.string.action_delete)) }, onClick = { menu = false; onDelete() })
        }
    }
}

/** What is on the [label] of a drawer, which knows only its own front. */
@Composable
private fun OnLabel(label: Place, content: @Composable () -> Unit) {
    Box(Modifier.offset(DRAWER_BESIDE.dp, DRAWER_ABOVE.dp).size((label.right - label.left).dp, (label.bottom - label.top).dp), contentAlignment = Alignment.Center) { content() }
}

/** The ink on the cards behind the brass frames, and the pen of the reader there. */
private val OnCard = Color(0xFF241D18)
private val PenOnCard = Color(0xFF1D2B4D)

/** The two lines on a label are as high together as the card behind its frame, but for a little: the reader's letters grow up to this much there. */
private const val LARGEST_ON_LABEL = 1.12f

/** So far from both edges of a label ends a name with dots beside it, in dp: they are not to be read as part of it. */
private const val BESIDE_DOTS = 13f

/** The name of a list and how many books are on it. A long name gets smaller first, and is cut only then; beside the dots it has less room. */
@Composable
private fun LabelWords(name: String, count: Int, own: Boolean) {
    val here = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(here.density, here.fontScale.coerceAtMost(LARGEST_ON_LABEL))) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.padding(horizontal = if (own) BESIDE_DOTS.dp else 0.dp).fitted()) {
                Text(name, color = onLabel(if (own) PenOnCard else OnCard), style = if (own) Hand(21f, 19f) else Typed(14f, 16f, bold = true, spacing = -0.2f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(pluralStringResource(R.plurals.book_count, count, count), color = onLabel(OnCard).copy(alpha = 0.78f), style = Typed(11f, 13f), maxLines = 1, softWrap = false)
        }
    }
}

// ---- the strip ----

/** What is engraved in brass: dark, with the light on its lower edge. */
private val Engraved = Color(0xFF2B1C07)
private val InBrass = Edge(0.7f, Color(255, 232, 170).copy(alpha = 0.55f))

/** Between the lists that are always there and the reader's own: a plate with their name, and one to press for a new list. */
@Composable
private fun Strip(from: Int, onNew: () -> Unit) {
    val part = Parts.getValue("cat_strip")
    Box(Modifier.size(360.dp, part.height.dp).uprights(from)) {
        Furniture("cat_strip", Modifier.offset(ROW_AT.dp)) {
            val style = Cover(13f, 17f, spacing = 0.4f)
            Box(Modifier.at("name"), contentAlignment = Alignment.Center) {
                Box(Modifier.padding(horizontal = 6.dp).wrapContentHeight(unbounded = true).fitted()) { Text(stringResource(R.string.lists_custom), Modifier.semantics { heading() }, color = Engraved, style = style.pressedIn(InBrass), maxLines = 1, softWrap = false) }
            }
            // The plate is part of the piece. It is lower than a finger needs, so what one has to hit reaches beyond it.
            val press = part.places.getValue("press")
            Drawer("cat_strip", Place(press.left - PLATE_EDGE, press.top - PLATE_EDGE, press.right + PLATE_EDGE, press.bottom + PLATE_EDGE), onNew, Modifier.testTag("newList"), pushed = true) {
                Box(Modifier.matchParentSize().padding(horizontal = (PLATE_EDGE + 3).dp), contentAlignment = Alignment.Center) {
                    Row(Modifier.fitted(), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = Engraved, modifier = Modifier.size(18.dp))
                        Text(stringResource(R.string.lists_new), color = Engraved, style = style.pressedIn(InBrass), maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

/** From the words on the plate to its edges, in dp. */
private const val PLATE_EDGE = 3f

// ---- the box on top ----

/** What is typed on the cards in the box. */
private val OnIndex = Color(0xFF3A3029)

/** The line below the page on the card in front: how far the book is read. */
private val LineBehind = Color(60, 40, 25).copy(alpha = 0.18f)
private val LineRead = Color(0xFFB4532A)

/**
 * The box with the books being read, up to three with a tab of their own; the card in front has the author and the page. All of it is one thing
 * to tap, and leads to the shelf of these books. [books] is null while nobody knows them yet.
 */
@Composable
private fun ReadingBox(books: List<Book>?, onOpen: (ReadingStatus) -> Unit) {
    val reading = ReadingStatus.READING
    val inside = remember(books) { inTheBox(books.orEmpty()) }
    Furniture("cat_top_${inside.size}", Modifier) {
        // The crown below the box is not part of it.
        Box(Modifier.fillMaxWidth().height(BOX_HIGH.dp).clickable(interactionSource = null, indication = null, enabled = books != null, role = Role.Button) { onOpen(reading) }.testTag("list_${reading.name}")) {
            val here = this@Furniture
            with(here) {
                if (books != null) {
                    val count = books.count { it.status == reading }
                    Box(Modifier.at("label"), contentAlignment = Alignment.Center) { LabelWords(stringResource(reading.labelRes()), count, own = false) }
                }
                inside.forEachIndexed { i, book ->
                    Box(Modifier.at("tab$i").padding(horizontal = 2.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.fitted()) { Text(book.title, color = onLabel(OnCard), style = Typed(11.5f, 14f, bold = true, spacing = -0.35f), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
                inside.firstOrNull()?.let { InFront(it, Modifier.at("body")) }
            }
        }
    }
}

/** The box is this high on its piece, in dp. */
private const val BOX_HIGH = 128f

/** The line that says how far the book is read is so far below the upper edge of the card, and so high, in dp. The front of the box begins right below it. */
private const val READ_AT = 24f
private const val READ_HIGH = 3f

@Composable
private fun InFront(book: Book, modifier: Modifier) {
    Box(modifier.padding(horizontal = 6.dp)) {
        val style: TextStyle = Typed(11.5f, 14f, spacing = -0.3f)
        val ink = onLabel(OnIndex)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(book.authors, Modifier.weight(1f), color = ink, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (book.progress != null) Text(stringResource(R.string.lists_card_page, book.currentPage, book.pageCount), color = ink, style = style, maxLines = 1, softWrap = false)
        }
        book.progress?.let { read ->
            Spacer(
                Modifier.offset(y = READ_AT.dp).fillMaxWidth().height(READ_HIGH.dp).drawBehind {
                    val round = CornerRadius(2.dp.toPx())
                    drawRoundRect(LineBehind, cornerRadius = round)
                    drawRoundRect(LineRead, Offset.Zero, Size(size.width * read, size.height), round)
                },
            )
        }
    }
}

// ---- without lists of one's own ----

/** The hint on a slip that is pinned over the first blank drawers. */
@Composable
private fun NoLists() {
    Slip(Modifier.padding(top = 22.dp).width(272.dp).testTag("noLists"), tilt = -0.8f, tack = Tacked.MIDDLE) {
        Text(stringResource(R.string.lists_custom_empty), Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 18.dp), color = inks().ink, style = Print(17f, 23f), textAlign = TextAlign.Center)
    }
}

// ---- a name ----

/** Asks for a name: of a list, of somebody a book is lent to, of the reader. */
@Composable
fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    PaperDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            RuledField(name, { name = it.take(40) }, Modifier.fillMaxWidth().testTag("nameField"), byHand = true, label = stringResource(R.string.lists_name), singleLine = true)
        },
        confirmButton = { Word(onClick = { onConfirm(name.trim()) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { Word(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
