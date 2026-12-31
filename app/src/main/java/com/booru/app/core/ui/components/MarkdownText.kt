package com.booru.app.core.ui.components

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.booru.app.core.i18n.Strings
import com.booru.app.core.ui.theme.ShapeTokens
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private val HorizontalRuleRegex = Regex("^(?:-{3,}|\\*{3,}|_{3,})$")
private val HeaderRegex = Regex("^(#{1,6})\\s+(.*?)(?:\\s+#+)?$")

private sealed interface MarkdownBlock {
    data class Code(val content: String) : MarkdownBlock
    data object Blank : MarkdownBlock
    data object Rule : MarkdownBlock
    data class Header(val level: Int, val text: AnnotatedString) : MarkdownBlock
    data class Bullet(val indentLevel: Int, val text: AnnotatedString) : MarkdownBlock
    data class Paragraph(val text: AnnotatedString) : MarkdownBlock
}

@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val showMessage = LocalShowMessage.current
    val lang = LocalAppLanguage.current
    val linkColor = MaterialTheme.colorScheme.primary
    val linkListener = remember(context, showMessage, lang) {
        LinkInteractionListener { annotation ->
            val url = (annotation as? LinkAnnotation.Url)?.url ?: return@LinkInteractionListener
            val opened = runCatching {
                val intent = Intent(Intent.ACTION_VIEW, url.toUri())
                    .addCategory(Intent.CATEGORY_BROWSABLE)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            }.isSuccess
            if (!opened) {
                showMessage(com.booru.app.core.i18n.Strings.noBrowserFound(lang))
            }
        }
    }

    val blocks = remember(markdown, linkColor, linkListener) {
        val result = mutableListOf<MarkdownBlock>()
        var inCodeBlock = false
        val codeBlockLines = mutableListOf<String>()
        for (rawLine in markdown.lines()) {
            val line = rawLine.trimEnd()
            val fenceTrimmed = line.trim()
            if (!inCodeBlock && fenceTrimmed.length >= 6 && fenceTrimmed.startsWith("```") && fenceTrimmed.endsWith("```")) {
                result.add(MarkdownBlock.Code(fenceTrimmed.substring(3, fenceTrimmed.length - 3)))
                continue
            }
            if (fenceTrimmed.startsWith("```")) {
                if (inCodeBlock) {
                    result.add(MarkdownBlock.Code(codeBlockLines.joinToString("\n")))
                    codeBlockLines.clear()
                    inCodeBlock = false
                } else {
                    inCodeBlock = true
                }
                continue
            }
            if (inCodeBlock) {
                codeBlockLines.add(line)
                continue
            }
            val trimmed = line.trim()
            when {
                trimmed.isEmpty() -> result.add(MarkdownBlock.Blank)
                trimmed.matches(HorizontalRuleRegex) -> result.add(MarkdownBlock.Rule)
                trimmed.startsWith("#") -> {
                    val headerMatch = HeaderRegex.matchEntire(trimmed)
                    if (headerMatch != null) {
                        val level = headerMatch.groupValues[1].length
                        val headerText = headerMatch.groupValues[2].trim()
                        result.add(MarkdownBlock.Header(level, parseInlineMarkdown(headerText, linkColor, linkListener)))
                    } else {
                        result.add(MarkdownBlock.Paragraph(parseInlineMarkdown(trimmed, linkColor, linkListener)))
                    }
                }
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    val indentSpaces = rawLine.takeWhile { it == ' ' }.length
                    val indentLevel = (indentSpaces / 2).coerceIn(0, 4)
                    val content = trimmed.substring(2)
                    result.add(MarkdownBlock.Bullet(indentLevel, parseInlineMarkdown(content, linkColor, linkListener)))
                }
                else -> result.add(MarkdownBlock.Paragraph(parseInlineMarkdown(trimmed, linkColor, linkListener)))
            }
        }
        if (inCodeBlock && codeBlockLines.isNotEmpty()) {
            result.add(MarkdownBlock.Code(codeBlockLines.joinToString("\n")))
        }
        result
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        for (block in blocks) {
            when (block) {
                is MarkdownBlock.Code -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ShapeTokens.Small)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .padding(8.dp)
                    ) {
                        Text(
                            text = block.content,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                MarkdownBlock.Blank -> Spacer(Modifier.height(2.dp))
                MarkdownBlock.Rule -> {
                    HorizontalDivider(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        thickness = 1.dp
                    )
                }
                is MarkdownBlock.Header -> {
                    when (block.level) {
                        1 -> MarkdownInlineText(
                            annotatedString = block.text,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                            color = MaterialTheme.colorScheme.primary
                        )
                        2 -> MarkdownInlineText(
                            annotatedString = block.text,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                            color = MaterialTheme.colorScheme.primary
                        )
                        else -> MarkdownInlineText(
                            annotatedString = block.text,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                is MarkdownBlock.Bullet -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (block.indentLevel * 12).dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = if (block.indentLevel > 0) "◦" else "•",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                        MarkdownInlineText(
                            annotatedString = block.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                is MarkdownBlock.Paragraph -> {
                    MarkdownInlineText(
                        annotatedString = block.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun MarkdownInlineText(
    annotatedString: AnnotatedString,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified
) {
    Text(
        text = annotatedString,
        style = style,
        color = color,
        modifier = modifier
    )
}

private fun parseInlineMarkdown(
    text: String,
    linkColor: Color,
    linkListener: LinkInteractionListener? = null
): AnnotatedString {
    return buildAnnotatedString {
        var i = 0
        while (i < text.length) {
            if (text.startsWith("**", i)) {
                val end = text.indexOf("**", i + 2)
                if (end != -1) {
                    val boldText = text.substring(i + 2, end)
                    val startIdx = length
                    append(boldText)
                    addStyle(SpanStyle(fontWeight = FontWeight.Bold), startIdx, length)
                    i = end + 2
                    continue
                }
            }
            if (text.startsWith("`", i)) {
                val end = text.indexOf("`", i + 1)
                if (end != -1) {
                    val codeText = text.substring(i + 1, end)
                    val startIdx = length
                    append(codeText)
                    addStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Medium
                        ),
                        startIdx,
                        length
                    )
                    i = end + 1
                    continue
                }
            }
            if (text.startsWith("*", i) && !text.startsWith("**", i)) {
                val end = text.indexOf("*", i + 1)
                if (end != -1) {
                    val italicText = text.substring(i + 1, end)
                    val startIdx = length
                    append(italicText)
                    addStyle(SpanStyle(fontStyle = FontStyle.Italic), startIdx, length)
                    i = end + 1
                    continue
                }
            }
            if (text.startsWith("[", i)) {
                val linkTextEnd = text.indexOf("]", i + 1)
                val urlStart = if (linkTextEnd != -1 && linkTextEnd + 1 < text.length && text[linkTextEnd + 1] == '(') linkTextEnd + 1 else -1
                var urlEnd = -1
                if (urlStart != -1) {
                    var depth = 0
                    var j = urlStart + 1
                    while (j < text.length) {
                        when (text[j]) {
                            '(' -> depth++
                            ')' -> {
                                if (depth == 0) {
                                    urlEnd = j
                                    break
                                }
                                depth--
                            }
                        }
                        j++
                    }
                }
                if (linkTextEnd != -1 && urlEnd != -1) {
                    val linkTitle = text.substring(i + 1, linkTextEnd)
                    val rawUrl = text.substring(urlStart + 1, urlEnd).trim()
                    val startIdx = length
                    append(linkTitle)
                    val parsedUrl = rawUrl.toHttpUrlOrNull()
                    if (parsedUrl != null && (parsedUrl.scheme == "https" || parsedUrl.scheme == "http")) {
                        addLink(
                            LinkAnnotation.Url(
                                url = parsedUrl.toString(),
                                styles = TextLinkStyles(
                                    style = SpanStyle(
                                        color = linkColor,
                                        textDecoration = TextDecoration.Underline
                                    )
                                ),
                                linkInteractionListener = linkListener
                            ),
                            startIdx,
                            length
                        )
                    }
                    i = urlEnd + 1
                    continue
                }
            }
            append(text[i])
            i++
        }
    }
}
