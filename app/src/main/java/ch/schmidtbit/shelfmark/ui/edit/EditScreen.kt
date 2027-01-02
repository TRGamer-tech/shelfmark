package ch.schmidtbit.shelfmark.ui.edit

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.PhotoLibrary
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import ch.schmidtbit.shelfmark.AppContainer
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.BookFormat
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.model.isAudio
import ch.schmidtbit.shelfmark.data.model.withDefaultsFor
import ch.schmidtbit.shelfmark.data.model.withFormOf
import ch.schmidtbit.shelfmark.ui.LocalContainer
import ch.schmidtbit.shelfmark.ui.add.CartBar
import ch.schmidtbit.shelfmark.ui.add.CartIcon
import ch.schmidtbit.shelfmark.ui.camera.COVER_SIZE
import ch.schmidtbit.shelfmark.ui.camera.PhotoCapture
import ch.schmidtbit.shelfmark.ui.components.BookCover
import ch.schmidtbit.shelfmark.ui.components.DiscardDialog
import ch.schmidtbit.shelfmark.ui.containerViewModel
import ch.schmidtbit.shelfmark.ui.coverModel
import ch.schmidtbit.shelfmark.ui.kept
import ch.schmidtbit.shelfmark.ui.labelRes
import ch.schmidtbit.shelfmark.ui.launchOrSay
import ch.schmidtbit.shelfmark.ui.paper.Choice
import ch.schmidtbit.shelfmark.ui.paper.Choices
import ch.schmidtbit.shelfmark.ui.paper.DeskPage
import ch.schmidtbit.shelfmark.ui.paper.Label
import ch.schmidtbit.shelfmark.ui.paper.LeatherButton
import ch.schmidtbit.shelfmark.ui.paper.RuledField
import ch.schmidtbit.shelfmark.ui.paper.SlipColumn
import ch.schmidtbit.shelfmark.ui.paper.SlipSection
import ch.schmidtbit.shelfmark.ui.paper.TitleSlip
import ch.schmidtbit.shelfmark.ui.paper.Word
import ch.schmidtbit.shelfmark.ui.paper.inks
import ch.schmidtbit.shelfmark.ui.paper.saidAs
import ch.schmidtbit.shelfmark.util.Dates
import ch.schmidtbit.shelfmark.util.Isbn
import ch.schmidtbit.shelfmark.util.Numbers
import kotlinx.coroutines.CancellationException

/**
 * A photo or a picture on its way to becoming the cover. Storing it takes a moment, and in that moment the phone may be turned and the form
 * made anew. What is stored waits here until the form has taken it, and goes again when there is no form any more.
 */
private class NewCover(private val container: AppContainer) : ViewModel() {
    /** The name of the file that the form has not taken yet. */
    var file by mutableStateOf<String?>(null)
    private var left = false

    /** A phone without room for the [picture] says so by itself ([AppContainer.problems]). [onNone] is told when there is no picture to be had. */
    fun store(onNone: () -> Unit = { }, picture: suspend () -> String?) {
        container.launch {
            val name = picture() ?: return@launch onNone()
            file?.let(container.covers::delete)
            if (left) container.covers.delete(name) else file = name
        }
    }

    override fun onCleared() {
        left = true
        file?.let(container.covers::delete)
    }
}

/**
 * The form for typing in a book by hand or correcting one. With [bookId] 0 it creates a
 * new book, starting from whatever the scanner or the search left as a draft, and the
 * book can go onto the book cart instead of the shelf.
 */
@Composable
fun EditScreen(bookId: Long, onBack: () -> Unit, onSaved: (Long) -> Unit, onOpenCart: () -> Unit = {}) {
    val container = LocalContainer.current
    var book by rememberSaveable(stateSaver = kept(Book.serializer())) { mutableStateOf(null) }
    // The book as the form found it. What differs from it when the form is saved is what the reader did here.
    var opened by rememberSaveable(stateSaver = kept(Book.serializer())) { mutableStateOf(null) }
    var status by rememberSaveable { mutableStateOf(ReadingStatus.NONE) }
    var seriesPosition by rememberSaveable { mutableStateOf("") }
    var openedPosition by rememberSaveable { mutableStateOf("") }
    var askDiscard by rememberSaveable { mutableStateOf(false) }
    var takingPhoto by rememberSaveable { mutableStateOf(false) }
    var searchingCover by rememberSaveable { mutableStateOf(false) }
    // The form stays there until the book is written down and the next page has come. A second tap in the meantime is not a second book.
    var saving by remember { mutableStateOf(false) }
    val newCover = containerViewModel { NewCover(it) }
    val isNew = bookId == 0L
    val context = LocalContext.current

    LaunchedEffect(bookId) {
        if (book == null) {
            val loaded = if (isNew) container.draft ?: Book(title = "") else container.library.getBook(bookId)
            container.draft = null
            if (loaded == null) onBack() else {
                book = loaded
                opened = loaded
                status = loaded.status
                seriesPosition = loaded.seriesPosition.takeIf { it.isFinite() && it > 0f }?.let { if (it % 1f == 0f) it.toInt().toString() else it.toString() }.orEmpty()
                openedPosition = seriesPosition
            }
        }
    }
    val current = book ?: return
    val found = opened ?: current
    // Something was typed, picked or photographed here that is not saved yet.
    val changed = current != found || seriesPosition != openedPosition || (isNew && status != found.status)
    val leave = { if (changed) askDiscard = true else onBack() }

    // A photo that was taken here and is not wanted after all would lie on the phone for good.
    fun forgetPhoto() { if (current.coverPath != found.coverPath) container.covers.delete(current.coverPath) }
    LaunchedEffect(newCover.file) {
        val name = newCover.file ?: return@LaunchedEffect
        forgetPhoto()
        book = current.copy(coverPath = name)
        newCover.file = null
    }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) newCover.store(onNone = { Toast.makeText(context, R.string.import_unreadable, Toast.LENGTH_LONG).show() }) { container.covers.saveFromUri(uri) }
    }

    if (takingPhoto) {
        BackHandler { takingPhoto = false }
        PhotoCapture(
            hint = stringResource(R.string.edit_cover_photo_hint),
            size = COVER_SIZE,
            onCaptured = { bitmap ->
                takingPhoto = false
                newCover.store { container.covers.saveBitmap(bitmap) }
            },
            onClose = { takingPhoto = false },
        )
        return
    }

    // The book as the form says it is, tidied up the way it is stored.
    fun typed(): Book {
        val cleanedIsbn = Isbn.to13(current.isbn) ?: Isbn.clean(current.isbn)
        return current.copy(
            title = current.title.trim(),
            authors = current.authors.trim(),
            isbn = cleanedIsbn,
            // The list of a new book is chosen below and counts from the moment it is saved (see withDefaultsFor).
            status = if (isNew) ReadingStatus.NONE else current.status,
            // A position the reader did not touch stays what it is, also one this field cannot write.
            seriesPosition = if (seriesPosition == openedPosition) found.seriesPosition else Numbers.seriesPosition(seriesPosition),
        )
    }

    /** Writes the book down, once however often the button is tapped. What goes wrong is said, and then it can be tried again. */
    fun once(write: suspend () -> Unit) {
        if (saving) return
        saving = true
        container.launch {
            try {
                write()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                saving = false
                Toast.makeText(context, context.getString(R.string.save_failed), Toast.LENGTH_LONG).show()
            }
        }
    }

    fun save() {
        val toSave = typed()
        once {
            val id = if (isNew) {
                container.library.addBook(toSave.withDefaultsFor(status, Dates.today())).also { container.findCoverLater(it) }
            } else {
                // Onto the book as it is stored now, not as it was when the form was opened: stars
                // given on the book page behind this form, or a change a sync brought, are not written over.
                // One that another device deleted while the form was open stands on the shelf again: a change is worth more than a deletion, as everywhere (see VaultMerge).
                if (container.library.modify(toSave.id) { stored -> stored.withFormOf(found, toSave) }) toSave.id else container.library.addBook(toSave)
            }
            onSaved(id)
        }
    }

    // Onto the cart instead of the shelf, with the list chosen here as its own. Then back to
    // where the book was found, for the next one.
    fun toCart() {
        val book = typed()
        once {
            val before = container.cart.cart.value
            val after = container.cart.change { cart -> cart.put(book, cart.chosen(status)) }
            if (after == before) Toast.makeText(context, context.getString(R.string.cart_put_twice, book.title), Toast.LENGTH_SHORT).show()
            onBack()
        }
    }

    // Back with something typed asks first. With nothing typed it just goes back.
    BackHandler(enabled = changed) { askDiscard = true }
    if (askDiscard) DiscardDialog(onKeep = { askDiscard = false }) { askDiscard = false; forgetPhoto(); onBack() }

    if (searchingCover) {
        CoverPickerDialog(current.title, current.authors, Isbn.to13(current.isbn).orEmpty(), onDismiss = { searchingCover = false }) { url ->
            searchingCover = false
            forgetPhoto()
            book = current.copy(coverUrl = url, coverPath = "")
        }
    }

    val heading = stringResource(if (isNew) R.string.edit_title_new else R.string.edit_title)
    DeskPage(
        heading,
        back = leave,
        action = { LeatherButton(onClick = ::save, enabled = current.title.isNotBlank() && !saving, modifier = Modifier.testTag("saveBook")) { Text(stringResource(R.string.action_save)) } },
        titled = true,
    ) { padding ->
        SlipColumn(padding) {
            // The cover, and the ways to another one.
            TitleSlip(heading) {
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    BookCover(current.title.ifBlank { stringResource(R.string.field_title) }, current.authors, current.coverModel(), Modifier.width(92.dp))
                    Column(Modifier.padding(start = 12.dp)) {
                        Word(onClick = { takingPhoto = true }) {
                            Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(19.dp))
                            Text(stringResource(R.string.edit_cover_camera))
                        }
                        Word(onClick = { pickImage.launchOrSay(context, PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                            Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(19.dp))
                            Text(stringResource(R.string.edit_cover_gallery))
                        }
                        Word(onClick = { searchingCover = true }, enabled = current.title.isNotBlank() || current.isbn.isNotBlank(), modifier = Modifier.testTag("searchCover")) {
                            Icon(Icons.Rounded.ImageSearch, contentDescription = null, modifier = Modifier.size(19.dp))
                            Text(stringResource(R.string.cover_search))
                        }
                        if (current.coverPath.isNotBlank() || current.coverUrl.isNotBlank()) {
                            Word(onClick = { forgetPhoto(); book = current.copy(coverPath = "", coverUrl = "") }) {
                                Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(19.dp))
                                Text(stringResource(R.string.edit_cover_remove))
                            }
                        }
                    }
                }
            }
            // The form: the library's card for a book, filled in with a typewriter.
            SlipSection(null) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Field(current.title, { book = current.copy(title = it) }, R.string.field_title, tag = "fieldTitle", capitalize = true)
                    Field(current.subtitle, { book = current.copy(subtitle = it) }, R.string.field_subtitle, capitalize = true)
                    Field(current.authors, { book = current.copy(authors = it) }, R.string.field_authors, tag = "fieldAuthors", words = true, supporting = R.string.field_authors_hint)
                    Column {
                        Text(stringResource(R.string.field_format).uppercase(), Modifier.saidAs(stringResource(R.string.field_format)), color = inks().faint, style = Label())
                        Choices {
                            listOf(BookFormat.HARDCOVER, BookFormat.PAPERBACK, BookFormat.EBOOK, BookFormat.AUDIOBOOK, BookFormat.OTHER).forEach { format ->
                                Choice(
                                    selected = current.format == format,
                                    onClick = { book = current.copy(format = if (current.format == format) BookFormat.UNKNOWN else format) },
                                    label = { Text(stringResource(format.labelRes())) },
                                    modifier = Modifier.testTag("format_${format.name}"),
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Field(
                            value = current.pageCount.takeIf { it > 0 }?.toString().orEmpty(),
                            onChange = { book = current.copy(pageCount = it.filter(Char::isDigit).take(5).toIntOrNull() ?: 0) },
                            label = if (current.isAudio) R.string.field_minutes else R.string.field_pages,
                            modifier = Modifier.weight(1f),
                            number = true,
                            tag = "fieldPages",
                        )
                        Field(current.publishedYear, { book = current.copy(publishedYear = it.take(10)) }, R.string.field_year, Modifier.weight(1f), number = true)
                    }
                    // Long enough for a number with words before it, as shops and catalogues write it: what it is of that is found when the book is saved.
                    IsbnField(current.isbn, { book = current.copy(isbn = it) }, stringResource(R.string.field_isbn), Modifier.fillMaxWidth(), "fieldIsbn", KeyboardOptions(keyboardType = KeyboardType.Number))
                    Field(current.publisher, { book = current.copy(publisher = it) }, R.string.field_publisher, words = true)
                    Field(current.language, { book = current.copy(language = it) }, R.string.field_language)
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Field(current.series, { book = current.copy(series = it) }, R.string.field_series, Modifier.weight(2f), words = true)
                        // Only what can become a plain number gets in: digits and one comma or point.
                        Field(seriesPosition, { if (Numbers.typable(it) || it.length < seriesPosition.length) seriesPosition = it.take(7) }, R.string.field_series_position, Modifier.weight(1f), number = true, tag = "fieldSeriesPosition")
                    }
                    Field(current.genres, { book = current.copy(genres = it) }, R.string.field_genres, supporting = R.string.field_comma_hint, words = true)
                    Field(current.tags, { book = current.copy(tags = it) }, R.string.field_tags, supporting = R.string.field_comma_hint)
                    RuledField(
                        value = current.description,
                        onValueChange = { book = current.copy(description = it) },
                        label = stringResource(R.string.field_description),
                        minLines = 4,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth().testTag("fieldDescription"),
                    )
                }
            }
            if (isNew) {
                SlipSection(stringResource(R.string.edit_add_to)) {
                    StatusChips(status) { status = it }
                    Word(onClick = ::toCart, enabled = current.title.isNotBlank() && !saving, modifier = Modifier.offset(x = (-8).dp).padding(top = 4.dp).testTag("editToCart")) {
                        Icon(CartIcon, contentDescription = null, modifier = Modifier.size(19.dp))
                        Text(stringResource(R.string.cart_put))
                    }
                }
                CartBar(onOpenCart)
            }
        }
    }
}

/** The five built-in lists as words, one of them circled. [tag] tells two rows of them on one screen apart. */
@Composable
fun StatusChips(selected: ReadingStatus, tag: String = "pick", onSelect: (ReadingStatus) -> Unit) {
    Choices {
        listOf(ReadingStatus.NONE, ReadingStatus.WISHLIST, ReadingStatus.READING, ReadingStatus.READ, ReadingStatus.ABANDONED).forEach { status ->
            Choice(
                selected = selected == status,
                onClick = { onSelect(status) },
                label = { Text(stringResource(status.labelRes())) },
                modifier = Modifier.testTag("${tag}_${status.name}"),
            )
        }
    }
}

@Composable
private fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: Int,
    modifier: Modifier = Modifier,
    number: Boolean = false,
    capitalize: Boolean = false,
    words: Boolean = false,
    supporting: Int? = null,
    tag: String = "",
) {
    RuledField(
        value = value,
        onValueChange = onChange,
        label = stringResource(label),
        singleLine = true,
        supportingText = supporting?.let { stringResource(it) },
        keyboardOptions = KeyboardOptions(
            keyboardType = if (number) KeyboardType.Number else KeyboardType.Text,
            capitalization = when {
                words -> KeyboardCapitalization.Words
                capitalize -> KeyboardCapitalization.Sentences
                else -> KeyboardCapitalization.None
            },
        ),
        modifier = (if (tag.isEmpty()) modifier else modifier.testTag(tag)).fillMaxWidth(),
    )
}

/**
 * A line for an ISBN. An old one may end in an X, which the keyboard for numbers does not have: once that is all that is missing, it stands at
 * the end of the line to be tapped. And what cannot be right is said before the book is looked for.
 */
@Composable
fun IsbnField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier, tag: String, keyboardOptions: KeyboardOptions, keyboardActions: KeyboardActions = KeyboardActions.Default) {
    val wrong = Isbn.isWrong(value)
    RuledField(
        value = value,
        onValueChange = { onChange(it.take(40)) },
        modifier = modifier.testTag(tag),
        label = label,
        supportingText = if (wrong) stringResource(R.string.isbn_invalid) else null,
        isError = wrong,
        trailingIcon = if (Isbn.wantsX(value)) ({ Word(onClick = { onChange(value.trimEnd() + "X") }, modifier = Modifier.testTag("isbnX")) { Text("X") } }) else null,
        singleLine = true,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
    )
}
