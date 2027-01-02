package ch.schmidtbit.shelfmark

import ch.schmidtbit.shelfmark.data.model.Book
import ch.schmidtbit.shelfmark.data.model.BookFormat
import ch.schmidtbit.shelfmark.data.model.Goal
import ch.schmidtbit.shelfmark.data.model.GoalKind
import ch.schmidtbit.shelfmark.data.model.GoalRepeat
import ch.schmidtbit.shelfmark.data.model.ReadingSession
import ch.schmidtbit.shelfmark.data.model.ReadingStatus
import ch.schmidtbit.shelfmark.data.model.withStatus
import ch.schmidtbit.shelfmark.data.stats.Diary
import ch.schmidtbit.shelfmark.data.stats.GoalMath
import ch.schmidtbit.shelfmark.data.stats.Insights
import ch.schmidtbit.shelfmark.data.stats.Milestones
import ch.schmidtbit.shelfmark.data.stats.StatsCalculator
import ch.schmidtbit.shelfmark.data.stats.WallClock
import ch.schmidtbit.shelfmark.ui.stats.toGo
import ch.schmidtbit.shelfmark.ui.stats.yearPageOf
import ch.schmidtbit.shelfmark.ui.untilMidnight
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the pages of the statistics count, all from one diary that is written once. */
class DiaryTest {
    private val zone = ZoneId.of("Europe/Zurich")
    private fun day(date: String) = LocalDate.parse(date).toEpochDay()
    private fun at(date: String, hour: Int = 20) = LocalDate.parse(date).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
    private fun read(id: Long, on: String, pages: Int = 300) = Book(id = id, title = "Band $id", authors = "Jane Austen", pageCount = pages, status = ReadingStatus.READ, readCount = 1, startedOn = day(on) - 9, finishedOn = day(on), currentPage = pages)

    /** A list that counts how often somebody goes through it. */
    private class Counted<T>(private val all: List<T>) : AbstractList<T>() {
        var passes = 0
        override val size get() = all.size
        override fun get(index: Int) = all[index]
        override fun iterator(): Iterator<T> { passes++; return all.iterator() }
    }

    @Test fun everythingOnThePageOfTheYearComesFromOnePassOverTheSessions() {
        val books = (1L..40).map { read(it, "2026-%02d-15".format(1 + it % 12)) }
        val sessions = Counted((1L..200).map { ReadingSession(id = it, bookId = 1 + it % 20, startedAt = at("2026-06-01") + it * 7_200_000, startPage = 0, endPage = 10, minutes = 20f) })
        val goals = GoalKind.entries.map { Goal(id = it.ordinal + 1L, kind = it, target = 100, startDay = 0, endDay = 0, repeat = GoalRepeat.YEARLY) }
        val page = yearPageOf(Diary(books, sessions, zone), 3, goals, LocalDate.parse("2026-12-26"))
        assertEquals(1, sessions.passes)
        // And it is all there.
        assertEquals(40, page.stats.thisYear.booksFinished)
        assertEquals(listOf(40, 2_000 + 20 * 300, 4_000), page.goals.map { it.done })
        assertEquals(40, page.piles.sumOf { it.books.size })
        assertEquals(200, page.stats.thisYear.sessions)
    }

    @Test fun aBookPutBackToUnreadCountsTheSameOnEveryPage() {
        val put = read(1, "2026-03-10").withStatus(ReadingStatus.NONE, day("2026-05-01"))
        val books = listOf(put, read(2, "2026-04-02", pages = 200))
        val diary = Diary(books, emptyList(), zone)
        val stats = StatsCalculator.compute(diary, 0, LocalDate.parse("2026-12-26"))
        val recap = Insights.recap(diary, emptyList(), LocalDate.parse("2026-01-01"), LocalDate.parse("2026-12-31"))
        assertEquals(2, stats.thisYear.booksFinished)
        assertEquals(500, stats.thisYear.pagesRead)
        assertEquals(stats.thisYear.booksFinished to stats.thisYear.pagesRead, recap.finished.size to recap.pages)
        val goal = Goal(kind = GoalKind.PAGES, target = 500, startDay = 0, endDay = 0, repeat = GoalRepeat.YEARLY)
        assertEquals(500, GoalMath.progress(goal, diary, LocalDate.parse("2026-12-26")).done)
        // Only what is still on that list is called read.
        assertEquals(1 to 1, stats.read to stats.unread)
    }

    @Test fun readingABookAgainTakesNothingFromTheYearItWasFinishedIn() {
        val today = LocalDate.parse("2026-12-22")
        val books = (1L..12).map { read(it, "2026-%02d-10".format(it)) }
        val again = books.map { if (it.id == 3L) it.withStatus(ReadingStatus.READING, today.toEpochDay()) else it }
        val goals = GoalKind.entries.map { Goal(id = it.ordinal + 1L, kind = it, target = 12, startDay = 0, endDay = 0, repeat = GoalRepeat.YEARLY) }
        val before = yearPageOf(Diary(books, emptyList(), zone), 0, goals, today)
        val after = yearPageOf(Diary(again, emptyList(), zone), 0, goals, today)
        assertEquals(before.stats.thisYear, after.stats.thisYear)
        assertEquals(before.ledger, after.ledger)
        assertEquals(before.goals, after.goals)
        assertTrue(after.goals.first().reached)
        assertEquals(before.piles.map { pile -> pile.books.map { it.id } }, after.piles.map { pile -> pile.books.map { it.id } })
        assertEquals(Milestones.timeline(books).map { it.day to it.tier }, Milestones.timeline(again).map { it.day to it.tier })
        // Also when it is read with the timer this time: these pages come to those of the first reading.
        val sessions = listOf(ReadingSession(id = 1, bookId = 3, startedAt = at("2026-12-26"), startPage = 0, endPage = 20, minutes = 30f), ReadingSession(id = 2, bookId = 3, startedAt = at("2027-01-03"), startPage = 20, endPage = 50, minutes = 40f))
        val timed = StatsCalculator.compute(Diary(again, sessions, zone), 0, LocalDate.parse("2027-01-06"))
        assertEquals(12 * 300 + 20 to 30, timed.lastYear.pagesRead to timed.thisYear.pagesRead)
        // Once it is finished again that is the day it was finished on.
        val twice = again.map { if (it.id == 3L) it.withStatus(ReadingStatus.READ, day("2027-01-05")) else it }
        assertEquals(1 to 11, StatsCalculator.compute(Diary(twice, emptyList(), zone), 0, LocalDate.parse("2027-01-06")).let { it.thisYear.booksFinished to it.lastYear.booksFinished })
    }

    @Test fun nobodyIsBehindBeforeADayIsOver() {
        val year = Goal(kind = GoalKind.BOOKS, target = 12, startDay = 0, endDay = 0, repeat = GoalRepeat.YEARLY)
        fun ahead(goal: Goal, on: String) = GoalMath.progress(goal, NOTHING, LocalDate.parse(on)).ahead
        assertTrue(ahead(year, "2027-01-01"))
        assertFalse(ahead(year, "2027-01-02"))
        for (repeat in listOf(GoalRepeat.DAILY, GoalRepeat.WEEKLY, GoalRepeat.MONTHLY)) {
            // A Monday, and the first of a month.
            assertTrue(repeat.name, ahead(year.copy(repeat = repeat, kind = GoalKind.PAGES, target = 30), "2027-02-01"))
        }
        assertTrue(ahead(year.copy(repeat = GoalRepeat.DAILY), "2027-02-17"))
        // The last day is still one to read on, and only after it all of the time has passed.
        val june = Goal(kind = GoalKind.BOOKS, target = 10, startDay = day("2027-06-01"), endDay = day("2027-06-30"))
        assertEquals(29f / 30, GoalMath.progress(june, NOTHING, LocalDate.parse("2027-06-30")).timeFraction)
        assertEquals(1f, GoalMath.progress(june, NOTHING, LocalDate.parse("2027-07-01")).timeFraction)
    }

    @Test fun aGoalThatBeginsLaterHasAllItsDaysStill() {
        val june = Goal(kind = GoalKind.BOOKS, target = 3, startDay = day("2027-06-01"), endDay = day("2027-06-30"))
        val before = GoalMath.progress(june.copy(target = 10), NOTHING, LocalDate.parse("2027-01-02"))
        assertFalse(before.begun)
        assertEquals(30, before.daysLeft)
        assertEquals(1f / 3, before.perDay!!, 0.0001f)
        // Nobody cheers before it has begun.
        assertNull(GoalMath.progress(june, NOTHING, LocalDate.parse("2027-05-31")).toGo)
        val first = GoalMath.progress(june, NOTHING, LocalDate.parse("2027-06-01"))
        assertTrue(first.begun)
        assertEquals(30 to 3, first.daysLeft to first.toGo)
        assertEquals(1, GoalMath.progress(june, NOTHING, LocalDate.parse("2027-06-30")).daysLeft)
    }

    @Test fun aSessionWithoutItsBookIsOneAllTheSame() {
        // The sessions can come from the database before the book they are about.
        val diary = Diary(listOf(read(1, "2026-03-10")), listOf(ReadingSession(id = 1, bookId = 99, startedAt = at("2026-03-12"), startPage = 0, endPage = 50, minutes = 30f)), zone)
        assertEquals(setOf(day("2026-03-10")), diary.days.keys)
        assertEquals(1, diary.year(2026).sessions)
        assertEquals(300 to 0, diary.year(2026).let { it.pagesRead to it.minutesRead })
    }

    @Test fun whatIsListenedToCountsAsTime() {
        val heard = Book(id = 1, title = "Momo", pageCount = 480, format = BookFormat.AUDIOBOOK, status = ReadingStatus.READ, readCount = 1, finishedOn = day("2026-02-01"))
        val untimed = ReadingSession(id = 1, bookId = 2, startedAt = at("2026-02-02"), startPage = 100, endPage = 145)
        val diary = Diary(listOf(heard, heard.copy(id = 2, status = ReadingStatus.READING, readCount = 0, finishedOn = null)), listOf(untimed), zone)
        assertEquals(0 to 525, diary.year(2026).let { it.pagesRead to it.minutesRead })
        assertEquals(525, diary.done(GoalKind.MINUTES, day("2026-02-01"), day("2026-02-02")))
    }

    /** The day and the hour of a session are those of the clock on the wall, also in the nights it is put forward or back, and however the sessions are sorted. */
    @Test fun theClockOnTheWallIsRightAllYear() {
        for (name in listOf("Europe/Zurich", "America/St_Johns", "Australia/Lord_Howe", "Asia/Kathmandu", "UTC")) {
            val here = ZoneId.of(name)
            val clock = WallClock(here)
            val first = Instant.parse("2025-12-31T00:00:00Z").epochSecond
            val moments = (0 until 400L * 24 * 2).map { first + it * 1_800 + (it % 3) - 1 }
            (moments + moments.shuffled(java.util.Random(7))).forEach { second ->
                val moment = Instant.ofEpochSecond(second)
                assertEquals("$name $moment", moment.atZone(here).toLocalDateTime().toEpochSecond(ZoneOffset.UTC), clock.at(second * 1_000 + 999))
            }
        }
        assertEquals(-3_600L * 24, WallClock(ZoneOffset.UTC).at(-3_600_000L * 24))
    }

    @Test fun theNextDayBeginsAtMidnightWhereTheReaderIs() {
        assertEquals(3_601_000L, untilMidnight(ZonedDateTime.parse("2026-12-31T23:00:00+01:00[Europe/Zurich]")))
        // The day the clock is put forward has 23 hours.
        assertEquals(23 * 3_600_000L + 1_000, untilMidnight(ZonedDateTime.parse("2027-03-28T00:00:00+01:00[Europe/Zurich]")))
    }

    private companion object {
        val NOTHING = Diary(emptyList(), emptyList())
    }
}
