package ch.schmidtbit.shelfmark

import android.app.Application
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntSize
import androidx.test.core.app.ApplicationProvider
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import ch.schmidtbit.shelfmark.data.repo.CustomTheme
import ch.schmidtbit.shelfmark.ui.components.AWAY_BACKING
import ch.schmidtbit.shelfmark.ui.components.OrnamentPictures
import ch.schmidtbit.shelfmark.ui.components.PLATE_ALPHA
import ch.schmidtbit.shelfmark.ui.components.Pass
import ch.schmidtbit.shelfmark.ui.components.WallTiles
import ch.schmidtbit.shelfmark.ui.components.awayBacking
import ch.schmidtbit.shelfmark.ui.components.contrast
import ch.schmidtbit.shelfmark.ui.components.mix
import ch.schmidtbit.shelfmark.ui.components.ornamentSpec
import ch.schmidtbit.shelfmark.ui.components.pixels
import ch.schmidtbit.shelfmark.ui.components.plateAlpha
import ch.schmidtbit.shelfmark.ui.components.plateInk
import ch.schmidtbit.shelfmark.ui.theme.ThemePreset
import ch.schmidtbit.shelfmark.ui.theme.ThemePresets
import ch.schmidtbit.shelfmark.ui.theme.Wall
import ch.schmidtbit.shelfmark.ui.theme.schemeOf
import ch.schmidtbit.shelfmark.ui.theme.toPreset
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.pow
import kotlin.math.roundToInt

/** The pictures the bookcase is drawn with: the walls and the ornaments, and that words on labels can be read in front of them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class BookcasePicturesTest {
    private val resources = ApplicationProvider.getApplicationContext<Application>().resources

    @Test fun theWallThatHangsIsDecodedOnceAndKept() {
        // One tile of 1024 by 1024 for each of the ten walls.
        Wall.entries.forEach { wall ->
            val tile = WallTiles.get(resources, wall.picture)
            assertEquals(wall.key, 1024, tile.width)
            assertEquals(wall.key, 1024, tile.height)
        }
        val light = WallTiles.get(resources, Wall.SAGE.picture)
        val dark = WallTiles.get(resources, Wall.FOREST.picture)
        // The same picture every time it is asked for, and the one before it is kept as well.
        assertSame(light, WallTiles.get(resources, Wall.SAGE.picture))
        assertSame(dark, WallTiles.get(resources, Wall.FOREST.picture))
        assertNotSame(light, dark)
        // Two at the most: a third one lets the oldest go.
        WallTiles.get(resources, Wall.ROSE.picture)
        assertNotSame(light, WallTiles.get(resources, Wall.SAGE.picture))
        assertEquals(listOf(R.drawable.shelf_wall_sage, R.drawable.shelf_wall_forest), listOf(Wall.SAGE.picture, Wall.FOREST.picture))
        // What draws a wall and what lights it know it by one description, whichever wall it is.
        Wall.entries.forEach { assertEquals(listOf(it.picture, R.drawable.shelf_wall_normal, 320f, it.dark, false), it.face.let { face -> listOf(face.picture, face.normal, face.tile, face.dark, face.open) }) }
    }

    @Test fun aLightWallIsLightAndADarkOneDark() = Wall.entries.forEach { wall ->
        val tile = WallTiles.get(resources, wall.picture)
        val pixels = IntArray(tile.width * tile.height).also { tile.readPixels(it) }
        val mean = (pixels.indices step 97).map { luminanceOf(pixels[it]) }.average()
        assertEquals(wall.key, wall.dark, mean < 0.3)
    }

    // ---- the ornaments ----

    private val table = Json.parseToJsonElement(File("../web/public/shelf/orn/ornaments.json").readText()).jsonObject

    private fun JsonElement.floats(key: String): List<Float> = jsonObject.getValue(key).jsonArray.map { it.jsonPrimitive.float }
    private fun JsonElement.point(key: String): Offset = floats(key).let { Offset(it[0], it[1]) }

    @Test fun theOrnamentsHaveTheMeasuresOfTheirPictures() {
        assertEquals(table.keys, OrnamentKind.entries.map { it.name.lowercase() }.toSet())
        OrnamentKind.entries.forEach { kind ->
            val name = kind.name
            val spec = ornamentSpec(kind)
            val entry = table.getValue(name.lowercase())
            assertEquals(name, entry.floats("box"), listOf(spec.width, spec.height))
            assertEquals(name, entry.point("at"), spec.at)
            assertEquals(name, entry.floats("size").let { Size(it[0], it[1]) }, spec.size)
            // The points that live, and the light of its own where it gives one.
            assertEquals(name, "self" in entry.jsonObject.getValue("passes").jsonArray.map { it.jsonPrimitive.content }, spec.own != null)
            if ("flame" in entry.jsonObject) assertEquals(name, entry.point("flame"), spec.flame)
            if ("bulb" in entry.jsonObject) assertEquals(name, entry.point("bulb"), spec.bulb)
            if ("steam" in entry.jsonObject) assertEquals(name, entry.point("steam"), spec.steam)
            val marks = entry.jsonObject["marks"]?.jsonObject ?: return@forEach
            marks["dial"]?.let { assertEquals(marks.point("dial") to marks.getValue("radius").jsonPrimitive.float, spec.dial to spec.radius) }
            marks["screen"]?.let { assertEquals(marks.point("screen"), spec.screen) }
            marks["cursor"]?.let { assertEquals(marks.floats("cursor"), spec.cursor.run { listOf(left, top, width, height) }.map { v -> (v * 100f).roundToInt() / 100f }) }
            marks["sand"]?.let { assertEquals(marks.floats("sand"), spec.sand!!.toList()) }
        }
    }

    @Test fun aPictureIsDecodedOnceAtTheSizeItIsDrawnAt() {
        OrnamentPictures.forget()
        val candle = OrnamentPictures.get(resources, OrnamentKind.CANDLE, Pass.ROOM, 2.625f)
        assertEquals(ornamentSpec(OrnamentKind.CANDLE).pixels(2.625f), IntSize(candle.width, candle.height))
        assertEquals(IntSize(60, 119), IntSize(candle.width, candle.height))
        assertSame(candle, OrnamentPictures.get(resources, OrnamentKind.CANDLE, Pass.ROOM, 2.625f))
        // Smaller for the list to choose from, and only what was asked for.
        assertEquals(36, OrnamentPictures.get(resources, OrnamentKind.CANDLE, Pass.ROOM, 1.575f).width)
        assertEquals(setOf(OrnamentKind.CANDLE to Pass.ROOM), OrnamentPictures.decoded.toSet())
        // Without a light in its row an ornament needs no more than its picture. At the New Year it needs all of them.
        OrnamentPictures.prepare(resources, setOf(OrnamentKind.CAT, OrnamentKind.LAMP), setOf(OrnamentKind.LAMP), night = false, 2f)
        assertEquals(setOf(Pass.ROOM), OrnamentPictures.decoded.filter { it.first == OrnamentKind.CAT }.map { it.second }.toSet())
        assertEquals(setOf(Pass.ROOM, Pass.SELF, Pass.LEFT, Pass.RIGHT), OrnamentPictures.decoded.filter { it.first == OrnamentKind.LAMP }.map { it.second }.toSet())
        OrnamentPictures.prepare(resources, setOf(OrnamentKind.CAT), emptySet(), night = true, 2f)
        assertEquals(setOf(Pass.ROOM, Pass.LEFT, Pass.RIGHT, Pass.BACK), OrnamentPictures.decoded.filter { it.first == OrnamentKind.CAT }.map { it.second }.toSet())
    }

    @Test fun glassLetsTheWallThrough() {
        // In the bulbs of the hourglass and in the glasses the picture is see-through, their frames are not.
        listOf(OrnamentKind.HOURGLASS, OrnamentKind.GLASSES).forEach { kind ->
            val picture = OrnamentPictures.get(resources, kind, Pass.ROOM, 4f)
            val alphas = IntArray(picture.width * picture.height).also { picture.readPixels(it) }.map { it ushr 24 }
            assertTrue(kind.name, alphas.count { it in 10..200 } > alphas.size / 20)
            assertTrue(kind.name, alphas.count { it > 240 } > alphas.size / 20)
        }
    }

    // ---- words in front of it ----

    /** The 18 themes, and a dark and a light theme of one's own. */
    private val themes: List<ThemePreset> = ThemePresets + listOf(
        CustomTheme("moor", "Moor", 0xFF101510.toInt(), 0xFF1C241C.toInt(), 0xFF7BC47F.toInt(), 0xFFE8F0E8.toInt()).toPreset(),
        CustomTheme("day", "Tag", 0xFFFAF7F0.toInt(), 0xFFFFFFFF.toInt(), 0xFF1F7AC0.toInt(), 0xFF2A2622.toInt()).toPreset(),
    )

    /** The worst contrast of [ink] on [overlay] of the page of [preset], whatever shade of grey is behind it: from midnight in a corner to right beside a flame. */
    private fun worst(preset: ThemePreset, ink: Color, overlay: Float): Float =
        (0..20).minOf { contrast(ink, mix(Color(it / 20f, it / 20f, it / 20f), schemeOf(preset).background, overlay)) }

    @Test fun theDashesOfABookThatIsAwayCanBeSeenInFrontOfEveryWallInEveryLight() = themes.forEach { preset ->
        // On the strip of the page's colour under them, three to one at the least, as a line has to be.
        val scheme = schemeOf(preset)
        val backing = awayBacking(scheme.background, scheme.onSurfaceVariant)
        val worst = worst(preset, scheme.onSurfaceVariant, backing)
        assertTrue("${preset.key}: $worst on $backing", worst >= 3f)
        // Only as much more of the page as it takes.
        assertTrue("${preset.key}: $backing", backing >= AWAY_BACKING && backing < 1f)
    }

    @Test fun wordsCanBeReadOnTheirLabelsInFrontOfEveryWallInEveryLight() = themes.forEach { preset ->
        val scheme = schemeOf(preset)
        val plate = plateAlpha(scheme.background, scheme.onBackground)
        val quiet = plateInk(scheme.onSurfaceVariant, scheme.onBackground, scheme.background)
        val accent = plateInk(scheme.primary, scheme.onBackground, scheme.background)
        // Headings, quiet words (counts, notes) and a button's words: 4.5 to 1 at the least, which is more than the 3 to 1 the large headings need.
        listOf("text" to scheme.onBackground, "quiet" to quiet, "accent" to accent).forEach { (what, ink) ->
            val worst = worst(preset, ink, plate)
            assertTrue("${preset.key}, $what: $worst", worst >= 4.5f)
        }
        // A colour of the theme is only changed where it is not readable as it is.
        listOf(scheme.onSurfaceVariant to quiet, scheme.primary to accent).forEach { (own, used) ->
            assertTrue(preset.key, own == used || worst(preset, own, plate) < 4.6f)
        }
        assertTrue("${preset.key}: $plate", plate >= PLATE_ALPHA && plate <= 1f)
    }

    private fun light(value: Float) = if (value <= 0.04045f) value / 12.92f else ((value + 0.055f) / 1.055f).pow(2.4f)

    private fun luminanceOf(pixel: Int) =
        0.2126f * light(((pixel shr 16) and 0xFF) / 255f) + 0.7152f * light(((pixel shr 8) and 0xFF) / 255f) + 0.0722f * light((pixel and 0xFF) / 255f)
}
