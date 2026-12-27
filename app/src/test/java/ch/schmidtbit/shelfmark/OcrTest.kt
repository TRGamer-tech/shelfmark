package ch.schmidtbit.shelfmark

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.test.ext.junit.runners.AndroidJUnit4
import ch.schmidtbit.shelfmark.ui.camera.Ocr
import ch.schmidtbit.shelfmark.ui.camera.seen
import ch.schmidtbit.shelfmark.util.Letters
import ch.schmidtbit.shelfmark.util.Piece
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.exp

/** From the photo of an open book to its rows, with a stand-in for the recogniser: the real one only runs on a phone. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OcrTest {
    private val text = listOf(
        "Als Gregor Samsa cines Morgens aus unruhigen", "Träumen erwachtc, fand er sich in seinem Bett zu", "einem ungeheueren Ungeziefer verwandelt. Er lag",
        "auf seinem panzerartig harten Rücken und sah,", "wenn er den Kopf ein wenig hob, seinen gewölb-", "ten, braunen, von bogenförmigen Versteifungen",
        "geteilten Bauch, auf dessen Höhe sich die Bett-", "decke, zum gänzlichen Niedergleiten bereit, kaum", "noch erhalten konnte. Seine vielen, im Vergleich",
        "zu seinem sonstigen Umfang kläglich dünnen", "Beine flimmerten ihm hilflos vor den Augen. Was", "ist mit mir geschehen? dachte er. Es war kein",
        "Traum. Sein Zimmer, ein richtiges, nur etwas zu", "kleines Menschenzimmer, lag ruhig zwischen den",
    )

    private fun letters(language: String) = Letters.read(File("src/main/res/raw/letters_$language.txt").readText())

    /** The page as it was set, the way its paper dives into the fold beside it, and the boxes of its lines in the photo. */
    private class Photo(text: List<String>, turn: Float, leftPage: Boolean = false) {
        val lines = mutableListOf<Piece>()
        val unsure = mutableListOf<Piece>()
        val picture: Bitmap

        init {
            val sheet = Bitmap.createBitmap(1300, 1200, Bitmap.Config.ARGB_8888)
            val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 48f; typeface = Typeface.SERIF; color = Color.rgb(40, 36, 32) }
            // As in every book there is some room between the print and the fold.
            val from = if (leftPage) 1180 - text.maxOf { pen.measureText(it) } else 120f
            Canvas(sheet).apply {
                drawColor(Color.rgb(226, 220, 206))
                text.forEachIndexed { i, line -> drawText(line, from, 140f + 70 * i, pen) }
            }
            // What is deeper is smaller, around the middle of the camera.
            fun bent(x: Float, y: Float): FloatArray {
                val size = 1 / (1 + 0.32f * exp(-(if (leftPage) 1300 - x else x) / 130f))
                return floatArrayOf(650 + (x - 650) * size, 900 + (y - 900) * size)
            }
            val askew = Matrix().apply {
                postRotate(turn)
                postTranslate(if (turn > 45) 1500f else 150f, 150f)
            }
            val at = FloatArray(41 * 41 * 2)
            for (r in 0..40) for (c in 0..40) bent(1300f * c / 40, 1200f * r / 40).copyInto(at, (r * 41 + c) * 2)
            askew.mapPoints(at)
            picture = Bitmap.createBitmap(1650, 1650, Bitmap.Config.ARGB_8888)
            Canvas(picture).apply {
                drawColor(Color.rgb(70, 50, 38))
                drawBitmapMesh(sheet, 40, 40, at, 0, null, 0, Paint(Paint.FILTER_BITMAP_FLAG))
            }
            text.forEachIndexed { i, line ->
                val box = Rect().also { pen.getTextBounds(line, 0, line.length, it) }
                val y = 140f + 70 * i
                val corners = bent(from, y - 36) + bent(from + box.right, y - 36) + bent(from + box.right, y + 12) + bent(from, y + 12)
                askew.mapPoints(corners)
                lines += Piece(line, corners, 0.86f)
                unsure += Piece(line, corners, 0.7f)
            }
        }
    }

    /** How many rows of pixels between the first and the last line are free of print: on a straight page all the gaps between the lines. */
    private fun free(page: Bitmap): Float {
        val row = IntArray(page.width)
        val dark = (0 until page.height).map { y ->
            page.getPixels(row, 0, page.width, 0, y, page.width, 1)
            // The table beside the page is dark as well.
            row.slice(page.width / 40..page.width * 39 / 40).count { Color.green(it) < 120 }
        }
        val print = dark.indexOfFirst { it > page.width / 40 }..dark.indexOfLast { it > page.width / 40 }
        return dark.slice(print).count { it <= page.width / 400 } / print.count().toFloat()
    }

    private fun keep(page: Bitmap, name: String) = File("build/pictures").apply { mkdirs() }.resolve("$name.png").outputStream().use { page.compress(Bitmap.CompressFormat.PNG, 100, it) }

    @Test fun aBentPageIsReadFlat() = runBlocking {
        for (turn in listOf(3f, 93f)) for (leftPage in listOf(false, true)) {
            val photo = Photo(text, turn, leftPage)
            val name = "${if (leftPage) "left" else "right"}_${turn.toInt()}"
            keep(photo.picture, "ocr_photo_$name")
            var looks = 0
            val reading = Ocr.read(photo.picture, ::letters) { picture ->
                if (looks++ == 0) photo.lines.also { assertSame(photo.picture, picture) } else {
                    keep(picture, "ocr_flat_$name")
                    assertTrue("$name: only ${free(picture)} of the page is free of print", free(picture) > 0.2f)
                    assertTrue("${picture.width} x ${picture.height}", picture.width > picture.height && picture.width in 2000..2800)
                    val high = (picture.height - 100) / text.size
                    text.mapIndexed { i, line -> Piece(line, floatArrayOf(80f, 60f + high * i, 2300f, 60f + high * i, 2300f, 130f + high * i, 80f, 130f + high * i), 0.86f) }
                }
            }
            assertEquals(2, looks)
            assertEquals("Als Gregor Samsa eines Morgens aus unruhigen", reading.rows[0])
            assertEquals("Träumen erwachte, fand er sich in seinem Bett zu", reading.rows[1])
            assertEquals(text.drop(2), reading.rows.drop(2))
            assertFalse(reading.blurry)
        }
    }

    @Test fun theFirstReadingCountsIfTheSecondFindsLess() = runBlocking {
        val photo = Photo(text, 0f)
        var looks = 0
        val reading = Ocr.read(photo.picture, ::letters) { if (looks++ == 0) photo.lines else photo.lines.take(3) }
        assertEquals(text.size, reading.rows.size)
        // Nor is anything lost if there is no second one.
        looks = 0
        assertEquals(text.size, Ocr.read(photo.picture, ::letters) { if (looks++ == 0) photo.lines else error("out of breath") }.rows.size)
    }

    @Test fun aBlurryPhotoIsCalledBlurry() = runBlocking {
        val photo = Photo(text, 0f)
        assertTrue(Ocr.read(photo.picture, ::letters) { photo.unsure }.blurry)
        assertFalse(Ocr.read(photo.picture, ::letters) { photo.lines }.blurry)
    }

    @Test fun nothingIsReadWhereNothingIs() = runBlocking {
        val empty = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
        assertEquals(emptyList<String>(), Ocr.read(empty, ::letters) { emptyList() }.rows)
        // A few words are no page to be pulled flat.
        var looks = 0
        assertEquals(listOf("Franz Kafka"), Ocr.read(empty, ::letters) { looks++; listOf(Piece("Franz Kafka", floatArrayOf(50f, 50f, 250f, 50f, 250f, 80f, 50f, 80f)), Piece("|", floatArrayOf(300f, 200f, 310f, 200f, 310f, 230f, 300f, 230f))) }.rows)
        assertEquals(1, looks)
    }

    @Test fun onlyWhatTheScreenShowedIsKept() {
        val photo = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
        photo.setPixel(120, 40, Color.RED)
        val part = photo.seen(Rect(100, 30, 300, 230), 400, 300)
        assertEquals(200, part.width)
        assertEquals(200, part.height)
        assertEquals(Color.RED, part.getPixel(20, 10))
        // A photo that was cut or turned on the way is left as it is, and so is one without a part.
        assertSame(photo, photo.seen(Rect(0, 0, 400, 300), 400, 300))
        assertSame(photo, photo.seen(Rect(100, 30, 300, 230), 300, 400))
        assertSame(photo, photo.seen(Rect(), 400, 300))
        assertSame(photo, photo.seen(Rect(100, 30, 500, 230), 400, 300))
    }
}
