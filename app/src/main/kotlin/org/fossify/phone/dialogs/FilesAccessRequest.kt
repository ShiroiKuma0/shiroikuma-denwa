package org.fossify.phone.dialogs

import android.app.KeyguardManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.appcompat.app.AlertDialog
import androidx.core.content.getSystemService
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.databinding.DialogMessageBinding
import org.fossify.commons.extensions.getAlertDialogBuilder
import org.fossify.commons.extensions.setupDialogStuff
import org.fossify.commons.helpers.isRPlus
import org.fossify.phone.R
import org.fossify.phone.filedialog.FileDialogActivity
import org.fossify.phone.filedialog.SkFiles
import org.fossify.phone.helpers.CallManager
import org.fossify.phone.helpers.NoCall

private const val SETTLE_MS = 600L

/**
 * Asks for the access to all files at every start by hand where it is not granted (白い熊, 2026-12-31, for all apps). One dialog
 * at a time: it comes once [activity] is in front with nothing over it, so after a permission request or a first-run
 * page; never over a call or the lock screen. There is no "do not ask again".
 */
internal class FilesAccessRequest(private val activity: BaseSimpleActivity) {
    private var isDue = false
    private var dialog: AlertDialog? = null
    private val ask = Runnable { askNow() }

    /** The app was opened by hand. */
    fun onStarted() {
        isDue = isRPlus() && !SkFiles.allowed
    }

    /** Nothing lies over the screen any more, or something came over it. */
    fun onFocusChanged(hasFocus: Boolean) {
        val view = activity.window.decorView
        view.removeCallbacks(ask)
        // a moment later: what the start itself opens comes first
        if (hasFocus && isDue) view.postDelayed(ask, SETTLE_MS)
    }

    fun onDestroyed() {
        activity.window.decorView.removeCallbacks(ask)
        dialog?.dismiss()
    }

    private fun askNow() {
        val isLocked = activity.getSystemService<KeyguardManager>()?.isKeyguardLocked == true
        if (!isDue || !activity.hasWindowFocus() || isLocked || CallManager.getPhoneState() != NoCall) return
        isDue = false
        if (SkFiles.allowed) return

        val view = DialogMessageBinding.inflate(activity.layoutInflater)
        view.message.setText(R.string.files_access_start_why)
        // until it is granted, Android's picker takes the place of our file dialog, which then does not ask a second time
        val builder = activity.getAlertDialogBuilder()
            .setPositiveButton(R.string.files_access_grant) { _, _ ->
                FileDialogActivity.noteRefused(activity)
                openPage()
            }
            .setNegativeButton(R.string.files_access_later) { _, _ -> FileDialogActivity.noteRefused(activity) }
            .setOnCancelListener { FileDialogActivity.noteRefused(activity) }
        activity.setupDialogStuff(view.root, builder, R.string.sk_files_access) { dialog = it }
    }

    private fun openPage() {
        listOf(
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.fromParts("package", activity.packageName, null)),
            // some builds of Android refuse the app's own page: then the list of all apps
            Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
        ).any { page -> runCatching { activity.startActivity(page) }.isSuccess }
    }
}
