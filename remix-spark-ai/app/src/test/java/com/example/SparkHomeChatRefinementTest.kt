package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.engine.VisionService
import com.example.data.workspace.AttachmentQueueStatus
import com.example.data.workspace.SparkAttachmentQueueManager
import com.example.ui.screens.main.HomeAttachment
import com.example.ui.screens.main.NavAmbientState
import com.example.ui.screens.main.NavReasoningIntensity
import com.example.ui.screens.main.SparkNavScrollController
import com.example.ui.screens.main.SparkRecentChatNotificationTracker
import com.example.ui.screens.main.resolveNavWaveSpec
import java.io.ByteArrayInputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SparkHomeChatRefinementTest {

    private lateinit var context: Context

    // Minimal valid PNG byte sequence (magic header + IHDR chunk bytes)
    private val samplePngBytes = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
        0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
        0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, 0xC4.toByte(),
        0x89.toByte()
    )

    // Minimal valid JPEG byte sequence (SOI + APP0 marker + EOI)
    private val sampleJpegBytes = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
        0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01,
        0x01, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00,
        0xFF.toByte(), 0xD9.toByte()
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        SparkAttachmentQueueManager.clearAll()
        SparkRecentChatNotificationTracker.resetForTest()
    }

    @Test
    fun `photo picker content uri stages via openInputStream and resolves for vision send`() {
        val pickerUri = Uri.parse("content://media/picker/0/com.android.providers.media.photopicker/media/4096")
        val shadowResolver = Shadows.shadowOf(context.contentResolver)
        shadowResolver.registerInputStream(pickerUri, ByteArrayInputStream(samplePngBytes))

        val attachment = HomeAttachment(
            id = "att_picker_01",
            name = "Screenshot_2026.png",
            uri = pickerUri,
            mimeType = "image/png",
            isImage = true
        )

        val staged = SparkAttachmentQueueManager.stageAndPrepareAttachment(context, attachment)
        assertEquals(AttachmentQueueStatus.READY, staged.status)
        assertTrue(staged.status.isReadyForSend)
        assertFalse(staged.status.isInProgress)
        assertEquals("image/png", staged.resolvedMimeType)
        assertNotNull(staged.stagedFilePath)
        val stagedFile = File(staged.stagedFilePath!!)
        assertTrue("Staged file must exist in app cache", stagedFile.exists() && stagedFile.length() > 0L)

        // VisionService must read from staged cache file without throwing "Unable to open selected file"
        val resolved = VisionService.readAndValidateAttachments(context, listOf(attachment))
        assertEquals(1, resolved.size)
        assertEquals("image/png", resolved.first().mimeType)
        assertTrue(resolved.first().base64Data.isNotBlank())

        // Image-only send (empty text prompt) must succeed cleanly
        val visionInput = VisionService.prepareVisionInput(
            userQuestion = "",
            attachments = resolved
        )
        assertEquals(1, visionInput.images.size)
        assertTrue(visionInput.userQuestion.isNotBlank())
    }

    @Test
    fun `camera capture local file stages, uploads, and cleans up staged cache`() {
        val cameraDir = File(context.cacheDir, "camera_captures").apply { mkdirs() }
        val cameraFile = File(cameraDir, "capture_test.jpg").apply {
            writeBytes(sampleJpegBytes)
        }
        val attachment = HomeAttachment(
            id = "att_cam_02",
            name = "capture_test.jpg",
            uri = Uri.fromFile(cameraFile),
            mimeType = "image/jpeg",
            isImage = true,
            localFilePath = cameraFile.absolutePath,
            sizeBytes = cameraFile.length()
        )

        val staged = SparkAttachmentQueueManager.stageAndPrepareAttachment(context, attachment)
        assertEquals(AttachmentQueueStatus.READY, staged.status)
        assertEquals("image/jpeg", staged.resolvedMimeType)
        val stagedPath = staged.stagedFilePath!!
        assertTrue(File(stagedPath).exists())

        SparkAttachmentQueueManager.markUploading(listOf(attachment.id))
        assertEquals(
            AttachmentQueueStatus.UPLOADING,
            SparkAttachmentQueueManager.entries.value[attachment.id]?.status
        )

        SparkAttachmentQueueManager.markUploadedAndCleanup(listOf(attachment.id))
        assertEquals(
            null,
            SparkAttachmentQueueManager.entries.value[attachment.id]
        )
        assertFalse("Staged temp file should be cleaned up after send", File(stagedPath).exists())
        cameraFile.delete()
    }

    @Test
    fun `unreadable attachment fails honestly supports cancel and recovers on retry`() {
        val brokenUri = Uri.parse("content://com.example.missing/image/999")
        val attachment = HomeAttachment(
            id = "att_retry_03",
            name = "missing_photo.jpg",
            uri = brokenUri,
            mimeType = "image/jpeg",
            isImage = true
        )

        val failed = SparkAttachmentQueueManager.stageAndPrepareAttachment(context, attachment)
        assertEquals(AttachmentQueueStatus.FAILED, failed.status)
        assertFalse(failed.errorMessage.isNullOrBlank())

        SparkAttachmentQueueManager.cancel(attachment.id)
        assertEquals(
            AttachmentQueueStatus.CANCELED,
            SparkAttachmentQueueManager.entries.value[attachment.id]?.status
        )

        // Simulate retry once stream becomes readable
        Shadows.shadowOf(context.contentResolver)
            .registerInputStream(brokenUri, ByteArrayInputStream(sampleJpegBytes))
        val recovered = SparkAttachmentQueueManager.stageAndPrepareAttachment(context, attachment)
        assertEquals(AttachmentQueueStatus.READY, recovered.status)
        assertTrue(recovered.stagedFilePath != null && File(recovered.stagedFilePath!!).exists())
    }

    @Test
    fun `nav scroll controller hides and restores cleanly with hysteresis and zero flicker`() {
        val controller = SparkNavScrollController(hideThresholdPx = 56f, showThresholdPx = 40f)
        assertFalse(controller.isHiddenByScroll)

        // Micro-jitter below 2.5px must be ignored completely
        repeat(40) {
            controller.onScrollDelta(deltaY = 2.0f, isAiThinking = false, isAtTop = false)
        }
        assertFalse("Micro-jitter should never hide nav", controller.isHiddenByScroll)

        // Intentional downward scroll hides nav once cumulative delta >= 56px
        controller.onScrollDelta(deltaY = 25f, isAiThinking = false, isAtTop = false)
        assertFalse(controller.isHiddenByScroll)
        controller.onScrollDelta(deltaY = 35f, isAiThinking = false, isAtTop = false)
        assertTrue("Nav must hide after crossing hide threshold", controller.isHiddenByScroll)

        // Continued downward scrolling stays cleanly hidden
        controller.onScrollDelta(deltaY = 80f, isAiThinking = false, isAtTop = false)
        assertTrue(controller.isHiddenByScroll)

        // Minor upward wiggle (< 40px) does NOT flicker nav back open
        controller.onScrollDelta(deltaY = -15f, isAiThinking = false, isAtTop = false)
        controller.onScrollDelta(deltaY = -10f, isAiThinking = false, isAtTop = false)
        assertTrue("Minor upward jitter must not restore nav prematurely", controller.isHiddenByScroll)

        // Reversing downward resets the upward accumulator
        controller.onScrollDelta(deltaY = 12f, isAiThinking = false, isAtTop = false)
        controller.onScrollDelta(deltaY = -20f, isAiThinking = false, isAtTop = false)
        assertTrue(controller.isHiddenByScroll)

        // Intentional upward scroll (>= 40px) restores nav cleanly
        controller.onScrollDelta(deltaY = -25f, isAiThinking = false, isAtTop = false)
        assertFalse("Intentional upward scroll must restore nav", controller.isHiddenByScroll)

        // Hide again, then verify AI thinking & top-of-list force immediate visibility
        controller.onScrollDelta(deltaY = 70f, isAiThinking = false, isAtTop = false)
        assertTrue(controller.isHiddenByScroll)
        controller.onScrollDelta(deltaY = 70f, isAiThinking = true, isAtTop = false)
        assertFalse("AI thinking must keep nav visible", controller.isHiddenByScroll)

        controller.onScrollDelta(deltaY = 70f, isAiThinking = false, isAtTop = false)
        assertTrue(controller.isHiddenByScroll)
        controller.onScrollDelta(deltaY = 0f, isAiThinking = false, isAtTop = true)
        assertFalse("Top of list must restore nav", controller.isHiddenByScroll)
    }

    @Test
    fun `nav lower-edge wave spec responds deterministically to ai state and reasoning effort`() {
        val idle = resolveNavWaveSpec(NavAmbientState.IDLE, NavReasoningIntensity.LOW)
        val low = resolveNavWaveSpec(NavAmbientState.THINKING, NavReasoningIntensity.LOW)
        val medium = resolveNavWaveSpec(NavAmbientState.THINKING, NavReasoningIntensity.MEDIUM)
        val high = resolveNavWaveSpec(NavAmbientState.THINKING, NavReasoningIntensity.HIGH)
        val tools = resolveNavWaveSpec(NavAmbientState.TOOL_EXECUTION, NavReasoningIntensity.MEDIUM)

        assertEquals(0, idle.layerCount)
        assertEquals(0f, idle.maxAlpha, 0.0001f)

        assertEquals(2, low.layerCount)
        assertEquals(3, medium.layerCount)
        assertEquals(4, high.layerCount)
        assertEquals(4, tools.layerCount)

        assertTrue(low.amplitudeFraction < medium.amplitudeFraction)
        assertTrue(medium.amplitudeFraction < high.amplitudeFraction)
        assertTrue(low.cycleDurationMs > medium.cycleDurationMs)
        assertTrue(medium.cycleDurationMs > high.cycleDurationMs)
    }

    @Test
    fun `recent chat notification tracker shows once per session and never loops`() {
        assertFalse(SparkRecentChatNotificationTracker.shouldShowFor(null))
        assertFalse(SparkRecentChatNotificationTracker.shouldShowFor("   "))

        assertTrue(SparkRecentChatNotificationTracker.shouldShowFor("session_alpha"))
        SparkRecentChatNotificationTracker.markShown("session_alpha")
        assertFalse(
            "Same session must not trigger repetitive notification popup",
            SparkRecentChatNotificationTracker.shouldShowFor("session_alpha")
        )

        assertTrue(
            "A newly active session should surface cleanly once",
            SparkRecentChatNotificationTracker.shouldShowFor("session_beta")
        )
    }
}
