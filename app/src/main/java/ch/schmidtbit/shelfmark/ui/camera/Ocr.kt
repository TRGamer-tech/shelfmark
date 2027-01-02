package ch.schmidtbit.shelfmark.ui.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Point
import android.graphics.Rect
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.util.Letters
import ch.schmidtbit.shelfmark.util.OcrText
import ch.schmidtbit.shelfmark.util.PageText
import ch.schmidtbit.shelfmark.util.Part
import ch.schmidtbit.shelfmark.util.Piece
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * On-device text recognition (ML Kit, Latin script). Nothing leaves the phone.
 *
 * A book is no sheet of paper: its pages bend, and the other page is in the picture as well. So a photo is read twice. The first time
 * says where the print is and which way up. Then each page is pulled flat and read again, as the recogniser tears bent lines into
 * pieces and misreads the ends of them.
 */
object Ocr {
    /** What stands on a page, row by row. [blurry] if the photo was hard to read. */
    class Reading(val rows: List<String>, val blurry: Boolean)

    /** Reads in place of the recogniser while it is set. Tests have none to ask. */
    internal var staged: (suspend (Bitmap) -> Reading)? = null

    suspend fun read(context: Context, photo: Bitmap): Reading {
        staged?.let { return it(photo) }
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            read(photo, { language -> letters(context, language) }) { recognizer.pieces(it) }
        } finally {
            recognizer.close()
        }
    }

    /** The same with another recogniser, for tests. */
    internal suspend fun read(photo: Bitmap, letters: (String) -> Letters, recognise: suspend (Bitmap) -> List<Piece>): Reading = withContext(Dispatchers.Default) {
        val taken = recognise(photo)
        val turn = PageText.turn(taken)
        val pieces = mutableListOf<Piece>()
        val rows = PageText.parts(taken, turn, photo.width.toFloat(), photo.height.toFloat()).flatMap { part ->
            val best = again(photo, turn, part, taken, recognise) ?: listOf(part)
            best.flatMap { pieces += it.pieces; PageText.rows(it.pieces) }
        }.map(OcrText::tidy).filter { row -> row.any { it.isLetterOrDigit() } }
        val language = Letters.language(rows)
        val mended = if (language == null) rows else letters(language).mend(rows)
        Reading(if (language == "de") mended.map(OcrText::tidyGerman) else mended, isBlurry(pieces))
    }

    /** Reads a page once more, flat this time. Null if it is no page, or if nothing better came out of it. */
    private suspend fun again(photo: Bitmap, turn: Float, part: Part, taken: List<Piece>, recognise: suspend (Bitmap) -> List<Piece>): List<Part>? {
        if (part.pieces.size < 3 || part.letters < 60) return null
        val flat = runCatching { photo.flatPage(turn, part) }.getOrNull() ?: return null
        val reading = try {
            recognise(flat.picture)
        } catch (left: CancellationException) {
            throw left
        } catch (failed: Exception) {
            return null
        }
        flat.picture.recycle()
        if (reading.sumOf { it.text.length } < 0.85f * part.letters) return null
        return PageText.parts(PageText.filled(reading, taken.map { it.moved(flat.place) }))
    }

    /** The recogniser is about 85 % sure of a sharp page, and less than 75 % of one that a shaking hand took. */
    private fun isBlurry(pieces: List<Piece>): Boolean {
        val long = pieces.filter { it.text.length > 10 && it.sure > 0 }
        return long.size > 2 && long.map { it.sure }.average() < 0.78
    }

    private val tables = mutableMapOf<String, Letters>()

    private fun letters(context: Context, language: String): Letters = synchronized(tables) {
        tables.getOrPut(language) {
            Letters.read(context.resources.openRawResource(if (language == "de") R.raw.letters_de else R.raw.letters_en).bufferedReader().use { it.readText() })
        }
    }
}

private suspend fun TextRecognizer.pieces(picture: Bitmap): List<Piece> = suspendCancellableCoroutine { cont ->
    process(InputImage.fromBitmap(picture, 0))
        .addOnSuccessListener { found -> cont.resume(found.textBlocks.flatMap { it.lines }.mapNotNull { it.piece() }) }
        .addOnFailureListener { if (cont.isActive) cont.resumeWithException(it) }
}

private fun Text.Line.piece(): Piece? = piece(text, boundingBox, cornerPoints, confidence, elements.mapNotNull { piece(it.text, it.boundingBox, it.cornerPoints, it.confidence) })

private fun piece(text: String, box: Rect?, points: Array<Point>?, sure: Float, words: List<Piece> = emptyList()): Piece? {
    val corners = points?.takeIf { it.size == 4 } ?: box?.let { arrayOf(Point(it.left, it.top), Point(it.right, it.top), Point(it.right, it.bottom), Point(it.left, it.bottom)) } ?: return null
    return Piece(text, FloatArray(8) { i -> corners[i / 2].let { if (i % 2 == 0) it.x else it.y }.toFloat() }, sure, words)
}
