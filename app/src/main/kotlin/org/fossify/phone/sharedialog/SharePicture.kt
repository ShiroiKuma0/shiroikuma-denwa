package org.fossify.phone.sharedialog

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import java.io.ByteArrayOutputStream

private const val PNG_QUALITY = 100
private const val HALF_TURN = 180f
private const val QUARTER_TURN = 90f
private const val THREE_QUARTERS = 270f

/**
 * The small pictures a share pill can wear: what a destination came with, the icon of any app, or the middle square of a
 * picture of one's own. Each is a PNG of at most 96 × 96 px, kept with the pill as Base64 text, so that it stays when the app
 * or the picture is gone, and travels in the export. After 白い熊 書類管理 (skui/SkSharePicture.kt).
 */
internal object SharePicture {
    const val SIZE_PX = 96

    fun encode(bitmap: Bitmap): String {
        val output = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, output)
        return Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
    }

    fun decode(context: Context, picture: String): Drawable? = runCatching {
        val bytes = Base64.decode(picture, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.toDrawable(context.resources)
    }.getOrNull()

    fun ofIcon(icon: Drawable): String {
        val bitmap = createBitmap(SIZE_PX, SIZE_PX)
        icon.setBounds(0, 0, SIZE_PX, SIZE_PX)
        icon.draw(Canvas(bitmap))
        return encode(bitmap)
    }

    /** Reads the file, so not on the drawing thread; null when it is no picture that can be read. */
    fun ofFile(context: Context, file: Uri): String? = runCatching {
        fun decoded(options: BitmapFactory.Options) =
            context.contentResolver.openInputStream(file)?.use { BitmapFactory.decodeStream(it, null, options) }

        // the size first: a photo is never decoded whole for a small square
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        decoded(options)
        val shorter = minOf(options.outWidth, options.outHeight)
        if (shorter <= 0) return null
        options.inJustDecodeBounds = false
        options.inSampleSize = 1
        while (shorter / (options.inSampleSize * 2) >= SIZE_PX) options.inSampleSize *= 2
        decoded(options)?.let { encode(middleSquare(it, orientation(context, file))) }
    }.getOrNull()

    // A camera says beside the picture which way up it is.
    private fun orientation(context: Context, file: Uri): Int = runCatching {
        context.contentResolver.openInputStream(file)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }
    }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

    // The middle square is the same one however the picture is turned.
    private fun middleSquare(source: Bitmap, orientation: Int): Bitmap {
        val mirrored = orientation in setOf(
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL, ExifInterface.ORIENTATION_FLIP_VERTICAL,
            ExifInterface.ORIENTATION_TRANSPOSE, ExifInterface.ORIENTATION_TRANSVERSE,
        )
        val turned = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90, ExifInterface.ORIENTATION_TRANSVERSE -> QUARTER_TURN
            ExifInterface.ORIENTATION_ROTATE_180, ExifInterface.ORIENTATION_FLIP_VERTICAL -> HALF_TURN
            ExifInterface.ORIENTATION_ROTATE_270, ExifInterface.ORIENTATION_TRANSPOSE -> THREE_QUARTERS
            else -> 0f
        }
        val scale = SIZE_PX.toFloat() / minOf(source.width, source.height)
        val matrix = Matrix().apply {
            postTranslate(-source.width / 2f, -source.height / 2f)
            postScale(if (mirrored) -scale else scale, scale)
            postRotate(turned)
            postTranslate(SIZE_PX / 2f, SIZE_PX / 2f)
        }
        return createBitmap(SIZE_PX, SIZE_PX).also {
            Canvas(it).drawBitmap(source, matrix, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        }
    }
}
