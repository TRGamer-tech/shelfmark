package ch.schmidtbit.shelfmark

import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.Goal
import ch.schmidtbit.shelfmark.data.model.GoalKind
import ch.schmidtbit.shelfmark.data.model.GoalRepeat
import ch.schmidtbit.shelfmark.data.model.ReadingSession
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.stats.DaySummary
import ch.schmidtbit.shelfmark.data.stats.GoalProgress
import ch.schmidtbit.shelfmark.data.stats.Insights
import ch.schmidtbit.shelfmark.data.stats.LibraryStats
import ch.schmidtbit.shelfmark.data.stats.Milestone
import ch.schmidtbit.shelfmark.data.stats.MilestoneCategory
import ch.schmidtbit.shelfmark.data.stats.Milestones
import ch.schmidtbit.shelfmark.data.stats.StatsCalculator
import ch.schmidtbit.shelfmark.data.stats.YearStats
import ch.schmidtbit.shelfmark.ui.components.LEATHER_DEPTH
import ch.schmidtbit.shelfmark.ui.components.bookColor
import ch.schmidtbit.shelfmark.ui.components.lerpDark
import ch.schmidtbit.shelfmark.ui.lists.LibraryDrawers
import ch.schmidtbit.shelfmark.ui.lists.inTheBox
import ch.schmidtbit.shelfmark.ui.lists.ownRows
import ch.schmidtbit.shelfmark.ui.lists.rowPiece
import ch.schmidtbit.shelfmark.ui.stats.Column
import ch.schmidtbit.shelfmark.ui.stats.LYING_SIZES
import ch.schmidtbit.shelfmark.ui.stats.PILE_ASKEW_DP
import ch.schmidtbit.shelfmark.ui.stats.PILE_HIGH_DP
import ch.schmidtbit.shelfmark.ui.stats.PILE_MOST
import ch.schmidtbit.shelfmark.ui.stats.PassRows
import ch.schmidtbit.shelfmark.ui.stats.askew
import ch.schmidtbit.shelfmark.ui.stats.finishedByMonth
import ch.schmidtbit.shelfmark.ui.stats.glowOf
import ch.schmidtbit.shelfmark.ui.stats.holesOf
import ch.schmidtbit.shelfmark.ui.stats.hatched
import ch.schmidtbit.shelfmark.ui.stats.hoursOf
import ch.schmidtbit.shelfmark.ui.stats.ledgerOf
import ch.schmidtbit.shelfmark.ui.stats.lyingPiece
import ch.schmidtbit.shelfmark.ui.stats.lyingTitle
import ch.schmidtbit.shelfmark.ui.stats.marks
import ch.schmidtbit.shelfmark.ui.stats.pileOf
import ch.schmidtbit.shelfmark.ui.stats.sealSize
import ch.schmidtbit.shelfmark.ui.stats.seals
import ch.schmidtbit.shelfmark.ui.stats.spaced
import ch.schmidtbit.shelfmark.ui.stats.standing
import ch.schmidtbit.shelfmark.ui.stats.strengthOf
import ch.schmidtbit.shelfmark.ui.stats.sumOf
import ch.schmidtbit.shelfmark.ui.stats.toGo
import ch.schmidtbit.shelfmark.ui.stats.weeksOf
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

/**
 * What the pages made of furniture work out before anything is drawn: the books in the year case, the
 * calendar and its holes, the ledger, the seals and the drawers. Most of it is held against
 * furniture-cases.json, which was worked out from PAGES.md by itself and which the website uses, too.
 */
class FurnitureTest {
    private val cases = Json.parseToJsonElement(File("../tools/render/reference/furniture-cases.json").readText()).jsonObject

    private fun list(key: String): JsonArray = cases.getValue(key).jsonArray
    private operator fun JsonElement.get(key: String): JsonElement = jsonObject.getValue(key)
    private fun JsonElement.whole(): Int = jsonPrimitive.int
    private fun JsonElement.id(): Long = jsonPrimitive.long
    private fun JsonElement.real(): Float = jsonPrimitive.float
    private fun JsonElement.words(): String = jsonPrimitive.content
    private fun <T> JsonElement.orNull(read: (JsonElement) -> T): T? = if (this is JsonNull) null else read(this)

    private val thick = list("thick").map { it.real() }
    private fun day(date: String) = LocalDate.parse(date).toEpochDay()

    // ---- the year case ----

    @Test fun aLyingBookHasThePictureOfItsPagesAndItsSpine() {
        list("lying").forEach { assertEquals("$it", it["piece"].whole(), lyingPiece(it["title"].words(), it["pages"].whole())) }
        // Every size comes in the table, in cloth and in leather.
        assertEquals((0 until 2 * LYING_SIZES).toSet(), list("lying").map { it["piece"].whole() }.toSet())
    }

    @Test fun booksLieALittleToTheSideAndEveryOneAlwaysTheSame() {
        list("askew").forEach { assertEquals("$it", it["aside"].real(), askew(it["id"].id()), 0.0002f) }
        // The app numbers its books from 1 up: they must not all lie on the same side.
        val aside = (1L..60L).map(::askew)
        assertTrue("$aside", aside.all { it in -PILE_ASKEW_DP..PILE_ASKEW_DP })
        assertTrue("$aside", aside.count { it < -0.7f } > 10 && aside.count { it > 0.7f } > 10)
    }

    @Test fun theYearCaseHoldsTheBooksTheStatisticsCount() {
        val year = cases.getValue("year")
        val books = year["books"].jsonArray.map { book ->
            Book(
                id = book["id"].id(), title = book["title"].words(), pageCount = book["pages"].whole(), finishedOn = book["finishedOn"].orNull { it.id() },
                status = ReadingStatus.valueOf(book["status"].words()), readCount = book["readCount"].whole(),
            )
        }
        val expected = year["months"].jsonArray.map { month -> month.jsonArray.map { it.id() } }
        // Whatever order they come in, they lie in the order they were finished.
        listOf(books, books.reversed(), books.sortedBy { it.title }).forEach { shuffled ->
            assertEquals(expected, finishedByMonth(shuffled, year["year"].whole()).map { month -> month.map { it.id } })
        }
        val counted = StatsCalculator.compute(books, emptyList(), 0, LocalDate.of(year["year"].whole(), 12, 31), ZoneOffset.UTC).thisYear
        assertEquals(counted.booksPerMonth, expected.map { it.size })
    }

    @Test fun aPileThatIsTooHighIsPressedTogetherEvenly() {
        list("piles").forEach { case ->
            // Titles whose spine is no leather: only how thick a book is counts here.
            val books = case["pages"].jsonArray.mapIndexed { i, pages -> Book(id = i + 1L, title = "Emma", pageCount = pages.whole()) }
            val pile = pileOf(books) { thick[it % LYING_SIZES] }
            assertEquals("$case", case["pressed"].real(), pile.pressed, 0.0002f)
            assertEquals("$case", case["more"].whole(), pile.more)
            assertEquals("$case", case["high"].real(), pile.high, 0.01f)
            assertEquals("$case", case["feet"].jsonArray.size, pile.lying.size)
            case["feet"].jsonArray.zip(pile.lying).forEach { (foot, book) -> assertEquals("$case", foot.real(), book.foot, 0.01f) }
            assertTrue(pile.high <= PILE_HIGH_DP + 0.01f)
            assertTrue(pile.lying.size <= PILE_MOST)
            // The first one finished lies at the bottom, and what is not drawn are the last ones.
            assertEquals(books.take(PILE_MOST).map { it.id }, pile.lying.map { it.book.id })
        }
    }

    @Test fun theTitleOfALyingBookIsAsLargeAsItsSpineAllows() {
        // A made-up typeface, the one the cases were worked out with: every letter is half as wide as high.
        val measure = { text: String, size: Float -> text.length * size * 0.5f }
        list("titles").forEach { case ->
            val title = lyingTitle(case["title"].words(), case["thick"].real(), case["long"].real(), measure)
            assertEquals("$case", case["text"].words(), title.text)
            assertEquals("$case", case["size"].real(), title.size, 0.001f)
            assertEquals("$case", case["stretch"].real(), title.stretch, 0.001f)
        }
        // A title is never cut in the middle of a sign that takes two letters of the machine, and one letter is always left.
        val signs = lyingTitle("\uD83D\uDCDA".repeat(40), 11.2f, 47f, measure).text
        assertTrue(signs, signs.endsWith("\uD83D\uDCDA\u2026"))
        assertEquals("W\u2026", lyingTitle("W".repeat(9), 24f, 1f, measure).text)
    }

    @Test fun columnsAreHatchedByTheSameHandAsOnTheWebsite() = list("hatched").forEach { case ->
        val columns = case["columns"].jsonArray.map { it.jsonArray }.map { (x, wide, high) -> Column(x.real(), wide.real(), high.real()) }
        val drawn = hatched(case["id"].words(), columns, case["base"].real())
        listOf(case["outline"] to drawn.outline, case["strokes"] to drawn.strokes).forEach { (expected, lines) ->
            assertEquals(expected.jsonArray.size, lines.size)
            expected.jsonArray.zip(lines).forEach { (line, it) ->
                line.jsonArray.map { v -> v.real() }.zip(listOf(it.x0, it.y0, it.x1, it.y1)).forEach { (a, b) -> assertEquals("$line", a, b, 0.002f) }
            }
        }
    }

    @Test fun aLyingBookIsColouredLikeItsSpine() {
        val pile = pileOf(listOf(Book(id = 1, title = "Der Vorleser"), Book(id = 2, title = "Momo"))) { 10f }
        // Leather is darker than the colour of the book, cloth is not.
        assertEquals(lerpDark(bookColor("Der Vorleser"), LEATHER_DEPTH), pile.lying[0].look.colour)
        assertEquals(bookColor("Momo"), pile.lying[1].look.colour)
    }

    // ---- the calendar ----

    @Test fun aMonthHasARowForEveryWeekAndBeginsOnMonday() = list("weeks").forEach { case ->
        // Nought is a compartment without a day in the table.
        val expected = case["rows"].jsonArray.map { week -> week.jsonArray.map { it.whole().takeIf { day -> day > 0 } } }
        assertEquals("$case", expected, weeksOf(YearMonth.of(case["year"].whole(), case["month"].whole())))
    }

    @Test fun aCompartmentIsAsBrightAsMuchWasReadAndTheHolesHaveFourStrengths() {
        list("glow").forEach { assertEquals("$it", it["glow"].real(), glowOf(it["amount"].whole(), it["most"].whole()), 0.0002f) }
        list("strength").forEach { assertEquals("$it", it["strength"].whole(), strengthOf(it["amount"].whole(), it["most"].whole())) }
    }

    @Test fun everyDayOfTheYearHasItsHole() = list("holes").forEach { case ->
        val year = case["year"].whole()
        val first = LocalDate.of(year, 1, 1).toEpochDay()
        val days = mapOf(first to DaySummary(first, pages = 100), first + 40 to DaySummary(first + 40, minutes = 30), first + 41 to DaySummary(first + 41, finishedIds = setOf(1)))
        val holes = holesOf(year, days)
        assertEquals("$case", case["lead"].whole(), holes.lead)
        assertEquals("$case", case["days"].whole(), holes.strengths.size)
        assertEquals("$case", case["weeks"].whole(), holes.weeks)
        val last = holes.strengths.lastIndex
        assertEquals("$case", case["last"].jsonArray.map { it.whole() }, listOf(holes.column(last), holes.row(last)))
        // The best day is the brightest, and a day nobody knows an amount of stays dark.
        assertEquals(listOf(4, 2, 0), listOf(0, 40, 41).map { holes.strengths[it] })
        assertEquals(2, holes.readingDays)
    }

    @Test fun aMonthIsSummedUpForItsLabel() {
        val dune = Book(id = 1, title = "Dune", pageCount = 688, status = ReadingStatus.READING)
        val emma = Book(id = 2, title = "Emma", pageCount = 474, status = ReadingStatus.READ, readCount = 1, finishedOn = day("2026-12-05"))
        fun at(date: String, hour: Int) = LocalDate.parse(date).atTime(hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        // The way the database hands them out: the last one first.
        val sessions = listOf(
            ReadingSession(id = 4, bookId = 1, startedAt = at("2027-01-01", 9), startPage = 90, endPage = 200, minutes = 100f),
            ReadingSession(id = 3, bookId = 1, startedAt = at("2026-12-31", 9), startPage = 60, endPage = 90, minutes = 25f),
            ReadingSession(id = 2, bookId = 1, startedAt = at("2026-12-05", 21), startPage = 40, endPage = 60, minutes = 20f),
            ReadingSession(id = 1, bookId = 2, startedAt = at("2026-12-05", 9), startPage = 400, endPage = 474, minutes = 90f),
        )
        val days = Insights.days(listOf(dune, emma), sessions, ZoneOffset.UTC)
        val december = sumOf(YearMonth.of(2026, 12), days)
        assertEquals(124, december.pages)
        assertEquals(135, december.minutes)
        assertEquals(1, december.finished)
        assertEquals(94, december.most)
        // The book that was read last on a day stands in front, the other one looks out behind it.
        assertEquals(listOf("Dune", "Emma"), days.getValue(day("2026-12-05")).standing(mapOf(1L to dune, 2L to emma)).map { it.title })
        assertEquals(listOf("Emma"), days.getValue(day("2026-12-05")).standing(mapOf(2L to emma)).map { it.title })
        assertEquals(0, sumOf(YearMonth.of(2026, 11), days).most)
    }

    // ---- the ledger ----

    @Test fun theLedgerSetsThisYearBesideTheLast() = list("ledger").forEach { case ->
        fun year(number: Int, of: JsonElement) = YearStats(number, of["books"].whole(), of["pages"].whole(), of["minutes"].whole(), of["sessions"].whole(), List(12) { 0 }, List(12) { 0 })
        val stats = LibraryStats(
            totalBooks = 0, read = 0, reading = 0, unread = 0, wishlist = 0, abandoned = 0, averageRating = 0f, averageSpice = 0f, quotes = 0,
            currentStreak = case["streak"].whole(), bestStreak = case["record"].whole(), byFormat = emptyList(), byRating = List(5) { 0 }, topAuthors = emptyList(), topGenres = emptyList(),
            pagesByWeekday = List(7) { 0 }, thisYear = year(2026, case["now"]), lastYear = year(2025, case["before"]),
        )
        // As many days in a row last year as the case says, and the last of the year before and the first of this one, which are none of last year's.
        val streak = (0 until case["streakBefore"].whole()).map { day("2025-01-01") + it }
        val days = (streak + listOf(day("2024-12-30"), day("2024-12-31"), day("2026-01-01"))).toSet()
        val expected = case["lines"].jsonArray.map { it.jsonArray }.map { (line, now, before) -> Triple(line.words(), now.whole(), before.orNull { it.whole() }) }
        assertEquals("$case", expected, ledgerOf(stats, days).map { Triple(it.line.name, it.now, it.before) })
    }

    @Test fun theTimeLosesItsMinutesFromTenHoursOn() =
        list("hours").forEach { assertEquals("$it", it["hours"].whole() to it["left"].orNull { left -> left.whole() }, hoursOf(it["minutes"].whole())) }

    @Test fun aGoalIsCountedInStrokesOrIsABarOfPages() = list("goals").forEach { case ->
        val goal = Goal(kind = GoalKind.valueOf(case["kind"].words()), target = case["target"].whole(), startDay = 0, endDay = 0, repeat = GoalRepeat.YEARLY)
        val progress = GoalProgress(goal, start = 0, end = 364, done = case["done"].whole(), daysLeft = 5, timeFraction = 0.9f)
        assertEquals("$case", case["marks"].words(), progress.marks.name)
        assertEquals("$case", case["reached"].jsonPrimitive.boolean, progress.reached)
        assertEquals("$case", case["toGo"].orNull { it.whole() }, progress.toGo)
    }

    @Test fun aGoalWhoseTimeIsOverIsNotCheeredOn() = list("late").forEach { case ->
        val goal = Goal(kind = GoalKind.valueOf(case["kind"].words()), target = case["target"].whole(), startDay = 0, endDay = 364)
        val progress = GoalProgress(goal, start = 0, end = 364, done = case["done"].whole(), daysLeft = case["daysLeft"].whole(), timeFraction = 1f)
        assertEquals("$case", case["toGo"].orNull { it.whole() }, progress.toGo)
    }

    @Test fun largeNumbersHaveAGapBetweenTheThousands() =
        list("numbers").forEach { assertEquals(it["text"].words(), spaced(it["number"].whole()).replace('\u00A0', ' ')) }

    // ---- the pass ----

    @Test fun thePassHasFiveSealsForEveryKindAndTheReachedOnesAreGold() {
        assertEquals(list("rows").map { it.words() }, PassRows.map { it.name })
        // No kind is missing, and none is there twice.
        assertEquals(MilestoneCategory.entries.toSet(), PassRows.toSet())
        assertEquals(MilestoneCategory.entries.size, PassRows.size)
        list("seals").forEach { case ->
            val kind = MilestoneCategory.valueOf(case["kind"].words())
            val seals = Milestone(kind, case["value"].whole(), Milestones.tiers.getValue(kind)).seals()
            assertEquals("$case", case["seals"].jsonArray.map { it.jsonArray }.map { (tier, gold) -> tier.whole() to gold.jsonPrimitive.boolean }, seals.map { it.tier to it.gold })
        }
        // Whatever somebody has reached, the next one to reach is in the row.
        Milestones.tiers.forEach { (kind, tiers) ->
            (listOf(0) + tiers).forEach { value ->
                val milestone = Milestone(kind, value, tiers)
                val seals = milestone.seals()
                assertEquals("$kind $value", milestone.next, seals.firstOrNull { !it.gold }?.tier)
                assertEquals("$kind $value", 5, seals.size)
            }
        }
    }

    @Test fun theNumberOnASealStaysWithinItsRings() =
        list("sealSizes").forEach { assertEquals("$it", it["size"].real(), sealSize(it["text"].words()), 0f) }

    // ---- the drawers ----

    @Test fun theRowsOfTheCatalogueTakeTurns() {
        assertEquals(list("drawers").map { it.whole() }, List(list("drawers").size, ::rowPiece))
        assertEquals(ReadingStatus.entries.toSet() - ReadingStatus.READING, LibraryDrawers.toSet())
        // Two lists share a row, blank ones go on to the end of the screen, and there is always a row to put the first one in.
        assertEquals(listOf(1, 1, 1, 2, 5), listOf(0, 1, 2, 3, 9).map { ownRows(it, room = 0f, high = 87f) })
        assertEquals(listOf(4, 4, 5), listOf(0, 7, 9).map { ownRows(it, room = 300f, high = 87f) })
    }

    @Test fun theBookInHandStandsInFrontInTheBox() {
        fun book(id: Long, status: ReadingStatus, at: Long) = Book(id = id, title = "Band $id", status = status, updatedAt = at)
        val books = listOf(
            book(1, ReadingStatus.READING, 10), book(2, ReadingStatus.READ, 99), book(3, ReadingStatus.READING, 40), book(4, ReadingStatus.READING, 20), book(5, ReadingStatus.READING, 30),
        )
        assertEquals(listOf(3L, 5L, 4L), inTheBox(books).map { it.id })
        assertTrue(inTheBox(emptyList()).isEmpty())
        // The shelf goes on with the same one.
        assertEquals(books.filter { it.status == ReadingStatus.READING }.maxByOrNull { it.updatedAt }, inTheBox(books).first())
    }
}
