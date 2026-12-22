package com.example

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.example.data.gemini.GeminiKeyManager
import com.example.data.imagegen.AspectRatio
import com.example.data.imagegen.ImageGenerationErrorKind
import com.example.data.imagegen.ImageGenerationException
import com.example.data.imagegen.ImageGenerationRepository
import com.example.data.imagegen.ImageHttpTransport
import com.example.data.imagegen.PromptComposer
import com.example.data.imagegen.RawHttpResponse
import java.io.File
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.file.Files
import java.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ImageGenerationRepositoryTest {

    private val fakeJpegBytes = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
        0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01,
        0xFF.toByte(), 0xD9.toByte()
    )

    private fun buildSuccessResponseJson(jpegBytes: ByteArray = fakeJpegBytes): String {
        val b64 = Base64.getEncoder().encodeToString(jpegBytes)
        return """
            {
              "candidates": [
                {
                  "content": {
                    "role": "model",
                    "parts": [
                      { "text": "Here is your generated image." },
                      {
                        "inlineData": {
                          "mimeType": "image/jpeg",
                          "data": "$b64"
                        }
                      }
                    ]
                  },
                  "finishReason": "STOP"
                }
              ]
            }
        """.trimIndent()
    }

    @Test
    fun test01_promptComposerCombinesTemplateRefinementAndAspectRatioHint() {
        val composed = PromptComposer.compose(
            userPrompt = "a glass teapot on a mossy stone table",
            styleId = "collectible_3d_figurine",
            aspectRatio = AspectRatio.PORTRAIT_3_4,
            hasInputImage = false
        )
        assertTrue(composed.contains("a glass teapot on a mossy stone table"))
        assertTrue(composed.contains("Tactile designer vinyl collectible toy figure"))
        assertTrue(composed.contains(AspectRatio.PORTRAIT_3_4.promptHint))
        assertFalse(composed.contains("attached reference image"))

        // Template with blank user refinement falls back to template sample refinement
        val templateOnly = PromptComposer.compose(
            userPrompt = "   ",
            styleId = "cinematic_anamorphic",
            aspectRatio = AspectRatio.CINEMA_16_9,
            hasInputImage = false
        )
        assertTrue(templateOnly.contains("classic vintage coupe"))
        assertTrue(templateOnly.contains("65mm anamorphic cinema frame"))
        assertTrue(templateOnly.contains(AspectRatio.CINEMA_16_9.promptHint))

        // With input image, includes reference image instruction
        val withPhoto = PromptComposer.compose(
            userPrompt = "add warm golden sunset light",
            styleId = "photo_relight_retouch",
            aspectRatio = AspectRatio.SQUARE_1_1,
            hasInputImage = true
        )
        assertTrue(withPhoto.contains("Using the attached reference image"))
        assertTrue(withPhoto.contains("add warm golden sunset light"))

        // Empty prompt and no template returns empty string
        val empty = PromptComposer.compose(
            userPrompt = "   ",
            styleId = null,
            aspectRatio = AspectRatio.SQUARE_1_1
        )
        assertEquals("", empty)
    }

    @Test
    fun test02_zeroExternalBrandingOrBannedCopyInErrorMessagesAndTemplates() {
        val bannedWords = listOf(
            "gemini", "google", "nano banana", "imagen", "pollinations",
            "initializing", "loading", "fetching", "processing", "please wait",
            "engine", "model", "api", "token", "debug", "test", "lorem"
        )

        for (kind in ImageGenerationErrorKind.entries) {
            val lower = kind.userMessage.lowercase()
            for (banned in bannedWords) {
                assertFalse(
                    "Error message '${kind.userMessage}' must not contain '$banned'",
                    lower.contains(banned)
                )
            }
        }

        for (template in PromptComposer.templates) {
            val lowerTitle = template.title.lowercase()
            val lowerSample = template.sampleRefinement.lowercase()
            for (banned in bannedWords) {
                assertFalse(
                    "Template title '${template.title}' must not contain '$banned'",
                    lowerTitle.contains(banned)
                )
                assertFalse(
                    "Template sample '${template.sampleRefinement}' must not contain '$banned'",
                    lowerSample.contains(banned)
                )
            }
        }
    }

    @Test
    fun test03_parseGenerateContentResponseAndSafetyBlocks() {
        val json = buildSuccessResponseJson()

        val parsed = ImageGenerationRepository.parseGenerateContentResponse(json)
        assertEquals("image/jpeg", parsed.mimeType)
        assertTrue(parsed.bytes.contentEquals(fakeJpegBytes))
        assertEquals("Here is your generated image.", parsed.accompanyingText)

        // Prompt-level safety block
        val promptBlockedJson = """
            {
              "promptFeedback": {
                "blockReason": "SAFETY"
              }
            }
        """.trimIndent()
        try {
            ImageGenerationRepository.parseGenerateContentResponse(promptBlockedJson)
            fail("Expected ImageGenerationException for promptFeedback SAFETY block")
        } catch (e: ImageGenerationException) {
            assertEquals(ImageGenerationErrorKind.SAFETY_BLOCKED, e.kind)
        }

        // Candidate-level IMAGE_SAFETY finishReason
        val candidateBlockedJson = """
            {
              "candidates": [
                {
                  "finishReason": "IMAGE_SAFETY"
                }
              ]
            }
        """.trimIndent()
        try {
            ImageGenerationRepository.parseGenerateContentResponse(candidateBlockedJson)
            fail("Expected ImageGenerationException for candidate IMAGE_SAFETY finishReason")
        } catch (e: ImageGenerationException) {
            assertEquals(ImageGenerationErrorKind.SAFETY_BLOCKED, e.kind)
        }
    }

    @Test
    fun test04_errorMappingCoversSafetyQuotaInvalidKeyTimeoutAndOffline() {
        assertEquals(
            ImageGenerationErrorKind.QUOTA_EXCEEDED,
            ImageGenerationRepository.classifyHttpError(429, """{"error":{"status":"RESOURCE_EXHAUSTED"}}""")
        )
        assertEquals(
            ImageGenerationErrorKind.INVALID_CREDENTIALS,
            ImageGenerationRepository.classifyHttpError(403, """{"error":{"message":"API key not valid"}}""")
        )
        assertEquals(
            ImageGenerationErrorKind.INVALID_CREDENTIALS,
            ImageGenerationRepository.classifyHttpError(400, """{"error":{"reason":"API_KEY_INVALID"}}""")
        )
        assertEquals(
            ImageGenerationErrorKind.SAFETY_BLOCKED,
            ImageGenerationRepository.classifyHttpError(400, """{"error":{"message":"Request blocked by safety policy"}}""")
        )
        assertEquals(
            ImageGenerationErrorKind.TIMEOUT,
            ImageGenerationRepository.classifyHttpError(504, """{"error":{"message":"Deadline exceeded"}}""")
        )

        val timeoutMapped = ImageGenerationRepository.classifyThrowable(SocketTimeoutException("Read timed out"))
        assertEquals(ImageGenerationErrorKind.TIMEOUT, timeoutMapped.kind)

        val offlineMapped = ImageGenerationRepository.classifyThrowable(UnknownHostException("Unable to resolve host"))
        assertEquals(ImageGenerationErrorKind.OFFLINE, offlineMapped.kind)
    }

    @Test
    fun test05_downscaleDimensionsAndReferenceImagePayload() {
        val (scaledW, scaledH) = ImageGenerationRepository.calculateDownscaledDimensions(3000, 2000, 1536)
        assertEquals(1536, scaledW)
        assertEquals(1024, scaledH)

        val (portraitW, portraitH) = ImageGenerationRepository.calculateDownscaledDimensions(1800, 3600, 1536)
        assertEquals(768, portraitW)
        assertEquals(1536, portraitH)

        val (unchangedW, unchangedH) = ImageGenerationRepository.calculateDownscaledDimensions(800, 600, 1536)
        assertEquals(800, unchangedW)
        assertEquals(600, unchangedH)

        val payloadStr = ImageGenerationRepository.buildGenerateContentPayload(
            composedPrompt = "Subject: sunset over mountains.",
            inputImageBase64 = "dGVzdF9iYXNlNjQ=",
            inputImageMimeType = "image/jpeg"
        )
        assertTrue(payloadStr.contains("\"responseModalities\":[\"IMAGE\",\"TEXT\"]"))
        assertTrue(payloadStr.contains("\"inlineData\":{\"mimeType\":\"image/jpeg\",\"data\":\"dGVzdF9iYXNlNjQ=\"}"))
        assertTrue(payloadStr.contains("\"text\":\"Subject: sunset over mountains.\""))
    }

    @Test
    fun test06_multiKeyRotationAndRetryWritesSparkImagineCacheFile(): Unit = runBlocking {
        val tempRoot = Files.createTempDirectory("spark_imagine_test").toFile()
        val dsFile = File(tempRoot, "test_img_keygen_${System.nanoTime()}.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
            produceFile = { dsFile }
        )

        val keyManager = GeminiKeyManager(
            dataStore = dataStore,
            keyProvider = {
                listOf(
                    "AIzaSyTestKeySlotOne111111",
                    "AIzaSyTestKeySlotTwo222222",
                    "AIzaSyTestKeySlotThree3333"
                )
            },
            clockMillis = { 1_700_000_000_000L }
        )

        val attemptedKeys = mutableListOf<String>()
        val transport = ImageHttpTransport { url, apiKey, jsonBody ->
            attemptedKeys.add(apiKey)
            assertTrue(url.endsWith(":generateContent"))
            assertTrue(jsonBody.contains("\"responseModalities\":[\"IMAGE\",\"TEXT\"]"))

            when (attemptedKeys.size) {
                1 -> RawHttpResponse(429, """{"error":{"status":"RESOURCE_EXHAUSTED","message":"Quota exceeded per minute"}}""")
                2 -> RawHttpResponse(403, """{"error":{"status":"PERMISSION_DENIED","message":"API key not valid"}}""")
                else -> RawHttpResponse(200, buildSuccessResponseJson())
            }
        }

        val fixedTimestamp = 1_762_650_000_123L
        val cacheDir = File(tempRoot, "cache")
        val galleryDir = File(tempRoot, "gallery")

        val repository = ImageGenerationRepository(
            context = null,
            keyManager = keyManager,
            httpTransport = transport,
            enableFirebaseFallback = false,
            cacheDirProvider = { cacheDir },
            galleryDirProvider = { galleryDir },
            customImageDecoder = { bytes ->
                if (bytes.contentEquals(fakeJpegBytes)) 1024 to 768 else null
            },
            clockMillis = { fixedTimestamp }
        )

        val result = repository.generateImage(
            prompt = "futuristic ceramic coffee mug",
            styleId = "luxury_product_shot",
            aspectRatio = AspectRatio.LANDSCAPE_4_3,
            inputImageUri = null
        )

        assertTrue("Expected multi-key retry to succeed on 3rd key", result.isSuccess)
        assertEquals(3, attemptedKeys.size)

        val generated = result.getOrThrow()
        assertEquals(1024, generated.width)
        assertEquals(768, generated.height)
        assertEquals(AspectRatio.LANDSCAPE_4_3, generated.aspectRatio)
        assertEquals("luxury_product_shot", generated.styleId)
        assertEquals(fixedTimestamp, generated.timestamp)
        assertTrue(generated.filePath.endsWith("spark_imagine_${fixedTimestamp}.jpg"))
        assertTrue(File(generated.filePath).exists())
        assertTrue(File(galleryDir, "spark_imagine_${fixedTimestamp}.jpg").exists())

        // Also verify that a prompt safety block does NOT retry remaining keys
        val safetyAttemptedKeys = mutableListOf<String>()
        val safetyRepo = ImageGenerationRepository(
            context = null,
            keyManager = GeminiKeyManager(
                dataStore = PreferenceDataStoreFactory.create(
                    scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
                    produceFile = { File(tempRoot, "test_safety_${System.nanoTime()}.preferences_pb") }
                ),
                keyProvider = {
                    listOf("AIzaSyKeyA111111111111", "AIzaSyKeyB222222222222")
                }
            ),
            httpTransport = { _, apiKey, _ ->
                safetyAttemptedKeys.add(apiKey)
                RawHttpResponse(200, """{"promptFeedback":{"blockReason":"SAFETY"}}""")
            },
            enableFirebaseFallback = false,
            cacheDirProvider = { cacheDir }
        )

        val safetyResult = safetyRepo.generateImage(
            prompt = "unsafe prompt",
            styleId = "studio_portrait",
            aspectRatio = AspectRatio.PORTRAIT_3_4
        )
        assertTrue(safetyResult.isFailure)
        val ex = safetyResult.exceptionOrNull() as ImageGenerationException
        assertEquals(ImageGenerationErrorKind.SAFETY_BLOCKED, ex.kind)
        assertEquals("Safety block must stop immediately without retrying remaining keys", 1, safetyAttemptedKeys.size)

        tempRoot.deleteRecursively()
    }
}
