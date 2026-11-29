package com.idea.ink.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.idea.ink.layout.DOCK_GAP
import com.idea.ink.layout.Dock
import com.idea.ink.layout.SlotBox
import com.idea.ink.layout.PanePlan
import com.jakewharton.mosaic.layout.size
import com.jakewharton.mosaic.modifier.Modifier
import com.jakewharton.mosaic.ui.Box
import com.jakewharton.mosaic.ui.Column
import com.jakewharton.mosaic.ui.Row

/**
 * Panes docked around a main part, the way an IDE docks its tool windows: columns on the left and right at full [height] (a column split in two stacks its halves),
 * strips above and below the main part (a split strip puts its halves side by side). The [plan] (from `planPanes`) says what fits; [window] draws the shown
 * window of a box given its id and the room it has (borders included, so a window is usually a `Panel(title, Modifier.height(h))`); a box with several windows gets
 * a row of tabs first ([SlotFrame]: each tab named by [title], [hint] at its end, for example the key that switches). [main] draws the main part. Everything is given exact sizes (Mosaic cannot clip), and
 * [LocalContentWidth] is set to each part's own width, so text wraps to it; [LocalContentHeight] stays the window's (the density describes the window), so a pane uses the height it is given.
 */
@Composable
fun DockedPanes(
    plan: PanePlan,
    height: Int,
    title: (String) -> String = { it.replaceFirstChar { c -> c.uppercase() } },
    hint: String = "",
    window: @Composable (id: String, width: Int, height: Int) -> Unit,
    main: @Composable (width: Int, height: Int) -> Unit,
) {
    Row {
        DockColumn(plan, Dock.Left, title, hint, window)
        if (plan.at(Dock.Left).isNotEmpty()) HGap(DOCK_GAP)
        Column(Modifier.size(plan.mainWidth, height)) {
            DockStrip(plan, Dock.Top, title, hint, window)
            Box(Modifier.size(plan.mainWidth, plan.mainHeight)) { Sized(plan.mainWidth, plan.mainHeight) { main(plan.mainWidth, plan.mainHeight) } }
            DockStrip(plan, Dock.Bottom, title, hint, window)
        }
        if (plan.at(Dock.Right).isNotEmpty()) HGap(DOCK_GAP)
        DockColumn(plan, Dock.Right, title, hint, window)
    }
}

/** The boxes of a side column, stacked. */
@Composable
fun DockColumn(plan: PanePlan, dock: Dock, title: (String) -> String = { it.replaceFirstChar { c -> c.uppercase() } }, hint: String = "", window: @Composable (id: String, width: Int, height: Int) -> Unit) {
    val boxes = plan.at(dock)
    if (boxes.isEmpty()) return
    Column { boxes.forEach { SlotFrame(it, title, hint, window) } }
}

/** The boxes of a strip, side by side. */
@Composable
fun DockStrip(plan: PanePlan, dock: Dock, title: (String) -> String = { it.replaceFirstChar { c -> c.uppercase() } }, hint: String = "", window: @Composable (id: String, width: Int, height: Int) -> Unit) {
    val boxes = plan.at(dock)
    if (boxes.isEmpty()) return
    Row {
        boxes.forEachIndexed { i, b ->
            if (i > 0) HGap(DOCK_GAP)
            SlotFrame(b, title, hint, window)
        }
    }
}

/**
 * One box: a row of tabs when it holds more than one window ([TabStrip]: the shown one lit, [hint] at the end, for example the key that switches), then the shown
 * window in the rest of the box. A box with one window is only that window.
 */
@Composable
fun SlotFrame(box: SlotBox, title: (String) -> String = { it.replaceFirstChar { c -> c.uppercase() } }, hint: String = "", window: @Composable (id: String, width: Int, height: Int) -> Unit) {
    Box(Modifier.size(box.width, box.height)) {
        Sized(box.width, box.height) {
            if (box.tabs.size < 2) window(box.active, box.width, box.height)
            else Column {
                TabStrip(box.tabs.map(title), box.tabs.indexOf(box.active), box.width, hint)
                window(box.active, box.width, box.height - 1)
            }
        }
    }
}

/** A one-row strip of tab titles exactly [width] wide: the current one lit ([TabLabel]), the others quiet, [hint] at the end when it fits; titles are shortened to fit. */
@Composable
fun TabStrip(titles: List<String>, current: Int, width: Int, hint: String = "") {
    val gaps = titles.size - 1
    val each = ((width - gaps) / titles.size.coerceAtLeast(1)).coerceAtLeast(3)
    // a title gets its space plus two cells of padding (TabLabel adds them); long ones are cut to share the row
    val shown = titles.map { t -> if (t.length + 2 <= each) t else t.take((each - 3).coerceAtLeast(1)) + "…" }
    val used = shown.sumOf { it.length + 2 } + gaps
    Row {
        shown.forEachIndexed { i, t ->
            if (i > 0) Label(" ")
            TabLabel(t, i == current)
        }
        val left = width - used
        if (hint.isNotEmpty() && left >= hint.length + 2) Label(" ".repeat(left - hint.length) + hint, color = Palette.Hint)
        else if (left > 0) Label(" ".repeat(left))
    }
}

@Composable
private fun Sized(width: Int, height: Int, content: @Composable () -> Unit) {
    // only the width: the height stays the screen's, because the density (a frameless panel below 13 rows) describes the whole window, not a pane; a pane gets its height as an argument
    CompositionLocalProvider(LocalContentWidth provides width) { content() }
}
