package ch.schmidtbit.shelfmark.ui.paper

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import ch.schmidtbit.shelfmark.util.Dates
import java.time.LocalDate
import java.time.ZoneId

// What a date stamp says (tools/render/reference/PAGES.md, "Rubber stamps"). Its months are bands of rubber
// with three letters each. Android would write "Juni" or "Sept.", another version of it something else:
// so they are listed here, and the website has the same (tools/render/reference/paper-cases.json). The
// stamp itself makes capitals of them.

private val GermanMonths = listOf("Jan", "Feb", "Mär", "Apr", "Mai", "Jun", "Jul", "Aug", "Sep", "Okt", "Nov", "Dez")
private val EnglishMonths = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

/** The language the app speaks: German or, wherever it has no texts of its own, English. */
@Composable
@ReadOnlyComposable
fun appLanguage(): String = if (LocalConfiguration.current.locales[0]?.language == "de") "de" else "en"

private fun monthBand(month: Int, language: String): String = (if (language == "de") GermanMonths else EnglishMonths)[month - 1]

/** A day as it is stamped on a slip: "5. Dez. 2026", "5 Dec 2026". May is not cut short, so in German it has no point. */
fun stampDay(epochDay: Long, language: String): String {
    val day = LocalDate.ofEpochDay(epochDay)
    val month = monthBand(day.monthValue, language)
    if (language != "de") return "${day.dayOfMonth} $month ${day.year}"
    return "${day.dayOfMonth}. $month${if (month == "Mai") "" else "."} ${day.year}"
}

/** The month of a moment as it is stamped on a card: "Mai 2026", "Dec 2026". */
fun stampMonth(millis: Long, language: String, zone: ZoneId = ZoneId.systemDefault()): String {
    val day = LocalDate.ofEpochDay(Dates.dayOf(millis, zone))
    return "${monthBand(day.monthValue, language)} ${day.year}"
}

/** So many letters have room on a stamp. */
private const val ON_A_STAMP = 14

/** A name on a stamp, where there is no room for a long one: then its first word has to do, and of a double name the first half. */
fun nameOnStamp(name: String): String {
    val whole = name.trim()
    if (whole.length <= ON_A_STAMP) return whole
    val first = whole.split(Regex("\\s+")).first()
    return if (first.length <= ON_A_STAMP) first else first.substringBefore('-')
}
