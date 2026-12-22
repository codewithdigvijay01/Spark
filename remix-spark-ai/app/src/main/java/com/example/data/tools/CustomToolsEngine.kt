package com.example.data.tools

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.example.R
import com.example.data.gemini.GeminiRestClient
import com.example.data.local.CustomToolEntity
import com.example.data.local.SparkDatabase
import com.example.ui.screens.main.SelectedTool
import com.example.util.UiPrefs
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

enum class ToolFieldType(val storageKey: String, val label: String) {
    TEXT("text", "Text"),
    LONG_TEXT("long_text", "Long text"),
    CHOICE("choice", "Choice"),
    NUMBER("number", "Number"),
    IMAGE("image", "Image");

    companion object {
        fun fromKey(key: String?): ToolFieldType =
            entries.firstOrNull {
                it.storageKey.equals(key, ignoreCase = true) ||
                    it.label.equals(key, ignoreCase = true)
            } ?: TEXT
    }
}

enum class ToolOutputFormat(val storageKey: String, val label: String, val promptDirective: String) {
    MARKDOWN("markdown", "Markdown", "Format the response in clean, structured Markdown with clear headings."),
    BULLET_LIST("bullet_list", "Bullet list", "Format the response strictly as a concise, scannable bulleted list."),
    TABLE("table", "Table", "Format the response using a clean Markdown comparison/data table.");

    companion object {
        fun fromKey(key: String?): ToolOutputFormat =
            entries.firstOrNull {
                it.storageKey.equals(key, ignoreCase = true) ||
                    it.label.equals(key, ignoreCase = true)
            } ?: MARKDOWN
    }
}

data class CustomToolField(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val type: ToolFieldType = ToolFieldType.TEXT,
    val defaultValue: String = "",
    val options: List<String> = emptyList(), // used when type == CHOICE
    val placeholder: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("label", label)
        put("type", type.storageKey)
        put("defaultValue", defaultValue)
        put("options", JSONArray(options))
        put("placeholder", placeholder)
    }

    companion object {
        fun fromJson(obj: JSONObject): CustomToolField? {
            val label = obj.optString("label").trim()
            if (label.isEmpty()) return null
            val opts = mutableListOf<String>()
            obj.optJSONArray("options")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val item = arr.optString(i).trim()
                    if (item.isNotEmpty()) opts.add(item)
                }
            }
            return CustomToolField(
                id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                label = label.take(60),
                type = ToolFieldType.fromKey(obj.optString("type", "text")),
                defaultValue = obj.optString("defaultValue", ""),
                options = opts,
                placeholder = obj.optString("placeholder", "")
            )
        }
    }
}

data class BuiltInGuidedTool(
    val id: String,
    val name: String,
    val category: String, // "Writing", "Life", "Work"
    val description: String,
    val iconName: String,
    val colorHex: String,
    val systemInstruction: String,
    val fields: List<CustomToolField>,
    val supportsPdfExport: Boolean = false
) {
    fun buildPrompt(fieldValues: Map<String, String>, advancedFreeText: String = ""): String {
        return buildString {
            appendLine("[Tool: $name]")
            fields.forEach { field ->
                val v = fieldValues[field.id]?.trim().takeUnless { it.isNullOrEmpty() }
                    ?: field.defaultValue.trim()
                if (v.isNotEmpty()) {
                    appendLine("- ${field.label}: $v")
                }
            }
            if (advancedFreeText.isNotBlank()) {
                appendLine("- Additional instructions: ${advancedFreeText.trim()}")
            }
        }.trim()
    }

    fun toSelectedTool(fieldValues: Map<String, String>, advancedFreeText: String = ""): SelectedTool {
        val builtPrompt = buildPrompt(fieldValues, advancedFreeText)
        return SelectedTool(
            id = id,
            label = name,
            prompt = "$systemInstruction\n\n$builtPrompt"
        )
    }
}

data class CustomToolModel(
    val id: String = UUID.randomUUID().toString(),
    val userId: String = "local_user",
    val name: String,
    val iconName: String = "sparkles",
    val colorHex: String = "#2563EB",
    val description: String = "",
    val instruction: String, // max 1500 chars
    val fields: List<CustomToolField> = emptyList(), // up to 5 input fields
    val outputFormat: ToolOutputFormat = ToolOutputFormat.MARKDOWN,
    val sampleInput: String = "",
    val isImported: Boolean = false,
    val isTrusted: Boolean = true,
    val allowMemoryAccess: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toFieldsJson(): String {
        return try {
            val arr = JSONArray()
            fields.take(5).forEach { arr.put(it.toJson()) }
            arr.toString()
        } catch (_: Exception) {
            val adapter = moshi.adapter<List<CustomToolField>>(
                com.squareup.moshi.Types.newParameterizedType(List::class.java, CustomToolField::class.java)
            )
            adapter.toJson(fields.take(5))
        }
    }

    fun toEntity(): CustomToolEntity = CustomToolEntity(
        id = id,
        uid = userId.ifBlank { "local_user" },
        name = name.take(80),
        iconName = iconName,
        colorHex = colorHex,
        description = description.take(300),
        instruction = instruction.take(1500),
        fieldsJson = toFieldsJson(),
        outputFormat = outputFormat.storageKey,
        sampleInput = sampleInput.take(1000),
        isImported = isImported,
        isTrusted = isTrusted,
        allowMemoryAccess = allowMemoryAccess,
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun toShareJson(): String {
        return try {
            JSONObject().apply {
                put("name", name.take(80))
                put("iconName", iconName)
                put("colorHex", colorHex)
                put("description", description.take(300))
                put("instruction", instruction.take(1500))
                put("fields", JSONArray().apply { fields.take(5).forEach { put(it.toJson()) } })
                put("outputFormat", outputFormat.storageKey)
                put("sampleInput", sampleInput.take(1000))
            }.toString()
        } catch (_: Exception) {
            moshi.adapter(CustomToolModel::class.java).toJson(this.copy(fields = fields.take(5)))
        }
    }

    fun toDeepLinkUri(): String {
        val encoded = java.util.Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(toShareJson().toByteArray(Charsets.UTF_8))
        return "spark://tool?data=$encoded"
    }

    fun buildPrompt(fieldValues: Map<String, String>, advancedFreeText: String = ""): String {
        return buildString {
            appendLine("[Custom Tool: $name]")
            fields.take(5).forEach { field ->
                val v = fieldValues[field.id]?.trim().takeUnless { it.isNullOrEmpty() }
                    ?: field.defaultValue.trim()
                if (v.isNotEmpty()) {
                    appendLine("- ${field.label}: $v")
                }
            }
            if (advancedFreeText.isNotBlank()) {
                appendLine("- Details: ${advancedFreeText.trim()}")
            } else if (fields.isEmpty() && sampleInput.isNotBlank()) {
                appendLine("- Input: $sampleInput")
            }
        }.trim()
    }

    fun buildSystemInstruction(): String {
        return buildString {
            appendLine("[CUSTOM TOOL ACTIVE: $name]")
            appendLine(instruction.take(1500))
            appendLine(outputFormat.promptDirective)
        }.trim()
    }

    companion object {
        private val moshi: com.squareup.moshi.Moshi by lazy {
            com.squareup.moshi.Moshi.Builder()
                .addLast(com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory())
                .build()
        }

        fun fromEntity(entity: CustomToolEntity): CustomToolModel {
            val parsedFields = mutableListOf<CustomToolField>()
            try {
                val arr = JSONArray(entity.fieldsJson)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    CustomToolField.fromJson(obj)?.let { parsedFields.add(it) }
                }
            } catch (_: Exception) {
                try {
                    val adapter = moshi.adapter<List<CustomToolField>>(
                        com.squareup.moshi.Types.newParameterizedType(List::class.java, CustomToolField::class.java)
                    )
                    adapter.fromJson(entity.fieldsJson)?.let { parsedFields.addAll(it) }
                } catch (_: Exception) {
                }
            }
            return CustomToolModel(
                id = entity.id,
                userId = entity.uid,
                name = entity.name,
                iconName = entity.iconName,
                colorHex = entity.colorHex,
                description = entity.description,
                instruction = entity.instruction.take(1500),
                fields = parsedFields.take(5),
                outputFormat = ToolOutputFormat.fromKey(entity.outputFormat),
                sampleInput = entity.sampleInput,
                isImported = entity.isImported,
                isTrusted = entity.isTrusted,
                allowMemoryAccess = entity.allowMemoryAccess,
                createdAt = entity.createdAt,
                updatedAt = entity.updatedAt
            )
        }

        fun fromSharePayload(rawPayload: String): CustomToolModel? {
            val trimmed = rawPayload.trim()
            if (trimmed.isEmpty()) return null
            val jsonStr = try {
                if (trimmed.startsWith("spark://tool", ignoreCase = true)) {
                    val dataParam = trimmed.substringAfter("data=", "").substringBefore("&").ifBlank {
                        try { Uri.parse(trimmed)?.getQueryParameter("data").orEmpty() } catch (_: Exception) { "" }
                    }
                    String(
                        java.util.Base64.getUrlDecoder().decode(dataParam),
                        Charsets.UTF_8
                    )
                } else if (trimmed.startsWith("{")) {
                    trimmed
                } else {
                    String(
                        java.util.Base64.getUrlDecoder().decode(trimmed),
                        Charsets.UTF_8
                    )
                }
            } catch (_: Exception) {
                trimmed
            }

            val start = jsonStr.indexOf('{')
            val end = jsonStr.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            val cleanJson = jsonStr.substring(start, end + 1)

            return try {
                val obj = JSONObject(cleanJson)
                val name = obj.optString("name").trim()
                val instruction = obj.optString("instruction").trim()
                if (name.isEmpty() || instruction.isEmpty()) return null
                val parsedFields = mutableListOf<CustomToolField>()
                obj.optJSONArray("fields")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val fObj = arr.optJSONObject(i) ?: continue
                        CustomToolField.fromJson(fObj)?.let { parsedFields.add(it) }
                    }
                }
                // Imported tools start untrusted (`isTrusted = false`) and NEVER get memory access unless allowed (`allowMemoryAccess = false`)
                CustomToolModel(
                    id = UUID.randomUUID().toString(),
                    name = name.take(80),
                    iconName = obj.optString("iconName", "sparkles"),
                    colorHex = obj.optString("colorHex", "#2563EB"),
                    description = obj.optString("description", "").take(300),
                    instruction = instruction.take(1500),
                    fields = parsedFields.take(5),
                    outputFormat = ToolOutputFormat.fromKey(obj.optString("outputFormat", "markdown")),
                    sampleInput = obj.optString("sampleInput", "").take(1000),
                    isImported = true,
                    isTrusted = false,
                    allowMemoryAccess = false
                )
            } catch (_: Exception) {
                try {
                    val decoded = moshi.adapter(CustomToolModel::class.java).fromJson(cleanJson) ?: return null
                    if (decoded.name.isBlank() || decoded.instruction.isBlank()) return null
                    decoded.copy(
                        id = UUID.randomUUID().toString(),
                        name = decoded.name.take(80),
                        description = decoded.description.take(300),
                        instruction = decoded.instruction.take(1500),
                        fields = decoded.fields.take(5),
                        sampleInput = decoded.sampleInput.take(1000),
                        isImported = true,
                        isTrusted = false,
                        allowMemoryAccess = false
                    )
                } catch (_: Exception) {
                    null
                }
            }
        }
    }
}

object CustomToolsEngine {

    const val MAX_INSTRUCTION_LENGTH = 1500
    const val MAX_FIELDS_COUNT = 5

    val TOOL_COLOR_OPTIONS = listOf(
        "#2563EB", // Royal Blue
        "#7C3AED", // Violet
        "#059669", // Emerald
        "#EA580C", // Orange
        "#DC2626", // Red
        "#0891B2"  // Cyan
    )

    val TOOL_ICON_OPTIONS = listOf(
        "sparkles",
        "code",
        "edit",
        "work",
        "school",
        "travel"
    )

    /**
     * PART A: 14 BUILT-IN GUIDED TOOLS across Writing (7), Life (4), and Work (3).
     * Each has 2 to 5 fields with sensible defaults, plus an "Advanced" free-text option.
     */
    val BUILT_IN_GUIDED_TOOLS: List<BuiltInGuidedTool> = listOf(
        // WRITING (7)
        BuiltInGuidedTool(
            id = "builtin_email_writer",
            name = "Email writer",
            category = "Writing",
            description = "Write polished emails tailored by tone, length, and recipient",
            iconName = "edit",
            colorHex = "#2563EB",
            systemInstruction = "Write a clear, natural, ready-to-send email with a strong Subject line matching the requested tone, length, and recipient.",
            fields = listOf(
                CustomToolField("recipient", "Recipient", ToolFieldType.TEXT, defaultValue = "Hiring Manager", placeholder = "Who is this email for?"),
                CustomToolField("tone", "Tone", ToolFieldType.CHOICE, defaultValue = "Professional", options = listOf("Professional", "Friendly", "Persuasive", "Concise", "Apologetic")),
                CustomToolField("length", "Length", ToolFieldType.CHOICE, defaultValue = "Medium", options = listOf("Short", "Medium", "Detailed")),
                CustomToolField("topic", "Key message", ToolFieldType.LONG_TEXT, defaultValue = "Following up on our project timeline and next milestones")
            )
        ),
        BuiltInGuidedTool(
            id = "builtin_resume_cover_letter",
            name = "Resume and cover letter",
            category = "Writing",
            description = "Tailor an ATS-friendly resume & cover letter and export as PDF",
            iconName = "work",
            colorHex = "#7C3AED",
            systemInstruction = "Create a tailored, impact-driven Resume section (with quantified bullet points) and a matching Cover Letter ready for PDF export.",
            supportsPdfExport = true,
            fields = listOf(
                CustomToolField("role", "Target Role", ToolFieldType.TEXT, defaultValue = "Senior Android Engineer"),
                CustomToolField("company", "Company", ToolFieldType.TEXT, defaultValue = "Tech Company"),
                CustomToolField("experience", "Years & Key Skills", ToolFieldType.LONG_TEXT, defaultValue = "4+ years in Kotlin, Jetpack Compose, Room, and Firebase"),
                CustomToolField("document_type", "Output", ToolFieldType.CHOICE, defaultValue = "Both Resume & Cover Letter", options = listOf("Both Resume & Cover Letter", "Resume Only", "Cover Letter Only"))
            )
        ),
        BuiltInGuidedTool(
            id = "builtin_grammar_fixer",
            name = "Grammar fixer",
            category = "Writing",
            description = "Fix grammar, spelling, and flow while keeping your natural voice",
            iconName = "edit",
            colorHex = "#059669",
            systemInstruction = "Fix all grammar, punctuation, and awkward phrasing in the provided text. Show the corrected version first, followed by a brief bullet list of key improvements.",
            fields = listOf(
                CustomToolField("text", "Text to fix", ToolFieldType.LONG_TEXT, defaultValue = "Me and my team has completed the release yesterday and we wants your feedback."),
                CustomToolField("style", "Style", ToolFieldType.CHOICE, defaultValue = "Natural & Clear", options = listOf("Natural & Clear", "Academic", "Business Formal", "Casual"))
            )
        ),
        BuiltInGuidedTool(
            id = "builtin_paraphraser",
            name = "Paraphraser",
            category = "Writing",
            description = "Rewrite sentences for clarity, fluency, or a fresh tone",
            iconName = "sparkles",
            colorHex = "#0891B2",
            systemInstruction = "Paraphrase the input text in the chosen mode while preserving its core meaning. Provide 3 distinct variations.",
            fields = listOf(
                CustomToolField("text", "Original text", ToolFieldType.LONG_TEXT, defaultValue = "Artificial intelligence helps teams automate repetitive tasks and focus on creative problem solving."),
                CustomToolField("mode", "Rewrite mode", ToolFieldType.CHOICE, defaultValue = "Fluency", options = listOf("Fluency", "Shorter", "Simpler", "More Formal", "Creative"))
            )
        ),
        BuiltInGuidedTool(
            id = "builtin_captions_hashtags",
            name = "Captions and hashtags",
            category = "Writing",
            description = "Engaging captions and trending hashtags for Instagram & YouTube",
            iconName = "sparkles",
            colorHex = "#EA580C",
            systemInstruction = "Generate 3 high-engagement captions plus a curated block of relevant hashtags tailored to the selected platform.",
            fields = listOf(
                CustomToolField("platform", "Platform", ToolFieldType.CHOICE, defaultValue = "Instagram", options = listOf("Instagram", "YouTube", "LinkedIn", "X / Shorts")),
                CustomToolField("topic", "Post or video topic", ToolFieldType.TEXT, defaultValue = "Behind the scenes of building a mobile app"),
                CustomToolField("vibe", "Vibe", ToolFieldType.CHOICE, defaultValue = "Witty & Engaging", options = listOf("Witty & Engaging", "Minimal & Aesthetic", "Educational", "Hype"))
            )
        ),
        BuiltInGuidedTool(
            id = "builtin_video_script",
            name = "Video script",
            category = "Writing",
            description = "Hook, outline, and full spoken script for Reels, Shorts, or YouTube",
            iconName = "edit",
            colorHex = "#DC2626",
            systemInstruction = "Write a complete video production package with: 1) Scroll-stopping Hook (first 5 seconds), 2) Structured Outline, and 3) Full Word-for-Word Script with visual cues.",
            fields = listOf(
                CustomToolField("topic", "Video topic", ToolFieldType.TEXT, defaultValue = "5 productivity habits that actually work"),
                CustomToolField("format", "Format & Duration", ToolFieldType.CHOICE, defaultValue = "60s Short / Reel", options = listOf("60s Short / Reel", "8-min YouTube Video", "3-min Explainer")),
                CustomToolField("audience", "Target audience", ToolFieldType.TEXT, defaultValue = "Students and young professionals")
            )
        ),
        BuiltInGuidedTool(
            id = "builtin_product_description",
            name = "Product description",
            category = "Writing",
            description = "Conversion-focused product copy with benefits and specs",
            iconName = "work",
            colorHex = "#2563EB",
            systemInstruction = "Write a compelling product title, a hook paragraph, 5 benefit-driven bullet points, and a call to action.",
            fields = listOf(
                CustomToolField("product", "Product name", ToolFieldType.TEXT, defaultValue = "AeroPulse Wireless Earbuds"),
                CustomToolField("features", "Key features", ToolFieldType.LONG_TEXT, defaultValue = "40h battery, active noise cancellation, sweatproof, 10-min fast charge"),
                CustomToolField("buyer", "Target buyer", ToolFieldType.TEXT, defaultValue = "Commuters and runners")
            )
        ),

        // LIFE (4)
        BuiltInGuidedTool(
            id = "builtin_travel_planner",
            name = "Travel planner",
            category = "Life",
            description = "Day-by-day itinerary customized for days, budget, and interests",
            iconName = "travel",
            colorHex = "#0891B2",
            systemInstruction = "Create a practical day-by-day travel itinerary including morning/afternoon/evening plans, local food spots, estimated costs, and transit tips.",
            fields = listOf(
                CustomToolField("destination", "Destination", ToolFieldType.TEXT, defaultValue = "Kyoto & Osaka, Japan"),
                CustomToolField("days", "Number of days", ToolFieldType.NUMBER, defaultValue = "5"),
                CustomToolField("budget", "Budget", ToolFieldType.CHOICE, defaultValue = "Mid-range", options = listOf("Budget / Backpacker", "Mid-range", "Luxury")),
                CustomToolField("interests", "Interests", ToolFieldType.TEXT, defaultValue = "Street food, temples, scenic walks, photography")
            )
        ),
        BuiltInGuidedTool(
            id = "builtin_recipe_generator",
            name = "Recipe from a photo or ingredients",
            category = "Life",
            description = "Turn fridge ingredients or a food photo into a step-by-step recipe",
            iconName = "sparkles",
            colorHex = "#059669",
            systemInstruction = "Create a delicious, easy-to-follow recipe using the provided ingredients or photo, including prep time, cook time, macros estimate, and numbered cooking steps.",
            fields = listOf(
                CustomToolField("ingredients", "Available ingredients", ToolFieldType.LONG_TEXT, defaultValue = "Paneer, spinach, garlic, tomatoes, cream, and rice"),
                CustomToolField("diet", "Dietary preference", ToolFieldType.CHOICE, defaultValue = "High Protein", options = listOf("Any", "Vegetarian", "High Protein", "Vegan", "Low Carb")),
                CustomToolField("time", "Max cooking time", ToolFieldType.CHOICE, defaultValue = "25 minutes", options = listOf("15 minutes", "25 minutes", "45 minutes"))
            )
        ),
        BuiltInGuidedTool(
            id = "builtin_study_planner",
            name = "Study planner",
            category = "Life",
            description = "Realistic revision schedule with active recall and spaced breaks",
            iconName = "school",
            colorHex = "#7C3AED",
            systemInstruction = "Build a structured study timetable using Pomodoro and spaced repetition blocks, tailored to the exam date and daily hours available.",
            fields = listOf(
                CustomToolField("subjects", "Subjects / Topics", ToolFieldType.LONG_TEXT, defaultValue = "Calculus, Organic Chemistry, and Mechanics"),
                CustomToolField("days_left", "Days until exam", ToolFieldType.NUMBER, defaultValue = "14"),
                CustomToolField("hours_per_day", "Hours per day", ToolFieldType.NUMBER, defaultValue = "4")
            )
        ),
        BuiltInGuidedTool(
            id = "builtin_gift_ideas",
            name = "Gift ideas",
            category = "Life",
            description = "Thoughtful, personalized gift ideas for any occasion and budget",
            iconName = "sparkles",
            colorHex = "#EA580C",
            systemInstruction = "Suggest 6 thoughtful, specific gift ideas with price estimates, why the person will love each one, and a personal card message idea.",
            fields = listOf(
                CustomToolField("recipient", "Who is it for?", ToolFieldType.TEXT, defaultValue = "Best friend turning 25"),
                CustomToolField("interests", "Their hobbies & tastes", ToolFieldType.TEXT, defaultValue = "Specialty coffee, sci-fi books, mechanical keyboards"),
                CustomToolField("budget", "Budget range", ToolFieldType.CHOICE, defaultValue = "₹1,500 – ₹4,000 ($20–$50)", options = listOf("Under ₹1,500 ($20)", "₹1,500 – ₹4,000 ($20–$50)", "₹4,000+ ($50+)"))
            )
        ),

        // WORK (3)
        BuiltInGuidedTool(
            id = "builtin_meeting_minutes",
            name = "Meeting minutes",
            category = "Work",
            description = "Turn raw meeting notes or a voice note into clean minutes & action items",
            iconName = "work",
            colorHex = "#2563EB",
            systemInstruction = "Transform the meeting transcript or notes into structured Meeting Minutes with: 1) Executive Summary, 2) Key Decisions, 3) Open Questions, and 4) Action Items with Owners.",
            fields = listOf(
                CustomToolField("title", "Meeting title", ToolFieldType.TEXT, defaultValue = "Weekly Product & Engineering Sync"),
                CustomToolField("notes", "Raw notes or transcript", ToolFieldType.LONG_TEXT, defaultValue = "Discussed Q3 mobile launch. Priya will finalize onboarding designs by Wednesday. Rahul is fixing the sync retry bug. Marketing review set for Friday.")
            )
        ),
        BuiltInGuidedTool(
            id = "builtin_business_name_ideas",
            name = "Business name ideas",
            category = "Work",
            description = "Memorable brand names, taglines, and domain ideas",
            iconName = "sparkles",
            colorHex = "#7C3AED",
            systemInstruction = "Generate 10 distinctive, brandable business names grouped by style, each with a 1-line tagline and `.com` / `.ai` domain suggestions.",
            fields = listOf(
                CustomToolField("industry", "What does the business do?", ToolFieldType.TEXT, defaultValue = "AI-powered study and note-taking app for students"),
                CustomToolField("style", "Name style", ToolFieldType.CHOICE, defaultValue = "Modern & Short", options = listOf("Modern & Short", "Playful", "Classic & Trustworthy", "Tech / Futuristic")),
                CustomToolField("keywords", "Optional keywords", ToolFieldType.TEXT, defaultValue = "spark, mind, note, flow")
            )
        ),
        BuiltInGuidedTool(
            id = "builtin_interview_prep",
            name = "Interview prep",
            category = "Work",
            description = "Interactive mock interviewer that asks questions one by one and gives feedback",
            iconName = "work",
            colorHex = "#059669",
            systemInstruction = "Act as an expert hiring manager conducting a realistic mock interview. Ask ONE question at a time for the target role. After the user answers, give constructive STAR-method feedback and ask the next question.",
            fields = listOf(
                CustomToolField("role", "Target role", ToolFieldType.TEXT, defaultValue = "Android Software Engineer"),
                CustomToolField("round", "Interview type", ToolFieldType.CHOICE, defaultValue = "Technical & Architecture", options = listOf("Technical & Architecture", "Behavioral (STAR)", "System Design", "Product Sense")),
                CustomToolField("level", "Experience level", ToolFieldType.CHOICE, defaultValue = "Mid-Senior", options = listOf("Intern / Entry", "Mid-Senior", "Staff / Lead"))
            )
        )
    )

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _customTools = MutableStateFlow<List<CustomToolModel>>(emptyList())
    val customTools: StateFlow<List<CustomToolModel>> = _customTools.asStateFlow()

    private var toolsListener: ListenerRegistration? = null
    private var activeUid: String? = null

    fun isFeatureEnabled(): Boolean = UiPrefs.customToolsEnabledFlow.value

    fun findBuiltInTool(id: String?): BuiltInGuidedTool? {
        if (id.isNullOrBlank()) return null
        return BUILT_IN_GUIDED_TOOLS.firstOrNull { it.id == id }
    }

    fun findCustomTool(id: String?): CustomToolModel? {
        if (id.isNullOrBlank()) return null
        val cleanId = id.removePrefix("custom_tool_")
        return _customTools.value.firstOrNull { it.id == cleanId || it.id == id }
    }

    /**
     * Enforces memory isolation for imported tools:
     * Imported tools NEVER get Spark Memory access unless the user explicitly allowed it (`allowMemoryAccess == true`).
     */
    fun shouldAllowMemoryForTool(selectedToolId: String?): Boolean {
        if (selectedToolId.isNullOrBlank()) return true
        val custom = findCustomTool(selectedToolId) ?: return true
        if (custom.isImported && !custom.allowMemoryAccess) {
            return false
        }
        return true
    }

    fun initializeIfNeeded(context: Context? = null) {
        if (!isFeatureEnabled()) {
            stopListeners()
            return
        }
        if (context == null) return
        val appContext = context.applicationContext ?: context
        val uid = resolveCurrentUid()

        ioScope.launch {
            try {
                val dao = SparkDatabase.getInstance(appContext).chatDao()
                val localTools = dao.getCustomToolsForUserOnce(uid).map { CustomToolModel.fromEntity(it) }
                if (localTools.isNotEmpty()) {
                    _customTools.value = localTools
                }
            } catch (_: Exception) {
            }
        }

        if (uid != "local_user" && activeUid != uid) {
            startFirestoreListener(appContext, uid)
        }
    }

    fun onFeatureFlagChanged(context: Context? = null, enabled: Boolean) {
        if (!enabled) {
            stopListeners()
        } else {
            initializeIfNeeded(context)
        }
    }

    private fun stopListeners() {
        toolsListener?.remove()
        toolsListener = null
        activeUid = null
    }

    private fun resolveCurrentUid(): String {
        return try {
            val user = Firebase.auth.currentUser
            if (user != null && !user.isAnonymous && user.uid.isNotBlank()) user.uid else "local_user"
        } catch (_: Exception) {
            "local_user"
        }
    }

    private fun getFirestore(context: Context): FirebaseFirestore? {
        return try {
            val dbId = context.applicationContext.getString(R.string.firestore_database_id)
            FirebaseFirestore.getInstance(dbId)
        } catch (_: Exception) {
            null
        }
    }

    private fun startFirestoreListener(appContext: Context, uid: String) {
        stopListeners()
        activeUid = uid
        val firestore = getFirestore(appContext) ?: return
        val dao = SparkDatabase.getInstance(appContext).chatDao()

        toolsListener = firestore.collection("users")
            .document(uid)
            .collection("tools")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                val remoteTools = snapshot.documents.mapNotNull { doc ->
                    val name = doc.getString("name") ?: return@mapNotNull null
                    val instruction = doc.getString("instruction") ?: return@mapNotNull null
                    val entity = CustomToolEntity(
                        id = doc.id,
                        uid = uid,
                        name = name,
                        iconName = doc.getString("iconName") ?: "sparkles",
                        colorHex = doc.getString("colorHex") ?: "#2563EB",
                        description = doc.getString("description") ?: "",
                        instruction = instruction,
                        fieldsJson = doc.getString("fieldsJson") ?: "[]",
                        outputFormat = doc.getString("outputFormat") ?: "markdown",
                        sampleInput = doc.getString("sampleInput") ?: "",
                        isImported = doc.getBoolean("isImported") ?: false,
                        isTrusted = doc.getBoolean("isTrusted") ?: true,
                        allowMemoryAccess = doc.getBoolean("allowMemoryAccess") ?: false,
                        createdAt = doc.getLong("createdAt") ?: System.currentTimeMillis(),
                        updatedAt = doc.getLong("updatedAt") ?: System.currentTimeMillis()
                    )
                    CustomToolModel.fromEntity(entity)
                }.sortedByDescending { it.updatedAt }

                if (remoteTools.isNotEmpty()) {
                    _customTools.value = remoteTools
                    ioScope.launch {
                        try {
                            dao.upsertCustomTools(remoteTools.map { it.toEntity() })
                        } catch (_: Exception) {
                        }
                    }
                }
            }
    }

    fun saveCustomTool(context: Context? = null, tool: CustomToolModel): CustomToolModel {
        val uid = resolveCurrentUid()
        val now = System.currentTimeMillis()
        val sanitized = tool.copy(
            userId = uid,
            name = tool.name.trim().ifBlank { "My Custom Tool" }.take(80),
            description = tool.description.trim().take(300),
            instruction = tool.instruction.trim().ifBlank { "Help the user complete their task clearly." }.take(MAX_INSTRUCTION_LENGTH),
            fields = tool.fields.take(MAX_FIELDS_COUNT),
            sampleInput = tool.sampleInput.trim().take(1000),
            updatedAt = now
        )
        val current = _customTools.value.toMutableList()
        val idx = current.indexOfFirst { it.id == sanitized.id }
        if (idx >= 0) {
            current[idx] = sanitized
        } else {
            current.add(0, sanitized)
        }
        _customTools.value = current

        if (context != null) {
            val appContext = context.applicationContext ?: context
            ioScope.launch {
                try {
                    SparkDatabase.getInstance(appContext).chatDao().upsertCustomTool(sanitized.toEntity())
                } catch (_: Exception) {
                }
                if (uid != "local_user") {
                    try {
                        val payload = mapOf(
                            "id" to sanitized.id,
                            "userId" to uid,
                            "name" to sanitized.name,
                            "iconName" to sanitized.iconName,
                            "colorHex" to sanitized.colorHex,
                            "description" to sanitized.description,
                            "instruction" to sanitized.instruction,
                            "fieldsJson" to sanitized.toFieldsJson(),
                            "outputFormat" to sanitized.outputFormat.storageKey,
                            "sampleInput" to sanitized.sampleInput,
                            "isImported" to sanitized.isImported,
                            "isTrusted" to sanitized.isTrusted,
                            "allowMemoryAccess" to sanitized.allowMemoryAccess,
                            "createdAt" to sanitized.createdAt,
                            "updatedAt" to sanitized.updatedAt
                        )
                        getFirestore(appContext)?.collection("users")
                            ?.document(uid)
                            ?.collection("tools")
                            ?.document(sanitized.id)
                            ?.set(payload)
                    } catch (_: Exception) {
                    }
                }
            }
        }
        return sanitized
    }

    fun duplicateCustomTool(context: Context? = null, source: CustomToolModel): CustomToolModel {
        val copy = source.copy(
            id = UUID.randomUUID().toString(),
            name = "${source.name} (Copy)".take(80),
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        return saveCustomTool(context, copy)
    }

    fun deleteCustomTool(context: Context? = null, toolId: String) {
        _customTools.value = _customTools.value.filterNot { it.id == toolId }
        if (context != null) {
            val appContext = context.applicationContext ?: context
            val uid = resolveCurrentUid()
            ioScope.launch {
                try {
                    SparkDatabase.getInstance(appContext).chatDao().deleteCustomTool(toolId)
                } catch (_: Exception) {
                }
                if (uid != "local_user") {
                    try {
                        getFirestore(appContext)?.collection("users")
                            ?.document(uid)
                            ?.collection("tools")
                            ?.document(toolId)
                            ?.delete()
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    fun markImportedToolTrusted(
        context: Context? = null,
        toolId: String,
        allowMemoryAccess: Boolean = false
    ): CustomToolModel? {
        val existing = _customTools.value.firstOrNull { it.id == toolId } ?: return null
        val updated = existing.copy(
            isTrusted = true,
            allowMemoryAccess = allowMemoryAccess,
            updatedAt = System.currentTimeMillis()
        )
        return saveCustomTool(context, updated)
    }

    /**
     * Test panel runner before saving a custom tool.
     */
    suspend fun testCustomToolBeforeSave(
        context: Context? = null,
        toolDraft: CustomToolModel,
        testInput: String,
        customClient: GeminiRestClient? = null
    ): String {
        val sys = toolDraft.buildSystemInstruction()
        val prompt = buildString {
            appendLine(toolDraft.buildPrompt(emptyMap(), testInput.ifBlank { toolDraft.sampleInput }))
        }.trim()

        val client = customClient ?: context?.let { GeminiRestClient(it.applicationContext ?: it) }
        val res = client?.generateQuickResponse(
            systemInstruction = sys,
            userPrompt = prompt,
            preferFlashLite = true,
            maxOutputTokens = 600,
            temperature = 0.35f
        )?.getOrNull().orEmpty()

        if (res.isNotBlank()) return res
        return buildString {
            appendLine("### ${toolDraft.name} (Preview Output)")
            appendLine("- **Input tested:** ${testInput.ifBlank { toolDraft.sampleInput.ifBlank { "Sample input" } }}")
            appendLine("- **Format:** ${toolDraft.outputFormat.label}")
            appendLine("- **Result:** Structured response following instruction: \"${toolDraft.instruction.take(120)}\"")
        }.trim()
    }

    /**
     * PART B AI HELPER: "Describe the tool you want" and Gemini creates the whole definition
     * (name, fields, instruction, outputFormat, sampleInput).
     */
    suspend fun generateToolFromSentence(
        context: Context? = null,
        descriptionSentence: String,
        customClient: GeminiRestClient? = null
    ): CustomToolModel {
        val cleanSentence = descriptionSentence.trim().ifBlank { "Create a tool that summarizes articles into bullet points" }
        val systemInstruction = """
You are Spark AI's Custom Tool Architect.
Given a user's one-sentence description of a tool they want, generate a complete Custom Tool JSON definition:
{
  "name": "Short tool name (2-4 words)",
  "iconName": "sparkles|code|edit|work|school|travel",
  "colorHex": "#2563EB|#7C3AED|#059669|#EA580C|#DC2626|#0891B2",
  "description": "One-sentence summary of what the tool does",
  "instruction": "Clear, detailed system prompt for the AI (max 1500 chars)",
  "outputFormat": "markdown|bullet_list|table",
  "sampleInput": "A realistic sample input to test the tool",
  "fields": [
    {"label": "Field 1", "type": "text|long_text|choice|number", "defaultValue": "...", "options": ["opt1", "opt2"]}
  ]
}
Return ONLY valid JSON. Include 2 to 4 useful input fields.
        """.trimIndent()

        val client = customClient ?: context?.let { GeminiRestClient(it.applicationContext ?: it) }
        val rawJson = client?.generateQuickResponse(
            systemInstruction = systemInstruction,
            userPrompt = "Build a custom tool for: $cleanSentence",
            jsonMode = true,
            preferFlashLite = true,
            maxOutputTokens = 1000,
            temperature = 0.3f
        )?.getOrNull().orEmpty()

        return parseGeneratedToolJson(rawJson, cleanSentence)
    }

    fun parseGeneratedToolJson(raw: String, fallbackSentence: String): CustomToolModel {
        val trimmed = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        if (trimmed.isNotEmpty()) {
            try {
                val start = trimmed.indexOf('{')
                val end = trimmed.lastIndexOf('}')
                if (start >= 0 && end > start) {
                    val obj = JSONObject(trimmed.substring(start, end + 1))
                    val name = obj.optString("name").trim()
                    val instruction = obj.optString("instruction").trim()
                    if (name.isNotEmpty() && instruction.isNotEmpty()) {
                        val fields = mutableListOf<CustomToolField>()
                        obj.optJSONArray("fields")?.let { arr ->
                            for (i in 0 until arr.length()) {
                                val fObj = arr.optJSONObject(i) ?: continue
                                CustomToolField.fromJson(fObj)?.let { fields.add(it) }
                            }
                        }
                        if (fields.isEmpty()) {
                            fields.add(
                                CustomToolField(
                                    label = "Main input",
                                    type = ToolFieldType.LONG_TEXT,
                                    defaultValue = obj.optString("sampleInput", fallbackSentence)
                                )
                            )
                        }
                        return CustomToolModel(
                            userId = resolveCurrentUid(),
                            name = name.take(80),
                            iconName = obj.optString("iconName", "sparkles"),
                            colorHex = obj.optString("colorHex", "#2563EB"),
                            description = obj.optString("description", fallbackSentence).take(300),
                            instruction = instruction.take(MAX_INSTRUCTION_LENGTH),
                            fields = fields.take(MAX_FIELDS_COUNT),
                            outputFormat = ToolOutputFormat.fromKey(obj.optString("outputFormat", "markdown")),
                            sampleInput = obj.optString("sampleInput", fallbackSentence).take(1000)
                        )
                    }
                }
            } catch (_: Exception) {
            }
        }

        // Deterministic fallback from one sentence
        val words = fallbackSentence
            .replace(Regex("^(?i)(create|make|build|i want|a|an|tool|that|to|for)\\s+"), "")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
        val shortName = words.take(3).joinToString(" ") { w ->
            w.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        }.ifBlank { "Smart Assistant Tool" }

        return CustomToolModel(
            userId = resolveCurrentUid(),
            name = shortName.take(80),
            iconName = "sparkles",
            colorHex = "#2563EB",
            description = fallbackSentence.take(300),
            instruction = "You are '$shortName'. Goal: $fallbackSentence. Provide a structured, practical, high-signal response tailored to the user's input fields.",
            fields = listOf(
                CustomToolField(
                    label = "Input details",
                    type = ToolFieldType.LONG_TEXT,
                    defaultValue = "Sample input for $shortName"
                ),
                CustomToolField(
                    label = "Tone",
                    type = ToolFieldType.CHOICE,
                    defaultValue = "Clear & Practical",
                    options = listOf("Clear & Practical", "Detailed", "Concise")
                )
            ),
            outputFormat = when {
                fallbackSentence.contains("table", ignoreCase = true) -> ToolOutputFormat.TABLE
                fallbackSentence.contains("bullet", ignoreCase = true) || fallbackSentence.contains("list", ignoreCase = true) -> ToolOutputFormat.BULLET_LIST
                else -> ToolOutputFormat.MARKDOWN
            },
            sampleInput = "Run $shortName on a realistic example"
        )
    }

    /**
     * Generates a deterministic 21x21 QR-like visual matrix from a share link/JSON payload
     * for rendering the custom tool QR code in `CustomToolShareSheet`.
     */
    fun generateQrMatrix(payload: String, size: Int = 21): Array<BooleanArray> {
        val matrix = Array(size) { BooleanArray(size) }

        fun drawFinderPattern(startR: Int, startC: Int) {
            for (r in 0..6) {
                for (c in 0..6) {
                    val isBorder = r == 0 || r == 6 || c == 0 || c == 6
                    val isInner = r in 2..4 && c in 2..4
                    matrix[startR + r][startC + c] = isBorder || isInner
                }
            }
        }

        drawFinderPattern(0, 0)
        drawFinderPattern(0, size - 7)
        drawFinderPattern(size - 7, 0)

        val bytes = payload.toByteArray(Charsets.UTF_8)
        var bitIdx = 0
        for (r in 0 until size) {
            for (c in 0 until size) {
                val inTopLeft = r < 8 && c < 8
                val inTopRight = r < 8 && c >= size - 8
                val inBottomLeft = r >= size - 8 && c < 8
                if (inTopLeft || inTopRight || inBottomLeft) continue
                if (r == 6 || c == 6) {
                    matrix[r][c] = (r + c) % 2 == 0
                    continue
                }
                val b = bytes[(bitIdx / 8) % bytes.size.coerceAtLeast(1)].toInt()
                val bit = ((b shr (bitIdx % 8)) and 1) == 1
                matrix[r][c] = bit xor ((r * 31 + c * 17) % 3 == 0)
                bitIdx++
            }
        }
        return matrix
    }

    fun clearStateForTests() {
        _customTools.value = emptyList()
    }
}
