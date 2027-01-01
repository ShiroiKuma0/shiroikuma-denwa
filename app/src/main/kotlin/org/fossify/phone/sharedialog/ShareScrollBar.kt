package org.fossify.phone.sharedialog

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.core.graphics.ColorUtils
import org.fossify.commons.helpers.UiRole
import org.fossify.commons.helpers.isQPlus
import org.fossify.commons.helpers.uiColor
import org.fossify.phone.extensions.ThemeSlot
import org.fossify.phone.extensions.themeColor
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private const val GRIP_DP = 72f
private const val WIDE_DP = 6f
private const val WIDE_HELD_DP = 8f
private const val LINE_DP = 1.25f
private const val TOUCH_DP = 20f
private const val TOUCH_MORE_DP = 10f
private const val COUNT_GAP_DP = 12f
private const val COUNT_SP = 17f
private const val HALO_STEPS = 12
private const val HALO_COVER = 0.97f
private const val HALO_CORE_DP = 3f
private const val HALO_SPREAD_DP = 11f
private const val HALO_HALF_DP = 10f
private const val OPAQUE = 255

/**
 * The scroll bar of the share dialog, after 白い熊 記事's (sk/SkScrollBar.java): a grip on a thin line at the right, to be
 * dragged; every other touch goes through to what lies below. Beside the button in the corner floats how far one is: bare
 * digits, the ground coming up softly around them — no frame, for a framed one looks like a pill to be tapped.
 */
@SuppressLint("ViewConstructor")
internal class ShareScrollBar(context: Context, private val target: View, private val source: Source) : View(context) {
    interface Source {
        /** How far it is scrolled, 0 to 1; below 0 when everything fits. */
        fun part(): Float
        fun scrollTo(part: Float)

        /** The floating text; empty: none. */
        fun count(): String

        /** The button in the bottom right corner; the count stands beside it, level with its top edge. */
        val corner: View
    }

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val letters = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, COUNT_SP, resources.displayMetrics)
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.RIGHT
    }
    private val lineColor = context.uiColor(UiRole.LIST_DIVIDER)
    private val gripColor = context.uiColor(UiRole.SCROLL_THUMB)
    private val countColor = context.themeColor(ThemeSlot.COUNT_TEXT)
    private val groundColor = context.themeColor(ThemeSlot.COUNT_GROUND)
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val box = RectF()
    private val here = IntArray(2)
    private val there = IntArray(2)

    private var top = 0f
    private var tall = 0f
    private var grip = 0f
    private var gripTop = 0f
    private var hasGrip = false

    // A touch on the grip is a drag or a sideways swipe; which, the first few dp tell.
    private var down = false
    private var sideways = false
    private var held = false
    private var downX = 0f
    private var downY = 0f
    private var heldAt = 0f
    private var heldPart = 0f

    private fun measureBar() {
        getLocationInWindow(here)
        target.getLocationInWindow(there)
        top = (there[1] - here[1]).toFloat()
        tall = min(target.height.toFloat(), height - top)
        grip = min(GRIP_DP * density, tall / 3)
        val part = if (held) heldPart else source.part()
        hasGrip = part >= 0 && tall > 0
        gripTop = top + part * (tall - grip)
    }

    override fun onDraw(canvas: Canvas) {
        measureBar()
        if (tall <= 0) return
        if (hasGrip) drawGrip(canvas)
        drawCount(canvas)
        if (isQPlus()) {
            val more = TOUCH_MORE_DP * density
            val grabbed = Rect(width - (TOUCH_DP * density).toInt(), (gripTop - more).toInt(), width, (gripTop + grip + more).toInt())
            systemGestureExclusionRects = if (hasGrip) listOf(grabbed) else emptyList()
        }
    }

    private fun drawGrip(canvas: Canvas) {
        val right = width.toFloat()
        val middle = right - WIDE_DP * density / 2
        val wide = (if (held) WIDE_HELD_DP else WIDE_DP) * density
        val half = LINE_DP * density / 2
        paint.color = lineColor
        canvas.drawRect(middle - half, top, middle + half, top + tall, paint)
        // A rim in the ground's colour keeps it apart from letters and bright icons.
        paint.color = groundColor
        box.set(right - wide - density, gripTop - density, right + density, gripTop + grip + density)
        canvas.drawRoundRect(box, wide / 2 + density, wide / 2 + density, paint)
        paint.color = gripColor
        box.set(right - wide, gripTop, right, gripTop + grip)
        canvas.drawRoundRect(box, wide / 2, wide / 2, paint)
    }

    private fun drawCount(canvas: Canvas) {
        val text = source.count()
        if (text.isEmpty()) return
        source.corner.getLocationInWindow(there)
        val right = there[0] - here[0] - COUNT_GAP_DP * density
        val middle = (there[1] - here[1]).toFloat()
        drawHalo(canvas, right - letters.measureText(text), right, middle)
        letters.color = countColor
        canvas.drawText(text, right, middle - (letters.ascent() + letters.descent()) / 2, letters)
    }

    // The ground behind the digits, whole beneath them and gone 14 dp further out. Laid down in layers from the outside in,
    // because a blur is not drawn by every version of the system.
    private fun drawHalo(canvas: Canvas, left: Float, right: Float, middle: Float) {
        val half = HALO_HALF_DP * density
        var covered = 0f
        for (step in 1..HALO_STEPS) {
            val t = step / HALO_STEPS.toFloat()
            val cover = t * t * (3 - 2 * t) * HALO_COVER
            val out = (HALO_CORE_DP + HALO_SPREAD_DP * (1 - t)) * density
            paint.color = faded(groundColor, (cover - covered) / (1 - covered))
            covered = cover
            box.set(left - out, middle - half - out, right + out, middle + half + out)
            canvas.drawRoundRect(box, half + out, half + out, paint)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean = when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> grab(event)
        MotionEvent.ACTION_MOVE -> {
            if (down && !sideways) drag(event)
            down
        }

        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> down.also { letGo() }
        else -> down
    }

    private fun grab(event: MotionEvent): Boolean {
        measureBar()
        val more = TOUCH_MORE_DP * density
        val onGrip = event.x >= width - TOUCH_DP * density && event.y in (gripTop - more)..(gripTop + grip + more)
        if (!hasGrip || !onGrip) return false
        down = true
        sideways = false
        downX = event.x
        downY = event.y
        parent?.requestDisallowInterceptTouchEvent(true)
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        return true
    }

    private fun drag(event: MotionEvent) {
        measureBar()
        if (!held) {
            val aside = abs(event.x - downX)
            val along = abs(event.y - downY)
            if (max(aside, along) < slop) return
            if (aside > along) {
                sideways = true
                return
            }
            heldAt = event.y - gripTop // from here on, so that the grip does not jump
            heldPart = source.part()
            held = true
        }
        val part = ((event.y - heldAt - top) / max(1f, tall - grip)).coerceIn(0f, 1f)
        if (part != heldPart) {
            heldPart = part
            source.scrollTo(part)
        }
        invalidate()
    }

    private fun letGo() {
        down = false
        sideways = false
        if (!held) return
        // The last jump has been laid out by then, and what is left to the place is little.
        post {
            source.scrollTo(heldPart)
            held = false
            invalidate()
        }
    }
}

/** [color] with [part] (0 to 1) of its own strength. */
internal fun faded(color: Int, part: Float): Int = ColorUtils.setAlphaComponent(color, (part.coerceIn(0f, 1f) * OPAQUE).toInt())
