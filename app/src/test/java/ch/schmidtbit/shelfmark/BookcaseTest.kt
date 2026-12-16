package ch.schmidtbit.shelfmark

import androidx.compose.ui.graphics.luminance
import ch.schmidtbit.shelfmark.ui.components.BOARD_DP
import ch.schmidtbit.shelfmark.ui.components.BOARD_FRONT_DP
import ch.schmidtbit.shelfmark.ui.components.BookColors
import ch.schmidtbit.shelfmark.ui.components.CAST_ALPHA
import ch.schmidtbit.shelfmark.ui.components.CAST_LAYER_ALPHA
import ch.schmidtbit.shelfmark.ui.components.GOLD_CONTRAST
import ch.schmidtbit.shelfmark.ui.components.LeatherGold
import ch.schmidtbit.shelfmark.ui.components.SpineStyle
import ch.schmidtbit.shelfmark.ui.components.bookColor
import ch.schmidtbit.shelfmark.ui.components.contentColorOn
import ch.schmidtbit.shelfmark.ui.components.contrast
import ch.schmidtbit.shelfmark.ui.components.spineLook
import ch.schmidtbit.shelfmark.ui.components.spineMiddle
import ch.schmidtbit.shelfmark.ui.components.spineStyleOf
import ch.schmidtbit.shelfmark.ui.components.woodGrain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.pow

/** The bookcase of the spine view: what its spines are made of, how readable they are, its wood and its shadows. */
class BookcaseTest {
    private val table = Json.parseToJsonElement(File("../supabase/samples/spine-styles.json").readText()).jsonObject

    @Test fun everySpineIsMadeOfWhatTheTableSays() {
        val cases = table.getValue("cases").jsonArray
        assertEquals(42, cases.size)
        cases.forEach { case ->
            val entry = case.jsonObject
            val title = entry.getValue("title").jsonPrimitive.content
            val style = entry.getValue("style").jsonPrimitive.content
            assertEquals("«$title»", style, spineStyleOf(title).name.lowercase())
        }
        // Every material is in the table, an empty title and one with an emoji too.
        assertEquals(SpineStyle.entries.map { it.name.lowercase() }.toSet(), cases.map { it.jsonObject.getValue("style").jsonPrimitive.content }.toSet())
    }

    @Test fun theMaterialsComeInTheirShares() {
        // Out of 20000 made-up titles: about 40 % cloth, 20 % leather, 25 % paperback and 15 % jacket.
        val counts = (0 until 20_000).groupingBy { spineStyleOf("Band $it") }.eachCount()
        val expected = mapOf(SpineStyle.CLOTH to 0.40, SpineStyle.LEATHER to 0.20, SpineStyle.PAPERBACK to 0.25, SpineStyle.JACKET to 0.15)
        expected.forEach { (style, share) -> assertEquals(style.name, share, counts.getValue(style) / 20_000.0, 0.02) }
    }

    @Test fun everyColourComesInEveryMaterial() {
        // The colour is the hash of the title modulo 12, the material comes from the mixed hash:
        // out of 200000 made-up titles every one of the 48 pairs turns up, none of them rarely.
        val pairs = (0 until 200_000).map { "Band $it" }.groupingBy { bookColor(it) to spineStyleOf(it) }.eachCount()
        assertEquals(BookColors.size * SpineStyle.entries.size, pairs.size)
        val shares = mapOf(SpineStyle.CLOTH to 0.40, SpineStyle.LEATHER to 0.20, SpineStyle.PAPERBACK to 0.25, SpineStyle.JACKET to 0.15)
        pairs.forEach { (pair, count) ->
            val expected = 200_000.0 / BookColors.size * shares.getValue(pair.second)
            assertTrue("$pair: $count of about ${expected.toInt()}", count > expected * 0.8)
        }
    }

    @Test fun aTitleIsAsReadableOnEveryMaterialAsItWasBefore() {
        // Before, every title was light ink on the plain colour of its spine.
        val worstBefore = BookColors.minOf { contrast(contentColorOn(it), spineMiddle(it)) }
        BookColors.forEach { colour ->
            SpineStyle.entries.forEach { style ->
                val look = spineLook(colour, style)
                val behind = look.label ?: spineMiddle(look.colour)
                assertTrue("$style on $colour", contrast(look.ink, behind) >= worstBefore)
            }
        }
    }

    @Test fun leatherHasAGoldTitleWhereGoldIsEasyToRead() {
        val gold = BookColors.map { spineLook(it, SpineStyle.LEATHER) }.filter { it.ink == LeatherGold }
        // The darker half of the colours: green, wine, navy, plum, petrol and aubergine.
        assertEquals(6, gold.size)
        gold.forEach { assertTrue(contrast(LeatherGold, spineMiddle(it.colour)) >= GOLD_CONTRAST) }
        // The others keep the light ink, on a darker spine than before, so it reads better than it did.
        BookColors.map { it to spineLook(it, SpineStyle.LEATHER) }.filter { it.second.ink != LeatherGold }.forEach { (colour, look) ->
            assertEquals(contentColorOn(colour), look.ink)
            assertTrue(contrast(look.ink, spineMiddle(look.colour)) > contrast(contentColorOn(colour), spineMiddle(colour)))
        }
    }

    @Test fun aJacketHasItsTitleOnALighterLabel() {
        BookColors.forEach { colour ->
            val look = spineLook(colour, SpineStyle.JACKET)
            val label = look.label!!
            assertTrue(label.luminance() > colour.luminance())
            assertEquals(colour, look.colour)
        }
    }

    @Test fun aBoardHasTheSameGrainEveryTimeAndAGrainOfItsOwn() {
        val one = woodGrain(seed = 42, length = 380f, thickness = BOARD_FRONT_DP)
        val again = woodGrain(seed = 42, length = 380f, thickness = BOARD_FRONT_DP)
        assertEquals(one.streaks, again.streaks)
        assertEquals(one.knots, again.knots)
        assertNotEquals(one.streaks, woodGrain(seed = 43, length = 380f, thickness = BOARD_FRONT_DP).streaks)
        // Thin streaks of different darkness and width, all of them on the board.
        assertTrue(one.streaks.size > 20)
        one.streaks.forEach {
            assertTrue(it.start >= 0f && it.end <= 380f && it.start < it.end)
            assertTrue(it.across in 0f..BOARD_FRONT_DP)
            assertTrue(it.width in 0.3f..1.1f)
        }
        assertTrue(one.streaks.map { it.alpha }.let { it.max() - it.min() } > 0.1f)
        assertTrue(one.streaks.map { it.width }.let { it.max() - it.min() } > 0.3f)
    }

    @Test fun nowAndThenABoardHasAKnot() {
        val boards = (0 until 200).map { woodGrain(seed = it, length = 380f, thickness = BOARD_FRONT_DP) }
        val knotty = boards.count { it.knots.isNotEmpty() }
        assertTrue("$knotty of 200", knotty in 40..160)
        boards.flatMap { it.knots }.forEach { assertTrue(it.along in 0f..380f && it.across in 0f..BOARD_FRONT_DP) }
    }

    @Test fun aBoardIsAsDeepAsBeforeWithItsTopFaceOnIt() {
        assertEquals(15f, BOARD_FRONT_DP)
        assertEquals(19f, BOARD_DP)
    }

    @Test fun theLayersOfACastShadowAddUpToItsStrength() {
        assertEquals(CAST_ALPHA, 1f - (1f - CAST_LAYER_ALPHA).pow(6), 0.0005f)
    }
}
