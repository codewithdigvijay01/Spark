package com.example

import android.net.Uri
import com.example.data.smartinput.SmartInputEngine.MAX_TOTAL_DOCUMENT_BYTES
import com.example.ui.screens.main.HomeAttachment
import com.example.ui.screens.main.limitPickedFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatAttachmentLimitsTest {
    private fun file(name: String, bytes: Long = 1L, photo: Boolean = false) =
        HomeAttachment(uri = Uri.parse("content://picker/$name"), name = name, isImage = photo, sizeBytes = bytes)

    @Test
    fun secondPickerRechecksCapacityAfterFiveAttachmentsArrive() {
        val pending = limitPickedFiles(emptyList(), listOf(file("a"), file("b")), photos = false)
        assertNull(pending.warning)

        val current = List(5) { file("image-$it", photo = true) }
        val accepted = limitPickedFiles(current, pending.items, photos = false)

        assertEquals(listOf(pending.items.first()), accepted.items)
        assertEquals("Up to 6 attachments allowed", accepted.warning)
    }

    @Test
    fun thirdDocumentFitsAndFourthIsRejected() {
        val third = file("third")
        val accepted = limitPickedFiles(
            listOf(file("first"), file("second")), listOf(third, file("fourth")), photos = false
        )

        assertEquals(listOf(third), accepted.items)
        assertEquals("Up to 3 documents allowed per chat", accepted.warning)
    }

    @Test
    fun exactByteLimitFitsAndOneMoreByteIsRejected() {
        val current = listOf(file("existing", MAX_TOTAL_DOCUMENT_BYTES - 1L))
        val lastByte = file("last")
        assertNull(limitPickedFiles(current, listOf(lastByte), photos = false).warning)

        val accepted = limitPickedFiles(current, listOf(lastByte, file("extra")), photos = false)
        assertEquals(listOf(lastByte), accepted.items)
        assertEquals("Attachments exceed 20MB total limit", accepted.warning)
    }

    @Test
    fun photoPickerUsesRemainingSlotsEvenAtDocumentAndByteLimits() {
        val documents = listOf(file("a", MAX_TOTAL_DOCUMENT_BYTES - 2L), file("b"), file("c"))
        val photos = List(4) { file("photo-$it", photo = true) }
        val accepted = limitPickedFiles(documents, photos, photos = true)

        assertEquals(photos.take(3), accepted.items)
        assertEquals("Up to 6 attachments allowed", accepted.warning)
    }
}
