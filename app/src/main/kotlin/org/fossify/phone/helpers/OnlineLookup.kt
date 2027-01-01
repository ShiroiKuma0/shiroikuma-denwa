package org.fossify.phone.helpers

import android.content.Context
import android.content.SharedPreferences
import androidx.core.text.HtmlCompat
import org.fossify.phone.R
import org.fossify.phone.extensions.config
import org.json.JSONObject
import java.io.IOException
import java.io.Reader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

/**
 * Whether an unknown caller has been reported as spam, asked online while the call rings (白い熊,
 * 2026-12-30). The twin of 白い熊 臨電話's `SkOnlineId`, without the names it also shows.
 *
 * Two public sources are asked side by side, each filling in its own part:
 *
 * - **tellows** (`https://www.tellows.cz/num/<number>`, a Czech number without its code, any other as
 *   `00…`): the score from 1 (serious) to 9 (dangerous) with the number of ratings behind it, and the
 *   network or town the number's range belongs to. The Czech site answers for all countries; the
 *   French and Dutch ones turn a program away.
 * - **PhoneBlock** (`/api/num/<number>`, free, no key): the votes against the number, and against the
 *   block of numbers around it. The range's votes hold the number's own, so the larger is taken.
 *
 * **No reports is not a good report.** PhoneBlock answers `A_LEGITIMATE` for every number it never
 * heard of, so its `rating` is never read, and nothing on the screen ever says that a caller is safe.
 *
 * Only a number that **rings in** and is in no address book is asked about, and only with the switch on
 * ([org.fossify.phone.helpers.Config.onlineLookup]) — the number leaves the phone for it. The history
 * never asks by itself. Every ring asks again: a number nobody had reported yesterday may be today. A
 * fresh "nothing known" takes a source's part away, a failed request changes nothing. The call is never
 * held up: what is found takes its place when it comes ([addListener]).
 *
 * The store is the preferences file `online_ids`, one JSON string per number under `tel:<international
 * digits>`: `score`, `ratings` (tellows), `votes` (PhoneBlock), `net`, `at` — the keys 臨電話 uses. It
 * travels in `call_history.json` ([CallHistoryBackup]); renaming a key breaks old backups.
 *
 * tellows is a page made for people: when its markup changes the values simply stop arriving, and the
 * "calls" diagnostic says so.
 */
@Suppress("TooManyFunctions") // one small feature: the store, the two sources and what is shown of them
object OnlineLookup {
    private const val PREFS = "online_ids"
    private const val TEL = "tel:"
    private const val AT = "at"
    private const val SCORE = "score"
    private const val RATINGS = "ratings"
    private const val VOTES = "votes"
    private const val NETWORK = "net"

    private const val URL_TELLOWS = "https://www.tellows.cz/num/"
    private const val URL_PHONEBLOCK = "https://phoneblock.net/phoneblock/api/num/"
    private const val USER_AGENT = "Mozilla/5.0 (compatible; CallerLookup/1.0)"

    /** From this tellows score on (5 is unknown) the ratings are reports of spam. */
    private const val SPAM_SCORE = 7

    /** Fewer digits, the country code included, may be a service number of the network's own. */
    private const val FOREIGN_MIN_DIGITS = 10
    private const val CZECH_PREFIX = "420"
    private const val CZECH_NATIONAL_DIGITS = 9
    private const val MIN_DIGITS = 3

    private const val TIMEOUT_MS = 4000
    private const val MAX_PAGE_CHARS = 400_000
    private const val MAX_NETWORK_CHARS = 60

    /** The screening service and the in-call service both report one ring; the second is not asked about. */
    private const val SAME_RING_MS = 20_000L

    private val NUMBER = Regex("^\\+?[0-9 ()-]+$")
    private val SCORE_PICTURE = Regex("class=\"scoreimage\"[^>]*/score/s([1-9])\\.")
    private val RATING_COUNT = Regex("\"ratingCount\"\\s*:\\s*\"?(\\d+)")
    private val RANGE_OWNER = Regex("Předvolba:\\s*</strong>([^<]*)<")

    private val executor = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "online-lookup").apply { isDaemon = true }
    }

    private class Found(val spam: Int, val network: String)

    private val askedAt = ConcurrentHashMap<String, Long>()
    private val listeners = CopyOnWriteArraySet<() -> Unit>()

    @Volatile
    private var known: Map<String, Found>? = null

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ---- what is known ----

    /** [listener] is told, on any thread, whenever something was found, went away or was hidden. */
    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    /** The text of the red mark for [number], "Spam · 12", or empty when nobody reported it. */
    fun spamMark(context: Context, number: String?): String {
        val reports = found(context, number)?.spam ?: 0
        return if (reports > 0) context.getString(R.string.spam_mark, reports) else ""
    }

    /** The network or the town [number]'s range belongs to, or empty. */
    fun networkOf(context: Context, number: String?): String = found(context, number)?.network.orEmpty()

    // off hides what was found before as well as stopping the asking
    private fun found(context: Context, number: String?): Found? =
        if (context.config.onlineLookup) keyOf(number)?.let { known(context)[it] } else null

    @Synchronized
    private fun known(context: Context): Map<String, Found> = known ?: prefs(context).all.mapNotNull { (key, value) ->
        val entry = (value as? String)?.let { runCatching { JSONObject(it) }.getOrNull() }
        if (entry != null && key.startsWith(TEL)) key to foundIn(entry) else null
    }.toMap().also { known = it }

    private fun foundIn(entry: JSONObject): Found {
        val ratings = if (entry.optInt(SCORE) >= SPAM_SCORE) entry.optInt(RATINGS) else 0
        return Found(ratings + entry.optInt(VOTES), entry.optString(NETWORK))
    }

    /** `tel:` plus the digits with their country code; nine bare digits are read as a Czech number. */
    private fun keyOf(number: String?): String? {
        val trimmed = number.orEmpty().trim()
        if (!NUMBER.matches(trimmed)) return null
        val digits = trimmed.filter(Char::isDigit)
        return when {
            digits.length < MIN_DIGITS -> null
            trimmed.startsWith("+") -> TEL + digits
            trimmed.startsWith("00") -> TEL + digits.removePrefix("00")
            digits.length == CZECH_NATIONAL_DIGITS -> TEL + CZECH_PREFIX + digits
            else -> TEL + digits
        }
    }

    // ---- backup ----

    /** Every entry, for `call_history.json`. */
    fun exportJson(context: Context): JSONObject = JSONObject().apply {
        prefs(context).all.forEach { (key, value) ->
            val entry = (value as? String)?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (entry != null && key.startsWith(TEL)) put(key, entry)
        }
    }

    /** Entries of a backup fill what is missing; what is known here is at least as fresh. */
    fun importJson(context: Context, entries: JSONObject) {
        val prefs = prefs(context)
        val edit = prefs.edit()
        entries.keys().asSequence().filter { it.startsWith(TEL) && !prefs.contains(it) }.forEach { key ->
            entries.optJSONObject(key)?.let { edit.putString(key, it.toString()) }
        }
        edit.apply()
        synchronized(this) { known = null }
        changed()
    }

    /** After the switch was turned. */
    fun changed() = listeners.forEach { it() }

    // ---- asking ----

    /** [number] rings in. Looked up off this thread, when it is a stranger's and a source covers it. */
    fun onRinging(context: Context, number: String?) {
        val app = context.applicationContext
        if (!app.config.onlineLookup) return
        val key = keyOf(number)?.takeIf(::isCovered) ?: return
        val now = System.currentTimeMillis()
        val last = askedAt.put(key, now)
        if (last != null && now - last in 0 until SAME_RING_MS) return

        executor.execute {
            if (!ForeignCalls.isStranger(app, number!!)) return@execute
            // side by side: whichever answers first is shown first
            executor.execute { askPhoneBlock(app, key) }
            askTellows(app, key)
        }
    }

    // a whole Czech number, or one of a country we know
    private fun isCovered(key: String): Boolean {
        val digits = key.removePrefix(TEL)
        return if (digits.startsWith(CZECH_PREFIX)) {
            digits.length == CZECH_PREFIX.length + CZECH_NATIONAL_DIGITS
        } else {
            digits.length >= FOREIGN_MIN_DIGITS && NumberCountry.regionOf("+$digits").isNotEmpty()
        }
    }

    /** One source's part of the entry is written, the other's left as it stands. */
    private fun store(context: Context, key: String, change: (JSONObject) -> Unit) {
        val differs = synchronized(this) {
            val before = known(context)[key]
            val stored = prefs(context).getString(key, null).orEmpty()
            val entry = runCatching { JSONObject(stored) }.getOrDefault(JSONObject())
            change(entry)
            entry.put(AT, System.currentTimeMillis())
            prefs(context).edit().putString(key, entry.toString()).apply()
            val now = foundIn(entry)
            known = known(context) + (key to now)
            now.spam != (before?.spam ?: 0) || now.network != before?.network.orEmpty()
        }
        if (differs) changed()
    }

    private fun askTellows(context: Context, key: String) {
        val digits = key.removePrefix(TEL)
        val asked = if (digits.startsWith(CZECH_PREFIX)) digits.removePrefix(CZECH_PREFIX) else "00$digits"
        val page = fetch("tellows", key, URL_TELLOWS + asked) ?: return
        val score = SCORE_PICTURE.find(page)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val ratings = RATING_COUNT.find(page)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val network = networkIn(page)
        store(context, key) { entry ->
            listOf(SCORE, RATINGS, NETWORK).forEach(entry::remove)
            if (ratings > 0) entry.put(SCORE, score).put(RATINGS, ratings)
            if (network.isNotEmpty()) entry.put(NETWORK, network)
        }
        Diag.log(Diag.Kind.CALLS) { "lookup $key tellows: score=$score ratings=$ratings net=\"$network\"" }
    }

    // "Orange France - Francie" without its last part, the country: that is told from the number itself
    private fun networkIn(page: String): String {
        val raw = RANGE_OWNER.find(page)?.groupValues?.get(1) ?: return ""
        val owner = HtmlCompat.fromHtml(raw, HtmlCompat.FROM_HTML_MODE_LEGACY).toString()
            .replace(Regex("\\s+"), " ").trim()
        // anything longer is the page having changed under us
        return if (" - " in owner && owner.length <= MAX_NETWORK_CHARS) owner.substringBeforeLast(" - ").trim() else ""
    }

    private fun askPhoneBlock(context: Context, key: String) {
        val answer = fetch("phoneblock", key, "${URL_PHONEBLOCK}00${key.removePrefix(TEL)}?format=json") ?: return
        val json = runCatching { JSONObject(answer) }.getOrNull() ?: return
        val reported = maxOf(json.optInt("votes"), json.optInt("votesWildcard"), 0)
        val votes = if (json.optBoolean("whiteListed")) 0 else reported
        store(context, key) { entry ->
            if (votes > 0) entry.put(VOTES, votes) else entry.remove(VOTES)
        }
        Diag.log(Diag.Kind.CALLS) { "lookup $key phoneblock: votes=$votes" }
    }

    /** What [url] answers, or null — and a line in the diagnostics — when it does not. */
    @Suppress("TooGenericExceptionCaught") // a failed lookup of any kind is no result, never a crash
    private fun fetch(source: String, key: String, url: String): String? = try {
        fetch(url)
    } catch (e: Exception) {
        Diag.log(Diag.Kind.CALLS) { "lookup $key $source failed: ${e.javaClass.simpleName} ${e.message}" }
        null
    }

    private fun fetch(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.setRequestProperty("User-Agent", USER_AGENT)
            connection.setRequestProperty("Accept-Language", "cs")
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) throw IOException("http $code")
            return connection.inputStream.bufferedReader().use(::readPage)
        } finally {
            connection.disconnect()
        }
    }

    private fun readPage(reader: Reader): String {
        val buffer = CharArray(DEFAULT_BUFFER_SIZE)
        val text = StringBuilder()
        var read = reader.read(buffer)
        while (read >= 0 && text.length < MAX_PAGE_CHARS) {
            text.append(buffer, 0, read)
            read = reader.read(buffer)
        }
        return text.toString()
    }
}
