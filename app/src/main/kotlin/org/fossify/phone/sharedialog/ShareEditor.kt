package org.fossify.phone.sharedialog

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.ActivityResultLauncher
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.extensions.getAlertDialogBuilder
import org.fossify.commons.extensions.pillDrawable
import org.fossify.commons.extensions.setupDialogStuff
import org.fossify.commons.extensions.toast
import org.fossify.commons.helpers.UiRole
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.commons.helpers.uiColor
import org.fossify.commons.views.MyEditText
import org.fossify.phone.R
import org.fossify.phone.dialogs.AlphaColorPickerDialog
import org.fossify.phone.extensions.ThemeSlot
import org.fossify.phone.extensions.themeColor
import org.fossify.phone.filedialog.OpenFile
import org.fossify.phone.filedialog.OpenRequest
import org.fossify.phone.filedialog.SkFileKind
import org.fossify.phone.helpers.PALETTE_HEAVY_BLUE
import org.fossify.phone.helpers.PALETTE_LIGHT_BLUE
import org.fossify.phone.helpers.PALETTE_ORANGE
import org.fossify.phone.helpers.PALETTE_ROSE
import org.fossify.phone.helpers.SHARE_SWATCHES
import org.fossify.phone.views.applyOutlinedSwitch

private const val DIMMED = 0.38f
private const val THIN_DP = 1.25f
private const val MIDDLE_DP = 2f
private const val THICK_DP = 3f
private const val TILE_DP = 44f
private const val SWATCH_DP = 34f

/**
 * The editor of a pill of the share dialog, “Edit…” in the menu of a long press. The form was chosen by 白い熊 on 2026-12-31
 * and is the same in every sister app (black-yellow-theme skill, “The editor of a share pill”): everything open, nothing
 * behind a further tap. After 白い熊 書類管理 (skui/SkShareEditor.kt).
 *
 * It opens by itself, on a target that is not saved yet ([isNew]), when the app that was asked for a destination says that it
 * is a protected one: Cancel then keeps nothing of it. Nothing is written before Save; “Reset” puts the form back to how the
 * pill is by itself.
 */
@Suppress("TooManyFunctions")
internal class ShareEditor(
    private val activity: BaseSimpleActivity,
    private var pill: SharePill,
    private val isNew: Boolean,
    isProtected: Boolean,
    private val saved: () -> Unit,
) {
    private val density = activity.resources.displayMetrics.density
    private val oldKey = pill.key
    private val before = if (isNew) null else ShareLinks.edits(activity)[pill.key]

    private var icon = before?.icon
    private var color = before?.color

    // the icon of some app or a picture of one's own, in the place of [icon]
    private var picture = before?.picture
    private var isAppIcon = before?.appIcon == true

    private val note = TextView(activity)
    private val preview = FrameLayout(activity)
    private val sendTo = FrameLayout(activity)
    private val name = MyEditText(activity)
    private val icons = Flow(6f)
    private val otherIcons = Flow(8f)
    private val colors = LinearLayout(activity)
    private val frameSwitch = SwitchCompat(activity)
    private val textSwitch = SwitchCompat(activity)
    private val frameRow = switchRow(frameSwitch, R.string.share_color_frame, before?.frame == true)
    private val textRow = switchRow(textSwitch, R.string.share_color_text, before?.text == true)
    private val reset = footPill(R.string.share_editor_reset, main = false) { reset() }
    private val cancel = footPill(org.fossify.commons.R.string.cancel, main = false) { dialog?.dismiss() }
    private val save = footPill(if (isNew) R.string.share_editor_add else org.fossify.commons.R.string.save, main = true) { save() }
    private var dialog: AlertDialog? = null

    init {
        fillNote(isProtected)
        fillName()
        rebuildSendTo()
        rebuildIcons()
        rebuildColors()
        refresh()
        // what does not fit scrolls, the foot stays
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(ScrollView(activity).apply { addView(form()) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(Foot(), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        activity.setupDialogStuff(
            content, activity.getAlertDialogBuilder(), titleText = activity.getString(R.string.share_editor_title)
        ) { opened ->
            dialog = opened
            opened.findViewById<TextView>(org.fossify.commons.R.id.dialog_title_textview)
                ?.iconBefore(org.fossify.commons.R.drawable.ic_edit_vector, activity.uiColor(UiRole.DIALOG_TITLE))
            fitShareWindow(activity, opened)
        }
    }

    // ---- the parts ----

    private fun dp(value: Float) = Math.round(value * density)

    private fun box(frame: Int, widthDp: Float, cornerDp: Float) = GradientDrawable().apply {
        cornerRadius = cornerDp * density
        setColor(Color.TRANSPARENT)
        setStroke(dp(widthDp).coerceAtLeast(1), frame)
    }

    private fun form() = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20f), dp(4f), dp(20f), dp(8f))
        // the field is not to open the keyboard by itself
        isFocusableInTouchMode = true
        addView(note, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(preview)
        if (pill.link != null) {
            addView(caption(R.string.share_send_to))
            addView(sendTo)
        }
        addView(caption(org.fossify.commons.R.string.name))
        addView(name, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(caption(R.string.share_icon))
        addView(icons, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(otherIcons, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8f) })
        addView(caption(R.string.share_color))
        colors.gravity = Gravity.CENTER_VERTICAL
        addView(HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            addView(colors)
        })
        addView(frameRow)
        addView(textRow)
    }

    private fun caption(@StringRes res: Int) = TextView(activity).apply {
        setText(res)
        textSize = 13f
        setTextColor(activity.themeColor(ThemeSlot.SETTINGS_NOTE))
        setPadding(0, dp(12f), 0, dp(4f))
    }

    private fun label(text: CharSequence, size: Float, color: Int) = TextView(activity).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
    }

    private fun fillNote(isProtected: Boolean) {
        val color = activity.themeColor(ThemeSlot.SHARE_CAUTION)
        note.setText(R.string.share_protected)
        note.textSize = 14f
        note.setTextColor(color)
        note.setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
        note.background = box(color, THIN_DP, 14f)
        note.iconBefore(R.drawable.ic_glyph_lock_vector, color)
        note.isVisible = isProtected
    }

    private fun fillName() {
        // the frame is the field's line, which the commons paint on the background in the same colour
        fun frame(focused: Boolean) {
            name.background = box(activity.uiColor(UiRole.FIELD_LINE), if (focused) MIDDLE_DP else THIN_DP, 14f)
            name.setPadding(dp(12f), dp(9f), dp(12f), dp(9f))
        }
        name.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        name.isSingleLine = true
        name.textSize = 17f
        frame(false)
        name.setOnFocusChangeListener { _, focused -> frame(focused) }
        name.setText(pill.shownName(before))
        name.doAfterTextChanged { refresh() }
    }

    private fun switchRow(switch: SwitchCompat, @StringRes res: Int, isOn: Boolean): View {
        switch.applyOutlinedSwitch()
        switch.isChecked = isOn
        switch.setOnCheckedChangeListener { _, _ -> refresh() }
        return LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4f), 0, dp(4f))
            addView(switch)
            addView(TextView(activity).apply {
                setText(res)
                textSize = 16f
                setTextColor(activity.uiColor(UiRole.DIALOG_TEXT))
                setPaddingRelative(dp(12f), 0, 0, 0)
            })
            setOnClickListener { if (switch.isEnabled) switch.toggle() }
        }
    }

    private fun footPill(@StringRes res: Int, main: Boolean, run: () -> Unit) = TextView(activity).apply {
        setText(res)
        textSize = 16f
        maxLines = 1
        gravity = Gravity.CENTER
        minHeight = dp(36f)
        setPadding(dp(20f), dp(6f), dp(20f), dp(6f))
        setTextColor(activity.uiColor(UiRole.DIALOG_BUTTON_TEXT))
        if (main) setTypeface(typeface, Typeface.BOLD)
        background = activity.pillDrawable(
            activity.uiColor(UiRole.DIALOG_BUTTON_FRAME), activity.uiColor(UiRole.DIALOG_BUTTON_GROUND), main
        )
        setOnClickListener { run() }
    }

    private fun rebuildSendTo() {
        val link = pill.link ?: return
        val ink = activity.uiColor(UiRole.BUTTON_TEXT)
        val app = pill.appIcon() ?: SharePill.glyph(activity, org.fossify.commons.R.drawable.ic_share_vector, null)
        sendTo.removeAllViews()
        sendTo.addView(LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPaddingRelative(dp(12f), dp(7f), dp(14f), dp(7f))
            background = activity.pillDrawable(activity.uiColor(UiRole.BUTTON_FRAME), activity.uiColor(UiRole.BUTTON_GROUND), false)
            addView(
                ImageView(activity).apply { setImageDrawable(app) },
                LinearLayout.LayoutParams(dp(22f), dp(22f)).apply { marginEnd = dp(8f) },
            )
            addView(label(link.name, 15f, ink), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(label("›", 20f, ink))
            setOnClickListener { chooseDestination(link) }
        })
    }

    private fun rebuildIcons() {
        icons.removeAllViews()
        for (key in listOf(null) + SharePill.GLYPHS.keys) {
            val chosen = picture == null && key == icon
            val drawable = if (key == null) pill.ownIcon(activity) else SharePill.glyph(activity, SharePill.glyphOf(key), color)
            icons.addView(ImageView(activity).apply {
                setImageDrawable(drawable)
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(9f), dp(9f), dp(9f), dp(9f))
                background = box(
                    activity.themeColor(if (chosen) ThemeSlot.SHARE_CHOSEN else ThemeSlot.SHARE_TILE), if (chosen) THICK_DP else 1f, 10f
                )
                isSelected = chosen
                setOnClickListener {
                    icon = key
                    picture = null
                    iconChanged()
                }
            }, ViewGroup.LayoutParams(dp(TILE_DP), dp(TILE_DP)))
        }
        otherIcons.removeAllViews()
        otherIcons.addView(otherIcon(R.string.share_app_icon, org.fossify.commons.R.drawable.ic_apps_vector, isAppIcon) {
            AppPicker(activity) { takePicture(SharePicture.ofIcon(it), ofApp = true) }
        })
        otherIcons.addView(otherIcon(R.string.share_picture, R.drawable.ic_glyph_image_vector, !isAppIcon) { choosePicture() })
    }

    private fun iconChanged() {
        rebuildIcons()
        rebuildColors()
        refresh()
    }

    // The one in use wears what was chosen.
    private fun otherIcon(@StringRes res: Int, icon: Int, isItsKind: Boolean, run: () -> Unit): View {
        val chosen = picture?.takeIf { isItsKind }?.let { SharePicture.decode(activity, it) }
        val ink = activity.uiColor(UiRole.BUTTON_TEXT)
        val frame = if (chosen != null) activity.themeColor(ThemeSlot.SHARE_CHOSEN) else activity.uiColor(UiRole.BUTTON_FRAME)
        return LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPaddingRelative(dp(12f), dp(7f), dp(14f), dp(7f))
            background = activity.pillDrawable(frame, activity.uiColor(UiRole.BUTTON_GROUND), chosen != null)
            addView(
                ImageView(activity).apply { setImageDrawable(chosen ?: SharePill.glyph(activity, icon, ink)) },
                LinearLayout.LayoutParams(dp(22f), dp(22f)).apply { marginEnd = dp(8f) },
            )
            addView(label(activity.getString(res), 15f, ink).apply { if (chosen != null) setTypeface(typeface, Typeface.BOLD) })
            addView(label("›", 20f, ink), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(8f) })
            isSelected = chosen != null
            setOnClickListener { run() }
        }
    }

    private fun takePicture(taken: String, ofApp: Boolean) {
        picture = taken
        isAppIcon = ofApp
        icon = null
        iconChanged()
    }

    private fun choosePicture() {
        var launcher: ActivityResultLauncher<OpenRequest>? = null
        launcher = activity.activityResultRegistry.register("share_picture_" + System.nanoTime(), OpenFile()) { file ->
            launcher?.unregister()
            if (file == null) return@register
            ensureBackgroundThread {
                val taken = SharePicture.ofFile(activity, file)
                activity.runOnUiThread {
                    when {
                        dialog?.isShowing != true -> Unit
                        taken == null -> activity.toast(R.string.share_picture_unreadable)
                        else -> takePicture(taken, ofApp = false)
                    }
                }
            }
        }
        launcher.launch(OpenRequest(R.string.sk_files_share_icon, SkFileKind.PICTURE))
    }

    private fun disc(fill: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(fill)
        setStroke(dp(1f).coerceAtLeast(1), activity.themeColor(ThemeSlot.SHARE_TILE))
    }

    // the chosen one has a ring around it with the ground between, so that yellow shows it too
    private fun swatch(fill: Int, chosen: Boolean): Drawable {
        if (!chosen) return disc(fill)
        val ring = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.TRANSPARENT)
            setStroke(dp(THICK_DP), activity.themeColor(ThemeSlot.SHARE_CHOSEN))
        }
        return LayerDrawable(arrayOf(ring, InsetDrawable(disc(fill), dp(5f))))
    }

    // The colours the icon has by itself: many for an app's own icon or a picture, one for a glyph.
    private fun ownDisc() = if (icon != null) {
        disc(SharePill.glyphColor(activity))
    } else {
        disc(Color.TRANSPARENT).apply {
            orientation = GradientDrawable.Orientation.TL_BR
            colors = intArrayOf(PALETTE_ROSE, PALETTE_ORANGE, PALETTE_LIGHT_BLUE, PALETTE_HEAVY_BLUE)
        }
    }

    private fun rebuildColors() {
        val now = color
        val ink = activity.uiColor(UiRole.DIALOG_TEXT)
        val round = { LinearLayout.LayoutParams(dp(SWATCH_DP), dp(SWATCH_DP)).apply { marginEnd = dp(6f) } }
        colors.removeAllViews()
        colors.addView(LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPaddingRelative(dp(4f), dp(4f), dp(12f), dp(4f))
            val frame = if (now == null) activity.themeColor(ThemeSlot.SHARE_CHOSEN) else activity.uiColor(UiRole.BUTTON_FRAME)
            background = activity.pillDrawable(frame, activity.uiColor(UiRole.BUTTON_GROUND), now == null)
            addView(View(activity).apply { background = ownDisc() }, round())
            addView(label(activity.getString(R.string.share_own_colors), 14f, ink).apply {
                if (now == null) setTypeface(typeface, Typeface.BOLD)
            })
            setOnClickListener { take(null) }
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8f) })
        for (each in SHARE_SWATCHES) {
            colors.addView(View(activity).apply {
                background = swatch(each, now == each)
                setOnClickListener { take(each) }
            }, round())
        }
        // last: any other colour; it shows the one in use when that is none of the swatches
        val other = now?.takeIf { it !in SHARE_SWATCHES }
        colors.addView(label("…", 16f, ink).apply {
            gravity = Gravity.CENTER
            contentDescription = activity.getString(R.string.share_other_color)
            background = swatch(other ?: Color.TRANSPARENT, other != null)
            setOnClickListener {
                AlphaColorPickerDialog(activity, now ?: SharePill.glyphColor(activity), previewOf = { pillView(edit(it)) }) { wasPositive, picked ->
                    if (wasPositive) take(picked)
                }
            }
        }, LinearLayout.LayoutParams(dp(SWATCH_DP), dp(SWATCH_DP)))
    }

    private fun take(value: Int?) {
        color = value
        rebuildColors()
        rebuildIcons()
        refresh()
    }

    // ---- what it holds ----

    /** What differs from the pill as it is by itself; null for nothing. */
    private fun edit(color: Int? = this.color): ShareEdit? {
        val written = name.text?.toString().orEmpty().trim()
        return ShareEdit(
            written.takeIf { it.isNotEmpty() && it != pill.name }, icon, color,
            frame = color != null && frameSwitch.isChecked, text = color != null && textSwitch.isChecked,
            picture = picture, appIcon = picture != null && isAppIcon,
        ).takeIf { it.isChange }
    }

    private fun refresh() {
        val edit = edit()
        name.hint = pill.name
        for ((row, switch) in listOf(frameRow to frameSwitch, textRow to textSwitch)) {
            switch.isEnabled = color != null
            row.alpha = if (color != null) 1f else DIMMED
        }
        preview.removeAllViews()
        preview.addView(pillView(edit), FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(8f) })
        if (reset.isVisible != (edit != null)) {
            reset.isVisible = edit != null
            refit()
        }
    }

    /** The pill as it looks with [edit]. */
    private fun pillView(edit: ShareEdit?): View = LinearLayout(activity).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(12f), dp(7f), dp(14f), dp(7f))
        background = activity.pillDrawable(pill.frameColor(activity, edit), activity.uiColor(UiRole.BUTTON_GROUND), true)
        addView(
            ImageView(activity).apply { setImageDrawable(pill.icon(activity, edit)) },
            LinearLayout.LayoutParams(dp(28f), dp(28f)).apply { marginEnd = dp(10f) },
        )
        addView(label(pill.shownName(edit), 16f, pill.textColor(activity, edit)).apply { setTypeface(typeface, Typeface.BOLD) })
    }

    // “Reset” or the note came or went: the window follows.
    private fun refit() {
        dialog?.takeIf { it.isShowing }?.let { fitShareWindow(activity, it) }
    }

    private fun reset() {
        icon = null
        picture = null
        frameSwitch.isChecked = false
        textSwitch.isChecked = false
        name.setText(pill.name)
        name.setSelection(name.length())
        take(null)
    }

    private fun chooseDestination(link: ShareLink) = ShareDestination.pick(activity, link.app, link.destination) { picked ->
        val new = picked.link
        if (new.key != oldKey && ShareLinks.has(activity, new.key)) {
            activity.toast(R.string.share_exists)
            return@pick
        }
        // a name of one's own stays, the name of the old destination does not
        val hadOwnName = edit()?.name != null
        pill = SharePill(new.key, new.name, pill.appIcon, new)
        if (!hadOwnName) name.setText(new.name)
        note.isVisible = picked.isProtected
        rebuildSendTo()
        rebuildIcons()
        refresh()
        refit()
    }

    private fun save() {
        val link = pill.link
        if (link == null) {
            ShareLinks.keepEdit(activity, pill.key, edit())
        } else if (!ShareLinks.put(activity, if (isNew) null else oldKey, link, edit())) {
            activity.toast(R.string.share_exists)
            return
        }
        dialog?.dismiss()
        saved()
    }

    // ---- two arrangements ----

    /** Its children from the start of the line on, as many in a line as fit. */
    @SuppressLint("ViewConstructor")
    private inner class Flow(gapDp: Float) : ViewGroup(activity) {
        private val gap = dp(gapDp)

        // Calls [place] with each child and its corner; gives the height of all lines.
        private fun arrange(inner: Int, place: (View, Int, Int) -> Unit): Int {
            var x = 0
            var y = 0
            var line = 0
            for (at in 0 until childCount) {
                val child = getChildAt(at)
                if (x > 0 && x + child.measuredWidth > inner) {
                    x = 0
                    y += line + gap
                    line = 0
                }
                place(child, x, y)
                x += child.measuredWidth + gap
                line = maxOf(line, child.measuredHeight)
            }
            return y + line
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            measureChildren(widthMeasureSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            val width = MeasureSpec.getSize(widthMeasureSpec)
            setMeasuredDimension(width, arrange(width) { _, _, _ -> })
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            arrange(width) { child, x, y ->
                val left = if (layoutDirection == LAYOUT_DIRECTION_RTL) width - x - child.measuredWidth else x
                child.layout(left, y, left + child.measuredWidth, y + child.measuredHeight)
            }
        }
    }

    /** Reset at the start, the others at the end; Reset on a line of its own when that is too narrow. */
    @SuppressLint("ViewConstructor")
    private inner class Foot : ViewGroup(activity) {
        private val gap = dp(8f)
        private var stacked = false

        init {
            setPadding(dp(20f), dp(8f), dp(20f), dp(16f))
            addView(reset)
            addView(cancel)
            addView(save)
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val width = MeasureSpec.getSize(widthMeasureSpec)
            val inner = width - paddingLeft - paddingRight
            for (each in listOf(reset, cancel, save)) {
                each.measure(MeasureSpec.makeMeasureSpec(inner, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            }
            stacked = reset.isVisible && reset.measuredWidth + cancel.measuredWidth + save.measuredWidth + 2 * gap > inner
            val above = if (stacked) reset.measuredHeight + gap else 0
            setMeasuredDimension(width, paddingTop + above + maxOf(cancel.measuredHeight, save.measuredHeight) + paddingBottom)
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            fun place(view: View, x: Int, y: Int) {
                val left = if (layoutDirection == LAYOUT_DIRECTION_RTL) width - x - view.measuredWidth else x
                view.layout(left, y, left + view.measuredWidth, y + view.measuredHeight)
            }
            val y = paddingTop + if (stacked) reset.measuredHeight + gap else 0
            if (reset.isVisible) place(reset, paddingLeft, paddingTop)
            val end = width - paddingRight - save.measuredWidth
            place(save, end, y)
            place(cancel, end - gap - cancel.measuredWidth, y)
        }
    }
}
