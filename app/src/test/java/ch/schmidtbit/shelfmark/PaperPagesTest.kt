package ch.schmidtbit.shelfmark

import ch.schmidtbit.shelfmark.data.model.Loan
import ch.schmidtbit.shelfmark.data.model.LoanState
import ch.schmidtbit.shelfmark.ui.components.bookColor
import ch.schmidtbit.shelfmark.ui.friends.SLIP_LINES
import ch.schmidtbit.shelfmark.ui.friends.dueSlip
import ch.schmidtbit.shelfmark.ui.paper.nameOnStamp
import ch.schmidtbit.shelfmark.ui.paper.stampDay
import ch.schmidtbit.shelfmark.ui.paper.stampMonth
import ch.schmidtbit.shelfmark.ui.quotes.Cutting
import ch.schmidtbit.shelfmark.ui.quotes.FLAG_OUT
import ch.schmidtbit.shelfmark.ui.quotes.LinesAround
import ch.schmidtbit.shelfmark.ui.quotes.cuttingOf
import ch.schmidtbit.shelfmark.ui.quotes.languageOf
import ch.schmidtbit.shelfmark.ui.quotes.linesAround
import ch.schmidtbit.shelfmark.ui.quotes.numberAtLeft
import java.io.File
import java.time.ZoneOffset
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.longOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the pages made of paper work out before anything is drawn: how a quote is cut out and lies on the desk, what
 * a date stamp says, and what stands on the due-date slip. Held against paper-cases.json, which was worked out by
 * other means than the code here and which the website is tested with, too.
 */
class PaperPagesTest {
    private val cases = Json.parseToJsonElement(File("../tools/render/reference/paper-cases.json").readText()).jsonObject

    private fun list(key: String) = cases.getValue(key).jsonArray
    private operator fun JsonElement.get(key: String): JsonElement = jsonObject.getValue(key)
    private fun JsonElement.whole(): Int = jsonPrimitive.int
    private fun JsonElement.id(): Long = jsonPrimitive.long
    private fun JsonElement.words(): String = jsonPrimitive.content

    @Test fun theWebsiteIsHeldAgainstTheSameCases() {
        val theirs = File("../web/test/fixtures/paper-cases.json").takeIf { it.exists() } ?: return
        assertEquals(theirs.readText(), File("../tools/render/reference/paper-cases.json").readText())
    }

    @Test fun aQuoteLiesWhereItsIdPutsItAndLeavesRoomForItsFlag() {
        for (case in list("cuttings")) assertEquals("$case", Cutting(case["left"].whole(), case["right"].whole(), case["flag"].whole()), cuttingOf(case["id"].id()))
        // Whatever the id: 318 to 326 wide on a screen of 360, and the flag stays on the screen.
        val widths = HashSet<Int>()
        for (id in 0L until 3000L) {
            val cutting = cuttingOf(id * 7919)
            widths += 360 - cutting.left - cutting.right
            assertTrue("$cutting", cutting.left >= 14 && cutting.right >= FLAG_OUT && cutting.flag in 34..58)
        }
        assertEquals(setOf(318, 320, 322, 324, 326), widths)
    }

    @Test fun theNumberOfAPageStandsAtTheOuterSideOfItsHead() {
        for (case in list("sides")) assertEquals("$case", case["side"].words() == "left", numberAtLeft(case["page"].whole()))
    }

    @Test fun theScissorsLeftTheSameWordsAroundEveryPassage() {
        for ((language, lines) in cases.getValue("around").jsonObject) assertEquals(LinesAround(lines["above"].words(), lines["below"].words()), linesAround(language))
        // The app has texts in two languages. In every other one it speaks English.
        assertEquals(linesAround("en"), linesAround("fr"))
    }

    @Test fun aBookSaysItsLanguageInManyWaysAndTheHyphensNeedOne() {
        for (case in list("languages")) {
            assertEquals("$case", case["is"].words(), languageOf(case["said"].words(), "de"))
            assertEquals("$case", case["is"].words(), languageOf(" ${case["said"].words()} ", "en"))
        }
        // Nothing, something else, and what is no language at all.
        for (said in listOf("", "Schweizerdeutsch", "?", "und", "de/en", "a b")) for (otherwise in listOf("de", "en")) assertEquals(said, otherwise, languageOf(said, otherwise))
        // Every code of three letters that is short for one of two, by whichever name.
        for ((said, code) in listOf("dut" to "nl", "nld" to "nl", "cze" to "cs", "ces" to "cs", "ita" to "it", "spa" to "es")) assertEquals(said, code, languageOf(said, "en"))
    }

    @Test fun aStampHasThreeLettersForAMonthAndSaysTheYearInFull() {
        for (case in list("stamps")) {
            val day = case["day"].id()
            assertEquals(case["de"].words(), stampDay(day, "de"))
            assertEquals(case["en"].words(), stampDay(day, "en"))
            val noon = day * 86_400_000 + 43_200_000
            assertEquals(case["monthDe"].words(), stampMonth(noon, "de", ZoneOffset.UTC))
            assertEquals(case["monthEn"].words(), stampMonth(noon, "en", ZoneOffset.UTC))
        }
    }

    @Test fun aStampHasRoomForAShortNameOnly() {
        assertEquals("Ivy", nameOnStamp(" Ivy "))
        assertEquals("Maria Magdalen", nameOnStamp("Maria Magdalen"))
        assertEquals("Annemarie", nameOnStamp("Annemarie Schwarzenbach"))
        assertEquals("Jean-Luc", nameOnStamp("Jean-Luc von Hohenlohe"))
        // The first word may be too long itself.
        assertEquals("Annamarie", nameOnStamp("Annamarie-Charlotte von Hohenlohe"))
    }

    @Test fun aFriendHasTheColourOfOneOfTheTwelveCloths() {
        for (case in list("bands")) assertEquals("$case", case["colour"].words(), "#%06X".format(bookColor(case["id"].words()).value.shr(32).toLong() and 0xFFFFFF))
    }

    private fun loanOf(case: JsonElement) = Loan(
        id = case["id"].words(), lender = case["role"].words() == "lender", peerId = "peer", peerName = case["peerName"].words(), bookId = 1,
        title = case["title"].words(), state = LoanState.of(case["state"].words())!!, dueOn = case["dueOn"].jsonPrimitive.longOrNull,
    )

    @Test fun theDueDateSlipHasTheBooksThatAreOutAndTheNextOneToGoBackFirst() {
        for (case in list("slips")) {
            val about = case["about"].words()
            val slip = dueSlip(case["loans"].jsonArray.map(::loanOf), today = case["today"].id())
            val expected = case["lines"].jsonArray.map { Triple(it["id"].words(), it["mine"].jsonPrimitive.boolean, it["late"].jsonPrimitive.boolean) }
            assertEquals(about, expected, slip.lines.map { Triple(it.loan.id, it.mine, it.late) })
            slip.lines.forEach { assertEquals(about, if (it.mine && it.loan.state == LoanState.GIVEN_BACK) null else it.loan.dueOn, it.due) }
            assertEquals(about, listOf("here", "away", "waiting").map { case[it].whole() }, listOf(slip.here, slip.away, slip.waiting))
            assertTrue(about, slip.lines.size <= SLIP_LINES)
        }
    }
}
