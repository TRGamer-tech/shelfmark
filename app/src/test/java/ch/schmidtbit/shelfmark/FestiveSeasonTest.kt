package ch.schmidtbit.shelfmark

import androidx.compose.ui.graphics.Color
import ch.schmidtbit.shelfmark.ui.components.BLOOM_S
import ch.schmidtbit.shelfmark.ui.components.BOARD_TOP_DP
import ch.schmidtbit.shelfmark.ui.components.BURST_MARGIN_DP
import ch.schmidtbit.shelfmark.ui.components.BURST_MAX_DP
import ch.schmidtbit.shelfmark.ui.components.BURST_MIN_DP
import ch.schmidtbit.shelfmark.ui.components.BURST_S
import ch.schmidtbit.shelfmark.ui.components.CONFETTI_OVERHANG_DP
import ch.schmidtbit.shelfmark.ui.components.FADE_S
import ch.schmidtbit.shelfmark.ui.components.FireworkTimes
import ch.schmidtbit.shelfmark.ui.components.HOLD_S
import ch.schmidtbit.shelfmark.ui.components.MAX_BURSTS
import ch.schmidtbit.shelfmark.ui.components.RAYS
import ch.schmidtbit.shelfmark.ui.components.StillBursts
import ch.schmidtbit.shelfmark.ui.components.WAIT_MAX_S
import ch.schmidtbit.shelfmark.ui.components.WAIT_MIN_S
import ch.schmidtbit.shelfmark.ui.components.burstLook
import ch.schmidtbit.shelfmark.ui.components.burstPeak
import ch.schmidtbit.shelfmark.ui.components.burstState
import ch.schmidtbit.shelfmark.ui.components.burstWait
import ch.schmidtbit.shelfmark.ui.components.burstWithin
import ch.schmidtbit.shelfmark.ui.components.confettiCount
import ch.schmidtbit.shelfmark.ui.components.confettiOf
import ch.schmidtbit.shelfmark.ui.components.fireworkSlots
import ch.schmidtbit.shelfmark.ui.components.newYearColours
import ch.schmidtbit.shelfmark.ui.components.stillBurstAlpha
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
import kotlin.math.PI
import kotlin.math.abs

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
        assertEquals(0.85f, burstPeak(dark = true))
        assertEquals(0.75f, burstPeak(dark = false))
    }

    @Test fun aPhoneHasThreeBurstsAtOnceAndAWideScreenFive() {
        assertEquals(3, fireworkSlots(320f))
        assertEquals(3, fireworkSlots(412f))
        assertEquals(3, fireworkSlots(599.5f))
        assertEquals(5, fireworkSlots(600f))
        assertEquals(5, fireworkSlots(1280f))
        assertEquals(5, MAX_BURSTS)
    }

    @Test fun aBurstBloomsHoldsAndFadesWhileItSinks() {
        assertEquals(2.9f, BURST_S, 0.0001f)
        assertNull(burstState(-0.01f))
        assertNull(burstState(BURST_S))
        // It begins at a quarter of its size and unseen, and grows as it lights up, easing out.
        burstState(0f)!!.let {
            assertEquals(0f, it.alpha, 0.001f)
            assertEquals(0.25f, it.scale, 0.001f)
        }
        burstState(BLOOM_S / 2f)!!.let { assertTrue("$it", it.alpha > 0.5f && it.alpha < 1f && it.scale > 0.6f && it.scale < 1f && it.fall == 0f) }
        // At its brightest it holds a moment, then fades over 1.6 seconds while it sinks.
        listOf(BLOOM_S, BLOOM_S + HOLD_S / 2f, BLOOM_S + HOLD_S - 0.001f).forEach { t ->
            burstState(t)!!.let { assertEquals(1f, it.alpha, 0.001f); assertEquals(1f, it.scale, 0.001f); assertEquals(0f, it.fall, 0.001f) }
        }
        burstState(BLOOM_S + HOLD_S + FADE_S / 2f)!!.let {
            assertEquals(0.5f, it.alpha, 0.001f)
            assertTrue("$it", it.fall > 0f && it.fall < 0.5f)
        }
        burstState(BURST_S - 0.001f)!!.let { assertTrue("$it", it.alpha < 0.01f && it.fall > 0.99f) }
        // It takes longer than half a second to light up or go out.
        assertTrue(burstState(0.5f)!!.alpha < 1f)
        assertTrue(burstState(BLOOM_S + HOLD_S + 0.5f)!!.alpha > 0f)
    }

    @Test fun neverMoreThanFiveBurstsAndNothingFlashes() {
        for (slots in listOf(3, 5)) {
            val times = FireworkTimes()
            val before = FloatArray(slots)
            var most = 0
            var t = 0f
            while (t < 600f) {
                var shown = 0
                for (slot in 0 until slots) {
                    val alpha = burstState(times.age(slot, t))?.alpha ?: 0f
                    if (alpha > 0f) shown++
                    // No burst changes faster than from dark to its brightest in half a second.
                    assertTrue("slot $slot at $t", abs(alpha - before[slot]) <= 0.01f / 0.5f + 0.0001f)
                    before[slot] = alpha
                }
                most = maxOf(most, shown)
                t += 0.01f
            }
            assertTrue(most <= slots && most <= MAX_BURSTS)
            // At some time all of them show together.
            assertEquals(slots, most)
        }
    }

    @Test fun everySlotWaitsAWhileBetweenItsBursts() {
        for (slot in 0 until MAX_BURSTS) {
            val waits = (0 until 200).map { burstWait(slot, it) }
            assertTrue(waits.all { it >= WAIT_MIN_S && it <= WAIT_MAX_S })
            // Different waits, from short to long, and the slots each on their own.
            assertTrue(waits.max() - waits.min() > 2.5f)
            if (slot > 0) assertNotEquals(waits, (0 until 200).map { burstWait(0, it) })
            // The first burst comes after its wait, not at once.
            val age = FireworkTimes().age(slot, 0f)
            assertTrue("$age", age <= -WAIT_MIN_S && age >= -WAIT_MAX_S)
        }
        // A clock that is asked again for an earlier moment answers as a new one would.
        val times = FireworkTimes()
        val late = times.age(1, 100f)
        assertEquals(FireworkTimes().age(1, 10f), times.age(1, 10f), 0.0001f)
        assertEquals(late, times.age(1, 100f), 0.0001f)
    }

    @Test fun burstsComeInTheirColoursAndSizesAwayFromTheEdges() {
        val looks = (0 until 5).flatMap { slot -> (0 until 400).map { burstLook(20818, slot, it) } }
        assertTrue(looks.all { it.radius >= BURST_MIN_DP && it.radius <= BURST_MAX_DP })
        assertTrue(looks.all { it.x >= 0f && it.x < 1f && it.y >= 0f && it.y < 1f })
        assertTrue(looks.all { it.turn >= 0f && it.turn < 2f * PI.toFloat() / RAYS })
        assertEquals(setOf(0, 1, 2, 3), looks.map { it.colour }.toSet())
        // Somewhere else on the wall every time, and each day its own.
        assertTrue(looks.map { it.x to it.y }.toSet().size > looks.size * 0.99)
        assertNotEquals(burstLook(20818, 0, 0), burstLook(20819, 0, 0))
        assertEquals(burstLook(20818, 2, 7), burstLook(20818, 2, 7))
        // The middle of a burst keeps 40 dp from the edges of the wall.
        assertEquals(BURST_MARGIN_DP, burstWithin(0f, 412f, BURST_MARGIN_DP), 0.001f)
        assertEquals(412f - BURST_MARGIN_DP, burstWithin(1f, 412f, BURST_MARGIN_DP), 0.001f)
        assertEquals(206f, burstWithin(0.5f, 412f, BURST_MARGIN_DP), 0.001f)
        // A wall too small for that has it in the middle.
        assertEquals(30f, burstWithin(0.9f, 60f, BURST_MARGIN_DP), 0.001f)
    }

    @Test fun withoutMovementFourBurstsStandStill() {
        assertEquals(listOf(0.18f to 0.12f, 0.72f to 0.22f, 0.42f to 0.55f, 0.86f to 0.70f), StillBursts.map { it.x to it.y })
        val colours = newYearColours(dark = true)
        assertEquals(listOf(Color(0xFFF2C14E), Color(0xFF6FD3C8), Color(0xFFF08AA0), Color(0xFFE6E8F2)), StillBursts.map { colours[it.colour] })
        assertTrue(StillBursts.all { it.radius == 36f && it.turn == 0f })
        assertEquals(0.55f, stillBurstAlpha(dark = true))
        assertEquals(0.45f, stillBurstAlpha(dark = false))
    }

    @Test fun confettiLiesOnTheTopOfEveryBoard() {
        // About fourteen pieces for every 360 dp of board, never fewer than six.
        assertEquals(14, confettiCount(360f))
        assertEquals(15, confettiCount(380f))
        assertEquals(28, confettiCount(720f))
        assertEquals(6, confettiCount(100f))
        assertEquals(6, confettiCount(0f))
        val boards = (0 until 60).map { row -> confettiOf("Am Lesen".hashCode() * 31 + row, 412f) }
        boards.forEach { pieces ->
            assertEquals(16, pieces.size)
            // Six in ten are strips of paper, the others dots.
            assertEquals(10, pieces.count { it.strip })
            pieces.forEach { piece ->
                assertTrue("$piece", piece.along >= 0f && piece.along <= 412f)
                // On the top face of the board, from just behind its back edge to at most 2 dp over its front edge.
                assertTrue("$piece", piece.down - piece.reach >= -0.3f - 0.0001f)
                assertTrue("$piece", piece.down + piece.reach <= BOARD_TOP_DP + CONFETTI_OVERHANG_DP + 0.0001f)
                assertTrue("$piece", if (piece.strip) piece.angle >= -40f && piece.angle <= 40f else piece.angle == 0f)
                assertTrue("$piece", piece.colour in 0..4)
            }
        }
        val all = boards.flatten()
        // Some of it reaches over the front edge, and every colour and white is there.
        assertTrue(all.any { it.down + it.reach > BOARD_TOP_DP + 1f })
        assertEquals((0..4).toSet(), all.map { it.colour }.toSet())
        // The same on every frame and every visit, and every board has its own.
        assertEquals(confettiOf(12345, 412f), confettiOf(12345, 412f))
        assertNotEquals(confettiOf(12345, 412f), confettiOf(12346, 412f))
    }
}
