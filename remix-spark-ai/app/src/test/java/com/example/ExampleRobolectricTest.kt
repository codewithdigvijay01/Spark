package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Spark AI", appName)
  }

  @Test
  fun `hero background resources decode successfully`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val bitmap1 = android.graphics.BitmapFactory.decodeResource(context.resources, R.drawable.hero_bg_1)
    val bitmap2 = android.graphics.BitmapFactory.decodeResource(context.resources, R.drawable.hero_bg_2)
    org.junit.Assert.assertNotNull("hero_bg_1 should decode", bitmap1)
    org.junit.Assert.assertNotNull("hero_bg_2 should decode", bitmap2)
  }

  @Test
  fun `default ThemeMode is Light and Dark persists across restart`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    com.example.util.UiPrefs.init(context)
    // Default is Light
    assertEquals(com.example.ui.theme.ThemeMode.LIGHT, com.example.util.UiPrefs.getThemeMode(context))
    assertEquals(com.example.ui.theme.ThemeMode.LIGHT, com.example.util.UiPrefs.themeModeFlow.value)

    // Switch to Dark (blue) instantly and verify persistence across restart
    com.example.util.UiPrefs.setThemeMode(context, com.example.ui.theme.ThemeMode.DARK)
    assertEquals(com.example.ui.theme.ThemeMode.DARK, com.example.util.UiPrefs.themeModeFlow.value)

    val reloaded = com.example.util.UiPrefs.reloadFromDisk(context)
    assertEquals(com.example.ui.theme.ThemeMode.DARK, reloaded)

    // Reset back to Light
    com.example.util.UiPrefs.setThemeMode(context, com.example.ui.theme.ThemeMode.LIGHT)
    assertEquals(com.example.ui.theme.ThemeMode.LIGHT, com.example.util.UiPrefs.getThemeMode(context))
  }

  @Test
  fun `SparkTokens Light and DarkBlue palettes and SquircleShape outlines match specification`() {
    // Freeze the palette in the supplied app. DarkBlue is its legacy OLED alias.
    val light = com.example.ui.theme.SparkTokens.Light
    org.junit.Assert.assertFalse(light.isDark)
    assertEquals(androidx.compose.ui.graphics.Color(0xFFF6F4EF), light.bg)
    assertEquals(androidx.compose.ui.graphics.Color(0xFF201F1D), light.text)
    assertEquals(androidx.compose.ui.graphics.Color(0xFF67645F), light.secondary)
    assertEquals(androidx.compose.ui.graphics.Color(0xFF7D808A), light.tertiary)
    assertEquals(androidx.compose.ui.graphics.Color(0xFFEDEAE3), light.tintStart)
    assertEquals(androidx.compose.ui.graphics.Color(0xFFE5E1D9), light.tintEnd)
    assertEquals(androidx.compose.ui.graphics.Color(0xFF201F1D), light.tintIcon)
    assertEquals(androidx.compose.ui.graphics.Color(0xFFF59E0B), light.star)
    assertEquals(androidx.compose.ui.graphics.Color(0xFFFF3B30), light.danger)

    val darkBlue = com.example.ui.theme.SparkTokens.DarkBlue
    org.junit.Assert.assertTrue(darkBlue.isDark)
    assertEquals(androidx.compose.ui.graphics.Color(0xFF000000), darkBlue.bg)
    assertEquals(androidx.compose.ui.graphics.Color(0xFF000000), darkBlue.bgEnd)
    assertEquals(androidx.compose.ui.graphics.Color(0xFFF5F5F7), darkBlue.text)
    assertEquals(androidx.compose.ui.graphics.Color(0xFF9A9AA3), darkBlue.secondary)

    assertEquals(com.example.ui.theme.SparkTokens.DarkBlack.bg, darkBlue.bg)
    assertEquals(com.example.ui.theme.SparkTokens.DarkBlack.text, darkBlue.text)
    assertEquals(androidx.compose.ui.graphics.Color(0xFFFFFFFF), light.glass)

    val density = androidx.compose.ui.unit.Density(2f)
    val size = androidx.compose.ui.geometry.Size(320f, 180f)
    val outline28 = com.example.ui.theme.SquircleInputCard.createOutline(
      size = size,
      layoutDirection = androidx.compose.ui.unit.LayoutDirection.Ltr,
      density = density
    )
    org.junit.Assert.assertTrue(outline28 is androidx.compose.ui.graphics.Outline.Generic)
  }

  @Test
  fun `Home Step 2 typography and reduce motion helpers match specification`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals(16f, com.example.ui.theme.SparkIosTypography.chip.fontSize.value, 0.01f)
    assertEquals(15f, com.example.ui.theme.SparkIosTypography.subheadline.fontSize.value, 0.01f)
    assertEquals(12f, com.example.ui.theme.SparkIosTypography.tabLabel.fontSize.value, 0.01f)
    assertEquals(17f, com.example.ui.theme.SparkIosTypography.headline.fontSize.value, 0.01f)
    assertEquals(17f, com.example.ui.theme.SparkIosTypography.body.fontSize.value, 0.01f)
    assertEquals(22f, com.example.ui.theme.SparkIosTypography.title2.fontSize.value, 0.01f)

    // Reduce motion / battery saver check executes safely without throwing
    val reduceMotion = com.example.util.UiPrefs.shouldReduceMotionOrBatterySaver(context)
    org.junit.Assert.assertNotNull(reduceMotion)
  }

  @Test
  fun `Floating tab bar destinations, TalkBack strings, and Google photo URL upgrade match specification`() {
    val tabs = com.example.ui.screens.main.MainTab.entries
    assertEquals(4, tabs.size)
    assertEquals(com.example.ui.screens.main.MainTab.CHAT, tabs[0])
    assertEquals(com.example.ui.screens.main.MainTab.PROJECTS, tabs[1])
    assertEquals(com.example.ui.screens.main.MainTab.CODE, tabs[2])
    assertEquals(com.example.ui.screens.main.MainTab.HUB, tabs[3])

    // TalkBack announces "Chat, tab 1 of 4, selected" etc.
    assertEquals(
      "Chat, tab 1 of 4, selected",
      com.example.ui.screens.main.buildTabTalkBackDescription(com.example.ui.screens.main.MainTab.CHAT, isSelected = true)
    )
    assertEquals(
      "Projects, tab 2 of 4",
      com.example.ui.screens.main.buildTabTalkBackDescription(com.example.ui.screens.main.MainTab.PROJECTS, isSelected = false)
    )
    assertEquals(
      "Spark Code, tab 3 of 4",
      com.example.ui.screens.main.buildTabTalkBackDescription(com.example.ui.screens.main.MainTab.CODE, isSelected = false)
    )
    assertEquals(
      "Spark Hub, tab 4 of 4, selected",
      com.example.ui.screens.main.buildTabTalkBackDescription(com.example.ui.screens.main.MainTab.HUB, isSelected = true)
    )

    // Google photo URL ending in "=s96-c" upgrades to "=s192-c"
    assertEquals(
      "https://lh3.googleusercontent.com/a/ACg8ocL=s192-c",
      com.example.ui.screens.main.upgradeGooglePhotoUrl("https://lh3.googleusercontent.com/a/ACg8ocL=s96-c")
    )
    assertEquals(
      "https://example.com/avatar.png",
      com.example.ui.screens.main.upgradeGooglePhotoUrl("https://example.com/avatar.png")
    )
    org.junit.Assert.assertNull(com.example.ui.screens.main.upgradeGooglePhotoUrl(null))
  }

  @Test
  fun `Chat Step 1 SfChatIcons, HalfCircleLayout, and ChatViewModel title popover actions work`() {
    val context = ApplicationProvider.getApplicationContext<Context>()

    // Verify all 13 required SF-like line icons (outline & filled) are valid 24dp ImageVectors
    val icons = listOf(
      com.example.ui.screens.main.SfChatIcons.Plus,
      com.example.ui.screens.main.SfChatIcons.PlusFilled,
      com.example.ui.screens.main.SfChatIcons.Globe,
      com.example.ui.screens.main.SfChatIcons.GlobeFilled,
      com.example.ui.screens.main.SfChatIcons.Mic,
      com.example.ui.screens.main.SfChatIcons.MicFilled,
      com.example.ui.screens.main.SfChatIcons.ArrowUp,
      com.example.ui.screens.main.SfChatIcons.ArrowUpFilled,
      com.example.ui.screens.main.SfChatIcons.SendPlane,
      com.example.ui.screens.main.SfChatIcons.Stop,
      com.example.ui.screens.main.SfChatIcons.StopFilled,
      com.example.ui.screens.main.SfChatIcons.Waveform,
      com.example.ui.screens.main.SfChatIcons.WaveformFilled,
      com.example.ui.screens.main.SfChatIcons.ChevronLeft,
      com.example.ui.screens.main.SfChatIcons.ChevronLeftFilled,
      com.example.ui.screens.main.SfChatIcons.Line3Horizontal,
      com.example.ui.screens.main.SfChatIcons.Line3HorizontalFilled,
      com.example.ui.screens.main.SfChatIcons.ChevronDown,
      com.example.ui.screens.main.SfChatIcons.ChevronDownFilled,
      com.example.ui.screens.main.SfChatIcons.Xmark,
      com.example.ui.screens.main.SfChatIcons.XmarkFilled,
      com.example.ui.screens.main.SfChatIcons.Photo,
      com.example.ui.screens.main.SfChatIcons.PhotoFilled,
      com.example.ui.screens.main.SfChatIcons.Camera,
      com.example.ui.screens.main.SfChatIcons.CameraFilled,
      com.example.ui.screens.main.SfChatIcons.Doc,
      com.example.ui.screens.main.SfChatIcons.DocFilled
    )
    icons.forEach { icon ->
      org.junit.Assert.assertNotNull(icon)
      assertEquals(24f, icon.defaultWidth.value, 0.01f)
      assertEquals(24f, icon.defaultHeight.value, 0.01f)
    }

    // Verify HalfCircleLayout enum contains HOME and CHAT
    assertEquals(2, com.example.ui.screens.main.HalfCircleLayout.entries.size)
    assertEquals(
      com.example.ui.screens.main.HalfCircleLayout.CHAT,
      com.example.ui.screens.main.HalfCircleLayout.valueOf("CHAT")
    )

    // Verify ChatViewModel title popover actions (Rename, Pin, Delete)
    val vm = com.example.ui.screens.main.ChatViewModel()
    assertEquals("New Chat", vm.currentSessionTitle.value)
    vm.renameCurrentChat("Design Review", context)
    assertEquals("Design Review", vm.currentSessionTitle.value)
    val sessionId = vm.currentSessionId.value
    org.junit.Assert.assertNotNull(sessionId)

    vm.togglePinCurrentChat(context)
    org.junit.Assert.assertTrue(vm.pinnedSessionIds.value.contains(sessionId))

    vm.deleteCurrentChat(context)
    assertEquals("New Chat", vm.currentSessionTitle.value)
  }

  @Test
  fun `Chat Step 2 icons, Markdown parsing, and light theme tokens match specification`() {
    val arrowDown = com.example.ui.screens.main.SfChatIcons.ArrowDown
    org.junit.Assert.assertNotNull(arrowDown)
    assertEquals(24f, arrowDown.defaultWidth.value, 0.01f)
    assertEquals(24f, arrowDown.defaultHeight.value, 0.01f)

    // Verify Markdown parsing
    val sampleMd = """
      # Spark Guide
      This is a paragraph with `val x = 10` inline code.
      > Wisdom quote
      - Item 1
      - Item 2
      1. Step A
      2. Step B
      ```kotlin
      val hello = "world"
      ```
    """.trimIndent()

    val blocks = com.example.ui.screens.main.parseMarkdownBlocks(sampleMd)
    org.junit.Assert.assertTrue("Should parse multiple blocks", blocks.size >= 5)

    val heading = blocks.filterIsInstance<com.example.ui.screens.main.MarkdownBlock.Heading>().firstOrNull()
    org.junit.Assert.assertNotNull("Heading block found", heading)
    assertEquals(1, heading?.level)
    assertEquals("Spark Guide", heading?.text)

    val codeBlock = blocks.filterIsInstance<com.example.ui.screens.main.MarkdownBlock.CodeBlock>().firstOrNull()
    org.junit.Assert.assertNotNull("Code block found", codeBlock)
    assertEquals("kotlin", codeBlock?.language)

    // Verify isRealCodeSnippet distinguishes real code from conversational text
    org.junit.Assert.assertTrue(com.example.ui.screens.main.isRealCodeSnippet("fun onClick()"))
    org.junit.Assert.assertTrue(com.example.ui.screens.main.isRealCodeSnippet("SELECT * FROM users;"))
    org.junit.Assert.assertFalse(com.example.ui.screens.main.isRealCodeSnippet("just normal text"))
  }

  @Test
  fun `Chat Model Selection and Reasoning Intensity persist and match specification`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val vm = com.example.ui.screens.main.ChatViewModel()
    vm.initializeSessionSync(context)

    // Default model is Spark Pro and default reasoning intensity is MEDIUM
    assertEquals(com.example.data.gemini.SparkAiModel.SPARK_PRO, vm.selectedModel.value)
    assertEquals(com.example.data.gemini.ReasoningIntensity.MEDIUM, vm.reasoningIntensity.value)

    // Switch to Spark Core and HIGH reasoning intensity
    vm.selectModel(com.example.data.gemini.SparkAiModel.SPARK_CORE, context)
    vm.setReasoningIntensity(com.example.data.gemini.ReasoningIntensity.HIGH, context)
    assertEquals(com.example.data.gemini.SparkAiModel.SPARK_CORE, vm.selectedModel.value)
    assertEquals(com.example.data.gemini.ReasoningIntensity.HIGH, vm.reasoningIntensity.value)
    assertEquals(
      "Deeper step-by-step reasoning for complex requests.",
      vm.reasoningIntensity.value.description
    )

    // Verify persistence across new ViewModel initialization
    val vmReloaded = com.example.ui.screens.main.ChatViewModel()
    vmReloaded.initializeSessionSync(context)
    assertEquals(com.example.data.gemini.SparkAiModel.SPARK_CORE, vmReloaded.selectedModel.value)
    assertEquals(com.example.data.gemini.ReasoningIntensity.HIGH, vmReloaded.reasoningIntensity.value)

    // Reset back to defaults
    vmReloaded.selectModel(com.example.data.gemini.SparkAiModel.SPARK_PRO, context)
    vmReloaded.setReasoningIntensity(com.example.data.gemini.ReasoningIntensity.MEDIUM, context)
  }
}



