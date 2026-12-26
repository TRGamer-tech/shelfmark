package ch.schmidtbit.shelfmark.ui.paper

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.ceil

/** As much lighter as on a sheet (see [paper]), so that both have the colour they are said to have. */
private const val TEXTURE_LIGHT = 1.037f

/**
 * A piece of [kind] that is no plain sheet: folded, or cut to a shape. [outline] is that shape for a width and a height in pixels, [shades] what it throws,
 * and [sheen] the light on it from its upper edge down. Its shadow is put together once for its size and kept as a picture.
 */
@Composable
fun Modifier.shapedPaper(kind: Paper, shades: Shades, sheen: (height: Float) -> Brush, colour: Color = kind.colour(byNight()), outline: (width: Float, height: Float) -> Path): Modifier {
    val resources = LocalContext.current.resources
    val density = LocalDensity.current.density
    val fibres = remember(resources, density, kind, colour) {
        val tile = Pieces.get(resources, kind.texture, density)
        val scale = PAPER_WIDE * density / tile.width
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply { setLocalMatrix(Matrix().apply { setScale(scale, scale) }) }
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setScale(colour.red * TEXTURE_LIGHT, colour.green * TEXTURE_LIGHT, colour.blue * TEXTURE_LIGHT, 1f) })
        }
    }
    return drawWithCache {
        val shape = outline(size.width, size.height)
        val shadow = shadowOf(shape, size.width, size.height, shades, density)
        val light = sheen(size.height)
        val composed = shape.asComposePath()
        onDrawBehind {
            drawIntoCanvas {
                if (shadow != null) it.nativeCanvas.drawBitmap(shadow, -shades.left * density, -shades.top * density, null)
                it.nativeCanvas.drawPath(shape, fibres)
            }
            drawPath(composed, light)
        }
    }
}

private fun shadowOf(shape: Path, w: Float, h: Float, shades: Shades, density: Float): Bitmap? {
    if (w <= 0f || h <= 0f) return null
    val picture = Bitmap.createBitmap(ceil(w + (shades.left + shades.right) * density).toInt(), ceil(h + (shades.top + shades.bottom) * density).toInt(), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(picture)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    shades.all.forEach { shade ->
        paint.color = shades.colour.copy(alpha = shade.alpha).toArgb()
        // Android counts a blur by its radius and makes a bell curve of 0.577 of it and a half.
        val radius = (shade.blur * density - 0.5f) / 0.57735f
        paint.maskFilter = if (radius > 0f) BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL) else null
        canvas.save()
        canvas.translate((shades.left + shade.x) * density, (shades.top + shade.y) * density)
        canvas.drawPath(shape, paint)
        canvas.restore()
    }
    return picture
}
