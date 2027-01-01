// Ported from 白い熊 走査 (its package sk), where the dialog was built in Compose first; a change of the form is made in each app.
@file:Suppress(
    "MaxLineLength", "MagicNumber", "LongMethod", "CyclomaticComplexMethod", "LongParameterList", "TooManyFunctions",
    "ReturnCount", "ComplexCondition", "NestedBlockDepth", "LargeClass", "MatchingDeclarationName",
)

package org.fossify.phone.filedialog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import org.fossify.phone.R
import kotlin.math.roundToInt

/*
 * The one look of every list that is narrowed — the black-yellow theme, “Filters”; carried over from 白い熊 自由作業盤,
 * where it was first built. Here without the search field (白い熊, 2026-12-20, over the picture of the proposal).
 *
 * From the top: [FilterShareBar] where the items fall into exclusive states (a tap chooses a state, a tap on the chosen one
 * goes back to all, held it shows the state's name and count); [FilterRow] (only what is on, as tokens with ✕, or the pinned
 * filters as thin chips; the count “found / total”; the fold button with the number of things that are on);
 * [FilterFoldUnder], in place under the row, one line per group, “All” / “Less”, “Clear”, open until folded. Filtering is
 * live: there is no Apply.
 *
 * DRAGGING ([FilterHeadState]): held and carried, a chip moves, the others making room under the finger; held and let go, it
 * says what it does. In the fold-under a chip moves only within its own group, and the group lines are reordered by dragging
 * their heading; carried up into the row, a filter is pinned, carried from the row back down, unpinned. “All” stays first.
 * Order, pins and whether the fold-under is open are kept per screen in the UI settings ([FilterLayout]) and travel in the
 * export.
 *
 * MEASURES are the UI page's, section “Filters”. Colours are its roles. On = a thick frame in the filter's colour, bold text
 * and a soft glow; never a fill. The glow is three fading strokes, not a blur, which would be computed anew on every frame.
 */

/** One filter: a chip in the fold-under, a token in the row when it is on. */
data class FilterItem(
    val key: String,
    val label: String,
    val color: Color,
    val icon: ImageVector? = null,
    val count: Int? = null,
    val on: Boolean = false,
    /** “All”: stays first in its group, cannot be pinned. */
    val fixed: Boolean = false,
    /** What it does, in a sentence — said when it is held and let go. */
    val note: String? = null,
    val onToggle: () -> Unit,
)

/** One line of the fold-under: a heading in the group's colour, then its chips. */
data class FilterGroup(val key: String, val name: String, val color: Color, val icon: ImageVector, val items: List<FilterItem>)

/** One exclusive state, a segment of the share bar. */
data class FilterState(val key: String, val label: String, val color: Color, val icon: ImageVector, val count: Int)

/** What a screen's filters remember: the order of the groups and of their chips, the pinned ones, and how the fold-under stands. */
object FilterLayout {
    data class Screen(
        val groups: List<String> = emptyList(), val items: Map<String, List<String>> = emptyMap(), val pins: List<String> = emptyList(),
        val open: Boolean = false, val wide: Boolean = false,
    )

    private fun list(a: JSONArray?) = if (a == null) emptyList() else List(a.length()) { a.optString(it) }

    fun read(encoded: String, screen: String): Screen = runCatching {
        if (encoded.isBlank()) return Screen()
        val o = JSONObject(encoded).optJSONObject(screen) ?: return Screen()
        val items = o.optJSONObject("i")?.let { i -> i.keys().asSequence().associateWith { list(i.optJSONArray(it)) } }.orEmpty()
        Screen(list(o.optJSONArray("g")), items, list(o.optJSONArray("p")), o.optBoolean("o"), o.optBoolean("w"))
    }.getOrDefault(Screen())

    fun write(encoded: String, screen: String, layout: Screen): String {
        val root = runCatching { JSONObject(encoded) }.getOrDefault(JSONObject())
        root.put(screen, JSONObject().apply {
            put("g", JSONArray(layout.groups)); put("p", JSONArray(layout.pins))
            put("i", JSONObject().apply { layout.items.forEach { (k, v) -> put(k, JSONArray(v)) } })
            put("o", layout.open); put("w", layout.wide)
        })
        return root.toString()
    }

    /** [items] in the stored [order]: the fixed ones first, known ones as stored, the rest in their own order. */
    fun <T> arrange(items: List<T>, order: List<String>, key: (T) -> String, fixedFirst: (T) -> Boolean = { false }): List<T> {
        val byKey = items.associateBy(key)
        val head = items.filter(fixedFirst)
        val free = items.filter { !fixedFirst(it) }
        val stored = order.mapNotNull { byKey[it] }.filter { it in free }.distinct()
        return head + stored + free.filter { it !in stored }
    }

    /** [list] with [key] moved to [index] (counted in the list without it). */
    fun moved(list: List<String>, key: String, index: Int): List<String> {
        val rest = list.filter { it != key }
        val at = index.coerceIn(0, rest.size)
        return rest.subList(0, at) + key + rest.subList(at, rest.size)
    }
}

/** The soft light round something chosen: three strokes, fading outwards. */
private fun Modifier.glow(color: Color, on: Boolean, corner: Dp, strength: Float): Modifier = if (!on || strength <= 0f) this else drawBehind {
    val r = corner.toPx()
    for ((i, alpha) in listOf(0.30f, 0.16f, 0.07f).withIndex()) {
        val grow = (i + 1) * 2.5.dp.toPx()
        drawRoundRect(
            color = color.copy(alpha = (alpha * strength).coerceIn(0f, 1f)), topLeft = Offset(-grow, -grow),
            size = Size(size.width + 2 * grow, size.height + 2 * grow), cornerRadius = CornerRadius(r + grow, r + grow), style = Stroke(width = 2.5.dp.toPx()),
        )
    }
}

private fun dim(color: Color, factor: Float) = Color(color.red * factor, color.green * factor, color.blue * factor, color.alpha)

private val thick get() = SkUi.dp(SkSize.FILTER_ON_FRAME)
private val thin get() = SkUi.dp(SkSize.FILTER_OFF_FRAME)
private val glowStrength get() = SkUi.size(SkSize.FILTER_GLOW) / 100f
private val chipHeight get() = SkUi.dp(SkSize.FILTER_CHIP)

// ------------------------------------------------------------------------------------------------
// The head's state: the fold-under, the layout, and a drag in progress
// ------------------------------------------------------------------------------------------------

/** Where a dragged chip comes from: a group of the fold-under, the row, or a group heading. */
private const val ZONE_ROW = "\u0000row"
private const val ZONE_HEADING = "\u0000heading"

class FilterHeadState internal constructor(val screen: String) {
    /** The layout as stored, or as it stands while a drag rearranges it. */
    internal var layout by mutableStateOf(FilterLayout.read(SkUi.filterLayout, screen))
    val open get() = layout.open
    val wide get() = layout.wide

    fun toggle() { layout = layout.copy(open = !layout.open); save() }
    fun setWideTo(value: Boolean) { layout = layout.copy(wide = value); save() }

    // A drag in progress.
    internal var dragKey by mutableStateOf<String?>(null)
    internal var dragZone by mutableStateOf<String?>(null)
    internal var pointer by mutableStateOf(Offset.Zero)
    private var startPointer = Offset.Zero
    internal var ghost by mutableStateOf<FilterItem?>(null)
    internal var ghostHeading by mutableStateOf<FilterGroup?>(null)
    internal val bounds = mutableStateMapOf<String, Rect>()
    internal var rowBounds by mutableStateOf(Rect.Zero)
    internal var help by mutableStateOf<FilterItem?>(null)
    internal var helpHeading by mutableStateOf<FilterGroup?>(null)

    /** Chip keys of each group as shown now, and the groups — set by the composables. */
    internal val shownItems = mutableMapOf<String, List<String>>()
    internal var shownGroups: List<String> = emptyList()
    internal val fixedKeys = mutableMapOf<String, Set<String>>()
    private fun isFixed(zone: String, key: String) = key in (fixedKeys[zone] ?: emptySet())

    internal fun boundsKey(zone: String, key: String) = "$zone|$key"

    internal fun start(zone: String, key: String, localOffset: Offset, item: FilterItem?, heading: FilterGroup?) {
        val b = bounds[boundsKey(zone, key)] ?: return
        dragZone = zone; dragKey = key
        pointer = b.topLeft + localOffset; startPointer = pointer
        ghost = item; ghostHeading = heading
    }

    internal fun move(by: Offset) {
        val key = dragKey ?: return
        val zone = dragZone ?: return
        pointer += by
        when (zone) {
            ZONE_HEADING -> {
                // Group lines: by the pointer's height among the other headings' middles.
                val others = shownGroups.filter { it != key }
                val index = others.count { other -> (bounds[boundsKey(ZONE_HEADING, other)]?.center?.y ?: Float.MAX_VALUE) < pointer.y }
                val next = FilterLayout.moved(shownGroups, key, index)
                if (next != layout.groups) layout = layout.copy(groups = next)
            }
            ZONE_ROW -> {
                if (!rowBounds.inflate(24f).contains(pointer)) return
                val others = layout.pins.filter { it != key }
                val index = others.count { other -> (bounds[boundsKey(ZONE_ROW, other)]?.center?.x ?: Float.MAX_VALUE) < pointer.x }
                val next = FilterLayout.moved(layout.pins, key, index)
                if (next != layout.pins) layout = layout.copy(pins = next)
            }
            else -> {
                // Within its own group only: the others make room under the finger.
                if (rowBounds.contains(pointer)) return
                val order = shownItems[zone] ?: return
                val movable = order.filter { k -> k != key && bounds[boundsKey(zone, k)] != null && !isFixed(zone, k) }
                val index = movable.count { other ->
                    val c = bounds[boundsKey(zone, other)]!!
                    c.bottom < pointer.y || (c.top <= pointer.y && c.center.x < pointer.x)
                }
                val free = order.filter { !isFixed(zone, it) }
                val next = FilterLayout.moved(free, key, index)
                if (next != free) layout = layout.copy(items = layout.items + (zone to next))
            }
        }
    }

    internal fun end(density: Float) {
        val key = dragKey ?: return
        val zone = dragZone ?: return
        val moved = (pointer - startPointer).getDistance() > 12f * density
        if (!moved) {
            // Held and let go: it says what it does.
            if (zone == ZONE_HEADING) helpHeading = ghostHeading else help = ghost
        } else when (zone) {
            // carried back down: unpinned
            ZONE_ROW -> if (!rowBounds.inflate(24f * density).contains(pointer)) layout = layout.copy(pins = layout.pins - key)
            ZONE_HEADING -> Unit
            else -> if (rowBounds.inflate(12f * density).contains(pointer) && ghost?.fixed != true) {
                // Carried up into the row: pinned, where it was let go among the pins.
                val others = layout.pins.filter { it != key }
                val index = others.count { other -> (bounds[boundsKey(ZONE_ROW, other)]?.center?.x ?: Float.MAX_VALUE) < pointer.x }
                layout = layout.copy(pins = FilterLayout.moved(layout.pins, key, index))
            }
        }
        dragKey = null; dragZone = null; ghost = null; ghostHeading = null
        if (moved) save()
    }

    /** A tap on [item]. The chip sees the lifting finger before the drag does: one that was held and never moved says what it does. */
    internal fun tapped(item: FilterItem) {
        if (dragKey == null) item.onToggle() else { val held = ghost; cancel(); help = held }
    }

    internal fun cancel() {
        dragKey = null; dragZone = null; ghost = null; ghostHeading = null
        layout = FilterLayout.read(SkUi.filterLayout, screen)
    }

    private fun save() = SkUi.storeFilterLayout(FilterLayout.write(SkUi.filterLayout, screen, layout))

    /** Takes up what was changed elsewhere: Maintenance → “Reset the order of the filters”, or an import. */
    internal fun reload(encoded: String) { if (dragKey == null) layout = FilterLayout.read(encoded, screen) }
}

/** The head's state for [screen]: fold-under, order and pins, drag. [pins] is what stands in the row before anything was pinned by hand. */
@Composable
fun rememberFilterHead(screen: String, pins: List<String> = emptyList()): FilterHeadState {
    val head = remember(screen) { FilterHeadState(screen) }
    val stored = SkUi.filterLayout
    LaunchedEffect(stored) {
        head.reload(stored)
        // a screen never arranged yet starts with its own pins
        if (pins.isNotEmpty() && runCatching { JSONObject(stored).has(screen) }.getOrDefault(false).not()) head.layout = head.layout.copy(pins = pins)
    }
    return head
}

/** Hold, carry, let go — on a chip ([zone] = its group or the row) or a group heading. */
private fun Modifier.draggableFilter(head: FilterHeadState, zone: String, key: String, item: FilterItem?, heading: FilterGroup?, density: Float, onHold: () -> Unit): Modifier = this
    .onGloballyPositioned { head.bounds[head.boundsKey(zone, key)] = it.boundsInWindow() }
    .pointerInput(zone, key, item, heading) {
        detectDragGesturesAfterLongPress(
            onDragStart = { offset -> onHold(); head.start(zone, key, offset, item, heading) },
            onDrag = { change, amount -> change.consume(); head.move(amount) },
            onDragEnd = { head.end(density) },
            onDragCancel = { head.cancel() },
        )
    }
    .alpha(if (head.dragKey == key && head.dragZone == zone) 0.25f else 1f)

// ------------------------------------------------------------------------------------------------
// The parts
// ------------------------------------------------------------------------------------------------

/**
 * The share bar: one rounded segment per state, as wide as its share, at least wide enough to hit. A tap chooses that state,
 * a tap on the chosen one goes back to all; held, it shows the state's name and count. The chosen segment is thicker and
 * glows, the others dim.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilterShareBar(states: List<FilterState>, chosen: String?, onChoose: (String?) -> Unit, modifier: Modifier = Modifier) {
    val shown = states.filter { it.count > 0 }
    if (shown.isEmpty()) return
    val bar = SkUi.dp(SkSize.FILTER_BAR); val barChosen = SkUi.dp(SkSize.FILTER_BAR_CHOSEN); val dimTo = SkUi.size(SkSize.FILTER_DIM) / 100f
    val total = shown.sumOf { it.count }.toFloat()
    var held by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(held) { if (held != null) { delay(3000); held = null } }
    Box(modifier.fillMaxWidth()) {
        Layout(
            content = {
                shown.forEach { state ->
                    val isChosen = state.key == chosen
                    val colour = if (chosen != null && !isChosen) dim(state.color, dimTo) else state.color
                    Box(
                        Modifier.height(maxOf(28.dp, barChosen + 12.dp))
                            .combinedClickable(onClick = { onChoose(if (isChosen) null else state.key) }, onLongClick = { held = if (held == state.key) null else state.key })
                            .semantics { contentDescription = "${state.label} ${state.count}" },
                        contentAlignment = Alignment.Center,
                    ) {
                        val h = if (isChosen) barChosen else bar
                        Box(Modifier.fillMaxWidth().height(h).glow(state.color, isChosen, h / 2, glowStrength).clip(RoundedCornerShape(h / 2)).background(colour))
                    }
                }
            },
        ) { measurables, constraints ->
            val gap = 4.dp.roundToPx()
            val least = 18.dp.roundToPx()
            val free = (constraints.maxWidth - gap * (shown.size - 1)).coerceAtLeast(least * shown.size)
            val widths = shown.map { (free * it.count / total).toInt().coerceAtLeast(least) }.toMutableList()
            // what the smallest ones were given beyond their share is taken from the widest
            var over = widths.sum() - free
            while (over > 0) {
                val big = widths.indices.maxBy { widths[it] }
                val take = minOf(over, widths[big] - least)
                if (take <= 0) break
                widths[big] -= take; over -= take
            }
            val placeables = measurables.mapIndexed { i, mm -> mm.measure(constraints.copy(minWidth = widths[i], maxWidth = widths[i])) }
            layout(constraints.maxWidth, placeables.maxOf { it.height }) {
                var x = 0
                placeables.forEach { p -> p.place(x, 0); x += p.width + gap }
            }
        }
        val heldState = shown.firstOrNull { it.key == held }
        if (heldState != null) Row(
            Modifier.align(Alignment.TopEnd).offset(y = (-30).dp).background(SkUi.color(SkRole.GROUND), RoundedCornerShape(14.dp))
                .border(BorderStroke(thin, heldState.color), RoundedCornerShape(14.dp)).clickable { held = null }.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(heldState.icon, contentDescription = null, tint = heldState.color, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text("${heldState.label} ${heldState.count}", color = heldState.color, fontSize = SkUi.size(SkSize.NOTE_SIZE).sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** A filter chip, or a token in the row (with ✕). Outlined, never filled; on = thick, bold, glow. */
@Composable
fun FilterChip(label: String, color: Color, on: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, count: Int? = null, closable: Boolean = false) {
    val shape = RoundedCornerShape(50)
    val accent = SkUi.color(SkRole.FILTER_ON)
    val frame = when {
        on -> color
        color == accent -> SkUi.color(SkRole.FILTER_OFF)
        else -> dim(color, 0.75f)
    }
    Row(
        modifier.heightIn(min = chipHeight).glow(color, on, chipHeight / 2, glowStrength).clip(shape).border(BorderStroke(if (on) thick else thin, frame), shape)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            label, color = if (on) color else SkUi.color(SkRole.LIST_PRIMARY), fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
            fontSize = (SkUi.size(SkSize.LABEL_SIZE) - 2).sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp),
        )
        if (count != null) {
            Spacer(Modifier.width(8.dp))
            Box(Modifier.width(1.dp).height(14.dp).background(dim(color, 0.7f)))
            Spacer(Modifier.width(8.dp))
            Text(count.toString(), color = color, fontSize = SkUi.size(SkSize.NOTE_SIZE).sp)
        }
        if (closable) {
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.filter_switch_off), tint = color, modifier = Modifier.size(14.dp))
        }
    }
}

/** The pinned items of [groups], in the order they were pinned. */
fun pinnedItems(head: FilterHeadState, groups: List<FilterGroup>): List<FilterItem> {
    val all = groups.flatMap { it.items }.associateBy { it.key }
    return head.layout.pins.mapNotNull { all[it] }.filter { !it.fixed }
}

/**
 * The filter row: only what is on, as tokens — or, when nothing is, the pinned filters as thin chips (carried here from the
 * fold-under; carried back down, unpinned), or the words “No filter is on”; then how many of [total] are [found], with a
 * small ✕ that clears every filter while one is on; at the right the fold button, with the number of things that are on.
 */
@Composable
fun FilterRow(head: FilterHeadState, tokens: List<FilterItem>, groups: List<FilterGroup>, found: Int, total: Int, onClear: () -> Unit, modifier: Modifier = Modifier, none: Int = R.string.sk_search_no_filter) {
    val density = LocalDensity.current.density
    val haptic = LocalHapticFeedback.current
    val pinned = pinnedItems(head, groups)
    Row(modifier.fillMaxWidth().onGloballyPositioned { head.rowBounds = it.boundsInWindow() }, verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                tokens.isNotEmpty() -> tokens.forEach { key(it.key) { FilterChip(it.label, it.color, on = true, onClick = it.onToggle, icon = it.icon, closable = true) } }
                pinned.isNotEmpty() -> pinned.forEach { item ->
                    key(item.key) {
                        FilterChip(
                            item.label, item.color, on = false, onClick = { head.tapped(item) }, icon = item.icon, count = item.count,
                            modifier = Modifier.draggableFilter(head, ZONE_ROW, item.key, item, null, density) { haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                        )
                    }
                }
                else -> Text(stringResource(none), color = SkUi.color(SkRole.TEXT_NOTE), fontSize = SkUi.size(SkSize.NOTE_SIZE).sp)
            }
        }
        Spacer(Modifier.width(8.dp))
        val count = SkUi.color(SkRole.FILTER_COUNT)
        Text(found.toString(), color = count, fontSize = SkUi.size(SkSize.LABEL_SIZE).sp, fontWeight = FontWeight.Bold)
        Text(" / $total", color = dim(count, 0.6f), fontSize = SkUi.size(SkSize.NOTE_SIZE).sp)
        if (tokens.isNotEmpty()) Box(Modifier.padding(start = 2.dp).size(32.dp).clip(CircleShape).clickable(onClick = onClear), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.filter_clear), tint = count, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(10.dp))
        FoldButton(open = head.open, badge = tokens.size, onClick = { head.toggle() })
        Spacer(Modifier.width(4.dp))
    }
}

@Composable
private fun FoldButton(open: Boolean, badge: Int, onClick: () -> Unit) {
    val accent = SkUi.color(SkRole.FILTER_ON)
    val badgeColor = SkUi.color(SkRole.FILTER_BADGE)
    val size = SkUi.dp(SkSize.FILTER_BADGE)
    val says = stringResource(if (open) R.string.filter_fold else R.string.filter_unfold)
    Box {
        Box(
            Modifier.size(40.dp).glow(SkUi.color(SkRole.FILTER_GLOW), open, 20.dp, glowStrength).clip(CircleShape)
                .border(BorderStroke(if (open) thick else thin, if (open) accent else SkUi.color(SkRole.FILTER_OFF)), CircleShape)
                .clickable(onClick = onClick).semantics { contentDescription = says },
            contentAlignment = Alignment.Center,
        ) { Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null, tint = accent) }
        if (badge > 0) Box(Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-4).dp).size(size).background(badgeColor, CircleShape), contentAlignment = Alignment.Center) {
            // the number is written in whichever of the two primaries stands out on the badge
            val light = badgeColor.red * 0.299f + badgeColor.green * 0.587f + badgeColor.blue * 0.114f > 0.5f
            Text(badge.toString(), color = SkUi.color(if (light) SkRole.GROUND else SkRole.LIST_PRIMARY), fontSize = (size.value * 0.6f).sp, fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * What the fold button opens, in place under the row: one line per group (scrolling sideways, or wrapped when “All” is
 * chosen at the foot), one dim line of help and “Clear”. Chips and headings are dragged as [FilterHeadState] says.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilterFoldUnder(head: FilterHeadState, groups: List<FilterGroup>, onClear: () -> Unit, modifier: Modifier = Modifier) {
    val accent = SkUi.color(SkRole.FILTER_ON)
    val density = LocalDensity.current.density
    val haptic = LocalHapticFeedback.current
    val wide = head.wide
    val arranged = FilterLayout.arrange(groups, head.layout.groups, { it.key })
    head.shownGroups = arranged.map { it.key }
    Column(modifier.fillMaxWidth().border(BorderStroke(thin, SkUi.color(SkRole.FILTER_OFF)), RoundedCornerShape(14.dp)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        arranged.forEach { group ->
            key(group.key) {
                val items = FilterLayout.arrange(group.items, head.layout.items[group.key].orEmpty(), { it.key }, fixedFirst = { it.fixed })
                head.shownItems[group.key] = items.map { it.key }
                head.fixedKeys[group.key] = items.filter { it.fixed }.map { it.key }.toSet()
                Row(verticalAlignment = if (wide) Alignment.Top else Alignment.CenterVertically) {
                    Row(
                        Modifier.width(84.dp).padding(top = if (wide) 8.dp else 0.dp)
                            .draggableFilter(head, ZONE_HEADING, group.key, null, group, density) { haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(group.icon, contentDescription = null, tint = group.color, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(group.name, color = group.color, fontWeight = FontWeight.Bold, fontSize = SkUi.size(SkSize.NOTE_SIZE).sp, maxLines = 2)
                    }
                    val chip: @Composable (FilterItem) -> Unit = { item ->
                        key(item.key) {
                            FilterChip(
                                item.label, item.color, item.on, { head.tapped(item) }, icon = item.icon, count = item.count,
                                modifier = if (item.fixed) Modifier.onGloballyPositioned { c -> head.bounds[head.boundsKey(group.key, item.key)] = c.boundsInWindow() }
                                else Modifier.draggableFilter(head, group.key, item.key, item, null, density) { haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                            )
                        }
                    }
                    if (wide) FlowRow(Modifier.weight(1f).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { items.forEach { chip(it) } }
                    else Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items.forEach { chip(it) } }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilterChip(stringResource(if (wide) R.string.filter_less else R.string.filter_more), accent, on = false, onClick = { head.setWideTo(!wide) }, icon = if (wide) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore)
            Text(
                stringResource(R.string.filter_help), color = SkUi.color(SkRole.TEXT_NOTE).copy(alpha = 0.75f), fontSize = (SkUi.size(SkSize.NOTE_SIZE) - 1).sp,
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp), maxLines = 3,
            )
            FilterChip(stringResource(R.string.filter_clear), accent, on = false, onClick = onClear, icon = Icons.Rounded.Close)
        }
    }
}

/**
 * What floats under the finger while a chip or heading is carried, and the “what it does” dialog of one that was held and
 * let go. Placed last in the screen's outermost [Box], so that it is drawn above everything.
 */
@Composable
fun BoxScope.FilterDragLayer(head: FilterHeadState) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.matchParentSize().onGloballyPositioned { origin = it.boundsInWindow().topLeft })
    val item = head.ghost
    val heading = head.ghostHeading
    if (head.dragKey != null && (item != null || heading != null)) {
        val at = head.pointer - origin
        Box(Modifier.offset { IntOffset((at.x - 40.dp.toPx()).roundToInt(), (at.y - 24.dp.toPx()).roundToInt()) }) {
            if (item != null) FilterChip(item.label, item.color, on = true, onClick = {}, icon = item.icon, count = item.count)
            else if (heading != null) FilterChip(heading.name, heading.color, on = true, onClick = {}, icon = heading.icon)
        }
    }
    val help = head.help
    val helpHeading = head.helpHeading
    if (help != null || helpHeading != null) {
        val dismiss = { head.help = null; head.helpHeading = null }
        SkDialog(
            onDismiss = dismiss, title = help?.label ?: helpHeading!!.name, icon = help?.icon ?: helpHeading?.icon ?: Icons.Rounded.FilterList, iconTint = help?.color ?: helpHeading?.color,
            buttons = { SkPill(stringResource(R.string.sk_ok), main = true, onClick = dismiss) },
        ) {
            Text(if (help != null) (help.note?.let { "$it\n\n" } ?: "") + stringResource(R.string.filter_help_chip) else stringResource(R.string.filter_help_group))
        }
    }
}
