package com.idea.ink.input

import java.util.concurrent.TimeUnit

/** Reads the system clipboard through the platform's own tool (no native dependencies). */
object Clipboard {
    /** @return true when the platform clipboard tool accepted the text. */
    fun writeText(text: String): Boolean {
        val os = System.getProperty("os.name").lowercase()
        val candidates = when {
            "mac" in os -> listOf(listOf("pbcopy"))
            "win" in os -> listOf(listOf("clip"))
            else -> listOf(listOf("wl-copy"), listOf("xclip", "-selection", "clipboard"), listOf("xsel", "-ib"))
        }
        for (cmd in candidates) {
            val ok = runCatching {
                val p = ProcessBuilder(cmd).start()
                p.outputStream.use { it.write(text.toByteArray()) }
                p.waitFor(2, TimeUnit.SECONDS) && p.exitValue() == 0
            }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }

    /** The PNG signature: what a real picture starts with, so text or an error message is never taken for one. */
    private val PNG = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)

    private fun isPng(b: ByteArray?) = b != null && b.size > 8 && PNG.indices.all { b[it] == PNG[it] }

    /**
     * The picture on the clipboard as PNG bytes, or null when there is none (the clipboard holds text, is empty, or no tool can read pictures).
     * A terminal can only paste text, so a copied screenshot never reaches the app by Cmd+V; the app asks the system for it instead:
     * macOS `osascript`, Linux `wl-paste` or `xclip`, Windows PowerShell. Blocking (up to a few seconds): call it from a key press, not a frame.
     */
    fun readImage(): ByteArray? {
        val os = System.getProperty("os.name").lowercase()
        fun viaFile(build: (String) -> List<String>): ByteArray? = runCatching {
            val tmp = java.nio.file.Files.createTempFile("ink-clip-", ".png")
            try {
                val p = ProcessBuilder(build(tmp.toString())).redirectErrorStream(true).start()
                p.inputStream.readBytes()
                if (!p.waitFor(5, TimeUnit.SECONDS)) { p.destroyForcibly(); return@runCatching null }
                if (p.exitValue() != 0) null else java.nio.file.Files.readAllBytes(tmp).takeIf(::isPng)
            } finally { java.nio.file.Files.deleteIfExists(tmp) }
        }.getOrNull()
        fun viaStdout(cmd: List<String>): ByteArray? = runCatching {
            val p = ProcessBuilder(cmd).redirectErrorStream(false).start()
            val out = p.inputStream.readBytes()
            if (!p.waitFor(5, TimeUnit.SECONDS)) { p.destroyForcibly(); return@runCatching null }
            out.takeIf { p.exitValue() == 0 && isPng(it) }
        }.getOrNull()
        return when {
            "mac" in os -> viaFile { f ->
                listOf("osascript", "-e", "on run argv", "-e", "set png to (the clipboard as «class PNGf»)",
                    "-e", "set fh to open for access (POSIX file (item 1 of argv)) with write permission", "-e", "set eof of fh to 0",
                    "-e", "write png to fh", "-e", "close access fh", "-e", "end run", f)
            }
            "win" in os -> viaFile { f ->
                listOf("powershell", "-NoProfile", "-STA", "-Command", "Add-Type -AssemblyName System.Windows.Forms,System.Drawing; " +
                    "\$i = [System.Windows.Forms.Clipboard]::GetImage(); if (\$i -eq \$null) { exit 1 }; \$i.Save('${f.replace("'", "''")}', [System.Drawing.Imaging.ImageFormat]::Png)")
            }
            else -> viaStdout(listOf("wl-paste", "--type", "image/png")) ?: viaStdout(listOf("xclip", "-selection", "clipboard", "-t", "image/png", "-o"))
        }
    }

    fun readText(): String? {
        val os = System.getProperty("os.name").lowercase()
        val candidates = when {
            "mac" in os -> listOf(listOf("pbpaste"))
            "win" in os -> listOf(listOf("powershell", "-NoProfile", "-Command", "Get-Clipboard"))
            else -> listOf(listOf("wl-paste", "--no-newline"), listOf("xclip", "-selection", "clipboard", "-o"), listOf("xsel", "-ob"))
        }
        for (cmd in candidates) {
            val text = runCatching {
                val p = ProcessBuilder(cmd).redirectErrorStream(false).start()
                val out = p.inputStream.bufferedReader().readText()
                if (!p.waitFor(2, TimeUnit.SECONDS)) p.destroyForcibly()
                out.takeIf { p.exitValue() == 0 }
            }.getOrNull()
            if (text != null) return text
        }
        return null
    }
}

/** Seam so tests never touch the developer's real clipboard. */
fun interface ClipboardWriter {
    fun write(text: String): Boolean
}

fun interface ClipboardReader {
    fun read(): String?
}
