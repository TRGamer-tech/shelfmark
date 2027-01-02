package ch.schmidtbit.shelfmark.ui.friends

import android.graphics.Path
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.Loan
import ch.schmidtbit.shelfmark.data.share.picture
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.coverModel
import ch.schmidtbit.shelfmark.ui.paper.DeskPage
import ch.schmidtbit.shelfmark.ui.paper.FollowsList
import ch.schmidtbit.shelfmark.ui.paper.OnFurniture
import ch.schmidtbit.shelfmark.ui.paper.PAGE_SIDE
import ch.schmidtbit.shelfmark.ui.paper.Paper
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.Shade
import ch.schmidtbit.shelfmark.ui.paper.Shades
import ch.schmidtbit.shelfmark.ui.paper.TabColour
import ch.schmidtbit.shelfmark.ui.paper.TitleSlip
import ch.schmidtbit.shelfmark.ui.paper.Typed
import ch.schmidtbit.shelfmark.ui.paper.byNight
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.paper.shapedPaper
import ch.schmidtbit.shelfmark.ui.rememberToday

/** The book of the reader's own library that a loan is about, if it is there: the book lent, or the copy borrowed. */
fun bookOfLoan(loan: Loan, library: List<Book>): Book? =
    if (loan.lender) library.firstOrNull { it.id == loan.bookId } else library.firstOrNull { it.loanId == loan.id }

/**
 * Every loan the reader is part of, lending and borrowing alike, a slip for each, sorted by what there is
 * to do about it: first what waits for the reader's own tap.
 */
@Composable
fun LoansScreen(onBack: () -> Unit, onOpenBook: (Long) -> Unit) {
    val container = LocalContainer.current
    // Null until they are read: nobody should be told for a moment that there are none.
    val read by container.social.loans.collectAsStateWithLifecycle(initialValue = null)
    val loans = read.orEmpty()
    val today = rememberToday(container::calendarDay).toEpochDay()
    val library by container.library.books.collectAsStateWithLifecycle(initialValue = emptyList())

    val todo = loans.filter { it.waitsForMe }
    val past = loans.filter { it.over }
    val rest = loans.filter { !it.waitsForMe && !it.over }
    // "Lent" and "borrowed" are books that changed hands. Before that a loan is on its way.
    val lent = rest.filter { it.lender && it.state.out }
    val borrowed = rest.filter { !it.lender && it.state.out }
    val open = rest.filter { !it.state.out }

    DeskPage(stringResource(R.string.loans_title), back = onBack, titled = true) { covered ->
        val list = rememberLazyListState()
        FollowsList(list)
        LazyColumn(
            Modifier.fillMaxSize().testTag("loans"), list,
            contentPadding = PaddingValues(top = covered.calculateTopPadding() + 7.dp, bottom = covered.calculateBottomPadding() + 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Always there, so that what turns up in it a moment later is in sight: whoever waits
            // for an answer here should know when it cannot reach them as a notification.
            item(key = "title") {
                Column(Modifier.widthIn(max = CARDS_WIDEST)) {
                    TitleSlip(stringResource(R.string.loans_title)) {
                        val inside = hereAndAway(dueSlip(loans, today))
                        if (inside.isNotEmpty()) Text(inside, Modifier.padding(start = 30.dp), color = inks().soft, style = Typed(12.5f, 16f))
                        if (read?.isEmpty() == true) Text(stringResource(R.string.loans_empty), Modifier.padding(top = 4.dp), color = inks().ink, style = Print(17f, 23f))
                    }
                    NotificationsCard()
                }
            }
            listOf(
                R.string.loans_section_todo to todo,
                R.string.loans_section_open to open,
                R.string.loans_section_lent to lent,
                R.string.loans_section_borrowed to borrowed,
                R.string.loans_section_past to past,
            ).forEach { (title, section) ->
                if (section.isNotEmpty()) item(key = "title$title") { Divider(stringResource(title), Modifier.widthIn(max = CARDS_WIDEST)) }
                items(section, key = { it.id }) { loan ->
                    val book = bookOfLoan(loan, library)
                    // A book of one's own has the cover it has on the shelf, whatever whoever asks for it says.
                    LoanCard(loan, onOpenBook = book?.let { { onOpenBook(it.id) } }, Modifier.widthIn(max = CARDS_WIDEST), cover = book?.takeIf { loan.lender }?.coverModel() ?: loan.picture)
                }
            }
        }
    }
}

/** The tab of a divider and the strip below it, in dp. The next slip lies before it and covers so much of it. */
private const val TAB_HIGH = 29f
private const val STRIP_HIGH = 17f
private const val COVERED = 15f
private const val TAB_FROM = 14f
private val DividerShade = Shades(Color(20, 8, 2), Shade(1f, -1f, 1.5f, 0.3f), Shade(1.5f, 3f, 3f, 0.3f))

/** A divider between the slips, as between the cards of a catalogue: what comes behind it is said on its tab. */
@Composable
private fun Divider(title: String, modifier: Modifier = Modifier) = OnFurniture(1f) { DividerCard(title, modifier) }

@Composable
private fun DividerCard(title: String, modifier: Modifier) {
    val density = LocalDensity.current
    val words = title.uppercase()
    val style = Print(12f, 14.4f, weight = 600, spacing = 2f)
    val written = rememberTextMeasurer().measure(words, style, maxLines = 1).size
    val tabWide = with(density) { written.width + 36.dp.toPx() }
    val tabHigh = with(density) { maxOf(TAB_HIGH.dp.toPx(), written.height + 10.dp.toPx()) }
    val high = with(density) { tabHigh.toDp() } + STRIP_HIGH.dp
    Box(
        modifier
            .padding(start = PAGE_SIDE, end = PAGE_SIDE, top = 14.dp)
            .fillMaxWidth()
            .height(high - COVERED.dp)
            .wrapContentHeight(Alignment.Top, unbounded = true)
            .height(high)
            .shapedPaper(
                Paper.CARD, DividerShade,
                sheen = { h -> Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.3f), Color.White.copy(alpha = 0f)), endY = h * 0.3f) },
                colour = TabColour.OCHRE.of(byNight()),
            ) { w, h ->
                val dp = density.density
                val from = TAB_FROM * dp
                val to = minOf(from + tabWide, w - from)
                Path().apply {
                    val round = 9f * dp
                    val small = 3f * dp
                    moveTo(0f, h)
                    lineTo(0f, tabHigh + small)
                    quadTo(0f, tabHigh, small, tabHigh)
                    lineTo(from, tabHigh)
                    lineTo(from, round)
                    quadTo(from, 0f, from + round, 0f)
                    lineTo(to - round, 0f)
                    quadTo(to, 0f, to, round)
                    lineTo(to, tabHigh)
                    lineTo(w - small, tabHigh)
                    quadTo(w, tabHigh, w, tabHigh + small)
                    lineTo(w, h)
                    close()
                }
            },
    ) {
        Box(Modifier.padding(horizontal = TAB_FROM.dp).height(with(density) { tabHigh.toDp() }).padding(start = 18.dp, top = 2.dp), contentAlignment = Alignment.CenterStart) {
            // Capitals are how it is printed, not what it says.
            Text(words, Modifier.clearAndSetSemantics { heading(); text = AnnotatedString(title) }, color = OnDivider, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private val OnDivider = Color(0xFF3A2C20)
