package com.example.data.chat.output

import com.example.ui.screens.main.output.injectStrictCspIntoHtml
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkChatOutputV1Test {

    @Test
    fun `streaming unclosed spark-block emits typed StreamingSkeleton instead of raw JSON`() {
        val raw = """
            Here is your breakdown:
            <spark-block type="chart">
            {"chart_type": "line", "title": "Price Trend", "x": ["Jan"
        """.trimIndent()

        val segments = SparkBlockParser.parse(raw, isStreaming = true)
        assertEquals(2, segments.size)
        assertTrue(segments[0] is SparkContentSegment.Markdown)
        val skeleton = segments[1] as? SparkContentSegment.StreamingSkeleton
        assertNotNull(skeleton)
        assertEquals(SparkBlockType.CHART, skeleton!!.type)
    }

    @Test
    fun `valid chart, ask, fork, compare, filetree, images, and ui blocks parse cleanly`() {
        val raw = """
            <spark-block type="chart">
            {"chart_type":"line","title":"Price","unit":"INR","x":["Jan","Feb"],"series":[{"name":"A","values":[100000,120000]}]}
            </spark-block>
            <spark-block type="ask">
            {"id":"q1","title":"Pick","questions":[{"id":"b","label":"Budget","type":"single","required":true,"options":[{"label":"1L","value":"1l"}]}]}
            </spark-block>
            <spark-block type="fork">
            {"id":"f1","title":"Next","options":[{"id":"o1","title":"Deals","summary":"Best deals"},{"id":"o2","title":"Specs","summary":"Full specs"}]}
            </spark-block>
            <spark-block type="compare">
            {"title":"Compare","items":[{"name":"A"},{"name":"B"}],"rows":[{"label":"RAM","values":["16GB","32GB"]}]}
            </spark-block>
            <spark-block type="filetree">
            {"title":"Files","phases":[{"name":"Phase 1","files":[{"path":"src/Main.kt","badge":"NEW"}]}]}
            </spark-block>
            <spark-block type="images">
            {"layout":"pair","items":[{"query":"gaming laptop"},{"query":"minimal desk"}]}
            </spark-block>
            <spark-block type="ui">
            {"title":"Card","html":"<!doctype html><html><head></head><body><div>Hi</div></body></html>"}
            </spark-block>
        """.trimIndent()

        val rendered = SparkBlockParser.parse(raw, isStreaming = false)
            .filterIsInstance<SparkContentSegment.RenderedBlock>()
        assertEquals(7, rendered.size)
        assertTrue(rendered[0].payload is SparkChartPayload)
        assertTrue(rendered[1].payload is SparkAskPayload)
        assertTrue(rendered[2].payload is SparkForkPayload)
        assertTrue(rendered[3].payload is SparkComparePayload)
        assertTrue(rendered[4].payload is SparkFileTreePayload)
        assertTrue(rendered[5].payload is SparkImagesPayload)
        assertTrue(rendered[6].payload is SparkUiPreviewPayload)
    }

    @Test
    fun `malformed JSON and oversized 60KB UI payload degrade gracefully to MalformedBlock`() {
        val brokenJson = """<spark-block type="chart">{broken json</spark-block>"""
        val brokenSegments = SparkBlockParser.parse(brokenJson, isStreaming = false)
        assertEquals(1, brokenSegments.size)
        assertTrue(brokenSegments[0] is SparkContentSegment.MalformedBlock)

        val hugeHtml = "<div>" + "a".repeat(65 * 1024) + "</div>"
        val oversizedUi = """<spark-block type="ui">{"title":"Big","html":"$hugeHtml"}</spark-block>"""
        val oversizedSegments = SparkBlockParser.parse(oversizedUi, isStreaming = false)
        assertEquals(1, oversizedSegments.size)
        assertTrue(oversizedSegments[0] is SparkContentSegment.MalformedBlock)
    }

    @Test
    fun `stripBlocksForTts skips raw JSON and speaks crisp summaries`() {
        val raw = """
            Intro line.
            <spark-block type="chart">
            {"chart_type":"bar","title":"Laptop Sales","x":["Q1","Q2"],"series":[{"name":"S","values":[10,20]}]}
            </spark-block>
        """.trimIndent()
        val spoken = SparkBlockParser.stripBlocksForTts(raw)
        assertTrue(spoken.contains("Intro line."))
        assertTrue(spoken.contains("Chart: Laptop Sales"))
        assertFalse(spoken.contains("chart_type"))
    }

    @Test
    fun `SparkChartMath computes delta accurately and formats Indian Lakh and Crore`() {
        val delta = SparkChartMath.computeDelta(listOf(100_000.0, 125_000.0), unit = "INR")
        assertNotNull(delta)
        assertTrue(delta!!.isPositive)
        assertEquals("+25.0%", delta.formattedBadge)

        assertEquals("₹1.5L", SparkChartMath.formatValue(150_000.0, "INR"))
        assertEquals("₹2.4Cr", SparkChartMath.formatValue(24_000_000.0, "INR"))
        assertEquals("$1.2M", SparkChartMath.formatValue(1_200_000.0, "USD"))
        assertEquals("12K", SparkChartMath.formatValue(12_000.0, ""))
    }

    @Test
    fun `SparkSourceFilter removes captcha junk, dedupes utm URLs, classifies domains, and never emits 0 steps`() {
        val cleaned = SparkSourceFilter.cleanAndDedupe(
            listOf(
                RawSourceInput("Please click the green human to continue", "https://spam.example.com/page"),
                RawSourceInput("403 Forbidden", "https://blocked.example.com/x"),
                RawSourceInput("Compose Guide", "https://www.developer.android.com/compose?utm_source=twitter"),
                RawSourceInput("Compose Guide Duplicate", "https://developer.android.com/compose?utm_medium=cpc"),
                RawSourceInput("RTX Benchmark", "https://www.reuters.com/tech/gpu-test")
            )
        )

        assertEquals(2, cleaned.size)
        assertEquals(SparkSourceCategory.OFFICIAL, cleaned[0].category)
        assertEquals(SparkSourceCategory.NEWS, cleaned[1].category)
        assertTrue(cleaned[0].faviconUrl.contains("developer.android.com"))

        val (title, subtitle) = SparkSourceFilter.buildToolStateActivityTitle(
            isRunning = false,
            sourceCount = 2,
            stepCount = 0,
            usedWebSearch = true
        )
        assertEquals("Searched the web · 2 sources", title)
        assertNull(subtitle)
    }

    @Test
    fun `SparkStructuredReplyCodec round-trips and strips hidden wire tags for user bubbles`() {
        val (visible, wire) = SparkStructuredReplyCodec.buildAskReply(
            askId = "laptop_pick",
            answers = mapOf("budget" to "1L-1.35L")
        )
        assertTrue(wire.contains("[ask_answer id=laptop_pick"))
        val stripped = SparkStructuredReplyCodec.stripHiddenTagsForDisplay(wire)
        assertEquals(visible, stripped)
        assertFalse(stripped.contains("[ask_answer"))
    }

    @Test
    fun `injectStrictCspIntoHtml injects default-src none CSP meta inside head`() {
        val html = "<!doctype html><html><head><title>Demo</title></head><body><h1>Hi</h1></body></html>"
        val hardened = injectStrictCspIntoHtml(html, isDark = true)
        assertTrue(hardened.contains("Content-Security-Policy"))
        assertTrue(hardened.contains("default-src 'none'"))
        val headIdx = hardened.indexOf("<head>", ignoreCase = true)
        val cspIdx = hardened.indexOf("Content-Security-Policy")
        val titleIdx = hardened.indexOf("<title>")
        assertTrue(cspIdx in (headIdx + 1) until titleIdx)
    }

    @Test
    fun `parses exact Output Protocol v1 section 10 examples and emits option= wire tag`() {
        val raw = """
            <spark-block type="ask">{"title":"Pehle 2 chhoti baatein","questions":[{"id":"platform","label":"Platform","type":"single","options":[{"id":"kotlin","label":"Android (Kotlin/XML)","recommended":true},{"id":"compose","label":"Jetpack Compose"},{"id":"flutter","label":"Flutter"}],"allow_other":true,"required":true},{"id":"theme","label":"Theme","type":"single","options":[{"id":"light","label":"Light"},{"id":"dark","label":"Dark"},{"id":"both","label":"Both","recommended":true}]}],"submit_label":"Continue","skip_label":"Skip — Spark decide kare"}</spark-block>
            <spark-block type="chart">{"type":"line","title":"User growth","subtitle":"Sample data","x":{"label":"Month","kind":"category"},"y":{"label":"Active users","min":0},"series":[{"name":"Active users","points":[["Jan",12000],["Feb",15000],["Mar",19000]]}],"highlight":"last","sample":true}</spark-block>
            <spark-block type="images">{"layout":"mosaic","items":[{"query":"iOS liquid glass control center","intent":"ui_reference","caption":"Control Center"},{"query":"iOS glass home screen widgets","intent":"ui_reference"}]}</spark-block>
            <spark-block type="fork">{"question":"Aap kya chahte hain?","options":[{"id":"chart","title":"Chart (data graph)","meaning":"Numbers ka line/bar graph","preview":"Growth ka sample line chart"},{"id":"chat","title":"Chat (messaging UI)","meaning":"Messages wali app screen"}],"allow_both":true,"allow_other":true}</spark-block>
            <spark-block type="compare">{"title":"Compose vs XML","items":[{"name":"Compose","image_query":"jetpack compose logo"},{"name":"XML"}],"groups":[{"title":"DX","rows":[{"label":"Boilerplate","values":["Low","High"],"winner":0}]}],"verdict":"Pick Compose for new screens."}</spark-block>
            <spark-block type="filetree">{"root":"SparkApp/","nodes":[{"path":"app/ui/ChatScreen.kt","kind":"new","note":"Main chat UI","phase":"Phase 1"}]}</spark-block>
        """.trimIndent()

        val rendered = SparkBlockParser.parse(raw, isStreaming = false)
            .filterIsInstance<SparkContentSegment.RenderedBlock>()
        assertEquals(6, rendered.size)

        val ask = rendered[0].payload as SparkAskPayload
        assertEquals("Android (Kotlin/XML)", ask.groups[0].recommended)
        assertEquals("platform", ask.groups[0].key)

        val chart = rendered[1].payload as SparkChartPayload
        assertEquals(listOf("Jan", "Feb", "Mar"), chart.labels)
        assertEquals(listOf(12000.0, 15000.0, 19000.0), chart.series[0].values)
        assertEquals("Month", chart.xLabel)
        assertTrue(chart.isSampleData)

        val fork = rendered[3].payload as SparkForkPayload
        assertEquals("Aap kya chahte hain?", fork.title)
        assertEquals("Numbers ka line/bar graph", fork.options[0].summary)

        val compare = rendered[4].payload as SparkComparePayload
        assertEquals("jetpack compose logo", compare.items[0].imageQuery)
        assertEquals("DX", compare.rows[0].category)
        assertEquals(0, compare.rows[0].winnerIndex)

        val tree = rendered[5].payload as SparkFileTreePayload
        assertEquals("SparkApp/", tree.title)
        assertEquals(FileChangeAction.NEW, tree.phases[0].items[0].action)

        val (_, forkWire) = SparkStructuredReplyCodec.buildForkReply("f1", "Chart", "chart")
        assertTrue(forkWire.contains("[fork_choice id=f1 option=chart]"))
    }
}
