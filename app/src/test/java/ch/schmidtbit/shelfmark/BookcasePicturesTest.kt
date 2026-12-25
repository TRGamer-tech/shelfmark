package ch.schmidtbit.shelfmark

import android.app.Application
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import ch.schmidtbit.shelfmark.data.repo.CustomTheme
import ch.schmidtbit.shelfmark.ui.components.AWAY_BACKING
import ch.schmidtbit.shelfmark.ui.components.CAST_ALPHA
import ch.schmidtbit.shelfmark.ui.components.COMPARTMENT_DARKEST
import ch.schmidtbit.shelfmark.ui.components.GRAIN_MEAN
import ch.schmidtbit.shelfmark.ui.components.WoodGrain
import ch.schmidtbit.shelfmark.ui.components.awayBacking
import ch.schmidtbit.shelfmark.ui.components.plateAlpha
import ch.schmidtbit.shelfmark.ui.components.LampColour
import ch.schmidtbit.shelfmark.ui.components.PLATE_ALPHA
import ch.schmidtbit.shelfmark.ui.components.OrnamentShades
import ch.schmidtbit.shelfmark.ui.components.WallTiles
import ch.schmidtbit.shelfmark.ui.components.lampStrength
import ch.schmidtbit.shelfmark.ui.components.ornamentSize
import ch.schmidtbit.shelfmark.ui.components.plateInk
import ch.schmidtbit.shelfmark.ui.components.wallExtremes
import ch.schmidtbit.shelfmark.ui.components.wallVeil
import ch.schmidtbit.shelfmark.ui.theme.ThemePreset
import ch.schmidtbit.shelfmark.ui.theme.ThemePresets
import ch.schmidtbit.shelfmark.ui.theme.Wall
import ch.schmidtbit.shelfmark.ui.theme.schemeOf
import ch.schmidtbit.shelfmark.ui.theme.toPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.pow

/** The pictures the bookcase is drawn with: the painted walls, the grain of its wood and the shadows of the ornaments. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class BookcasePicturesTest {
    private val resources = ApplicationProvider.getApplicationContext<Application>().resources

    @Test fun theWallThatHangsIsDecodedOnceAndKept() {
        // One tile of 1024 by 1024 for each of the ten walls.
        Wall.entries.forEach { wall ->
            val tile = WallTiles.get(resources, wall)
            assertEquals(wall.key, 1024, tile.width)
            assertEquals(wall.key, 1024, tile.height)
        }
        val light = WallTiles.get(resources, Wall.SAGE)
        val dark = WallTiles.get(resources, Wall.FOREST)
        // The same picture every time it is asked for, and the one before it is kept as well.
        assertSame(light, WallTiles.get(resources, Wall.SAGE))
        assertSame(dark, WallTiles.get(resources, Wall.FOREST))
        assertNotSame(light, dark)
        // Two at the most: a third one lets the oldest go.
        WallTiles.get(resources, Wall.ROSE)
        assertNotSame(light, WallTiles.get(resources, Wall.SAGE))
        assertEquals(listOf(R.drawable.shelf_wall_sage, R.drawable.shelf_wall_forest), listOf(Wall.SAGE.picture, Wall.FOREST.picture))
    }

    @Test fun theGrainOfTheWoodIsAGreyMapThatAveragesAboutEightyFive() {
        val map = WoodGrain.along(resources)
        assertEquals(1024, map.width)
        assertEquals(512, map.height)
        assertSame(map, WoodGrain.along(resources))
        val pixels = IntArray(map.width * map.height).also { map.readPixels(it) }
        // Grey only (within the rounding of the picture's format), as the website multiplies it with the wood of the theme as well.
        assertTrue(pixels.all { kotlin.math.abs(((it shr 16) and 0xFF) - ((it shr 8) and 0xFF)) <= 2 && kotlin.math.abs(((it shr 8) and 0xFF) - (it and 0xFF)) <= 2 })
        assertEquals(GRAIN_MEAN, pixels.map { (it and 0xFF) / 255f }.average().toFloat(), 0.03f)
        // The upright grain is one line across the map, the same all the way up.
        val upright = WoodGrain.upright(resources)
        assertEquals(512, upright.width)
        assertEquals(1, upright.height)
    }

    @Test fun everyOrnamentThrowsASoftShadowAndStandsOnItsFoot() {
        val density = Density(2.625f)
        OrnamentKind.entries.forEach { kind ->
            val shade = OrnamentShades.of(kind, density)
            assertSame(kind.name, shade, OrnamentShades.of(kind, density))
            val width = ornamentSize(kind).first * density.density
            // It stands on the board somewhere within its own width, never on nothing.
            assertTrue(kind.name, shade.footLeft >= 0f && shade.footRight <= width + 1f && shade.footRight - shade.footLeft >= 2f * density.density)
            val pixels = IntArray(shade.image.width * shade.image.height)
            shade.image.readPixels(pixels)
            val alphas = pixels.map { (it ushr 24) / 255f }
            // As dark as a cast shadow is where it is deepest, black, and soft at its edge.
            assertEquals(kind.name, CAST_ALPHA, alphas.max(), 0.02f)
            assertTrue(kind.name, pixels.all { it and 0xFFFFFF == 0 })
            assertTrue(kind.name, alphas.count { it > 0.01f && it < CAST_ALPHA * 0.6f } > 50)
            // There is room around it for the blur, so nothing of it is cut off.
            val w = shade.image.width
            val h = shade.image.height
            val rim = (0 until w).flatMap { listOf(alphas[it], alphas[(h - 1) * w + it]) } + (0 until h).flatMap { listOf(alphas[it * w], alphas[it * w + w - 1]) }
            assertTrue(kind.name, rim.max() < 0.01f)
        }
    }

    @Test fun aCandleStandsOnItsDishAndAPlantOnThePotsFoot() {
        val density = Density(1f)
        val candle = OrnamentShades.of(OrnamentKind.CANDLE, density)
        assertEquals(22f * 0.06f, candle.footLeft, 1.5f)
        assertEquals(22f * 0.94f, candle.footRight, 1.5f)
        val plant = OrnamentShades.of(OrnamentKind.PLANT, density)
        // The foot of the pot is narrower than the plant.
        assertEquals(46f * 0.28f, plant.footLeft, 1.5f)
        assertEquals(46f * 0.72f, plant.footRight, 1.5f)
    }

    /** The 18 themes, and a dark and a light theme of one's own. */
    private val themes: List<ThemePreset> = ThemePresets + listOf(
        CustomTheme("moor", "Moor", 0xFF101510.toInt(), 0xFF1C241C.toInt(), 0xFF7BC47F.toInt(), 0xFFE8F0E8.toInt()).toPreset(),
        CustomTheme("day", "Tag", 0xFFFAF7F0.toInt(), 0xFFFFFFFF.toInt(), 0xFF1F7AC0.toInt(), 0xFF2A2622.toInt()).toPreset(),
    )

    @Test fun theDashesOfABookThatIsAwayCanBeSeenAnywhereOnEveryWall() {
        // On the strip of the page's colour under them, three to one at the least, as a line has to be:
        // in every theme on every wall, outside the bookcase and in the darkest corner of a compartment.
        themes.forEach { preset ->
            val scheme = schemeOf(preset)
            Wall.entries.forEach { wall ->
                val backing = awayBacking(scheme.background, scheme.onSurfaceVariant, wall, preset.dark)
                val worst = worstOnWall(preset, wall, scheme.onSurfaceVariant, backing)
                assertTrue("${preset.key} on ${wall.key}: $worst", worst >= 3f)
                // Only as much more of the page as it takes.
                assertTrue(backing >= AWAY_BACKING && backing < 1f)
            }
        }
    }

    @Test fun wordsOnTheWallCanBeReadOnTheirLabelsInEveryThemeOnEveryWall() {
        themes.forEach { preset ->
            val scheme = schemeOf(preset)
            Wall.entries.forEach { wall ->
                val plate = plateAlpha(scheme.background, scheme.onBackground, wall, preset.dark)
                val quiet = plateInk(scheme.onSurfaceVariant, scheme.onBackground, scheme.background, wall, preset.dark)
                val accent = plateInk(scheme.primary, scheme.onBackground, scheme.background, wall, preset.dark)
                // Headings, quiet words (counts, notes) and a button's words: 4.5 to 1 at the least on
                // every point of the wall, which is more than the 3 to 1 the large headings need.
                listOf("text" to scheme.onBackground, "quiet" to quiet, "accent" to accent).forEach { (what, ink) ->
                    val worst = worstOnWall(preset, wall, ink, plate)
                    assertTrue("${preset.key} on ${wall.key}, $what: $worst", worst >= 4.5f)
                }
                // A colour of the theme is only changed where it is not readable as it is.
                listOf(scheme.onSurfaceVariant to quiet, scheme.primary to accent).forEach { (own, used) ->
                    assertTrue("${preset.key} on ${wall.key}", own == used || worstOnWall(preset, wall, own, plate) < 4.5f)
                }
                assertTrue(plate >= PLATE_ALPHA && plate <= 1f)
            }
        }
    }

    @Test fun theDarkestAndTheLightestPointOfEachWallAreKnown() {
        Wall.entries.forEach { wall ->
            val pixels = pixelsOf(wall)
            val darkest = pixels.minBy { luminanceOf(it) }
            val lightest = pixels.maxBy { luminanceOf(it) }
            listOf(darkest, lightest).zip(wallExtremes(wall)).forEach { (pixel, known) ->
                val found = Color(pixel)
                assertEquals(wall.key, known.red, found.red, 2f / 255f)
                assertEquals(wall.key, known.green, found.green, 2f / 255f)
                assertEquals(wall.key, known.blue, found.blue, 2f / 255f)
            }
            // A light wall is light and a dark one dark, as the contract says.
            assertEquals(wall.key, wall.dark, pixels.map { luminanceOf(it) }.average() < 0.3)
        }
    }

    /** The colours of each wall, each one once: a few thousand instead of a million points. */
    private val colours = HashMap<Wall, IntArray>()

    private fun pixelsOf(wall: Wall): IntArray = colours.getOrPut(wall) {
        val tile = WallTiles.get(resources, wall)
        IntArray(tile.width * tile.height).also { tile.readPixels(it) }.map { it or (0xFF shl 24) }.distinct().toIntArray()
    }

    private fun light(value: Float) = if (value <= 0.04045f) value / 12.92f else ((value + 0.055f) / 1.055f).pow(2.4f)

    private fun luminanceOf(pixel: Int) =
        0.2126f * light(((pixel shr 16) and 0xFF) / 255f) + 0.7152f * light(((pixel shr 8) and 0xFF) / 255f) + 0.0722f * light((pixel and 0xFF) / 255f)

    /**
     * The worst contrast of [ink] anywhere on [wall] behind [preset]: on every point of its picture,
     * under the veil of the page's colour, in the light of the lamp and out of it, outside the
     * bookcase and in the darkest corner of a compartment, with [overlay] of the page's colour on
     * top (a label, or the strip under dashes), mixed as the screen mixes.
     */
    private fun worstOnWall(preset: ThemePreset, wall: Wall, ink: Color, overlay: Float): Float {
        val page = schemeOf(preset).background
        val pixels = pixelsOf(wall)
        val line = ink.luminance()
        var lowest = Float.MAX_VALUE
        for (lamp in listOf(0f, lampStrength(wall.dark))) for (dim in listOf(0f, COMPARTMENT_DARKEST / 2f, COMPARTMENT_DARKEST)) {
            fun channel(pageValue: Float, lampValue: Float) = FloatArray(256) { v ->
                var c = v / 255f
                c += (pageValue - c) * wallVeil(preset.dark, wall.dark)
                c += (lampValue - c) * lamp
                c *= 1f - dim
                c += (pageValue - c) * overlay
                light(c)
            }
            val r = channel(page.red, LampColour.red)
            val g = channel(page.green, LampColour.green)
            val b = channel(page.blue, LampColour.blue)
            for (pixel in pixels) {
                val ground = 0.2126f * r[(pixel shr 16) and 0xFF] + 0.7152f * g[(pixel shr 8) and 0xFF] + 0.0722f * b[pixel and 0xFF]
                lowest = minOf(lowest, (maxOf(line, ground) + 0.05f) / (minOf(line, ground) + 0.05f))
            }
        }
        return lowest
    }
}
