package com.idea.ink.ui

import com.idea.ink.input.Key
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CodeEditorTest {
    private fun text(runs: List<Run>) = runs.joinToString("") { it.text }

    @Test fun jsonIsColouredByWhatEachPartIs() {
        val runs = jsonRuns("""  "name": "deepwiki", "n": -1.5e3, "ok": true, "x": null, oops""")
        assertEquals("""  "name": "deepwiki", "n": -1.5e3, "ok": true, "x": null, oops""", text(runs), "the runs add up to the line")
        fun colourOf(piece: String) = runs.first { it.text == piece }.color
        assertEquals(Palette.Accent, colourOf("\"name\"")); assertEquals(Palette.Green, colourOf("\"deepwiki\"")); assertEquals(Palette.Orange, colourOf("-1.5e3"))
        assertEquals(Palette.Purple, colourOf("true")); assertEquals(Palette.Purple, colourOf("null")); assertEquals(Palette.Warn, colourOf("oops"))
        assertEquals(Palette.Dim, runs.first { it.text.startsWith(":") || it.text == ":" }.color)
    }

    @Test fun anEscapedQuoteAndAnOpenStringDoNotBreakTheRuns() {
        assertEquals("""  "a \" b": "c""", text(jsonRuns("""  "a \" b": "c""")))
        assertEquals(emptyList(), Highlighters.plain.runs("")); assertEquals("x", text(Highlighters.plain.runs("x")))
    }

    @Test fun chosenWordsAreColoured() {
        val h = Highlighters.words(Regex("command|args") to Palette.Accent)
        val runs = h.runs("\"command\": [\"args\"]")
        assertEquals("\"command\": [\"args\"]", text(runs))
        assertEquals(listOf("command", "args"), runs.filter { it.color == Palette.Accent }.map { it.text })
    }

    @Test fun theCaretLineAndColumnAreCountedFromZero() {
        assertEquals(0 to 0, caretLineCol("ab\ncd", 0)); assertEquals(0 to 2, caretLineCol("ab\ncd", 2)); assertEquals(1 to 0, caretLineCol("ab\ncd", 3)); assertEquals(1 to 2, caretLineCol("ab\ncd", 99))
    }

    @Test fun scrollingFollowsTheCaretAndStaysInRange() {
        assertEquals(0, followScroll(0, 3, 10, 50)); assertEquals(11, followScroll(0, 20, 10, 50)); assertEquals(5, followScroll(8, 5, 10, 50))
        assertEquals(40, followScroll(0, 49, 10, 50)); assertEquals(0, followScroll(5, 2, 10, 4), "a short text never scrolls")
    }

    @Test fun aLineIsCutToTheWindowWithTheCaretAndTheSelectionOnTheirOwnBackground() {
        val runs = jsonRuns("""{"a": 1}""")
        val whole = editorLine("""{"a": 1}""", runs, null, 2, 0, 80)
        assertEquals("""{"a": 1}""", text(whole))
        assertTrue(whole.any { it.background == Palette.Accent && it.text == "a" }, "the character under the caret is a block")
        val atEnd = editorLine("ab", Highlighters.plain.runs("ab"), null, 2, 0, 80)
        assertEquals("ab ", text(atEnd)); assertEquals(Palette.Accent, atEnd.last().background)
        val sel = editorLine("abcdef", Highlighters.plain.runs("abcdef"), 1..2, null, 0, 80)
        assertEquals(listOf("a", "bc", "def"), sel.map { it.text }); assertEquals(Palette.Selected, sel[1].background)
        assertEquals("cde", text(editorLine("abcdef", Highlighters.plain.runs("abcdef"), null, null, 2, 3)), "scrolled sideways")
    }

    @Test fun enterKeepsTheIndentationAndOpensABracketDeeper_tabIndents() {
        val f = TextFieldState("", multiline = true)
        for (ch in "{\"a\": [") f.onKey(Key.Text(ch))
        CodeEditorKeys.handle(f, Key.Enter)
        assertEquals("{\"a\": [\n  ", f.text, "after an opening bracket the next line is indented")
        for (ch in "1,") f.onKey(Key.Text(ch))
        CodeEditorKeys.handle(f, Key.Enter)
        assertEquals("{\"a\": [\n  1,\n  ", f.text, "and the next keeps that indentation")
        val g = TextFieldState("x", multiline = true); CodeEditorKeys.handle(g, Key.Tab)
        assertEquals("x  ", g.text)
        val h = TextFieldState("one\ntwo\nthree", multiline = true)
        CodeEditorKeys.handle(h, Key.PageUp, pageRows = 5)
        assertEquals(0, caretLineCol(h.text, h.caretOffset()).first, "page up goes to the first line")
        CodeEditorKeys.handle(h, Key.PageDown, pageRows = 5)
        assertEquals(2, caretLineCol(h.text, h.caretOffset()).first)
        assertEquals("Ln 3, Col 4 · 3 lines", codeEditorStatus(h))
    }
}
