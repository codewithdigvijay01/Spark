package com.example

import com.example.data.gemini.ReasoningIntensity
import com.example.data.gemini.SparkAiModel
import com.example.ui.screens.main.ChatViewModel
import org.junit.Assert.*
import org.junit.Test

/**
 * Example local unit test, which will execute on the development machine (host).
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun sparkAiModel_and_reasoningIntensity_workCorrectly() {
    assertEquals(SparkAiModel.SPARK_PRO, SparkAiModel.fromId("spark_pro"))
    assertEquals(SparkAiModel.SPARK_CORE, SparkAiModel.fromId("spark_core"))
    assertEquals(SparkAiModel.SPARK_PRO, SparkAiModel.fromId(null))
    assertEquals("Spark Pro", SparkAiModel.SPARK_PRO.displayName)
    assertEquals("Spark Core", SparkAiModel.SPARK_CORE.displayName)

    assertEquals(ReasoningIntensity.LOW, ReasoningIntensity.fromId("low"))
    assertEquals(ReasoningIntensity.MEDIUM, ReasoningIntensity.fromId("medium"))
    assertEquals(ReasoningIntensity.HIGH, ReasoningIntensity.fromId("high"))
    assertEquals(ReasoningIntensity.MEDIUM, ReasoningIntensity.fromId(null))

    assertEquals("Prioritizes faster responses and concise answers.", ReasoningIntensity.LOW.description)
    assertEquals("Balanced reasoning for everyday tasks.", ReasoningIntensity.MEDIUM.description)
    assertEquals("Deeper step-by-step reasoning for complex requests.", ReasoningIntensity.HIGH.description)
  }

  @Test
  fun markdownParser_stripsUnwantedHorizontalDividersAndParsesCleanly() {
    val raw = """
      ## Key Insights
      First paragraph explaining the answer directly.
      ---
      Second paragraph without any horizontal divider line.
      ***
      - First item
      - Second item
    """.trimIndent()

    val blocks = com.example.ui.screens.main.parseMarkdownBlocks(raw)
    assertEquals(4, blocks.size)
    assertTrue(blocks[0] is com.example.ui.screens.main.MarkdownBlock.Heading)
    assertTrue(blocks[1] is com.example.ui.screens.main.MarkdownBlock.Paragraph)
    assertTrue(blocks[2] is com.example.ui.screens.main.MarkdownBlock.Paragraph)
    assertTrue(blocks[3] is com.example.ui.screens.main.MarkdownBlock.BulletList)

    val msg = com.example.ui.screens.main.ChatMessage(
      isUser = false,
      text = "",
      isStreaming = true,
      thinkingStageText = "Understanding your request..."
    )
    assertEquals("Understanding your request...", msg.thinkingStageText)
  }
}
