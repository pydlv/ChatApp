package org.giraffemail.chatapp.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    baseTextStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    isStreaming: Boolean = false,
    onCopyCode: ((String) -> Unit)? = null,
) {
    val blocks = remember(markdown) {
        MarkdownParser.parseBlocks(markdown)
    }

    if (blocks.isEmpty()) {
        if (isStreaming) {
            Text(
                text = "▍",
                style = baseTextStyle,
                color = contentColor,
                modifier = modifier,
            )
        }
        return
    }

    MarkdownBlockList(
        blocks = blocks,
        baseTextStyle = baseTextStyle,
        contentColor = contentColor,
        showStreamingCursorOnLast = isStreaming,
        onCopyCode = onCopyCode,
        modifier = modifier,
    )
}

@Composable
private fun MarkdownBlockList(
    blocks: List<MarkdownBlock>,
    baseTextStyle: TextStyle,
    contentColor: Color,
    showStreamingCursorOnLast: Boolean,
    onCopyCode: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        blocks.forEachIndexed { index, block ->
            val appendCursor = showStreamingCursorOnLast && index == blocks.lastIndex
            when (block) {
                is MarkdownBlock.Heading -> {
                    val headingStyle = when (block.level) {
                        1 -> MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                        2 -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                        3 -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        4 -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                        else -> baseTextStyle.copy(fontWeight = FontWeight.SemiBold)
                    }
                    InlineMarkdownText(
                        text = block.text,
                        style = headingStyle,
                        color = contentColor,
                        appendCursor = appendCursor,
                        modifier = Modifier.padding(top = if (index > 0) 4.dp else 0.dp),
                    )
                }

                is MarkdownBlock.Paragraph -> {
                    InlineMarkdownText(
                        text = block.text,
                        style = baseTextStyle,
                        color = contentColor,
                        appendCursor = appendCursor,
                    )
                }

                is MarkdownBlock.CodeBlock -> {
                    MarkdownCodeBlock(
                        language = block.language,
                        code = if (appendCursor && !block.isClosed) "${block.code}▍" else block.code,
                        rawCodeForCopy = block.code,
                        onCopyCode = onCopyCode,
                    )
                }

                is MarkdownBlock.Blockquote -> {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .fillMaxHeight()
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
                            )
                            MarkdownBlockList(
                                blocks = block.blocks,
                                baseTextStyle = baseTextStyle.copy(fontStyle = FontStyle.Italic),
                                contentColor = contentColor.copy(alpha = 0.85f),
                                showStreamingCursorOnLast = appendCursor,
                                onCopyCode = onCopyCode,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                }

                is MarkdownBlock.ListBlock -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        block.items.forEachIndexed { itemIdx, item ->
                            val isLastItem = appendCursor && itemIdx == block.items.lastIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = (item.indentLevel * 16).dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                DisableSelection {
                                    when {
                                        item.checked != null -> {
                                            Icon(
                                                imageVector = if (item.checked) {
                                                    Icons.Default.CheckBox
                                                } else {
                                                    Icons.Default.CheckBoxOutlineBlank
                                                },
                                                contentDescription = null,
                                                tint = if (item.checked) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    contentColor.copy(alpha = 0.6f)
                                                },
                                                modifier = Modifier
                                                    .padding(top = 3.dp)
                                                    .size(16.dp),
                                            )
                                        }

                                        item.ordered -> {
                                            Text(
                                                text = "${item.number ?: (itemIdx + 1)}.",
                                                style = baseTextStyle,
                                                fontWeight = FontWeight.Medium,
                                                color = contentColor.copy(alpha = 0.78f),
                                            )
                                        }

                                        else -> {
                                            Text(
                                                text = if (item.indentLevel % 2 == 0) "•" else "◦",
                                                style = baseTextStyle,
                                                fontWeight = FontWeight.Bold,
                                                color = contentColor.copy(alpha = 0.78f),
                                            )
                                        }
                                    }
                                }

                                InlineMarkdownText(
                                    text = item.text,
                                    style = baseTextStyle,
                                    color = contentColor,
                                    appendCursor = isLastItem,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }

                is MarkdownBlock.Table -> {
                    MarkdownTable(
                        table = block,
                        baseTextStyle = baseTextStyle,
                        contentColor = contentColor,
                    )
                }

                MarkdownBlock.HorizontalRule -> {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MarkdownCodeBlock(
    language: String,
    code: String,
    rawCodeForCopy: String,
    onCopyCode: ((String) -> Unit)?,
) {
    val codeBackground = Color(0xFF0F172A)
    val headerBackground = Color(0xFF1E293B)
    val codeForeground = Color(0xFFE2E8F0)
    val labelForeground = Color(0xFF94A3B8)

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = codeBackground,
        border = BorderStroke(1.dp, Color(0xFF334155)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp)),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            DisableSelection {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(headerBackground)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = language.ifBlank { "code" },
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = labelForeground,
                    )
                    if (onCopyCode != null && rawCodeForCopy.isNotBlank()) {
                        IconButton(
                            onClick = { onCopyCode(rawCodeForCopy) },
                            modifier = Modifier.size(22.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Copy code",
                                tint = labelForeground,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text(
                    text = code,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 19.sp,
                    ),
                    color = codeForeground,
                )
            }
        }
    }
}

@Composable
private fun MarkdownTable(
    table: MarkdownBlock.Table,
    baseTextStyle: TextStyle,
    contentColor: Color,
) {
    val borderColor = MaterialTheme.colorScheme.outlineVariant
    val headerBg = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f)
    val stripeBg = MaterialTheme.colorScheme.surface.copy(alpha = 0.35f)
    val cellStyle = baseTextStyle.copy(fontSize = (baseTextStyle.fontSize.value * 0.9f).sp)

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.2f),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            // Header row
            Row(
                modifier = Modifier
                    .background(headerBg)
                    .padding(vertical = 8.dp, horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                table.headers.forEachIndexed { colIdx, header ->
                    val align = when (table.alignments.getOrNull(colIdx)) {
                        TableAlignment.CENTER -> TextAlign.Center
                        TableAlignment.RIGHT -> TextAlign.End
                        else -> TextAlign.Start
                    }
                    InlineMarkdownText(
                        text = header,
                        style = cellStyle.copy(fontWeight = FontWeight.SemiBold, textAlign = align),
                        color = contentColor,
                        appendCursor = false,
                        modifier = Modifier
                            .widthIn(min = 96.dp, max = 220.dp)
                            .padding(horizontal = 8.dp),
                    )
                }
            }

            HorizontalDivider(color = borderColor)

            // Data rows
            table.rows.forEachIndexed { rowIdx, row ->
                Row(
                    modifier = Modifier
                        .background(if (rowIdx % 2 == 1) stripeBg else Color.Transparent)
                        .padding(vertical = 7.dp, horizontal = 6.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    row.forEachIndexed { colIdx, cell ->
                        val align = when (table.alignments.getOrNull(colIdx)) {
                            TableAlignment.CENTER -> TextAlign.Center
                            TableAlignment.RIGHT -> TextAlign.End
                            else -> TextAlign.Start
                        }
                        InlineMarkdownText(
                            text = cell,
                            style = cellStyle.copy(textAlign = align),
                            color = contentColor,
                            appendCursor = false,
                            modifier = Modifier
                                .widthIn(min = 96.dp, max = 220.dp)
                                .padding(horizontal = 8.dp),
                        )
                    }
                }
                if (rowIdx < table.rows.lastIndex) {
                    HorizontalDivider(color = borderColor.copy(alpha = 0.5f))
                }
            }
        }
    }
}

@Composable
private fun InlineMarkdownText(
    text: String,
    style: TextStyle,
    color: Color,
    appendCursor: Boolean,
    modifier: Modifier = Modifier,
) {
    val linkColor = MaterialTheme.colorScheme.primary
    val codeBackground = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f)
    val codeColor = MaterialTheme.colorScheme.primary

    val annotated = remember(text, appendCursor, linkColor, codeBackground, codeColor) {
        val tokens = MarkdownParser.parseInline(text)
        buildAnnotatedString {
            appendInlineTokens(
                tokens = tokens,
                linkColor = linkColor,
                codeBackground = codeBackground,
                codeColor = codeColor,
            )
            if (appendCursor) {
                append(" ▍")
            }
        }
    }

    Text(
        text = annotated,
        style = style,
        color = color,
        modifier = modifier,
    )
}

private fun AnnotatedString.Builder.appendInlineTokens(
    tokens: List<InlineToken>,
    linkColor: Color,
    codeBackground: Color,
    codeColor: Color,
) {
    tokens.forEach { token ->
        when (token) {
            is InlineToken.Text -> append(token.value)

            is InlineToken.Code -> {
                pushStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.5.sp,
                        color = codeColor,
                        background = codeBackground,
                    ),
                )
                append(" ${token.value} ")
                pop()
            }

            is InlineToken.Bold -> {
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                appendInlineTokens(token.children, linkColor, codeBackground, codeColor)
                pop()
            }

            is InlineToken.Italic -> {
                pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                appendInlineTokens(token.children, linkColor, codeBackground, codeColor)
                pop()
            }

            is InlineToken.BoldItalic -> {
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic))
                appendInlineTokens(token.children, linkColor, codeBackground, codeColor)
                pop()
            }

            is InlineToken.Strikethrough -> {
                pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                appendInlineTokens(token.children, linkColor, codeBackground, codeColor)
                pop()
            }

            is InlineToken.Link -> {
                pushLink(
                    LinkAnnotation.Url(
                        url = token.url,
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = linkColor,
                                textDecoration = TextDecoration.Underline,
                                fontWeight = FontWeight.Medium,
                            ),
                        ),
                    ),
                )
                appendInlineTokens(token.label, linkColor, codeBackground, codeColor)
                pop()
            }
        }
    }
}
