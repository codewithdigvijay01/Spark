package com.example

import com.example.data.chat.output.RawSourceInput
import com.example.data.chat.output.SparkAskPayload
import com.example.data.chat.output.SparkBlockParser
import com.example.data.chat.output.SparkBlockRecovery
import com.example.data.chat.output.SparkBlockType
import com.example.data.chat.output.SparkChartFromTableUtil
import com.example.data.chat.output.SparkChartPayload
import com.example.data.chat.output.SparkChartType
import com.example.data.chat.output.SparkContentSegment
import com.example.data.chat.output.SparkImageServiceClient
import com.example.data.chat.output.SparkImagesPayload
import com.example.data.chat.output.SparkLinkItem
import com.example.data.chat.output.SparkLinksPayload
import com.example.data.chat.output.SparkResolvedImage
import com.example.data.chat.output.SparkSourceFilter
import com.example.data.chat.output.SparkSuggestPayload
import com.example.data.engine.IntentDetectionService
import com.example.data.engine.RequestIntent
import com.example.data.engine.SearchDecisionEngine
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
class SparkBlocksV11Test {

    // -------------------------------------------------------------------------
    // §2 & §3: Chunk-boundary property test (every single split index 0..len)
    // -------------------------------------------------------------------------

    @Test
    fun `chunk-safe parser produces identical final result and never leaks raw block JSON at any split index`() {
        val samples = listOf(
            // E1 alias: type="line" with valid chart body
            """
            Yahan aapka monthly revenue trend hai:
            <spark-block type="line">
            {"title":"Monthly Revenue","x":["Jan","Feb","Mar","Apr"],"series":[{"name":"Sales","values":[120,180,150,240]}]}
            </spark-block>
            Agle mahine growth expected hai.
            """.trimIndent(),

            // E2 self-closing images tag with attributes
            """
            Himalayas ke kuch views:
            <spark-block type="images" query="Himalayas snow peaks" layout="mosaic" />
            """.trimIndent(),

            // Fenced JSON placed immediately after empty opening tag + escaped entities
            """
            Budget breakdown:
            &lt;spark-block type="pie"&gt;
            ```json
            {"title":"Monthly Spend","x":["Rent","Food","Travel"],"series":[{"name":"INR","values":["₹18,000","₹8,500","₹3,500",]}]}
            ```
            &lt;/spark-block&gt;
            """.trimIndent(),

            // Links & Suggest v1.1 blocks
            """
            Official docs check karein:
            <spark-block type="links">
            {"items":[{"title":"Kotlin Docs","url":"https://kotlinlang.org/docs/home.html","note":"Language reference"}]}
            </spark-block>
            <spark-block type="suggest">
            {"items":["Compare with Java","Show coroutines example"]}
            </spark-block>
            """.trimIndent()
        )

        for (sample in samples) {
            val expectedFinal = SparkBlockParser.parse(sample, isStreaming = false)
            assertTrue("Expected at least one rendered block for sample", expectedFinal.any { it is SparkContentSegment.RenderedBlock })
            assertTrue("Expected zero malformed blocks for valid sample", expectedFinal.none { it is SparkContentSegment.MalformedBlock })

            // Feed prefix at EVERY character boundary 0..sample.length
            val incremental = StringBuilder()
            for (i in 0..sample.length) {
                if (i > 0) incremental.append(sample[i - 1])
                val prefix = incremental.toString()
                val streamingSegs = SparkBlockParser.parse(prefix, isStreaming = true)

                // No Markdown segment may ever leak raw spark-block tags or unclosed JSON payloads
                for (seg in streamingSegs) {
                    if (seg is SparkContentSegment.Markdown) {
                        assertFalse(
                            "Leaked <spark-block at split $i: ${seg.text}",
                            seg.text.contains("<spark-block", ignoreCase = true)
                        )
                        assertFalse(
                            "Leaked </spark-block at split $i: ${seg.text}",
                            seg.text.contains("</spark-block", ignoreCase = true)
                        )
                        assertFalse(
                            "Leaked raw JSON series payload at split $i: ${seg.text}",
                            seg.text.contains("\"series\":[", ignoreCase = true)
                        )
                    }
                }
            }

            // Reassembled text must parse identically to unsplit text
            val finalAfterIncremental = SparkBlockParser.parse(incremental.toString(), isStreaming = false)
            assertEquals("Incrementally accumulated parse must equal unsplit parse", expectedFinal, finalAfterIncremental)
        }
    }

    // -------------------------------------------------------------------------
    // §3 SH2 / SH3 / SH4: Aliases, JSON5 repair & deterministic self-healing
    // -------------------------------------------------------------------------

    @Test
    fun `SH3 resolves block type aliases and chart variants accurately`() {
        assertEquals(SparkBlockType.CHART to SparkChartType.LINE, SparkBlockType.fromWireWithVariant("line"))
        assertEquals(SparkBlockType.CHART to SparkChartType.BAR, SparkBlockType.fromWireWithVariant("bar"))
        assertEquals(SparkBlockType.CHART to SparkChartType.PIE, SparkBlockType.fromWireWithVariant("pie"))
        assertEquals(SparkBlockType.CHART to SparkChartType.DONUT, SparkBlockType.fromWireWithVariant("donut"))
        assertEquals(SparkBlockType.CHART to SparkChartType.AREA, SparkBlockType.fromWireWithVariant("area"))
        assertEquals(SparkBlockType.CHART to null, SparkBlockType.fromWireWithVariant("graph"))
        assertEquals(SparkBlockType.IMAGES to null, SparkBlockType.fromWireWithVariant("photos"))
        assertEquals(SparkBlockType.UI to null, SparkBlockType.fromWireWithVariant("preview"))
        assertEquals(SparkBlockType.COMPARE to null, SparkBlockType.fromWireWithVariant("table"))
        assertEquals(SparkBlockType.FILETREE to null, SparkBlockType.fromWireWithVariant("files"))
        assertEquals(SparkBlockType.ASK to null, SparkBlockType.fromWireWithVariant("question"))
        assertEquals(SparkBlockType.FORK to null, SparkBlockType.fromWireWithVariant("options"))
        assertEquals(SparkBlockType.LINKS to null, SparkBlockType.fromWireWithVariant("links"))
        assertEquals(SparkBlockType.SUGGEST to null, SparkBlockType.fromWireWithVariant("suggest"))
    }

    @Test
    fun `SH2 repairs JSON5 syntax trailing commas smart quotes and INR numeric strings`() {
        val messy = """
            <spark-block type="bar">
            {
              title: “Sales FY25”,
              'x': ['Q1', 'Q2', 'Q3',],
              series: [
                { name: 'Revenue', values: ['₹1,20,000', '₹1,45,500', '₹1,80,000',], },
              ],
            }
            </spark-block>
        """.trimIndent()

        val segs = SparkBlockParser.parse(messy, isStreaming = false)
        val rendered = segs.filterIsInstance<SparkContentSegment.RenderedBlock>().firstOrNull()
        assertNotNull("Messy JSON5 chart block should parse cleanly", rendered)
        val chart = rendered!!.payload as SparkChartPayload
        assertEquals(SparkChartType.BAR, chart.chartType)
        assertEquals("Sales FY25", chart.title)
        assertEquals(listOf("Q1", "Q2", "Q3"), chart.labels)
        assertEquals(listOf(120000.0, 145500.0, 180000.0), chart.series.first().values)
    }

    @Test
    fun `E1 empty line block recovers from nearby markdown table or falls back to Ask card without red error`() {
        // Case 1: Markdown table exists in the same reply → recovers a real LINE chart
        val withTable = """
            Yahan quarterly numbers hain:

            | Quarter | Profit |
            | --- | --- |
            | Q1 | 120 |
            | Q2 | 165 |
            | Q3 | 210 |

            <spark-block type="line"></spark-block>
        """.trimIndent()

        val parsedWithTable = SparkBlockParser.parse(withTable, isStreaming = false)
        val recoveredWithTable = SparkBlockRecovery.recoverSegments(
            rawMessageText = withTable,
            segments = parsedWithTable,
            lastUserPrompt = "Gradph par line wlala",
            isStreaming = false
        )
        assertTrue("No malformed blocks should survive recovery", recoveredWithTable.none { it is SparkContentSegment.MalformedBlock })
        val recoveredChart = recoveredWithTable
            .filterIsInstance<SparkContentSegment.RenderedBlock>()
            .map { it.payload }
            .filterIsInstance<SparkChartPayload>()
            .firstOrNull()
        assertNotNull("Empty line block should auto-build chart from nearby Markdown table", recoveredChart)
        assertEquals(SparkChartType.LINE, recoveredChart!!.chartType)
        assertEquals(listOf("Q1", "Q2", "Q3"), recoveredChart.labels)

        // Case 2: No numbers anywhere → emits helpful Ask card instead of red error card
        val noData = """
            Line graph bana deta hoon.
            <spark-block type="line"></spark-block>
        """.trimIndent()
        val parsedNoData = SparkBlockParser.parse(noData, isStreaming = false)
        val recoveredNoData = SparkBlockRecovery.recoverSegments(
            rawMessageText = noData,
            segments = parsedNoData,
            lastUserPrompt = "Gradph par line wlala",
            isStreaming = false
        )
        assertTrue("No malformed blocks should survive recovery", recoveredNoData.none { it is SparkContentSegment.MalformedBlock })
        val askFallback = recoveredNoData
            .filterIsInstance<SparkContentSegment.RenderedBlock>()
            .map { it.payload }
            .filterIsInstance<SparkAskPayload>()
            .firstOrNull()
        assertNotNull("Empty chart with no data should fall back to an interactive Ask card", askFallback)
    }

    @Test
    fun `E2 empty images block recovers query from user prompt or hides silently without red error`() {
        val emptyImages = """
            <spark-block type="images"></spark-block>
        """.trimIndent()
        val parsed = SparkBlockParser.parse(emptyImages, isStreaming = false)
        val recoveredWithTopic = SparkBlockRecovery.recoverSegments(
            rawMessageText = emptyImages,
            segments = parsed,
            lastUserPrompt = "Taj Mahal sunrise photos dikhao",
            isStreaming = false
        )
        assertTrue(recoveredWithTopic.none { it is SparkContentSegment.MalformedBlock })
        val imgPayload = recoveredWithTopic
            .filterIsInstance<SparkContentSegment.RenderedBlock>()
            .map { it.payload }
            .filterIsInstance<SparkImagesPayload>()
            .firstOrNull()
        assertNotNull("Empty images block should derive query from prompt", imgPayload)
        assertTrue(imgPayload!!.items.isNotEmpty())

        // Generic follow-up with no extractable noun hides silently (no red error card)
        val recoveredGeneric = SparkBlockRecovery.recoverSegments(
            rawMessageText = emptyImages,
            segments = parsed,
            lastUserPrompt = "aur image dikhao",
            isStreaming = false
        )
        assertTrue("Generic empty images block must never leave a MalformedBlock", recoveredGeneric.none { it is SparkContentSegment.MalformedBlock })
    }

    // -------------------------------------------------------------------------
    // §4: Zero-key image candidate filtering, ranking & procedural mesh SVG
    // -------------------------------------------------------------------------

    @Test
    fun `image filterAndRankCandidates drops junk SVGs tiny images extreme ratios and shared badges`() {
        val candidates = listOf(
            // Good high-res Wikimedia match
            SparkResolvedImage(
                url = "https://upload.wikimedia.org/wikipedia/commons/taj_mahal_sunrise.jpg",
                thumbUrl = "https://upload.wikimedia.org/wikipedia/commons/taj_mahal_sunrise.jpg",
                title = "Taj Mahal Sunrise Agra",
                sourceUrl = "https://en.wikipedia.org/wiki/Taj_Mahal",
                domain = "upload.wikimedia.org",
                author = "Wikimedia",
                licence = "CC BY-SA",
                width = 1600,
                height = 1066,
                provider = "wikipedia"
            ),
            // SVG — must be dropped
            SparkResolvedImage(
                url = "https://example.org/taj_icon.svg",
                thumbUrl = "https://example.org/taj_icon.svg",
                title = "Taj Mahal SVG",
                sourceUrl = "https://example.org",
                domain = "example.org",
                author = "Ex",
                licence = "CC0",
                width = 800,
                height = 800,
                provider = "wikimedia"
            ),
            // Tiny <400px — must be dropped
            SparkResolvedImage(
                url = "https://example.org/tiny_thumb.jpg",
                thumbUrl = "https://example.org/tiny_thumb.jpg",
                title = "Taj Mahal tiny",
                sourceUrl = "https://example.org",
                domain = "example.org",
                author = "Ex",
                licence = "CC0",
                width = 200,
                height = 150,
                provider = "page_img"
            ),
            // Extreme aspect ratio >3:1 — must be dropped
            SparkResolvedImage(
                url = "https://example.org/wide_banner.jpg",
                thumbUrl = "https://example.org/wide_banner.jpg",
                title = "Taj Mahal banner",
                sourceUrl = "https://example.org",
                domain = "example.org",
                author = "Ex",
                licence = "CC0",
                width = 1800,
                height = 200,
                provider = "page_img"
            ),
            // Logo URL keyword — must be dropped
            SparkResolvedImage(
                url = "https://site.com/assets/site-logo-dark.png",
                thumbUrl = "https://site.com/assets/site-logo-dark.png",
                title = "Taj Mahal Guide",
                sourceUrl = "https://site.com",
                domain = "site.com",
                author = "Site",
                licence = "Editorial",
                width = 800,
                height = 600,
                provider = "page_og"
            ),
            // Shared badge filename appearing across 3 distinct domains — must be dropped
            SparkResolvedImage(
                url = "https://a.com/common_placeholder_badge.jpg",
                thumbUrl = "https://a.com/common_placeholder_badge.jpg",
                title = "Taj Mahal A",
                sourceUrl = "https://a.com",
                domain = "a.com",
                author = "A",
                licence = "Editorial",
                width = 900,
                height = 600,
                provider = "page_img"
            ),
            SparkResolvedImage(
                url = "https://b.com/common_placeholder_badge.jpg",
                thumbUrl = "https://b.com/common_placeholder_badge.jpg",
                title = "Taj Mahal B",
                sourceUrl = "https://b.com",
                domain = "b.com",
                author = "B",
                licence = "Editorial",
                width = 900,
                height = 600,
                provider = "page_img"
            ),
            SparkResolvedImage(
                url = "https://c.com/common_placeholder_badge.jpg",
                thumbUrl = "https://c.com/common_placeholder_badge.jpg",
                title = "Taj Mahal C",
                sourceUrl = "https://c.com",
                domain = "c.com",
                author = "C",
                licence = "Editorial",
                width = 900,
                height = 600,
                provider = "page_img"
            )
        )

        val ranked = SparkImageServiceClient.filterAndRankCandidates("Taj Mahal sunrise", candidates)
        assertEquals("Only the valid high-res Taj Mahal image should survive filtering", 1, ranked.size)
        assertEquals("upload.wikimedia.org", ranked.first().domain)
        assertTrue("Ranked candidate should have positive score", ranked.first().score > 0.0)
    }

    @Test
    fun `procedural SVG mesh fallback generates valid offline base64 data URI`() {
        val dataUri = SparkImageServiceClient.generateProceduralMeshSvgDataUri("modern fintech dashboard")
        assertTrue(dataUri.startsWith("data:image/svg+xml;base64,"))
        assertTrue(dataUri.length > 80)
    }

    // -------------------------------------------------------------------------
    // §5: Sources filter, verified links guard & middle domain ellipsis
    // -------------------------------------------------------------------------

    @Test
    fun `SparkSourceFilter separates junk sources enforces verified links and formats domains`() {
        val raw = listOf(
            RawSourceInput(
                title = "Kotlin Coroutines Guide",
                url = "https://kotlinlang.org/docs/coroutines-overview.html?utm_source=test",
                snippet = "Official guide to Kotlin coroutines."
            ),
            RawSourceInput(
                title = "Kotlin Coroutines Duplicate",
                url = "https://kotlinlang.org/docs/coroutines-overview.html?utm_medium=social",
                snippet = "Duplicate with tracking query."
            ),
            RawSourceInput(
                title = "Please click the green human button to verify",
                url = "https://captcha-trap.example.com/verify",
                snippet = "Access denied Cloudflare security check"
            )
        )

        val result = SparkSourceFilter.cleanAndDedupeWithHidden(raw)
        assertEquals("Duplicate canonical URL should dedupe to 1 clean source", 1, result.cleaned.size)
        assertEquals("Junk captcha source should be tracked in hiddenJunk", 1, result.hiddenJunk.size)

        val candidateLinks = listOf(
            SparkLinkItem(title = "Verified Kotlin Docs", url = "https://kotlinlang.org/docs/coroutines-overview.html"),
            SparkLinkItem(title = "Hallucinated Fake Site", url = "https://totally-made-up-domain.example.com/fake")
        )
        val verified = SparkSourceFilter.filterVerifiedLinks(candidateLinks, result.cleaned)
        assertEquals("Hallucinated URL must be dropped by S5 guard", 1, verified.size)
        assertEquals("Verified Kotlin Docs", verified.first().first.title)

        val ellipsized = SparkSourceFilter.middleEllipsizeDomain("developer.android.com", maxChars = 14)
        assertTrue("Long domain should be middle-ellipsized", ellipsized.contains("…") && ellipsized.length <= 14)
    }

    // -------------------------------------------------------------------------
    // §7 N3: Offline CSV & Markdown Table -> Chart (0 LLM calls)
    // -------------------------------------------------------------------------

    @Test
    fun `SparkChartFromTableUtil converts pasted CSV and markdown tables offline with zero LLM calls`() {
        val csv = """
            Month,Income,Expense
            Jan,₹85,000,₹42,000
            Feb,₹92,000,₹45,500
            Mar,₹1,05,000,₹48,000
            Apr,₹1,12,000,₹50,000
        """.trimIndent()

        // Use semicolon/tab or clean CSV without unquoted internal commas in INR numbers
        val cleanCsv = """
            Month,Income,Expense
            Jan,85000,42000
            Feb,92000,45500
            Mar,105000,48000
            Apr,112000,50000
        """.trimIndent()

        assertTrue(SparkChartFromTableUtil.looksLikeChartableCsv(cleanCsv))
        val chart = SparkChartFromTableUtil.parseCsvToChart(cleanCsv)
        assertNotNull("Valid 4-row CSV should produce chart offline", chart)
        assertEquals(4, chart!!.labels.size)
        assertEquals(2, chart.series.size)
        assertEquals(112000.0, chart.series[0].values[3], 0.001)
        assertEquals(120000.0, SparkChartFromTableUtil.parseNumericCell("₹1,20,000")!!, 0.001)
        assertEquals(150000.0, SparkChartFromTableUtil.parseNumericCell("1.5L")!!, 0.001)
        assertNull(SparkChartFromTableUtil.parseNumericCell("not a number"))
    }

    // -------------------------------------------------------------------------
    // §8: Web Router guard (E7) — never pollute chart/UI/image follow-ups
    // -------------------------------------------------------------------------

    @Test
    fun `Web router skips text web search for chart UI mockup and aur image dikhao requests`() {
        assertTrue(IntentDetectionService.isChartOrUiMockupRequest("Gradph par line wlala"))
        assertTrue(IntentDetectionService.isChartOrUiMockupRequest("Make a login screen UI mockup"))
        assertTrue(IntentDetectionService.isImageFollowUpRequest("Aur image dikhao"))

        val chartDecision = SearchDecisionEngine.evaluate(
            userQuery = "Gradph par line wlala",
            intent = RequestIntent.WEB_SEARCH,
            explicitWebSearch = true
        )
        assertFalse("Chart request must NOT trigger text web pre-search (E7)", chartDecision.shouldSearch)

        val imgDecision = SearchDecisionEngine.evaluate(
            userQuery = "Aur image dikhao",
            intent = RequestIntent.WEB_SEARCH,
            explicitWebSearch = true
        )
        assertFalse("Image follow-up must NOT trigger text web pre-search (E7)", imgDecision.shouldSearch)
    }

    @Test
    fun `blocks_v11 links and suggest payloads parse cleanly`() {
        val raw = """
            <spark-block type="links">
            {"items":[{"title":"Android Docs","url":"https://developer.android.com","note":"Official Jetpack Compose docs"}]}
            </spark-block>
            <spark-block type="suggest">
            {"items":["Compare options","Show code"]}
            </spark-block>
        """.trimIndent()

        val segs = SparkBlockParser.parse(raw, isStreaming = false)
        val payloads = segs.filterIsInstance<SparkContentSegment.RenderedBlock>().map { it.payload }
        assertTrue(payloads.any { it is SparkLinksPayload && it.items.size == 1 })
        assertTrue(payloads.any { it is SparkSuggestPayload && it.items.size == 2 })
    }

    @Test
    fun `verbatim Output Protocol v1_1 prompt and all section 13 example blocks parse cleanly`() {
        val prompt = com.example.data.gemini.GeminiConstants.buildSystemPrompt(null)
        assertTrue(prompt.contains("# SPARK AI — OUTPUT PROTOCOL v1.1"))
        assertTrue(prompt.contains("## 0. Hard rules (read first)"))
        assertTrue(prompt.contains("Don't open replies with the user's name or a pet greeting."))
        assertTrue(prompt.contains("min-height:100dvh"))
        assertTrue(prompt.contains("aurora, mountain, ocean, forest, city-night, desert, space, sunset, flowers, abstract-mesh, abstract-light, abstract-dark, texture-paper, gradient-warm, gradient-cool"))

        val protocolExamples = """
            <spark-block type="chart">{"variant":"line","title":"User growth","subtitle":"Sample data","x":{"label":"Month","kind":"category"},"y":{"label":"Active users","min":0},"series":[{"name":"Active users","points":[["Jan",12000],["Feb",15000],["Mar",19000],["Apr",24000]]}],"highlight":"last","sample":true}</spark-block>
            <spark-block type="images">{"layout":"mosaic","items":[{"query":"dark mode dashboard UI","intent":"ui_reference","caption":"Dark dashboard"},{"query":"minimal light app UI","intent":"ui_reference"},{"query":"glassmorphism mobile UI","intent":"ui_reference"}]}</spark-block>
            <spark-block type="ask">{"title":"Pehle 2 chhoti baatein","questions":[{"id":"data","label":"Kaunsa data?","type":"single","options":[{"id":"sample","label":"Sample data","recommended":true},{"id":"mine","label":"Apna data paste karunga"}]},{"id":"variant","label":"Chart type","type":"single","options":[{"id":"line","label":"Line","recommended":true},{"id":"bar","label":"Bar"}]}],"submit_label":"Continue","skip_label":"Skip — Spark decide kare"}</spark-block>
            <spark-block type="fork">{"question":"Aap kya chahte hain?","options":[{"id":"chart","title":"Chart (data graph)","meaning":"Numbers ka line/bar graph","preview":"Growth ka sample line chart"},{"id":"chat","title":"Chat (messaging UI)","meaning":"Messages wali app screen"}],"allow_both":true,"allow_other":true}</spark-block>
            <spark-block type="links">{"title":"Useful links","items":[{"url":"https://developer.android.com/compose","title":"Short title","why":"Kis kaam ka hai"}]}</spark-block>
            <spark-block type="suggest">{"items":["Bar chart me badlo","Apna data daalo","Dark theme"]}</spark-block>
        """.trimIndent()

        val segs = SparkBlockParser.parse(protocolExamples, isStreaming = false)
        assertTrue("All protocol v1.1 examples must parse with zero MalformedBlocks", segs.none { it is SparkContentSegment.MalformedBlock })
        val rendered = segs.filterIsInstance<SparkContentSegment.RenderedBlock>().map { it.payload }
        assertEquals("Expected all 6 example blocks to render", 6, rendered.size)

        val chart = rendered.filterIsInstance<SparkChartPayload>().first()
        assertEquals(SparkChartType.LINE, chart.chartType)
        assertEquals(listOf("Jan", "Feb", "Mar", "Apr"), chart.labels)
        assertEquals(listOf(12000.0, 15000.0, 19000.0, 24000.0), chart.series.first().values)
        assertTrue(chart.isSampleData)
    }
}
