package org.fossify.phone.sharedialog

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.net.Uri
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.core.content.IntentCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.extensions.getAlertDialogBuilder
import org.fossify.commons.extensions.getColoredDrawableWithColor
import org.fossify.commons.extensions.pillDrawable
import org.fossify.commons.extensions.setupDialogStuff
import org.fossify.commons.extensions.toast
import org.fossify.commons.helpers.UiRole
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.commons.helpers.uiColor
import org.fossify.phone.R
import org.fossify.phone.extensions.ThemeSlot
import org.fossify.phone.extensions.themeColor
import java.text.Collator
import kotlin.math.max
import kotlin.math.min

private const val FRAME_DP = 2f // the frame of our dialogs, drawn behind the contents of the window
private const val WIDE_SCREEN_DP = 600
private const val PANEL_WIDE_DP = 620f
private const val PANEL_DP = 420f
private const val FADE_TOP_DP = 48f
private const val FADE_BOTTOM_DP = 80f
private const val ICON_DP = 28f
private const val GAP_DP = 3f
private const val LABEL_SP = 16f
private const val MARK_SP = 20f

/**
 * The share dialog in the place of the system's sheet, the form every 白い熊 app has (black-yellow-theme skill, “Share
 * dialog”), after 白い熊 記事's sk/SkShare.java: every app that takes what is shared, as an outlined pill with its own icon, in
 * two columns where the screen is wide. A pill is held and moved to its place, and the order is kept; held and let go, it
 * shows its menu, with the editor of the pill first ([ShareEditor]). The last pill, “Add…”, brings direct targets inside other apps, and hidden apps back.
 *
 * What is shared here are always files. **Every share of the app opens this; nothing else calls a chooser.**
 */
@Suppress("TooManyFunctions")
class ShareDialog private constructor(
    private val activity: BaseSimpleActivity,
    private val send: Intent,
    private val targets: MutableList<Target>,
) {
    /** A pill with what was changed on it: an app ([component]) or a direct target. */
    private class Target(val pill: SharePill, val edit: ShareEdit?, val icon: Drawable, val component: ComponentName?) {
        val key get() = pill.key
        val label get() = pill.shownName(edit)
        val link get() = pill.link
    }

    private class MenuRow(val label: String, @DrawableRes val icon: Int, val role: ThemeSlot, val opens: Boolean, val run: () -> Unit)

    private val density = activity.resources.displayMetrics.density
    private val columns = if (activity.resources.configuration.screenWidthDp >= WIDE_SCREEN_DP) 2 else 1
    private val adapter = Adapter()
    private val drag = Drag()
    private val list = RecyclerView(activity)
    private var dialog: AlertDialog? = null

    private fun dp(value: Float) = Math.round(value * density)

    private fun icon(@DrawableRes res: Int, role: ThemeSlot): Drawable =
        activity.resources.getColoredDrawableWithColor(res, activity.themeColor(role))

    // ---- the panel ----

    private fun open() {
        list.layoutManager = GridLayoutManager(activity, columns)
        list.adapter = adapter
        // Below the last line there is room for the button that floats over the list.
        list.setPadding(dp(13f) - dp(FRAME_DP), dp(4f), dp(13f) - dp(FRAME_DP), dp(46f))
        list.clipToPadding = false
        ItemTouchHelper(drag).attachToRecyclerView(list)

        val cancel = TextView(activity).apply {
            setText(org.fossify.commons.R.string.cancel)
            textSize = LABEL_SP
            gravity = Gravity.CENTER
            minHeight = dp(36f)
            setPadding(dp(20f), dp(6f), dp(20f), dp(6f))
            background = activity.pillDrawable(
                activity.uiColor(UiRole.DIALOG_BUTTON_FRAME), activity.uiColor(UiRole.DIALOG_BUTTON_GROUND), false
            )
            setOnClickListener { dialog?.dismiss() }
        }
        val fade = Fade()
        val bar = ShareScrollBar(activity, list, Scroll(cancel))
        val pane = Pane().apply {
            setPadding(dp(FRAME_DP), 0, dp(FRAME_DP), dp(FRAME_DP))
            addView(list, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(fade, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(bar, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT).apply {
                rightMargin = dp(3f)
                bottomMargin = dp(4f)
            })
            addView(cancel, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.RIGHT).apply {
                rightMargin = dp(16f) - dp(FRAME_DP)
                bottomMargin = dp(8f) - dp(FRAME_DP)
            })
        }
        val moved = {
            bar.invalidate()
            fade.invalidate()
        }
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) = moved()
        })
        list.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> moved() }

        activity.setupDialogStuff(
            pane, activity.getAlertDialogBuilder(), titleText = activity.getString(org.fossify.commons.R.string.share)
        ) {
            dialog = it
            cancel.setTextColor(activity.uiColor(UiRole.DIALOG_BUTTON_TEXT))
            fitShareWindow(activity, it)
        }
    }

    /** As tall as the list; what lies over it takes its size from it. */
    private inner class Pane : FrameLayout(activity) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            var height = MeasureSpec.getSize(heightMeasureSpec)
            if (MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.EXACTLY) {
                measureChildWithMargins(list, widthMeasureSpec, 0, heightMeasureSpec, 0)
                height = list.measuredHeight + paddingTop + paddingBottom
            }
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
        }
    }

    /** The list comes out of the ground and goes back into it, wherever more of it follows. */
    private inner class Fade : View(activity) {
        private val paint = Paint()
        private val ground = activity.uiColor(UiRole.DIALOG_GROUND)

        override fun onDraw(canvas: Canvas) {
            val top = FADE_TOP_DP * density
            val bottom = FADE_BOTTOM_DP * density
            val above = hiddenPixels(above = true)
            val below = hiddenPixels(above = false)
            if (above > 0) band(canvas, 0f, top, faded(ground, above / top), faded(ground, 0f))
            if (below > 0) band(canvas, height - bottom, height.toFloat(), faded(ground, 0f), faded(ground, below / bottom))
        }

        private fun band(canvas: Canvas, from: Float, to: Float, first: Int, last: Int) {
            paint.shader = LinearGradient(0f, from, 0f, to, first, last, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, from, width.toFloat(), to, paint)
        }
    }

    // Pixels of the list above what is shown of it, or below.
    private fun hiddenPixels(above: Boolean): Float {
        val first = list.getChildAt(0)
        val at = if (first == null) RecyclerView.NO_POSITION else list.getChildAdapterPosition(first)
        if (at < 0 || !list.canScrollVertically(if (above) -1 else 1)) return 0f
        val line = first.height + 2 * dp(GAP_DP)
        val gone = at / columns * line - (first.top - dp(GAP_DP) - list.paddingTop)
        if (above) return max(0f, gone.toFloat())
        val all = (adapter.itemCount + columns - 1) / columns * line + list.paddingTop + list.paddingBottom
        return max(0f, (all - list.height - gone).toFloat())
    }

    private inner class Scroll(override val corner: View) : ShareScrollBar.Source {
        override fun part(): Float {
            val above = hiddenPixels(above = true)
            val room = above + hiddenPixels(above = false)
            return if (room <= 0) -1f else above / room
        }

        override fun scrollTo(part: Float) {
            val above = hiddenPixels(above = true)
            list.scrollBy(0, Math.round(part * (above + hiddenPixels(above = false)) - above))
        }

        // “Add…” is not counted.
        override fun count(): String {
            val last = (list.layoutManager as GridLayoutManager).findLastVisibleItemPosition()
            return if (last < 0 || part() < 0) "" else "${min(last + 1, targets.size)}/${targets.size}"
        }
    }

    // ---- the order ----

    private fun move(from: Int, to: Int) {
        targets.add(to, targets.removeAt(from))
        adapter.notifyItemMoved(from, to)
    }

    private fun moveAndKeep(from: Int, to: Int) {
        move(from, to)
        list.scrollToPosition(to)
        keepOrder()
    }

    // The panel shows only the apps for the kind of thing being shared. Those not on it stay behind the one they used to follow.
    private fun keepOrder() {
        val shown = targets.map { it.key }
        val behind = HashMap<String?, MutableList<String>>()
        var last: String? = null
        ShareLinks.order(activity).forEach { key ->
            if (key in shown) last = key else behind.getOrPut(last) { mutableListOf() }.add(key)
        }
        ShareLinks.keepOrder(activity, behind[null].orEmpty() + shown.flatMap { listOf(it) + behind[it].orEmpty() })
    }

    // ---- sending ----

    private fun sendTo(target: Target) {
        dialog?.dismiss()
        val link = target.link
        val intent = if (link != null) {
            val files = files()
            ShareDestination.sending(activity, link, files, send.type ?: "*/*")?.also {
                // The transfer may outlive the window it began in, and with it the right to read.
                files.forEach { file ->
                    activity.grantUriPermission(link.app, file, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
        } else {
            // A task of its own for the other app, as the system's sheet gives it.
            Intent(send).setComponent(target.component).addFlags(
                Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        if (intent == null) activity.toast(R.string.share_app_gone) else start(intent)
    }

    private fun start(intent: Intent) {
        try {
            activity.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            activity.toast(R.string.share_app_gone)
        } catch (_: SecurityException) {
            activity.toast(R.string.share_app_gone)
        }
    }

    private fun files(): List<Uri> =
        IntentCompat.getParcelableArrayListExtra(send, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()

    private fun again() {
        dialog?.dismiss()
        show(activity, send)
    }

    // ---- the menus ----

    /** A menu over the panel: every row a pill as wide as the menu, its icon coloured by what it does. */
    private fun showMenu(title: String, rows: List<MenuRow>) {
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14f), dp(4f), dp(14f), dp(12f))
        }
        val scroll = ScrollView(activity).apply { addView(column) }
        activity.setupDialogStuff(scroll, activity.getAlertDialogBuilder(), titleText = title) { menu ->
            // filled only now: setupDialogStuff paints every text it is given as plain text
            rows.forEach { row ->
                val deletes = row.role == ThemeSlot.MENU_ROLE_DELETE
                val color = if (deletes) activity.themeColor(row.role) else activity.uiColor(UiRole.MENU_LABEL)
                val frame = if (deletes) color else activity.uiColor(UiRole.MENU_ROW_FRAME)
                val pill = pillRow(frame, color, activity.uiColor(UiRole.MENU_GROUND), row.opens)
                pill.findViewById<ImageView>(android.R.id.icon).setImageDrawable(icon(row.icon, row.role))
                pill.findViewById<TextView>(android.R.id.text1).text = row.label
                pill.setOnClickListener {
                    menu.dismiss()
                    row.run()
                }
                column.addView(pill, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                    setMargins(0, dp(GAP_DP), 0, dp(GAP_DP))
                })
            }
        }
    }

    private fun pillRow(frame: Int, color: Int, ground: Int, opens: Boolean) = LinearLayout(activity).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(12f), dp(7f), dp(14f), dp(7f))
        background = activity.pillDrawable(frame, ground, false)
        val image = ImageView(activity).apply { id = android.R.id.icon }
        addView(image, LinearLayout.LayoutParams(dp(ICON_DP), dp(ICON_DP)).apply { marginEnd = dp(10f) })
        val label = TextView(activity).apply {
            id = android.R.id.text1
            textSize = LABEL_SP
            setTextColor(color)
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        addView(label, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        if (opens) {
            addView(TextView(activity).apply {
                text = "›"
                textSize = MARK_SP
                setTextColor(color)
            })
        }
    }

    private fun text(@StringRes res: Int, vararg args: Any) = activity.getString(res, *args)

    private fun menuOf(target: Target) {
        val at = targets.indexOf(target)
        val end = targets.size - 1
        val rows = mutableListOf<MenuRow>()
        val edit = org.fossify.commons.R.drawable.ic_edit_vector
        rows += MenuRow(text(R.string.share_edit), edit, ThemeSlot.MENU_ROLE_MESSAGE, true) {
            ShareEditor(activity, target.pill, isNew = false, isProtected = false) { again() }
        }
        if (at > 0) {
            rows += MenuRow(text(R.string.share_to_top), R.drawable.ic_to_top_vector, ThemeSlot.MENU_ROLE_VIEW, false) { moveAndKeep(at, 0) }
        }
        if (at < end) {
            rows += MenuRow(text(R.string.share_to_bottom), R.drawable.ic_to_bottom_vector, ThemeSlot.MENU_ROLE_VIEW, false) {
                moveAndKeep(at, end)
            }
        }
        if (ShareLinks.order(activity).isNotEmpty()) {
            val reset = org.fossify.commons.R.drawable.ic_reset_vector
            rows += MenuRow(text(R.string.share_reset_order), reset, ThemeSlot.MENU_ROLE_CALL, false) {
                ShareLinks.keepOrder(activity, emptyList())
                again()
            }
        }
        val link = target.link
        if (link != null) {
            val delete = org.fossify.commons.R.drawable.ic_delete_vector
            rows += MenuRow(text(R.string.share_remove), delete, ThemeSlot.MENU_ROLE_DELETE, false) {
                ShareLinks.remove(activity, link)
                again()
            }
        } else {
            val hide = org.fossify.commons.R.drawable.ic_hide_vector
            rows += MenuRow(text(R.string.share_hide), hide, ThemeSlot.MENU_ROLE_BLOCK, false) {
                ShareLinks.setHidden(activity, target.key, true)
                again()
            }
        }
        showMenu(target.label, rows)
    }

    // Behind “Add…”: the apps that offer places of their own, and the hidden apps.
    private fun add() {
        val plus = org.fossify.commons.R.drawable.ic_plus_vector
        val rows = ShareDestination.offering(activity).map { (app, name) ->
            MenuRow(text(R.string.share_target_in, name), plus, ThemeSlot.MENU_ROLE_SHARE, true) { pick(app) }
        }.toMutableList()
        val hidden = ShareLinks.hidden(activity).size
        if (hidden > 0) {
            val unhide = org.fossify.commons.R.drawable.ic_unhide_vector
            rows += MenuRow(text(R.string.share_hidden, hidden), unhide, ThemeSlot.MENU_ROLE_VIEW, true) { showHidden() }
        }
        if (rows.isEmpty()) activity.toast(R.string.share_nothing_to_add) else showMenu(text(R.string.share_add_title), rows)
    }

    private fun showHidden() {
        val packages = activity.packageManager
        val edits = ShareLinks.edits(activity)
        val rows = ShareLinks.hidden(activity).map { key ->
            // no longer installed: its address stands for the name
            val label = edits[key]?.name ?: runCatching {
                packages.getActivityInfo(ComponentName.unflattenFromString(key)!!, 0).loadLabel(packages).toString()
            }.getOrDefault(key)
            MenuRow(label, org.fossify.commons.R.drawable.ic_unhide_vector, ThemeSlot.MENU_ROLE_VIEW, false) {
                ShareLinks.setHidden(activity, key, false)
                again()
            }
        }
        showMenu(text(R.string.share_hidden_title), rows)
    }

    private fun pick(app: String) = ShareDestination.pick(activity, app, null) { picked ->
        val link = picked.link
        when {
            ShareLinks.has(activity, link.key) -> activity.toast(R.string.share_exists)
            // nothing of a protected contact is kept before it was looked at
            picked.isProtected -> ShareEditor(activity, pillOf(activity, link), isNew = true, isProtected = true) { again() }
            else -> {
                ShareLinks.put(activity, null, link, null)
                again()
            }
        }
    }

    // ---- the pills ----

    private fun pill(target: Target?, held: Boolean): Drawable {
        val frame = target?.pill?.frameColor(activity, target.edit) ?: activity.uiColor(UiRole.BUTTON_FRAME)
        return activity.pillDrawable(frame, activity.uiColor(UiRole.BUTTON_GROUND), held)
    }

    private class Holder(val row: View) : RecyclerView.ViewHolder(row) {
        val icon: ImageView = row.findViewById(android.R.id.icon)
        val label: TextView = row.findViewById(android.R.id.text1)
    }

    private inner class Adapter : RecyclerView.Adapter<Holder>() {
        override fun getItemCount() = targets.size + 1 // the last one is “Add…”

        override fun getItemViewType(position: Int) = if (position < targets.size) TYPE_TARGET else TYPE_ADD

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val row = pillRow(
                activity.uiColor(UiRole.BUTTON_FRAME), activity.uiColor(UiRole.BUTTON_TEXT),
                activity.uiColor(UiRole.BUTTON_GROUND), opens = viewType == TYPE_ADD,
            )
            row.layoutParams = RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                setMargins(dp(GAP_DP), dp(GAP_DP), dp(GAP_DP), dp(GAP_DP))
            }
            return Holder(row)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val target = targets.getOrNull(position)
            if (target == null) {
                holder.icon.setImageDrawable(icon(R.drawable.ic_add_circle_vector, ThemeSlot.MENU_ROLE_SHARE))
                holder.label.setText(R.string.share_add)
                holder.row.setOnClickListener { add() }
            } else {
                holder.icon.setImageDrawable(target.icon)
                holder.label.text = target.label
                holder.label.setTextColor(target.pill.textColor(activity, target.edit))
                holder.row.background = pill(target, held = false)
                holder.row.setOnClickListener { if (!drag.isHolding) sendTo(target) }
            }
        }
    }

    private inner class Drag : ItemTouchHelper.Callback() {
        private var moved = false
        private var held: Target? = null

        /** Until the row has settled: the row itself sees a still finger lifting too, and must not take that as a tap. */
        val isHolding get() = held != null

        override fun getMovementFlags(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int {
            if (viewHolder.itemViewType == TYPE_ADD) return 0
            val sideways = if (columns > 1) ItemTouchHelper.START or ItemTouchHelper.END else 0
            return makeMovementFlags(ItemTouchHelper.UP or ItemTouchHelper.DOWN or sideways, 0)
        }

        override fun onMove(list: RecyclerView, holder: RecyclerView.ViewHolder, over: RecyclerView.ViewHolder): Boolean {
            val from = holder.bindingAdapterPosition
            val to = over.bindingAdapterPosition
            if (from < 0 || to !in targets.indices) return false
            move(from, to)
            moved = true
            return true
        }

        override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit

        override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
            super.onSelectedChanged(viewHolder, actionState)
            val at = viewHolder?.bindingAdapterPosition ?: return
            if (actionState != ItemTouchHelper.ACTION_STATE_DRAG || at < 0) return
            moved = false
            held = targets[at]
            viewHolder.itemView.background = pill(held, held = true)
        }

        override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
            super.clearView(recyclerView, viewHolder)
            viewHolder.itemView.background = pill(held, held = false)
            val target = held ?: return
            held = null
            if (dialog?.isShowing != true) return
            if (moved) keepOrder() else menuOf(target)
        }
    }

    companion object {
        private const val TYPE_TARGET = 0
        private const val TYPE_ADD = 1

        /** Opens the dialog for [send], an ACTION_SEND_MULTIPLE with its files, and not a chooser around one. */
        fun show(activity: BaseSimpleActivity, send: Intent) {
            // names and icons of some thirty apps are read from their packages: not on the drawing thread
            ensureBackgroundThread {
                val targets = targetsFor(activity, send)
                activity.runOnUiThread {
                    if (!activity.isFinishing && !activity.isDestroyed) ShareDialog(activity, send, targets).open()
                }
            }
        }

        private fun pillOf(context: Context, link: ShareLink) = SharePill(
            link.key, link.name, { runCatching { context.packageManager.getApplicationIcon(link.app) }.getOrNull() }, link
        )

        // An app without a place, a new one, keeps to the alphabet behind those that have one. That goes by the name the app
        // has by itself, so that another name moves nothing.
        private fun targetsFor(context: Context, send: Intent): MutableList<Target> {
            val packages = context.packageManager
            val hidden = ShareLinks.hidden(context).toSet()
            val edits = ShareLinks.edits(context)
            val collator = Collator.getInstance()
            fun target(pill: SharePill, component: ComponentName?) =
                edits[pill.key].let { Target(pill, it, pill.icon(context, it), component) }

            val apps = packages.queryIntentActivities(send, PackageManager.MATCH_DEFAULT_ONLY)
                .filter { it.activityInfo.exported && it.activityInfo.packageName != context.packageName }
                .map { it to ComponentName(it.activityInfo.packageName, it.activityInfo.name) }
                .filter { (_, component) -> component.flattenToString() !in hidden }
                .map { (info, component) ->
                    val pill = SharePill(component.flattenToString(), info.loadLabel(packages).toString(), { info.loadIcon(packages) })
                    target(pill, component)
                }
                .sortedWith { a, b -> collator.compare(a.pill.name, b.pill.name) }
            // of a link whose app is gone the pill stays, so that it can be removed
            val links = ShareLinks.all(context).map { target(pillOf(context, it), null) }
            val places = ShareLinks.order(context).withIndex().associate { (place, key) -> key to place }
            return (links + apps).sortedBy { places[it.key] ?: Int.MAX_VALUE }.toMutableList()
        }
    }
}

/**
 * Gives a window of the share dialog its width and the height it needs. It is centred on the whole screen, the status bar
 * included: one as tall as the screen lets it be has its top frame beneath that bar. So it stays clear of the higher bar at
 * both ends, and what does not fit scrolls inside.
 */
internal fun fitShareWindow(activity: BaseSimpleActivity, dialog: AlertDialog) {
    val window = dialog.window ?: return
    val screen = activity.window.decorView
    val bars = ViewCompat.getRootWindowInsets(screen)?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars()) ?: return
    if (screen.height == 0) return
    fun dp(value: Float) = Math.round(value * activity.resources.displayMetrics.density)
    val wide = activity.resources.configuration.screenWidthDp >= WIDE_SCREEN_DP
    val width = min(screen.width - dp(32f), dp(if (wide) PANEL_WIDE_DP else PANEL_DP))
    val height = screen.height - 2 * (max(bars.top, bars.bottom) + dp(8f))
    window.decorView.measure(
        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.AT_MOST),
    )
    window.setLayout(width, window.decorView.measuredHeight)
}

private const val ICON_LINE = 1.25f // an icon beside a label, as a part of its text size

/** Puts [icon] before the words, as tall as their line. */
internal fun TextView.iconBefore(@DrawableRes icon: Int, color: Int) {
    val size = Math.round(textSize * ICON_LINE)
    val drawable = resources.getColoredDrawableWithColor(icon, color).apply { setBounds(0, 0, size, size) }
    compoundDrawablePadding = Math.round(10f * resources.displayMetrics.density)
    setCompoundDrawablesRelative(drawable, null, null, null)
}
