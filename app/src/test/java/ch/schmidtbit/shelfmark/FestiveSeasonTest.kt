package ch.schmidtbit.shelfmark

import androidx.compose.ui.graphics.Color
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import ch.schmidtbit.shelfmark.ui.components.ANNOUNCED_S
import ch.schmidtbit.shelfmark.ui.components.BULB_GROUPS
import ch.schmidtbit.shelfmark.ui.components.bulbGroup
import ch.schmidtbit.shelfmark.ui.components.bulbLights
import ch.schmidtbit.shelfmark.ui.components.lampsCount
import ch.schmidtbit.shelfmark.ui.components.CONFETTI_DEEP_DP
import ch.schmidtbit.shelfmark.ui.components.confettiCount
import ch.schmidtbit.shelfmark.ui.components.confettiOf
import ch.schmidtbit.shelfmark.ui.components.FireworkPlan
import ch.schmidtbit.shelfmark.ui.components.LitRow
import ch.schmidtbit.shelfmark.ui.components.MAX_BURSTS
import ch.schmidtbit.shelfmark.ui.components.MIN_GAP_S
import ch.schmidtbit.shelfmark.ui.components.newYearColours
import ch.schmidtbit.shelfmark.ui.components.Shell
import ch.schmidtbit.shelfmark.ui.components.Standing
import ch.schmidtbit.shelfmark.ui.components.Stars
import ch.schmidtbit.shelfmark.ui.components.twinkle
import ch.schmidtbit.shelfmark.ui.components.TWINKLE_LEAST
import ch.schmidtbit.shelfmark.ui.components.widestGap
import ch.schmidtbit.shelfmark.util.FestiveGreeting
import ch.schmidtbit.shelfmark.util.FestivePhase
import ch.schmidtbit.shelfmark.util.FestiveSeason
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.hypot

/**
 * The festive season, against the table in supabase/samples/festive-season.json that the
 * website is tested against too (see "The festive season" in supabase/README.md), and the
 * fireworks and confetti of its New Year.
 */
class FestiveSeasonTest {
    private val table = Json.parseToJsonElement(File("../supabase/samples/festive-season.json").readText()).jsonObject

    @Test fun theFirstSundayOfAdventIsTheOneInTheTable() {
        val expected = table.getValue("firstAdvent").jsonObject
        assertTrue(expected.size >= 8)
        expected.forEach { (year, day) ->
            assertEquals(year, LocalDate.parse(day.jsonPrimitive.content), FestiveSeason.firstAdvent(year.toInt()))
        }
    }

    @Test fun everyDayOfTheTableIsInTheSeasonOrNotAndHasItsPhaseAndGreeting() {
        val cases = table.getValue("cases").jsonArray
        assertEquals(110, cases.size)
        val phases = HashSet<FestivePhase?>()
        cases.forEach { case ->
            val entry = case.jsonObject
            val day = LocalDate.parse(entry.getValue("day").jsonPrimitive.content)
            assertEquals("$day", entry.getValue("festive").jsonPrimitive.content.toBoolean(), FestiveSeason.contains(day))
            val phase = when (val name = entry.getValue("phase").takeIf { it != JsonNull }?.jsonPrimitive?.content) {
                null -> null
                "christmas" -> FestivePhase.CHRISTMAS
                "newYear" -> FestivePhase.NEW_YEAR
                "winter" -> FestivePhase.WINTER
                else -> error("A phase this test does not know: $name")
            }
            assertEquals("$day", phase, FestiveSeason.phase(day))
            phases += phase
            val greeting = entry.getValue("greeting").takeIf { it != JsonNull }?.jsonPrimitive?.content
            val expected = when (greeting) {
                null -> null
                "christmas" -> FestiveGreeting.CHRISTMAS
                "newYearsEve" -> FestiveGreeting.NEW_YEARS_EVE
                "newYear" -> FestiveGreeting.NEW_YEAR
                else -> error("A greeting this test does not know: $greeting")
            }
            assertEquals("$day", expected, FestiveSeason.greeting(day))
        }
        // Every phase is in the table, and days outside the season.
        assertEquals(FestivePhase.entries.toSet() + null, phases)
    }

    @Test fun theChristmasThingsArePutAwayOnThe27thAndTheNewYearHasTwoDays() {
        fun phase(year: Int, month: Int, day: Int) = FestiveSeason.phase(LocalDate.of(year, month, day))
        for (year in 2020..2040) {
            val first = FestiveSeason.firstAdvent(year)
            assertNull("$year", FestiveSeason.phase(first.minusDays(1)))
            // Christmas from the first Sunday of Advent, in November or December, to 26 December.
            var day = first
            while (day <= LocalDate.of(year, 12, 26)) {
                assertEquals("$day", FestivePhase.CHRISTMAS, FestiveSeason.phase(day))
                day = day.plusDays(1)
            }
            for (d in 27..30) assertEquals("$year-12-$d", FestivePhase.WINTER, phase(year, 12, d))
            assertEquals("$year", FestivePhase.NEW_YEAR, phase(year, 12, 31))
            assertEquals("$year", FestivePhase.NEW_YEAR, phase(year + 1, 1, 1))
            for (d in 2..6) assertEquals("${year + 1}-01-$d", FestivePhase.WINTER, phase(year + 1, 1, d))
            assertNull("$year", phase(year + 1, 1, 7))
        }
        // A day is in the season exactly when it has a phase.
        var day = LocalDate.of(2026, 1, 1)
        while (day.year < 2028) {
            assertEquals("$day", FestiveSeason.contains(day), FestiveSeason.phase(day) != null)
            day = day.plusDays(1)
        }
    }

    @Test fun theSeasonHasNoGapsAndEndsWithTheSixthOfJanuary() {
        // Every day from the first Sunday of Advent to 6 January, and none around them, for years beyond the table too.
        for (year in 2020..2040) {
            val first = FestiveSeason.firstAdvent(year)
            assertFalse("$year", FestiveSeason.contains(first.minusDays(1)))
            var day = first
            while (day <= LocalDate.of(year + 1, 1, 6)) {
                assertTrue("$day", FestiveSeason.contains(day))
                day = day.plusDays(1)
            }
            assertFalse("$day", FestiveSeason.contains(LocalDate.of(year + 1, 1, 7)))
            // Always a Sunday, between 27 November and 3 December.
            assertEquals(java.time.DayOfWeek.SUNDAY, first.dayOfWeek)
            assertTrue("$first", first >= LocalDate.of(year, 11, 27) && first <= LocalDate.of(year, 12, 3))
        }
    }

    // ---- the fireworks and the confetti of the New Year ----

    @Test fun theNewYearHasItsColours() {
        assertEquals(listOf(Color(0xFFF2C14E), Color(0xFFF08AA0), Color(0xFF6FD3C8), Color(0xFFE6E8F2)), newYearColours(dark = true))
        assertEquals(listOf(Color(0xFFC9962A), Color(0xFFD0607A), Color(0xFF2F9C93), Color(0xFF7D86A0)), newYearColours(dark = false))
    }

    @Test fun neverMoreThanThreeBurstsAndNeverTwoStartsWithinASecond() {
        for (seed in listOf(20818, 20819, 21183, 7)) {
            val plan = FireworkPlan(seed)
            val bursts = (0 until 400).map { plan[it] }
            bursts.zipWithNext().forEach { (a, b) -> assertTrue("$a $b", b.start - a.start >= MIN_GAP_S - 0.001f) }
            // Fewer than three flashes in any second, whatever comes together.
            bursts.forEach { a -> assertTrue(bursts.count { it.start >= a.start && it.start < a.start + 1f } < 3) }
            // A burst is announced before it begins, when the one that had its place before has long gone out.
            bursts.windowed(MAX_BURSTS + 1).forEach { four -> assertTrue(four.last().start - ANNOUNCED_S >= four.first().start + four.first().shell.burn) }
            bursts.forEach { a -> assertTrue(bursts.count { it.start <= a.start && a.start < it.start + it.shell.burn } <= MAX_BURSTS) }
            // All three kinds come, and a willow is never far.
            assertEquals(Shell.entries.toSet(), bursts.take(12).map { it.shell }.toSet())
            // The same fireworks whenever they are asked for.
            assertEquals(bursts, FireworkPlan(seed).let { again -> (0 until 400).map { again[it] } })
        }
        assertNotEquals(FireworkPlan(1)[5], FireworkPlan(2)[5])
    }

    @Test fun theFireworksTakeFewLineCalls() {
        // One call for every age of the trails and one for each that glows: whatever burns together, 36 at the most.
        for (seed in listOf(20818, 20819, 7)) {
            val plan = FireworkPlan(seed)
            (0 until 400).windowed(MAX_BURSTS).forEach { three -> assertTrue(three.sumOf { plan[it].shell.calls } <= 36) }
        }
        assertEquals(listOf(16, 6, 10), Shell.entries.map { it.calls })
    }

    @Test fun starsLeaveTheMiddleEvenlyAndGutterOut() {
        Shell.entries.forEach { shell ->
            val stars = Stars(shell, 5)
            assertEquals(shell.stars, stars.count)
            // Evenly to all sides: their mean is near the middle.
            assertTrue(abs(stars.vx.average()) < shell.speed * 0.05f && abs(stars.vy.average()) < shell.speed * 0.05f)
            (0 until stars.count).forEach { i ->
                assertTrue(hypot(stars.vx[i], stars.vy[i]) <= shell.speed * 1.001f)
                assertTrue(stars.burn[i] in shell.burn * 0.72f..shell.burn)
                assertTrue(stars.shows(i, 0.1f) && !stars.shows(i, stars.burn[i] + 0.01f))
            }
            // Near the end they flicker, not all at once.
            val late = (0 until stars.count).count { stars.shows(it, shell.burn * 0.6f) }
            assertTrue("$shell $late", late > stars.count / 3)
        }
    }

    @Test fun aBurstIsSeenWhereNothingStands() {
        val width = 411f
        val row = LitRow(listOf(Standing(32f, 34f, 150f), Standing(68f, 30f, 160f), Standing(240f, 40f, 150f), Standing(282f, 74f, 40f, kind = OrnamentKind.CAT)), width)
        val gap = widestGap(row, width)
        assertEquals(98f, gap.start, 0.01f)
        assertEquals(240f, gap.endInclusive, 0.01f)
        // Nothing but books: over the middle of them. Nothing at all: anywhere.
        assertEquals(width * 0.25f, widestGap(LitRow(List(10) { Standing(30f + it * 35.2f, 35f, 150f) }, width), width).start, 0.01f)
        assertEquals(28f, widestGap(null, width).start, 0.01f)
    }

    // ---- the fairy lights ----

    @Test fun theBulbsTwinkleSlowlyInTwoGroups() {
        for (group in 0 until BULB_GROUPS) {
            var before = twinkle(group, 0f)
            var least = 1f
            var most = 0f
            for (i in 1..6000) {
                val now = twinkle(group, i / 100f)
                // From dim to bright takes more than a second: nothing changes more than twice in one.
                assertTrue(abs(now - before) < 0.01f)
                least = minOf(least, now)
                most = maxOf(most, now)
                before = now
            }
            assertTrue(least >= TWINKLE_LEAST - 0.001f && most <= 1.001f && most - least > 0.5f)
        }
        // Never both at their brightest for long, and never both at their dimmest.
        assertTrue((0..6000).count { twinkle(0, it / 100f) > 0.9f && twinkle(1, it / 100f) > 0.9f } < 1200)
        // Every board has bulbs of both, mixed, and each board another way.
        for (number in 0..8) {
            val groups = (0 until 9).map { bulbGroup(number, it) }
            assertTrue(groups.count { it == 0 } in 3..6)
        }
        assertNotEquals((0 until 9).map { bulbGroup(0, it) }, (0 until 9).map { bulbGroup(1, it) })
        // Nine bulbs on a phone, 43 apart, and each gives light where it hangs.
        val lights = (0 until BULB_GROUPS).flatMap { bulbLights(0, it, 411f, 200f) }.sortedBy { it.x }
        assertEquals((0 until 9).map { 38f + it * 43f }, lights.map { it.x })
        assertTrue(lights.all { it.y == 211f && it.z == 9f && it.far == 24f && it.k == 1f })
        // In daylight as little as a candle.
        assertTrue(bulbLights(0, 0, 411f, 200f, lampsCount(wallDark = false, night = false)).all { it.k == 0.32f })
    }

    @Test fun confettiLiesOnEveryBoard() {
        // About twenty pieces for every 360 dp of board, never fewer than six.
        assertEquals(20, confettiCount(360f))
        assertEquals(40, confettiCount(720f))
        assertEquals(6, confettiCount(100f))
        assertEquals(6, confettiCount(0f))
        val boards = (0 until 60).map { number -> confettiOf(number, 371f) }
        boards.forEach { pieces ->
            assertEquals(21, pieces.size)
            // Six in ten are strips of paper, the others dots.
            assertEquals(13, pieces.count { it.strip })
            pieces.forEach { piece ->
                assertTrue("$piece", piece.along >= 0f && piece.along <= 371f)
                // On the board, behind its front edge and never at its very back.
                assertTrue("$piece", piece.deep >= 3f && piece.deep <= CONFETTI_DEEP_DP)
                assertTrue("$piece", if (piece.strip) piece.angle >= -40f && piece.angle <= 40f else piece.angle == 0f)
                assertTrue("$piece", piece.colour in 0..4)
            }
        }
        val all = boards.flatten()
        // Most of it lies in front, where it is seen, and every colour and white is there.
        assertTrue(all.count { it.deep < 30f } > all.size / 2)
        assertEquals((0..4).toSet(), all.map { it.colour }.toSet())
        // The same on every frame and every visit, and every board has its own.
        assertEquals(confettiOf(12345, 371f), confettiOf(12345, 371f))
        assertNotEquals(confettiOf(12345, 371f), confettiOf(12346, 371f))
    }
}
