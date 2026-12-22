package com.example.data.imagegen

enum class AspectRatio(
    val id: String,
    val label: String,
    val widthRatio: Float,
    val heightRatio: Float,
    val promptHint: String
) {
    SQUARE_1_1(
        id = "1:1",
        label = "1:1",
        widthRatio = 1f,
        heightRatio = 1f,
        promptHint = "balanced 1:1 square frame composition with centered subject harmony"
    ),
    PORTRAIT_3_4(
        id = "3:4",
        label = "3:4",
        widthRatio = 3f,
        heightRatio = 4f,
        promptHint = "vertical 3:4 editorial portrait framing with natural headroom"
    ),
    LANDSCAPE_4_3(
        id = "4:3",
        label = "4:3",
        widthRatio = 4f,
        heightRatio = 3f,
        promptHint = "classic 4:3 horizontal composition with layered foreground and background depth"
    ),
    VERTICAL_9_16(
        id = "9:16",
        label = "9:16",
        widthRatio = 9f,
        heightRatio = 16f,
        promptHint = "tall 9:16 full-bleed vertical frame optimized for mobile display"
    ),
    CINEMA_16_9(
        id = "16:9",
        label = "16:9",
        widthRatio = 16f,
        heightRatio = 9f,
        promptHint = "wide 16:9 widescreen cinematic frame with expansive horizontal staging"
    );

    val ratioFloat: Float
        get() = widthRatio / heightRatio

    val ratioString: String
        get() = id

    val aspectFloat: Float
        get() = ratioFloat

    companion object {
        fun fromId(raw: String?): AspectRatio {
            val cleaned = raw?.trim().orEmpty()
            return entries.firstOrNull {
                it.id.equals(cleaned, ignoreCase = true) ||
                    it.name.equals(cleaned, ignoreCase = true)
            } ?: SQUARE_1_1
        }

        fun fromString(raw: String?): AspectRatio = fromId(raw)
    }
}

enum class ImagineCategory(val label: String) {
    ALL("All"),
    TRENDING("Trending"),
    PORTRAIT("Portrait"),
    THREE_D_TOY("3D & Toy"),
    ANIME_ART("Anime & Art"),
    CINEMATIC("Cinematic"),
    PRODUCT("Product"),
    LOGO_POSTER("Logo & Poster"),
    WALLPAPER("Wallpaper"),
    EDIT_PHOTO("Edit Photo");

    val id: String
        get() = name.lowercase()

    companion object {
        fun fromLabel(label: String?): ImagineCategory {
            val cleaned = label?.trim().orEmpty()
            return entries.firstOrNull { it.label.equals(cleaned, ignoreCase = true) } ?: ALL
        }
    }
}

data class ImagineStyleTemplate(
    val id: String,
    val title: String,
    val category: ImagineCategory,
    val isTrending: Boolean = false,
    val requiresPhoto: Boolean = false,
    val defaultAspectRatio: AspectRatio = AspectRatio.PORTRAIT_3_4,
    val sampleRefinement: String,
    val hiddenStylePrompt: String,
    val previewPrimaryColorHex: Long = 0xFF1D4ED8,
    val previewSecondaryColorHex: Long = 0xFF60A5FA,
    val previewSurfaceColorHex: Long = 0xFFEFF6FF
) {
    val subtitle: String
        get() = sampleRefinement
}

/**
 * Pure prompt composition helper that combines a template's hidden art-direction style prompt,
 * the user's subject/refinement text, optional reference-image guidance, and the aspect-ratio framing hint.
 */
object PromptComposer {

    val templates: List<ImagineStyleTemplate> = listOf(
        ImagineStyleTemplate(
            id = "studio_portrait",
            title = "Studio Portrait",
            category = ImagineCategory.PORTRAIT,
            isTrending = true,
            requiresPhoto = true,
            defaultAspectRatio = AspectRatio.PORTRAIT_3_4,
            sampleRefinement = "confident editorial portrait in warm ivory attire",
            hiddenStylePrompt = "Medium-format 85mm f/1.4 studio portrait photography, soft key octabox lighting with subtle warm rim light, natural skin micro-texture, shallow depth of field, seamless neutral warm-stone backdrop, crisp catchlights, magazine cover color grading",
            previewPrimaryColorHex = 0xFF334155,
            previewSecondaryColorHex = 0xFF94A3B8,
            previewSurfaceColorHex = 0xFFF1F5F9
        ),
        ImagineStyleTemplate(
            id = "collectible_3d_figurine",
            title = "3D Collectible Figure",
            category = ImagineCategory.THREE_D_TOY,
            isTrending = true,
            requiresPhoto = false,
            defaultAspectRatio = AspectRatio.SQUARE_1_1,
            sampleRefinement = "astronaut explorer holding a glowing star lantern",
            hiddenStylePrompt = "Tactile designer vinyl collectible toy figure, smooth matte PVC and satin acrylic materials, soft subsurface scattering, miniature studio cyclorama lighting, physically based rendering, subtle specular highlights, charming proportions, macro lens depth of field",
            previewPrimaryColorHex = 0xFF2563EB,
            previewSecondaryColorHex = 0xFF60A5FA,
            previewSurfaceColorHex = 0xFFEFF6FF
        ),
        ImagineStyleTemplate(
            id = "ghibli_watercolor",
            title = "Storybook Anime",
            category = ImagineCategory.ANIME_ART,
            isTrending = true,
            requiresPhoto = false,
            defaultAspectRatio = AspectRatio.LANDSCAPE_4_3,
            sampleRefinement = "hilltopbakery overlooking a sunlit coastal train",
            hiddenStylePrompt = "Hand-painted theatrical anime background art, gouache and watercolor wash textures, golden hour sunlight filtering through cumulus clouds, lush botanical detail, nostalgic warm palette of sky cerulean and meadow sage, expressive atmospheric perspective",
            previewPrimaryColorHex = 0xFF0284C7,
            previewSecondaryColorHex = 0xFF38BDF8,
            previewSurfaceColorHex = 0xFFF0F9FF
        ),
        ImagineStyleTemplate(
            id = "cinematic_anamorphic",
            title = "Golden Hour Cinema",
            category = ImagineCategory.CINEMATIC,
            isTrending = true,
            requiresPhoto = false,
            defaultAspectRatio = AspectRatio.CINEMA_16_9,
            sampleRefinement = "classic vintage coupe parked along a misty coastal cliff road",
            hiddenStylePrompt = "65mm anamorphic cinema frame, 35mm Kodak Vision3 film grain, warm golden-hour sidelight against deep slate shadows, natural halation on highlights, volumetric coastal mist, shallow depth of field, rich teal-and-amber theatrical color grade",
            previewPrimaryColorHex = 0xFFD97706,
            previewSecondaryColorHex = 0xFFFBBF24,
            previewSurfaceColorHex = 0xFFFFFBEB
        ),
        ImagineStyleTemplate(
            id = "luxury_product_shot",
            title = "Minimal Product Stage",
            category = ImagineCategory.PRODUCT,
            isTrending = true,
            requiresPhoto = false,
            defaultAspectRatio = AspectRatio.SQUARE_1_1,
            sampleRefinement = "frosted glass botanical serum bottle on travertine stone",
            hiddenStylePrompt = "Commercial luxury product photography on sculpted natural travertine stone podium, architectural dappled morning shadows, crisp caustic glass reflections, 100mm macro lens sharpness, clean alabaster and warm sand palette, editorial campaign finish",
            previewPrimaryColorHex = 0xFF57534E,
            previewSecondaryColorHex = 0xFFA8A29E,
            previewSurfaceColorHex = 0xFFFAFAF9
        ),
        ImagineStyleTemplate(
            id = "swiss_poster_design",
            title = "Modern Graphic Poster",
            category = ImagineCategory.LOGO_POSTER,
            isTrending = false,
            requiresPhoto = false,
            defaultAspectRatio = AspectRatio.PORTRAIT_3_4,
            sampleRefinement = "jazz festival emblem with abstract geometric trumpet curves",
            hiddenStylePrompt = "Swiss international typographic grid and mid-century modernist graphic poster art, boldbauhaus geometric forms, tactile archival cotton paper grain, screenprint ink layering, high-contrast vermilion, cobalt blue, and warm off-white palette, razor-sharp vector edges",
            previewPrimaryColorHex = 0xFFDC2626,
            previewSecondaryColorHex = 0xFFF87171,
            previewSurfaceColorHex = 0xFFFEF2F2
        ),
        ImagineStyleTemplate(
            id = "liquid_silk_wallpaper",
            title = "Silk Horizon Wallpaper",
            category = ImagineCategory.WALLPAPER,
            isTrending = true,
            requiresPhoto = false,
            defaultAspectRatio = AspectRatio.VERTICAL_9_16,
            sampleRefinement = "flowing iridescent pearl and sapphire ribbons",
            hiddenStylePrompt = "Abstract architectural fluid sculpture wallpaper, translucent frosted glass and brushed silk ribbons catching soft studio zenith light, smooth gradients of pearl white, ice blue, and deep cobalt, ultra-clean minimalist composition, zero visual clutter",
            previewPrimaryColorHex = 0xFF007AFF,
            previewSecondaryColorHex = 0xFF5AC8FA,
            previewSurfaceColorHex = 0xFFF0F7FF
        ),
        ImagineStyleTemplate(
            id = "photo_relight_retouch",
            title = "Editorial Photo Relight",
            category = ImagineCategory.EDIT_PHOTO,
            isTrending = true,
            requiresPhoto = true,
            defaultAspectRatio = AspectRatio.PORTRAIT_3_4,
            sampleRefinement = "enhance with warm sunset window light and crisp studio clarity",
            hiddenStylePrompt = "High-end editorial photo retouching and natural optical relighting, preserve exact facial identity and composition, add directional golden sunset key light, balanced dynamic range, clean color separation, natural micro-contrast, optical lens clarity",
            previewPrimaryColorHex = 0xFF7C3AED,
            previewSecondaryColorHex = 0xFFA78BFA,
            previewSurfaceColorHex = 0xFFF5F3FF
        ),
        ImagineStyleTemplate(
            id = "plush_felt_diorama",
            title = "Handcrafted Felt World",
            category = ImagineCategory.THREE_D_TOY,
            isTrending = false,
            requiresPhoto = false,
            defaultAspectRatio = AspectRatio.SQUARE_1_1,
            sampleRefinement = "cozy woodland library inside a hollow oak tree",
            hiddenStylePrompt = "Stop-motion miniature diorama crafted from needle-felted merino wool, stitched linen, and warm balsa wood, visible fuzzy fiber textures, warm tungsten practical miniature lamps, tilt-shift macro lens shallow focus, inviting storybook atmosphere",
            previewPrimaryColorHex = 0xFF059669,
            previewSecondaryColorHex = 0xFF34D399,
            previewSurfaceColorHex = 0xFFECFDF5
        ),
        ImagineStyleTemplate(
            id = "monochrome_fine_art",
            title = "Silver Gelatin Portrait",
            category = ImagineCategory.PORTRAIT,
            isTrending = false,
            requiresPhoto = true,
            defaultAspectRatio = AspectRatio.PORTRAIT_3_4,
            sampleRefinement = "dramatic side-lit profile with timeless expression",
            hiddenStylePrompt = "Classic medium-format monochrome silver-gelatin fine art portrait, Rembrandt chiaroscuro lighting, rich tonal range from deep velvet blacks to luminous silver highlights, subtle authentic film grain, timeless gallery aesthetic",
            previewPrimaryColorHex = 0xFF18181B,
            previewSecondaryColorHex = 0xFF71717A,
            previewSurfaceColorHex = 0xFFF4F4F5
        ),
        ImagineStyleTemplate(
            id = "botanical_ink_illustration",
            title = "Architectural Ink & Wash",
            category = ImagineCategory.ANIME_ART,
            isTrending = false,
            requiresPhoto = false,
            defaultAspectRatio = AspectRatio.PORTRAIT_3_4,
            sampleRefinement = "glass conservatory filled with rare alpine orchids",
            hiddenStylePrompt = "Fine-line technical fountain pen ink drawing combined with delicate mineral watercolor washes on cold-press cotton paper, intricate architectural cross-hatching, harmonious sage, ochre, and indigo tones, museum print quality",
            previewPrimaryColorHex = 0xFF0D9488,
            previewSecondaryColorHex = 0xFF2DD4BF,
            previewSurfaceColorHex = 0xFFF0FDFA
        ),
        ImagineStyleTemplate(
            id = "minimal_app_emblem",
            title = "Sculpted Brand Emblem",
            category = ImagineCategory.LOGO_POSTER,
            isTrending = false,
            requiresPhoto = false,
            defaultAspectRatio = AspectRatio.SQUARE_1_1,
            sampleRefinement = "minimalist origami falcon mark in anodized titanium",
            hiddenStylePrompt = "Precision industrial design brand emblem centered on a clean matte neutral surface, machined anodized titanium and translucent sapphire glass layers, soft overhead studio softbox reflection, iconic geometric simplicity, balanced negative space",
            previewPrimaryColorHex = 0xFF4F46E5,
            previewSecondaryColorHex = 0xFF818CF8,
            previewSurfaceColorHex = 0xFFEEF2FF
        ),
        ImagineStyleTemplate(
            id = "alpine_dawn_wallpaper",
            title = "Nordic Peak Vista",
            category = ImagineCategory.WALLPAPER,
            isTrending = false,
            requiresPhoto = false,
            defaultAspectRatio = AspectRatio.VERTICAL_9_16,
            sampleRefinement = "mirror-still fjord reflecting snow-dusted granite peaks at dawn",
            hiddenStylePrompt = "Large-format landscape photography, crystal-clear pre-dawn alpenglow on granite peaks, mirror-calm glacial water reflection, crisp atmospheric clarity, serene pastel rose and deep Nordic slate palette, tranquil negative space for lock-screen legibility",
            previewPrimaryColorHex = 0xFF0369A1,
            previewSecondaryColorHex = 0xFF7DD3FC,
            previewSurfaceColorHex = 0xFFF0F9FF
        ),
        ImagineStyleTemplate(
            id = "watercolor_pet_transform",
            title = "Studio Restyle Photo",
            category = ImagineCategory.EDIT_PHOTO,
            isTrending = false,
            requiresPhoto = true,
            defaultAspectRatio = AspectRatio.SQUARE_1_1,
            sampleRefinement = "transform into a warm hand-painted storybook illustration",
            hiddenStylePrompt = "Artistic studio restyle of the reference photo, faithfully preserving subject pose, proportions, and recognizable features while rendering in expressive hand-painted gouache brushwork, warm luminous lighting, and cohesive gallery color harmony",
            previewPrimaryColorHex = 0xFFEA580C,
            previewSecondaryColorHex = 0xFFFB923C,
            previewSurfaceColorHex = 0xFFFFF7ED
        )
    )

    private val legacyStylePrompts: Map<String, String> = mapOf(
        "photorealistic" to "Ultra-sharp medium-format photography, natural optical lighting, lifelike surface textures, balanced dynamic range, authentic color science",
        "cyberpunk" to "Atmospheric neo-noir futuristic street photography, rain-slicked reflections, volumetric neon rim lighting, anamorphic depth of field",
        "3d glass" to "Refractive sculpted crystal and frosted borosilicate glass, physically based caustic lighting, iridescent dispersion, clean studio backdrop",
        "anime" to "Hand-painted theatrical anime art direction, luminous sky lighting, expressive brushwork, rich atmospheric color harmony",
        "surrealist" to "Poetic fine-art surrealism, dreamlike architectural scale, soft diffused daylight, museum-grade oil and tempera texture",
        "fantasy art" to "Epic concept illustration, dramatic volumetric twilight lighting, intricate craftsmanship, painterly brushwork, rich cinematic atmosphere"
    )

    fun findTemplate(styleIdOrName: String?): ImagineStyleTemplate? {
        if (styleIdOrName.isNullOrBlank()) return null
        val cleaned = styleIdOrName.trim()
        return templates.firstOrNull {
            it.id.equals(cleaned, ignoreCase = true) ||
                it.title.equals(cleaned, ignoreCase = true)
        }
    }

    fun templatesForCategory(category: ImagineCategory): List<ImagineStyleTemplate> {
        return when (category) {
            ImagineCategory.ALL -> templates
            ImagineCategory.TRENDING -> templates.filter { it.isTrending }
            else -> templates.filter { it.category == category }
        }
    }

    /**
     * Pure function that combines:
     * 1. Optional reference-image instruction when [hasInputImage] is true,
     * 2. User refinement prompt (or the template's sample refinement if user prompt is blank and a template is chosen),
     * 3. Template hidden art-direction style prompt (or [customHiddenStylePrompt] / legacy style mapping),
     * 4. Aspect-ratio composition hint.
     */
    fun compose(
        userPrompt: String,
        styleId: String? = null,
        customHiddenStylePrompt: String? = null,
        aspectRatio: AspectRatio = AspectRatio.SQUARE_1_1,
        hasInputImage: Boolean = false
    ): String {
        val trimmedUser = userPrompt.trim().replace(Regex("\\s+"), " ")
        val matchedTemplate = findTemplate(styleId)

        val resolvedSubject = when {
            trimmedUser.isNotEmpty() -> trimmedUser
            matchedTemplate != null -> matchedTemplate.sampleRefinement
            else -> ""
        }

        if (resolvedSubject.isEmpty() && customHiddenStylePrompt.isNullOrBlank()) {
            return ""
        }

        val resolvedStylePrompt = when {
            !customHiddenStylePrompt.isNullOrBlank() -> customHiddenStylePrompt.trim()
            matchedTemplate != null -> matchedTemplate.hiddenStylePrompt
            !styleId.isNullOrBlank() && !styleId.equals("None", ignoreCase = true) -> {
                legacyStylePrompts[styleId.trim().lowercase()] ?: "${styleId.trim()} aesthetic, refined lighting and crisp detail"
            }
            else -> "Refined studio lighting, crisp detail, natural color harmony"
        }

        val builder = StringBuilder()
        if (hasInputImage) {
            builder.append("Using the attached reference image, preserve the core subject identity, pose, and structure while applying the following creative direction. ")
        }
        if (resolvedSubject.isNotEmpty()) {
            builder.append("Subject: ").append(resolvedSubject.trimEnd('.')).append(". ")
        }
        if (resolvedStylePrompt.isNotEmpty()) {
            builder.append("Visual direction: ").append(resolvedStylePrompt.trimEnd('.')).append(". ")
        }
        builder.append("Framing: ").append(aspectRatio.promptHint).append(".")

        return builder.toString().replace(Regex("\\s+"), " ").trim()
    }
}

private const val NT = 0
