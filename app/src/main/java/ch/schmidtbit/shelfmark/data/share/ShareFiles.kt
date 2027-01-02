package ch.schmidtbit.shelfmark.data.share

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

/** Writes Shelfmark files for the share sheet and reads the ones that come in. */
object ShareFiles {
    const val MIME = "application/json"

    /** How much a text from outside may hold. Ten thousand books are less, and all of it is in memory several times over. */
    const val MAX_TEXT = 16 * 1024 * 1024
    private const val KEEP_MS = 24 * 60 * 60 * 1000L

    fun write(context: Context, envelope: Envelope, baseName: String): Uri {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val now = System.currentTimeMillis()
        dir.listFiles()?.forEach { if (now - it.lastModified() > KEEP_MS) it.delete() }
        val file = File(dir, fileName(baseName))
        file.writeText(ShareCodec.encode(envelope))
        return FileProvider.getUriForFile(context, context.packageName + ".files", file)
    }

    /** Opens the system share sheet with the file attached and [text] as the message. */
    fun send(context: Context, uri: Uri, subject: String, text: String, chooserTitle: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = MIME
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
            clipData = ClipData.newRawUri(subject, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        // Shelfmark can open these files, but offering it as a place to send its own file is pointless.
        val self = context.packageManager.getLaunchIntentForPackage(context.packageName)?.component
        val chooser = Intent.createChooser(send, chooserTitle)
        if (self != null) chooser.putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(self))
        if (context !is Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }

    /** Opens the share sheet with nothing but [text], e.g. a friend code. */
    fun sendText(context: Context, text: String, chooserTitle: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        val self = context.packageManager.getLaunchIntentForPackage(context.packageName)?.component
        val chooser = Intent.createChooser(send, chooserTitle)
        if (self != null) chooser.putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(self))
        if (context !is Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }

    /** A text that holds more than any library or list of books would. */
    class TooLarge : IOException("The text is too large")

    /** Reads a text from outside to its end. Throws [TooLarge] as soon as it holds more than [most] bytes. */
    fun readText(input: InputStream, most: Int = MAX_TEXT): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) return out.toByteArray()
            out.write(buffer, 0, read)
            if (out.size() > most) throw TooLarge()
        }
    }

    /** Whether [file] is a zip, by its first four bytes. It stands at its beginning again afterwards. */
    fun isZip(file: BufferedInputStream): Boolean {
        file.mark(4)
        val (p, k, a, b) = List(4) { file.read() }
        file.reset()
        // A zip with something in it, or one that is empty.
        return p == 'P'.code && k == 'K'.code && ((a == 3 && b == 4) || (a == 5 && b == 6))
    }

    /** "Anna's library" becomes "Anna-s-library.shelfmark.json". */
    fun fileName(baseName: String): String {
        val safe = baseName.map { if (it.isLetterOrDigit()) it else '-' }.joinToString("")
            .replace(Regex("-+"), "-").trim('-').take(48).ifBlank { "shelfmark" }
        return "$safe.shelfmark.json"
    }
}
