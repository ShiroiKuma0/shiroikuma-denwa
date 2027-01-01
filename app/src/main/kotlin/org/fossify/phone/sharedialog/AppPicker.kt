package org.fossify.phone.sharedialog

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.AppCompatEditText
import androidx.core.graphics.ColorUtils
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.dialogs.ConfirmationDialog
import org.fossify.commons.extensions.getAlertDialogBuilder
import org.fossify.commons.extensions.getColoredDrawableWithColor
import org.fossify.commons.extensions.pillDrawable
import org.fossify.commons.extensions.setupDialogStuff
import org.fossify.commons.helpers.UiRole
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.commons.helpers.uiColor
import org.fossify.phone.R
import org.fossify.phone.extensions.ThemeSlot
import org.fossify.phone.extensions.themeColor
import org.fossify.phone.filedialog.SkTags
import java.text.Collator
import java.util.concurrent.Executors

private const val SISTER_PREFIX = "shiroikuma."
private const val SISTER_META_DATA = "shiroikuma.automation.contract"
private const val WIDE_SCREEN_DP = 600
private const val THIN_DP = 1.25f
private const val THICK_DP = 3f
private const val GLOW_DP = 5f
private const val GLOW_ALPHA = 150

/**
 * The installed apps, for taking the icon of one: by name, with the search field (every word in the name or the app ID;
 * found / all; ✕) and 族, which leaves the sister apps only. After 白い熊 書類管理 (skui/SkAppPicker.kt). The names are read in
 * the background, and so is each icon, when its row comes into view.
 */
internal class AppPicker(private val activity: BaseSimpleActivity, private val picked: (Drawable) -> Unit) {
    private class App(val info: ApplicationInfo, val name: String) {
        val words = SkTags.fold("$name\n${info.packageName}")

        // our apps by their app ID, and those that declare the contract for their data
        val isSister = info.packageName.startsWith(SISTER_PREFIX) || info.metaData?.containsKey(SISTER_META_DATA) == true
        var icon: Drawable? = null
    }

    private val density = activity.resources.displayMetrics.density
    private val packages = activity.packageManager
    private val icons = Executors.newSingleThreadExecutor()

    private var apps: List<App>? = null
    private var shown = emptyList<App>()
    private var sistersOnly = false

    // not the commons' field: that one paints its line on the background, and here the pill around it is the frame
    private val field = AppCompatEditText(activity)
    private val count = TextView(activity)
    private val clear = ImageView(activity)
    private val sister = TextView(activity)
    private val adapter = Adapter()
    private val list = RecyclerView(activity)
    private var dialog: AlertDialog? = null

    init {
        list.layoutManager =
            GridLayoutManager(activity, if (activity.resources.configuration.screenWidthDp >= WIDE_SCREEN_DP) 2 else 1)
        list.adapter = adapter
        val content = Content().apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(4f), dp(16f), dp(4f))
            // the field is not to open the keyboard by itself
            isFocusableInTouchMode = true
            addView(searchField(), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            // the room for the glow is always there, so that nothing moves when it comes
            val size = dp(34f + 2 * GLOW_DP)
            addView(sister, LinearLayout.LayoutParams(size, size))
            addView(list, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }
        fillSister()
        refresh()
        val builder = activity.getAlertDialogBuilder().setNegativeButton(org.fossify.commons.R.string.cancel, null)
        activity.setupDialogStuff(content, builder, titleText = activity.getString(R.string.app_picker_title)) { opened ->
            dialog = opened
            opened.setOnDismissListener { icons.shutdownNow() }
            opened.window?.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
            )
            opened.findViewById<TextView>(org.fossify.commons.R.id.dialog_title_textview)
                ?.iconBefore(org.fossify.commons.R.drawable.ic_apps_vector, activity.uiColor(UiRole.DIALOG_TITLE))
            fitShareWindow(activity, opened)
            load()
        }
    }

    private fun dp(value: Float) = Math.round(value * density)

    /** As high as the window lets it be: it does not jump while the list grows shorter. */
    private inner class Content : LinearLayout(activity) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val capped = MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.AT_MOST
            val full = MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(heightMeasureSpec), MeasureSpec.EXACTLY)
            super.onMeasure(widthMeasureSpec, if (capped) full else heightMeasureSpec)
        }
    }

    private fun image(icon: Int, color: Int) = activity.resources.getColoredDrawableWithColor(icon, color)

    // The look of the UI page's search field, with the count in it.
    private fun searchField() = LinearLayout(activity).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPaddingRelative(dp(14f), 0, dp(6f), 0)
        background = GradientDrawable().apply {
            cornerRadius = 100 * density
            setColor(activity.themeColor(ThemeSlot.SEARCH_FILL))
            setStroke(dp(THIN_DP).coerceAtLeast(1), activity.themeColor(ThemeSlot.SEARCH_BORDER))
        }
        val glass = ImageView(activity)
        glass.setImageDrawable(image(org.fossify.commons.R.drawable.ic_search_vector, activity.themeColor(ThemeSlot.SEARCH_ICON)))
        addView(glass, LinearLayout.LayoutParams(dp(22f), dp(22f)))

        field.setHint(R.string.app_picker_hint)
        field.textSize = 16f
        field.background = null
        field.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        field.isSingleLine = true
        field.imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        field.setPadding(dp(10f), dp(9f), dp(6f), dp(9f))
        field.setTextColor(activity.themeColor(ThemeSlot.SEARCH_TEXT))
        field.setHintTextColor(activity.themeColor(ThemeSlot.SEARCH_HINT))
        field.doAfterTextChanged { refresh() }
        addView(field, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))

        count.textSize = 14f
        count.maxLines = 1
        addView(count)

        clear.setImageDrawable(image(org.fossify.commons.R.drawable.ic_cross_vector, activity.themeColor(ThemeSlot.MENU_ROLE_BLOCK)))
        clear.contentDescription = activity.getString(R.string.app_picker_clear)
        clear.scaleType = ImageView.ScaleType.CENTER_INSIDE
        clear.setPadding(dp(9f), dp(9f), dp(9f), dp(9f))
        clear.setOnClickListener { field.setText("") }
        addView(clear, LinearLayout.LayoutParams(dp(40f), dp(40f)))
    }

    private fun fillSister() {
        sister.text = "族"
        sister.textSize = 15f
        sister.gravity = Gravity.CENTER
        sister.includeFontPadding = false
        sister.setTextColor(activity.themeColor(ThemeSlot.FILTER_ON))
        sister.contentDescription = activity.getString(R.string.sister_apps)
        sister.setOnClickListener {
            sistersOnly = !sistersOnly
            refresh()
        }
        // held, it says what it does, as every filter
        sister.setOnLongClickListener {
            ConfirmationDialog(activity, activity.getString(R.string.sister_apps_help), positive = org.fossify.commons.R.string.ok, negative = 0) {}
            true
        }
    }

    private fun load() = ensureBackgroundThread {
        val collator = Collator.getInstance()
        val loaded = runCatching { packages.getInstalledApplications(PackageManager.GET_META_DATA) }.getOrDefault(emptyList())
            .map { App(it, it.loadLabel(packages).toString()) }
            .sortedWith { a, b -> collator.compare(a.name, b.name) }
        activity.runOnUiThread {
            if (dialog?.isShowing == true) {
                apps = loaded
                refresh()
            }
        }
    }

    private fun refresh() {
        val words = SkTags.fold(field.text?.toString().orEmpty()).split(' ', '\u3000').filter { it.isNotEmpty() }
        val all = apps
        shown = all.orEmpty().filter { app -> (!sistersOnly || app.isSister) && words.all { it in app.words } }
        adapter.notifyDataSetChanged()
        list.scrollToPosition(0)
        clear.isInvisible = field.text.isNullOrEmpty()
        count.isVisible = all != null
        count.text = counted(shown.size, all.orEmpty().size)
        sister.setTypeface(Typeface.SANS_SERIF, if (sistersOnly) Typeface.BOLD else Typeface.NORMAL)
        val frame = activity.themeColor(if (sistersOnly) ThemeSlot.FILTER_ON else ThemeSlot.FILTER_OFF)
        sister.background = FilterRing(frame, activity.themeColor(ThemeSlot.FILTER_GLOW), sistersOnly, density)
    }

    // “187 / 412”: found bold, all of them standing back
    private fun counted(found: Int, all: Int) = SpannableStringBuilder(found.toString()).apply {
        setSpan(StyleSpan(Typeface.BOLD), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        setSpan(ForegroundColorSpan(activity.themeColor(ThemeSlot.FILTER_COUNT)), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val from = length
        append(" / ").append(all.toString())
        setSpan(ForegroundColorSpan(activity.themeColor(ThemeSlot.SETTINGS_NOTE)), from, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    private fun pick(app: App) {
        val icon = app.icon ?: app.info.loadIcon(packages)
        dialog?.dismiss()
        picked(icon)
    }

    private class Holder(row: LinearLayout, val icon: ImageView, val name: TextView) : RecyclerView.ViewHolder(row) {
        @Volatile
        var app: App? = null
    }

    private inner class Adapter : RecyclerView.Adapter<Holder>() {
        override fun getItemCount() = shown.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val icon = ImageView(activity)
            val name = TextView(activity).apply {
                textSize = 16f
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(activity.uiColor(UiRole.BUTTON_TEXT))
            }
            val row = LinearLayout(activity).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPaddingRelative(dp(12f), dp(7f), dp(14f), dp(7f))
                background = activity.pillDrawable(activity.uiColor(UiRole.BUTTON_FRAME), activity.uiColor(UiRole.BUTTON_GROUND), false)
                addView(icon, LinearLayout.LayoutParams(dp(28f), dp(28f)).apply { marginEnd = dp(10f) })
                addView(name, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                layoutParams = RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(dp(3f), dp(3f), dp(3f), dp(3f)) }
            }
            return Holder(row, icon, name)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val app = shown[position]
            holder.app = app
            holder.name.text = app.name
            holder.icon.setImageDrawable(app.icon)
            holder.itemView.setOnClickListener { pick(app) }
            if (app.icon != null || icons.isShutdown) return
            icons.execute {
                // scrolled past in the meantime: not worth reading now
                if (holder.app !== app) return@execute
                val icon = app.info.loadIcon(packages)
                activity.runOnUiThread {
                    app.icon = icon
                    if (holder.app === app) holder.icon.setImageDrawable(icon)
                }
            }
        }
    }
}

/** The round frame of a filter button outside of the file dialog: thin when off, thick and glowing when on; never filled. */
private class FilterRing(frame: Int, glow: Int, isOn: Boolean, density: Float) : Drawable() {
    private val inset = GLOW_DP * density + THICK_DP * density / 2
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = (if (isOn) THICK_DP else THIN_DP) * density
        color = frame
        if (isOn) setShadowLayer(GLOW_DP * density, 0f, 0f, ColorUtils.setAlphaComponent(glow, GLOW_ALPHA))
    }

    override fun draw(canvas: Canvas) =
        canvas.drawCircle(bounds.exactCenterX(), bounds.exactCenterY(), minOf(bounds.width(), bounds.height()) / 2f - inset, stroke)

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
