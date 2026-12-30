package org.fossify.phone.views

import android.content.Context
import android.graphics.Rect
import android.util.AttributeSet
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.fossify.phone.R
import kotlin.math.roundToInt

private fun View.dp(value: Float): Int = (value * resources.displayMetrics.density).roundToInt()

/** The height [view] wants at [width]. */
private fun heightOf(view: View, width: Int, limit: Int): Int {
    if (view.visibility == View.GONE) return 0
    view.measure(
        MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
        MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST),
    )
    return view.measuredHeight
}

/**
 * The one arrangement of the call screen (白い熊, 2026-12-30; 臨電話's `SkCallScreenLayout`, without
 * the video).
 *
 * Narrow: the picture runs from the top to both sides and fades into the ground, the name stands over
 * its lower end, the controls are at the bottom. From [WIDE_DP] on, or on its side: the picture at the
 * left, name and controls in a pane at the right. It is worked out from the size this view is given,
 * so one layout file serves the folded and the unfolded screen.
 */
class CallScreenLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ViewGroup(context, attrs) {
    private val places = HashMap<View, Rect>()

    private lateinit var poster: PosterView
    private lateinit var standIn: View
    private lateinit var text: View
    private lateinit var controls: View

    /** The width of the pane at the right; 0 when everything is stacked. */
    var paneWidth = 0
        private set

    override fun onFinishInflate() {
        super.onFinishInflate()
        poster = findViewById(R.id.caller_poster)
        standIn = findViewById(R.id.caller_avatar)
        text = findViewById(R.id.call_text)
        controls = findViewById(R.id.call_controls)
    }

    private fun place(view: View, left: Int, top: Int, width: Int, height: Int) {
        places[view] = Rect(left, top, left + width.coerceAtLeast(0), top + height.coerceAtLeast(0))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        places.clear()
        paneWidth = 0
        if (w >= dp(WIDE_DP) || w > h) arrangeSideBySide(w, h) else arrangeStacked(w, h)

        for (index in 0 until childCount) {
            val child = getChildAt(index)
            if (child.visibility == GONE) continue
            val rect = places[child]
            child.measure(
                MeasureSpec.makeMeasureSpec(rect?.width() ?: 0, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(rect?.height() ?: 0, MeasureSpec.EXACTLY),
            )
        }
    }

    private fun arrangeStacked(w: Int, h: Int) {
        val controlsHeight = heightOf(controls, w, h)
        val controlsTop = h - controlsHeight
        place(controls, 0, controlsTop, w, controlsHeight)

        // The name reaches up over the faded end of the picture — further where the screen is short,
        // so that the picture can still run to both sides.
        val textHeight = heightOf(text, w, h)
        val free = controlsTop - textHeight
        if (hasPicture()) {
            val end = placePicture(w, minOf(free + dp(MAX_OVERLAP_DP), h), centred = false)
            place(text, 0, minOf(end - dp(OVERLAP_DP), free), w, textHeight)
        } else {
            placeStandIn(topInset(), w, free)
            place(text, 0, free, w, textHeight)
        }
    }

    private fun arrangeSideBySide(w: Int, h: Int) {
        val pane = minOf(dp(PANE_DP), w / 2)
        val left = w - pane
        paneWidth = pane
        val top = topInset()
        val controlsHeight = heightOf(controls, pane, h)
        val textHeight = heightOf(text, pane, h)
        val gap = dp(PANE_GAP_DP)
        val total = textHeight + gap + controlsHeight
        val overlap = if (hasPicture()) dp(OVERLAP_DP) else 0

        var pictureBottom = h
        if (total <= h - top) {
            val start = top + (h - top - total) / 2
            place(text, left, start, pane, textHeight)
            place(controls, left, start + textHeight + gap, pane, controlsHeight)
        } else {
            // A low, wide screen: the name goes under the picture, the pane is the controls'.
            place(controls, left, maxOf(0, h - controlsHeight), pane, minOf(controlsHeight, h))
            val under = heightOf(text, left, h)
            place(text, 0, h - under, left, under)
            pictureBottom = h - under + overlap
        }

        if (hasPicture()) {
            placePicture(left + dp(BLEED_DP), pictureBottom, centred = true)
        } else {
            placeStandIn(0, left, pictureBottom)
        }
    }

    private fun topInset(): Int = ViewCompat.getRootWindowInsets(this)
        ?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())?.top ?: 0

    private fun hasPicture(): Boolean {
        val drawable = poster.drawable ?: return false
        return poster.visibility == VISIBLE && drawable.intrinsicWidth > 0 && drawable.intrinsicHeight > 0
    }

    private fun placeStandIn(top: Int, w: Int, bottom: Int) {
        val h = (bottom - top).coerceAtLeast(0)
        val size = minOf(dp(STAND_IN_DP), (minOf(w, h) * STAND_IN_PART).toInt())
        place(standIn, (w - size) / 2, top + (h - size) / 2, size, size)
    }

    /**
     * Fits the picture into the box from the top left corner that is [w] wide and [h] high — in its
     * middle when [centred], otherwise from its top. Answers where the picture ends.
     */
    private fun placePicture(w: Int, h: Int, centred: Boolean): Int {
        val drawable = poster.drawable
        val scale = minOf(w.toFloat() / drawable.intrinsicWidth, h.toFloat() / drawable.intrinsicHeight)
        val pw = minOf(w, (drawable.intrinsicWidth * scale).roundToInt())
        val ph = minOf(h, (drawable.intrinsicHeight * scale).roundToInt())
        val px = (w - pw) / 2
        val py = if (centred) (h - ph) / 2 else 0
        place(poster, px, py, pw, ph)
        val slack = dp(1f)
        poster.setEdges(
            PosterView.Edges(
                left = px > slack,
                top = py > slack,
                right = px + pw < measuredWidth - slack,
                bottom = py + ph < measuredHeight - slack,
                veil = ((topInset() * VEIL_PART).toInt() - py).coerceAtLeast(0),
            )
        )
        return py + ph
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            if (child.visibility == GONE) continue
            val rect = places[child] ?: Rect()
            child.layout(rect.left, rect.top, rect.right, rect.bottom)
        }
    }

    companion object {
        /** From this width on, the picture and the controls stand side by side. */
        const val WIDE_DP = 600f
        private const val PANE_DP = 420f
        private const val PANE_GAP_DP = 28f

        /** How far the name reaches up over the faded end of the picture. */
        private const val OVERLAP_DP = 48f
        private const val MAX_OVERLAP_DP = 120f

        /** How far the faded right end of the picture reaches in under the pane. */
        private const val BLEED_DP = 28f
        private const val STAND_IN_DP = 200f
        private const val STAND_IN_PART = 0.7f

        /** How far below the status bar the veil under its icons reaches, in heights of that bar. */
        private const val VEIL_PART = 1.5f
    }
}
