package ch.schmidtbit.shelfmark.util

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.temporal.TemporalAdjusters

/** The days that have a greeting of their own in the festive season. */
enum class FestiveGreeting { CHRISTMAS, NEW_YEARS_EVE, NEW_YEAR }

/**
 * The three phases of the festive season: Christmas with its lights and snow until 26 December,
 * the New Year with fireworks, confetti and snow on 31 December and 1 January, and winter with
 * snow alone on the days between and after.
 */
enum class FestivePhase { CHRISTMAS, NEW_YEAR, WINTER }

/**
 * The festive season (see "The festive season" in supabase/README.md): from the first Sunday
 * of Advent until 6 January, both included. It is decided from the reader's calendar day
 * whenever it is needed and nothing about it is stored, so on 7 January it is over by itself.
 * supabase/samples/festive-season.json holds the days both clients are tested against.
 */
object FestiveSeason {
    /** The first Sunday of Advent of [year]: the fourth Sunday before 25 December. */
    fun firstAdvent(year: Int): LocalDate =
        LocalDate.of(year, Month.DECEMBER, 24).with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY)).minusWeeks(3)

    fun contains(day: LocalDate): Boolean = when (day.month) {
        Month.JANUARY -> day.dayOfMonth <= 6
        Month.NOVEMBER, Month.DECEMBER -> !day.isBefore(firstAdvent(day.year))
        else -> false
    }

    /** The phase of the season [day] is in, or null for a day outside it. */
    fun phase(day: LocalDate): FestivePhase? = when {
        !contains(day) -> null
        day.month == Month.DECEMBER && day.dayOfMonth == 31 -> FestivePhase.NEW_YEAR
        day.month == Month.JANUARY && day.dayOfMonth == 1 -> FestivePhase.NEW_YEAR
        day.month == Month.JANUARY -> FestivePhase.WINTER
        day.month == Month.DECEMBER && day.dayOfMonth >= 27 -> FestivePhase.WINTER
        else -> FestivePhase.CHRISTMAS
    }

    /** The greeting of [day], or null for a day that is greeted as usual. */
    fun greeting(day: LocalDate): FestiveGreeting? = when {
        day.month == Month.DECEMBER && day.dayOfMonth in 24..26 -> FestiveGreeting.CHRISTMAS
        day.month == Month.DECEMBER && day.dayOfMonth == 31 -> FestiveGreeting.NEW_YEARS_EVE
        day.month == Month.JANUARY && day.dayOfMonth == 1 -> FestiveGreeting.NEW_YEAR
        else -> null
    }
}
