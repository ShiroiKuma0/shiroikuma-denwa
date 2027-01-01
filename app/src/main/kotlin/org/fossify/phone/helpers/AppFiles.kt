package org.fossify.phone.helpers

import org.fossify.commons.filedialog.SkFileKind
import org.fossify.phone.R

/** The kinds of file of this app alone, for the commons' file dialog; the common ones are in [SkFileKind]. */
object AppFiles {
    val BACKUP = SkFileKind(
        R.string.sk_files_kind_backup, setOf("zip"), arrayOf("application/zip", "application/octet-stream", "*/*")
    )
    val CALL_HISTORY = SkFileKind(
        R.string.sk_files_kind_call_history, setOf("json"), arrayOf("application/json", "application/octet-stream")
    )
}
