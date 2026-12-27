package ch.schmidtbit.shelfmark.data.repo

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import ch.schmidtbit.shelfmark.util.Pictures
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.max

/** Stores covers the user photographed or picked, scaled down, inside the app's private files. */
open class CoverStore(private val context: Context) {
    open val dir: File
        get() = File(context.filesDir, "covers").apply { mkdirs() }

    fun file(name: String): File = File(dir, name)

    suspend fun saveFromUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching { Pictures.decode(context, uri, MAX_EDGE) }.getOrNull()?.let { saveBitmap(it) }
    }

    suspend fun saveBitmap(bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        val scaled = scaleDown(bitmap, MAX_EDGE)
        val name = "${UUID.randomUUID()}.jpg"
        file(name).outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        name
    }

    fun delete(name: String) {
        if (name.isNotBlank()) file(name).delete()
    }

    private fun scaleDown(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxEdge) return bitmap
        val factor = maxEdge.toFloat() / longest
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * factor).toInt().coerceAtLeast(1),
            (bitmap.height * factor).toInt().coerceAtLeast(1),
            true,
        )
    }

    private companion object {
        const val MAX_EDGE = 1000
    }
}
