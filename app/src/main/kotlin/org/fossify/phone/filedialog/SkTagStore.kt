package org.fossify.phone.filedialog

import java.io.File

/**
 * The tag list: an Org file that all of 白い熊's apps share ([SkTagList] reads it); its path is a setting of the UI page. This
 * app only reads it. Without it the search works, but other words do not find a tag.
 */
internal object SkTagStore {
    var path = ""

    private var kept: List<SkTag> = emptyList()
    private var keptOf = ""

    /** The tags of the list, read again when the file has changed; empty without one. Not for the main thread. */
    @Synchronized
    fun tags(): List<SkTag> {
        val file = File(path.ifEmpty { return emptyList() })
        val state = "$path|${file.length()}|${file.lastModified()}"
        if (state != keptOf) {
            kept = runCatching { SkTagList.parse(file.readText()) }.getOrDefault(emptyList())
            keptOf = state
        }
        return kept
    }
}
