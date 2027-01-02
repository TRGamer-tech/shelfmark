package ch.schmidtbit.shelfmark.data.repo

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import ch.schmidtbit.shelfmark.util.Pictures
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlin.math.max

/** The phone did not take a picture. Inside the app's own files that means that it is full. */
class NoRoom(cause: Throwable? = null) : IOException("A picture could not be written", cause)

/** Stores covers the user photographed or picked, scaled down, inside the app's private files. */
open class CoverStore(private val context: Context) {
    open val dir: File
        get() = File(context.filesDir, "covers").apply { mkdirs() }

    /** The file of a cover. Names also come from backups and from the account: one that leads out of the folder is the name of no file. */
    fun file(name: String): File = File(dir, if (isPlain(name)) name else NO_FILE)

    /** Null when that is no picture, and when the phone has no room for it. */
    suspend fun saveFromUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        val picture = runCatching { Pictures.decode(context, uri, MAX_EDGE) }.getOrNull() ?: return@withContext null
        try {
            saveBitmap(picture)
        } catch (e: NoRoom) {
            null
        }
    }

    /** Returns the name the picture goes by. Throws [NoRoom] on a phone that is full: half a picture is no cover. */
    suspend fun saveBitmap(bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        val scaled = scaleDown(bitmap, MAX_EDGE)
        val name = "${UUID.randomUUID()}.jpg"
        val file = unfinished()
        try {
            // Without room a bitmap does not throw, it answers with a no.
            if (!writing { file.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 88, it) } }) throw NoRoom()
            keep(file, name)
        } finally {
            file.delete()
        }
        name
    }

    /**
     * Writes what [from] gives to a file in the folder that is no cover yet: it becomes one when [keep] gives it its
     * name. What is wrong with [from] is thrown as it comes, and when the phone has no room, [NoRoom]. Then nothing is left here.
     */
    fun take(from: InputStream): File {
        val file = unfinished()
        var whole = false
        try {
            val out = writing { file.outputStream() }
            try {
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = from.read(buffer)
                    if (read < 0) break
                    writing { out.write(buffer, 0, read) }
                }
            } finally {
                runCatching { out.close() }
            }
            whole = true
            return file
        } finally {
            if (!whole) file.delete()
        }
    }

    /** Gives a picture that is complete its name, in one step: under that name there is never half of it. */
    open fun keep(file: File, name: String) {
        writing { Files.move(file.toPath(), file(name).toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE) }
    }

    /** A file for a picture that is not complete. */
    protected open fun unfinished(): File = File(dir, UUID.randomUUID().toString() + UNFINISHED)

    private fun <T> writing(block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        throw NoRoom(e)
    }

    fun delete(name: String) {
        if (name.isNotBlank()) file(name).delete()
    }

    /**
     * Clears away pictures that nothing shows any more. [shown] are the names that are in use. A library
     * from before can be brought back, and then its pictures have to be here, so none goes before it was of no use for
     * a good while: a picture that is in use is stamped anew every now and then, and the stamp says since when it is not.
     */
    fun clear(shown: Set<String>, now: Long = System.currentTimeMillis()) {
        dir.listFiles().orEmpty().forEach { file ->
            val age = now - file.lastModified()
            when {
                file.name in shown -> if (age > STAMP_MS) file.setLastModified(now)
                age > KEEP_MS || (age > DAY_MS && file.name.endsWith(UNFINISHED)) -> file.delete()
            }
        }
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

    companion object {
        private const val MAX_EDGE = 1000
        private const val UNFINISHED = ".part"
        private const val NO_FILE = ".none"
        private const val DAY_MS = 24 * 60 * 60 * 1000L

        /** How long a picture stays that nothing shows. */
        private const val KEEP_MS = 30 * DAY_MS
        private const val STAMP_MS = 7 * DAY_MS

        /** Whether [name] is the name of a file and nothing else, no way to another folder. */
        fun isPlain(name: String): Boolean = name.isNotBlank() && name != "." && name != ".." && name.none { it == '/' || it == '\\' || it == '\u0000' }
    }
}
