package org.fossify.phone.sharedialog

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.fossify.phone.extensions.config

/**
 * A direct target: one [destination] inside another [app], such as a paired device of 魔法絨毯 or a chat of Jami. [name] and
 * [picture], a small PNG in Base64, are what that app gave with it; what was changed here is a [ShareEdit].
 */
@Serializable
data class ShareLink(val app: String, val destination: String, val name: String, val picture: String? = null) {
    val key get() = "link:$app:$destination"
}

/**
 * What was changed on a pill in its editor, only what differs: null means the pill's own. [icon] is a key of
 * [SharePill.GLYPHS]; [picture] stands in its place ([SharePicture]), the icon of some app ([appIcon]) or a picture of one's own.
 */
@Serializable
data class ShareEdit(
    val name: String? = null,
    val icon: String? = null,
    val color: Int? = null,
    val frame: Boolean = false,
    val text: Boolean = false,
    val picture: String? = null,
    val appIcon: Boolean = false,
) {
    val isChange get() = name != null || icon != null || color != null || picture != null
}

/**
 * What the share dialog keeps: the order, the direct targets, the edits of the pills, the hidden apps. All of it stands in
 * the Appearance part of the export. After 白い熊 書類管理 (skui/SkShare.kt).
 */
internal object ShareLinks {
    private val json = Json { ignoreUnknownKeys = true }

    private inline fun <reified T> read(text: String, none: T): T =
        if (text.isEmpty()) none else runCatching { json.decodeFromString<T>(text) }.getOrDefault(none)

    fun order(context: Context): List<String> = read(context.config.shareOrder, emptyList())

    fun keepOrder(context: Context, keys: List<String>) {
        context.config.shareOrder = written(keys)
    }

    fun all(context: Context): List<ShareLink> = read(context.config.shareLinks, emptyList())

    /** By the key of the pill. That of an app that is gone stays: it may come back. */
    fun edits(context: Context): Map<String, ShareEdit> = read(context.config.shareEdits, emptyMap())

    private fun written(keys: List<String>) = if (keys.isEmpty()) "" else json.encodeToString(keys)

    private fun keep(context: Context, order: List<String>, links: List<ShareLink>, edits: Map<String, ShareEdit>) =
        context.config.keepShare(written(order), json.encodeToString(links), json.encodeToString(edits))

    fun keepEdit(context: Context, key: String, edit: ShareEdit?) {
        val others = edits(context) - key
        keep(context, order(context), all(context), if (edit == null) others else others + (key to edit))
    }

    fun has(context: Context, key: String) = all(context).any { it.key == key }

    /**
     * Puts [link] in the place of the one with [oldKey], or before all others when that is null. With another destination the
     * key is another one: its place and its edits go along, all in one write. False, and nothing written, when another pill
     * has the destination already.
     */
    fun put(context: Context, oldKey: String?, link: ShareLink, edit: ShareEdit?): Boolean {
        val key = link.key
        if (key != oldKey && has(context, key)) return false
        val links = all(context)
        val known = links.any { it.key == oldKey }
        val order = order(context)
        val places = when (oldKey) {
            null -> listOf(key) + (order - key)
            key -> order
            else -> (order - key).map { if (it == oldKey) key else it }
        }
        val others = edits(context) - setOfNotNull(oldKey, key)
        keep(
            context, places,
            if (known) links.map { if (it.key == oldKey) link else it } else links + link,
            if (edit == null) others else others + (key to edit),
        )
        return true
    }

    fun remove(context: Context, link: ShareLink) =
        keep(context, order(context) - link.key, all(context).filter { it.key != link.key }, edits(context) - link.key)

    fun hidden(context: Context): List<String> = read(context.config.shareHidden, emptyList())

    fun setHidden(context: Context, component: String, hide: Boolean) {
        val others = hidden(context) - component
        context.config.shareHidden = json.encodeToString(if (hide) others + component else others)
    }
}
