package ch.schmidtbit.shelfmark

import ch.schmidtbit.shelfmark.util.FestiveGreeting
import ch.schmidtbit.shelfmark.util.FestiveSeason
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * The festive season, against the table in supabase/samples/festive-season.json that the
 * website is tested against too (see "The festive season" in supabase/README.md).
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

    @Test fun everyDayOfTheTableIsInTheSeasonOrNotAndHasItsGreeting() {
        val cases = table.getValue("cases").jsonArray
        assertEquals(104, cases.size)
        cases.forEach { case ->
            val entry = case.jsonObject
            val day = LocalDate.parse(entry.getValue("day").jsonPrimitive.content)
            assertEquals("$day", entry.getValue("festive").jsonPrimitive.content.toBoolean(), FestiveSeason.contains(day))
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
}
