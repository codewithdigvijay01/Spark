package com.example

import com.example.data.imagegen.AspectRatio
import com.example.data.imagegen.ImagineCategory
import com.example.data.imagegen.PromptComposer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SparkUpgradeVerificationTest {

    @Test
    fun `all 14 style templates have non-empty titles subtitles and hidden style prompts`() {
        assertEquals(14, PromptComposer.templates.size)
        PromptComposer.templates.forEach { template ->
            assertTrue("Template id should not be blank", template.id.isNotBlank())
            assertTrue("Template title should not be blank", template.title.isNotBlank())
            assertTrue("Template subtitle should not be blank", template.subtitle.isNotBlank())
            assertTrue("Template hiddenStylePrompt should not be blank", template.hiddenStylePrompt.isNotBlank())
            assertFalse("Template title must not mention banned branding", template.title.contains("Gemini", ignoreCase = true))
            assertFalse("Template title must not mention Nano Banana", template.title.contains("Nano Banana", ignoreCase = true))
        }
    }

    @Test
    fun `category filtering returns expected template subsets`() {
        val all = PromptComposer.templatesForCategory(ImagineCategory.ALL)
        assertEquals(14, all.size)

        val portrait = PromptComposer.templatesForCategory(ImagineCategory.PORTRAIT)
        assertTrue(portrait.isNotEmpty())
        assertTrue(portrait.all { it.category == ImagineCategory.PORTRAIT })

        val anime = PromptComposer.templatesForCategory(ImagineCategory.ANIME_ART)
        assertTrue(anime.isNotEmpty())
        assertTrue(anime.all { it.category == ImagineCategory.ANIME_ART })
    }

    @Test
    fun `aspect ratio helpers resolve both id and ratio strings`() {
        assertEquals(AspectRatio.SQUARE_1_1, AspectRatio.fromString("1:1"))
        assertEquals(AspectRatio.PORTRAIT_3_4, AspectRatio.fromString("3:4"))
        assertEquals(AspectRatio.LANDSCAPE_4_3, AspectRatio.fromString("4:3"))
        assertEquals(AspectRatio.CINEMA_16_9, AspectRatio.fromString("16:9"))
        assertEquals(AspectRatio.VERTICAL_9_16, AspectRatio.fromString("9:16"))

        assertEquals(1.0f, AspectRatio.SQUARE_1_1.aspectFloat, 0.001f)
        assertEquals(0.75f, AspectRatio.PORTRAIT_3_4.aspectFloat, 0.001f)
    }

    @Test
    fun `Imagine Studio and GlassKit UI files contain zero external AI branding or developer jargon in visible text`() {
        val filesToAudit = listOf(
            "src/main/java/com/example/ui/screens/imagegen/ImageStudioSheet.kt",
            "src/main/java/com/example/ui/screens/imagegen/ImageStudioComponents.kt",
            "src/main/java/com/example/ui/screens/imagegen/ImageStudioViewModel.kt",
            "src/main/java/com/example/ui/components/SparkGlassKit.kt"
        )
        val bannedPatterns = listOf(
            "Nano Banana",
            "Pollinations",
            "Powered by Gemini",
            "Initializing",
            "Please wait",
            "Lorem ipsum"
        )

        filesToAudit.forEach { relPath ->
            val file = File(relPath).takeIf { it.exists() } ?: File("app/$relPath")
            if (file.exists()) {
                val content = file.readText()
                bannedPatterns.forEach { banned ->
                    assertFalse(
                        "File ${file.name} should not contain banned string '$banned'",
                        content.contains(banned, ignoreCase = true)
                    )
                }
            }
        }
    }

    @Test
    fun `Imagine Studio Create Tab and Chat Plus Create Image with format selector are wired`() {
        val ui = File("src/main/java/com/example/ui").takeIf { it.isDirectory }
            ?: File("app/src/main/java/com/example/ui")
        val studioVmFile = ui.resolve("screens/imagegen/ImageStudioViewModel.kt")
        val studioSheetFile = ui.resolve("screens/imagegen/ImageStudioSheet.kt")
        val attachmentSheet = ui.resolve("screens/main/ChatAttachmentSheet.kt").readText()
        val workspace = ui.resolve("components/SparkPlusWorkspace.kt").readText()
        val composer = ui.resolve("screens/main/ChatComposerChips.kt").readText()

        assertTrue(studioVmFile.readText().contains("ImagineStudioTab.CREATE_CANVAS"))
        assertTrue(studioSheetFile.readText().contains("ImagineStudioTab.CREATE_CANVAS"))
        assertTrue(workspace.contains("plus_action_create_image"))
        assertTrue(attachmentSheet.contains("onCreateImageClick ="))
        assertTrue(attachmentSheet.contains("id = \"image_generator\""))
        assertTrue(composer.contains("chat_create_image_format_"))
    }
}

