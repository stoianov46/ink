package com.idea.ink.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.idea.ink.input.Key
import com.jakewharton.mosaic.ui.Color
import com.jakewharton.mosaic.ui.Column
import com.jakewharton.mosaic.ui.Row
import com.jakewharton.mosaic.ui.TextStyle

/*
 * A code editor for the terminal: several lines of text with line numbers, syntax highlighting, a caret and a selection, scrolling that follows the caret (down and sideways), markers for
 * lines with a problem, and the keys of an editor (Enter keeps the indentation, Tab indents, Page Up / Page Down). The text itself is a multi-line [TextFieldState], so every editing key of
 * the other fields works here too. Colours come from the [Palette], so a theme restyles it.
 */

/** Colours a line of text: the runs it returns must add up to exactly the line (nothing added, nothing left out). */
fun interface Highlighter {
    fun runs(line: String): List<Run>
}

/** The highlighters that come with Ink. */
object Highlighters {
    /** No highlighting: the line in the text colour. */
    val plain = Highlighter { line -> if (line.isEmpty()) emptyList() else listOf(Run(line, Palette.Text)) }

    /** JSON: object keys, string values, numbers, `true` / `false` / `null`, punctuation; a word that is none of those (a typo, a comment) in the warning colour. A line is read alone, so a string cannot run over lines (JSON does not allow it). */
    val json = Highlighter { line -> jsonRuns(line) }

    /** Plain text with some words coloured: every match of each regex in its colour (the first regex that matches a stretch wins). */
    fun words(vararg rules: Pair<Regex, Color>): Highlighter = Highlighter { line ->
        val colour = arrayOfNulls<Color>(line.length)
        for ((regex, color) in rules) regex.findAll(line).forEach { m -> for (i in m.range) if (colour[i] == null) colour[i] = color }
        mergeRuns(line.indices.map { i -> Run(line[i].toString(), colour[i] ?: Palette.Text) })
    }
}

/** Adjacent runs of one style joined into one. */
internal fun mergeRuns(runs: List<Run>): List<Run> {
    val out = ArrayList<Run>()
    for (r in runs) {
        val last = out.lastOrNull()
        if (last != null && last.color == r.color && last.background == r.background && last.style == r.style) out[out.lastIndex] = Run(last.text + r.text, r.color, r.background, r.style) else out += r
    }
    return out
}

internal fun jsonRuns(line: String): List<Run> {
    val out = ArrayList<Run>()
    var i = 0
    while (i < line.length) {
        val c = line[i]
        when {
            c == '"' -> {
                var j = i + 1
                while (j < line.length && line[j] != '"') j += if (line[j] == '\\') 2 else 1
                val end = minOf(j + 1, line.length)
                val isKey = line.substring(end).trimStart().startsWith(":")
                out += Run(line.substring(i, end), if (isKey) Palette.Accent else Palette.Green); i = end
            }
            c.isDigit() || (c == '-' && i + 1 < line.length && line[i + 1].isDigit()) -> {
                var j = i + 1
                while (j < line.length && (line[j].isDigit() || line[j] in ".eE+-")) j++
                out += Run(line.substring(i, j), Palette.Orange); i = j
            }
            c.isLetter() -> {
                var j = i + 1
                while (j < line.length && line[j].isLetterOrDigit()) j++
                val word = line.substring(i, j)
                out += Run(word, if (word == "true" || word == "false" || word == "null") Palette.Purple else Palette.Warn); i = j
            }
            c in "{}[],:" -> { out += Run(c.toString(), Palette.Dim); i++ }
            else -> { out += Run(c.toString(), Palette.Text); i++ }
        }
    }
    return mergeRuns(out)
}

/** Where the editor is scrolled: the first line shown and the first column shown. It follows the caret by itself. */
class CodeEditorState {
    var top by mutableIntStateOf(0)
    var left by mutableIntStateOf(0)
}

/** Where the caret is in the text (0 to its length): [TextFieldState.caretAt] says -1 for "at the end". */
fun TextFieldState.caretOffset(): Int = caretAt.let { if (it < 0) text.length else it.coerceIn(0, text.length) }

/** The line and the column (both from 0) of [offset] in [text]. */
fun caretLineCol(text: String, offset: Int): Pair<Int, Int> {
    val at = offset.coerceIn(0, text.length)
    var line = 0; var start = 0
    for (i in 0 until at) if (text[i] == '\n') { line++; start = i + 1 }
    return line to (at - start)
}

/** The first of [visible] rows or columns to show so that [at] is in view, starting from [first]; never beyond what [total] allows. */
fun followScroll(first: Int, at: Int, visible: Int, total: Int): Int {
    var f = first
    if (at < f) f = at
    if (at >= f + visible) f = at - visible + 1
    return f.coerceIn(0, (total - visible).coerceAtLeast(0))
}

/** `Ln 12, Col 5 · 40 lines`: where the caret is, for a status line under the editor. */
fun codeEditorStatus(field: TextFieldState): String {
    val (l, c) = caretLineCol(field.text, field.caretOffset())
    return "Ln ${l + 1}, Col ${c + 1} · ${field.text.count { it == '\n' } + 1} lines"
}

/**
 * One line as it is drawn: the highlighter's [runs] cut to the window of [width] columns that starts at column [left], the part inside [selected] on the selection background, and the
 * character at [caretCol] on the caret's (a block; at the end of a line a space is drawn there). Pure, so it is tested.
 */
fun editorLine(line: String, runs: List<Run>, selected: IntRange?, caretCol: Int?, left: Int, width: Int): List<Run> {
    // one style per character, then the window, then neighbours of one style joined
    val chars = ArrayList<Run>(line.length + 1)
    for (r in runs) for (ch in r.text) chars += Run(ch.toString(), r.color, r.background, r.style)
    if (chars.size < line.length) for (i in chars.size until line.length) chars += Run(line[i].toString(), Palette.Text)
    if (caretCol != null && caretCol >= chars.size) chars += Run(" ", Palette.Text)
    val shown = ArrayList<Run>()
    for (i in left until minOf(chars.size, left + width)) {
        val base = chars[i]
        shown += when {
            i == caretCol -> Run(base.text, Palette.Ink, Palette.Accent, base.style)
            selected != null && i in selected -> Run(base.text, Palette.OnSelected, Palette.Selected, base.style)
            else -> base
        }
    }
    return mergeRuns(shown)
}

/**
 * The editor: [field] is the text (make it with `TextFieldState(multiline = true)`), [rows] the lines shown, [highlighter] the colours, [markers] the lines (from 0) with a problem and what is
 * wrong, which the gutter marks. Draw it where it has the whole width; feed it keys with [CodeEditorKeys.handle]. [focused] false draws no caret.
 */
@Composable
fun CodeEditor(
    field: TextFieldState, rows: Int, state: CodeEditorState = remember { CodeEditorState() }, highlighter: Highlighter = Highlighters.plain,
    focused: Boolean = true, lineNumbers: Boolean = true, markers: Map<Int, String> = emptyMap(),
) {
    val text = field.text
    val lines = text.split('\n')
    val (caretLine, caretCol) = caretLineCol(text, field.caretOffset())
    val numberWidth = lines.size.toString().length
    val gutter = if (lineNumbers) numberWidth + 3 else 0
    val width = (LocalContentWidth.current - gutter - 1).coerceAtLeast(10)
    val shownRows = rows.coerceAtLeast(1)
    val top = followScroll(state.top, caretLine, shownRows, lines.size)
    val left = followScroll(state.left, caretCol, width, (lines.maxOfOrNull { it.length } ?: 0) + 1)
    SideEffect { state.top = top; state.left = left }
    val selected = field.selection?.bounds(text.length)
    // the first offset of each line, to turn the selection into a range of columns per line
    val starts = IntArray(lines.size).also { var at = 0; for (i in lines.indices) { it[i] = at; at += lines[i].length + 1 } }
    Column {
        for (index in top until minOf(top + shownRows, lines.size)) {
            val line = lines[index]
            val start = starts[index]
            val selectedHere = selected?.let { r -> (maxOf(r.first, start) - start) until (minOf(r.last + 1, start + line.length) - start) }?.takeIf { !it.isEmpty() }
            val problem = markers[index]
            Row {
                if (lineNumbers) {
                    val here = index == caretLine && focused
                    Label((index + 1).toString().padStart(numberWidth) + " ", color = if (here) Palette.Text else Palette.Dim)
                    Label(if (problem != null) "✕ " else "│ ", color = if (problem != null) Palette.Red else Palette.Dim)
                }
                editorLine(line, highlighter.runs(line), selectedHere, if (focused && index == caretLine) caretCol else null, left, width).forEach { r ->
                    Label(r.text, color = r.color, background = r.background, textStyle = r.style)
                }
            }
        }
    }
}

/** The keys of an editor, on top of the editing keys of [TextFieldState]. */
object CodeEditorKeys {
    /** How many spaces Tab inserts, and how much a line is indented after an opening bracket. */
    const val INDENT = 2

    /**
     * Handles [key] for [field]: Enter starts a new line with the indentation of the line it leaves (more after `{` or `[`), Tab indents, Page Up / Page Down move by [pageRows] lines;
     * everything else is a plain editing key. True when the key was used.
     */
    fun handle(field: TextFieldState, key: Key, pageRows: Int = 10): Boolean = when (key) {
        Key.Enter -> {
            val text = field.text
            val caret = field.caretOffset()
            val lineStart = text.lastIndexOf('\n', (caret - 1).coerceAtLeast(0)).let { if (caret == 0 || it < 0) 0 else it + 1 }
            val before = text.substring(lineStart, caret)
            val indent = before.takeWhile { it == ' ' }.length + (if (before.trimEnd().lastOrNull() in setOf('{', '[')) INDENT else 0)
            field.onKey(Key.PastedNewline)
            repeat(indent) { field.onKey(Key.Text(' ')) }
            true
        }
        Key.Tab -> { repeat(INDENT) { field.onKey(Key.Text(' ')) }; true }
        Key.PageUp -> { repeat(pageRows) { field.onKey(Key.Up) }; true }
        Key.PageDown -> { repeat(pageRows) { field.onKey(Key.Down) }; true }
        else -> field.onKey(key)
    }
}
