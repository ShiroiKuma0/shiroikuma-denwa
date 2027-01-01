package org.fossify.phone.filedialog

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import org.fossify.phone.R

// The three ways the app asks for a place on the disk: a file to save, a file to open, a directory. They stand in the place of
// Android's own contracts in registerForActivityResult. Each opens our own dialog (FileDialogActivity) where the app may see
// all files, and Android's picker where that is refused, so that the action never fails. What comes back is an address: "file:"
// from ours, "content:" from the picker — SkFiles takes both. Nothing else in the app may open a picker.

/** The kinds of file the app opens and saves. */
enum class SkFileKind(@StringRes val label: Int, val endings: Set<String>, val mimes: Array<String>) {
    BACKUP(R.string.sk_files_kind_backup, setOf("zip"), arrayOf("application/zip", "application/octet-stream", "*/*")),
    CALL_HISTORY(R.string.sk_files_kind_call_history, setOf("json"), arrayOf("application/json", "application/octet-stream")),
    ORG(R.string.sk_files_kind_org, setOf("org"), arrayOf("*/*")),
    FONT(R.string.sk_files_kind_font, setOf("ttf", "otf", "ttc"), arrayOf("*/*")),
    PICTURE(R.string.sk_files_kind_picture, setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif"), arrayOf("image/*"));

    /** [name] with this kind's ending, added where it was left out: without it the file could not be opened again. */
    fun named(name: String): String = if (SkFiles.ending(name) in endings) name else name.trimEnd('.') + "." + endings.first()
}

/** A file to be saved: what it is ([what]), the [name] offered, and where to begin — null: where the dialog was used last. */
class SaveRequest(@StringRes val what: Int, val kind: SkFileKind, val name: String, val start: Uri? = null)

/** A file to be opened, of one [kind]. */
class OpenRequest(@StringRes val what: Int, val kind: SkFileKind, val start: Uri? = null)

/** A directory to be chosen. */
class DirectoryRequest(@StringRes val what: Int, val start: Uri? = null)

private fun picked(resultCode: Int, intent: Intent?): Uri? = when {
    resultCode != Activity.RESULT_OK -> null
    else -> intent?.getStringExtra(FileDialogActivity.EXTRA_PICKED)?.let(Uri::parse) ?: intent?.data
}

/** Android's own picker for the same request: what comes where the access to all files is refused, or cannot be given. */
internal fun systemPicker(context: Context, mode: SkFileMode, start: Uri?, kind: SkFileKind?, name: String): Intent = when (mode) {
    SkFileMode.SAVE -> ActivityResultContracts.CreateDocument(kind?.mimes?.first() ?: "*/*").createIntent(context, name)
    SkFileMode.OPEN -> ActivityResultContracts.OpenDocument().createIntent(context, kind?.mimes ?: arrayOf("*/*"))
    SkFileMode.DIRECTORY -> ActivityResultContracts.OpenDocumentTree().createIntent(context, SkFiles.begin(start))
}

private fun dialog(context: Context, mode: SkFileMode, @StringRes what: Int, start: Uri?, kind: SkFileKind?, name: String): Intent =
    if (FileDialogActivity.serves(context)) {
        FileDialogActivity.intent(context, mode, what, start, kind, name)
    } else {
        systemPicker(context, mode, start, kind, name)
    }

/** Where the file is saved; a file that was there may be written over, which was asked. */
class SaveFile : ActivityResultContract<SaveRequest, Uri?>() {
    override fun createIntent(context: Context, input: SaveRequest) =
        dialog(context, SkFileMode.SAVE, input.what, input.start, input.kind, input.name)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? = picked(resultCode, intent)
}

class OpenFile : ActivityResultContract<OpenRequest, Uri?>() {
    override fun createIntent(context: Context, input: OpenRequest) =
        dialog(context, SkFileMode.OPEN, input.what, input.start, input.kind, "")

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? = picked(resultCode, intent)
}

class ChooseDirectory : ActivityResultContract<DirectoryRequest, Uri?>() {
    override fun createIntent(context: Context, input: DirectoryRequest) =
        dialog(context, SkFileMode.DIRECTORY, input.what, input.start, null, "")

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? = picked(resultCode, intent)
}
