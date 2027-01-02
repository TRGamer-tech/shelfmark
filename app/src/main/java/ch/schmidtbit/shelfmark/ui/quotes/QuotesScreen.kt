package ch.schmidtbit.shelfmark.ui.quotes

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.QuoteWithBook
import ch.schmidtbit.shelfmark.data.remote.oneSign
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.components.ConfirmDelete
import ch.schmidtbit.shelfmark.ui.paper.CardLine
import ch.schmidtbit.shelfmark.ui.paper.CardRule
import ch.schmidtbit.shelfmark.ui.paper.DeskPage
import ch.schmidtbit.shelfmark.ui.paper.FollowsList
import ch.schmidtbit.shelfmark.ui.paper.Hand
import ch.schmidtbit.shelfmark.ui.paper.IndexCard
import ch.schmidtbit.shelfmark.ui.paper.LocalIndexCard
import ch.schmidtbit.shelfmark.ui.paper.MarkerButton
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.PrintedSign
import ch.schmidtbit.shelfmark.ui.paper.RuledField
import ch.schmidtbit.shelfmark.ui.paper.Slip
import ch.schmidtbit.shelfmark.ui.paper.Tacked
import ch.schmidtbit.shelfmark.ui.paper.Typed
import ch.schmidtbit.shelfmark.ui.paper.inks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** From the status bar to the first cutting, and between two of them. */
private val ABOVE = 8.dp
private val BETWEEN = 17.dp

/** On a wide screen a cutting gets no wider than this: the lines of a book are not longer either. */
private val WIDEST = 460.dp

/**
 * A quote, and what it is found by: the passage, the note beside it, and what the book is called, with a sign between them that nobody types, so that
 * nothing is found from the end of one into the next. With a few thousand quotes this is the dear part of a search, so it is done once for each of them, not again for every letter.
 */
internal class Sought(val item: QuoteWithBook) {
    private val said by lazy(LazyThreadSafetyMode.PUBLICATION) { alike(listOf(item.quote.text, item.quote.note, item.bookTitle, item.bookAuthors).joinToString("\u0000")) }

    /** Does it now, so that nobody has to wait for it later. */
    fun makeReady() {
        said
    }

    /** Whether every one of the [words] is somewhere in it ([wordsOf]). */
    fun has(words: List<String>): Boolean = words.all { it in said }
}

/** The words of what is looked for, as [Sought] compares them. */
internal fun wordsOf(wanted: String): List<String> = wanted.split(' ').filter { it.isNotBlank() }.map(::alike)

/** Letters as they are told apart without regard to case, by the rule of `equals(ignoreCase = true)`. A text made small as a whole would follow another one: a sigma at the end of a word is another sign there. */
private fun alike(text: String): String = oneSign(text).let { one -> String(CharArray(one.length) { one[it].uppercaseChar().lowercaseChar() }) }

/**
 * Every saved quote, across all books: cuttings from their pages on the desk, one below the other. Searching is on the card of the index.
 * A quote belongs to a book. Before there is one the page says so and leads to adding it, before anybody has photographed or typed something.
 */
@Composable
fun QuotesScreen(onAdd: () -> Unit, onEdit: (Long) -> Unit, onSettings: () -> Unit = {}, onAddBook: () -> Unit = {}, onOpenBook: ((Long) -> Unit)? = null) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val quotes by remember(container) { container.library.quotes.map { all -> all.map(::Sought) }.flowOn(Dispatchers.Default) }.collectAsStateWithLifecycle(initialValue = null)
    // The quotes are there at once. What a search asks for is made ready behind them, away from the thread that draws.
    LaunchedEffect(quotes) { withContext(Dispatchers.Default) { quotes?.forEach { it.makeReady() } } }
    val anyBook by container.library.anyBook.collectAsStateWithLifecycle(initialValue = true)
    var query by rememberSaveable { mutableStateOf("") }
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }
    val all = quotes ?: emptyList()
    val wanted = query.trim()
    val visible = remember(all, wanted) {
        val words = wordsOf(wanted)
        all.filter { it.has(words) }.map { it.item }
    }

    DeskPage(
        stringResource(R.string.tab_quotes),
        action = {
            if (anyBook) MarkerButton(text = { Text(stringResource(R.string.quote_add)) }, onClick = onAdd, modifier = Modifier.testTag("newQuote"))
            else MarkerButton(text = { Text(stringResource(R.string.add_book)) }, onClick = onAddBook, modifier = Modifier.testTag("bookForQuotes"))
        },
    ) { covered ->
        val list = rememberLazyListState()
        FollowsList(list)
        LazyColumn(
            Modifier.fillMaxSize().testTag("quotes"), list,
            contentPadding = PaddingValues(top = covered.calculateTopPadding() + ABOVE, bottom = covered.calculateBottomPadding() + BETWEEN),
            verticalArrangement = Arrangement.spacedBy(BETWEEN),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (wanted.isNotEmpty()) item(key = "wanted") { Wanted(wanted, visible.size, onClear = { query = "" }) }
            if (quotes != null && all.isEmpty()) item(key = "empty") { Nothing(stringResource(if (anyBook) R.string.quote_empty else R.string.quote_needs_book)) }
            items(visible, key = { it.quote.id }) { item ->
                CutQuote(
                    item, Modifier.widthIn(max = WIDEST), onEdit = { onEdit(item.quote.id) }, onOpenBook = onOpenBook?.let { { it(item.quote.bookId) } },
                    onShare = { share(context, item) }, onDelete = { deleting = item.quote.id },
                )
            }
        }
    }

    IndexCard {
        val index = LocalIndexCard.current
        // Without any quote there is nothing to look for.
        if (all.isNotEmpty()) RuledField(
            query, { query = it }, Modifier.fillMaxWidth().testTag("quoteSearch"),
            textStyle = Typed(14.5f, 20f, spacing = -0.4f),
            placeholder = stringResource(R.string.quote_search_hint),
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = if (query.isEmpty()) null else ({ PrintedSign(Icons.Rounded.Close, stringResource(R.string.action_clear), { query = "" }, drawn = 20.dp) }),
            singleLine = true,
        )
        CardRule()
        CardLine(Icons.Rounded.Add, stringResource(R.string.quote_add), { index.push(); onAdd() }, Modifier.testTag("cardNewQuote"), enabled = anyBook)
        CardLine(Icons.Rounded.Settings, stringResource(R.string.settings_title), { index.push(); onSettings() }, Modifier.testTag("cardSettings"))
    }

    deleting?.let { id ->
        ConfirmDelete(stringResource(R.string.delete_quote_title), onDismiss = { deleting = null }) {
            deleting = null
            container.launch { container.library.deleteQuote(id) }
        }
    }
}

/** Hands a quote on as text, with where it is from below it. */
private fun share(context: Context, item: QuoteWithBook) {
    val text = context.getString(R.string.quote_shared, item.quote.text) + "\n${item.bookAuthors.ifBlank { null }?.let { "$it, " }.orEmpty()}${item.bookTitle}"
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, null))
}

/** While somebody looks for something, a note at the top says for what, how much there is of it, and shows everything again with its cross. */
@Composable
private fun Wanted(words: String, found: Int, onClear: () -> Unit) {
    val inks = inks()
    Slip(Modifier.padding(horizontal = 30.dp).widthIn(max = 312.dp).fillMaxWidth(), tilt = -0.6f, tack = Tacked.MIDDLE) {
        Row(Modifier.padding(start = 18.dp, end = 16.dp, top = 14.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }.testTag("quotesWanted")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(words, Modifier.weight(1f, fill = false).alignByBaseline(), color = inks.hand, style = Hand(23f, 26f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (found > 0) Text(pluralStringResource(R.plurals.quote_count, found, found), Modifier.alignByBaseline(), color = inks.soft, style = Typed(12.5f, 16f), maxLines = 1)
                }
                if (found == 0) Text(stringResource(R.string.search_nothing), color = inks.soft, style = Print(16f, 20f))
            }
            PrintedSign(Icons.Rounded.Close, stringResource(R.string.action_clear), onClear, Modifier.testTag("quoteSearchClear"))
        }
    }
}

/** What there is to say when there is nothing to show yet, on a note on the desk. */
@Composable
private fun Nothing(text: String) {
    Slip(Modifier.padding(horizontal = 24.dp).widthIn(max = 312.dp).fillMaxWidth(), tilt = -0.8f, tack = Tacked.MIDDLE, padding = PaddingValues(start = 22.dp, end = 20.dp, top = 22.dp, bottom = 20.dp)) {
        Text(text, style = Print(17f, 23f))
    }
}

/** One quote on the desk: the whole cutting opens it to edit, and what else can be done with it is behind its three dots. */
@Composable
private fun CutQuote(item: QuoteWithBook, modifier: Modifier, onEdit: () -> Unit, onOpenBook: (() -> Unit)?, onShare: () -> Unit, onDelete: () -> Unit) {
    val lies = remember(item.quote.id) { cuttingOf(item.quote.id) }
    Box(modifier.padding(start = lies.left.dp, end = lies.right.dp)) {
        QuoteCutting(
            item, flagged = lies.flag.dp,
            Modifier.fillMaxWidth().testTag("quoteCard").clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = stringResource(R.string.action_edit), onClick = onEdit),
            onEdit, onOpenBook, onShare, onDelete,
        )
    }
}
