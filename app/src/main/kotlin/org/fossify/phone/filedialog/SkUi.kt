package org.fossify.phone.filedialog

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.fossify.commons.helpers.uiColor
import org.fossify.commons.helpers.UiRole
import org.fossify.phone.extensions.ThemeDimen
import org.fossify.phone.extensions.ThemeSlot
import org.fossify.phone.extensions.config
import org.fossify.phone.extensions.themeColor
import org.fossify.phone.extensions.themeDimenDp

/**
 * What the file dialog calls its colours, and which of this app's roles each one is: a slot of ours ([ThemeSlot]) or a role of
 * the commons ([UiRole]). No colour is written here. The names are those of the sister apps' dialogs, so that a change made in
 * one can be carried over.
 */
enum class SkRole(private val slot: ThemeSlot? = null, private val role: UiRole? = null) {
    ACCENT(slot = ThemeSlot.PRIMARY),
    GROUND(slot = ThemeSlot.BACKGROUND),
    WARNING(slot = ThemeSlot.WARNING),
    PROGRESS(slot = ThemeSlot.PRIMARY),
    TEXT_NOTE(slot = ThemeSlot.SETTINGS_NOTE),
    TEXT_UNSET(slot = ThemeSlot.WARNING),
    FIELD_FRAME(role = UiRole.FIELD_LINE),
    FIELD_TEXT(role = UiRole.FIELD_TEXT),
    FIELD_CURSOR(role = UiRole.FIELD_CURSOR),
    SELECTED_GROUND(role = UiRole.FIELD_SELECTION),
    PILL_FRAME(role = UiRole.BUTTON_FRAME),
    PILL_TEXT(role = UiRole.BUTTON_TEXT),
    PILL_GROUND(role = UiRole.BUTTON_GROUND),
    PILL_DESTRUCTIVE(role = UiRole.BUTTON_DESTRUCTIVE),
    SLIDER_TRACK(slot = ThemeSlot.SWITCH_OFF),
    DIALOG_GROUND(role = UiRole.DIALOG_GROUND),
    DIALOG_FRAME(role = UiRole.DIALOG_FRAME),
    DIALOG_TITLE(role = UiRole.DIALOG_TITLE),
    DIALOG_TEXT(role = UiRole.DIALOG_TEXT),
    MENU_GROUND(role = UiRole.MENU_GROUND),
    MENU_FRAME(role = UiRole.MENU_FRAME),
    MENU_LABEL(role = UiRole.MENU_LABEL),
    LIST_PRIMARY(role = UiRole.LIST_TEXT),
    LIST_SECONDARY(role = UiRole.LIST_TEXT_SECONDARY),
    LIST_DIVIDER(role = UiRole.LIST_DIVIDER),
    FILTER_ON(slot = ThemeSlot.FILTER_ON),
    FILTER_OFF(slot = ThemeSlot.FILTER_OFF),
    FILTER_GLOW(slot = ThemeSlot.FILTER_GLOW),
    FILTER_BADGE(slot = ThemeSlot.FILTER_BADGE),
    FILTER_COUNT(slot = ThemeSlot.FILTER_COUNT),
    FILE_SURROUND(slot = ThemeSlot.FILE_SURROUND),
    FILE_SAVE(slot = ThemeSlot.FILE_SAVE),
    FILE_OPEN(slot = ThemeSlot.FILE_OPEN),
    FILE_DIRECTORY(slot = ThemeSlot.FILE_DIRECTORY),
    FILE_NAME(slot = ThemeSlot.FILE_NAME),
    FILE_BOX_FRAME(slot = ThemeSlot.FILE_BOX_FRAME),
    FILE_MARK(slot = ThemeSlot.FILE_MARK),
    FILE_BACK(slot = ThemeSlot.FILE_BACK),
    FILE_TOOL(slot = ThemeSlot.FILE_TOOL),
    FILE_ROW_LINE(slot = ThemeSlot.FILE_ROW_LINE),
    FILE_GRIP(slot = ThemeSlot.FILE_GRIP),
    SEARCH_NAME(slot = ThemeSlot.FILE_SEARCH_NAME),
    SEARCH_TAGS(slot = ThemeSlot.FILE_SEARCH_TAGS),
    SEARCH_REGEX(slot = ThemeSlot.FILE_SEARCH_REGEX),
    SEARCH_HOW(slot = ThemeSlot.FILE_SEARCH_HOW),
    FOUND_KINDS(slot = ThemeSlot.FOUND_KINDS),
    FOUND_CODES(slot = ThemeSlot.FOUND_CODES),
    FOUND_YEARS(slot = ThemeSlot.FOUND_YEARS),
    FOUND_DIRECTORIES(slot = ThemeSlot.FOUND_DIRECTORIES),
    FOUND_PICTURES(slot = ThemeSlot.FOUND_PICTURES),
    FOUND_VIDEOS(slot = ThemeSlot.FOUND_VIDEOS),
    FOUND_AUDIO(slot = ThemeSlot.FOUND_AUDIO),
    FOUND_DOCUMENTS(slot = ThemeSlot.FOUND_DOCUMENTS),
    FOUND_ARCHIVES(slot = ThemeSlot.FOUND_ARCHIVES),
    FOUND_APPS(slot = ThemeSlot.FOUND_APPS),
    FOUND_OTHER(slot = ThemeSlot.FOUND_OTHER);

    internal fun read(context: Context): Int = if (slot != null) context.themeColor(slot) else context.uiColor(role!!)
}

/** The measures of the dialog: in dp, hundredths of a dp, sp or per cent as said. The four with a [dimen] are set on the UI page. */
enum class SkSize(internal val default: Int, internal val hundredths: Boolean = false, internal val dimen: ThemeDimen? = null) {
    HEADING_SIZE(20),
    HEADING_WEIGHT(700),
    LABEL_SIZE(16),
    NOTE_SIZE(13),
    PILL_MAIN(300, hundredths = true),
    PILL_REGULAR(125, hundredths = true),
    PILL_ROUNDNESS(100),
    DIALOG_FRAME(200, hundredths = true),
    DIALOG_RADIUS(20),
    FILTER_ON_FRAME(300, hundredths = true),
    FILTER_OFF_FRAME(125, hundredths = true),
    FILTER_GLOW(100),
    FILTER_DIM(38),
    FILTER_BAR(0, dimen = ThemeDimen.FILTER_BAR),
    FILTER_BAR_CHOSEN(0, dimen = ThemeDimen.FILTER_BAR_CHOSEN),
    FILTER_BADGE(0, dimen = ThemeDimen.FILTER_BADGE),
    FILTER_CHIP(0, dimen = ThemeDimen.FILTER_CHIP),
}

/** The colours and measures as they stand when the dialog opens, read once: the dialog asks for them on every frame. */
object SkUi {
    /** What the dialog itself remembers: the order, the looks, the directories used last. */
    const val DIALOG_PREFS = "file_dialog"

    private var colors: Map<SkRole, Color> = emptyMap()
    private var dimens: Map<SkSize, Int> = emptyMap()
    private var write: ((String) -> Unit)? = null

    /** How the filters of the search are arranged; kept with the UI page's settings, so that it travels in their export. */
    var filterLayout by mutableStateOf("")
        private set

    fun load(context: Context) {
        val app = context.applicationContext
        colors = SkRole.entries.associateWith { Color(it.read(context)) }
        dimens = SkSize.entries.mapNotNull { size -> size.dimen?.let { size to context.themeDimenDp(it) } }.toMap()
        filterLayout = app.config.fileFilterLayout
        write = { app.config.fileFilterLayout = it }
        SkTagStore.path = app.config.tagListPath
    }

    fun color(role: SkRole): Color = colors.getValue(role)
    fun size(size: SkSize): Int = dimens[size] ?: size.default
    fun dp(size: SkSize): Dp = if (size.hundredths) (size.default / 100f).dp else size(size).dp

    fun storeFilterLayout(layout: String) {
        filterLayout = layout
        write?.invoke(layout)
    }
}

