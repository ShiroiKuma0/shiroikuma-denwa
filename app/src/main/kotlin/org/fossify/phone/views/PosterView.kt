package org.fossify.phone.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatImageView
import androidx.core.graphics.ColorUtils
import org.fossify.phone.extensions.ThemeSlot
import org.fossify.phone.extensions.themeColor

/**
 * The caller's picture as a poster (白い熊, 2026-12-30; the look 臨電話 has too): whole, never cropped,
 * without a frame, fading into the ground at the edges that do not lie on the edge of the screen.
 * [CallScreenLayout] gives the view exactly the picture's own proportions and says which edges fade.
 */
@Suppress("MagicNumber") // one drawing, in fractions of the view's size
class PosterView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : AppCompatImageView(context, attrs) {
    /** Which edges fade, and how far a dark veil reaches from the top, under the status bar's icons. */
    data class Edges(val left: Boolean, val top: Boolean, val right: Boolean, val bottom: Boolean, val veil: Int)

    private var edges = Edges(left = false, top = false, right = false, bottom = false, veil = 0)
    private val mask = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val veilPaint = Paint()

    fun setEdges(value: Edges) {
        if (edges != value) {
            edges = value
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (drawable == null || width == 0 || height == 0) return
        val w = width.toFloat()
        val h = height.toFloat()
        val layer = canvas.saveLayer(0f, 0f, w, h, null)
        super.onDraw(canvas)
        if (edges.veil > 0) {
            val ground = context.themeColor(ThemeSlot.BACKGROUND)
            val end = edges.veil.toFloat()
            veilPaint.shader = LinearGradient(
                0f, 0f, 0f, end,
                ColorUtils.setAlphaComponent(ground, 180), ColorUtils.setAlphaComponent(ground, 0),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, w, end, veilPaint)
        }
        if (edges.bottom) fade(canvas, 0f, h * 0.93f, 0f, h * 0.45f)
        if (edges.top) fade(canvas, 0f, 0f, 0f, h * 0.14f)
        if (edges.left) fade(canvas, 0f, 0f, w * 0.22f, 0f)
        if (edges.right) fade(canvas, w, 0f, w * 0.68f, 0f)
        canvas.restoreToCount(layer)
    }

    /** Clear at the first point, opaque from the second one on. */
    private fun fade(canvas: Canvas, x0: Float, y0: Float, x1: Float, y1: Float) {
        mask.shader = LinearGradient(x0, y0, x1, y1, Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), mask)
    }
}
