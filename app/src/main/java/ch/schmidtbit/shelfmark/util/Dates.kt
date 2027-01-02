package ch.schmidtbit.shelfmark.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Reading dates are stored as epoch days so they are free of time zone surprises. */
object Dates {
    private const val DAY_MS = 86_400_000L

    fun today(): Long = LocalDate.now().toEpochDay()

    /** The day a moment (milliseconds since 1970) falls on where the reader is. */
    fun dayOf(millis: Long, zone: ZoneId = ZoneId.systemDefault()): Long = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().toEpochDay()

    /**
     * The language of the app's own texts, for the names of days and months and for the order a date is written in. On a [phone] in French the texts are English, and "12 janv. 2027" would stand in
     * the middle of them. Where the phone speaks German or English it keeps its own way, the Swiss or the American one, say. The website does the same.
     */
    fun locale(phone: Locale = Locale.getDefault()): Locale = if (phone.language == "de" || phone.language == "en") phone else Locale.UK

    fun format(epochDay: Long?, locale: Locale = locale()): String =
        epochDay?.let {
            LocalDate.ofEpochDay(it).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
        } ?: ""

    fun toUtcMillis(epochDay: Long): Long = epochDay * DAY_MS

    fun fromUtcMillis(millis: Long): Long = Math.floorDiv(millis, DAY_MS)

    fun yearOf(epochDay: Long): Int = LocalDate.ofEpochDay(epochDay).year
}
