package ch.schmidtbit.shelfmark

import androidx.compose.ui.graphics.Color
import ch.schmidtbit.shelfmark.data.model.BookFormat
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import ch.schmidtbit.shelfmark.ui.components.BOARD_DP
import ch.schmidtbit.shelfmark.ui.components.BOARD_FRONT_DP
import ch.schmidtbit.shelfmark.ui.components.BOARD_TOP_DP
import ch.schmidtbit.shelfmark.ui.components.CASE_INSIDE_DP
import ch.schmidtbit.shelfmark.ui.components.CASE_MARGIN_DP
import ch.schmidtbit.shelfmark.ui.components.COMPARTMENT_DARKEST
import ch.schmidtbit.shelfmark.ui.components.COMPARTMENT_DIM
import ch.schmidtbit.shelfmark.ui.components.CREASE_ALPHA
import ch.schmidtbit.shelfmark.ui.components.CREASE_DP
import ch.schmidtbit.shelfmark.ui.components.CROWN_DP
import ch.schmidtbit.shelfmark.ui.components.CROWN_OVERHANG_DP
import ch.schmidtbit.shelfmark.ui.components.INNER_LIT
import ch.schmidtbit.shelfmark.ui.components.INNER_SHADE
import ch.schmidtbit.shelfmark.ui.components.INNER_SIDE_DP
import ch.schmidtbit.shelfmark.ui.components.JACKET_BAND_DEPTH
import ch.schmidtbit.shelfmark.ui.components.JACKET_HEAD
import ch.schmidtbit.shelfmark.ui.components.JACKET_HEAD_FROM
import ch.schmidtbit.shelfmark.ui.components.JACKET_TAIL
import ch.schmidtbit.shelfmark.ui.components.JACKET_TAIL_FROM
import ch.schmidtbit.shelfmark.ui.components.NAME_MIN_WIDTH_DP
import ch.schmidtbit.shelfmark.ui.components.NAME_SIZE
import ch.schmidtbit.shelfmark.ui.components.PANEL_DP
import ch.schmidtbit.shelfmark.ui.components.PLINTH_DARK
import ch.schmidtbit.shelfmark.ui.components.PLINTH_DP
import ch.schmidtbit.shelfmark.ui.components.PLINTH_SET_BACK_DP
import ch.schmidtbit.shelfmark.ui.components.SHADE_BOTTOM
import ch.schmidtbit.shelfmark.ui.components.SHADE_DP
import ch.schmidtbit.shelfmark.ui.components.SHADE_SIDE
import ch.schmidtbit.shelfmark.ui.components.SHADE_TOP
import ch.schmidtbit.shelfmark.ui.components.STAND_DP
import ch.schmidtbit.shelfmark.ui.components.ShelfItem
import ch.schmidtbit.shelfmark.ui.components.ShelfThing
import ch.schmidtbit.shelfmark.ui.components.UNDERSIDE_DP
import ch.schmidtbit.shelfmark.ui.components.FACE_NARROW_DP
import ch.schmidtbit.shelfmark.ui.components.FRONT_LIGHT
import ch.schmidtbit.shelfmark.ui.components.INNER_SIDE_BACK_DP
import ch.schmidtbit.shelfmark.ui.components.SHELF_SHADOW_ALPHA
import ch.schmidtbit.shelfmark.ui.components.SHELF_SHADOW_DP
import ch.schmidtbit.shelfmark.ui.components.STILL_TILT
import ch.schmidtbit.shelfmark.ui.components.TOP_FACE_MAX_DP
import ch.schmidtbit.shelfmark.ui.components.UNDERSIDE_SHADE
import ch.schmidtbit.shelfmark.ui.components.bookTopDp
import ch.schmidtbit.shelfmark.ui.components.onWall
import ch.schmidtbit.shelfmark.ui.components.tiltOf
import ch.schmidtbit.shelfmark.ui.components.topFaceDp
import ch.schmidtbit.shelfmark.ui.components.undersideDp
import ch.schmidtbit.shelfmark.ui.components.wallFollow
import ch.schmidtbit.shelfmark.ui.components.wrap
import ch.schmidtbit.shelfmark.ui.components.creaseBetween
import ch.schmidtbit.shelfmark.ui.components.lerpDark
import ch.schmidtbit.shelfmark.ui.components.lerpLight
import ch.schmidtbit.shelfmark.ui.components.rowRoom
import ch.schmidtbit.shelfmark.ui.components.spineHeight
import ch.schmidtbit.shelfmark.ui.components.surnameFoot
import ch.schmidtbit.shelfmark.ui.components.surnameOf
import ch.schmidtbit.shelfmark.ui.components.woodTone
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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.pow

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

    @Test fun aJacketHasNoLabelButPrintedBandsInItsOwnColour() {
        BookColors.forEach { colour ->
            val look = spineLook(colour, SpineStyle.JACKET)
            // The title stands on the spine itself, in the ink any spine of that colour has.
            assertEquals(colour, look.colour)
            assertEquals(contentColorOn(colour), look.ink)
            // The bands are a deeper or a lighter shade of it, whichever reads better with that ink.
            val band = look.band!!
            val deeper = lerpDark(colour, JACKET_BAND_DEPTH)
            val lighter = lerpLight(colour, JACKET_BAND_DEPTH)
            assertTrue(band == deeper || band == lighter)
            assertEquals(maxOf(contrast(look.ink, deeper), contrast(look.ink, lighter)), contrast(look.ink, band))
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
        // It stands above the tail band of each material, never on it, and 70 % of the title's size.
        assertEquals(0.7f, NAME_SIZE)
        assertEquals(18f, NAME_MIN_WIDTH_DP)
        val height = 160f
        assertTrue(surnameFoot(SpineStyle.CLOTH, height) < height - 12f)
        assertTrue(surnameFoot(SpineStyle.LEATHER, height) < height - 14.5f)
        assertTrue(surnameFoot(SpineStyle.PAPERBACK, height) < height - 17f)
        assertTrue(surnameFoot(SpineStyle.JACKET, height) < height * JACKET_TAIL_FROM)
    }

    @Test fun theBookcaseHasTheMeasuresOfTheBrief() {
        // A side panel 14 wide with an inner side of 6, 6 from the edge of the screen.
        assertEquals(6f, CASE_MARGIN_DP)
        assertEquals(14f, PANEL_DP)
        assertEquals(6f, INNER_SIDE_DP)
        assertEquals(26f, CASE_INSIDE_DP)
        // A board takes the room of its front, 16; its top face or its underside take theirs from the
        // compartments, which keep their height: 6 at the top of a compartment for the underside.
        assertEquals(16f, BOARD_FRONT_DP)
        assertEquals(16f, BOARD_DP)
        assertEquals(6f, UNDERSIDE_DP)
        assertEquals(12f, TOP_FACE_MAX_DP)
        assertEquals(6f, BOARD_TOP_DP)
        assertEquals(listOf(6f, 4f), listOf(INNER_SIDE_DP, INNER_SIDE_BACK_DP))
        // The crown 12, reaching 4 beyond the sides; the plinth 22, set back 4 and darker.
        assertEquals(12f, CROWN_DP)
        assertEquals(4f, CROWN_OVERHANG_DP)
        assertEquals(22f, PLINTH_DP)
        assertEquals(4f, PLINTH_SET_BACK_DP)
        assertEquals(0.25f, PLINTH_DARK)
        // Inside a compartment the wall is dimmer and darker towards the edges.
        assertEquals(0.12f, COMPARTMENT_DIM)
        assertEquals(24f, SHADE_DP)
        assertEquals(listOf(0.38f, 0.30f, 0.20f), listOf(SHADE_TOP, SHADE_SIDE, SHADE_BOTTOM))
        assertEquals(listOf(0.10f, 0.28f), listOf(INNER_LIT, INNER_SHADE))
        assertEquals(1f - 0.88f * 0.62f * 0.70f, COMPARTMENT_DARKEST, 0.0001f)
        // A row of books stands on the top line of its board's front and has the room between the panels.
        assertEquals(16f, STAND_DP)
        assertEquals(412f - 64f, rowRoom(412f))
        assertEquals(2f, CREASE_DP)
        assertEquals(0.30f, CREASE_ALPHA)
    }

    @Test fun aBoardIsSeenAsTheEyeSeesIt() {
        // d: how far the middle of a board's front is from the eye, in halves of the visible height.
        val eye = 1200f
        val half = 950f
        assertEquals(0f, tiltOf(eye, eye, half))
        assertEquals(0.5f, tiltOf(eye + half / 2f, eye, half), 0.0001f)
        assertEquals(-0.25f, tiltOf(eye - half / 4f, eye, half), 0.0001f)
        // Beyond the edges of what is seen it stays at its most.
        assertEquals(1f, tiltOf(eye + 3 * half, eye, half))
        assertEquals(-1f, tiltOf(eye - 3 * half, eye, half))
        // Below the eye a top face, 2 and up to 12 deep, and no underside.
        assertEquals(2f, topFaceDp(0f))
        assertEquals(7f, topFaceDp(0.5f))
        assertEquals(12f, topFaceDp(1f))
        assertEquals(0f, undersideDp(0.5f))
        // Above it an underside, 2 and up to 10 deep, and no top face.
        assertEquals(0f, topFaceDp(-0.5f))
        assertEquals(6f, undersideDp(-0.5f))
        assertEquals(10f, undersideDp(-1f))
        assertEquals(TOP_FACE_MAX_DP, (0..100).maxOf { topFaceDp(it / 100f) })
        // The tops of the books below the eye, up to 5; none above it.
        assertEquals(2.5f, bookTopDp(0.5f))
        assertEquals(5f, bookTopDp(1f))
        assertEquals(0f, bookTopDp(0f))
        assertEquals(0f, bookTopDp(-0.7f))
        // Without movement every board is seen as from a little above, and books show their tops at 2.5.
        assertEquals(0.5f, STILL_TILT)
        assertEquals(2.5f, bookTopDp(STILL_TILT))
        assertEquals(7f, topFaceDp(STILL_TILT))
        // The faces narrow by 4 at their back, the underside is in shade, and the light runs along the fronts.
        assertEquals(4f, FACE_NARROW_DP)
        assertEquals(0.35f, UNDERSIDE_SHADE)
        assertEquals(0.10f, FRONT_LIGHT)
        assertEquals(listOf(0.20f, 3f), listOf(SHELF_SHADOW_ALPHA, SHELF_SHADOW_DP))
    }

    @Test fun theWallFollowsTheShelvesALittleSlower() {
        assertEquals(0.9f, wallFollow(motion = true))
        assertEquals(1f, wallFollow(motion = false))
        // The picture repeats, so a move is kept within one tile; something on the wall goes round.
        assertEquals(20f, wrap(-300f, 320f))
        assertEquals(5f, wrap(645f, 320f))
        assertEquals(100f, onWall(100f, 0f, 800f, 10f))
        assertEquals(50f, onWall(100f, -50f, 800f, 10f))
        // Past the bottom it goes on out of sight by its reach, then it comes back above the top.
        assertEquals(805f, onWall(795f, 10f, 800f, 10f), 0.001f)
        assertEquals(-5f, onWall(805f, 10f, 800f, 10f), 0.001f)
    }

    @Test fun theWoodKeepsTheBrightnessOfTheTheme() {
        // The grain map is about 0.85 light on average, so the colour it is multiplied with is lifted by as much.
        val wood = Color(0xFFBF9264)
        val tone = woodTone(wood)
        assertEquals(wood.red / 0.85f, tone.red, 0.002f)
        assertEquals(wood.green / 0.85f, tone.green, 0.002f)
        assertEquals(wood.blue / 0.85f, tone.blue, 0.002f)
        assertEquals(1f, woodTone(Color(0xFFF8F0E0)).red)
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

    @Test fun theLayersOfACastShadowAddUpToItsStrength() {
        assertEquals(CAST_ALPHA, 1f - (1f - CAST_LAYER_ALPHA).pow(6), 0.0005f)
    }
}
