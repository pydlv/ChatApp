package org.giraffemail.chatapp

import org.giraffemail.chatapp.ui.InlineToken
import org.giraffemail.chatapp.ui.MarkdownBlock
import org.giraffemail.chatapp.ui.MarkdownParser
import org.giraffemail.chatapp.ui.TableAlignment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class MarkdownParserTest {

    @Test
    fun parsesHeadingsParagraphsCodeBlocksAndRules() {
        val md = """
            # Release Notes

            Here is a quick intro.

            ```kotlin
            fun greet(name: String) = "Hello, ${'$'}name"
            ```

            ---

            ### Next Steps
        """.trimIndent()

        val blocks = MarkdownParser.parseBlocks(md)
        assertEquals(5, blocks.size)

        val h1 = assertIs<MarkdownBlock.Heading>(blocks[0])
        assertEquals(1, h1.level)
        assertEquals("Release Notes", h1.text)

        val para = assertIs<MarkdownBlock.Paragraph>(blocks[1])
        assertEquals("Here is a quick intro.", para.text)

        val code = assertIs<MarkdownBlock.CodeBlock>(blocks[2])
        assertEquals("kotlin", code.language)
        assertEquals("""fun greet(name: String) = "Hello, ${'$'}name"""", code.code)
        assertTrue(code.isClosed)

        assertIs<MarkdownBlock.HorizontalRule>(blocks[3])

        val h3 = assertIs<MarkdownBlock.Heading>(blocks[4])
        assertEquals(3, h3.level)
        assertEquals("Next Steps", h3.text)
    }

    @Test
    fun handlesUnclosedCodeFenceGracefullyDuringStreaming() {
        val streamingMd = """
            Streaming code:

            ```python
            def fib(n):
                return n if n < 2 else fib(n - 1)
        """.trimIndent()

        val blocks = MarkdownParser.parseBlocks(streamingMd)
        assertEquals(2, blocks.size)
        val code = assertIs<MarkdownBlock.CodeBlock>(blocks[1])
        assertEquals("python", code.language)
        assertFalse(code.isClosed)
        assertTrue(code.code.contains("def fib(n):"))
    }

    @Test
    fun parsesListsTaskItemsAndNestedBlockquotes() {
        val md = """
            - [x] Ship Markdown support
            - [ ] Add dark mode
              - Nested bullet

            1. First step
            2. Second step

            > Quoted **important** note
        """.trimIndent()

        val blocks = MarkdownParser.parseBlocks(md)
        assertEquals(3, blocks.size)

        val unordered = assertIs<MarkdownBlock.ListBlock>(blocks[0])
        assertEquals(3, unordered.items.size)
        assertEquals(true, unordered.items[0].checked)
        assertEquals("Ship Markdown support", unordered.items[0].text)
        assertEquals(false, unordered.items[1].checked)
        assertEquals(1, unordered.items[2].indentLevel)

        val ordered = assertIs<MarkdownBlock.ListBlock>(blocks[1])
        assertEquals(2, ordered.items.size)
        assertTrue(ordered.items[0].ordered)
        assertEquals(1, ordered.items[0].number)
        assertEquals(2, ordered.items[1].number)

        val quote = assertIs<MarkdownBlock.Blockquote>(blocks[2])
        val quotePara = assertIs<MarkdownBlock.Paragraph>(quote.blocks.single())
        assertEquals("Quoted **important** note", quotePara.text)
    }

    @Test
    fun parsesGfmTablesWithAlignments() {
        val md = """
            | Platform | Encryption | Status |
            | :--- | :---: | ---: |
            | Desktop | AES-256-GCM + DPAPI | Ready |
            | Android | Biometric Keystore | Ready |
        """.trimIndent()

        val blocks = MarkdownParser.parseBlocks(md)
        val table = assertIs<MarkdownBlock.Table>(blocks.single())
        assertEquals(listOf("Platform", "Encryption", "Status"), table.headers)
        assertEquals(listOf(TableAlignment.LEFT, TableAlignment.CENTER, TableAlignment.RIGHT), table.alignments)
        assertEquals(2, table.rows.size)
        assertEquals(listOf("Android", "Biometric Keystore", "Ready"), table.rows[1])
    }

    @Test
    fun parsesInlineFormattingPreservesSnakeCaseAndFiltersUnsafeLinks() {
        val tokens = MarkdownParser.parseInline(
            "Use `my_func(**raw**)` with **bold**, *italic*, ~~old~~, snake_case_var, " +
                "[Docs](https://example.com/docs), and [bad](javascript:alert(1)).",
        )

        assertTrue(tokens.any { it is InlineToken.Code && it.value == "my_func(**raw**)" })
        assertTrue(tokens.any { it is InlineToken.Bold })
        assertTrue(tokens.any { it is InlineToken.Italic })
        assertTrue(tokens.any { it is InlineToken.Strikethrough })
        assertTrue(tokens.any { it is InlineToken.Link && it.url == "https://example.com/docs" })
        // Unsafe javascript: link must NOT become a clickable Link token
        assertTrue(tokens.none { it is InlineToken.Link && it.url.startsWith("javascript:") })
        // snake_case_var must remain intact plain text (no spurious Italic token for "case")
        val plainText = tokens.filterIsInstance<InlineToken.Text>().joinToString("") { it.value }
        assertTrue(plainText.contains("snake_case_var"))
    }
}
