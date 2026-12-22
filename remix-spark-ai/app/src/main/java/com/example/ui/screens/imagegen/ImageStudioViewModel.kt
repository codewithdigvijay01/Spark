package com.example.ui.screens.imagegen

import android.app.Application
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.imagegen.AspectRatio
import com.example.data.imagegen.GeneratedImageItem
import com.example.data.imagegen.ImageGalleryRepository
import com.example.data.imagegen.ImageGenerationRepository
import com.example.data.imagegen.ImagineCategory
import com.example.data.imagegen.ImagineStyleTemplate
import com.example.data.imagegen.PromptComposer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

enum class ImagineStudioTab(val label: String) {
    STUDIO("Studio"),
    CREATE_CANVAS("Create Tab"),
    CREATIONS("Saved")
}

class ImageStudioViewModel(application: Application) : AndroidViewModel(application) {

    private val galleryRepository = ImageGalleryRepository(application)
    private val generationRepository = ImageGenerationRepository(application)

    val gallery: StateFlow<List<GeneratedImageItem>> = galleryRepository.gallery

    private val _activeTab = MutableStateFlow(ImagineStudioTab.STUDIO)
    val activeTab: StateFlow<ImagineStudioTab> = _activeTab.asStateFlow()

    private val _selectedCategory = MutableStateFlow(ImagineCategory.ALL)
    val selectedCategory: StateFlow<ImagineCategory> = _selectedCategory.asStateFlow()

    private val _selectedTemplate = MutableStateFlow<ImagineStyleTemplate?>(null)
    val selectedTemplate: StateFlow<ImagineStyleTemplate?> = _selectedTemplate.asStateFlow()

    private val _prompt = MutableStateFlow("")
    val prompt: StateFlow<String> = _prompt.asStateFlow()

    private val _selectedAspectRatio = MutableStateFlow("1:1")
    val selectedAspectRatio: StateFlow<String> = _selectedAspectRatio.asStateFlow()

    private val _selectedStyle = MutableStateFlow("None")
    val selectedStyle: StateFlow<String> = _selectedStyle.asStateFlow()

    private val _inputImageUri = MutableStateFlow<Uri?>(null)
    val inputImageUri: StateFlow<Uri?> = _inputImageUri.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _latestGeneratedItem = MutableStateFlow<GeneratedImageItem?>(null)
    val latestGeneratedItem: StateFlow<GeneratedImageItem?> = _latestGeneratedItem.asStateFlow()

    private val _selectedDetailItem = MutableStateFlow<GeneratedImageItem?>(null)
    val selectedDetailItem: StateFlow<GeneratedImageItem?> = _selectedDetailItem.asStateFlow()

    private val _statusNotice = MutableStateFlow<String?>(null)
    val statusNotice: StateFlow<String?> = _statusNotice.asStateFlow()

    private var activeGenerationJob: Job? = null

    private val surpriseSubjects = listOf(
        "A serene glass observatory floating above Nordic fjords at golden hour",
        "An astronaut barista pouring latte art inside a sunlit orbital cafe",
        "A miniature bonsai tree house glowing with warm paper lanterns at dusk",
        "A sleek vintage coupe parked beside a coastal lighthouse in crisp morning light",
        "A cozy rain-washed Tokyo bookshop alley with warm reflections on cobblestones",
        "An artisanal ceramic teacup with swirling galaxies inside the tea",
        "A snow leopard resting on a mossy alpine ridge under dramatic clouds",
        "A futuristic botanical conservatory filled with bioluminescent orchids"
    )

    fun selectTab(tab: ImagineStudioTab) {
        _activeTab.value = tab
    }

    fun selectCategory(category: ImagineCategory) {
        _selectedCategory.value = category
    }

    fun selectTemplate(template: ImagineStyleTemplate?) {
        if (_selectedTemplate.value?.id == template?.id) {
            // Tapping already selected template deselects it
            _selectedTemplate.value = null
            _selectedStyle.value = "None"
        } else {
            _selectedTemplate.value = template
            if (template != null) {
                _selectedStyle.value = template.title
                _selectedAspectRatio.value = template.defaultAspectRatio.ratioString
                _errorMessage.value = null
            } else {
                _selectedStyle.value = "None"
            }
        }
    }

    fun clearTemplate() {
        _selectedTemplate.value = null
        _selectedStyle.value = "None"
    }

    fun setPrompt(newPrompt: String) {
        _prompt.value = newPrompt
        if (_errorMessage.value != null) {
            _errorMessage.value = null
        }
    }

    fun setAspectRatio(ratio: String) {
        _selectedAspectRatio.value = AspectRatio.fromString(ratio).ratioString
    }

    fun setStyle(style: String) {
        _selectedStyle.value = style
        val matched = PromptComposer.templates.firstOrNull {
            it.id.equals(style, ignoreCase = true) || it.title.equals(style, ignoreCase = true)
        }
        _selectedTemplate.value = matched
    }

    fun setInputImageUri(uri: Uri?) {
        _inputImageUri.value = uri
        if (uri != null && _errorMessage.value != null) {
            _errorMessage.value = null
        }
    }

    fun selectDetailItem(item: GeneratedImageItem?) {
        _selectedDetailItem.value = item
    }

    fun clearStatusNotice() {
        _statusNotice.value = null
    }

    fun clearError() {
        _errorMessage.value = null
    }

    fun surpriseMe() {
        val nonPhotoTemplates = PromptComposer.templates.filter { !it.requiresPhoto }
        val chosenTemplate = nonPhotoTemplates.randomOrNull()
        val chosenSubject = surpriseSubjects.random()
        if (chosenTemplate != null) {
            _selectedTemplate.value = chosenTemplate
            _selectedStyle.value = chosenTemplate.title
            _selectedAspectRatio.value = chosenTemplate.defaultAspectRatio.ratioString
        }
        _prompt.value = chosenSubject
        _errorMessage.value = null
    }

    fun canCreate(): Boolean {
        val template = _selectedTemplate.value
        val hasPrompt = _prompt.value.isNotBlank()
        val hasPhoto = _inputImageUri.value != null
        if (template != null && template.requiresPhoto && !hasPhoto) {
            return false
        }
        return hasPrompt || template != null || hasPhoto
    }

    fun generateImage() {
        if (_isGenerating.value) return

        val template = _selectedTemplate.value
        val userPrompt = _prompt.value.trim()
        val photoUri = _inputImageUri.value

        if (template != null && template.requiresPhoto && photoUri == null) {
            _errorMessage.value = "Attach a reference photo to use ${template.title}."
            return
        }

        if (userPrompt.isBlank() && template == null && photoUri == null) {
            _errorMessage.value = "Pick a style or describe what you'd like to create."
            return
        }

        _isGenerating.value = true
        _errorMessage.value = null
        _activeTab.value = ImagineStudioTab.CREATE_CANVAS

        val aspectRatio = AspectRatio.fromString(_selectedAspectRatio.value)
        val styleId = template?.id

        activeGenerationJob = viewModelScope.launch {
            try {
                val result = generationRepository.generateImage(
                    prompt = userPrompt,
                    styleId = styleId,
                    aspectRatio = aspectRatio,
                    inputImageUri = photoUri
                )

                result.onSuccess { generated ->
                    val displayPrompt = when {
                        userPrompt.isNotBlank() -> userPrompt
                        template != null -> template.title
                        else -> "Created image"
                    }
                    val item = GeneratedImageItem(
                        id = generated.id,
                        prompt = displayPrompt,
                        styleName = template?.title ?: "Custom",
                        aspectRatio = generated.aspectRatio.id,
                        filePath = generated.filePath,
                        createdAt = generated.timestamp,
                        width = generated.width,
                        height = generated.height,
                        styleId = generated.styleId
                    )
                    galleryRepository.addImage(item)
                    _latestGeneratedItem.value = item
                    _isGenerating.value = false
                    _errorMessage.value = null
                    _statusNotice.value = "Image ready"
                }.onFailure { err ->
                    if (err is CancellationException) {
                        _isGenerating.value = false
                        return@onFailure
                    }
                    _isGenerating.value = false
                    _errorMessage.value = err.message ?: "Couldn't create your image. Please try again."
                }
            } catch (_: CancellationException) {
                _isGenerating.value = false
            } catch (e: Exception) {
                _isGenerating.value = false
                _errorMessage.value = e.message ?: "Couldn't create your image. Please try again."
            }
        }
    }

    fun cancelGeneration() {
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        _isGenerating.value = false
    }

    /**
     * Loads a generated image as the active reference photo (`inputImageUri`)
     * so the user can type a follow-up edit like "Make it sunset".
     */
    fun editGeneratedImage(item: GeneratedImageItem) {
        val file = File(item.filePath)
        if (!file.exists()) {
            _statusNotice.value = "Image file not found"
            return
        }
        val context = getApplication<Application>()
        val uri = try {
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
        } catch (_: Exception) {
            Uri.fromFile(file)
        }
        _inputImageUri.value = uri
        _activeTab.value = ImagineStudioTab.STUDIO
        _statusNotice.value = "Loaded as reference photo — describe your edit below"
    }

    /**
     * Converts a GeneratedImageItem into a shareable/attachable FileProvider Uri.
     */
    fun getShareableUri(item: GeneratedImageItem): Uri? {
        val file = File(item.filePath)
        if (!file.exists()) return null
        val context = getApplication<Application>()
        return try {
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
        } catch (_: Exception) {
            Uri.fromFile(file)
        }
    }

    /**
     * Saves the generated image to `MediaStore.Images.Media` under `Pictures/SparkAI/spark_imagine_<timestamp>.jpg`.
     */
    fun exportImage(item: GeneratedImageItem) {
        viewModelScope.launch {
            val savedResult = saveToPictures(item)
            savedResult.onSuccess { pathLabel ->
                _statusNotice.value = "Saved to $pathLabel"
                Toast.makeText(getApplication(), "Saved to $pathLabel", Toast.LENGTH_SHORT).show()
            }.onFailure {
                _statusNotice.value = "Couldn't save image"
            }
        }
    }

    private suspend fun saveToPictures(item: GeneratedImageItem): Result<String> = withContext(Dispatchers.IO) {
        try {
            val srcFile = File(item.filePath)
            if (!srcFile.exists()) return@withContext Result.failure(Exception("Source file missing"))
            val context = getApplication<Application>()
            val fileName = "spark_imagine_${item.timestamp}.jpg"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        Environment.DIRECTORY_PICTURES + "/SparkAI"
                    )
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@withContext Result.failure(Exception("Could not create MediaStore entry"))

                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(srcFile).use { input ->
                        input.copyTo(out)
                    }
                }
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                Result.success("Pictures/SparkAI/$fileName")
            } else {
                @Suppress("DEPRECATION")
                val picturesDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "SparkAI"
                )
                if (!picturesDir.exists()) picturesDir.mkdirs()
                val destFile = File(picturesDir, fileName)
                FileInputStream(srcFile).use { input ->
                    FileOutputStream(destFile).use { out ->
                        input.copyTo(out)
                    }
                }
                Result.success(destFile.absolutePath)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun shareImage(item: GeneratedImageItem) {
        galleryRepository.shareImage(item)
    }

    fun deleteImage(id: String) {
        viewModelScope.launch {
            galleryRepository.deleteImage(id)
            if (_latestGeneratedItem.value?.id == id) {
                _latestGeneratedItem.value = null
            }
            if (_selectedDetailItem.value?.id == id) {
                _selectedDetailItem.value = null
            }
            _statusNotice.value = "Image deleted"
        }
    }
}
