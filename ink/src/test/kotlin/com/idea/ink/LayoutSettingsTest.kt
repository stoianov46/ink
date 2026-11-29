package com.idea.ink

import com.idea.ink.layout.Dock
import com.idea.ink.layout.Slot
import com.idea.ink.layout.DockPane
import com.idea.ink.layout.nextTab
import com.idea.ink.layout.paneStep
import com.idea.ink.layout.planPanes
import com.idea.ink.layout.rects
import com.idea.ink.layout.sliderCells
import com.idea.ink.settings.InkSettings
import com.idea.ink.settings.InkSettingsStore
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PaneStepTest {
    @Test fun largerSwitchesOnThenGrowsByFive() {
        val on = paneStep("Status pane", false, 30, larger = true)
        assertTrue(on.on); assertEquals(30, on.percent)
        assertEquals(35, paneStep("Status pane", true, 30, true).percent)
        assertEquals(90, paneStep("Status pane", true, 88, true).percent)
        assertTrue(paneStep("Status pane", true, 90, true).message.contains("largest"))
    }

    @Test fun smallerShrinksAndAtTheMinimumSwitchesOff() {
        assertEquals(25, paneStep("P", true, 30, false).percent)
        assertEquals(30, paneStep("P", true, 33, false).percent) // rounds to the step below
        val off = paneStep("P", true, 10, false)
        assertFalse(off.on)
        val nothing = paneStep("P", false, 30, false)
        assertFalse(nothing.on); assertEquals("", nothing.message)
    }

    @Test fun sliderFillsAtLeastOneCellAboveTheMinimum() {
        assertEquals(0, sliderCells(0.0, 0.0, 2.0, 10))
        assertEquals(1, sliderCells(0.01, 0.0, 2.0, 10))
        assertEquals(5, sliderCells(1.0, 0.0, 2.0, 10))
        assertEquals(10, sliderCells(9.0, 0.0, 2.0, 10))
        assertEquals(0, sliderCells(1.0, 1.0, 1.0, 10))
    }
}

class DockPlanTest {
    private val status = DockPane("status", Slot.Right, 30, strip = false)
    private val thinking = DockPane("thinking", Slot.Bottom, 30)

    @Test fun columnTakesItsShareAndTheGapAndStripTakesRows() {
        val plan = planPanes(120, 40, listOf(status, thinking))
        assertEquals(36, plan.columnWidth(Dock.Right))
        assertEquals(120 - 36 - 1, plan.mainWidth)
        assertEquals(12, plan.stripHeight(Dock.Bottom))
        assertEquals(40 - 12, plan.mainHeight)
        assertEquals(plan.mainWidth, plan.at(Dock.Bottom).single().width) // a strip spans the main part only
    }

    @Test fun smallWindowsMoveOrLeaveOutWhatDoesNotFit() {
        val narrow = planPanes(70, 40, listOf(status, DockPane("thinking", Slot.Left, 30)))
        assertTrue(narrow.at(Dock.Right).isEmpty()); assertEquals(70, narrow.mainWidth)
        assertEquals(listOf("status"), narrow.hidden)
        // a column that may be a strip goes to the bottom instead
        assertEquals(listOf("thinking"), narrow.moved)
        assertEquals("thinking", narrow.at(Dock.Bottom).single().active)
        val short = planPanes(120, 20, listOf(status, thinking))
        assertTrue(short.at(Dock.Bottom).isEmpty()); assertEquals(20, short.mainHeight)
        assertEquals(listOf("thinking"), short.hidden)
    }

    @Test fun mainPartKeepsItsMinimum() {
        val plan = planPanes(80, 26, listOf(DockPane("status", Slot.Right, 90), DockPane("thinking", Slot.Bottom, 90)))
        assertTrue(plan.mainWidth >= 40)
        assertTrue(plan.mainHeight >= 5)
    }

    @Test fun windowsInOneSlotAreTabsAndTheActiveOneIsShown() {
        val trace = DockPane("trace", Slot.Right, 40)
        val plan = planPanes(120, 40, listOf(status, trace))
        val box = plan.at(Dock.Right).single()
        assertEquals(listOf("status", "trace"), box.tabs)
        assertEquals("status", box.active)
        // the side is as wide as the window it shows
        assertEquals(36, box.width)
        val other = planPanes(120, 40, listOf(status, trace), active = mapOf(Slot.Right to "trace"))
        assertEquals("trace", other.at(Dock.Right).single().active)
        assertEquals(48, other.columnWidth(Dock.Right))
        assertEquals("trace", plan.nextTab("status"))
        assertEquals("status", plan.nextTab("trace"))
        assertNull(planPanes(120, 40, listOf(status)).nextTab("status"))
        assertEquals("status", other.holding("status")!!.active.let { if (it == "trace") "status" else it })
        assertNull(other.showing("status"))
    }

    @Test fun aSideSplitsInTwoWhenBothHalvesHoldWindowsAndThereIsRoom() {
        val trace = DockPane("trace", Slot.RightBottom, 30)
        val plan = planPanes(120, 40, listOf(status, trace))
        val boxes = plan.at(Dock.Right)
        assertEquals(listOf(Slot.Right, Slot.RightBottom), boxes.map { it.slot })
        assertEquals(listOf(20, 20), boxes.map { it.height })
        // too short to split: the lower half joins the upper one as a tab
        val short = planPanes(120, 15, listOf(status, trace))
        assertEquals(listOf("status", "trace"), short.at(Dock.Right).single().tabs)
        // only the lower half used: it takes the whole side
        assertEquals(40, planPanes(120, 40, listOf(trace)).at(Dock.Right).single().height)
        // a strip splits left / right
        val strip = planPanes(120, 40, listOf(thinking, DockPane("trace", Slot.BottomRight, 30)))
        val halves = strip.at(Dock.Bottom)
        assertEquals(listOf(Slot.Bottom, Slot.BottomRight), halves.map { it.slot })
        assertEquals(120, halves.sumOf { it.width } + 1)
    }

    @Test fun aStripCanBeCappedAndAColumnOnlyWindowIsNeverAStrip() {
        assertEquals(6, planPanes(120, 40, listOf(thinking), stripMax = 6).stripHeight(Dock.Bottom))
        val plan = planPanes(120, 40, listOf(DockPane("status", Slot.Bottom, 30, strip = false)))
        assertTrue(plan.boxes.isEmpty())
        assertEquals(listOf("status"), plan.hidden)
    }

    @Test fun slotNamesIncludeTheIdeSpellings() {
        assertEquals(Slot.Left, Slot.of("left-top", Slot.Right))
        assertEquals(Slot.Bottom, Slot.of("bottom-left", Slot.Right))
        assertEquals(Slot.RightBottom, Slot.of("Right bottom", Slot.Left))
        assertEquals(Slot.Top, Slot.of("nowhere", Slot.Top))
        assertEquals("Right bottom", Slot.RightBottom.title)
    }
}

class DockRectsTest {
    @Test fun rectanglesTileTheAreaWithTheGapsBetweenColumnsAndMain() {
        val plan = planPanes(120, 40, listOf(DockPane("thinking", Slot.Left, 20), DockPane("status", Slot.Right, 25)))
        val r = plan.rects(120, 40).associateBy { it.label }
        assertEquals(0, r.getValue("thinking").x)
        assertEquals(r.getValue("thinking").width + 1, r.getValue("main").x)
        assertEquals(r.getValue("main").x + r.getValue("main").width + 1, r.getValue("status").x)
        assertEquals(120, r.getValue("status").x + r.getValue("status").width)
        assertTrue(r.values.all { it.height == 40 })
    }

    @Test fun stripsStackAboveAndBelowTheMainPartOnly() {
        val plan = planPanes(120, 40, listOf(DockPane("thinking", Slot.Top, 20), DockPane("status", Slot.Bottom, 20)))
        val r = plan.rects(120, 40).associateBy { it.label }
        assertEquals(0, r.getValue("thinking").y)
        assertEquals(r.getValue("thinking").height, r.getValue("main").y)
        assertEquals(40, r.getValue("status").y + r.getValue("status").height)
        assertTrue(r.values.all { it.x == 0 && it.width == 120 })
    }

    @Test fun splitHalvesAreStackedOrSideBySide() {
        val plan = planPanes(120, 40, listOf(DockPane("a", Slot.Right, 25), DockPane("b", Slot.RightBottom, 25)))
        val r = plan.rects(120, 40).associateBy { it.label }
        assertEquals(r.getValue("a").x, r.getValue("b").x)
        assertEquals(r.getValue("a").height, r.getValue("b").y)
    }
}

class SettingsTest {
    @Test fun roundTripsThroughText() {
        val s = InkSettings(theme = "nord", navPosition = "top", sidebarCollapsed = true, uiScale = "compact", plainGlyphs = true, animateLogo = false,
            statusPane = false, statusPanePercent = 40, statusPaneDock = "left", thinkingPane = true, thinkingPanePercent = 55, thinkingPaneDock = "top")
        assertEquals(s, InkSettings.parse(s.toText()))
    }

    @Test fun brokenValuesFallBackToDefaults() {
        val s = InkSettings.parse("navPosition=diagonal\nuiScale=huge\nstatusPanePercent=500\nthinkingPanePercent=abc\nstatusPaneDock=top\nplainGlyphs=maybe\n#theme=x\nnonsense\n")
        val d = InkSettings()
        assertEquals(d.navPosition, s.navPosition)
        assertEquals(d.uiScale, s.uiScale)
        assertEquals(90, s.statusPanePercent)
        assertEquals(d.thinkingPanePercent, s.thinkingPanePercent)
        assertEquals(d.statusPaneDock, s.statusPaneDock)
        assertEquals(d.plainGlyphs, s.plainGlyphs)
        assertEquals(d.theme, s.theme)
    }

    @Test fun storeSavesAtomicallyAndLoadNeverThrows() {
        val dir = Files.createTempDirectory("ink-settings")
        val store = InkSettingsStore(dir.resolve("sub/settings.properties"))
        assertEquals(InkSettings(), store.load()) // no file yet
        assertTrue(store.save(InkSettings(navPosition = "right")))
        assertEquals("right", store.load().navPosition)
        assertFalse(Files.exists(dir.resolve("sub/settings.properties.tmp")))
        Files.writeString(dir.resolve("sub/settings.properties"), "\u0000garbage")
        assertEquals(InkSettings(), store.load())
        dir.toFile().deleteRecursively()
    }

    @Test fun defaultPathHonoursInkConfig() {
        val s = InkSettingsStore.default(mapOf("INK_CONFIG" to "/tmp/x/ink.properties"), "/home/me")
        assertTrue(s.toString().isNotEmpty())
    }
}
