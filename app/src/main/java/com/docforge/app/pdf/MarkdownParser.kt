package com.docforge.app.pdf

/**
 * A deliberately small Markdown reader for the "Markdown to PDF" conversion. It supports the
 * common subset that appears in plain notes: headings, bold, italic, inline and fenced code,
 * links, bullet and numbered lists, block quotes and horizontal rules. It is not a full
 * CommonMark parser, and it never fetches anything.
 */
object MarkdownParser {

    /** Parses Markdown text into styled blocks for [TextPdfWriter]. */
    fun parse(markdown: String): List<TextBlockSpec> {
        val blocks = ArrayList<TextBlockSpec>()
        val lines = markdown.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val paragraph = StringBuilder()
        var codeFence = false
        val codeLines = ArrayList<String>()

        fun flushParagraph() {
            val text = paragraph.toString().trim()
            paragraph.setLength(0)
            if (text.isNotEmpty()) {
                blocks += TextBlockSpec(runs = inline(text), spaceBefore = 4f)
            }
        }

        fun flushCode() {
            if (codeLines.isEmpty()) return
            codeLines.forEachIndexed { index, line ->
                blocks += TextBlockSpec(
                    runs = listOf(TextRunSpec(if (line.isEmpty()) " " else line, code = true)),
                    size = 9.5f,
                    leading = 12.5f,
                    indent = 12f,
                    spaceBefore = if (index == 0) 8f else 0f
                )
            }
            codeLines.clear()
        }

        lines.forEach { rawLine ->
            val line = rawLine.trimEnd()
            val trimmed = line.trim()

            if (trimmed.startsWith("```")) {
                if (codeFence) {
                    flushCode()
                    codeFence = false
                } else {
                    flushParagraph()
                    codeFence = true
                }
                return@forEach
            }
            if (codeFence) {
                codeLines += line
                return@forEach
            }
            if (trimmed.isEmpty()) {
                flushParagraph()
                return@forEach
            }
            if (trimmed.matches(Regex("^([-*_])\\1{2,}$"))) {
                flushParagraph()
                return@forEach
            }
            val heading = Regex("^(#{1,6})\\s+(.*)$").find(trimmed)
            if (heading != null) {
                flushParagraph()
                val level = heading.groupValues[1].length
                val size = when (level) {
                    1 -> 24f
                    2 -> 20f
                    3 -> 16.5f
                    4 -> 14.5f
                    else -> 13f
                }
                blocks += TextBlockSpec(
                    runs = inline(heading.groupValues[2]).map { it.copy(bold = true) },
                    size = size,
                    leading = size * 1.3f,
                    spaceBefore = if (blocks.isEmpty()) 0f else 14f
                )
                return@forEach
            }
            val quote = Regex("^>\\s?(.*)$").find(trimmed)
            if (quote != null) {
                flushParagraph()
                if (quote.groupValues[1].isNotBlank()) {
                    blocks += TextBlockSpec(
                        runs = inline(quote.groupValues[1]).map { it.copy(italic = true, gray = true) },
                        indent = 14f,
                        spaceBefore = 4f
                    )
                }
                return@forEach
            }
            val bullet = Regex("^(\\s*)[-*+]\\s+(.*)$").find(line)
            if (bullet != null) {
                flushParagraph()
                val depth = bullet.groupValues[1].length / 2
                blocks += TextBlockSpec(
                    runs = inline(bullet.groupValues[2]),
                    indent = 14f + depth * 14f,
                    bullet = "•",
                    spaceBefore = 2f
                )
                return@forEach
            }
            val numbered = Regex("^(\\s*)(\\d+)[.)]\\s+(.*)$").find(line)
            if (numbered != null) {
                flushParagraph()
                val depth = numbered.groupValues[1].length / 2
                blocks += TextBlockSpec(
                    runs = inline(numbered.groupValues[3]),
                    indent = 14f + depth * 14f,
                    bullet = numbered.groupValues[2] + ".",
                    spaceBefore = 2f
                )
                return@forEach
            }
            if (paragraph.isNotEmpty()) paragraph.append(' ')
            paragraph.append(trimmed)
        }
        if (codeFence) flushCode()
        flushParagraph()
        return blocks
    }

    /**
     * Splits one line into styled runs. Handles `code`, **bold**, __bold__, *italic*, _italic_
     * and [text](url), where a link keeps only its text because the PDF has no working links.
     */
    fun inline(text: String): List<TextRunSpec> {
        val runs = ArrayList<TextRunSpec>()
        val buffer = StringBuilder()
        var bold = false
        var italic = false
        var code = false

        fun flush() {
            if (buffer.isNotEmpty()) {
                runs += TextRunSpec(buffer.toString(), bold = bold || code, italic = italic, code = code)
                buffer.setLength(0)
            }
        }

        var i = 0
        while (i < text.length) {
            val c = text[i]
            val next = text.getOrNull(i + 1)
            when {
                c == '`' -> {
                    flush()
                    code = !code
                    i++
                }
                c == '*' && next == '*' -> {
                    flush()
                    bold = !bold
                    i += 2
                }
                c == '_' && next == '_' -> {
                    flush()
                    bold = !bold
                    i += 2
                }
                c == '*' || c == '_' -> {
                    flush()
                    italic = !italic
                    i++
                }
                c == '[' -> {
                    val close = text.indexOf(']', i)
                    val open = if (close >= 0) text.indexOf('(', close) else -1
                    val end = if (open == close + 1) text.indexOf(')', open) else -1
                    if (close > i && open == close + 1 && end > open) {
                        buffer.append(text, i + 1, close)
                        i = end + 1
                    } else {
                        buffer.append(c)
                        i++
                    }
                }
                else -> {
                    buffer.append(c)
                    i++
                }
            }
        }
        flush()
        if (runs.isEmpty()) runs += TextRunSpec("")
        return runs
    }
}
