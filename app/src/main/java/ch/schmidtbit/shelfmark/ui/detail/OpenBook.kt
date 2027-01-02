package ch.schmidtbit.shelfmark.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.ui.paper.Corners
import ch.schmidtbit.shelfmark.ui.paper.Label
import ch.schmidtbit.shelfmark.ui.paper.OnFurniture
import ch.schmidtbit.shelfmark.ui.paper.Paper
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.Shade
import ch.schmidtbit.shelfmark.ui.paper.Shades
import ch.schmidtbit.shelfmark.ui.paper.SmallHeading
import ch.schmidtbit.shelfmark.ui.paper.Typed
import ch.schmidtbit.shelfmark.ui.paper.byNight
import ch.schmidtbit.shelfmark.ui.paper.fitted
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.paper.paper
import ch.schmidtbit.shelfmark.ui.paper.piece

// The page of a book is a book: it lies open on the desk, its right-hand page fills the screen, and four paper tabs
// stand up behind it (tools/render/reference/PAGES.md, "Book"). What is on the page is a lazy list. The paper
// lies behind it and is only moved: it looks the same all the way down, and it goes on as long as the page does.

// Measures in dp, from the lower edge of the status bar on a screen 360 wide.

/** The piece with the upper edge of the book hangs here, and the page itself begins so much lower. */
private const val BOOK_FROM = 34f
private const val TOP_HIGH = 80f
private const val PAGE_FROM = 44f

/** Text begins here, and so far from the edges of the screen it runs. */
private const val TEXT_FROM = 58f
internal val TEXT_LEFT = 58.dp
internal val TEXT_RIGHT = 28.dp

/** On a wide screen the lines of a page get no longer than this. */
private val TEXT_WIDEST = 560.dp

/** The tabs stand from here to there, with so much between two of them. The open one is higher and lies in front of the page. */
private val TABS_LEFT = 60.dp
private val TABS_RIGHT = 19.dp
private val TABS_BETWEEN = 3.dp
private const val TAB_HIGH = 30f
private const val OPEN_TAB_HIGH = 36f

/** What the page leaves free below its last line. */
private val FOOT = 90.dp

/** The tabs of a book's page by a name of their own: "Lesen" is also part of "Am Lesen". */
internal val BookTabTags = listOf("bookTabOverview", "bookTabReading", "bookTabQuotes", "bookTabNotes")

/** The paper of a tab: white, sage, ochre and rose. */
private enum class BookTab(val day: Color, val night: Color) {
    OVERVIEW(Color(0xFFF2E0B6), Color(0xFFDCC28F)),
    READING(Color(0xFFC1C592), Color(0xFFA2A574)),
    QUOTES(Color(0xFFE5BE7A), Color(0xFFC19755)),
    NOTES(Color(0xFFDEAA87), Color(0xFFB27E61)),
}

private val TabShade = Shades(Color(40, 20, 5), Shade(0f, -1f, 0.75f, 0.30f), Shade(1.5f, 0f, 1f, 0.22f))

/** The margins of the page. In a wide window the text stands in the middle of it. */
@Composable
internal fun pageMargins(): Pair<Dp, Dp> {
    val spare = (LocalConfiguration.current.screenWidthDp.dp - TEXT_LEFT - TEXT_RIGHT - TEXT_WIDEST).coerceAtLeast(0.dp) / 2
    return TEXT_LEFT + spare to TEXT_RIGHT + spare
}

/**
 * The open book behind the list of [state], whose first item is a [BookTop]. Its upper edge goes away upwards with that. From there on the page fills
 * the screen: however short it is, the book goes on to the lower edge and further. [under] is how much the status bar covers.
 */
@Composable
internal fun OpenBook(state: LazyListState, under: Dp, modifier: Modifier = Modifier) {
    Layout(
        content = {
            Spacer(Modifier.piece("open_body"))
            Spacer(Modifier.piece("open_top"))
        },
        modifier = modifier.fillMaxSize().clipToBounds(),
    ) { (body, top), constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val page = body.measure(Constraints.fixed(w, h))
        val edge = top.measure(Constraints.fixed(w, TOP_HIGH.dp.roundToPx()))
        val from = (under + BOOK_FROM.dp).roundToPx()
        // Read while the layers are moved: scrolling lays nothing out anew and draws nothing again.
        fun at(): Float = if (state.firstVisibleItemIndex == 0) (from - state.firstVisibleItemScrollOffset).toFloat() else -edge.height.toFloat()
        layout(w, h) {
            page.placeWithLayer(0, 0) { translationY = (at() + edge.height).coerceAtLeast(0f) }
            edge.placeWithLayer(0, 0) { translationY = at().coerceAtLeast(-edge.height.toFloat()) }
        }
    }
}

/** A part of the page with [content] on it, [above] below the one before it. */
@Composable
internal fun PageSlice(modifier: Modifier = Modifier, above: Dp = 0.dp, content: @Composable ColumnScope.() -> Unit) {
    val (left, right) = pageMargins()
    Column(modifier.fillMaxWidth().padding(start = left, end = right, top = above), content = content)
}

/** A part of the page with a small heading over it, [above] below the part before it. */
@Composable
internal fun PageSection(title: String, modifier: Modifier = Modifier, above: Dp = 22.dp, content: @Composable ColumnScope.() -> Unit) = PageSlice(modifier, above) {
    SmallHeading(title)
    content()
}

/**
 * What stands at the upper end of the book: the [tabs], and what is first on the page. [under] is how much the status bar covers. A tab says its name and
 * how many things are behind it, if there are any.
 */
@Composable
internal fun BookTop(under: Dp, tabs: List<Pair<String, Int>>, open: Int, onOpen: (Int) -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val (left, right) = pageMargins()
    // In a wide window the tabs stand over the text, which is in the middle of it.
    val spare = left - TEXT_LEFT
    Box(Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(start = TABS_LEFT + spare, end = TABS_RIGHT + spare, top = under + (PAGE_FROM + 1f - OPEN_TAB_HIGH).dp).fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(TABS_BETWEEN), verticalAlignment = Alignment.Top,
        ) {
            tabs.forEachIndexed { i, (name, count) -> PageTab(BookTab.entries[i], name, count, i == open, { onOpen(i) }, Modifier.weight(1f).testTag(BookTabTags[i])) }
        }
        Column(Modifier.fillMaxWidth().padding(start = left, end = right, top = under + TEXT_FROM.dp), content = content)
    }
}

/** One of the paper tabs. The [open] one is higher and lies in front of the page, the others stand behind it, in its shade. */
@Composable
private fun PageTab(tab: BookTab, name: String, count: Int, open: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val foot = PAGE_FROM + 1f - OPEN_TAB_HIGH
    Box(
        modifier
            .selectable(open, interactionSource = null, indication = null, role = Role.Tab, onClick = onClick)
            .padding(top = if (open) 0.dp else (PAGE_FROM - TAB_HIGH - foot).dp)
            .height(if (open) OPEN_TAB_HIGH.dp else TAB_HIGH.dp)
            .paper(Paper.CARD, Corners(5f, 0f), if (byNight()) tab.night else tab.day, TabShade, light = false)
            .drawWithContent {
                drawContent()
                if (!open) {
                    val shade = 7.dp.toPx()
                    val dark = Color(50, 28, 8)
                    drawRect(Brush.verticalGradient(listOf(dark.copy(alpha = 0f), dark.copy(alpha = 0.30f)), startY = size.height - shade, endY = size.height), Offset(0f, size.height - shade), Size(size.width, shade))
                }
            }
            .padding(horizontal = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        // A tab is as large as it is: large letters count up to a certain point, and long words get smaller.
        OnFurniture(1f) {
            // By night the paper is darker, and what is printed on it has to be as well.
            val night = byNight()
            val ink = if (night) TabInkByNight else TabInk
            Row(Modifier.fitted(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(name, Modifier.alignByBaseline(), color = ink, style = Label(12f, 14f, bold = true, spacing = 0f), maxLines = 1, softWrap = false)
                if (count > 0) Text(count.toString(), Modifier.alignByBaseline(), color = if (night) ink else ink.copy(alpha = 0.87f), style = Typed(11f, 14f, spacing = -0.3f), maxLines = 1, softWrap = false)
            }
        }
    }
}

private val TabInk = Color(0xFF2F261F)
private val TabInkByNight = Color(0xFF19120E)

/** At the head of the pages behind the first one stands which book this is, as in every book. */
@Composable
internal fun RunningTitle(title: String, authors: String) {
    val book = listOf(title, authors).filter { it.isNotBlank() }.joinToString(" · ")
    Row(Modifier.fillMaxWidth().padding(top = 3.dp).clearAndSetSemantics { text = AnnotatedString(book); heading() }, horizontalArrangement = Arrangement.Center) {
        Text(book.uppercase(), Modifier.fitted(), color = inks().soft, style = Print(10.5f, 13f, spacing = 1.7f), textAlign = TextAlign.Center, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
}

/** The end of the page: its lower margin, and at least so much that nothing is left under what [covers] the lower edge of the screen. */
@Composable
internal fun PageFoot(covers: Dp) = Spacer(Modifier.height(maxOf(FOOT, covers + 24.dp)))
