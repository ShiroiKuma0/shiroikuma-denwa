package org.fossify.phone.helpers

import org.fossify.commons.helpers.TAB_CALL_HISTORY
import org.fossify.commons.helpers.TAB_CONTACTS
import org.fossify.commons.helpers.TAB_FAVORITES
import org.fossify.phone.BuildConfig

// shared prefs
const val SPEED_DIAL = "speed_dial"
const val REMEMBER_SIM_PREFIX = "remember_sim_"
const val GROUP_SUBSEQUENT_CALLS = "group_subsequent_calls"
const val OPEN_DIAL_PAD_AT_LAUNCH = "open_dial_pad_at_launch"
const val DISABLE_PROXIMITY_SENSOR = "disable_proximity_sensor"
const val DISABLE_SWIPE_TO_ANSWER = "disable_swipe_to_answer"
const val SHOW_TABS = "show_tabs"
const val FAVORITES_CONTACTS_ORDER = "favorites_contacts_order"
const val FAVORITES_CUSTOM_ORDER_SELECTED = "favorites_custom_order_selected"
const val WAS_OVERLAY_SNACKBAR_CONFIRMED = "was_overlay_snackbar_confirmed"
const val DIALPAD_VIBRATION = "dialpad_vibration"
const val DIALPAD_BEEPS = "dialpad_beeps"
const val HIDE_DIALPAD_NUMBERS = "hide_dialpad_numbers"
const val ALWAYS_SHOW_FULLSCREEN = "always_show_fullscreen"
// Our own call screen for a call Telecom gave to somebody else's in-call UI (Android Auto while it
// projects). See helpers/CarCallMonitor.
const val CAR_CALL_SCREEN = "car_call_screen"
const val SIM_1_COLOR = "sim_1_color"
const val SIM_2_COLOR = "sim_2_color"
// Stored SIM colors carry this when the user has not picked one, and the fork default applies
const val SIM_COLOR_UNSET = -1
// Named "theme_…" so the backup files it under Appearance like every other themed key
const val SIM_TEXT_BOLD = "theme_sim_text_bold"
const val SWIPE_TO_CALL = "swipe_to_call"
const val USE_IMPERIAL_DATE = "use_imperial_date"
const val CALL_TIME_FORMAT = "call_time_format"
const val CALL_DURATION_FORMAT = "call_duration_format"
// The caller block on the call screen: which contact fields it shows, in what order and on which
// lines (see helpers/CallScreenFields), plus whether a nickname stands in for the name shape when the
// caller has one. Named "theme_…" so a backup files them under Appearance with the rest of the look.
const val CALL_SCREEN_FIELDS = "theme_call_screen_fields"
const val CALL_SCREEN_PREFER_NICKNAME = "theme_call_screen_prefer_nickname"
const val THEME_V1_SEEDED = "theme_v1_seeded"
const val PURE_YELLOW_MIGRATED = "pure_yellow_migrated"
const val CALL_DIVIDER_MIGRATED = "call_divider_migrated"
const val SLOTS_MOVED_TO_ROLES = "slots_moved_to_roles"
const val MENU_SLOTS_MOVED_TO_ROLES = "menu_slots_moved_to_roles"
const val UI_SECTION_ORDER = "theme_ui_section_order"
// Under "theme_", so that they travel in the Appearance part of the export; the names are stored: never rename one.
const val FILE_FILTER_LAYOUT = "theme_file_filter_layout"
const val TAG_LIST_PATH = "theme_tag_list_path"

// The share dialog (sharedialog/), JSON lists; under "theme_" for the same reason, and stored: never rename one.
const val SHARE_ORDER = "theme_share_order"
const val SHARE_LINKS = "theme_share_links"
const val SHARE_HIDDEN = "theme_share_hidden"
const val SHARE_EDITS = "theme_share_edits"
const val UI_SECTIONS_OPEN = "theme_ui_sections_open"
// Unknown foreign callers do not ring, and the countries whose callers ring anyway (helpers/ForeignCalls);
// unknown callers are looked up online (helpers/OnlineLookup). Stored keys: never rename them.
const val QUIET_FOREIGN_CALLS = "quiet_foreign_calls"
const val QUIET_FOREIGN_RINGING_COUNTRIES = "quiet_foreign_ringing_countries"
const val ONLINE_LOOKUP = "online_lookup"
const val OPEN_CONTACTS_APP_FOR_TAB = "open_contacts_app_for_tab"
const val FONT_FAMILY_PREFIX = "font_family_" // String, "" = system/global default
const val FONT_WEIGHT_PREFIX = "font_weight_" // Int, 0 = default, else 100..900
const val FONT_SIZE_PREFIX = "font_size_"     // Int sp, 0 = default
const val MAX_FONT_SIZE_SP = 40

// Granular theming
const val THEME_UNSET = Int.MIN_VALUE // a slot with this stored value follows its inherited default
const val PALETTE_BLACK = 0xFF000000.toInt()
const val PALETTE_YELLOW = 0xFFFFFF00.toInt()
// SIM badge defaults — pure like the yellow above, so the two SIMs are told apart at a glance
const val PALETTE_RED = 0xFFFF0000.toInt()
const val PALETTE_BLUE = 0xFF0000FF.toInt()
// The family's dim gold: explanations and their left rules on the UI page (ThemeSlot.SETTINGS_NOTE)
const val PALETTE_DIM_GOLD = 0xFFC8C800.toInt()
// The family's darker opaque yellow: the thin line between two calls of one day (and an off switch)
const val PALETTE_DIM_YELLOW = 0xFF8C8C00.toInt()
// Menu icon roles (ThemeSlot.MENU_ROLE_*): what an icon's colour says its row does. Share, view, block
// and delete are commons roles and take their defaults there; the message blue is lighter than
// PALETTE_BLUE because a thin glyph in pure blue all but vanishes on black.
// The call log's number line: the accent, a shade paler, so it sits behind the name above it
const val PALETTE_PALE_YELLOW = 0xFFFFFFB0.toInt()
const val PALETTE_GREEN = 0xFF00FF00.toInt()
const val PALETTE_MESSAGE_BLUE = 0xFF4D94FF.toInt()
const val PALETTE_CYAN = 0xFF00FFFF.toInt()
// Defaults that used to be read from the commons' material palette (deleted in sk18): an incoming
// call's arrow — which had a lighter value under the system's dark mode, kept — and the in-call accept
// and decline rings.
const val PALETTE_INCOMING_BLUE = 0xFF1E88E5.toInt()
const val PALETTE_INCOMING_BLUE_NIGHT = 0xFF64B5F6.toInt()
const val PALETTE_ACCEPT_GREEN = 0xFF88D168.toInt()
const val PALETTE_DECLINE_RED = 0xFFEF5350.toInt()
// Something is missing (no backup directory, a refused permission): a red of its own, lighter than delete
const val PALETTE_WARNING = 0xFFFF5252.toInt()
// The call screen's filled buttons, the same in every sister app with calls (白い熊, 2026-12-30)
const val PALETTE_CALL_GREEN = 0xFF00A550.toInt()
const val PALETTE_CALL_RED = 0xFFD50000.toInt()
// The car call screen's filled discs and the notification's handsets, with the glyph drawn on a disc
const val PALETTE_DISC_GREEN = 0xFF50A43B.toInt()
const val PALETTE_DISC_RED = 0xFFD32F2F.toInt()
const val PALETTE_DISC_GLYPH = 0xFFFFFFFF.toInt()
const val PALETTE_NOTIFICATION_GREY = 0xFF757575.toInt()
// The bar of a held call on the call screen: a faint shade over the background
// The file dialog: the family's settled orange, rose and two blues, and the grey of "other files"
const val PALETTE_ORANGE = 0xFFFF8000.toInt()
const val PALETTE_ROSE = 0xFFFF3D7F.toInt()
const val PALETTE_HEAVY_BLUE = 0xFF0066FF.toInt()
const val PALETTE_LIGHT_BLUE = 0xFF00B0FF.toInt()
// The swatches of the share pill's editor, the same in every sister app; what is chosen is stored as its colour
val SHARE_SWATCHES = intArrayOf(
    0xFF3399FF.toInt(), PALETTE_YELLOW, PALETTE_DIM_YELLOW, 0xFFFF2222.toInt(), 0xFFFF8800.toInt(),
    0xFF33DD33.toInt(), 0xFF00DDEE.toInt(), 0xFFFFFFFF.toInt(),
)
const val PALETTE_OTHER_GREY = 0xFF9E9E9E.toInt()
const val PALETTE_HELD_SHADE = 0x37000000
// The material yellow PALETTE_YELLOW used to be; persisted colors carrying its RGB are rewritten
// once at startup (see migrateToPureYellowIfNeeded)
const val LEGACY_PALETTE_YELLOW = 0xFFFFEB3B.toInt()

const val ALL_TABS_MASK = TAB_CONTACTS or TAB_FAVORITES or TAB_CALL_HISTORY

// Our Contacts fork (shiroikuma-renrakusaki); when installed, the Contacts and Favorites tabs hand off to it
val contactsAppPackages = listOf("shiroikuma.renrakusaki", "shiroikuma.renrakusaki.debug")

// Int extra (a commons TAB_* mask) naming the tab to open. Bidirectional: we send it to renrakusaki's
// MainActivity on a hand-off, and renrakusaki sends it back to ours when the Recents tab on the bar it
// wears for us is tapped. Must match OPEN_TAB_INTENT_EXTRA in the renrakusaki repo.
const val CONTACTS_APP_OPEN_TAB_EXTRA = "shiroikuma_open_tab"

// Sent with CONTACTS_APP_OPEN_TAB_EXTRA = TAB_CALL_HISTORY by renrakusaki's "電話で全履歴 ›" on a contact
// screen: the contact's numbers (ArrayList<String>, as stored) and its display name. Recents opens
// narrowed to calls with any of those numbers, under the "Calls with <name>" banner.
// Must match the renrakusaki repo's names for the same extras.
const val RECENTS_FILTER_NUMBERS_EXTRA = "shiroikuma_recents_filter_numbers"
const val RECENTS_FILTER_NAME_EXTRA = "shiroikuma_recents_filter_name"
const val CONTACTS_APP_MAIN_ACTIVITY = "org.fossify.contacts.activities.MainActivity"

// 臨電話 (our SIP dialer, shiroikuma-rindenwa): the fourth tab of the bar the three apps share. It has no
// page here — the tab opens Rindenwa on its own call history — and it is only drawn when Rindenwa is
// installed. The boolean extra is the one Rindenwa's MainActivity honours (its EXTRA_OPEN_HISTORY).
const val RINDENWA_PACKAGE = "shiroikuma.rindenwa"
const val RINDENWA_MAIN_ACTIVITY = "org.linphone.ui.main.MainActivity"
const val RINDENWA_OPEN_HISTORY_EXTRA = "shiroikuma_open_history"

// 白い熊 メッセージ, which the ✉ of a call-log row opens on that number's conversation
const val MESSEJI_PACKAGE = "shiroikuma.messeji"

// The pages we hold, in the order of the bar all three apps share: Favorites, Contacts, 電話 (then 臨電話,
// which is a tab without a page — see RINDENWA_PACKAGE).
val tabsList = arrayListOf(TAB_FAVORITES, TAB_CONTACTS, TAB_CALL_HISTORY)

private const val PATH = "org.fossify.phone.action."
const val ACCEPT_CALL = PATH + "ACCEPT_CALL"
const val DECLINE_CALL = PATH + "DECLINE_CALL"
// The same two, for a call we hold no Call object for — they go through TelecomManager instead
const val END_CAR_CALL = PATH + "END_CAR_CALL"
const val ACCEPT_CAR_CALL = PATH + "ACCEPT_CAR_CALL"

// ---- 保存復元: the sister-app state-export automation contract (see receivers/StateExportReceiver) ----

// The master switch (default ON since contract v2) and, separately, whether a caller must also present
// the shared secret (default OFF) — a token sent to an app that does not ask for one is ignored, never
// refused. All three keys are device-local: SettingsExport.PREFS_EXCLUDE keeps them out of every backup
// this app writes, because each device owns its own security state. See helpers/AutomationAuth.
const val AUTOMATION_ENABLED = "automation_enabled"
const val AUTOMATION_REQUIRE_TOKEN = "automation_require_token"
const val AUTOMATION_TOKEN = "automation_token"

// Namespaced on the INSTALLED package id (shiroikuma.denwa[.debug]), not on the code namespace the
// app's other intents use, and derived from BuildConfig so they can never drift from the manifest's
// ${applicationId} filters.
val ACTION_EXPORT_STATE = "${BuildConfig.APPLICATION_ID}.action.EXPORT_STATE"
val ACTION_LIST_CATEGORIES = "${BuildConfig.APPLICATION_ID}.action.LIST_CATEGORIES"

// Stops the export in flight. Fire-and-forget: token-gated like the others, but it never replies, and
// it is a silent no-op when nothing is running.
val ACTION_CANCEL_EXPORT = "${BuildConfig.APPLICATION_ID}.action.CANCEL_EXPORT"

// Contract extras — deliberately bare names, shared verbatim by every sister app.
const val EXTRA_AUTOMATION_TOKEN = "token"
const val EXTRA_BACKUP_PATH = "path"
const val EXTRA_EXPORT_ITEMS = "items"
const val EXTRA_PROGRESS_ACTION = "progress_action"
const val EXTRA_REPLY_ACTION = "reply_action"
const val EXTRA_REPLY_PACKAGE = "reply_package"
const val EXTRA_REPLY_ID = "reply_id"
const val EXTRA_REPLY_RESULT = "result"
const val EXTRA_PROGRESS_APP = "app"
const val EXTRA_PROGRESS_TEXT = "text"
const val EXTRA_PROGRESS_CURRENT = "current"
const val EXTRA_PROGRESS_TOTAL = "total"
const val EXTRA_PROGRESS_UNIT = "unit"

// At most one progress broadcast per this many ms; the final one is always sent.
const val PROGRESS_THROTTLE_MS = 500L

const val DIALPAD_TONE_LENGTH_MS = 150L // The length of DTMF tones in milliseconds

// The shortest DTMF tone we transmit during a call. ITU-T Q.24 allows 40ms, but IVR gateways
// routinely swallow bursts that short once the audio has been transcoded, so every digit stays
// on air at least this long even if the key is only tapped.
const val MIN_DTMF_TONE_LENGTH_MS = 250L

// Silence between two consecutive transmitted DTMF digits, so the far end hears them as separate.
const val DTMF_GAP_MS = 100L
