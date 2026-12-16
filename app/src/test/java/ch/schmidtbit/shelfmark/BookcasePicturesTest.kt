package ch.schmidtbit.shelfmark

import android.app.Application
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import ch.schmidtbit.shelfmark.ui.components.AWAY_BACKING
import ch.schmidtbit.shelfmark.ui.components.CAST_ALPHA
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
import ch.schmidtbit.shelfmark.ui.theme.schemeOf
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

/** The pictures the bookcase is drawn with: the painted wall and the shadows of the ornaments. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class BookcasePicturesTest {
    private val resources = ApplicationProvider.getApplicationContext<Application>().resources

    @Test fun eachWallIsDecodedOnceAndKept() {
        val light = WallTiles.get(resources, dark = false)
        val dark = WallTiles.get(resources, dark = true)
        // One tile of 1024 by 1024 each, the same picture every time it is asked for.
        assertEquals(1024, light.width)
        assertEquals(1024, light.height)
        assertEquals(1024, dark.width)
        assertSame(light, WallTiles.get(resources, dark = false))
        assertSame(dark, WallTiles.get(resources, dark = true))
        assertNotSame(light, dark)
        assertEquals(R.drawable.shelf_wall_light, WallTiles.resourceFor(dark = false))
        assertEquals(R.drawable.shelf_wall_dark, WallTiles.resourceFor(dark = true))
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

    @Test fun theDashesOfABookThatIsAwayCanBeSeenAnywhereOnTheWall() {
        // On the strip of the page's colour under them, three to one at the least, as a line has to be.
        ThemePresets.forEach { preset ->
            val worst = worstOnWall(preset, schemeOf(preset).onSurfaceVariant, AWAY_BACKING)
            assertTrue("${preset.key}: $worst", worst >= 3f)
        }
    }

    @Test fun wordsOnTheWallCanBeReadOnTheirLabelsInEveryTheme() {
        ThemePresets.forEach { preset ->
            val scheme = schemeOf(preset)
            val quiet = plateInk(scheme.onSurfaceVariant, scheme.onBackground, scheme.background, preset.dark)
            val accent = plateInk(scheme.primary, scheme.onBackground, scheme.background, preset.dark)
            // Headings, quiet words (counts, notes) and a button's words: 4.5 to 1 at the least on
            // every point of the wall, which is more than the 3 to 1 the large headings need.
            listOf("text" to scheme.onBackground, "quiet" to quiet, "accent" to accent).forEach { (what, ink) ->
                val worst = worstOnWall(preset, ink, PLATE_ALPHA)
                assertTrue("${preset.key}, $what: $worst", worst >= 4.5f)
            }
            // A colour of the theme is only changed where it is not readable as it is.
            listOf(scheme.onSurfaceVariant to quiet, scheme.primary to accent).forEach { (own, used) ->
                assertTrue(preset.key, own == used || worstOnWall(preset, own, PLATE_ALPHA) < 4.5f)
            }
        }
    }

    @Test fun theDarkestAndTheLightestPointOfEachWallAreKnown() {
        listOf(false, true).forEach { dark ->
            val pixels = pixelsOf(dark)
            val darkest = pixels.minBy { luminanceOf(it) }
            val lightest = pixels.maxBy { luminanceOf(it) }
            listOf(darkest, lightest).zip(wallExtremes(dark)).forEach { (pixel, known) ->
                val found = Color(pixel)
                assertEquals("$dark", known.red, found.red, 2f / 255f)
                assertEquals("$dark", known.green, found.green, 2f / 255f)
                assertEquals("$dark", known.blue, found.blue, 2f / 255f)
            }
        }
    }

    private fun pixelsOf(dark: Boolean): IntArray {
        val tile = WallTiles.get(resources, dark)
        return IntArray(tile.width * tile.height).also { tile.readPixels(it) }
    }

    private fun light(value: Float) = if (value <= 0.04045f) value / 12.92f else ((value + 0.055f) / 1.055f).pow(2.4f)

    private fun luminanceOf(pixel: Int) =
        0.2126f * light(((pixel shr 16) and 0xFF) / 255f) + 0.7152f * light(((pixel shr 8) and 0xFF) / 255f) + 0.0722f * light((pixel and 0xFF) / 255f)

    /**
     * The worst contrast of [ink] anywhere on the wall of [preset]: on every point of its picture,
     * under the veil of the page's colour, in the light of the lamp and out of it, with [overlay]
     * of the page's colour on top (a label, or the strip under dashes), mixed as the screen mixes.
     */
    private fun worstOnWall(preset: ThemePreset, ink: Color, overlay: Float): Float {
        val page = schemeOf(preset).background
        val dark = preset.dark
        val pixels = pixelsOf(dark)
        val line = ink.luminance()
        var lowest = Float.MAX_VALUE
        listOf(0f, lampStrength(dark)).forEach { lamp ->
            fun channel(pageValue: Float, lampValue: Float) = FloatArray(256) { v ->
                var c = v / 255f
                c += (pageValue - c) * wallVeil(dark)
                c += (lampValue - c) * lamp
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
