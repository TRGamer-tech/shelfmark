package ch.schmidtbit.shelfmark.ui.camera

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import ch.schmidtbit.shelfmark.util.Grey
import ch.schmidtbit.shelfmark.util.PageBend
import ch.schmidtbit.shelfmark.util.Part
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** So many pixels high a line is drawn, mostly twice as large as in the photo: thin strokes survive the recogniser better. */
private const val LINE = 100f

/** More pixels than this are not worth the memory. */
private const val MOST_PIXELS = 12_000_000f

/** How far away the main camera of a phone sees things, as a part of the longer side of its photos: 26 mm for a film of 36 mm. */
private const val FOCAL = 0.75f

/** The photo is bent back in this many pieces each way. */
private const val PIECES = 64

/** A page that was pulled flat, and [place], which says where on it a place of the photo is now. */
internal class FlatPage(val picture: Bitmap, val place: (Float, Float) -> Pair<Float, Float>)

/**
 * The [page] of this photo as if it lay flat: upright and with straight lines. [turn] is by how many degrees the lines run
 * askew, and the page is measured with the photo turned upright. A page of which nobody can tell how it bends is only cut out.
 */
internal fun Bitmap.flatPage(turn: Float, page: Part): FlatPage {
    val (lefts, rights) = page.edges
    val margin = 0.8f * page.tall
    val over = page.tall / (page.bottom - page.top)
    val top = page.top - page.tall
    val high = page.bottom + page.tall - top
    val wide = (rights.first + rights.second - lefts.first - lefts.second) / 2 + 2 * margin
    fun Pair<Float, Float>.at(part: Float) = first + part * (second - first)
    val corners = floatArrayOf(
        lefts.at(-over) - margin, top, rights.at(-over) + margin, top,
        rights.at(1 + over) + margin, top + high, lefts.at(1 + over) - margin, top + high,
    )
    val upright = Matrix().apply {
        setPolyToPoly(corners, 0, floatArrayOf(0f, 0f, wide, 0f, wide, high, 0f, high), 0, 4)
        preRotate(-turn)
    }
    val small = PageBend.WIDE / wide
    val copy = small(Matrix(upright).apply { postScale(small, small) }, PageBend.WIDE, (high * small).toInt())
    val bend = PageBend.measure(copy, FOCAL * max(width, height) * small)

    val from = if (bend == null) 0f else bend.across(0f) / small
    val real = if (bend == null) wide else bend.across(PageBend.WIDE.toFloat()) / small - from
    val larger = min((LINE / page.tall).coerceIn(1f, 4f), sqrt(MOST_PIXELS / (real * high)))
    /** Moves places of the photo, x and y by turns, to where they are on the flat page. */
    fun flatten(places: FloatArray) {
        upright.mapPoints(places)
        for (i in places.indices step 2) {
            val x = places[i] * small
            if (bend != null) {
                places[i + 1] = bend.down(x, places[i + 1] * small) / small
                // What lies beyond the page is not drawn anyway, but it must not be pulled over it.
                places[i] = when {
                    x < 0 -> x / small
                    x > PageBend.WIDE -> real + (x - PageBend.WIDE) / small
                    else -> bend.across(x) / small - from
                }
            }
            places[i] *= larger
            places[i + 1] *= larger
        }
    }

    val at = FloatArray((PIECES + 1) * (PIECES + 1) * 2) { i ->
        if (i % 2 == 0) width * (i / 2 % (PIECES + 1)) / PIECES.toFloat() else height * (i / 2 / (PIECES + 1)) / PIECES.toFloat()
    }
    flatten(at)
    val flat = Bitmap.createBitmap((real * larger).toInt(), (high * larger).toInt(), Bitmap.Config.ARGB_8888)
    Canvas(flat).apply {
        drawColor(Color.WHITE)
        drawBitmapMesh(this@flatPage, PIECES, PIECES, at, 0, null, 0, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
    }
    return FlatPage(flat) { x, y -> floatArrayOf(x, y).also(::flatten).let { it[0] to it[1] } }
}

/** A small grey copy of what [where] puts into a picture of [wide] by [high]. It is drawn three times as large first, so that no thin line is skipped. */
private fun Bitmap.small(where: Matrix, wide: Int, high: Int): Grey {
    val fine = 3
    val copy = Bitmap.createBitmap(wide * fine, high * fine, Bitmap.Config.ARGB_8888)
    Canvas(copy).apply {
        drawColor(Color.WHITE)
        drawBitmap(this@small, Matrix(where).apply { postScale(fine.toFloat(), fine.toFloat()) }, Paint(Paint.FILTER_BITMAP_FLAG))
    }
    val row = IntArray(wide * fine * fine)
    val light = FloatArray(wide * high)
    for (y in 0 until high) {
        copy.getPixels(row, 0, wide * fine, 0, y * fine, wide * fine, fine)
        for (x in 0 until wide) {
            var sum = 0
            for (r in 0 until fine) for (c in 0 until fine) row[(r * wide + x) * fine + c].let { sum += 77 * (it shr 16 and 255) + 150 * (it shr 8 and 255) + 29 * (it and 255) }
            light[y * wide + x] = sum / 256f / (fine * fine)
        }
    }
    copy.recycle()
    return Grey(wide, high, light)
}
