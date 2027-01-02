package ch.schmidtbit.shelfmark.ui.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.BookFormat
import ch.schmidtbit.shelfmark.data.model.BookShelf
import ch.schmidtbit.shelfmark.data.model.Loan
import ch.schmidtbit.shelfmark.data.model.Ownership
import ch.schmidtbit.shelfmark.data.model.Purchase
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.model.Shelf
import ch.schmidtbit.shelfmark.data.model.canTurn
import ch.schmidtbit.shelfmark.data.model.isAudio
import ch.schmidtbit.shelfmark.data.model.ownedByHand
import ch.schmidtbit.shelfmark.data.model.progress
import ch.schmidtbit.shelfmark.data.model.standsFaceOut
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.components.DayPickerDialog
import ch.schmidtbit.shelfmark.ui.components.bookColor
import ch.schmidtbit.shelfmark.ui.components.spineLook
import ch.schmidtbit.shelfmark.ui.components.spineStyleOf
import ch.schmidtbit.shelfmark.ui.formatRating
import ch.schmidtbit.shelfmark.ui.friends.LoanButtons
import ch.schmidtbit.shelfmark.ui.friends.LoanReport
import ch.schmidtbit.shelfmark.ui.friends.LoanStatus
import ch.schmidtbit.shelfmark.ui.kept
import ch.schmidtbit.shelfmark.ui.labelRes
import ch.schmidtbit.shelfmark.ui.lists.NameDialog
import ch.schmidtbit.shelfmark.ui.paper.BarSize
import ch.schmidtbit.shelfmark.ui.paper.Chillies
import ch.schmidtbit.shelfmark.ui.paper.Choice
import ch.schmidtbit.shelfmark.ui.paper.ExLibris
import ch.schmidtbit.shelfmark.ui.paper.HandField
import ch.schmidtbit.shelfmark.ui.paper.Label
import ch.schmidtbit.shelfmark.ui.paper.PageBar
import ch.schmidtbit.shelfmark.ui.paper.Print
import ch.schmidtbit.shelfmark.ui.paper.RuledField
import ch.schmidtbit.shelfmark.ui.paper.SmallHeading
import ch.schmidtbit.shelfmark.ui.paper.Stamp
import ch.schmidtbit.shelfmark.ui.paper.Stars
import ch.schmidtbit.shelfmark.ui.paper.TickLine
import ch.schmidtbit.shelfmark.ui.paper.TickWord
import ch.schmidtbit.shelfmark.ui.paper.Typed
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.appLanguage
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.paper.nameOnStamp
import ch.schmidtbit.shelfmark.ui.paper.onlySaidAs
import ch.schmidtbit.shelfmark.ui.paper.saidAs
import ch.schmidtbit.shelfmark.ui.paper.stampDay
import ch.schmidtbit.shelfmark.util.Dates
import ch.schmidtbit.shelfmark.util.finite
import kotlin.math.ceil
import kotlinx.coroutines.delay

// The first page of a book, from the list it is on to its blurb, in the order of the approved picture. What the
// picture has no room for follows below what it shows.

/** What the first page of a book is about. */
internal class OverviewOf(
    val book: Book,
    val shelves: List<Shelf>,
    val links: List<BookShelf>,
    val purchases: List<Purchase>,
    val loans: List<Loan>,
    val faceOutReading: Boolean,
    /** The name of the reader's profile, or nothing. */
    val reader: String,
)

/** Which question of the first page is open, and what was paid for the book while that is written down. */
@Stable
internal class OverviewDialogState {
    var pickStart by mutableStateOf(false)
    var pickEnd by mutableStateOf(false)
    var lendTo by mutableStateOf(false)
    var newList by mutableStateOf(false)
    var purchase by mutableStateOf<Purchase?>(null)
}

/** A question that is open is open again after the phone was turned. What was typed into it, it keeps itself. */
@Composable
internal fun rememberOverviewDialogs(): OverviewDialogState {
    val purchases = kept(Purchase.serializer())
    return rememberSaveable(
        saver = listSaver(
            save = { listOf(it.pickStart, it.pickEnd, it.lendTo, it.newList, with(purchases) { save(it.purchase) }.orEmpty()) },
            restore = { was ->
                OverviewDialogState().apply {
                    pickStart = was[0] as Boolean
                    pickEnd = was[1] as Boolean
                    lendTo = was[2] as Boolean
                    newList = was[3] as Boolean
                    purchase = purchases.restore(was[4] as String)
                }
            },
        ),
    ) { OverviewDialogState() }
}

@Composable
internal fun OverviewDialogs(book: Book, open: OverviewDialogState, onChange: ((Book) -> Book) -> Unit) {
    val container = LocalContainer.current
    open.purchase?.let { purchase -> PurchaseDialog(purchase, onClose = { open.purchase = null }) }
    if (open.pickStart) DayPickerDialog(book.startedOn, { open.pickStart = false }) { day -> open.pickStart = false; onChange { it.copy(startedOn = day) } }
    if (open.pickEnd) DayPickerDialog(book.finishedOn, { open.pickEnd = false }) { day -> open.pickEnd = false; onChange { it.copy(finishedOn = day) } }
    if (open.lendTo) {
        NameDialog(stringResource(R.string.book_mark_lent), "", { open.lendTo = false }) { name ->
            open.lendTo = false
            onChange { it.copy(lentTo = name, lentSince = Dates.today(), loanId = "") }
        }
    }
    if (open.newList) {
        NameDialog(stringResource(R.string.lists_new), "", { open.newList = false }) { name ->
            open.newList = false
            container.launch {
                val id = container.library.createShelf(name)
                container.library.setOnShelf(book.id, id, true)
            }
        }
    }
}

/** The slices of the first page. The distances between them are those of the picture. */
internal fun LazyListScope.overview(of: OverviewOf, dialogs: OverviewDialogState, onChange: ((Book) -> Book) -> Unit, onMove: (ReadingStatus) -> Unit, onLog: () -> Unit) {
    val book = of.book
    item(key = "status") {
        PageSection(stringResource(R.string.book_section_list), above = 21.dp) {
            PageWords {
                listOf(ReadingStatus.WISHLIST, ReadingStatus.NONE, ReadingStatus.READING, ReadingStatus.READ, ReadingStatus.ABANDONED).forEach { status ->
                    PageWord(stringResource(status.labelRes()), book.status == status, "status_${status.name}") { onMove(status) }
                }
            }
            if (book.readCount > 1) Small(pluralStringResource(R.plurals.times_read, book.readCount, book.readCount))
        }
    }
    if (book.status == ReadingStatus.READING) item(key = "progress") {
        PageSection(stringResource(R.string.book_section_progress)) {
            // How far the reader is, and a tap on it writes down how much further they got.
            BookProgress(book, Modifier.testTag("logSession").clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = stringResource(R.string.session_log), onClick = onLog))
        }
    }
    item(key = "rating") {
        PageSection(stringResource(R.string.book_section_rating), above = if (book.status == ReadingStatus.READING) 17.dp else 22.dp) {
            // On a narrow phone the chillies go below the stars.
            FlowRow(Modifier.fillMaxWidth().padding(top = 5.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(9.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                AlongAFinger(book.rating, steps = 2, piece = 27.dp, onGiven = { stars -> onChange { it.copy(rating = stars) } }) { stars, modifier, give -> Stars(stars, modifier, onChange = give) }
                AlongAFinger(book.spice.toFloat(), steps = 1, piece = 19.dp, onGiven = { level -> onChange { it.copy(spice = level.toInt()) } }) { level, modifier, give -> Chillies(level.toInt(), modifier, onChange = { give(it.toFloat()) }) }
            }
        }
    }
    item(key = "review") {
        PageSection(stringResource(R.string.book_section_review), above = 24.dp) {
            val container = LocalContainer.current
            AutoSaved(book.id, book.review, onSave = { text -> container.library.modify(book.id) { it.copy(review = text) } }) { text, onType ->
                HandField(text, onType, stringResource(R.string.book_review_hint), Modifier.padding(top = 5.dp).testTag("review"), minLines = 3)
            }
        }
    }
    item(key = "dates") { PageSlice(above = 16.dp) { Days(book, of.reader, dialogs) } }
    item(key = "covers") { PageSection(stringResource(R.string.book_cover_shown), above = 24.dp) { CoverTicks(book, of.shelves, of.links, of.faceOutReading) } }
    item(key = "ownership") { PageSection(stringResource(R.string.book_section_ownership)) { Owned(book, of.loans, onChange, onLend = { dialogs.lendTo = true }) } }
    item(key = "purchases") { PageSection(stringResource(R.string.purchase_title)) { Purchases(book.id, of.purchases) { dialogs.purchase = it } } }
    item(key = "lists") {
        PageSection(stringResource(R.string.book_section_lists)) {
            val container = LocalContainer.current
            PageWords(several = true) {
                of.shelves.forEach { shelf ->
                    val member = of.links.any { it.shelfId == shelf.id }
                    PageWord(shelf.name, member, "onList_${shelf.id}", several = true) { container.launch { container.library.setOnShelf(book.id, shelf.id, !member) } }
                }
            }
            RedWord(stringResource(R.string.lists_new), "bookNewList", plus = true) { dialogs.newList = true }
        }
    }
    item(key = "details") { Details(book) }
    if (book.description.isNotBlank()) item(key = "blurb") { Blurb(book.description) }
}

// ---- parts of the page ----

/** Words to choose from, set as in the picture of the page: 17.5 large on lines of 31, and 17 behind every one of them. */
@Composable
internal fun PageWords(several: Boolean = false, content: @Composable FlowRowScope.() -> Unit) = FlowRow(if (several) Modifier else Modifier.selectableGroup(), content = content)

@Composable
internal fun PageWord(text: String, chosen: Boolean, tag: String, several: Boolean = false, onClick: () -> Unit) = Choice(
    chosen, onClick, label = { Text(text, style = Print(17.5f, 31f), maxLines = 1, overflow = TextOverflow.Ellipsis) }, modifier = Modifier.padding(end = 17.dp).testTag(tag), several = several,
)

/** A word in red with a line under it, at the left edge of the text. It is as high as a finger needs, and what stands around it comes a little closer for that. */
@Composable
internal fun RedWord(text: String, tag: String, plus: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Word(onClick, Modifier.offset(x = (-8).dp).tight(9.dp).testTag(tag), enabled) {
        if (plus) Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.padding(end = 0.dp).width(17.dp))
        Text(text)
    }
}

/** Takes [by] less room above and below than it is high. */
internal fun Modifier.tight(by: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val less = by.roundToPx()
    layout(placeable.width, (placeable.height - 2 * less).coerceAtLeast(0)) { placeable.place(0, -less) }
}

/** Small print under something. */
@Composable
internal fun Small(text: String, modifier: Modifier = Modifier) = Text(text, modifier, color = inks().soft, style = Print(13.5f, 17f))

/** How far a book is read, as the cut edge of its pages in its own cover. Without a number of pages only the page is said. */
@Composable
internal fun BookProgress(book: Book, modifier: Modifier = Modifier) {
    val read = book.progress
    val unit = stringResource(if (book.isAudio) R.string.unit_minutes else R.string.unit_pages)
    if (read == null) {
        Text("${book.currentPage} $unit", modifier.padding(top = 6.dp), color = inks().ink, style = Print(17f, 22f))
        return
    }
    PageBar(
        read, modifier.fillMaxWidth().padding(top = 9.dp), cover = remember(book.title) { spineLook(bookColor(book.title), spineStyleOf(book.title)).colour }, size = BarSize.LARGE,
        label = if (book.isAudio) stringResource(R.string.goal_done_of, book.currentPage, book.pageCount, unit) else stringResource(R.string.continue_page, book.currentPage, book.pageCount),
        // In whole numbers: 53 of 100 pages as a fraction are a little less than 0.53.
        end = "${(book.currentPage * 100L / book.pageCount).coerceAtMost(100)} %",
    )
}

/** Between two stars, and between two chillies (see the kit). */
private val FOIL_BETWEEN = 3.dp

/**
 * Stars or chillies that also follow a finger drawn along them, [steps] to each of the five, which are [piece] wide. While the finger is there they show
 * what it would give, and only when it lets go that is kept. Taps, keys and screen readers get on with the pieces themselves.
 */
@Composable
private fun AlongAFinger(given: Float, steps: Int, piece: Dp, onGiven: (Float) -> Unit, content: @Composable (Float, Modifier, (Float) -> Unit) -> Unit) {
    var drawn by remember { mutableStateOf<Float?>(null) }
    val keep by rememberUpdatedState(onGiven)
    val draw = Modifier.pointerInput(steps, piece) {
        val pitch = (piece + FOIL_BETWEEN).toPx()
        fun at(x: Float) = (ceil(x / pitch * steps) / steps).coerceIn(0f, 5f)
        detectHorizontalDragGestures(
            onDragStart = { drawn = at(it.x) },
            onDragEnd = { drawn?.let { keep(it) }; drawn = null },
            onDragCancel = { drawn = null },
        ) { change, _ ->
            change.consume()
            drawn = at(change.position.x)
        }
    }
    content(drawn ?: given, draw, onGiven)
}

/**
 * When a book was begun and finished, as stamps to tap, and beside them whose book it is. While it is being read there is no end to speak of: a day that is
 * written down all the same is that of the time before.
 */
@Composable
private fun Days(book: Book, reader: String, dialogs: OverviewDialogState) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Day(stringResource(R.string.book_started), book.startedOn, "startedOn") { dialogs.pickStart = true }
            if (book.status != ReadingStatus.READING) Day(stringResource(R.string.book_finished), book.finishedOn, "finishedOn") { dialogs.pickEnd = true }
        }
        // It is a stamp in the book, not on a line of the form: it goes over the edge of the line above. With large letters all of it grows a little.
        if (reader.isNotBlank()) {
            val here = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(here.density * here.fontScale.coerceIn(1f, 1.3f), fontScale = 1f)) {
                ExLibris(nameOnStamp(reader), Modifier.offset(x = (-4).dp).tightTop(8.dp).testTag("exLibris"))
            }
        }
    }
}

/** Moves what is here so much up over what stands above it. */
private fun Modifier.tightTop(by: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val up = by.roundToPx()
    layout(placeable.width, placeable.height - up) { placeable.place(0, -up) }
}

@Composable
private fun Day(label: String, day: Long?, tag: String, onClick: () -> Unit) {
    Column(Modifier.testTag(tag).clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = stringResource(R.string.action_edit), onClick = onClick)) {
        SmallHeading(label)
        if (day != null) Stamp(stampDay(day, appLanguage()), Modifier.onlySaidAs(Dates.format(day)).padding(top = 9.dp), size = 16f)
        else Text(stringResource(R.string.date_not_set), Modifier.padding(top = 7.dp), color = inks().faint, style = Typed(14f, 19f))
    }
}

/**
 * Where the book shows its cover in the spine view: a box to tick for each shelf it stands on, because each of them has a say of its own.
 * A book that shows its cover on the shelf "Reading" because the setting says so cannot be turned
 * there; the words say why.
 */
@Composable
private fun ColumnScope.CoverTicks(book: Book, shelves: List<Shelf>, links: List<BookShelf>, faceOutReading: Boolean) {
    val container = LocalContainer.current
    fun turn(shelfId: Long?, out: Boolean) { container.launch { container.library.turn(book.id, shelfId, out, faceOutReading) } }
    val turnable = book.canTurn(faceOutReading)
    // The last word may reach a little into the margin, as in the picture, before it goes to the next line.
    FlowRow(Modifier.further(8.dp), horizontalArrangement = Arrangement.spacedBy(13.dp)) {
        TickWord(stringResource(book.status.labelRes()), book.standsFaceOut(faceOutReading), { turn(null, it) }, Modifier.testTag("faceOut"), enabled = turnable)
        shelves.forEach { shelf ->
            val link = links.firstOrNull { it.shelfId == shelf.id } ?: return@forEach
            TickWord(shelf.name, book.standsFaceOut(link, faceOutReading), { turn(shelf.id, it) }, Modifier.testTag("faceOutOn_${shelf.id}"))
        }
    }
    Small(stringResource(if (turnable) R.string.book_face_out_hint else R.string.settings_face_out_reading_hint), Modifier.padding(top = 5.dp))
}

/** What is here may be [by] wider than the text around it, at its right. */
private fun Modifier.further(by: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = constraints.maxWidth + by.roundToPx()))
    layout(placeable.width.coerceIn(constraints.minWidth, constraints.maxWidth), placeable.height) { placeable.place(0, 0) }
}

/** Whose book it is, and whom it is with. */
@Composable
private fun ColumnScope.Owned(book: Book, loans: List<Loan>, onChange: ((Book) -> Book) -> Unit, onLend: () -> Unit) {
    val container = LocalContainer.current
    // The loan between friends this book is out on, when this device knows of it:
    // for my own book the one it was lent through, for a borrowed copy the one it came with.
    // A book whose loan is not known (the other account is gone, or the loan was put
    // away) is a book lent or borrowed by hand, and is looked after by hand below.
    val loan = loans.firstOrNull { book.loanId.isNotBlank() && it.id == book.loanId }
    PageWords {
        Ownership.entries.forEach { ownership -> PageWord(stringResource(ownership.labelRes()), book.ownership == ownership, "own_${ownership.name}") { onChange { it.ownedByHand(ownership, loans) } } }
    }
    if (loan != null) LoanOfBook(loan)
    // Who else asks for it, and whom it is promised to.
    loans.filter { it.lender && it.bookId == book.id && !it.over && it.id != loan?.id }.forEach { LoanOfBook(it) }
    when (book.ownership) {
        Ownership.BORROWED -> if (loan == null || loan.lender) {
            AutoSaved(book.id, book.borrowedFrom, onSave = { text -> container.library.modify(book.id) { it.copy(borrowedFrom = text) } }) { text, onType ->
                RuledField(text, onType, Modifier.padding(top = 10.dp).fillMaxWidth().testTag("borrowedFrom"), label = stringResource(R.string.book_borrowed_from), singleLine = true)
            }
        }
        Ownership.OWNED -> if (loan == null || !loan.lender) {
            if (book.lentTo.isNotBlank()) {
                Text(stringResource(R.string.book_lent_to, book.lentTo, Dates.format(book.lentSince)), Modifier.padding(top = 6.dp), color = inks().ink, style = Print(17f, 22f))
                RedWord(stringResource(R.string.book_returned), "gotItBack") { onChange { it.copy(lentTo = "", lentSince = null, loanId = "") } }
            } else {
                TickLine(stringResource(R.string.book_lendable), null, book.lendable, "lendable") { allowed -> onChange { it.copy(lendable = allowed) } }
                RedWord(stringResource(R.string.book_mark_lent), "markLent", onClick = onLend)
            }
        }
        Ownership.NOT_OWNED -> Unit
    }
}

/** A loan on the page of the book it is about: how it stands, and the steps open to the reader. */
@Composable
private fun LoanOfBook(loan: Loan) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp).testTag("bookLoan")) {
        LoanStatus(loan)
        LoanButtons(loan, Modifier.padding(top = 2.dp)) { LoanReport(loan) }
    }
}

/** Up to this size of letters what a detail is stands beside it. */
private const val DETAILS_BESIDE = 1.3f

/** What a library writes down about a book: what it is in small capitals, what this one has typed beside it. */
@Composable
private fun Details(book: Book) {
    val position = if (book.seriesPosition.finite() > 0f) " #" + formatRating(book.seriesPosition) else ""
    val rows = listOf(
        stringResource(R.string.field_series) to if (book.series.isBlank()) "" else book.series + position,
        stringResource(R.string.field_format) to stringResource(book.format.labelRes()).takeIf { book.format != BookFormat.UNKNOWN }.orEmpty(),
        stringResource(if (book.isAudio) R.string.field_minutes else R.string.field_pages) to if (book.pageCount > 0) book.pageCount.toString() else "",
        stringResource(R.string.field_publisher) to book.publisher,
        stringResource(R.string.field_year) to book.publishedYear,
        stringResource(R.string.field_isbn) to book.isbn,
        stringResource(R.string.field_language) to book.language,
        stringResource(R.string.field_genres) to book.genres,
        stringResource(R.string.field_tags) to book.tags,
    ).filter { it.second.isNotBlank() }
    if (rows.isEmpty()) return
    PageSection(stringResource(R.string.book_section_details)) {
        // With large letters there is no room for two columns: what it is stands above it.
        val beside = LocalDensity.current.fontScale <= DETAILS_BESIDE
        Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            rows.forEach { (label, value) ->
                val name: @Composable (Modifier) -> Unit = { Text(label.uppercase(), Modifier.saidAs(label).then(it), color = inks().faint, style = Label()) }
                val said: @Composable (Modifier) -> Unit = { Text(value, it, color = inks().ink, style = Typed(13f, 17f)) }
                if (beside) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    name(Modifier.width(86.dp).alignByBaseline())
                    said(Modifier.weight(1f).alignByBaseline())
                } else Column(Modifier.fillMaxWidth()) {
                    name(Modifier)
                    said(Modifier)
                }
            }
        }
    }
}

/** So many lines of a blurb are there at first. */
private const val BLURB_LINES = 6

@Composable
private fun Blurb(text: String) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    /** Whether the first lines are not all of it. That depends on the window and the size of the letters, so it is measured. */
    var cut by remember(text) { mutableStateOf(false) }
    PageSection(stringResource(R.string.book_section_blurb)) {
        Text(
            text, Modifier.padding(top = 4.dp).testTag("blurb").clickable(interactionSource = null, indication = null) { expanded = !expanded },
            color = inks().ink, style = Print(16.5f, 22f), maxLines = if (expanded) Int.MAX_VALUE else BLURB_LINES, overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!expanded) cut = it.hasVisualOverflow },
        )
        if (!expanded && cut) RedWord(stringResource(R.string.action_show_more), "blurbMore") { expanded = true }
    }
}

/**
 * What a field that saves itself needs: it does so shortly after the reader stops typing and once more
 * when the page is left, so nothing typed into a review gets lost. What the phone has no room for stays in the
 * field, and is tried again with the next letter and when the page is left.
 *
 * The [field] shows what is stored until the reader types, also when that changes while the page
 * is open (a sync brought a review written on another device). Only what the reader typed
 * is ever saved: a field that was merely looked at writes nothing back.
 */
@Composable
private fun AutoSaved(key: Long, value: String, onSave: suspend (String) -> Unit, field: @Composable (text: String, onType: (String) -> Unit) -> Unit) {
    val container = LocalContainer.current
    // What the reader typed and the store does not hold yet. Null while the field just shows what is stored.
    var typed by remember(key) { mutableStateOf<String?>(null) }
    val pending by rememberUpdatedState(typed)
    val stored by rememberUpdatedState(value)
    LaunchedEffect(typed, value) {
        val mine = typed ?: return@LaunchedEffect
        // The store has caught up with the reader: from here on the field follows it again.
        if (mine == value) {
            typed = null
            return@LaunchedEffect
        }
        delay(700)
        // It is the app that saves and not the page, which would be closed with the whole app by a save that fails. The app says so, and goes on.
        container.launch { onSave(mine) }
    }
    DisposableEffect(key) {
        onDispose {
            val mine = pending
            if (mine != null && mine != stored) container.launch { onSave(mine) }
        }
    }
    field(typed ?: value) { typed = it }
}
