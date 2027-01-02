@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package ch.schmidtbit.shelfmark.ui.add

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.cart.Cart
import ch.schmidtbit.shelfmark.data.cart.CartItem
import ch.schmidtbit.shelfmark.data.cart.CartSettings
import ch.schmidtbit.shelfmark.data.cart.ShelfCheck
import ch.schmidtbit.shelfmark.data.model.Ownership
import ch.schmidtbit.shelfmark.data.model.Shelf
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.components.BookCover
import ch.schmidtbit.shelfmark.ui.coverModelOf
import ch.schmidtbit.shelfmark.ui.edit.StatusChips
import ch.schmidtbit.shelfmark.ui.labelRes
import ch.schmidtbit.shelfmark.ui.paper.Choice
import ch.schmidtbit.shelfmark.ui.paper.Choices
import ch.schmidtbit.shelfmark.ui.paper.DeskPage
import ch.schmidtbit.shelfmark.ui.paper.FollowsList
import ch.schmidtbit.shelfmark.ui.paper.LeatherButton
import ch.schmidtbit.shelfmark.ui.paper.PaperDialog
import ch.schmidtbit.shelfmark.ui.paper.PencilCircle
import ch.schmidtbit.shelfmark.ui.paper.PencilSign
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.PulledCard
import ch.schmidtbit.shelfmark.ui.paper.Slip
import ch.schmidtbit.shelfmark.ui.paper.SmallHeading
import ch.schmidtbit.shelfmark.ui.paper.TickBox
import ch.schmidtbit.shelfmark.ui.paper.TickWord
import ch.schmidtbit.shelfmark.ui.paper.TitleSlip
import ch.schmidtbit.shelfmark.ui.paper.Typed
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.inks
import kotlinx.coroutines.CancellationException

// The screens of the book cart (data/cart): the bar that says it holds books, the button
// that puts a search result on it, and the cart itself, where the books are set and shelved.

/** A library's book cart: two posts, a shelf with three books on it, and wheels. The website draws the same. */
val CartIcon: ImageVector by lazy {
    ImageVector.Builder(name = "BookCart", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(
            addPathNodes("M3 3h2v13h14V3h2v15H3zM7 6h2.5v9H7zM10.5 4h3v11h-3zM14.5 7H17v8h-2.5zM6.5 19a1.5 1.5 0 1 1 0 3 1.5 1.5 0 0 1 0-3zM17.5 19a1.5 1.5 0 1 1 0 3 1.5 1.5 0 0 1 0-3z"),
            fill = SolidColor(Color.Black),
        )
        .build()
}

/** While the cart holds books, the screens for adding them say so at the bottom, with the way to it. */
@Composable
fun CartBar(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val cart by LocalContainer.current.cart.cart.collectAsStateWithLifecycle()
    val count = cart.count
    if (count == 0) return
    Slip(modifier.padding(horizontal = 14.dp, vertical = 12.dp).widthIn(max = 480.dp).fillMaxWidth().testTag("cartBar")) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(CartIcon, contentDescription = null, tint = inks().cardHead)
            Text(pluralStringResource(R.plurals.cart_count, count, count), style = Typed(13f, 17f), modifier = Modifier.weight(1f).padding(start = 12.dp, end = 4.dp).testTag("cartCount"))
            Word(onClick = onOpen, modifier = Modifier.testTag("openCart")) { Text(stringResource(R.string.cart_open)) }
        }
    }
}

/** What puts a search result on the cart: a plus in a circle in red pencil. Once it is there, a tick stands in it, and a tap takes the book off again. */
@Composable
fun CartToggle(on: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val says = stringResource(if (on) R.string.cart_on else R.string.cart_put)
    PencilCircle(if (on) PencilSign.TICK else PencilSign.PLUS, modifier.toggleable(on, interactionSource = null, indication = null, role = Role.Checkbox) { onToggle() }.semantics { contentDescription = says }.padding(5.dp))
}

/**
 * The cart: at the top how its books are shelved, below the books, at the bottom the button
 * that shelves them all. [onShelved] is told how many went onto the shelf.
 */
@Composable
fun CartScreen(onBack: () -> Unit, onShelved: (Int) -> Unit) {
    val container = LocalContainer.current
    val cart by container.cart.cart.collectAsStateWithLifecycle()
    val library by container.library.books.collectAsStateWithLifecycle(initialValue = null)
    val shelves by container.library.shelves.collectAsStateWithLifecycle(initialValue = emptyList())
    val coverDir = container.covers.dir
    val context = LocalContext.current
    val check = remember(library) { library?.let(::ShelfCheck) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var askClear by rememberSaveable { mutableStateOf(false) }
    var shelving by remember { mutableStateOf(false) }
    fun change(edit: (Cart) -> Cart) {
        container.launch { container.cart.change(edit) }
    }
    // Until the shelf is known, nothing is said to be on it, and nothing is shelved.
    val toShelve = check?.toShelve(cart)?.size ?: 0

    val title = stringResource(R.string.cart_title)
    DeskPage(
        title,
        back = onBack,
        action = if (toShelve > 0) ({
            LeatherButton(
                onClick = {
                    shelving = true
                    container.launch {
                        try {
                            onShelved(container.shelveCart())
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // No room left on the phone, say. The books are still on the cart, and the button can be tapped again.
                            shelving = false
                            Toast.makeText(context, context.getString(R.string.save_failed), Toast.LENGTH_LONG).show()
                        }
                    }
                },
                enabled = !shelving,
                modifier = Modifier.testTag("shelveCart"),
            ) { Text(pluralStringResource(R.plurals.cart_shelve, toShelve, toShelve)) }
        }) else null,
        titled = true,
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().testTag("cartList"), rememberLazyListState().also { FollowsList(it) },
            PaddingValues(top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item(key = "forAll") {
                TitleSlip(title, Modifier.widthIn(max = 560.dp)) {
                    if (cart.count == 0) {
                        Text(stringResource(R.string.cart_empty), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp).testTag("cartEmpty"))
                        return@TitleSlip
                    }
                    SmallHeading(stringResource(R.string.cart_for_all), Modifier.padding(top = 4.dp))
                    CartSettingsEditor(cart.forAll, shelves, tag = "all") { edit -> change { it.forAll(edit) } }
                    Text(stringResource(R.string.cart_each_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
                    Word(onClick = { askClear = true }, modifier = Modifier.align(Alignment.End).offset(x = 8.dp, y = 8.dp).testTag("cartClear")) { Text(stringResource(R.string.cart_clear)) }
                }
            }
            items(cart.items, key = { it.key }) { item ->
                CartRow(
                    item = item,
                    settings = cart.settingsOf(item),
                    shelves = shelves,
                    cover = coverModelOf(coverDir, item.book),
                    here = check?.alreadyHere(item) == true,
                    onOpen = { editing = item.key },
                    onTakeOff = { change { it.takeOff(item.key) } },
                    onAnyway = { wanted -> change { it.anyway(item.key, wanted) } },
                )
            }
        }
    }

    editing?.let { key ->
        val item = cart.items.firstOrNull { it.key == key }
        if (item == null) {
            editing = null
        } else {
            PulledCard({ editing = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).testTag("cartOne")) {
                    Text(item.book.title, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    if (item.book.authors.isNotBlank()) Text(item.book.authors, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(12.dp))
                    CartSettingsEditor(cart.settingsOf(item), shelves, tag = "one") { edit -> change { it.forOne(key, edit) } }
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        if (item.own != null) {
                            Word(onClick = { change { it.likeTheRest(key) } }, modifier = Modifier.testTag("likeTheRest")) { Text(stringResource(R.string.cart_like_rest)) }
                        }
                        Word(onClick = { editing = null }, modifier = Modifier.testTag("cartOneDone")) { Text(stringResource(R.string.action_ok)) }
                    }
                }
            }
        }
    }

    if (askClear) {
        PaperDialog(
            onDismissRequest = { askClear = false },
            title = { Text(stringResource(R.string.cart_clear_title)) },
            confirmButton = {
                Word(onClick = { askClear = false; change { it.emptied() } }, modifier = Modifier.testTag("cartClearConfirm")) { Text(stringResource(R.string.cart_clear)) }
            },
            dismissButton = { Word(onClick = { askClear = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

/** A book on the cart: what it is, how it will be shelved, whether it is on the shelf already. */
@Composable
private fun CartRow(
    item: CartItem,
    settings: CartSettings,
    shelves: List<Shelf>,
    cover: Any?,
    here: Boolean,
    onOpen: () -> Unit,
    onTakeOff: () -> Unit,
    onAnyway: (Boolean) -> Unit,
) {
    val inks = inks()
    Slip(Modifier.padding(horizontal = 14.dp, vertical = 5.dp).widthIn(max = 532.dp).fillMaxWidth(), toRead = true) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(start = 14.dp, end = 2.dp, top = 12.dp, bottom = 12.dp).testTag("cartItem_${item.key}"), verticalAlignment = Alignment.Top) {
            BookCover(item.book.title, "", cover, Modifier.width(44.dp), cornerRadius = 2.dp, elevation = 2.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(item.book.title, color = inks.ink, style = Print(17f, 20f, weight = 600), maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (item.book.authors.isNotBlank()) Text(item.book.authors, color = inks.soft, style = Print(15f, 18f, italic = true), maxLines = 1, overflow = TextOverflow.Ellipsis)
                // How it goes onto the shelf. A book set apart says so, so that a change for all that passes it by is no surprise.
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (item.own != null) Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.cart_own), tint = inks.red, modifier = Modifier.padding(end = 5.dp).size(16.dp))
                    Text(settingsLine(settings, shelves), color = if (item.own != null) inks.red else inks.faint, style = Typed(11.5f, 15f), modifier = Modifier.testTag("cartSettings_${item.key}"))
                }
                if (here) {
                    Text(stringResource(R.string.cart_already_here), color = inks.stampRed, style = Print(15f, 19f, weight = 600), modifier = Modifier.padding(top = 5.dp).testTag("alreadyHere_${item.key}"))
                    Row(
                        Modifier.toggleable(value = item.anyway, interactionSource = null, indication = null, role = Role.Checkbox, onValueChange = onAnyway).heightIn(min = 40.dp).testTag("anyway_${item.key}"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TickBox(ToggleableState(item.anyway))
                        Text(stringResource(R.string.cart_anyway), style = Print(16f, 20f))
                    }
                }
            }
            IconButton(onClick = onTakeOff, modifier = Modifier.testTag("takeOff_${item.key}")) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cart_take_off), tint = inks.cardHead)
            }
        }
    }
}

/** "Read · Owned · Holiday", in a few words. */
@Composable
private fun settingsLine(settings: CartSettings, shelves: List<Shelf>): String =
    (listOf(stringResource(settings.status.labelRes()), stringResource(settings.ownership.labelRes())) + shelves.filter { it.id in settings.listIds }.map { it.name })
        .joinToString(" · ")

/** How books are shelved: the list, whose they are, and lists of the reader's own, as many as they like. */
@Composable
private fun CartSettingsEditor(settings: CartSettings, shelves: List<Shelf>, tag: String, onChange: ((CartSettings) -> CartSettings) -> Unit) {
    Column {
        FormLabel(stringResource(R.string.edit_add_to))
        StatusChips(settings.status, tag = "${tag}_status") { status -> onChange { it.withStatus(status) } }
        FormLabel(stringResource(R.string.book_section_ownership))
        Choices {
            Ownership.entries.forEach { ownership ->
                Choice(
                    selected = settings.ownership == ownership,
                    onClick = { onChange { it.withOwnership(ownership) } },
                    label = { Text(stringResource(ownership.labelRes())) },
                    modifier = Modifier.testTag("${tag}_own_${ownership.name}"),
                )
            }
        }
        if (shelves.isNotEmpty()) {
            FormLabel(stringResource(R.string.book_section_lists))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                shelves.forEach { shelf ->
                    TickWord(shelf.name, shelf.id in settings.listIds, { on -> onChange { it.withList(shelf.id, on) } }, Modifier.testTag("${tag}_list_${shelf.id}"))
                }
            }
        }
    }
}

@Composable
private fun FormLabel(text: String) = Text(text, color = inks().soft, style = Print(14.5f, 18f, italic = true), modifier = Modifier.padding(top = 8.dp))
