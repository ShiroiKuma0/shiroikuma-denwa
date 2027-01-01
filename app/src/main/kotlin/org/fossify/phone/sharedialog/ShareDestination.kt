package org.fossify.phone.sharedialog

import android.app.Activity
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.extensions.toast
import org.fossify.phone.R

/**
 * The contract between the 白い熊 apps for a direct target, written down in the black-yellow-theme skill (“Direct targets in
 * another app”) and in 書類管理's skui/SkShareDestination.kt: an app that answers [ACTION_PICK] lets one of its destinations be
 * chosen and gives back an opaque text, which goes with every later share, a name, and where it has them a small picture and
 * the word that the contact is a protected one. We share files only, so “shiroikuma.share.TEXT” is never asked for.
 */
internal object ShareDestination {
    private const val ACTION_PICK = "shiroikuma.action.PICK_SHARE_DESTINATION"
    private const val ACTION_SEND_TO = "shiroikuma.action.SEND_TO_DESTINATION"
    private const val EXTRA_DESTINATION = "shiroikuma.extra.SHARE_DESTINATION"
    private const val EXTRA_LABEL = "shiroikuma.extra.SHARE_DESTINATION_LABEL"
    private const val EXTRA_ICON = "shiroikuma.extra.SHARE_DESTINATION_ICON"
    private const val EXTRA_PROTECTED = "shiroikuma.extra.SHARE_DESTINATION_PROTECTED"
    private const val PICTURE_MOST_BYTES = 128 * 1024

    /** What was chosen in the other app; [isProtected] is not kept. */
    class Picked(val link: ShareLink, val isProtected: Boolean)

    /** [current] is marked in the other app as the present choice. */
    private class Request(val app: String, val current: String?)

    private class Contract(private val unnamed: String) : ActivityResultContract<Request, Picked?>() {
        private var app = ""

        override fun createIntent(context: Context, input: Request): Intent {
            app = input.app
            return Intent(ACTION_PICK).setPackage(input.app).apply { input.current?.let { putExtra(EXTRA_DESTINATION, it) } }
        }

        override fun parseResult(resultCode: Int, intent: Intent?): Picked? {
            val destination = intent?.getStringExtra(EXTRA_DESTINATION).orEmpty()
            if (resultCode != Activity.RESULT_OK || intent == null || destination.isEmpty()) return null
            val name = intent.getStringExtra(EXTRA_LABEL).orEmpty().ifBlank { unnamed }
            val link = ShareLink(app, destination, name, readPicture(intent.getByteArrayExtra(EXTRA_ICON)))
            return Picked(link, intent.getBooleanExtra(EXTRA_PROTECTED, false))
        }
    }

    // The picture comes from another app: its size is looked at before it is decoded, and what is kept is encoded anew. One
    // that is not as agreed is left out, and the app's icon stands in.
    private fun readPicture(bytes: ByteArray?): String? {
        if (bytes == null || bytes.isEmpty() || bytes.size > PICTURE_MOST_BYTES) return null
        return runCatching {
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
            val agreed = size.outMimeType == "image/png" && size.outWidth in 1..SharePicture.SIZE_PX && size.outHeight in 1..SharePicture.SIZE_PX
            if (!agreed) return null
            SharePicture.encode(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
        }.getOrNull()
    }

    /** Opens the chooser of [app]; [chosen] is called only when something was chosen. */
    fun pick(activity: BaseSimpleActivity, app: String, current: String?, chosen: (Picked) -> Unit) {
        var launcher: ActivityResultLauncher<Request>? = null
        val contract = Contract(activity.getString(R.string.share_unnamed))
        launcher = activity.activityResultRegistry.register("share_pick_" + System.nanoTime(), contract) { picked ->
            launcher?.unregister()
            if (picked != null) chosen(picked)
        }
        // the app may have gone away, or not let us in
        runCatching { launcher.launch(Request(app, current)) }.onFailure {
            launcher.unregister()
            activity.toast(R.string.share_app_gone)
        }
    }

    /** The apps that have places of their own to offer: package to name. */
    fun offering(context: Context): Map<String, String> {
        val packages = context.packageManager
        return packages.queryIntentActivities(Intent(ACTION_PICK), PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo }
            .filter { it.exported && it.packageName != context.packageName }
            .associate { it.packageName to it.applicationInfo.loadLabel(packages).toString() }
    }

    /** The intent that sends [files] to [link] at once: the app's own small dialog, else its ordinary share; null when it is gone. */
    fun sending(context: Context, link: ShareLink, files: List<Uri>, type: String): Intent? {
        val share = if (files.size > 1) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND
        return listOf(ACTION_SEND_TO, share).firstNotNullOfOrNull { action ->
            val intent = Intent(action).setPackage(link.app).setType(type)
            context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
                .firstOrNull { it.activityInfo.exported }
                ?.let { intent.setComponent(ComponentName(it.activityInfo.packageName, it.activityInfo.name)) }
        }?.apply {
            putExtra(EXTRA_DESTINATION, link.destination)
            if (files.size > 1) {
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(files))
            } else {
                putExtra(Intent.EXTRA_STREAM, files.first())
            }
            // The system fills the clip data for its own send actions only, and the right to read goes by the clip data.
            clipData = ClipData.newRawUri("", files.first()).also { clip ->
                files.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
