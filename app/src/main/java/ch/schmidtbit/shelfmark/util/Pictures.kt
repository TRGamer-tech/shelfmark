package ch.schmidtbit.shelfmark.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import kotlin.math.max

/** Pictures the reader picked from the phone. */
object Pictures {
    /** The picture the right way up and at most [longest] pixels long, or null if there is none. */
    fun decode(context: Context, uri: Uri, longest: Int): Bitmap? =
        if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val factor = longest.toFloat() / max(info.size.width, info.size.height)
                if (factor < 1) decoder.setTargetSize((info.size.width * factor).toInt().coerceAtLeast(1), (info.size.height * factor).toInt().coerceAtLeast(1))
            }
        } else {
            val degrees = context.contentResolver.openInputStream(uri)?.use(::turned) ?: 0
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var skip = 1
            while (max(bounds.outWidth, bounds.outHeight) / skip > longest) skip *= 2
            val picture = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = skip }) }
            if (degrees == 0) picture else picture?.let { Bitmap.createBitmap(it, 0, 0, it.width, it.height, Matrix().apply { postRotate(degrees.toFloat()) }, true) }
        }

    /** How a camera says that it was held sideways. Later versions of Android turn the picture by themselves. */
    private fun turned(picture: java.io.InputStream): Int = when (ExifInterface(picture).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90
        ExifInterface.ORIENTATION_ROTATE_180 -> 180
        ExifInterface.ORIENTATION_ROTATE_270 -> 270
        else -> 0
    }
}
