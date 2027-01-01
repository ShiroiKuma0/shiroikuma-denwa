package org.fossify.phone.helpers

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract.PhoneLookup
import org.fossify.commons.extensions.getMyContactsCursor
import org.fossify.commons.extensions.hasPermission
import org.fossify.commons.helpers.MyContactsContentProvider
import org.fossify.commons.helpers.PERMISSION_READ_CONTACTS
import org.fossify.phone.extensions.config
import org.fossify.phone.extensions.hasSameTailAs

/**
 * A foreign caller nobody here knows does not ring (白い熊, 2026-12-30; 臨電話 has the same rule).
 *
 * No ringtone, no vibration, no call screen: the call notification alone announces it, the missed-call
 * notification comes silently, and the call stands in the history like any other. Telecom is told by
 * [org.fossify.phone.services.SimpleCallScreeningService] before anything sounds;
 * [org.fossify.phone.services.CallService] keeps the screen away.
 *
 * Foreign is a number **written with a country code** (`+` or `00`) that is not Czech. A bare or a
 * withheld number is not known to be foreign and rings. So does everyone in the contacts, and every
 * caller from a country on the list 白い熊 keeps (`config.ringingCountries`).
 */
object ForeignCalls {
    fun isQuiet(context: Context, number: String?): Boolean {
        if (!context.config.quietForeignCalls || !NumberCountry.isInternational(number)) return false
        val region = NumberCountry.regionOf(number)
        if (region == NumberCountry.HOME || region in context.config.ringingCountries) return false
        return isStranger(context, number!!)
    }

    /**
     * Whether [number] is certainly in no address book: neither the phone's nor 連絡先's private one.
     * When the contacts cannot be read nobody is a stranger — such a call rings, and its number is
     * sent nowhere. Asks two providers: not for the drawing of a row.
     */
    @Suppress("TooGenericExceptionCaught") // whatever a provider throws, the call must ring
    fun isStranger(context: Context, number: String): Boolean {
        if (number.isBlank() || !context.hasPermission(PERMISSION_READ_CONTACTS)) return false
        return try {
            val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
            val inPhoneBook = context.contentResolver.query(uri, arrayOf(PhoneLookup._ID), null, null, null)
                ?.use { it.moveToFirst() } ?: return false
            !inPhoneBook && !isPrivateContact(context, number)
        } catch (e: Exception) {
            Diag.log(Diag.Kind.CALLS) { "address book not readable: ${e.javaClass.simpleName}" }
            false
        }
    }

    // matched as the call screen matches it, so a call that shows a name is never a stranger's
    private fun isPrivateContact(context: Context, number: String): Boolean {
        val cursor = context.getMyContactsCursor(favoritesOnly = false, withPhoneNumbersOnly = true) ?: return false
        return MyContactsContentProvider.getSimpleContacts(context, cursor).any { contact ->
            contact.doesHavePhoneNumber(number) || contact.phoneNumbers.any { it.hasSameTailAs(number) }
        }
    }
}
