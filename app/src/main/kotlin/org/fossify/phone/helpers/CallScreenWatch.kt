package org.fossify.phone.helpers

import android.os.Handler
import android.os.Looper
import android.telecom.Call
import org.fossify.phone.activities.CallActivity
import org.fossify.phone.extensions.getStateCompat

/**
 * A ringing call whose screen we raise ourselves needs no banner over the top of that screen, so its
 * notification stays on the quiet channel (白い熊, 2026-12-30). The system may keep the screen from
 * coming up without telling us, though, and the call would then ring unseen: this looks after
 * [TIMEOUT_MS] whether it is there.
 */
class CallScreenWatch {
    private val handler = Handler(Looper.getMainLooper())
    private var quietCall: Call? = null

    fun isQuiet(call: Call) = call === quietCall

    fun start(call: Call, onScreenMissing: () -> Unit) {
        quietCall = call
        handler.postDelayed({
            if (isQuiet(call) && call.getStateCompat() == Call.STATE_RINGING && !CallActivity.isShown) {
                quietCall = null
                onScreenMissing()
            }
        }, TIMEOUT_MS)
    }

    fun forget(call: Call) {
        if (isQuiet(call)) {
            quietCall = null
        }
    }

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        quietCall = null
    }

    private companion object {
        const val TIMEOUT_MS = 1500L
    }
}
