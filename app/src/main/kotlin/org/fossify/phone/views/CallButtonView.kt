package org.fossify.phone.views

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.widget.TextViewCompat
import org.fossify.commons.extensions.adjustAlpha
import org.fossify.commons.extensions.circleDrawable

/**
 * A round button of the call screen with its label beneath. Outlined, or filled — the call screen is the
 * only place where a button is ever filled: Answer, Decline, End, and a control that is on (白い熊,
 * 2026-12-30). `android:src` and `android:text` give the icon and the label; colours come from code.
 * The whole column takes the tap.
 */
@SuppressLint("ResourceType") // android:src and android:text, read by their place in the array
class CallButtonView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {
    private val density = resources.displayMetrics.density
    private val icon = ImageView(context)
    private val label = TextView(context)
    private var sizePx = 0

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        isClickable = true
        isFocusable = true

        // the ring shows the press of the whole column
        icon.isDuplicateParentStateEnabled = true
        icon.scaleType = ImageView.ScaleType.FIT_CENTER
        addView(icon, LayoutParams(0, 0))

        label.gravity = Gravity.CENTER
        label.maxLines = 1
        label.ellipsize = TextUtils.TruncateAt.END
        label.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
            label, LABEL_MIN_SP, LABEL_MAX_SP, 1, TypedValue.COMPLEX_UNIT_SP,
        )
        addView(label, LayoutParams(LayoutParams.MATCH_PARENT, (LABEL_HEIGHT_DP * density).toInt()).apply {
            topMargin = (LABEL_GAP_DP * density).toInt()
        })

        // the attributes have to stand in ascending order of their ids
        val values = context.obtainStyledAttributes(attrs, intArrayOf(android.R.attr.src, android.R.attr.text))
        try {
            icon.setImageDrawable(values.getDrawable(0))
            label.text = values.getText(1)
        } finally {
            values.recycle()
        }
    }

    fun setButtonSize(dp: Int) {
        sizePx = (dp * density).toInt()
        requestLayout()
    }

    fun setIcon(@DrawableRes res: Int) = icon.setImageResource(res)

    fun setLabel(@StringRes res: Int) = label.setText(res)

    /** An action, or a control that is off: a ring and its icon in [color]. */
    fun setOutlined(color: Int, labelColor: Int) {
        val ring = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.TRANSPARENT)
            setStroke((RING_DP * density).toInt().coerceAtLeast(1), color)
        }
        paint(ring, color, color, labelColor)
    }

    /** A decision, or a control that is on: a disc in [ground] with the icon in [iconColor]. */
    fun setFilled(ground: Int, iconColor: Int, labelColor: Int) =
        paint(circleDrawable(ground), iconColor, iconColor, labelColor)

    private fun paint(shape: android.graphics.drawable.Drawable, iconColor: Int, press: Int, labelColor: Int) {
        val ripple = ColorStateList.valueOf(press.adjustAlpha(RIPPLE_ALPHA))
        icon.background = RippleDrawable(ripple, shape, circleDrawable(Color.WHITE))
        icon.setColorFilter(iconColor)
        label.setTextColor(labelColor)
    }

    // The ring keeps its size where the column is wide enough, and shrinks with it where it is not.
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val limited = MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED
        val size = if (limited) minOf(sizePx, MeasureSpec.getSize(widthMeasureSpec)) else sizePx
        icon.layoutParams.width = size
        icon.layoutParams.height = size
        val inset = (size * ICON_INSET).toInt()
        icon.setPadding(inset, inset, inset, inset)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private companion object {
        const val RING_DP = 2f
        const val RIPPLE_ALPHA = 0.3f
        const val ICON_INSET = 0.27f
        const val LABEL_HEIGHT_DP = 22
        const val LABEL_GAP_DP = 4
        const val LABEL_MIN_SP = 9
        const val LABEL_MAX_SP = 16
    }
}
