package com.example

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import com.example.data.engine.*
import com.example.data.gemini.WebSourceChip
import com.example.ui.components.SparkActivityPresentationBuilder
import com.example.ui.screens.main.ChatMessage
import com.example.ui.screens.main.linkNumberedSources
import com.example.ui.screens.main.parseInlineSpans
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkEvidenceTest {
    private fun event(action: String, status: ExecutionStatus, url: String, stage: String) = ActivityEvent(
        conversationId = "conversation", researchTaskId = "task", agentName = "BrowserAgent",
        toolName = "browser_inspect", status = status, operation = action,
        metadata = mapOf("url" to url, "title" to "Android guide", "stage" to stage)
    )

    @Test fun inspectedPageSearchOnlyAndProviderLinksKeepTheirIndexSnippetAndSource() {
        val url = "https://developer.android.com/guide"
        val page = BrowserAgent().parseHtmlMetadataAndContent(
            "<html><head><title>Android guide</title></head><body>Learn the lifecycle of an Android activity in this guide.</body></html>",
            url, url, "developer.android.com", 200)
        assertTrue(page.inspectionSucceeded)
        val candidates = listOf(
            NormalizedSearchResult("Challenge", "https://example.org/captcha", "captcha", "example.org"),
            NormalizedSearchResult("Guide", "$url?utm_source=extra", "tracking duplicate", "mismatched.org"),
            NormalizedSearchResult("हिंदी में पढ़ें", "https://developer.android.com/guide/topics", "गतिविधि का जीवनचक्र", "other.org"))
        val citations = CitationManager.buildCitations(candidates,
            listOf(page, page.copy(finalUrl = "https://example.net/not-opened", inspectionSucceeded = false)),
            listOf(WebSourceChip("Kotlin", "https://kotlinlang.org/docs/home.html", "wrong.org")))
        assertEquals(listOf(1,2,3),citations.map { it.index })
        assertEquals(listOf(true,false,false),citations.map { it.pageRead })
        assertEquals(listOf("developer.android.com","developer.android.com","kotlinlang.org"),citations.map { it.domain })
        val chips = CitationManager.toWebSourceChips(citations)
        val summary = ActivityHumanizer.buildSummary(
            events = listOf(event("Read", ExecutionStatus.COMPLETED,url,"page_read")),
            sources = chips.map { SourceDomainChip(it.uri,it.title,it.domain,it.snippet,it.pageRead) },
            isStreaming = false, hasAnswerStarted = true
        ).copy(elapsedMs = 6400)
        assertTrue(summary.steps.any { it.primaryText == "Read 1 page" })
        val restored = ActivityHumanizer.parseCompactSummaryFromJson(ActivityHumanizer.serializeCompactSummaryToJson(summary))!!
        assertEquals(6400L,restored.elapsedMs)
        assertEquals(chips.map { it.uri },restored.sources.map { it.url })
        assertEquals("गतिविधि का जीवनचक्र",restored.sources[1].snippet)
        assertEquals(listOf(true,false,false),restored.sources.map { it.pageRead })
    }

    @Test fun noSyntheticMilestonesStoppedDoesNotCompleteAnInProgressReadAndUnsafeTargetsAreRejected() {
        val msg = ChatMessage(isUser = false, text = "Answer", groundingSources = listOf(
            WebSourceChip("Secret", "file:///data/data/secret", "public.example"),
            WebSourceChip("Kotlin", "https://kotlinlang.org/docs", "other.example")
        ))
        val ui = SparkActivityPresentationBuilder.build(msg,-1)
        assertTrue(ui.steps.isEmpty())
        assertFalse(ui.durationKnown)
        assertEquals("kotlinlang.org",ui.sources.single().domain)
        assertFalse(ui.sources.single().pageRead)
        val pending = event("Reading", ExecutionStatus.RUNNING,"https://developer.android.com/","opening_started")
        val failed = event("Not available", ExecutionStatus.FAILED,"https://example.net/","failed")
        val stopped = SparkActivityPresentationBuilder.build(msg.copy(
            status = "interrupted",activityEvents = listOf(pending,failed)),4000)
        assertFalse(stopped.steps.any { it.isCompleted || it.isActive })
        assertEquals(1,stopped.unavailable)
        assertEquals("Stopped after 4s",stopped.collapsedSummaryLabel)
        val done = pending.copy(status = ExecutionStatus.COMPLETED, metadata = pending.metadata + ("stage" to "page_read"))
        val live = SparkActivityPresentationBuilder.build(msg.copy(isStreaming = true,groundingSources = emptyList(),
            activityEvents = listOf(done)),300)
        assertTrue(live.sources.single().pageRead)
        assertEquals("developer.android.com",live.sources.single().domain)
    }

    @Test fun citationBindingsStayLocalAndOnlyRealNumericReferencesBecomeLinks() {
        val text = "उदाहरण [1], English [2], unknown [97], " + '\u0060' + "arr[1]" + '\u0060'
        val spans = parseInlineSpans(text,Color.Black,true)
        var first = 0
        var second = 0
        val row = linkNumberedSources(spans, setOf(1,2), Color.Black) { first = it }
        val other = linkNumberedSources(spans, setOf(1), Color.Black) { second = it }
        assertTrue(spans.getLinkAnnotations(0,spans.length).isEmpty())
        assertEquals(2,row.getLinkAnnotations(0,row.length).size)
        assertEquals(1,other.getLinkAnnotations(0,other.length).size)
        val link = row.getLinkAnnotations(0,row.length).last().item as LinkAnnotation.Clickable
        link.linkInteractionListener!!.onClick(link)
        assertEquals(2,first)
        assertEquals(0,second)
    }
}
