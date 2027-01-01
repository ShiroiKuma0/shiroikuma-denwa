package org.fossify.phone.dialogs

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.core.widget.doAfterTextChanged
import org.fossify.commons.extensions.beVisibleIf
import org.fossify.commons.extensions.getAlertDialogBuilder
import org.fossify.commons.extensions.setupDialogStuff
import org.fossify.commons.helpers.UiRole
import org.fossify.commons.helpers.uiColor
import org.fossify.phone.R
import org.fossify.phone.activities.SimpleActivity
import org.fossify.phone.extensions.ThemeSlot
import org.fossify.phone.extensions.config
import org.fossify.phone.extensions.themeColor
import org.fossify.phone.helpers.CountryFlags
import org.fossify.phone.helpers.NumberCountry
import org.fossify.phone.views.applyOutlinedSwitch
import java.text.Collator

private const val LIST_HEIGHT_SHARE = 0.5f
private const val PILL_RADIUS_DP = 100f
private const val HAIRLINE_DP = 1.25f
private const val FLAG_DP = 28
private const val ROW_PADDING_DP = 2
private const val GAP_DP = 12
private const val SIDE_DP = 20
private const val LABEL_SP = 16f
private const val NOTE_SP = 13f

/**
 * The countries whose callers ring as usual although nobody here knows them (helpers/ForeignCalls): the
 * chosen ones on top, the rest by name under a divider, each row the flag, the name, the calling code
 * and an outlined switch that stores at once. The order is made when the dialog opens and does not move
 * under the finger. 臨電話 has the same dialog.
 */
class RingingCountriesDialog(private val activity: SimpleActivity, private val onChanged: () -> Unit) {
    private class Country(val region: String, val name: String, val code: String)

    // a country, or — without one — the heading of a group
    private class Row(val country: Country?, val heading: String = "", val divided: Boolean = false)

    private val textColor = activity.uiColor(UiRole.DIALOG_TEXT)
    private val noteColor = activity.themeColor(ThemeSlot.SETTINGS_NOTE)
    private val chosenAtOpening = activity.config.ringingCountries
    private val countries: List<Country>
    private var rows: List<Row> = emptyList()
    private val adapter = CountriesAdapter()

    init {
        val byName = Collator.getInstance()
        countries = NumberCountry.all().filterKeys { it != NumberCountry.HOME }
            .map { (region, code) -> Country(region, NumberCountry.displayName(region), "+$code") }
            .sortedWith { a, b -> byName.compare(a.name, b.name) }
        filter("")

        val list = ListView(activity).apply {
            adapter = this@RingingCountriesDialog.adapter
            divider = null
            selector = ColorDrawable(Color.TRANSPARENT)
        }
        val height = (activity.resources.displayMetrics.heightPixels * LIST_HEIGHT_SHARE).toInt()
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(SIDE_DP), 0, dp(SIDE_DP), 0)
            addView(text(NOTE_SP, noteColor).apply { setText(R.string.ringing_countries_note) })
            addView(searchField(), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                topMargin = dp(GAP_DP)
                bottomMargin = dp(GAP_DP)
            })
            addView(list, LinearLayout.LayoutParams(MATCH_PARENT, height))
        }

        activity.getAlertDialogBuilder()
            .setPositiveButton(org.fossify.commons.R.string.ok, null)
            .apply {
                activity.setupDialogStuff(content, this, R.string.ringing_countries) { dialog ->
                    dialog.setOnDismissListener { onChanged() }
                }
            }
    }

    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density).toInt()

    private fun text(sizeSp: Float, color: Int) = TextView(activity).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(color)
    }

    private fun searchField() = EditText(activity).apply {
        setHint(R.string.ringing_countries_search)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, LABEL_SP)
        setTextColor(activity.themeColor(ThemeSlot.SEARCH_TEXT))
        setHintTextColor(activity.themeColor(ThemeSlot.SEARCH_HINT))
        setSingleLine()
        setPadding(dp(GAP_DP), dp(GAP_DP / 2), dp(GAP_DP), dp(GAP_DP / 2))
        val density = resources.displayMetrics.density
        background = GradientDrawable().apply {
            cornerRadius = PILL_RADIUS_DP * density
            setColor(activity.themeColor(ThemeSlot.SEARCH_FILL))
            setStroke((HAIRLINE_DP * density).toInt().coerceAtLeast(1), activity.themeColor(ThemeSlot.SEARCH_BORDER))
        }
        doAfterTextChanged {
            filter(it?.toString().orEmpty().trim())
            adapter.notifyDataSetChanged()
        }
    }

    private fun filter(query: String) {
        val (chosen, others) = countries.filter {
            it.name.contains(query, ignoreCase = true) ||
                it.region.equals(query, ignoreCase = true) ||
                it.code.contains(query)
        }.partition { it.region in chosenAtOpening }

        rows = buildList {
            if (chosen.isNotEmpty()) {
                add(Row(null, activity.getString(R.string.ringing_countries_chosen)))
                chosen.forEach { add(Row(it)) }
            }
            if (others.isNotEmpty()) {
                add(Row(null, activity.getString(R.string.ringing_countries_others), divided = chosen.isNotEmpty()))
                others.forEach { add(Row(it)) }
            }
        }
    }

    private inner class HeadingViews {
        val line = View(activity).apply { setBackgroundColor(uiColorOfDivider()) }
        val label = text(NOTE_SP, activity.uiColor(UiRole.DIALOG_TITLE)).apply { setTypeface(typeface, Typeface.BOLD) }
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(line, LinearLayout.LayoutParams(MATCH_PARENT, dp(1)).apply { topMargin = dp(GAP_DP / 2) })
            addView(label)
            setPadding(0, 0, 0, dp(ROW_PADDING_DP))
        }

        private fun uiColorOfDivider() = activity.uiColor(UiRole.MENU_DIVIDER)
    }

    private inner class CountryViews {
        val flag = ImageView(activity)
        val name = text(LABEL_SP, textColor).apply { setSingleLine() }
        val code = text(NOTE_SP, noteColor).apply { setSingleLine() }
        val toggle = SwitchCompat(activity).apply {
            applyOutlinedSwitch(small = true)
            isClickable = false
            isFocusable = false
        }
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(ROW_PADDING_DP), 0, dp(ROW_PADDING_DP))
            addView(flag, LinearLayout.LayoutParams(dp(FLAG_DP), dp(FLAG_DP)).apply { marginEnd = dp(GAP_DP) })
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(name)
                addView(code)
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(toggle)
        }
    }

    private inner class CountriesAdapter : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(position: Int) = rows[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(position: Int) = if (rows[position].country == null) 0 else 1
        override fun areAllItemsEnabled() = false
        override fun isEnabled(position: Int) = rows[position].country != null

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = rows[position]
            return if (row.country == null) heading(row, convertView) else country(row.country, convertView)
        }

        private fun heading(row: Row, convertView: View?): View {
            val views = convertView?.tag as? HeadingViews ?: HeadingViews().also { it.root.tag = it }
            views.line.beVisibleIf(row.divided)
            views.label.text = row.heading
            return views.root
        }

        private fun country(country: Country, convertView: View?): View {
            val views = convertView?.tag as? CountryViews ?: CountryViews().also { it.root.tag = it }
            views.flag.setImageResource(CountryFlags.of(country.region))
            views.name.text = country.name
            views.code.text = country.code
            views.toggle.isChecked = country.region in activity.config.ringingCountries
            views.toggle.jumpDrawablesToCurrentState()
            views.root.setOnClickListener {
                val rings = country.region !in activity.config.ringingCountries
                val stored = activity.config.ringingCountries
                activity.config.ringingCountries = if (rings) stored + country.region else stored - country.region
                views.toggle.isChecked = rings
            }
            return views.root
        }
    }
}
