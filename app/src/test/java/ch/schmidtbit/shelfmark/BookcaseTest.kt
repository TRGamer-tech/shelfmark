package ch.schmidtbit.shelfmark

import androidx.compose.ui.graphics.luminance
import ch.schmidtbit.shelfmark.data.model.BookFormat
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import ch.schmidtbit.shelfmark.ui.components.BOARD_FRONT_DP
import ch.schmidtbit.shelfmark.ui.components.BOARD_INSET_DP
import ch.schmidtbit.shelfmark.ui.components.bookColor
import ch.schmidtbit.shelfmark.ui.components.BookColors
import ch.schmidtbit.shelfmark.ui.components.CASE_MARGIN_DP
import ch.schmidtbit.shelfmark.ui.components.contentColorOn
import ch.schmidtbit.shelfmark.ui.components.contrast
import ch.schmidtbit.shelfmark.ui.components.CREASE_ALPHA
import ch.schmidtbit.shelfmark.ui.components.creaseBetween
import ch.schmidtbit.shelfmark.ui.components.CROWN_DP
import ch.schmidtbit.shelfmark.ui.components.CROWN_OVERHANG_DP
import ch.schmidtbit.shelfmark.ui.components.EYE_AT
import ch.schmidtbit.shelfmark.ui.components.FoilStops
import ch.schmidtbit.shelfmark.ui.components.GOLD_CONTRAST
import ch.schmidtbit.shelfmark.ui.components.HEADROOM_DP
import ch.schmidtbit.shelfmark.ui.components.JACKET_HEAD
import ch.schmidtbit.shelfmark.ui.components.JACKET_HEAD_FROM
import ch.schmidtbit.shelfmark.ui.components.JACKET_TAIL
import ch.schmidtbit.shelfmark.ui.components.JACKET_TAIL_FROM
import ch.schmidtbit.shelfmark.ui.components.Lean
import ch.schmidtbit.shelfmark.ui.components.LeatherGold
import ch.schmidtbit.shelfmark.ui.components.lerpDark
import ch.schmidtbit.shelfmark.ui.components.litCovers
import ch.schmidtbit.shelfmark.ui.components.litRow
import ch.schmidtbit.shelfmark.ui.components.NAME_FOOT_DP
import ch.schmidtbit.shelfmark.ui.components.NAME_MIN_WIDTH_DP
import ch.schmidtbit.shelfmark.ui.components.onWall
import ch.schmidtbit.shelfmark.ui.components.PANEL_DP
import ch.schmidtbit.shelfmark.ui.components.PLINTH_DARK
import ch.schmidtbit.shelfmark.ui.components.PLINTH_DP
import ch.schmidtbit.shelfmark.ui.components.PLINTH_SET_BACK_DP
import ch.schmidtbit.shelfmark.ui.components.RaisedBands
import ch.schmidtbit.shelfmark.ui.components.ROW_INSET_DP
import ch.schmidtbit.shelfmark.ui.components.ROW_SPACING_DP
import ch.schmidtbit.shelfmark.ui.components.rowRoom
import ch.schmidtbit.shelfmark.ui.components.ShelfItem
import ch.schmidtbit.shelfmark.ui.components.ShelfThing
import ch.schmidtbit.shelfmark.ui.components.spineHeight
import ch.schmidtbit.shelfmark.ui.components.spineLook
import ch.schmidtbit.shelfmark.ui.components.spineMiddle
import ch.schmidtbit.shelfmark.ui.components.SpineStyle
import ch.schmidtbit.shelfmark.ui.components.spineStyleOf
import ch.schmidtbit.shelfmark.ui.components.spineWidth
import ch.schmidtbit.shelfmark.ui.components.STAND_DP
import ch.schmidtbit.shelfmark.ui.components.STILL_AT
import ch.schmidtbit.shelfmark.ui.components.surnameOf
import ch.schmidtbit.shelfmark.ui.components.UNDER_BOARD_DP
import ch.schmidtbit.shelfmark.ui.components.wrap
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.roundToInt

/** The bookcase of the library: what its spines are made of, how readable they are, its measures, its wood and its shadows. */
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

    @Test fun aTitleIsAsReadableOnEveryMaterialAsOnAPlainSpine() {
        // A plain spine has light ink on its own colour; no material makes a title harder to read than that,
        // where the highlight of its roundness is, and on a jacket on its printed bands as well.
        val worstPlain = BookColors.minOf { contrast(contentColorOn(it), spineMiddle(it)) }
        BookColors.forEach { colour ->
            SpineStyle.entries.forEach { style ->
                val look = spineLook(colour, style)
                listOfNotNull(spineMiddle(look.colour), look.band?.let(::spineMiddle)).forEach { behind ->
                    assertTrue("$style on $colour", contrast(look.ink, behind) >= worstPlain)
                }
            }
        }
    }

    @Test fun leatherAndClothHaveAGoldTitleWhereGoldIsEasyToRead() {
        // The darker half of the colours on leather, which is darker anyway; a few less on cloth.
        listOf(SpineStyle.LEATHER to 6, SpineStyle.CLOTH to BookColors.count { contrast(LeatherGold, spineMiddle(it)) >= GOLD_CONTRAST }).forEach { (style, expected) ->
            val gold = BookColors.map { spineLook(it, style) }.filter { it.ink == LeatherGold }
            assertEquals("$style", expected, gold.size)
            gold.forEach { assertTrue(contrast(LeatherGold, spineMiddle(it.colour)) >= GOLD_CONTRAST) }
            // The others keep the light ink.
            BookColors.map { it to spineLook(it, style) }.filter { it.second.ink != LeatherGold }.forEach { (colour, look) -> assertEquals(contentColorOn(colour), look.ink) }
        }
        // The foil is as light as that gold on average.
        assertEquals(LeatherGold.luminance(), FoilStops.map { it.luminance() }.average().toFloat(), 0.05f)
        // A leather spine is darker than before, so light ink reads better on it than it did.
        BookColors.forEach { colour -> assertTrue(contrast(contentColorOn(colour), spineMiddle(spineLook(colour, SpineStyle.LEATHER).colour)) > contrast(contentColorOn(colour), spineMiddle(colour))) }
    }

    @Test fun aJacketHasNoLabelButPrintedBandsInItsOwnColour() {
        BookColors.forEach { colour ->
            val look = spineLook(colour, SpineStyle.JACKET)
            // The title stands on the spine itself, in the ink any spine of that colour has.
            assertEquals(colour, look.colour)
            assertEquals(contentColorOn(colour), look.ink)
            // The bands are a deeper shade of it, so its light ink reads better there than elsewhere.
            assertEquals(lerpDark(colour, 0.26f), look.band)
            assertTrue(contrast(look.ink, look.band!!) > contrast(look.ink, colour))
        }
        // No other material has bands of its own.
        BookColors.forEach { colour -> listOf(SpineStyle.CLOTH, SpineStyle.LEATHER, SpineStyle.PAPERBACK).forEach { assertNull(spineLook(colour, it).band) } }
        // Two of the bands, 12 and 10 in a hundred of the spine's height, at its head and its foot.
        assertEquals(0.12f, JACKET_HEAD)
        assertEquals(0.10f, JACKET_TAIL)
        assertTrue(JACKET_HEAD_FROM + JACKET_HEAD < 0.5f && JACKET_TAIL_FROM > 0.5f && JACKET_TAIL_FROM + JACKET_TAIL <= 1f)
    }

    @Test fun theSurnameIsTheLastWordOfTheFirstAuthor() {
        assertEquals("Schlink", surnameOf("Bernhard Schlink"))
        assertEquals("Tolkien", surnameOf("J. R. R. Tolkien"))
        assertEquals("Pratchett", surnameOf("Terry Pratchett, Neil Gaiman"))
        assertEquals("Homer", surnameOf("  Homer "))
        assertNull(surnameOf(""))
        assertNull(surnameOf("  , Neil Gaiman"))
        // It ends 20 above the foot of a spine that is wide enough for it, clear of its bands.
        assertEquals(20f, NAME_FOOT_DP)
        assertEquals(18f, NAME_MIN_WIDTH_DP)
    }

    @Test fun theBookcaseHasTheMeasuresOfTheReference() {
        // A side 14 wide, 6 from the edge of the screen; the opening and the boards between the two.
        assertEquals(listOf(6f, 14f, 20f, 16f), listOf(CASE_MARGIN_DP, PANEL_DP, BOARD_INSET_DP, BOARD_FRONT_DP))
        // The crown 12, reaching 4 beyond the sides; the plinth 22, set back 4 and darker.
        assertEquals(listOf(12f, 4f), listOf(CROWN_DP, CROWN_OVERHANG_DP))
        assertEquals(listOf(22f, 4f, 0.25f), listOf(PLINTH_DP, PLINTH_SET_BACK_DP, PLINTH_DARK))
        // A row begins 32 from the edge of the screen, its things 2 apart, 20 free above the tallest under a board.
        assertEquals(32f, ROW_INSET_DP)
        assertEquals(412f - 64f, rowRoom(412f))
        assertEquals(20f, HEADROOM_DP + UNDER_BOARD_DP)
        assertEquals(16f, STAND_DP)
        assertEquals(2f, ROW_SPACING_DP)
        assertEquals(0.42f, CREASE_ALPHA)
        // The eye is 0.30 down the visible height; standing still every board is as if at 0.62 of it.
        assertEquals(listOf(0.30f, 0.62f), listOf(EYE_AT, STILL_AT))
        assertEquals(listOf(0.10f, 0.30f, 0.70f, 0.90f), RaisedBands.toList())
    }

    @Test fun aRowOfThingsStandsWhereLightThinksItDoes() {
        val books = listOf(
            ShelfThing.Spine(ShelfItem(1, "Emma", "Jane Austen", null, pageCount = 474)),
            ShelfThing.Deco(OrnamentKind.CANDLE),
            ShelfThing.Cover(ShelfItem(2, "Dune", "Frank Herbert", null, pageCount = 688, faceOut = true)),
            ShelfThing.Spine(ShelfItem(3, "Momo", "Michael Ende", null, away = "Verliehen an Bo")),
            ShelfThing.Spine(ShelfItem(4, "Faust", "Goethe", null)),
        )
        val density = 2.625f
        val row = litRow(books, Lean(6f, 15f), 411f, density)
        // From the first at 32 on, each 2 further than the one before it ends, every place a whole pixel.
        assertEquals(32f, row.items.first().x)
        row.items.zipWithNext().dropLast(1).forEach { (a, b) -> assertEquals(a.right + 5 / density, b.x, 0.001f) }
        row.items.forEach { assertEquals(0f, (it.x * density) - (it.x * density).roundToInt(), 0.001f) }
        // The last leans, and its foot stands out.
        assertEquals(listOf(0f, 0f, 0f, 0f, 6f), row.items.map { it.lean })
        assertTrue(row.items[4].x > row.items[3].right + 15f)
        assertEquals(listOf(1), row.lit)
        assertTrue(row.flame(1))
        assertEquals(listOf(false, false, false, true, false), row.items.map { it.away })
        // A book is 97 deep, one that shows its cover as deep as it is thick.
        assertEquals(97f, row.items[0].deep)
        assertEquals(spineWidth(688), row.items[2].deep)
        // Nothing else but a spine has words for the light to find.
        assertEquals(listOf(true, false, false, true, true), row.items.map { it.spine != null })
        // In the covers view they stand in columns 12 apart, 36 from the edge.
        val covers = litCovers(listOf("Emma", "Heidi").map { ShelfItem(5, it, "", null) }, 3, 411f)
        assertEquals(listOf(36f, 36f + 105f + 12f), covers.items.map { it.x })
        assertEquals(157.5f, covers.items[0].h, 0.001f)
    }

    @Test fun theWallRepeatsAndSnowGoesRoundWithIt() {
        // The picture repeats, so a move is kept within one tile; something on the wall goes round.
        assertEquals(20f, wrap(-300f, 320f))
        assertEquals(5f, wrap(645f, 320f))
        assertEquals(100f, onWall(100f, 0f, 800f, 10f))
        assertEquals(50f, onWall(100f, -50f, 800f, 10f))
        // Past the bottom it goes on out of sight by its reach, then it comes back above the top.
        assertEquals(805f, onWall(795f, 10f, 800f, 10f), 0.001f)
        assertEquals(-5f, onWall(805f, 10f, 800f, 10f), 0.001f)
    }

    @Test fun twoBooksThatTouchHaveACreaseAsHighAsTheLowerOne() {
        val tall = ShelfThing.Spine(ShelfItem(1, "Middlemarch", "George Eliot", null, format = BookFormat.HARDCOVER))
        val short = ShelfThing.Spine(ShelfItem(2, "Emma", "Jane Austen", null))
        val cover = ShelfThing.Cover(ShelfItem(3, "Dune", "Frank Herbert", null, faceOut = true))
        val plant = ShelfThing.Deco(OrnamentKind.PLANT)
        assertEquals(minOf(spineHeight("Middlemarch", BookFormat.HARDCOVER), spineHeight("Emma", BookFormat.UNKNOWN)), creaseBetween(tall, short))
        assertEquals(creaseBetween(tall, short), creaseBetween(short, tall))
        assertEquals(minOf(spineHeight("Dune", BookFormat.UNKNOWN), spineHeight("Emma", BookFormat.UNKNOWN)), creaseBetween(cover, short))
        // Next to an ornament, or first on the shelf, there is nothing to touch.
        assertEquals(0f, creaseBetween(plant, short))
        assertEquals(0f, creaseBetween(short, plant))
        assertEquals(0f, creaseBetween(null, short))
    }
}
