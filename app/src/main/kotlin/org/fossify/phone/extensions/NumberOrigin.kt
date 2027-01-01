package org.fossify.phone.extensions

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.widget.ImageView
import android.widget.TextView
import org.fossify.commons.extensions.beVisibleIf
import org.fossify.phone.helpers.CountryFlags
import org.fossify.phone.helpers.NumberCountry
import org.fossify.phone.helpers.OnlineLookup

private const val FLAG_SHARE = 1.2f

// the bundled flag images are 136 × 128
private const val FLAG_RATIO = 128f / 136f
private const val PILL_RADIUS_DP = 100f
private const val PLACE_SEPARATOR = " · "

/**
 * Where a number is from, as the history, the call screen and the call notification show it: the
 * [flag] (0 for none) and name of the [country] of a foreign number — a Czech one has neither — and,
 * for a number in no address book, its [network] and the [spam] mark found online.
 */
class NumberOrigin(val flag: Int, val country: String, val network: String, val spam: String) {
    /** "France · Orange France", either part alone, or empty. */
    val place: String get() = listOf(country, network).filter { it.isNotEmpty() }.joinToString(PLACE_SEPARATOR)
}

fun Context.numberOrigin(number: String, isContact: Boolean): NumberOrigin {
    val region = NumberCountry.regionOf(number)
    val isForeign = region.isNotEmpty() && region != NumberCountry.HOME
    return NumberOrigin(
        flag = if (isForeign) CountryFlags.of(region) else 0,
        country = if (isForeign) NumberCountry.displayName(region) else "",
        network = if (isContact) "" else OnlineLookup.networkOf(this, number),
        spam = if (isContact) "" else OnlineLookup.spamMark(this, number),
    )
}

/** The flag before a number, as large as the text of the [line] it stands in; gone when there is none. */
fun ImageView.showFlag(flag: Int, line: TextView) {
    beVisibleIf(flag != 0)
    if (flag == 0) return
    setImageResource(flag)
    layoutParams = layoutParams.apply {
        width = (line.textSize * FLAG_SHARE).toInt()
        height = (line.textSize * FLAG_SHARE * FLAG_RATIO).toInt()
    }
}

/** The red "Spam · 12"; gone when nobody reported the number. A mark, not a button — so it is filled. */
fun TextView.showSpamMark(mark: String) {
    beVisibleIf(mark.isNotEmpty())
    if (mark.isEmpty()) return
    text = mark
    setTextColor(context.themeColor(ThemeSlot.SPAM_TEXT))
    background = GradientDrawable().apply {
        cornerRadius = PILL_RADIUS_DP * resources.displayMetrics.density
        setColor(context.themeColor(ThemeSlot.SPAM_GROUND))
    }
}
