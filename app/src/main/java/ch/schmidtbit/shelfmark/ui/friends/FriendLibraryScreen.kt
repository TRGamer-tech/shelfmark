@file:OptIn(ExperimentalMaterial3Api::class)

package ch.schmidtbit.shelfmark.ui.friends

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.importer.CsvImporter
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.Friend
import ch.schmidtbit.shelfmark.data.model.FriendBook
import ch.schmidtbit.shelfmark.data.model.Loan
import ch.schmidtbit.shelfmark.data.model.LoanState
import ch.schmidtbit.shelfmark.data.model.Ownership
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.model.withDefaultsFor
import ch.schmidtbit.shelfmark.data.repo.ServerSync
import ch.schmidtbit.shelfmark.data.share.ShareCodec
import ch.schmidtbit.shelfmark.data.share.picture
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.components.BookCover
import ch.schmidtbit.shelfmark.ui.components.CoverShelf
import ch.schmidtbit.shelfmark.ui.components.LocalOnWall
import ch.schmidtbit.shelfmark.ui.components.LocalWallScroll
import ch.schmidtbit.shelfmark.ui.components.ShelfItem
import ch.schmidtbit.shelfmark.ui.components.ShelfSection
import ch.schmidtbit.shelfmark.ui.components.ShelfWall
import ch.schmidtbit.shelfmark.ui.components.WallScroll
import ch.schmidtbit.shelfmark.ui.labelRes
import ch.schmidtbit.shelfmark.ui.library.WallNote
import ch.schmidtbit.shelfmark.ui.paper.CardHeading
import ch.schmidtbit.shelfmark.ui.paper.CardIndex
import ch.schmidtbit.shelfmark.ui.paper.CardRule
import ch.schmidtbit.shelfmark.ui.paper.Chillies
import ch.schmidtbit.shelfmark.ui.paper.Choice
import ch.schmidtbit.shelfmark.ui.paper.Choices
import ch.schmidtbit.shelfmark.ui.paper.Hand
import ch.schmidtbit.shelfmark.ui.paper.IndexTab
import ch.schmidtbit.shelfmark.ui.paper.LeatherButton
import ch.schmidtbit.shelfmark.ui.paper.PulledCard
import ch.schmidtbit.shelfmark.ui.paper.RuledField
import ch.schmidtbit.shelfmark.ui.paper.SmallHeading
import ch.schmidtbit.shelfmark.ui.paper.Stars
import ch.schmidtbit.shelfmark.ui.paper.TabColour
import ch.schmidtbit.shelfmark.ui.paper.Typed
import ch.schmidtbit.shelfmark.ui.paper.WallPage
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.paper.rememberCardState
import ch.schmidtbit.shelfmark.ui.theme.LocalShelfColors
import ch.schmidtbit.shelfmark.util.Dates
import ch.schmidtbit.shelfmark.util.SortKey
import ch.schmidtbit.shelfmark.util.SortKeys
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** What a friend chose to show of their library. */
private sealed interface FriendFilter {
    data object All : FriendFilter
    data object Owned : FriendFilter
    data object Available : FriendFilter
    data class Status(val status: ReadingStatus) : FriendFilter
    data class OnList(val name: String) : FriendFilter

    companion object {
        private const val STATUS = "status "
        private const val LIST = "list "

        /** A filter in words, so that the same books are shown after the phone was turned. */
        val Words = Saver<FriendFilter, String>(
            save = { filter ->
                when (filter) {
                    All -> "all"
                    Owned -> "owned"
                    Available -> "available"
                    is Status -> STATUS + filter.status.name
                    is OnList -> LIST + filter.name
                }
            },
            restore = { words ->
                when {
                    words == "owned" -> Owned
                    words == "available" -> Available
                    words.startsWith(STATUS) -> ReadingStatus.entries.firstOrNull { it.name == words.removePrefix(STATUS) }?.let(::Status) ?: All
                    words.startsWith(LIST) -> OnList(words.removePrefix(LIST))
                    else -> All
                }
            },
        )
    }
}

/** Sorted by what [key] makes of each, which is worked out once for each and not for each comparison. */
private fun <T> inOrder(things: List<T>, key: (T) -> SortKey): List<T> = things.map { key(it) to it }.sortedBy { it.first }.map { it.second }

private fun FriendBook.listNames(): List<String> = shelves.split('\n').filter { it.isNotBlank() }

/** How many of a friend's [books] every filter shows, counted in one go: the lists a book is on are words in a text of its own, which is taken apart once for each book. */
private class FriendCounts(books: List<FriendBook>) {
    val all = books.size
    val owned = books.count { it.ownership == Ownership.OWNED }
    val available = books.count { it.available }
    val byStatus: Map<ReadingStatus?, Int> = books.groupingBy { it.status }.eachCount()

    /** The names of the lists in order, each with its number of books. */
    val byList: List<Pair<String, Int>> = books.flatMap { it.listNames().distinct() }.groupingBy { it }.eachCount().toList().let { lists -> inOrder(lists) { SortKeys.of(it.first) } }
}

/** What the database says about a friend: they, or that there is nobody of this name any more. */
private class Known(val friend: Friend?)

/** The days a friend read a book on, from when to when. While it is being read it has no end: the day it says then is that of the time before. */
private fun FriendBook.readOn(): List<Long> {
    val start = ShareCodec.dayFrom(startedOn)
    val end = ShareCodec.dayFrom(finishedOn)
    // A friend may keep to themselves what they are reading. An end before the beginning says it as well.
    val again = status == ReadingStatus.READING || (status == null && start != null && end != null && end < start)
    return listOfNotNull(start, end.takeIf { !again })
}

/** A friend's shelf: what they own, what they have read, and what can be borrowed. */
@Composable
fun FriendLibraryScreen(friendId: String, onBack: () -> Unit) {
    val container = LocalContainer.current
    val context = LocalContext.current
    // Both are null until they are read for the first time: before that nobody is gone, and no shelf is empty.
    val known by remember(friendId) { container.social.friend(friendId).map { Known(it) } }.collectAsStateWithLifecycle(initialValue = null)
    // In the order of one's own shelf, and worked out beside the thread that draws.
    val read by remember(friendId) { container.social.friendBooks(friendId).map { books -> inOrder(books) { SortKeys.ofTitle(it.title) } }.flowOn(Dispatchers.Default) }
        .collectAsStateWithLifecycle(initialValue = null)
    val friend = known?.friend
    val books = read.orEmpty()
    val loans by container.social.loans.collectAsStateWithLifecycle(initialValue = emptyList())
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
    var chosen by rememberSaveable(stateSaver = FriendFilter.Words) { mutableStateOf<FriendFilter>(FriendFilter.All) }
    // The book whose sheet is open, by the id it has in the friend's library. The rows here are
    // written anew, with new numbers, whenever the friend's shelf arrives again, and a loan
    // makes that happen while the sheet is open.
    var openId by rememberSaveable { mutableStateOf<Long?>(null) }
    val available = LocalShelfColors.current.good

    // The way back is taken once, whoever asks for it first: what the reader did here, or the friend who went.
    var left by remember { mutableStateOf(false) }
    var ownDoing by remember { mutableStateOf(false) }
    fun leave() {
        if (left) return
        left = true
        onBack()
    }
    // Whose shelf it is stands over it until the page is gone, also once they are no friend any more.
    var last by remember { mutableStateOf<Friend?>(null) }
    if (friend != null) last = friend
    LaunchedEffect(known) {
        if (known == null || friend != null || left) return@LaunchedEffect
        // Their side can end it as well, while one looks at the shelf or while the app is closed, and then it is said. Whoever did it themselves knows.
        if (!ownDoing && container.social.blocked.first().none { it.id == friendId }) Toast.makeText(context, R.string.loan_error_not_friends, Toast.LENGTH_LONG).show()
        leave()
    }

    // Every filter there is, with its name, how many books it shows, and whether it is a list they made themselves.
    val counts = remember(books) { FriendCounts(books) }
    val filters = buildList {
        add(FriendShown(FriendFilter.All, stringResource(R.string.filter_all), counts.all))
        add(FriendShown(FriendFilter.Owned, stringResource(R.string.friend_filter_owned), counts.owned))
        add(FriendShown(FriendFilter.Available, stringResource(R.string.friend_filter_available), counts.available))
        if (friend?.includesStatus == true) {
            listOf(ReadingStatus.READ, ReadingStatus.READING, ReadingStatus.WISHLIST).forEach { status ->
                add(FriendShown(FriendFilter.Status(status), stringResource(status.labelRes()), counts.byStatus[status] ?: 0))
            }
            counts.byList.forEach { (name, count) -> add(FriendShown(FriendFilter.OnList(name), name, count, own = true)) }
        }
    }
    // A list that is no longer there shows nothing, and would not even say its name. Then all of them are shown again.
    val filter = if (friend == null || read == null || filters.any { it.filter == chosen }) chosen else FriendFilter.All

    val visible = remember(books, filter) {
        books.filter { book ->
            when (val f = filter) {
                FriendFilter.All -> true
                FriendFilter.Owned -> book.ownership == Ownership.OWNED
                FriendFilter.Available -> book.available
                is FriendFilter.Status -> book.status == f.status
                is FriendFilter.OnList -> f.name in book.listNames()
            }
        }
    }
    val borrowable = stringResource(R.string.friend_filter_available)
    val sections = remember(visible, available, borrowable) {
        listOf(
            ShelfSection(
                key = "friend",
                items = visible.map { ShelfItem(it.localId, it.title, it.authors, it.picture, it.pageCount, it.format, ribbon = if (it.available) available else null, says = if (it.available) borrowable else null) },
            ),
        )
    }
    val card = rememberCardState()
    val name = last?.name.orEmpty()
    // A friend's books stand in a bookcase in front of the same painted wall as one's own, which moves with them.
    val wallScroll = remember { WallScroll() }
    CompositionLocalProvider(LocalWallScroll provides wallScroll) {
        WallPage(title = name, back = onBack, lamp = false, wall = { ShelfWall(Modifier.matchParentSize()) }) { padding ->
            Box(Modifier.fillMaxSize().nestedScroll(wallScroll.connection)) {
                CompositionLocalProvider(LocalOnWall provides true) {
                    CoverShelf(
                        if (visible.isEmpty()) emptyList() else sections,
                        { item -> openId = books.firstOrNull { it.localId == item.key }?.remoteId },
                        contentPadding = PaddingValues(bottom = 24.dp),
                        header = { FriendNote(name, if (read == null) null else visible.size, filters.firstOrNull { it.filter == filter }) { chosen = FriendFilter.All } },
                        above = padding.calculateTopPadding(),
                        covered = padding.calculateBottomPadding(),
                        shown = filter,
                    )
                }
            }
        }
    }
    // Their shelves have a single card in the index: which of the books are shown, and what one can do with a friend.
    CardIndex(listOf(IndexTab(name, Icons.Rounded.Person, TabColour.ROSE, "friendTab")), 0, { }, state = card) {
        CardHeading(stringResource(R.string.library_show))
        Choices {
            filters.forEach { each ->
                Choice(filter == each.filter, { chosen = each.filter; card.push() }, label = { Text(each.name) }, count = each.count)
            }
        }
        // Once they are no friend any more there is nothing left to do here.
        friend?.let {
            CardRule()
            FriendLines(it, onSure = { sure -> ownDoing = sure }, onGone = ::leave)
        }
    }

    val open = books.firstOrNull { it.remoteId == openId }
    if (open != null && friend != null) {
        // My loans of this very book, the newest first. An open one is where things stand,
        // one that is over is what came of asking the last time.
        val mine = loans.filter { !it.lender && it.peerId == friendId && it.bookId == open.remoteId }
        FriendBookSheet(
            friend = friend,
            book = open,
            loan = mine.firstOrNull { !it.over } ?: mine.firstOrNull(),
            // Borrowing goes from account to account: both have to be on the server.
            cannotAsk = when {
                container.server.available && settings?.signedIn == false -> R.string.friend_borrow_sign_in
                settings?.signedIn != true || !friend.online -> R.string.friend_borrow_needs_account
                else -> null
            },
            onDismiss = { openId = null },
            onBlocked = { openId = null; leave() },
        )
    }
}

/** One of the things a friend's shelves can show. */
private class FriendShown(val filter: FriendFilter, val name: String, val count: Int, val own: Boolean = false)

/**
 * The note above a friend's bookcase: whose it is, how many books are shown, and while that is not all of them, which ones, with a cross that shows all again.
 * The [count] is null until they are read.
 */
@Composable
private fun FriendNote(name: String, count: Int?, shown: FriendShown?, onAll: () -> Unit) {
    // Beside the ribbon.
    Box(Modifier.fillMaxWidth().padding(start = 62.dp, top = 24.dp, end = 12.dp, bottom = 44.dp), contentAlignment = Alignment.TopCenter) {
        WallNote(Modifier.testTag("friendNote")) {
            val inks = inks()
            Row {
                Column(Modifier.weight(1f)) {
                    Text(name, color = inks.hand, style = Hand(31f, 32f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (shown != null && shown.filter != FriendFilter.All) {
                        if (shown.own) Text(shown.name, Modifier.padding(top = 4.dp), color = inks.hand, style = Hand(22f, 25f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        else Text(shown.name, Modifier.padding(top = 4.dp), color = inks.ink, style = Typed(16f, 21f, bold = true), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        when (count) {
                            null -> ""
                            0 -> stringResource(R.string.library_nothing_matches)
                            else -> pluralStringResource(R.plurals.book_count, count, count)
                        },
                        Modifier.padding(top = 1.dp), color = inks.soft, style = Typed(12.5f, 16f, spacing = -0.35f),
                    )
                }
                if (shown != null && shown.filter != FriendFilter.All) {
                    Box(Modifier.offset(x = 12.dp, y = (-9).dp).size(48.dp).clickable(role = Role.Button, onClick = onAll).testTag("showAll"), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.library_show_all), tint = inks.red, modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
    }
}

/** How a friend's book stands in the reader's own library. */
private enum class Here { NOWHERE, WISHED, ON_SHELF }

/**
 * What [library] says to a book: the same one is there when the ISBN matches, or the title and the first author do. The whole library is asked, for
 * two books of one name in it say that this is the name of a series, and then another ISBN is a volume that is not there.
 */
private fun standsHere(book: Book, library: List<Book>): Here {
    val known = CsvImporter.Index(library)
    val at = HashSet<Int>()
    while (true) at += known.find(book, but = at).takeIf { it >= 0 } ?: break
    val same = at.map { library[it] }
    return when {
        same.isEmpty() -> Here.NOWHERE
        same.all { it.status == ReadingStatus.WISHLIST } -> Here.WISHED
        else -> Here.ON_SHELF
    }
}

/** The word that puts a friend's book on the reader's own wishlist, or that it is there already, or on the shelf: nobody wishes for a book twice. */
@Composable
private fun Wish(book: FriendBook, modifier: Modifier) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val wish = remember(book) {
        Book(
            title = book.title, authors = book.authors, isbn = book.isbn, coverUrl = book.picture.orEmpty(),
            pageCount = book.pageCount, format = book.format, description = book.description,
        ).withDefaultsFor(ReadingStatus.WISHLIST, Dates.today())
    }
    // Null until the own library has been looked through.
    val here by remember(wish) { container.library.books.map { standsHere(wish, it) }.flowOn(Dispatchers.Default) }.collectAsStateWithLifecycle(initialValue = null)
    var wishing by remember { mutableStateOf(false) }
    when (here) {
        Here.WISHED, Here.ON_SHELF -> Text(
            stringResource(if (here == Here.WISHED) R.string.friend_wishlisted else R.string.cart_already_here), modifier.padding(vertical = 14.dp).testTag("friendWished"),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        else -> Word(
            enabled = here != null && !wishing,
            onClick = {
                wishing = true
                container.launch {
                    try {
                        // Looked up once more: the last tap can have been a moment ago.
                        if (withContext(Dispatchers.Default) { standsHere(wish, container.library.allBooks()) } == Here.NOWHERE) container.library.addBook(wish)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        Toast.makeText(context, R.string.save_failed, Toast.LENGTH_LONG).show()
                    }
                    wishing = false
                }
            },
            modifier = modifier.testTag("friendWish"),
        ) { Text(stringResource(R.string.friend_add_to_wishlist)) }
    }
}

/** [loan] is my newest loan of this book, [cannotAsk] the text that says why borrowing is not on offer here. */
@Composable
private fun FriendBookSheet(friend: Friend, book: FriendBook, loan: Loan?, cannotAsk: Int?, onDismiss: () -> Unit, onBlocked: () -> Unit) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val resources = LocalResources.current
    var note by rememberSaveable { mutableStateOf("") }
    var asking by remember { mutableStateOf(false) }

    PulledCard(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).testTag("friendBookSheet")) {
            Row {
                BookCover(book.title, book.authors, book.picture, Modifier.width(96.dp))
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(book.title, style = MaterialTheme.typography.titleLarge, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    if (book.authors.isNotBlank()) Text(book.authors, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(
                            when (book.ownership) {
                                Ownership.OWNED -> R.string.friend_owns
                                Ownership.BORROWED -> R.string.friend_borrowed
                                Ownership.NOT_OWNED -> R.string.friend_not_owned
                            },
                            friend.name,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    book.status?.let { Text(stringResource(it.labelRes()), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary) }
                }
            }
            if (friend.includesRatings && (book.rating > 0f || book.spice > 0 || book.review.isNotBlank())) {
                Spacer(Modifier.height(16.dp))
                SmallHeading(stringResource(R.string.friend_opinion, friend.name))
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (book.rating > 0f) Stars(book.rating, starSize = 24.dp)
                    if (book.spice > 0) Chillies(book.spice)
                }
                val days = book.readOn()
                if (days.isNotEmpty()) {
                    Text(
                        days.joinToString("  -  ") { Dates.format(it) },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                // Their own words are written by hand.
                if (book.review.isNotBlank()) Text(book.review, color = inks().hand, style = Hand(21f, 27f, weight = 500), modifier = Modifier.padding(top = 8.dp))
            }
            // Words of their own: a review, or the names of the lists they put the book on, which are labels above their shelf.
            if (friend.online && ((friend.includesRatings && book.review.isNotBlank()) || (friend.includesStatus && book.listNames().isNotEmpty()))) {
                ReportButton(ReportAbout(friend.id, friend.name, book = book), Modifier.offset(x = (-12).dp), onBlocked)
            }
            if (book.description.isNotBlank()) {
                Text(book.description, style = MaterialTheme.typography.bodyMedium, maxLines = 6, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 16.dp))
            }
            Spacer(Modifier.height(20.dp))
            if (loan != null) {
                LoanStatus(loan, Modifier.testTag("loanState"))
                // Who taps first is not obvious, so it is said where the next step is the other's or a joint one.
                val hint = when (loan.state) {
                    LoanState.AGREED -> R.string.loan_handover_hint
                    LoanState.ON_LOAN -> R.string.loan_return_hint
                    else -> null
                }
                if (hint != null) {
                    Text(
                        stringResource(hint, loanPeer(resources, loan)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                if (!loan.over) LoanButtons(loan)
                LoanReport(loan, Modifier.offset(x = (-12).dp), onBlocked)
            }
            when {
                loan != null && !loan.over -> Unit
                !book.available -> Text(
                    stringResource(R.string.friend_not_available),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                cannotAsk != null -> Text(
                    stringResource(cannotAsk),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("cannotAsk"),
                )
                else -> {
                    RuledField(
                        value = note,
                        onValueChange = { note = it.take(200) },
                        label = stringResource(R.string.friend_borrow_note),
                        byHand = true,
                        modifier = Modifier.fillMaxWidth().testTag("borrowNote"),
                    )
                    Spacer(Modifier.height(12.dp))
                    LeatherButton(
                        enabled = !asking,
                        onClick = {
                            asking = true
                            container.launch {
                                val failed = container.server.loanAsk(book, note, look = false)
                                if (failed == null) {
                                    asking = false
                                    note = ""
                                }
                                if (failed != ServerSync.NETWORK) container.server.sync()
                                asking = false
                                if (failed != null) Toast.makeText(context, context.getString(loanProblemRes(failed), failed), Toast.LENGTH_LONG).show()
                            }
                        },
                        modifier = Modifier.align(Alignment.End).testTag("askToBorrow"),
                    ) { Text(stringResource(R.string.friend_ask_to_borrow)) }
                }
            }
            Wish(book, Modifier.align(Alignment.End))
        }
    }
}
