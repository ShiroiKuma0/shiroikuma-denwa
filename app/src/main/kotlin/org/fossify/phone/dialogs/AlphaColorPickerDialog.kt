package org.fossify.phone.dialogs

import org.fossify.commons.extensions.colorPickerRing
import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import java.util.LinkedList
import java.util.Locale
import org.fossify.commons.extensions.beGone
import org.fossify.commons.extensions.beVisible
import org.fossify.commons.extensions.getAlertDialogBuilder
import org.fossify.commons.helpers.UiRole
import org.fossify.commons.helpers.uiColor
import org.fossify.commons.extensions.onGlobalLayout
import org.fossify.commons.extensions.onTextChangeListener
import org.fossify.commons.extensions.setFillWithStroke
import org.fossify.commons.extensions.setupDialogStuff
import org.fossify.phone.databinding.DialogColorPickerAlphaBinding
import org.fossify.phone.extensions.ThemeSlot
import org.fossify.phone.extensions.config
import org.fossify.phone.extensions.themeColor
import org.fossify.phone.helpers.PALETTE_BLACK
import org.fossify.phone.helpers.SHARE_SWATCHES

private const val ALPHA_MAX = 255
private const val HEX_LENGTH = 6
private const val HUE_MAX = 360f
private const val HUE_EPSILON = 0.001f
private const val RGB_MASK = 0xFFFFFF
private const val ALPHA_SHIFT = 24
private const val HSV_SIZE = 3
private const val RED_SHIFT = 16
private const val GREEN_SHIFT = 8
private const val PREVIEW_DP = 40f
private const val SWATCH_DP = 34f
private const val SWATCH_GAP_DP = 6f
private const val RECENT_COLORS_NUMBER = 5

// A commons-style HSV colour picker with swatches, sliders for red, green and blue and one for the transparency; returns an
// ARGB int. Above the scrolling part stands what is being coloured ([previewOf]; a disc of the colour where there is nothing
// to show) and follows every movement. The square, the sliders, the swatches and the hex field follow each other.
@SuppressLint("ClickableViewAccessibility")
@Suppress("TooManyFunctions", "EmptyFunctionBlock", "SwallowedException")
class AlphaColorPickerDialog(
    private val activity: Activity,
    private val color: Int,
    private val addDefaultColorButton: Boolean = false,
    private val previewOf: ((color: Int) -> View)? = null,
    private val callback: (wasPositive: Boolean, color: Int) -> Unit,
) {
    private val binding = DialogColorPickerAlphaBinding.inflate(activity.layoutInflater)
    private val currentColorHsv = FloatArray(HSV_SIZE)
    private var currentAlpha = Color.alpha(color)

    // Kept beside the HSV values: going through those can move a channel by one, under the finger on its slider.
    private var currentRgb = color and RGB_MASK
    private var isFollowing = false
    private val preview = FrameLayout(activity)
    private val channels by lazy {
        listOf(
            Channel(binding.colorPickerRedSeekbar, binding.colorPickerRedValue, RED_SHIFT),
            Channel(binding.colorPickerGreenSeekbar, binding.colorPickerGreenValue, GREEN_SHIFT),
            Channel(binding.colorPickerBlueSeekbar, binding.colorPickerBlueValue, 0),
        )
    }
    private var dialog: AlertDialog? = null
    private var isCursorPlaced = false
    private var ignoreHexChanges = false

    init {
        // The ring on the chosen point is built from the roles (commons sk18), not an XML drawable
        binding.colorPickerCursor.setImageDrawable(colorPickerRing(activity))
        Color.colorToHSV(color, currentColorHsv)

        binding.apply {
            colorPickerSquare.setHue(currentColorHsv[0])
            colorPickerOldHex.text = hexOf(color)
            colorPickerOldColor.setBackgroundColor(color)

            colorPickerAlphaSeekbar.max = ALPHA_MAX
            colorPickerAlphaSeekbar.progress = currentAlpha
            colorPickerAlphaValue.text = currentAlpha.toString()
            colorPickerAlphaSeekbar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                    currentAlpha = progress
                    colorPickerAlphaValue.text = progress.toString()
                    updateNewColor()
                }

                override fun onStartTrackingTouch(seekBar: SeekBar) {}
                override fun onStopTrackingTouch(seekBar: SeekBar) {}
            })

            colorPickerHue.setOnTouchListener { _, event -> onHueTouch(event) }
            colorPickerSquare.setOnTouchListener { _, event -> onSquareTouch(event) }

            setHexField(hexOf(color))
            colorPickerNewHex.onTextChangeListener { text ->
                if (!ignoreHexChanges && text.length == HEX_LENGTH) {
                    onHexEntered(text)
                }
            }

            colorPickerHolder.onGlobalLayout {
                if (!isCursorPlaced) {
                    isCursorPlaced = true
                    moveHueCursor()
                    moveColorCursor()
                }
            }
            channels.forEach { it.listen() }
            updateNewColor()
            setupRecentColors()
            setupSwatches()
        }

        val builder = activity.getAlertDialogBuilder()
            .setPositiveButton(org.fossify.commons.R.string.ok) { _, _ ->
                val picked = currentColor()
                addRecentColor(picked)
                callback(true, picked)
            }
            .setNegativeButton(org.fossify.commons.R.string.cancel, null)
        if (addDefaultColorButton) {
            builder.setNeutralButton(org.fossify.commons.R.string.default_color) { _, _ -> callback(false, color) }
        }

        builder.apply {
            activity.setupDialogStuff(withPreview(), this) { alertDialog ->
                dialog = alertDialog
            }
        }
    }

    // The preview stays in sight when the controls scroll.
    private fun withPreview() = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        val side = activity.resources.getDimensionPixelSize(org.fossify.commons.R.dimen.activity_margin)
        preview.setPadding(side, side, side, 0)
        addView(preview, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(binding.root, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    private fun showPreview() {
        val now = currentColor()
        preview.removeAllViews()
        if (previewOf != null) {
            preview.addView(
                previewOf.invoke(now), FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
        } else {
            val size = Math.round(PREVIEW_DP * activity.resources.displayMetrics.density)
            preview.addView(ImageView(activity).apply { setImageDrawable(disc(now)) }, FrameLayout.LayoutParams(size, size))
        }
    }

    private fun disc(fill: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(fill)
        setStroke(activity.resources.displayMetrics.density.toInt().coerceAtLeast(1), activity.themeColor(ThemeSlot.SHARE_TILE))
    }

    private fun setupSwatches() {
        val density = activity.resources.displayMetrics.density
        val size = Math.round(SWATCH_DP * density)
        for (each in intArrayOf(PALETTE_BLACK) + SHARE_SWATCHES) {
            val dot = ImageView(activity)
            dot.setImageDrawable(disc(each))
            dot.setOnClickListener { applyColor(each) }
            binding.colorPickerSwatches.addView(dot, LinearLayout.LayoutParams(size, size).apply { marginEnd = Math.round(SWATCH_GAP_DP * density) })
        }
    }

    /** One slider, 0 to 255: the eight bits of the colour above [shift]. */
    private inner class Channel(private val slider: SeekBar, private val value: TextView, private val shift: Int) {
        fun listen() {
            slider.max = ALPHA_MAX
            slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                    if (isFollowing) return
                    takeRgb((currentRgb and (ALPHA_MAX shl shift).inv()) or (progress shl shift))
                    setHexField(currentHex())
                }

                override fun onStartTrackingTouch(seekBar: SeekBar) {}
                override fun onStopTrackingTouch(seekBar: SeekBar) {}
            })
        }

        fun show() {
            val part = (currentRgb ushr shift) and ALPHA_MAX
            slider.progress = part
            value.text = part.toString()
        }
    }

    // A colour that did not come from the square: that follows it.
    private fun takeRgb(rgb: Int) {
        currentRgb = rgb and RGB_MASK
        Color.colorToHSV(currentRgb or (ALPHA_MAX shl ALPHA_SHIFT), currentColorHsv)
        binding.colorPickerSquare.setHue(currentColorHsv[0])
        moveHueCursor()
        moveColorCursor()
        updateNewColor()
    }

    private fun onHueTouch(event: MotionEvent): Boolean {
        if (event.action != MotionEvent.ACTION_DOWN && event.action != MotionEvent.ACTION_MOVE) {
            return false
        }
        val height = binding.colorPickerHue.measuredHeight.toFloat()
        if (height <= 0f) {
            return true
        }
        val y = event.y.coerceIn(0f, height - HUE_EPSILON)
        var hue = HUE_MAX - HUE_MAX / height * y
        if (hue >= HUE_MAX) {
            hue = HUE_MAX - HUE_EPSILON
        }
        currentColorHsv[0] = hue
        currentRgb = Color.HSVToColor(currentColorHsv) and RGB_MASK
        binding.colorPickerSquare.setHue(hue)
        moveHueCursor()
        setHexField(currentHex())
        updateNewColor()
        return true
    }

    private fun onSquareTouch(event: MotionEvent): Boolean {
        if (event.action != MotionEvent.ACTION_DOWN && event.action != MotionEvent.ACTION_MOVE) {
            return false
        }
        val width = binding.colorPickerSquare.measuredWidth.toFloat()
        val height = binding.colorPickerSquare.measuredHeight.toFloat()
        if (width <= 0f || height <= 0f) {
            return true
        }
        val x = event.x.coerceIn(0f, width)
        val y = event.y.coerceIn(0f, height)
        currentColorHsv[1] = 1f / width * x
        currentColorHsv[2] = 1f - 1f / height * y
        currentRgb = Color.HSVToColor(currentColorHsv) and RGB_MASK
        moveColorCursor()
        setHexField(currentHex())
        updateNewColor()
        return true
    }

    private fun onHexEntered(text: String) {
        try {
            takeRgb(Color.parseColor("#$text"))
        } catch (e: IllegalArgumentException) {
            // ignore an incomplete/invalid hex while the user is still typing
        }
    }

    private fun moveHueCursor() {
        val hue = binding.colorPickerHue
        val hueHeight = hue.measuredHeight.toFloat()
        var y = hueHeight - currentColorHsv[0] * hueHeight / HUE_MAX
        if (y >= hueHeight) {
            y = hueHeight - HUE_EPSILON
        }
        val cursor = binding.colorPickerHueCursor
        cursor.x = (hue.left - cursor.width).toFloat()
        cursor.y = hue.top + y - cursor.height / 2f
    }

    private fun moveColorCursor() {
        val square = binding.colorPickerSquare
        val x = currentColorHsv[1] * square.measuredWidth
        val y = (1f - currentColorHsv[2]) * square.measuredHeight
        val cursor = binding.colorPickerCursor
        cursor.x = square.left + x - cursor.width / 2f
        cursor.y = square.top + y - cursor.height / 2f
    }

    private fun updateNewColor() {
        binding.colorPickerNewColor.setBackgroundColor(currentColor())
        isFollowing = true
        channels.forEach { it.show() }
        isFollowing = false
        showPreview()
    }

    private fun currentColor() = (currentAlpha shl ALPHA_SHIFT) or currentRgb

    private fun currentHex() = hexOf(currentRgb)

    private fun hexOf(value: Int) = String.format(Locale.US, "%06X", value and RGB_MASK)

    private fun setHexField(hex: String) {
        ignoreHexChanges = true
        binding.colorPickerNewHex.setText(hex)
        ignoreHexChanges = false
    }

    // Show recently used colours as clickable dots above the canvas (shared across all colour dialogs).
    private fun setupRecentColors() {
        val recentColors = activity.config.colorPickerRecentColors
        if (recentColors.isEmpty()) {
            binding.recentColors.beGone()
            return
        }

        binding.recentColors.beVisible()
        val backgroundColor = activity.uiColor(UiRole.DIALOG_GROUND)
        val size = activity.resources.getDimensionPixelSize(org.fossify.commons.R.dimen.colorpicker_hue_width)
        recentColors.take(RECENT_COLORS_NUMBER).forEach { recentColor ->
            val dot = ImageView(activity)
            dot.id = View.generateViewId()
            dot.layoutParams = ViewGroup.LayoutParams(size, size)
            dot.setFillWithStroke(recentColor, backgroundColor)
            dot.setOnClickListener { applyColor(recentColor) }
            binding.recentColors.addView(dot)
            binding.recentColorsFlow.addView(dot)
        }
    }

    // Adopt a recent colour or a swatch: restore its hue/saturation/value and its alpha.
    private fun applyColor(color: Int) {
        currentAlpha = Color.alpha(color)
        binding.colorPickerAlphaSeekbar.progress = currentAlpha
        binding.colorPickerAlphaValue.text = currentAlpha.toString()
        takeRgb(color)
        setHexField(currentHex())
    }

    private fun addRecentColor(color: Int) {
        val recentColors = LinkedList<Int>()
        recentColors.add(color)
        activity.config.colorPickerRecentColors.forEach { existing ->
            if (existing != color && recentColors.size < RECENT_COLORS_NUMBER) {
                recentColors.add(existing)
            }
        }
        activity.config.colorPickerRecentColors = recentColors
    }
}
