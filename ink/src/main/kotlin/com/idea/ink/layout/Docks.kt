package com.idea.ink.layout

import kotlin.math.roundToInt

/** Where a pane sits around the main part of a screen, like panels docked around an editor. */
enum class Dock(val id: String) {
    Left("left"), Right("right"), Top("top"), Bottom("bottom");

    /** A column (full height, takes columns) rather than a strip (takes rows from the main part). */
    val isColumn: Boolean get() = this == Left || this == Right

    companion object {
        fun of(id: String?, default: Dock): Dock = entries.firstOrNull { it.id == id } ?: default
    }
}

const val PANE_MIN = 10
const val PANE_MAX = 90
const val PANE_STEP = 5

/** What `{ }` / `[ ]` do to a pane: whether it is on, its size in percent, and what to tell the user (empty = nothing). */
class PaneStep(val on: Boolean, val percent: Int, val message: String)

/**
 * One press of a pane's size keys: [larger] switches the pane on when it is off, then grows it by 5 % up to 90 %; smaller shrinks it by 5 % and,
 * at 10 %, switches it off. Smaller does nothing while the pane is off. Pure, so it can be tested.
 */
fun paneStep(name: String, on: Boolean, percent: Int, larger: Boolean): PaneStep {
    val now = percent.coerceIn(PANE_MIN, PANE_MAX)
    if (!on) {
        if (!larger) return PaneStep(false, now, "")
        return PaneStep(true, now, "$name on at $now %.")
    }
    if (larger && now >= PANE_MAX) return PaneStep(true, now, "The $name is already at its largest: $now %.")
    if (!larger && now <= PANE_MIN) return PaneStep(false, PANE_MIN, "$name off.")
    val next = (if (larger) (now / PANE_STEP + 1) * PANE_STEP else ((now + PANE_STEP - 1) / PANE_STEP - 1) * PANE_STEP).coerceIn(PANE_MIN, PANE_MAX)
    return PaneStep(true, next, "$name: $next %.")
}

/** How many of [cells] a slider fills for [value] inside [min]..[max]: none at the minimum, at least one for anything above it, all at the maximum. */
fun sliderCells(value: Double, min: Double, max: Double, cells: Int): Int {
    if (cells <= 0 || max <= min) return 0
    val share = ((value - min) / (max - min)).coerceIn(0.0, 1.0)
    val n = (share * cells).roundToInt().coerceIn(0, cells)
    return if (n == 0 && value > min + 1e-9) 1 else n
}

/** Columns between a docked column and the main part. */
const val DOCK_GAP = 1

/** The main part keeps at least this many columns / rows; a column needs a window [COLUMN_MIN_WIDTH] wide, a strip one [STRIP_MIN_HEIGHT] tall. */
const val MAIN_MIN_WIDTH = 40
const val MAIN_MIN_ROWS = 5
const val COLUMN_MIN_WIDTH = 80
const val STRIP_MIN_HEIGHT = 26

/** The fewest rows a strip has: a frame and two rows. */
const val STRIP_MIN_ROWS = 4

/** A column is split in two (top / bottom) only when each half gets at least this many rows; a strip in two (left / right) when each half gets [SPLIT_MIN_COLUMNS]. */
const val SPLIT_MIN_ROWS = 8
const val SPLIT_MIN_COLUMNS = 30

/**
 * One of the eight places a pane can sit, as in an IDE: a side ([dock]) and its first or [second] half. The second half of a column is its lower part
 * (`left-bottom`, `right-bottom`), of a strip its right part (`bottom-right`, `top-right`). A side shows its two halves split only when both hold a window and there
 * is room (see [planPanes]); otherwise everything on the side shares one box, as tabs.
 */
enum class Slot(val id: String, val dock: Dock, val second: Boolean) {
    Left("left", Dock.Left, false), LeftBottom("left-bottom", Dock.Left, true),
    Right("right", Dock.Right, false), RightBottom("right-bottom", Dock.Right, true),
    Bottom("bottom", Dock.Bottom, false), BottomRight("bottom-right", Dock.Bottom, true),
    Top("top", Dock.Top, false), TopRight("top-right", Dock.Top, true);

    /** `Left`, `Right bottom`: for a setting's value. */
    val title: String get() = id.split('-').joinToString(" ").replaceFirstChar { it.uppercase() }

    companion object {
        /** The slot named [id]; the IDE's other spellings are understood too (`left-top` = `left`, `bottom-left` = `bottom`). Unknown = [default]. */
        fun of(id: String?, default: Slot): Slot {
            val key = id?.trim()?.lowercase()?.replace(' ', '-') ?: return default
            return entries.firstOrNull { it.id == key } ?: when (key) {
                "left-top" -> Left
                "right-top" -> Right
                "bottom-left" -> Bottom
                "top-left" -> Top
                else -> default
            }
        }

        /** The slots of the side columns only (a window that cannot be a strip). */
        val COLUMNS: List<Slot> = entries.filter { it.dock.isColumn }
    }
}

/**
 * A pane that is switched on: its [id], where it wants to sit ([slot]), how large it wants its side to be in percent ([percent]: of the width for a column,
 * of the main part's height for a strip) and whether it may be a strip at all ([strip]: a tall list such as a status column may not). Several panes in one slot are tabs.
 */
class DockPane(val id: String, val slot: Slot, val percent: Int, val strip: Boolean = true)

/** One box of a [PanePlan]: the [slot] it fills, the panes in it ([tabs], in the order they were given), the one shown ([active]) and its size, borders included. */
class SlotBox(val slot: Slot, val tabs: List<String>, val active: String, val width: Int, val height: Int)

/**
 * Where everything goes: the main part's size and the boxes around it. A column side has one box, or two stacked (top half first); a strip side one, or two side by
 * side (left half first). [moved] lists the panes that could not go where they asked (a column in a narrow window goes to the bottom strip when it may) and
 * [hidden] those that found no room at all, so the app can say why.
 */
class PanePlan(val mainWidth: Int, val mainHeight: Int, val boxes: List<SlotBox>, val moved: List<String> = emptyList(), val hidden: List<String> = emptyList()) {
    fun at(dock: Dock): List<SlotBox> = boxes.filter { it.slot.dock == dock }

    /** The width of the [dock] column (0 = none). */
    fun columnWidth(dock: Dock): Int = at(dock).firstOrNull()?.width ?: 0

    /** The height of the [dock] strip (0 = none). */
    fun stripHeight(dock: Dock): Int = at(dock).firstOrNull()?.height ?: 0

    /** The box that shows window [id] (as its active tab), or null when it is a hidden tab or not shown. */
    fun showing(id: String): SlotBox? = boxes.firstOrNull { it.active == id }

    /** The box that holds window [id], shown or as a tab behind another. */
    fun holding(id: String): SlotBox? = boxes.firstOrNull { id in it.tabs }
}

/**
 * Lays [panes] out around a main part in a [width] × [height] area, the way an IDE docks its panes:
 *
 * - Columns (left, right) take the full [height]; their width is the largest [DockPane.percent] of the panes they show, and the main part keeps [MAIN_MIN_WIDTH].
 *   Without room for columns ([columnsFit], a window [COLUMN_MIN_WIDTH] wide by default) a pane that may be a strip goes to the bottom strip ([PanePlan.moved]),
 *   the others are left out ([PanePlan.hidden]). A share below [columnMin] is raised to it (a small percent never hides a side); only a window without that room leaves it out.
 * - Strips (top, bottom) sit above and below the main part, between the columns; their height is the largest percent of the main part's height, at most [stripMax]
 *   rows, and the main part keeps [mainMinRows] ([MAIN_MIN_ROWS] by default). Without room for strips ([stripsFit]) they are left out.
 * - A side whose two halves both hold panes is split when each half gets [SPLIT_MIN_ROWS] rows (a column) or [SPLIT_MIN_COLUMNS] columns (a strip); otherwise all
 *   its panes share one box as tabs. A side with only its second half used shows it whole.
 * - Several panes in one box are tabs; [active] names the one shown per slot (the first given when it names none, or one not in the box).
 */
fun planPanes(
    width: Int,
    height: Int,
    panes: List<DockPane>,
    active: Map<Slot, String> = emptyMap(),
    columnsFit: Boolean = width >= COLUMN_MIN_WIDTH,
    stripsFit: Boolean = height >= STRIP_MIN_HEIGHT,
    stripMax: Int = Int.MAX_VALUE,
    columnMin: Int = 12,
    mainMinRows: Int = MAIN_MIN_ROWS,
): PanePlan {
    val moved = ArrayList<String>()
    val hidden = ArrayList<String>()
    // where each window really goes: a column that does not fit becomes the bottom strip when it may
    val placed = panes.mapNotNull { w ->
        when {
            w.slot.dock.isColumn && !columnsFit -> if (w.strip && stripsFit) { moved += w.id; w to Slot.Bottom } else { hidden += w.id; null }
            !w.slot.dock.isColumn && !w.strip -> { hidden += w.id; null }
            !w.slot.dock.isColumn && !stripsFit -> { hidden += w.id; null }
            else -> w to w.slot
        }
    }

    /** The boxes of one side: one or two groups of panes, before sizes are known. */
    // (its list is `members`: inside a local class a parameter of the function with the same name would win over the member)
    class Group(val slot: Slot, val members: List<DockPane>) {
        val shown: DockPane get() = members.firstOrNull { it.id == active[slot] } ?: members.first()
        val ids: List<String> get() = members.map { it.id }
    }

    fun groups(dock: Dock, canSplit: Boolean): List<Group> {
        val here = placed.filter { it.second.dock == dock }
        if (here.isEmpty()) return emptyList()
        val first = here.filter { !it.second.second }.map { it.first }
        val second = here.filter { it.second.second }.map { it.first }
        val firstSlot = Slot.entries.first { it.dock == dock && !it.second }
        val secondSlot = Slot.entries.first { it.dock == dock && it.second }
        return when {
            first.isNotEmpty() && second.isNotEmpty() && canSplit -> listOf(Group(firstSlot, first), Group(secondSlot, second))
            first.isEmpty() -> listOf(Group(secondSlot, second))
            // no room to split: the second half's panes join the first half as tabs
            else -> listOf(Group(firstSlot, first + second))
        }
    }

    val boxes = ArrayList<SlotBox>()
    var mainWidth = width
    for (dock in listOf(Dock.Left, Dock.Right)) {
        val gs = groups(dock, height >= SPLIT_MIN_ROWS * 2)
        if (gs.isEmpty()) continue
        val share = (width * gs.maxOf { it.shown.percent.coerceIn(PANE_MIN, PANE_MAX) } / 100.0).roundToInt()
        // a small share is raised to the narrowest usable column (a percent never makes a side vanish); only a window without that much room leaves it out
        val size = share.coerceAtLeast(columnMin).coerceAtMost(mainWidth - DOCK_GAP - MAIN_MIN_WIDTH)
        if (size < columnMin) { gs.forEach { g -> g.members.forEach { hidden += it.id } }; continue }
        if (gs.size == 2) {
            val top = (height + 1) / 2
            boxes += SlotBox(gs[0].slot, gs[0].ids, gs[0].shown.id, size, top)
            boxes += SlotBox(gs[1].slot, gs[1].ids, gs[1].shown.id, size, height - top)
        } else boxes += SlotBox(gs[0].slot, gs[0].ids, gs[0].shown.id, size, height)
        mainWidth -= size + DOCK_GAP
    }
    var mainHeight = height
    for (dock in listOf(Dock.Top, Dock.Bottom)) {
        val gs = groups(dock, mainWidth >= SPLIT_MIN_COLUMNS * 2 + DOCK_GAP)
        if (gs.isEmpty()) continue
        val share = (height * gs.maxOf { it.shown.percent.coerceIn(PANE_MIN, PANE_MAX) } / 100.0).roundToInt()
        // likewise a strip gets at least a frame and two rows when there is room for them
        val size = share.coerceAtLeast(STRIP_MIN_ROWS).coerceAtMost(stripMax).coerceAtMost(mainHeight - mainMinRows)
        if (size < STRIP_MIN_ROWS) { gs.forEach { g -> g.members.forEach { hidden += it.id } }; continue }
        if (gs.size == 2) {
            val left = (mainWidth - DOCK_GAP + 1) / 2
            boxes += SlotBox(gs[0].slot, gs[0].ids, gs[0].shown.id, left, size)
            boxes += SlotBox(gs[1].slot, gs[1].ids, gs[1].shown.id, mainWidth - DOCK_GAP - left, size)
        } else boxes += SlotBox(gs[0].slot, gs[0].ids, gs[0].shown.id, mainWidth, size)
        mainHeight -= size
    }
    return PanePlan(mainWidth, mainHeight, boxes, moved, hidden)
}

/** The next tab of the box holding [current] (wrapping round), or null when it is alone in its box. For a "next tab" key. */
fun PanePlan.nextTab(current: String): String? {
    val box = holding(current) ?: return null
    if (box.tabs.size < 2) return null
    return box.tabs[(box.tabs.indexOf(current) + 1) % box.tabs.size]
}

/** A rectangle of a [PanePlan] laid out in cells: [label] is `main` or the shown window's id. */
class PaneRect(val label: String, val x: Int, val y: Int, val width: Int, val height: Int)

/**
 * The plan as rectangles in a [width] × [height] area: the left column (its halves stacked), then the main part between its strips (each strip's halves side by side),
 * then the right column, exactly as `DockedPanes` places them. For diagrams and for tests of the layout.
 */
fun PanePlan.rects(width: Int, height: Int): List<PaneRect> {
    val out = ArrayList<PaneRect>()
    var x = 0
    fun column(dock: Dock) {
        val boxes = at(dock)
        if (boxes.isEmpty()) return
        var y = 0
        boxes.forEach { out += PaneRect(it.active, x, y, it.width, it.height); y += it.height }
        x += boxes.first().width
    }
    column(Dock.Left)
    if (at(Dock.Left).isNotEmpty()) x += DOCK_GAP
    val mainX = x
    var y = 0
    fun strip(dock: Dock) {
        val boxes = at(dock)
        if (boxes.isEmpty()) return
        var sx = mainX
        boxes.forEach { out += PaneRect(it.active, sx, y, it.width, it.height); sx += it.width + DOCK_GAP }
        y += boxes.first().height
    }
    strip(Dock.Top)
    out += PaneRect("main", mainX, y, mainWidth, mainHeight)
    y += mainHeight
    strip(Dock.Bottom)
    x = mainX + mainWidth
    if (at(Dock.Right).isNotEmpty()) x += DOCK_GAP
    column(Dock.Right)
    return out
}
