package com.ahu.ahutong.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private sealed interface MdBlock {
    data class Heading(val text: String) : MdBlock
    data class Bullet(val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data object Blank : MdBlock
}

private val HEADING_REGEX = Regex("^#{1,6}\\s+(.+)$")
private val BULLET_REGEX = Regex("^[-*•]\\s+(.+)$")
private val INLINE_TOKEN_REGEX = Regex("\\*\\*(.+?)\\*\\*|`([^`]+)`")

private fun parseSimpleMarkdown(markdown: String): List<MdBlock> {
    val lines = markdown.replace("\r\n", "\n").replace("\r", "\n").split("\n")
    val blocks = mutableListOf<MdBlock>()
    for (rawLine in lines) {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) {
            if (blocks.isNotEmpty() && blocks.last() !is MdBlock.Blank) {
                blocks.add(MdBlock.Blank)
            }
            continue
        }
        val heading = HEADING_REGEX.matchEntire(trimmed)
        if (heading != null) {
            blocks.add(MdBlock.Heading(heading.groupValues[1].trim()))
            continue
        }
        val bullet = BULLET_REGEX.matchEntire(trimmed)
        if (bullet != null) {
            blocks.add(MdBlock.Bullet(bullet.groupValues[1].trim()))
            continue
        }
        blocks.add(MdBlock.Paragraph(trimmed))
    }
    while (blocks.lastOrNull() is MdBlock.Blank) {
        blocks.removeAt(blocks.lastIndex)
    }
    return blocks
}

private fun parseInlineMarkdown(text: String): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    for (match in INLINE_TOKEN_REGEX.findAll(text)) {
        if (match.range.first > cursor) {
            append(text.substring(cursor, match.range.first))
        }
        val bold = match.groups[1]?.value
        val code = match.groups[2]?.value
        when {
            bold != null -> {
                pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold))
                append(bold)
                pop()
            }
            code != null -> {
                pushStyle(SpanStyle(fontFamily = FontFamily.Monospace))
                append(code)
                pop()
            }
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        append(text.substring(cursor))
    }
}

/**
 * 轻量级 Markdown 渲染组件，用于更新日志与更新说明：
 * 支持 `-` / `*` 无序列表、`#` 标题、`**加粗**`、`` `代码` `` 与段落空行。
 */
@Composable
fun SimpleMarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
) {
    val blocks = remember(markdown) { parseSimpleMarkdown(markdown) }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        for (block in blocks) {
            when (block) {
                MdBlock.Blank -> Spacer(modifier = Modifier.height(4.dp))
                is MdBlock.Heading -> Text(
                    text = parseInlineMarkdown(block.text),
                    style = style.copy(fontWeight = FontWeight.SemiBold),
                    color = color
                )
                is MdBlock.Bullet -> Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "•",
                        style = style.copy(fontWeight = FontWeight.Bold),
                        color = color,
                        modifier = Modifier.padding(end = 6.dp)
                    )
                    Text(
                        text = parseInlineMarkdown(block.text),
                        style = style,
                        color = color,
                        modifier = Modifier.weight(1f)
                    )
                }
                is MdBlock.Paragraph -> Text(
                    text = parseInlineMarkdown(block.text),
                    style = style,
                    color = color
                )
            }
        }
    }
}
