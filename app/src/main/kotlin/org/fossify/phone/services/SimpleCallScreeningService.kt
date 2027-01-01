package org.fossify.phone.services

import android.telecom.Call
import android.telecom.CallScreeningService
import org.fossify.commons.extensions.baseConfig
import org.fossify.commons.extensions.getMyContactsCursor
import org.fossify.commons.extensions.isNumberBlocked
import org.fossify.commons.helpers.ContactLookupResult
import org.fossify.commons.helpers.SimpleContactsHelper
import org.fossify.commons.helpers.isQPlus
import org.fossify.phone.helpers.Diag
import org.fossify.phone.helpers.ForeignCalls
import org.fossify.phone.helpers.OnlineLookup

class SimpleCallScreeningService : CallScreeningService() {

    override fun onScreenCall(callDetails: Call.Details) {
        val number = callDetails.handle?.schemeSpecificPart
        when {
            number != null && isNumberBlocked(number) -> {
                respondToCall(callDetails, isBlocked = true)
            }

            number != null && baseConfig.blockUnknownNumbers -> {
                val privateCursor = getMyContactsCursor(favoritesOnly = false, withPhoneNumbersOnly = true)
                val result = SimpleContactsHelper(this).existsSync(number, privateCursor)
                respondToCall(callDetails, isBlocked = result == ContactLookupResult.NotFound)
            }

            number == null && baseConfig.blockHiddenNumbers -> {
                respondToCall(callDetails, isBlocked = true)
            }

            else -> {
                respondToCall(callDetails, isBlocked = false)
            }
        }
    }

    private fun respondToCall(callDetails: Call.Details, isBlocked: Boolean) {
        val number = callDetails.handle?.schemeSpecificPart
        // An unknown foreign caller gets through without a sound; see ForeignCalls.
        val isQuiet = !isBlocked && ForeignCalls.isQuiet(this, number)
        if (!isBlocked) {
            OnlineLookup.onRinging(this, number)
        }

        Diag.log(Diag.Kind.CALLS) { "screened $number blocked=$isBlocked quiet=$isQuiet" }
        val response = CallResponse.Builder()
            .setDisallowCall(isBlocked)
            .setRejectCall(isBlocked)
            .setSkipCallLog(isBlocked)
            .setSkipNotification(isBlocked)
            .apply {
                if (isQPlus()) {
                    setSilenceCall(isQuiet)
                }
            }
            .build()

        respondToCall(callDetails, response)
    }
}
