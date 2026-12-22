package com.example.data.imagegen

import android.content.Context
import android.net.Uri
import com.example.data.gemini.GeminiKeyManager

/**
 * Legacy-compatible adapter that delegates all image generation requests to [ImageGenerationRepository].
 * Zero third-party image URLs, zero synthetic fallback generators, and zero external provider branding.
 */
class ImageGenerationEngine(
    context: Context,
    keyManager: GeminiKeyManager = GeminiKeyManager(context),
    private val repository: ImageGenerationRepository = ImageGenerationRepository(
        context = context,
        keyManager = keyManager
    )
) {
    suspend fun generateImage(
        prompt: String,
        aspectRatio: String = "1:1",
        style: String = "Studio Portrait",
        inputImageUri: Uri? = null,
        onProgressUpdate: (Float, String) -> Unit = { _, _ -> }
    ): Result<GeneratedImageItem> {
        onProgressUpdate(0.25f, "Creating your image…")
        val resolvedRatio = AspectRatio.fromId(aspectRatio)
        val result = repository.generateImage(
            prompt = prompt,
            styleId = style,
            aspectRatio = resolvedRatio,
            inputImageUri = inputImageUri
        )
        return result.map { generated ->
            onProgressUpdate(1f, "Ready")
            generated.toGalleryItem()
        }
    }
}
