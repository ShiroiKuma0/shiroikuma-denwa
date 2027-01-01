package org.fossify.phone.sharedialog

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import androidx.annotation.DrawableRes
import androidx.core.graphics.ColorUtils
import org.fossify.commons.extensions.getColoredDrawableWithColor
import org.fossify.commons.helpers.UiRole
import org.fossify.commons.helpers.uiColor
import org.fossify.phone.R

private const val OPAQUE = 255

/**
 * A pill of the share dialog as it is by itself; how it looks with what was changed on it ([ShareEdit]) is put together here,
 * for the dialog and for the editor's preview alike. After 白い熊 書類管理 (skui/SkSharePill.kt).
 *
 * A colour changes the glyph only, unless the frame and the text were switched on too; an app's own icon and any
 * picture are never tinted. The small icon of the app at the lower right says where the item goes: it stands
 * wherever the pill does not wear that app's own icon.
 */
internal class SharePill(
    /** Under which its place in the order, its edits and whether it is hidden are kept. */
    val key: String,
    val name: String,
    /** The icon of the app behind it; null when the app is gone. Asked for anew each time, since each drawing has its bounds. */
    val appIcon: () -> Drawable?,
    /** For a direct target only. */
    val link: ShareLink? = null,
) {
    fun shownName(edit: ShareEdit?): String = edit?.name ?: name

    fun icon(context: Context, edit: ShareEdit?): Drawable {
        val app = appIcon()
        val glyph = edit?.icon
        val worn = edit?.picture?.let { SharePicture.decode(context, it) } ?: glyph?.let { glyph(context, glyphOf(it), edit.color) }
        val base = worn ?: ownIcon(context, app)
        // nothing to add where the icon is the app's own already
        return if (app == null || base === app) base else BadgedIcon(base, app, ground(context))
    }

    /** The first icon the editor offers. */
    fun ownIcon(context: Context, app: Drawable? = appIcon()): Drawable =
        picture(context) ?: app ?: glyph(context, org.fossify.commons.R.drawable.ic_share_vector, null)

    private fun picture(context: Context): Drawable? = link?.picture?.let { SharePicture.decode(context, it) }

    fun frameColor(context: Context, edit: ShareEdit?): Int =
        edit?.color?.takeIf { edit.frame } ?: context.uiColor(UiRole.BUTTON_FRAME)

    fun textColor(context: Context, edit: ShareEdit?): Int =
        edit?.color?.takeIf { edit.text } ?: context.uiColor(UiRole.BUTTON_TEXT)

    // a pill's ground may be see-through, the disc under the small icon may not
    private fun ground(context: Context): Int = ColorUtils.compositeColors(
        context.uiColor(UiRole.BUTTON_GROUND), ColorUtils.setAlphaComponent(context.uiColor(UiRole.DIALOG_GROUND), OPAQUE)
    )

    companion object {
        /** The glyphs of 書類管理's quick targets, with the same keys in every app: they are stored, never rename one. */
        val GLYPHS: Map<String, Int> = linkedMapOf(
            "folder" to R.drawable.ic_glyph_directory_vector,
            "move" to R.drawable.ic_glyph_move_vector,
            "send" to R.drawable.ic_glyph_send_vector,
            "terminal" to R.drawable.ic_glyph_terminal_vector,
            "movie" to R.drawable.ic_glyph_movie_vector,
            "video" to R.drawable.ic_glyph_video_vector,
            "image" to R.drawable.ic_glyph_image_vector,
            "camera" to R.drawable.ic_glyph_camera_vector,
            "audio" to R.drawable.ic_glyph_audio_vector,
            "book" to R.drawable.ic_glyph_book_vector,
            "document" to R.drawable.ic_glyph_document_vector,
            "archive" to R.drawable.ic_glyph_archive_vector,
            "android" to R.drawable.ic_glyph_android_vector,
            "download" to R.drawable.ic_glyph_download_vector,
            "cloud" to R.drawable.ic_glyph_cloud_vector,
            "computer" to R.drawable.ic_glyph_computer_vector,
            "sd" to R.drawable.ic_glyph_sd_vector,
            "lock" to R.drawable.ic_glyph_lock_vector,
            "home" to R.drawable.ic_glyph_home_vector,
            "work" to R.drawable.ic_glyph_work_vector,
            "star" to R.drawable.ic_glyph_star_vector,
            "heart" to R.drawable.ic_glyph_heart_vector,
            "bookmark" to R.drawable.ic_glyph_bookmark_vector,
            "person" to R.drawable.ic_glyph_person_vector,
            "bolt" to R.drawable.ic_glyph_bolt_vector,
        )

        @DrawableRes
        fun glyphOf(key: String): Int = GLYPHS[key] ?: R.drawable.ic_glyph_directory_vector

        /** The colour of a glyph with “Own colours”. */
        fun glyphColor(context: Context): Int = context.uiColor(UiRole.BUTTON_TEXT)

        fun glyph(context: Context, @DrawableRes res: Int, color: Int?): Drawable =
            context.resources.getColoredDrawableWithColor(res, color ?: glyphColor(context))
    }
}

/** An icon with the small icon of an app at its lower right, on a disc of the ground. */
private class BadgedIcon(private val base: Drawable, private val app: Drawable, ground: Int) : Drawable() {
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ground }

    override fun draw(canvas: Canvas) {
        val size = minOf(bounds.width(), bounds.height())
        if (size <= 0) return
        // the icon a little smaller than the bounds, so that the small one can stand out of it
        val icon = Math.round(size * ICON_PART)
        base.setBounds(bounds.left, bounds.top, bounds.left + icon, bounds.top + icon)
        base.draw(canvas)
        val diameter = size * BADGE_PART
        val left = bounds.left + size - diameter
        val top = bounds.top + size - diameter
        canvas.drawCircle(left + diameter / 2, top + diameter / 2, diameter / 2, disc)
        val inset = diameter * BADGE_INSET
        app.setBounds(
            Math.round(left + inset), Math.round(top + inset),
            Math.round(left + diameter - inset), Math.round(top + diameter - inset),
        )
        app.draw(canvas)
    }

    override fun setAlpha(alpha: Int) {
        base.alpha = alpha
        app.alpha = alpha
        disc.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    private companion object {
        const val ICON_PART = 0.86f
        const val BADGE_PART = 0.54f
        const val BADGE_INSET = 0.08f
    }
}
