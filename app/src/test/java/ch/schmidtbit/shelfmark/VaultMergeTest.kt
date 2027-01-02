package ch.schmidtbit.shelfmark

import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.BookShelf
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.model.Ownership
import ch.schmidtbit.shelfmark.data.model.BookFormat
import ch.schmidtbit.shelfmark.data.model.Note
import ch.schmidtbit.shelfmark.data.model.Ornament
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import ch.schmidtbit.shelfmark.data.model.Purchase
import ch.schmidtbit.shelfmark.data.model.Quote
import ch.schmidtbit.shelfmark.data.model.ReadingSession
import ch.schmidtbit.shelfmark.data.model.Shelf
import ch.schmidtbit.shelfmark.data.repo.CustomTheme
import ch.schmidtbit.shelfmark.data.repo.VaultMerge
import ch.schmidtbit.shelfmark.data.share.BackupPayload
import ch.schmidtbit.shelfmark.data.share.VaultPrefs
import ch.schmidtbit.shelfmark.util.Ids
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Two versions of one library that both changed since they were the same. */
class VaultMergeTest {
    private fun book(id: Long, title: String, updatedAt: Long = 100, rating: Float = 0f) = Book(id = id, title = title, rating = rating, addedAt = 1, updatedAt = updatedAt)
    private fun vault(vararg books: Book, shelves: List<Shelf> = emptyList(), links: List<BookShelf> = emptyList(), quotes: List<Quote> = emptyList(),
                      ornaments: List<Ornament> = emptyList(), prefs: VaultPrefs? = null) =
        BackupPayload(exportedAt = 0, books = books.toList(), shelves = shelves, links = links, quotes = quotes, ornaments = ornaments, prefs = prefs)

    @Test fun whatOnlyOneSideTouchedIsTaken() {
        val base = vault(book(1, "Emma"), book(2, "Dune"), book(3, "Momo"))
        val local = vault(book(1, "Emma", rating = 5f, updatedAt = 200), book(2, "Dune"), book(3, "Momo"), book(10, "Neu hier"))
        val remote = vault(book(1, "Emma"), book(2, "Dune", rating = 3f, updatedAt = 300), book(20, "Neu dort"))
        val merged = VaultMerge.merge(base, local, remote).books.associateBy { it.id }
        assertEquals(5f, merged.getValue(1).rating)
        assertEquals(3f, merged.getValue(2).rating)
        // Momo was deleted on the server and not touched here: gone. New books from both sides stay.
        assertEquals(setOf(1L, 2L, 10L, 20L), merged.keys)
    }

    @Test fun aChangeIsWorthMoreThanADeletion() {
        val base = vault(book(1, "Emma"), book(2, "Dune"))
        val local = vault(book(2, "Dune"))
        val remote = vault(book(1, "Emma", rating = 4f, updatedAt = 200), book(2, "Dune"))
        assertEquals(listOf(1L, 2L), VaultMerge.merge(base, local, remote).books.map { it.id })
        // And the other way round.
        assertEquals(listOf(1L, 2L), VaultMerge.merge(base, remote, local).books.map { it.id })
    }

    @Test fun whenBothChangedTheSameBookTheLaterChangeCounts() {
        val base = vault(book(1, "Emma"))
        val earlier = vault(book(1, "Emma", rating = 2f, updatedAt = 200))
        val later = vault(book(1, "Emma", rating = 5f, updatedAt = 300))
        assertEquals(5f, VaultMerge.merge(base, earlier, later).books.single().rating)
        assertEquals(5f, VaultMerge.merge(base, later, earlier).books.single().rating)
    }

    @Test fun whatEachSideDidToTheSameBookIsKept() {
        val faust = Book(id = 1, title = "Faust", pageCount = 224, status = ReadingStatus.READING, startedOn = 19_990, currentPage = 20, addedAt = 1, updatedAt = 100)
        // On the website: stars, a review and a tag. On the phone, later and without reception: the bookmark moved on, and a cover was photographed.
        val website = faust.copy(rating = 5f, review = "Gross", tags = "Lieblinge", updatedAt = 200)
        val phone = faust.copy(currentPage = 60, coverPath = "faust.jpg", updatedAt = 300)
        val both = website.copy(currentPage = 60, coverPath = "faust.jpg", updatedAt = 300)
        assertEquals(both, VaultMerge.merge(vault(faust), vault(phone), vault(website)).books.single())
        assertEquals(both, VaultMerge.merge(vault(faust), vault(website), vault(phone)).books.single())
        // The same thing changed on both sides: the later one counts, and only for that.
        val finished = faust.copy(status = ReadingStatus.READ, finishedOn = 20_000, currentPage = 224, readCount = 1, rating = 3f, updatedAt = 400)
        val merged = VaultMerge.merge(vault(faust), vault(phone), vault(finished)).books.single()
        assertEquals(finished.copy(coverPath = "faust.jpg"), merged)
        // What makes sense only together is never mixed: the page of one and the end of the other.
        val turned = VaultMerge.merge(vault(faust), vault(phone.copy(updatedAt = 500)), vault(finished)).books.single()
        assertEquals(phone.copy(rating = 3f, updatedAt = 500), turned)
        // Lent on one side, moved to another list on the other.
        val lent = faust.copy(lentTo = "Ben", lentSince = 20_001, updatedAt = 600)
        val abandoned = faust.copy(status = ReadingStatus.ABANDONED, updatedAt = 700)
        assertEquals(abandoned.copy(lentTo = "Ben", lentSince = 20_001), VaultMerge.merge(vault(faust), vault(lent), vault(abandoned)).books.single())
    }

    /** A field that is added to a book one day has to be merged like the others. */
    @Test fun noFieldOfABookIsForgottenWhenTwoAreMerged() {
        val was = Book(id = 1, title = "Dune", addedAt = 1, updatedAt = 1)
        val mine = Book(
            id = 1, title = "Dune 1", subtitle = "a", authors = "b", isbn = "c", publisher = "d", publishedYear = "e", language = "f", pageCount = 2, format = BookFormat.EBOOK, description = "g",
            coverUrl = "h", coverPath = "i", status = ReadingStatus.READ, ownership = Ownership.BORROWED, borrowedFrom = "j", lendable = false, lentTo = "k", lentSince = 3, loanId = "l", rating = 4f,
            spice = 5, review = "m", startedOn = 6, finishedOn = 7, currentPage = 8, readCount = 9, favorite = true, faceOut = true, genres = "n", tags = "o", series = "p", seriesPosition = 10f,
            addedAt = 11, updatedAt = 12,
        )
        // Every field of this one differs from the one before, or the test would not see that it is forgotten.
        val fields = Book::class.java.declaredFields.filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) && it.name != "id" }.onEach { it.isAccessible = true }
        fields.forEach { assertTrue(it.name, it.get(was) != it.get(mine)) }
        // The other side touched the book as well, and nothing of it: only the moment moved.
        assertEquals(mine, VaultMerge.merge(vault(was), vault(mine), vault(was.copy(updatedAt = 2))).books.single())
        assertEquals(mine, VaultMerge.merge(vault(was), vault(was.copy(updatedAt = 2)), vault(mine)).books.single())
    }

    @Test fun whatWasAddedToABookIsWorthMoreThanItsDeletion() {
        val base = duneWithEverything()
        val deleted = base.copy(books = listOf(book(1, "Emma")), links = emptyList(), quotes = emptyList(), sessions = emptyList(), notes = emptyList(), purchases = emptyList())
        val holidays = Shelf(id = 8, name = "Ferien", position = 1, createdAt = 1)
        val added = mapOf(
            "a quote" to base.copy(quotes = base.quotes + Quote(id = 9, bookId = 2, text = "I must not fear.", createdAt = 2)),
            "a corrected quote" to base.copy(quotes = base.quotes.map { it.copy(text = it.text + "!") }),
            "a note" to base.copy(notes = base.notes + Note(id = 9, bookId = 2, text = "Wer ist Paul?", createdAt = 2)),
            "a session" to base.copy(sessions = base.sessions + ReadingSession(id = 9, bookId = 2, startedAt = 6, startPage = 20, endPage = 30)),
            "a purchase" to base.copy(purchases = base.purchases + Purchase(id = 9, bookId = 2, day = 19_001)),
            "a place on a list" to base.copy(shelves = base.shelves + holidays, links = base.links + BookShelf(2, 8)),
        )
        for ((what, side) in added) for (merged in listOf(VaultMerge.merge(base, side, deleted), VaultMerge.merge(base, deleted, side))) {
            assertEquals(what, listOf(1L, 2L), merged.books.map { it.id })
            assertEquals(what, side.quotes, merged.quotes)
            assertEquals(what, side.notes, merged.notes)
            assertEquals(what, side.sessions, merged.sessions)
            assertEquals(what, side.purchases, merged.purchases)
            assertEquals(what, side.links, merged.links)
        }
        // A quote that was only thrown out is no reason to keep the book.
        val thrown = base.copy(quotes = base.quotes.take(1))
        assertEquals(listOf(1L), VaultMerge.merge(base, thrown, deleted).books.map { it.id })
    }

    @Test fun whatBelongedToSomethingThatIsGoneGoesWithIt() {
        val shelf = Shelf(id = 7, name = "Lieblinge", position = 0, createdAt = 1)
        val base = vault(book(1, "Emma"), book(2, "Dune"), shelves = listOf(shelf), links = listOf(BookShelf(1, 7), BookShelf(2, 7)),
            quotes = listOf(Quote(id = 1, bookId = 2, text = "Fear is the mind-killer.", createdAt = 1)), ornaments = listOf(Ornament(1, "list_7", OrnamentKind.CAT, 0)))
        // Here a quote was added to Dune. On the server Dune and the list were deleted.
        val local = base.copy(quotes = base.quotes + Quote(id = 2, bookId = 1, text = "Emma Woodhouse, handsome, clever, and rich.", createdAt = 2))
        val remote = vault(book(1, "Emma"))
        val merged = VaultMerge.merge(base, local, remote)
        assertEquals(listOf(1L), merged.books.map { it.id })
        assertTrue(merged.shelves.isEmpty())
        assertTrue(merged.links.isEmpty())
        assertTrue(merged.ornaments.isEmpty())
        assertEquals(listOf(2L), merged.quotes.map { it.id })
    }

    private val favourites = Shelf(id = 7, name = "Lieblinge", position = 0, createdAt = 1)

    /** Dune with everything a book can have: two quotes, a note, a session, a purchase and a place on a list. */
    private fun duneWithEverything() = BackupPayload(
        exportedAt = 0,
        books = listOf(book(1, "Emma"), book(2, "Dune")),
        shelves = listOf(favourites),
        links = listOf(BookShelf(2, 7)),
        quotes = listOf(Quote(id = 1, bookId = 2, text = "Fear is the mind-killer.", createdAt = 1), Quote(id = 2, bookId = 2, text = "The spice must flow.", createdAt = 1)),
        sessions = listOf(ReadingSession(id = 1, bookId = 2, startedAt = 5, startPage = 0, endPage = 20, minutes = 30f)),
        notes = listOf(Note(id = 1, bookId = 2, text = "Wer ist Duncan?", createdAt = 1)),
        purchases = listOf(Purchase(id = 1, bookId = 2, price = 12.5, day = 19000)),
    )

    @Test fun whatBelongsToABookThatSurvivesItsDeletionSurvivesWithIt() {
        val base = duneWithEverything()
        // One side deleted Dune, and everything of it went along. The other side gave it stars.
        val deleted = base.copy(books = listOf(book(1, "Emma")), links = emptyList(), quotes = emptyList(), sessions = emptyList(), notes = emptyList(), purchases = emptyList())
        val changed = base.copy(books = listOf(book(1, "Emma"), book(2, "Dune", rating = 5f, updatedAt = 200)))
        for (merged in listOf(VaultMerge.merge(base, deleted, changed), VaultMerge.merge(base, changed, deleted))) {
            assertEquals(5f, merged.books.single { it.id == 2L }.rating)
            assertEquals(base.quotes, merged.quotes)
            assertEquals(base.sessions, merged.sessions)
            assertEquals(base.notes, merged.notes)
            assertEquals(base.purchases, merged.purchases)
            assertEquals(base.links, merged.links)
        }
    }

    @Test fun whatWasDeletedOnPurposeStaysDeleted() {
        val base = duneWithEverything()
        val deleted = base.copy(books = listOf(book(1, "Emma")), links = emptyList(), quotes = emptyList(), sessions = emptyList(), notes = emptyList(), purchases = emptyList())
        // Where Dune still stands, one quote was thrown out, the other one corrected, the note
        // deleted and the book taken off the list. That was meant, and it counts.
        val corrected = base.quotes[1].copy(text = "The spice must flow!")
        val changed = base.copy(
            books = listOf(book(1, "Emma"), book(2, "Dune", rating = 5f, updatedAt = 200)),
            quotes = listOf(corrected),
            notes = emptyList(),
            links = emptyList(),
        )
        for (merged in listOf(VaultMerge.merge(base, deleted, changed), VaultMerge.merge(base, changed, deleted))) {
            assertEquals(listOf(1L, 2L), merged.books.map { it.id })
            assertEquals(listOf(corrected), merged.quotes)
            assertTrue(merged.notes.isEmpty())
            assertTrue(merged.links.isEmpty())
            assertEquals(base.sessions, merged.sessions)
            assertEquals(base.purchases, merged.purchases)
        }
    }

    @Test fun aListThatSurvivesItsDeletionKeepsItsBooksAndItsOrnaments() {
        val base = duneWithEverything().copy(ornaments = listOf(Ornament(1, "list_7", OrnamentKind.CAT, 0)))
        val deleted = base.copy(shelves = emptyList(), links = emptyList(), ornaments = emptyList())
        val renamed = base.copy(shelves = listOf(favourites.copy(name = "Die Besten")))
        for (merged in listOf(VaultMerge.merge(base, deleted, renamed), VaultMerge.merge(base, renamed, deleted))) {
            assertEquals("Die Besten", merged.shelves.single().name)
            assertEquals(base.links, merged.links)
            assertEquals(base.ornaments, merged.ornaments)
        }
    }

    @Test fun whatBothSidesDeletedIsGoneWithAllThatBelongedToIt() {
        val base = duneWithEverything()
        val deleted = base.copy(books = listOf(book(1, "Emma")), links = emptyList(), quotes = emptyList(), sessions = emptyList(), notes = emptyList(), purchases = emptyList())
        val merged = VaultMerge.merge(base, deleted, deleted.copy(books = listOf(book(1, "Emma", rating = 3f, updatedAt = 200))))
        assertEquals(listOf(1L), merged.books.map { it.id })
        assertTrue(merged.quotes.isEmpty() && merged.sessions.isEmpty() && merged.notes.isEmpty() && merged.purchases.isEmpty() && merged.links.isEmpty())
    }

    @Test fun withoutAnythingToCompareWithNothingIsThrownAway() {
        val local = vault(book(1, "Emma"), book(2, "Dune"))
        val remote = vault(book(2, "Dune", rating = 4f, updatedAt = 500), book(3, "Momo"))
        val merged = VaultMerge.merge(null, local, remote)
        assertEquals(listOf(1L, 2L, 3L), merged.books.map { it.id })
        assertEquals(4f, merged.books.first { it.id == 2L }.rating)
    }

    @Test fun settingsFollowWhoChangedThem() {
        val base = vault(prefs = VaultPrefs(profileName = "Anna"))
        val local = vault(prefs = VaultPrefs(profileName = "Anna"))
        val remote = vault(prefs = VaultPrefs(profileName = "Anna B."))
        assertEquals("Anna B.", VaultMerge.merge(base, local, remote).prefs!!.profileName)
        assertEquals("Anna B.", VaultMerge.merge(base, remote, local).prefs!!.profileName)
        assertNull(VaultMerge.merge(null, vault(), vault()).prefs)
    }

    @Test fun twoSettingsChangedInTwoPlacesAreBothKept() {
        val base = vault(prefs = VaultPrefs(profileName = "Anna", theme = "system"))
        val local = vault(prefs = VaultPrefs(profileName = "Anna", theme = "night"))
        val remote = vault(prefs = VaultPrefs(profileName = "Anna B.", theme = "system"))
        assertEquals(VaultPrefs(profileName = "Anna B.", theme = "night"), VaultMerge.merge(base, local, remote).prefs)
        // The same setting changed in both places: the server's counts.
        val both = vault(prefs = VaultPrefs(profileName = "Änni", theme = "system"))
        assertEquals("Anna B.", VaultMerge.merge(base, both, remote).prefs!!.profileName)
    }

    @Test fun howTheShelfShowsWhatIsReadAndItsSeasonAreSettingsOfTheirOwn() {
        val base = vault(prefs = VaultPrefs(profileName = "Anna"))
        // The phone has what is being read stand face out, the website switches the festive shelf off.
        val local = vault(prefs = VaultPrefs(profileName = "Anna", faceOutReading = true))
        val remote = vault(prefs = VaultPrefs(profileName = "Anna", festive = false))
        assertEquals(VaultPrefs(profileName = "Anna", faceOutReading = true, festive = false), VaultMerge.merge(base, local, remote).prefs)
        assertEquals(VaultPrefs(profileName = "Anna", faceOutReading = true, festive = false), VaultMerge.merge(base, remote, local).prefs)
    }

    @Test fun theWallIsASettingOfItsOwnAndTravelsWithAThemeOfOnesOwn() {
        val moor = CustomTheme("moor", "Moor", 0xFF101510.toInt(), 0xFF1C241C.toInt(), 0xFF7BC47F.toInt(), 0xFFE8F0E8.toInt())
        val base = vault(prefs = VaultPrefs(profileName = "Anna", theme = "paper", customThemes = listOf(moor)))
        // The phone hangs the rose wall, the website gives the theme of one's own the midnight wall and picks another theme.
        val local = vault(prefs = VaultPrefs(profileName = "Anna", theme = "paper", customThemes = listOf(moor), wallpaper = "rose"))
        val remote = vault(prefs = VaultPrefs(profileName = "Anna", theme = "sage", customThemes = listOf(moor.copy(wallpaper = "midnight"))))
        val merged = VaultPrefs(profileName = "Anna", theme = "sage", customThemes = listOf(moor.copy(wallpaper = "midnight")), wallpaper = "rose")
        assertEquals(merged, VaultMerge.merge(base, local, remote).prefs)
        assertEquals(merged, VaultMerge.merge(base, remote, local).prefs)
        // Back to the wall of the theme on one side: "" is a change like any other.
        val cleared = vault(prefs = VaultPrefs(profileName = "Anna", theme = "paper", customThemes = listOf(moor), wallpaper = ""))
        assertEquals("", VaultMerge.merge(local, cleared, local).prefs!!.wallpaper)
        // A wall from a newer app comes back the way it came.
        val newer = vault(prefs = VaultPrefs(profileName = "Anna", wallpaper = "aurora"))
        assertEquals("aurora", VaultMerge.merge(base, base, newer).prefs!!.wallpaper)
    }

    @Test fun themesMadeInTwoPlacesAreBothKept() {
        fun theme(id: String, name: String = id) = CustomTheme(id, name, 1, 2, 3, 4)
        fun prefs(theme: String, vararg themes: CustomTheme) = vault(prefs = VaultPrefs(theme = theme, customThemes = themes.toList()))
        val base = prefs("paper", theme("moor"), theme("dune"))
        val phone = prefs("custom:night", theme("moor", "Hochmoor"), theme("dune"), theme("night"))
        val website = prefs("paper", theme("moor"), theme("rose"))
        for (merged in listOf(VaultMerge.merge(base, phone, website), VaultMerge.merge(base, website, phone))) {
            assertEquals("custom:night", merged.prefs!!.theme)
            // Renamed here, thrown away there, and one new one from each.
            assertEquals(setOf(theme("moor", "Hochmoor"), theme("night"), theme("rose")), merged.prefs!!.customThemes.toSet())
        }
        // The one that was chosen on one side and thrown away on the other stays: the shelf would be without its looks.
        val chosen = prefs("custom:dune", theme("moor"), theme("dune"))
        assertEquals(setOf(theme("moor"), theme("rose"), theme("dune")), VaultMerge.merge(base, chosen, website).prefs!!.customThemes.toSet())
    }

    @Test fun aBookTurnedOnOneSideStaysTurned() {
        val dune = Book(id = 1, title = "Dune", updatedAt = 10)
        val turned = dune.copy(faceOut = true, updatedAt = 20)
        // Turned on the phone, untouched on the website: turned everywhere. And back the other way round.
        assertEquals(true, VaultMerge.merge(vault(dune), vault(turned), vault(dune)).books.single().faceOut)
        assertEquals(false, VaultMerge.merge(vault(turned), vault(turned), vault(dune.copy(updatedAt = 30))).books.single().faceOut)
    }

    @Test fun aBookTurnedOnAListIsStillTheSamePlaceOnTheList() {
        val fantasy = Shelf(id = 7, name = "Fantasy", position = 0, createdAt = 1)
        fun library(faceOut: Boolean?, dune: Book = book(1, "Dune")) = vault(dune, shelves = listOf(fantasy), links = listOf(BookShelf(1, 7, faceOut)))
        fun merged(base: BackupPayload?, local: BackupPayload, remote: BackupPayload) = VaultMerge.merge(base, local, remote).links.map { it.faceOut }
        for (before in listOf(null, false, true)) {
            // Whoever turned it since they were the same decides, whichever side that is.
            for (turned in listOf(false, true).filter { it != before }) {
                assertEquals(listOf(turned), merged(library(before), library(turned), library(before)))
                assertEquals(listOf(turned), merged(library(before), library(before), library(turned)))
            }
            assertEquals(listOf(before), merged(library(before), library(before), library(before)))
        }
        // Turned on both sides, each another way: the account's counts. So it does where the two were never the same.
        assertEquals(listOf(true), merged(library(null), library(false), library(true)))
        assertEquals(listOf(false), merged(null, library(true), library(false)))
        // Turned on the list here and on the shelf of its status there: both stay, each on its own shelf.
        val both = VaultMerge.merge(library(false), library(true), library(false, book(1, "Dune", updatedAt = 200).copy(faceOut = true)))
        assertEquals(listOf(true), both.links.map { it.faceOut })
        assertTrue(both.books.single().faceOut)
    }

    @Test fun turningABookIsNoWordOnWhetherItIsOnAList() {
        val fantasy = Shelf(id = 7, name = "Fantasy", position = 0, createdAt = 1)
        val base = vault(book(1, "Dune"), shelves = listOf(fantasy), links = listOf(BookShelf(1, 7)))
        // One side takes it off the list, the other turns it on the shelf of its status, which writes to the list as well.
        val taken = base.copy(links = emptyList())
        val turned = base.copy(books = listOf(book(1, "Dune", updatedAt = 200).copy(faceOut = true)), links = listOf(BookShelf(1, 7, faceOut = false)))
        for (merged in listOf(VaultMerge.merge(base, taken, turned), VaultMerge.merge(base, turned, taken))) {
            assertTrue(merged.links.isEmpty())
            assertTrue(merged.books.single().faceOut)
        }
        // Put on the list on both sides, it is on it once.
        val here = taken.copy(links = listOf(BookShelf(1, 7, faceOut = false)))
        assertEquals(listOf(BookShelf(1, 7, faceOut = false)), VaultMerge.merge(taken, here, here).links)
    }

    @Test fun idsNeverRepeatAndFitTheWebsite() {
        val ids = (1..5000).map { Ids.next() }
        assertEquals(5000, ids.toSet().size)
        assertEquals(ids, ids.sorted())
        // JavaScript keeps whole numbers exactly up to this.
        assertTrue(ids.all { it in 1..9_007_199_254_740_991 })
    }
}
