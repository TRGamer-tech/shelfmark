package ch.schmidtbit.shelfmark

import android.app.Application
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.graphics.luminance
import ch.schmidtbit.shelfmark.data.model.OrnamentKind
import ch.schmidtbit.shelfmark.ui.components.AWAY_BACKING
import ch.schmidtbit.shelfmark.ui.components.CAST_ALPHA
import ch.schmidtbit.shelfmark.ui.components.OrnamentShades
import ch.schmidtbit.shelfmark.ui.components.WallTiles
import ch.schmidtbit.shelfmark.ui.components.ornamentSize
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
        ThemePresets.forEach { preset ->
            val scheme = schemeOf(preset)
            val line = scheme.onSurfaceVariant.luminance()
            val page = scheme.background
            val tile = WallTiles.get(resources, preset.dark)
            val pixels = IntArray(tile.width * tile.height)
            tile.readPixels(pixels)
            // The worst contrast of the dashes on every point of the wall picture, with [backing]
            // of the page's colour over it, mixed the way the screen mixes them.
            fun worst(backing: Float): Float {
                fun channel(pageValue: Float) = FloatArray(256) { v ->
                    val c = (backing * pageValue + (1f - backing) * v / 255f)
                    if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
                }
                val r = channel(page.red)
                val g = channel(page.green)
                val b = channel(page.blue)
                var lowest = Float.MAX_VALUE
                for (pixel in pixels) {
                    val ground = 0.2126f * r[(pixel shr 16) and 0xFF] + 0.7152f * g[(pixel shr 8) and 0xFF] + 0.0722f * b[pixel and 0xFF]
                    lowest = minOf(lowest, (maxOf(line, ground) + 0.05f) / (minOf(line, ground) + 0.05f))
                }
                return lowest
            }
            // On the bare wall the dashes are lost here and there, on the strip of the page's
            // colour they can be seen everywhere, three to one at the least, as a line has to be.
            assertTrue(preset.key, worst(0f) < 3f)
            val withStrip = worst(AWAY_BACKING)
            assertTrue("${preset.key}: $withStrip", withStrip >= 3f)
        }
    }
}
