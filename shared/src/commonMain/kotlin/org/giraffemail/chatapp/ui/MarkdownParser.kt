package org.giraffemail.chatapp.ui

import androidx.compose.runtime.Immutable

enum class TableAlignment {
    LEFT,
    CENTER,
    RIGHT,
}

@Immutable
data class MarkdownListItem(
    val indentLevel: Int,
    val ordered: Boolean,
    val number: Int? = null,
    val checked: Boolean? = null,
    val text: String,
)

@Immutable
sealed interface MarkdownBlock {
    @Immutable
    data class Heading(val level: Int, val text: String) : MarkdownBlock

    @Immutable
    data class Paragraph(val text: String) : MarkdownBlock

    @Immutable
    data class CodeBlock(
        val language: String,
        val code: String,
        val isClosed: Boolean = true,
    ) : MarkdownBlock

    @Immutable
    data class Blockquote(val blocks: List<MarkdownBlock>) : MarkdownBlock

    @Immutable
    data class ListBlock(val items: List<MarkdownListItem>) : MarkdownBlock

    @Immutable
    data class Table(
        val headers: List<String>,
        val alignments: List<TableAlignment>,
        val rows: List<List<String>>,
    ) : MarkdownBlock

    @Immutable
    data object HorizontalRule : MarkdownBlock
}

@Immutable
sealed interface InlineToken {
    data class Text(val value: String) : InlineToken
    data class Code(val value: String) : InlineToken
    data class Bold(val children: List<InlineToken>) : InlineToken
    data class Italic(val children: List<InlineToken>) : InlineToken
    data class BoldItalic(val children: List<InlineToken>) : InlineToken
    data class Strikethrough(val children: List<InlineToken>) : InlineToken
    data class Link(val label: List<InlineToken>, val url: String) : InlineToken
}

object MarkdownParser {
    private val headingRegex = Regex("""^\s{0,3}(#{1,6})(?:\s+(.*?))?\s*#*\s*$""")
    private val fenceOpenRegex = Regex("""^\s{0,3}(`{3,}|~{3,})\s*([^\s`~]*)?.*$""")
    private val hrRegex = Regex("""^\s{0,3}(?:(\*\s*){3,}|(-\s*){3,}|(_\s*){3,})$""")
    private val unorderedListRegex = Regex("""^(\s*)([-*+])\s+(.*)$""")
    private val orderedListRegex = Regex("""^(\s*)(\d{1,9})[.)]\s+(.*)$""")
    private val taskPrefixRegex = Regex("""^\[([ xX])]\s+(.*)$""")
    private val blockquoteRegex = Regex("""^\s{0,3}>\s?(.*)$""")
    private val tableDelimiterCellRegex = Regex("""^:?-{3,}:?$""")

    fun parseBlocks(markdown: String, depth: Int = 0): List<MarkdownBlock> {
        if (markdown.isBlank()) return emptyList()
        val lines = markdown.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val blocks = mutableListOf<MarkdownBlock>()
        var i = 0

        while (i < lines.size) {
            val line = lines[i]

            if (line.isBlank()) {
                i++
                continue
            }

            // 1. Fenced code block (``` or ~~~), gracefully handling unclosed streaming fences
            val fenceMatch = fenceOpenRegex.matchEntire(line)
            if (fenceMatch != null) {
                val fenceMarker = fenceMatch.groupValues[1]
                val fenceChar = fenceMarker[0]
                val fenceLen = fenceMarker.length
                val language = fenceMatch.groupValues[2].trim()
                val codeLines = mutableListOf<String>()
                var closed = false
                i++
                while (i < lines.size) {
                    val trimmed = lines[i].trim()
                    if (trimmed.length >= fenceLen && trimmed.all { it == fenceChar }) {
                        closed = true
                        i++
                        break
                    }
                    codeLines.add(lines[i])
                    i++
                }
                blocks.add(
                    MarkdownBlock.CodeBlock(
                        language = language,
                        code = codeLines.joinToString("\n"),
                        isClosed = closed,
                    ),
                )
                continue
            }

            // 2. ATX Heading (# to ######)
            val headingMatch = headingRegex.matchEntire(line)
            if (headingMatch != null && headingMatch.groupValues[2].isNotBlank()) {
                val level = headingMatch.groupValues[1].length.coerceIn(1, 6)
                blocks.add(MarkdownBlock.Heading(level = level, text = headingMatch.groupValues[2].trim()))
                i++
                continue
            }

            // 3. Horizontal rule (---, ***, ___) — check before list so "---" isn't treated as list
            if (hrRegex.matches(line)) {
                blocks.add(MarkdownBlock.HorizontalRule)
                i++
                continue
            }

            // 4. Blockquote (> ...)
            if (blockquoteRegex.matches(line)) {
                val quoteLines = mutableListOf<String>()
                while (i < lines.size) {
                    val qMatch = blockquoteRegex.matchEntire(lines[i])
                    if (qMatch != null) {
                        quoteLines.add(qMatch.groupValues[1])
                        i++
                    } else {
                        break
                    }
                }
                val innerBlocks = if (depth < 3) {
                    parseBlocks(quoteLines.joinToString("\n"), depth + 1)
                } else {
                    listOf(MarkdownBlock.Paragraph(quoteLines.joinToString("\n")))
                }
                if (innerBlocks.isNotEmpty()) {
                    blocks.add(MarkdownBlock.Blockquote(innerBlocks))
                }
                continue
            }

            // 5. GFM Table (header row + delimiter row + 0..N body rows)
            if (i + 1 < lines.size && isTableStart(lines[i], lines[i + 1])) {
                val headers = splitTableRow(lines[i])
                val alignments = parseTableAlignments(lines[i + 1], headers.size)
                i += 2
                val rows = mutableListOf<List<String>>()
                while (i < lines.size && lines[i].isNotBlank() && lines[i].contains('|')) {
                    if (isBlockStarter(lines[i])) break
                    val cells = splitTableRow(lines[i])
                    val normalized = List(headers.size) { col -> cells.getOrElse(col) { "" } }
                    rows.add(normalized)
                    i++
                }
                blocks.add(MarkdownBlock.Table(headers = headers, alignments = alignments, rows = rows))
                continue
            }

            // 6. Ordered or Unordered List (supports nested indentation and task checkboxes)
            if (isListLine(line)) {
                val firstItem = parseListLine(line)!!
                val listItems = mutableListOf(firstItem)
                i++
                while (i < lines.size) {
                    val cur = lines[i]
                    if (cur.isBlank()) {
                        // Look ahead: keep grouping across a single blank line only for same list type or nested item
                        val nextItem = lines.getOrNull(i + 1)?.let(::parseListLine)
                        if (nextItem != null && (nextItem.indentLevel > 0 || nextItem.ordered == firstItem.ordered)) {
                            i++
                            continue
                        }
                        break
                    }
                    val parsed = parseListLine(cur)
                    if (parsed != null) {
                        if (parsed.indentLevel == 0 && parsed.ordered != firstItem.ordered) {
                            break
                        }
                        listItems.add(parsed)
                        i++
                    } else if (cur.startsWith("  ") || cur.startsWith("\t")) {
                        // Continuation line for the previous list item
                        val last = listItems.removeAt(listItems.lastIndex)
                        listItems.add(last.copy(text = "${last.text}\n${cur.trim()}"))
                        i++
                    } else {
                        break
                    }
                }
                blocks.add(MarkdownBlock.ListBlock(listItems))
                continue
            }

            // 7. Paragraph — collect contiguous non-block lines
            val paraLines = mutableListOf<String>()
            while (i < lines.size) {
                val cur = lines[i]
                if (cur.isBlank()) break
                if (paraLines.isNotEmpty()) {
                    if (isBlockStarter(cur)) break
                    if (i + 1 < lines.size && isTableStart(cur, lines[i + 1])) break
                }
                paraLines.add(cur)
                i++
            }
            if (paraLines.isNotEmpty()) {
                blocks.add(MarkdownBlock.Paragraph(paraLines.joinToString("\n")))
            } else {
                // Defensive advance to guarantee progress
                i++
            }
        }

        return blocks
    }

    private fun isBlockStarter(line: String): Boolean =
        fenceOpenRegex.matches(line) ||
            (headingRegex.matchEntire(line)?.groupValues?.getOrNull(2)?.isNotBlank() == true) ||
            hrRegex.matches(line) ||
            blockquoteRegex.matches(line) ||
            isListLine(line)

    private fun isListLine(line: String): Boolean =
        !hrRegex.matches(line) && (unorderedListRegex.matches(line) || orderedListRegex.matches(line))

    private fun parseListLine(line: String): MarkdownListItem? {
        if (hrRegex.matches(line)) return null
        val uMatch = unorderedListRegex.matchEntire(line)
        if (uMatch != null) {
            val indentSpaces = uMatch.groupValues[1].replace("\t", "  ").length
            val rawText = uMatch.groupValues[3]
            val taskMatch = taskPrefixRegex.matchEntire(rawText)
            return if (taskMatch != null) {
                MarkdownListItem(
                    indentLevel = (indentSpaces / 2).coerceAtMost(4),
                    ordered = false,
                    checked = taskMatch.groupValues[1].equals("x", ignoreCase = true),
                    text = taskMatch.groupValues[2],
                )
            } else {
                MarkdownListItem(
                    indentLevel = (indentSpaces / 2).coerceAtMost(4),
                    ordered = false,
                    text = rawText,
                )
            }
        }
        val oMatch = orderedListRegex.matchEntire(line)
        if (oMatch != null) {
            val indentSpaces = oMatch.groupValues[1].replace("\t", "  ").length
            return MarkdownListItem(
                indentLevel = (indentSpaces / 2).coerceAtMost(4),
                ordered = true,
                number = oMatch.groupValues[2].toIntOrNull() ?: 1,
                text = oMatch.groupValues[3],
            )
        }
        return null
    }

    private fun isTableStart(headerLine: String, delimiterLine: String): Boolean {
        if (!headerLine.contains('|') || !delimiterLine.contains('|')) return false
        val headerCells = splitTableRow(headerLine)
        val delimCells = splitTableRow(delimiterLine)
        if (headerCells.isEmpty() || delimCells.size != headerCells.size) return false
        return delimCells.all { tableDelimiterCellRegex.matches(it) }
    }

    private fun splitTableRow(line: String): List<String> {
        var trimmed = line.trim()
        if (trimmed.startsWith("|")) trimmed = trimmed.substring(1)
        if (trimmed.endsWith("|") && !trimmed.endsWith("\\|")) trimmed = trimmed.dropLast(1)
        val cells = mutableListOf<String>()
        val current = StringBuilder()
        var i = 0
        while (i < trimmed.length) {
            val ch = trimmed[i]
            if (ch == '\\' && i + 1 < trimmed.length && trimmed[i + 1] == '|') {
                current.append('|')
                i += 2
            } else if (ch == '|') {
                cells.add(current.toString().trim())
                current.clear()
                i++
            } else {
                current.append(ch)
                i++
            }
        }
        cells.add(current.toString().trim())
        return cells
    }

    private fun parseTableAlignments(delimiterLine: String, columnCount: Int): List<TableAlignment> {
        val cells = splitTableRow(delimiterLine)
        return List(columnCount) { idx ->
            val cell = cells.getOrElse(idx) { "---" }
            val startsColon = cell.startsWith(":")
            val endsColon = cell.endsWith(":")
            when {
                startsColon && endsColon -> TableAlignment.CENTER
                endsColon -> TableAlignment.RIGHT
                else -> TableAlignment.LEFT
            }
        }
    }

    fun parseInline(text: String, depth: Int = 0): List<InlineToken> {
        if (text.isEmpty()) return emptyList()
        if (depth >= 4) return listOf(InlineToken.Text(text))

        val tokens = mutableListOf<InlineToken>()
        val buffer = StringBuilder()

        fun flushBuffer() {
            if (buffer.isNotEmpty()) {
                tokens.add(InlineToken.Text(buffer.toString()))
                buffer.clear()
            }
        }

        var i = 0
        val len = text.length
        while (i < len) {
            val ch = text[i]

            // 1. Backslash escape for ASCII punctuation
            if (ch == '\\' && i + 1 < len && text[i + 1] in "\\`*_{}[]()#+-.!|~>") {
                buffer.append(text[i + 1])
                i += 2
                continue
            }

            // 2. Inline code span (`code` or ``code``)
            if (ch == '`') {
                var tickCount = 0
                while (i + tickCount < len && text[i + tickCount] == '`') tickCount++
                val closingDelimiter = "`".repeat(tickCount)
                val closeIndex = text.indexOf(closingDelimiter, startIndex = i + tickCount)
                if (closeIndex != -1) {
                    flushBuffer()
                    val rawCode = text.substring(i + tickCount, closeIndex)
                    val trimmedCode = if (rawCode.length >= 2 && rawCode.startsWith(' ') && rawCode.endsWith(' ') && rawCode.any { it != ' ' }) {
                        rawCode.substring(1, rawCode.length - 1)
                    } else {
                        rawCode
                    }
                    tokens.add(InlineToken.Code(trimmedCode))
                    i = closeIndex + tickCount
                    continue
                }
            }

            // 3. Link [label](url)
            if (ch == '[') {
                val closeBracket = findMatchingBracket(text, i)
                if (closeBracket != -1 && closeBracket + 1 < len && text[closeBracket + 1] == '(') {
                    val closeParen = findMatchingParen(text, closeBracket + 1)
                    if (closeParen != -1) {
                        val labelStr = text.substring(i + 1, closeBracket)
                        val urlStr = text.substring(closeBracket + 2, closeParen).trim()
                        if (urlStr.isNotBlank() && isSafeLinkUrl(urlStr)) {
                            flushBuffer()
                            tokens.add(InlineToken.Link(parseInline(labelStr, depth + 1), urlStr))
                            i = closeParen + 1
                            continue
                        }
                    }
                }
            }

            // 4. Bold+Italic (*** or ___)
            if ((ch == '*' || ch == '_') && i + 2 < len && text[i + 1] == ch && text[i + 2] == ch) {
                val delim = "$ch$ch$ch"
                val canOpen = ch == '*' || (i == 0 || !text[i - 1].isLetterOrDigit())
                if (canOpen) {
                    val closeIndex = findClosingDelimiter(text, delim, i + 3, requireWordBoundary = ch == '_')
                    if (closeIndex != -1 && closeIndex > i + 3) {
                        flushBuffer()
                        tokens.add(InlineToken.BoldItalic(parseInline(text.substring(i + 3, closeIndex), depth + 1)))
                        i = closeIndex + 3
                        continue
                    }
                }
            }

            // 5. Bold (** or __)
            if ((ch == '*' || ch == '_') && i + 1 < len && text[i + 1] == ch) {
                val delim = "$ch$ch"
                val canOpen = ch == '*' || (i == 0 || !text[i - 1].isLetterOrDigit())
                if (canOpen) {
                    val closeIndex = findClosingDelimiter(text, delim, i + 2, requireWordBoundary = ch == '_')
                    if (closeIndex != -1 && closeIndex > i + 2) {
                        flushBuffer()
                        tokens.add(InlineToken.Bold(parseInline(text.substring(i + 2, closeIndex), depth + 1)))
                        i = closeIndex + 2
                        continue
                    }
                }
            }

            // 6. Strikethrough (~~)
            if (ch == '~' && i + 1 < len && text[i + 1] == '~') {
                val closeIndex = findClosingDelimiter(text, "~~", i + 2, requireWordBoundary = false)
                if (closeIndex != -1 && closeIndex > i + 2) {
                    flushBuffer()
                    tokens.add(InlineToken.Strikethrough(parseInline(text.substring(i + 2, closeIndex), depth + 1)))
                    i = closeIndex + 2
                    continue
                }
            }

            // 7. Italic (* or _)
            if (ch == '*' || ch == '_') {
                val nextIsSpace = i + 1 >= len || text[i + 1].isWhitespace()
                val canOpen = !nextIsSpace && (ch == '*' || i == 0 || !text[i - 1].isLetterOrDigit())
                if (canOpen) {
                    val closeIndex = findSingleClosingDelimiter(text, ch, i + 1, requireWordBoundary = ch == '_')
                    if (closeIndex != -1 && closeIndex > i + 1 && !text[closeIndex - 1].isWhitespace()) {
                        flushBuffer()
                        tokens.add(InlineToken.Italic(parseInline(text.substring(i + 1, closeIndex), depth + 1)))
                        i = closeIndex + 1
                        continue
                    }
                }
            }

            buffer.append(ch)
            i++
        }

        flushBuffer()
        return tokens
    }

    private fun isSafeLinkUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.startsWith("https://") || lower.startsWith("http://") || lower.startsWith("mailto:")
    }

    private fun findMatchingBracket(text: String, openIndex: Int): Int {
        var depth = 0
        var i = openIndex
        while (i < text.length) {
            when (text[i]) {
                '\\' -> i += 2
                '[' -> {
                    depth++
                    i++
                }
                ']' -> {
                    depth--
                    if (depth == 0) return i
                    i++
                }
                '\n' -> return -1
                else -> i++
            }
        }
        return -1
    }

    private fun findMatchingParen(text: String, openIndex: Int): Int {
        var depth = 0
        var i = openIndex
        while (i < text.length) {
            when (text[i]) {
                '\\' -> i += 2
                '(' -> {
                    depth++
                    i++
                }
                ')' -> {
                    depth--
                    if (depth == 0) return i
                    i++
                }
                '\n' -> return -1
                else -> i++
            }
        }
        return -1
    }

    private fun findClosingDelimiter(
        text: String,
        delim: String,
        startIndex: Int,
        requireWordBoundary: Boolean,
    ): Int {
        var i = startIndex
        while (i <= text.length - delim.length) {
            if (text[i] == '\\') {
                i += 2
                continue
            }
            if (text[i] == '`') {
                // Skip over inline code spans so delimiters inside code don't close formatting
                val endTick = text.indexOf('`', i + 1)
                if (endTick != -1) {
                    i = endTick + 1
                    continue
                }
            }
            if (text.startsWith(delim, i)) {
                val afterIdx = i + delim.length
                val boundaryOk = !requireWordBoundary || afterIdx >= text.length || !text[afterIdx].isLetterOrDigit()
                if (boundaryOk) return i
            }
            i++
        }
        return -1
    }

    private fun findSingleClosingDelimiter(
        text: String,
        delimChar: Char,
        startIndex: Int,
        requireWordBoundary: Boolean,
    ): Int {
        var i = startIndex
        while (i < text.length) {
            if (text[i] == '\\') {
                i += 2
                continue
            }
            if (text[i] == '`') {
                val endTick = text.indexOf('`', i + 1)
                if (endTick != -1) {
                    i = endTick + 1
                    continue
                }
            }
            if (text[i] == delimChar) {
                val prevIsSame = i > startIndex && text[i - 1] == delimChar
                val nextIsSame = i + 1 < text.length && text[i + 1] == delimChar
                if (!prevIsSame && !nextIsSame) {
                    val boundaryOk = !requireWordBoundary || i + 1 >= text.length || !text[i + 1].isLetterOrDigit()
                    if (boundaryOk) return i
                }
            }
            i++
        }
        return -1
    }
}
