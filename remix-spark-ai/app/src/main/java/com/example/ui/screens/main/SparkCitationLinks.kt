package com.example.ui.screens.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.example.data.chat.output.CleanedSparkSource
import com.example.data.engine.SandboxSecurityValidator
import com.example.ui.theme.SparkStyle

internal const val NUMBERED_SOURCE = "spark.numbered.source"

private class CitationTargets(val valid: Set<Int>, val select: (Int) -> Unit)
private val LocalCitations = compositionLocalOf<CitationTargets?> { null }

@Composable
internal fun SparkCitations(
    sources: List<CleanedSparkSource>,
    onSelect: ((Int?) -> Unit)?,
    content: @Composable () -> Unit
) {
    if (sources.isEmpty() || onSelect == null) {
        content()
        return
    }
    val current = rememberUpdatedState(onSelect)
    val targets = remember(sources) {
        val safe = sources.asSequence().filter { SandboxSecurityValidator.validateExternalUrl(it.url).isSafe }
            .map { it.index }.toSet()
        CitationTargets(safe) { current.value(it) }
    }
    CompositionLocalProvider(LocalCitations provides targets, content = content)
}

/** Add click handlers after reading from the global text cache. A handler never outlives its row. */
@Composable
internal fun bindCitations(parsed: AnnotatedString, light: Boolean): AnnotatedString {
    val targets = LocalCitations.current ?: return parsed
    return remember(parsed, light, targets) {
        linkNumberedSources(parsed, targets.valid, if (light) SparkStyle.CoralText else SparkStyle.Apricot, targets.select)
    }
}

internal fun linkNumberedSources(
    parsed: AnnotatedString,
    valid: Set<Int>,
    tint: Color,
    select: (Int) -> Unit
): AnnotatedString {
    val citations = parsed.getStringAnnotations(NUMBERED_SOURCE, 0, parsed.length)
    if (citations.isEmpty()) return parsed
    return buildAnnotatedString {
        append(parsed)
        val style = TextLinkStyles(style = SpanStyle(
            color = tint, fontWeight = FontWeight.SemiBold, textDecoration = TextDecoration.Underline
        ))
        for (range in citations) {
            val index = range.item.toIntOrNull() ?: continue
            if (index in valid) {
                val action = LinkAnnotation.Clickable("source-$index", styles = style) { select(index) }
                addLink(action, range.start, range.end)
            }
        }
    }
}
