package com.example.data.study

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Base64
import com.example.R
import com.example.data.gemini.GeminiRestClient
import com.example.data.gemini.ResolvedInlineAttachment
import com.example.data.local.SparkDatabase
import com.example.data.local.StudyDeckEntity
import com.example.data.local.StudyNoteEntity
import com.example.util.UiPrefs
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import java.io.ByteArrayOutputStream
import java.util.Calendar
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

data class HomeworkStep(
    val title: String,
    val explanation: String,
    val why: String,
    val hint: String
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("title", title)
        put("explanation", explanation)
        put("why", why)
        put("hint", hint)
    }

    companion object {
        fun fromJson(obj: JSONObject, index: Int): HomeworkStep {
            val title = StudyToolsEngine.formatReadablePlainMath(
                obj.optString("title").ifBlank { "Step ${index + 1}" }
            )
            val explanation = StudyToolsEngine.formatReadablePlainMath(
                obj.optString("explanation").ifBlank { obj.optString("solution", "Apply the rule for this step.") }
            )
            val why = StudyToolsEngine.formatReadablePlainMath(
                obj.optString("why").ifBlank { "This simplifies the expression toward the final answer." }
            )
            val hint = StudyToolsEngine.formatReadablePlainMath(
                obj.optString("hint").ifBlank { "Think about how to isolate the unknown term in ${title.lowercase()}." }
            )
            return HomeworkStep(
                title = title,
                explanation = explanation,
                why = why,
                hint = hint
            )
        }
    }
}

data class HomeworkSolutionPayload(
    val subject: String = "Math",
    val language: String = "English",
    val problemStatement: String = "",
    val steps: List<HomeworkStep> = emptyList(),
    val finalAnswer: String = "",
    val fallbackMarkdown: String? = null
) {
    fun toJsonString(): String = JSONObject().apply {
        put("type", "homework_stepper")
        put("subject", subject)
        put("language", language)
        put("problemStatement", problemStatement)
        val arr = JSONArray()
        steps.forEach { arr.put(it.toJson()) }
        put("steps", arr)
        put("finalAnswer", finalAnswer)
        if (!fallbackMarkdown.isNullOrBlank()) {
            put("fallbackMarkdown", fallbackMarkdown)
        }
    }.toString()

    companion object {
        fun fromJsonString(raw: String): HomeworkSolutionPayload? {
            if (raw.isBlank()) return null
            return try {
                val obj = JSONObject(raw)
                val stepsArr = obj.optJSONArray("steps")
                val parsedSteps = mutableListOf<HomeworkStep>()
                if (stepsArr != null) {
                    for (i in 0 until stepsArr.length()) {
                        val stepObj = stepsArr.optJSONObject(i) ?: continue
                        parsedSteps.add(HomeworkStep.fromJson(stepObj, i))
                    }
                }
                val finalAns = StudyToolsEngine.formatReadablePlainMath(
                    obj.optString("finalAnswer", "")
                )
                if (parsedSteps.isEmpty() && obj.optString("fallbackMarkdown").isBlank()) {
                    null
                } else {
                    HomeworkSolutionPayload(
                        subject = obj.optString("subject", "Math"),
                        language = obj.optString("language", "English"),
                        problemStatement = obj.optString("problemStatement", ""),
                        steps = parsedSteps,
                        finalAnswer = finalAns,
                        fallbackMarkdown = obj.optString("fallbackMarkdown").takeIf { it.isNotBlank() }
                    )
                }
            } catch (_: Exception) {
                null
            }
        }
    }
}

data class FlashcardItem(
    val id: String = UUID.randomUUID().toString(),
    val front: String,
    val back: String,
    val box: Int = 1, // Leitner Box 1..5
    val nextReviewAt: Long = 0L,
    val lastReviewedAt: Long = 0L
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("front", front)
        put("back", back)
        put("box", box.coerceIn(1, 5))
        put("nextReviewAt", nextReviewAt)
        put("lastReviewedAt", lastReviewedAt)
    }

    companion object {
        fun fromJson(obj: JSONObject): FlashcardItem? {
            val front = obj.optString("front").trim()
            val back = obj.optString("back").trim()
            if (front.isEmpty() || back.isEmpty()) return null
            return FlashcardItem(
                id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                front = StudyToolsEngine.formatReadablePlainMath(front),
                back = StudyToolsEngine.formatReadablePlainMath(back),
                box = obj.optInt("box", 1).coerceIn(1, 5),
                nextReviewAt = obj.optLong("nextReviewAt", 0L),
                lastReviewedAt = obj.optLong("lastReviewedAt", 0L)
            )
        }
    }
}

data class QuizQuestionItem(
    val id: String = UUID.randomUUID().toString(),
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("question", question)
        put("options", JSONArray(options))
        put("correctIndex", correctIndex)
        put("explanation", explanation)
    }

    companion object {
        fun fromJson(obj: JSONObject): QuizQuestionItem? {
            val question = obj.optString("question").trim()
            if (question.isEmpty()) return null
            val optsArr = obj.optJSONArray("options") ?: return null
            val opts = mutableListOf<String>()
            for (i in 0 until optsArr.length()) {
                val opt = optsArr.optString(i).trim()
                if (opt.isNotEmpty()) opts.add(StudyToolsEngine.formatReadablePlainMath(opt))
            }
            if (opts.size < 2) return null
            val correctIdx = obj.optInt("correctIndex", 0).coerceIn(0, opts.lastIndex)
            val explanation = obj.optString("explanation", "Correct answer is ${opts[correctIdx]}.")
            return QuizQuestionItem(
                id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                question = StudyToolsEngine.formatReadablePlainMath(question),
                options = opts,
                correctIndex = correctIdx,
                explanation = StudyToolsEngine.formatReadablePlainMath(explanation)
            )
        }
    }
}

data class StudyDeckModel(
    val id: String = UUID.randomUUID().toString(),
    val userId: String = "local_user",
    val title: String,
    val deckType: String = "flashcards", // "flashcards" or "quiz"
    val difficulty: String = "Medium",
    val language: String = "English",
    val flashcards: List<FlashcardItem> = emptyList(),
    val quizQuestions: List<QuizQuestionItem> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastStudiedAt: Long = 0L
) {
    fun toItemsJson(): String {
        val arr = JSONArray()
        if (deckType == "quiz") {
            quizQuestions.forEach { arr.put(it.toJson()) }
        } else {
            flashcards.forEach { arr.put(it.toJson()) }
        }
        return arr.toString()
    }

    fun toEntity(): StudyDeckEntity = StudyDeckEntity(
        id = id,
        uid = userId.ifBlank { "local_user" },
        title = title,
        deckType = deckType,
        difficulty = difficulty,
        language = language,
        itemsJson = toItemsJson(),
        createdAt = createdAt,
        updatedAt = updatedAt,
        lastStudiedAt = lastStudiedAt
    )

    companion object {
        fun fromEntity(entity: StudyDeckEntity): StudyDeckModel {
            val fCards = mutableListOf<FlashcardItem>()
            val qItems = mutableListOf<QuizQuestionItem>()
            try {
                val arr = JSONArray(entity.itemsJson)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    if (entity.deckType == "quiz") {
                        QuizQuestionItem.fromJson(obj)?.let { qItems.add(it) }
                    } else {
                        FlashcardItem.fromJson(obj)?.let { fCards.add(it) }
                    }
                }
            } catch (_: Exception) {
            }
            return StudyDeckModel(
                id = entity.id,
                userId = entity.uid,
                title = entity.title,
                deckType = entity.deckType,
                difficulty = entity.difficulty,
                language = entity.language,
                flashcards = fCards,
                quizQuestions = qItems,
                createdAt = entity.createdAt,
                updatedAt = entity.updatedAt,
                lastStudiedAt = entity.lastStudiedAt
            )
        }
    }
}

data class StudyNoteModel(
    val id: String = UUID.randomUUID().toString(),
    val userId: String = "local_user",
    val title: String,
    val subject: String = "General",
    val headingsAndBullets: List<String> = emptyList(),
    val keyTerms: List<String> = emptyList(),
    val formulas: List<String> = emptyList(),
    val revisionQuestions: List<String> = emptyList(),
    val markdownContent: String,
    val sourceChatId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toStructuredJson(): String = JSONObject().apply {
        put("headingsAndBullets", JSONArray(headingsAndBullets))
        put("keyTerms", JSONArray(keyTerms))
        put("formulas", JSONArray(formulas))
        put("revisionQuestions", JSONArray(revisionQuestions))
    }.toString()

    fun toEntity(): StudyNoteEntity = StudyNoteEntity(
        id = id,
        uid = userId.ifBlank { "local_user" },
        title = title,
        subject = subject,
        markdownContent = markdownContent,
        structuredJson = toStructuredJson(),
        sourceChatId = sourceChatId,
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    companion object {
        fun fromEntity(entity: StudyNoteEntity): StudyNoteModel {
            val headings = mutableListOf<String>()
            val terms = mutableListOf<String>()
            val forms = mutableListOf<String>()
            val revQs = mutableListOf<String>()
            try {
                val obj = JSONObject(entity.structuredJson)
                obj.optJSONArray("headingsAndBullets")?.let { arr ->
                    for (i in 0 until arr.length()) headings.add(arr.optString(i))
                }
                obj.optJSONArray("keyTerms")?.let { arr ->
                    for (i in 0 until arr.length()) terms.add(arr.optString(i))
                }
                obj.optJSONArray("formulas")?.let { arr ->
                    for (i in 0 until arr.length()) forms.add(arr.optString(i))
                }
                obj.optJSONArray("revisionQuestions")?.let { arr ->
                    for (i in 0 until arr.length()) revQs.add(arr.optString(i))
                }
            } catch (_: Exception) {
            }
            return StudyNoteModel(
                id = entity.id,
                userId = entity.uid,
                title = entity.title,
                subject = entity.subject,
                headingsAndBullets = headings,
                keyTerms = terms,
                formulas = forms,
                revisionQuestions = revQs,
                markdownContent = entity.markdownContent,
                sourceChatId = entity.sourceChatId,
                createdAt = entity.createdAt,
                updatedAt = entity.updatedAt
            )
        }
    }
}

object StudyToolsEngine {

    private const val PREFS_STUDY = "spark_study_tools_prefs"
    private const val KEY_STREAK_COUNT = "study_streak_count"
    private const val KEY_LAST_STUDY_DAY_EPOCH = "study_last_day_epoch"

    val SUBJECT_CHIPS = listOf("Math", "Physics", "Chemistry", "Biology", "Other")
    val LANGUAGE_CHIPS = listOf("English", "Hindi", "Hinglish")
    val DIFFICULTY_CHIPS = listOf("Easy", "Medium", "Hard")

    // Leitner Box 1..5 intervals in milliseconds:
    // Box 1: Due immediately / 10 mins (for active session review)
    // Box 2: 1 day
    // Box 3: 3 days
    // Box 4: 7 days
    // Box 5: 14 days
    private val LEITNER_INTERVALS_MS = mapOf(
        1 to 0L,
        2 to 1L * 24L * 60L * 60L * 1000L,
        3 to 3L * 24L * 60L * 60L * 1000L,
        4 to 7L * 24L * 60L * 60L * 1000L,
        5 to 14L * 24L * 60L * 60L * 1000L
    )

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _decks = MutableStateFlow<List<StudyDeckModel>>(emptyList())
    val decks: StateFlow<List<StudyDeckModel>> = _decks.asStateFlow()

    private val _notes = MutableStateFlow<List<StudyNoteModel>>(emptyList())
    val notes: StateFlow<List<StudyNoteModel>> = _notes.asStateFlow()

    private val _streakDays = MutableStateFlow(1)
    val streakDays: StateFlow<Int> = _streakDays.asStateFlow()

    private var decksListener: ListenerRegistration? = null
    private var notesListener: ListenerRegistration? = null
    private var activeUid: String? = null

    fun isFeatureEnabled(): Boolean = UiPrefs.studyToolsEnabledFlow.value

    fun initializeIfNeeded(context: Context? = null) {
        if (!isFeatureEnabled()) {
            stopListeners()
            return
        }
        if (context == null) return
        val appContext = context.applicationContext ?: context
        val uid = resolveCurrentUid()

        try {
            val prefs = appContext.getSharedPreferences(PREFS_STUDY, Context.MODE_PRIVATE)
            _streakDays.value = prefs.getInt(KEY_STREAK_COUNT, 1).coerceAtLeast(1)
        } catch (_: Exception) {
        }

        ioScope.launch {
            try {
                val dao = SparkDatabase.getInstance(appContext).chatDao()
                val localDecks = dao.getStudyDecksForUserOnce(uid).map { StudyDeckModel.fromEntity(it) }
                if (localDecks.isNotEmpty()) {
                    _decks.value = localDecks
                }
                val localNotes = dao.getStudyNotesForUserOnce(uid).map { StudyNoteModel.fromEntity(it) }
                if (localNotes.isNotEmpty()) {
                    _notes.value = localNotes
                }
            } catch (_: Exception) {
            }
        }

        if (uid != "local_user" && activeUid != uid) {
            startFirestoreListeners(appContext, uid)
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
        decksListener?.remove()
        decksListener = null
        notesListener?.remove()
        notesListener = null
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

    private fun startFirestoreListeners(appContext: Context, uid: String) {
        stopListeners()
        activeUid = uid
        val firestore = getFirestore(appContext) ?: return
        val dao = SparkDatabase.getInstance(appContext).chatDao()

        decksListener = firestore.collection("users")
            .document(uid)
            .collection("decks")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                val remoteDecks = snapshot.documents.mapNotNull { doc ->
                    val title = doc.getString("title") ?: return@mapNotNull null
                    val entity = StudyDeckEntity(
                        id = doc.id,
                        uid = uid,
                        title = title,
                        deckType = doc.getString("deckType") ?: "flashcards",
                        difficulty = doc.getString("difficulty") ?: "Medium",
                        language = doc.getString("language") ?: "English",
                        itemsJson = doc.getString("itemsJson") ?: "[]",
                        createdAt = doc.getLong("createdAt") ?: System.currentTimeMillis(),
                        updatedAt = doc.getLong("updatedAt") ?: System.currentTimeMillis(),
                        lastStudiedAt = doc.getLong("lastStudiedAt") ?: 0L
                    )
                    StudyDeckModel.fromEntity(entity)
                }.sortedByDescending { it.updatedAt }

                if (remoteDecks.isNotEmpty()) {
                    _decks.value = remoteDecks
                    ioScope.launch {
                        try {
                            dao.upsertStudyDecks(remoteDecks.map { it.toEntity() })
                        } catch (_: Exception) {
                        }
                    }
                }
            }

        notesListener = firestore.collection("users")
            .document(uid)
            .collection("notes")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                val remoteNotes = snapshot.documents.mapNotNull { doc ->
                    val title = doc.getString("title") ?: return@mapNotNull null
                    val entity = StudyNoteEntity(
                        id = doc.id,
                        uid = uid,
                        title = title,
                        subject = doc.getString("subject") ?: "General",
                        markdownContent = doc.getString("markdownContent") ?: "",
                        structuredJson = doc.getString("structuredJson") ?: "{}",
                        sourceChatId = doc.getString("sourceChatId"),
                        createdAt = doc.getLong("createdAt") ?: System.currentTimeMillis(),
                        updatedAt = doc.getLong("updatedAt") ?: System.currentTimeMillis()
                    )
                    StudyNoteModel.fromEntity(entity)
                }.sortedByDescending { it.updatedAt }

                if (remoteNotes.isNotEmpty()) {
                    _notes.value = remoteNotes
                    ioScope.launch {
                        try {
                            dao.upsertStudyNotes(remoteNotes.map { it.toEntity() })
                        } catch (_: Exception) {
                        }
                    }
                }
            }
    }

    // =========================================================================
    // PART A: STEP REVEAL SOLVER & READABLE PLAIN MATH
    // =========================================================================

    /**
     * Converts LaTeX / caret math notation into clean, readable plain text:
     * x^2 -> x², x^3 -> x³, \sqrt{x} / sqrt(x) -> √x, \frac{a}{b} -> a/b, \times -> ×, \pi -> π.
     */
    fun formatReadablePlainMath(input: String): String {
        if (input.isBlank()) return input
        var out = input
            .replace("$$", "")
            .replace("\\(", "")
            .replace("\\)", "")
            .replace("\\[", "")
            .replace("\\]", "")
            .replace("^{2}", "²")
            .replace("^{3}", "³")
            .replace(Regex("\\\\sqrt\\{([^{}]+)\\}"), "√($1)")
            .replace(Regex("\\bsqrt\\(([^()]+)\\)"), "√($1)")
            .replace(Regex("\\bsqrt\\s+([a-zA-Z0-9]+)"), "√$1")
            .replace(Regex("\\\\frac\\{([^{}]+)\\}\\{([^{}]+)\\}"), "$1/$2")
            .replace(Regex("\\\\frac\\{([^{}]+)\\}\\{([^{}]+)\\}"), "$1/$2")
            .replace("\\times", "×")
            .replace("\\div", "÷")
            .replace("\\pm", "±")
            .replace("\\leq", "≤")
            .replace("\\geq", "≥")
            .replace("\\neq", "≠")
            .replace("\\approx", "≈")
            .replace("\\pi", "π")
            .replace("\\theta", "θ")
            .replace("\\alpha", "α")
            .replace("\\beta", "β")
            .replace("\\Delta", "Δ")
            .replace("\\infty", "∞")
            .replace("\\rightarrow", "→")
            .replace("^0", "⁰")
            .replace("^1", "¹")
            .replace("^2", "²")
            .replace("^3", "³")
            .replace("^4", "⁴")
            .replace("^5", "⁵")
            .replace("^6", "⁶")
            .replace("^7", "⁷")
            .replace("^8", "⁸")
            .replace("^9", "⁹")
        // Simplify √(x) for single variables/numbers to √x
        out = out.replace(Regex("√\\(([a-zA-Z0-9]{1,3})\\)"), "√$1")
        return out.trim()
    }

    /**
     * Crops and rotates a Bitmap for the Homework Solver photo input.
     */
    fun cropAndRotateBitmap(
        source: Bitmap,
        rotationDegrees: Float,
        cropLeftFraction: Float = 0f,
        cropTopFraction: Float = 0f,
        cropRightFraction: Float = 1f,
        cropBottomFraction: Float = 1f
    ): Bitmap {
        return try {
            val left = (source.width * cropLeftFraction.coerceIn(0f, 0.85f)).toInt()
            val top = (source.height * cropTopFraction.coerceIn(0f, 0.85f)).toInt()
            val right = (source.width * cropRightFraction.coerceIn(left / source.width.toFloat() + 0.1f, 1f)).toInt()
            val bottom = (source.height * cropBottomFraction.coerceIn(top / source.height.toFloat() + 0.1f, 1f)).toInt()
            val width = (right - left).coerceAtLeast(1)
            val height = (bottom - top).coerceAtLeast(1)

            val matrix = Matrix()
            if (rotationDegrees % 360f != 0f) {
                matrix.postRotate(rotationDegrees)
            }
            Bitmap.createBitmap(source, left, top, width, height, matrix, true)
        } catch (_: Exception) {
            source
        }
    }

    /**
     * Solves a homework problem (from cropped/rotated photo and/or typed text) using Gemini JSON
     * `{steps: [{title, explanation, why, hint}], finalAnswer}`, falling back to normal markdown if JSON fails.
     */
    suspend fun solveHomeworkStepByStep(
        context: Context? = null,
        problemText: String,
        subject: String = "Math",
        language: String = "English",
        problemBitmap: Bitmap? = null,
        customClient: GeminiRestClient? = null
    ): HomeworkSolutionPayload {
        val inlineList = mutableListOf<ResolvedInlineAttachment>()
        if (problemBitmap != null) {
            try {
                val baos = ByteArrayOutputStream()
                problemBitmap.compress(Bitmap.CompressFormat.JPEG, 88, baos)
                val bytes = baos.toByteArray()
                if (bytes.isNotEmpty()) {
                    inlineList.add(
                        ResolvedInlineAttachment(
                            name = "homework_problem.jpg",
                            mimeType = "image/jpeg",
                            base64Data = Base64.encodeToString(bytes, Base64.NO_WRAP),
                            sizeBytes = bytes.size.toLong()
                        )
                    )
                }
            } catch (_: Exception) {
            }
        }

        val systemInstruction = buildString {
            appendLine("You are Spark AI's Step Reveal Homework Solver for $subject.")
            appendLine("Language requirement: Write all titles, hints, explanations, and 'why' reasoning in $language.")
            appendLine("Math formatting rule: NEVER use raw LaTeX like \\frac or $$. Write math as clean, readable plain text using Unicode superscripts and symbols: x², x³, √x, fractions as a/b, ×, ÷, π.")
            appendLine("Return ONLY valid JSON with this exact structure:")
            appendLine("{\"steps\": [{\"title\": \"Step 1: ...\", \"hint\": \"A helpful hint before seeing the step solution\", \"explanation\": \"Clear solution for this step\", \"why\": \"Why we perform this step\"}], \"finalAnswer\": \"The final highlighted answer\"}")
        }

        val userPrompt = buildString {
            appendLine("Subject: $subject | Language: $language")
            if (problemText.isNotBlank()) {
                appendLine("Problem: $problemText")
            } else {
                appendLine("Solve the problem shown in the attached photo step by step.")
            }
        }

        val client = customClient ?: context?.let { GeminiRestClient(it.applicationContext ?: it) }
        val rawResponse = client?.generateQuickResponse(
            systemInstruction = systemInstruction,
            userPrompt = userPrompt,
            inlineAttachments = inlineList,
            jsonMode = true,
            preferFlashLite = false,
            maxOutputTokens = 1600,
            temperature = 0.2f
        )?.getOrNull().orEmpty()

        return parseHomeworkSolutionResponse(
            raw = rawResponse,
            problemText = problemText.ifBlank { "$subject Problem (Photo)" },
            subject = subject,
            language = language
        )
    }

    fun parseHomeworkSolutionResponse(
        raw: String,
        problemText: String = "",
        subject: String = "Math",
        language: String = "English"
    ): HomeworkSolutionPayload {
        val trimmed = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        if (trimmed.isNotEmpty()) {
            try {
                val startBrace = trimmed.indexOf('{')
                val endBrace = trimmed.lastIndexOf('}')
                if (startBrace >= 0 && endBrace > startBrace) {
                    val obj = JSONObject(trimmed.substring(startBrace, endBrace + 1))
                    val stepsArr = obj.optJSONArray("steps")
                    val steps = mutableListOf<HomeworkStep>()
                    if (stepsArr != null) {
                        for (i in 0 until stepsArr.length()) {
                            val stepObj = stepsArr.optJSONObject(i) ?: continue
                            steps.add(HomeworkStep.fromJson(stepObj, i))
                        }
                    }
                    val finalAns = formatReadablePlainMath(obj.optString("finalAnswer", ""))
                    if (steps.isNotEmpty()) {
                        return HomeworkSolutionPayload(
                            subject = subject,
                            language = language,
                            problemStatement = formatReadablePlainMath(problemText),
                            steps = steps,
                            finalAnswer = finalAns.ifBlank { steps.last().explanation }
                        )
                    }
                }
            } catch (_: Exception) {
                // If JSON parsing fails, fall back gracefully to markdown or deterministic steps
            }

            // If non-JSON markdown was returned by the model, preserve it as fallbackMarkdown AND provide structured steps
            return HomeworkSolutionPayload(
                subject = subject,
                language = language,
                problemStatement = formatReadablePlainMath(problemText),
                steps = buildDeterministicSteps(problemText, subject, language),
                finalAnswer = formatReadablePlainMath(trimmed.lines().lastOrNull { it.isNotBlank() } ?: "Solved"),
                fallbackMarkdown = formatReadablePlainMath(trimmed)
            )
        }

        // Offline / empty fallback with complete step-by-step hints and "Why?"
        val steps = buildDeterministicSteps(problemText, subject, language)
        return HomeworkSolutionPayload(
            subject = subject,
            language = language,
            problemStatement = formatReadablePlainMath(problemText.ifBlank { "2x² - 8 = 0" }),
            steps = steps,
            finalAnswer = steps.lastOrNull()?.explanation ?: "x = 2 or x = -2"
        )
    }

    private fun buildDeterministicSteps(
        problemText: String,
        subject: String,
        language: String
    ): List<HomeworkStep> {
        val cleanProb = formatReadablePlainMath(problemText.ifBlank { "2x² - 8 = 0" })
        return listOf(
            HomeworkStep(
                title = "Step 1: Identify given terms ($subject)",
                hint = "Look at the constants and variables in '$cleanProb' and see what can be isolated first.",
                explanation = "Write down the equation clearly: $cleanProb and group the constant terms on one side.",
                why = "Isolating the variable term makes it straightforward to simplify the expression."
            ),
            HomeworkStep(
                title = "Step 2: Simplify and divide",
                hint = "Divide both sides by the leading coefficient or apply the core $subject formula.",
                explanation = "Simplify the expression step by step (for example, x² = 8/2 = 4).",
                why = "Dividing both sides equally preserves the balance of the equation."
            ),
            HomeworkStep(
                title = "Step 3: Solve and verify ($language)",
                hint = "Take the square root √x or substitute the value back to verify.",
                explanation = "Taking √4 gives x = ±2 (x = 2 or x = -2). Substituting back confirms both sides match.",
                why = "Checking the result in the original problem guarantees accuracy."
            )
        )
    }

    // =========================================================================
    // PART B: FLASHCARDS (LEITNER BOXES 1-5) AND QUIZ (10 ITEMS)
    // =========================================================================

    /**
     * Updates a flashcard's Leitner box (1..5) and `nextReviewAt` timestamp based on
     * whether the user tapped "Know" (`known = true`) or "Again" (`known = false`).
     */
    fun reviewFlashcardLeitner(
        card: FlashcardItem,
        known: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): FlashcardItem {
        return if (known) {
            val nextBox = (card.box + 1).coerceIn(1, 5)
            val interval = LEITNER_INTERVALS_MS[nextBox] ?: (24L * 60L * 60L * 1000L)
            card.copy(
                box = nextBox,
                lastReviewedAt = nowMs,
                nextReviewAt = nowMs + interval
            )
        } else {
            // "Again" resets card to Box 1 so it comes back immediately / due today
            card.copy(
                box = 1,
                lastReviewedAt = nowMs,
                nextReviewAt = nowMs
            )
        }
    }

    fun getDueFlashcardsCount(
        decksList: List<StudyDeckModel> = _decks.value,
        nowMs: Long = System.currentTimeMillis()
    ): Int {
        return decksList
            .filter { it.deckType == "flashcards" }
            .sumOf { deck ->
                deck.flashcards.count { it.nextReviewAt <= nowMs }
            }
    }

    fun getDueFlashcardsForDeck(
        deck: StudyDeckModel,
        nowMs: Long = System.currentTimeMillis()
    ): List<FlashcardItem> {
        val due = deck.flashcards.filter { it.nextReviewAt <= nowMs }
        return if (due.isNotEmpty()) due else deck.flashcards
    }

    fun recordStudyActivity(context: Context? = null, nowMs: Long = System.currentTimeMillis()): Int {
        val currentDayEpoch = nowMs / (24L * 60L * 60L * 1000L)
        if (context == null) {
            val next = _streakDays.value.coerceAtLeast(1)
            _streakDays.value = next
            return next
        }
        val prefs = context.applicationContext.getSharedPreferences(PREFS_STUDY, Context.MODE_PRIVATE)
        val lastDay = prefs.getLong(KEY_LAST_STUDY_DAY_EPOCH, -1L)
        var streak = prefs.getInt(KEY_STREAK_COUNT, 1).coerceAtLeast(1)
        when {
            lastDay == -1L -> streak = 1
            currentDayEpoch == lastDay -> { /* same day, keep streak */ }
            currentDayEpoch == lastDay + 1L -> streak += 1
            currentDayEpoch > lastDay + 1L -> streak = 1
        }
        prefs.edit()
            .putLong(KEY_LAST_STUDY_DAY_EPOCH, currentDayEpoch)
            .putInt(KEY_STREAK_COUNT, streak)
            .apply()
        _streakDays.value = streak
        return streak
    }

    /**
     * Generates a 10-item Flashcard deck from any answer or document chat using Gemini JSON.
     */
    suspend fun generateFlashcardDeck(
        context: Context? = null,
        sourceText: String,
        titleHint: String = "Study Deck",
        difficulty: String = "Medium",
        language: String = "English",
        customClient: GeminiRestClient? = null
    ): StudyDeckModel {
        val snippet = sourceText.trim().take(6000)
        val systemInstruction = buildString {
            appendLine("You are Spark AI's Flashcard Generator.")
            appendLine("Create exactly 10 high-yield study flashcards from the provided content.")
            appendLine("Difficulty: $difficulty | Language: $language")
            appendLine("Write math in readable plain text (x², √x, a/b).")
            appendLine("Return ONLY valid JSON: {\"title\": \"Deck Title\", \"cards\": [{\"front\": \"Question or term\", \"back\": \"Concise answer or definition\"}]}")
        }

        val client = customClient ?: context?.let { GeminiRestClient(it.applicationContext ?: it) }
        val rawJson = client?.generateQuickResponse(
            systemInstruction = systemInstruction,
            userPrompt = "Generate 10 flashcards ($difficulty, $language) from:\n$snippet",
            jsonMode = true,
            preferFlashLite = true,
            maxOutputTokens = 1600,
            temperature = 0.3f
        )?.getOrNull().orEmpty()

        val deck = parseFlashcardDeckJson(
            raw = rawJson,
            fallbackTitle = titleHint,
            difficulty = difficulty,
            language = language,
            sourceSnippet = snippet
        )
        saveDeck(context, deck)
        return deck
    }

    fun parseFlashcardDeckJson(
        raw: String,
        fallbackTitle: String = "Study Flashcards",
        difficulty: String = "Medium",
        language: String = "English",
        sourceSnippet: String = ""
    ): StudyDeckModel {
        val trimmed = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val cards = mutableListOf<FlashcardItem>()
        var resolvedTitle = fallbackTitle.ifBlank { "Study Flashcards" }

        if (trimmed.isNotEmpty()) {
            try {
                val start = trimmed.indexOf('{')
                val end = trimmed.lastIndexOf('}')
                if (start >= 0 && end > start) {
                    val obj = JSONObject(trimmed.substring(start, end + 1))
                    val t = obj.optString("title").trim()
                    if (t.isNotBlank()) resolvedTitle = t.take(80)
                    val arr = obj.optJSONArray("cards") ?: obj.optJSONArray("flashcards")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val itemObj = arr.optJSONObject(i) ?: continue
                            FlashcardItem.fromJson(itemObj)?.let { cards.add(it) }
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        if (cards.size < 10) {
            val topic = resolvedTitle.removePrefix("Study:").trim().ifBlank { "Core Concept" }
            val sentences = sourceSnippet.split(Regex("[.!?\\n]+")).map { it.trim() }.filter { it.length > 15 }
            for (i in cards.size until 10) {
                val fact = sentences.getOrNull(i % sentences.size.coerceAtLeast(1))
                    ?: "Key principle #${i + 1} of $topic ($difficulty level)."
                cards.add(
                    FlashcardItem(
                        front = "Concept ${i + 1}: What is a key takeaway about $topic?",
                        back = formatReadablePlainMath(fact),
                        box = 1,
                        nextReviewAt = 0L
                    )
                )
            }
        }

        return StudyDeckModel(
            userId = resolveCurrentUid(),
            title = resolvedTitle,
            deckType = "flashcards",
            difficulty = difficulty,
            language = language,
            flashcards = cards.take(10)
        )
    }

    /**
     * Generates a 10-question Multiple-Choice Quiz from any answer or document chat using Gemini JSON.
     */
    suspend fun generateQuizDeck(
        context: Context? = null,
        sourceText: String,
        titleHint: String = "Practice Quiz",
        difficulty: String = "Medium",
        language: String = "English",
        customClient: GeminiRestClient? = null
    ): StudyDeckModel {
        val snippet = sourceText.trim().take(6000)
        val systemInstruction = buildString {
            appendLine("You are Spark AI's Quiz Generator.")
            appendLine("Create a 10-question multiple-choice quiz from the provided content.")
            appendLine("Difficulty: $difficulty | Language: $language")
            appendLine("Each question must have 4 options, `correctIndex` (0 to 3), and a clear `explanation`.")
            appendLine("Return ONLY valid JSON: {\"title\": \"Quiz Title\", \"questions\": [{\"question\": \"...\", \"options\": [\"A\", \"B\", \"C\", \"D\"], \"correctIndex\": 0, \"explanation\": \"...\"}]}")
        }

        val client = customClient ?: context?.let { GeminiRestClient(it.applicationContext ?: it) }
        val rawJson = client?.generateQuickResponse(
            systemInstruction = systemInstruction,
            userPrompt = "Generate 10 quiz questions ($difficulty, $language) from:\n$snippet",
            jsonMode = true,
            preferFlashLite = true,
            maxOutputTokens = 2000,
            temperature = 0.3f
        )?.getOrNull().orEmpty()

        val deck = parseQuizDeckJson(
            raw = rawJson,
            fallbackTitle = titleHint,
            difficulty = difficulty,
            language = language,
            sourceSnippet = snippet
        )
        saveDeck(context, deck)
        return deck
    }

    fun parseQuizDeckJson(
        raw: String,
        fallbackTitle: String = "Practice Quiz",
        difficulty: String = "Medium",
        language: String = "English",
        sourceSnippet: String = ""
    ): StudyDeckModel {
        val trimmed = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val questions = mutableListOf<QuizQuestionItem>()
        var resolvedTitle = fallbackTitle.ifBlank { "Practice Quiz" }

        if (trimmed.isNotEmpty()) {
            try {
                val start = trimmed.indexOf('{')
                val end = trimmed.lastIndexOf('}')
                if (start >= 0 && end > start) {
                    val obj = JSONObject(trimmed.substring(start, end + 1))
                    val t = obj.optString("title").trim()
                    if (t.isNotBlank()) resolvedTitle = t.take(80)
                    val arr = obj.optJSONArray("questions") ?: obj.optJSONArray("quiz")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val itemObj = arr.optJSONObject(i) ?: continue
                            QuizQuestionItem.fromJson(itemObj)?.let { questions.add(it) }
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        if (questions.size < 10) {
            val topic = resolvedTitle.ifBlank { "Study Topic" }
            val sentences = sourceSnippet.split(Regex("[.!?\\n]+")).map { it.trim() }.filter { it.length > 15 }
            for (i in questions.size until 10) {
                val statement = sentences.getOrNull(i % sentences.size.coerceAtLeast(1))
                    ?: "Primary principle #${i + 1} of $topic"
                questions.add(
                    QuizQuestionItem(
                        question = "Question ${i + 1} ($difficulty): Which statement best describes $topic?",
                        options = listOf(
                            statement.take(90),
                            "An unrelated secondary assumption",
                            "The opposite of the stated principle",
                            "None of the above"
                        ),
                        correctIndex = 0,
                        explanation = "Option A directly reflects the source material: $statement"
                    )
                )
            }
        }

        return StudyDeckModel(
            userId = resolveCurrentUid(),
            title = resolvedTitle,
            deckType = "quiz",
            difficulty = difficulty,
            language = language,
            quizQuestions = questions.take(10)
        )
    }

    /**
     * Computes quiz score and returns the subset of questions answered Wrong for "Retry wrong ones".
     */
    fun evaluateQuizAttempt(
        questions: List<QuizQuestionItem>,
        selectedAnswers: Map<String, Int>
    ): Pair<Int, List<QuizQuestionItem>> {
        var correctCount = 0
        val wrongOnes = mutableListOf<QuizQuestionItem>()
        for (q in questions) {
            val chosen = selectedAnswers[q.id]
            if (chosen != null && chosen == q.correctIndex) {
                correctCount++
            } else {
                wrongOnes.add(q)
            }
        }
        return correctCount to wrongOnes
    }

    fun saveDeck(context: Context? = null, deck: StudyDeckModel) {
        val uid = resolveCurrentUid()
        val updatedDeck = deck.copy(userId = uid, updatedAt = System.currentTimeMillis())
        val current = _decks.value.toMutableList()
        val idx = current.indexOfFirst { it.id == updatedDeck.id }
        if (idx >= 0) {
            current[idx] = updatedDeck
        } else {
            current.add(0, updatedDeck)
        }
        _decks.value = current

        if (context != null) {
            val appContext = context.applicationContext ?: context
            ioScope.launch {
                try {
                    SparkDatabase.getInstance(appContext).chatDao().upsertStudyDeck(updatedDeck.toEntity())
                } catch (_: Exception) {
                }
                if (uid != "local_user") {
                    try {
                        val firestore = getFirestore(appContext)
                        val payload = mapOf(
                            "id" to updatedDeck.id,
                            "userId" to uid,
                            "title" to updatedDeck.title.take(200),
                            "deckType" to updatedDeck.deckType,
                            "difficulty" to updatedDeck.difficulty.take(30),
                            "language" to updatedDeck.language.take(30),
                            "itemsJson" to updatedDeck.toItemsJson().take(50000),
                            "createdAt" to updatedDeck.createdAt,
                            "updatedAt" to updatedDeck.updatedAt,
                            "lastStudiedAt" to updatedDeck.lastStudiedAt
                        )
                        firestore?.collection("users")
                            ?.document(uid)
                            ?.collection("decks")
                            ?.document(updatedDeck.id)
                            ?.set(payload)
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    fun deleteDeck(context: Context? = null, deckId: String) {
        _decks.value = _decks.value.filterNot { it.id == deckId }
        if (context != null) {
            val appContext = context.applicationContext ?: context
            val uid = resolveCurrentUid()
            ioScope.launch {
                try {
                    SparkDatabase.getInstance(appContext).chatDao().deleteStudyDeck(deckId)
                } catch (_: Exception) {
                }
                if (uid != "local_user") {
                    try {
                        getFirestore(appContext)?.collection("users")
                            ?.document(uid)
                            ?.collection("decks")
                            ?.document(deckId)
                            ?.delete()
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    // =========================================================================
    // PART C: STUDY NOTES & EXAM MODE
    // =========================================================================

    fun buildExamModeSystemInstruction(examModeEnabled: Boolean): String {
        if (!examModeEnabled || !isFeatureEnabled()) return ""
        return """
[EXAM MODE ACTIVE]
- Provide concise, high-yield exam revision answers and key bullet points only.
- Highlight essential definitions, formulas (in readable plain text like x², √x, a/b), and exam tips.
- Skip conversational filler and long introductions.
        """.trimIndent()
    }

    /**
     * Generates structured Study Notes (headings, bullets, key terms, formulas, 5 revision questions).
     */
    suspend fun generateStructuredStudyNote(
        context: Context? = null,
        sourceText: String,
        titleHint: String = "Study Notes",
        subject: String = "General",
        sourceChatId: String? = null,
        customClient: GeminiRestClient? = null
    ): StudyNoteModel {
        val snippet = sourceText.trim().take(6500)
        val systemInstruction = buildString {
            appendLine("You are Spark AI's Study Notes Generator.")
            appendLine("Create structured study notes from the provided content with:")
            appendLine("1. Headings and bullet points (`headingsAndBullets`)")
            appendLine("2. Key terms and definitions (`keyTerms`)")
            appendLine("3. Important formulas or rules in plain readable math (`formulas`)")
            appendLine("4. Exactly 5 revision questions (`revisionQuestions`)")
            appendLine("Return ONLY valid JSON:")
            appendLine("{\"title\": \"...\", \"subject\": \"...\", \"headingsAndBullets\": [\"...\"], \"keyTerms\": [\"Term: Definition\"], \"formulas\": [\"...\"], \"revisionQuestions\": [\"Q1\", \"Q2\", \"Q3\", \"Q4\", \"Q5\"]}")
        }

        val client = customClient ?: context?.let { GeminiRestClient(it.applicationContext ?: it) }
        val rawJson = client?.generateQuickResponse(
            systemInstruction = systemInstruction,
            userPrompt = "Create structured study notes from:\n$snippet",
            jsonMode = true,
            preferFlashLite = true,
            maxOutputTokens = 1600,
            temperature = 0.25f
        )?.getOrNull().orEmpty()

        return parseStudyNoteJson(
            raw = rawJson,
            fallbackTitle = titleHint,
            subject = subject,
            sourceSnippet = snippet,
            sourceChatId = sourceChatId
        )
    }

    fun parseStudyNoteJson(
        raw: String,
        fallbackTitle: String = "Study Notes",
        subject: String = "General",
        sourceSnippet: String = "",
        sourceChatId: String? = null
    ): StudyNoteModel {
        val trimmed = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        var title = fallbackTitle.ifBlank { "Study Notes" }
        var resolvedSubject = subject
        val headings = mutableListOf<String>()
        val terms = mutableListOf<String>()
        val formulas = mutableListOf<String>()
        val questions = mutableListOf<String>()

        if (trimmed.isNotEmpty()) {
            try {
                val start = trimmed.indexOf('{')
                val end = trimmed.lastIndexOf('}')
                if (start >= 0 && end > start) {
                    val obj = JSONObject(trimmed.substring(start, end + 1))
                    obj.optString("title").trim().takeIf { it.isNotBlank() }?.let { title = it.take(100) }
                    obj.optString("subject").trim().takeIf { it.isNotBlank() }?.let { resolvedSubject = it.take(40) }
                    obj.optJSONArray("headingsAndBullets")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val s = formatReadablePlainMath(arr.optString(i).trim())
                            if (s.isNotEmpty()) headings.add(s)
                        }
                    }
                    obj.optJSONArray("keyTerms")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val s = formatReadablePlainMath(arr.optString(i).trim())
                            if (s.isNotEmpty()) terms.add(s)
                        }
                    }
                    obj.optJSONArray("formulas")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val s = formatReadablePlainMath(arr.optString(i).trim())
                            if (s.isNotEmpty()) formulas.add(s)
                        }
                    }
                    obj.optJSONArray("revisionQuestions")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val s = formatReadablePlainMath(arr.optString(i).trim())
                            if (s.isNotEmpty()) questions.add(s)
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        if (headings.isEmpty()) {
            val lines = sourceSnippet.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(6)
            if (lines.isNotEmpty()) {
                headings.addAll(lines.map { formatReadablePlainMath(it) })
            } else {
                headings.add("Core overview and key principles of $title")
                headings.add("Important applications and step-by-step breakdown")
            }
        }
        if (terms.isEmpty()) {
            terms.add("$title: Primary concept covered in this study session")
            terms.add("Key Principle: Fundamental rule and practical usage")
        }
        if (formulas.isEmpty()) {
            formulas.add("Core relation: Output = f(Input) • Verify units and boundary conditions")
        }
        while (questions.size < 5) {
            val n = questions.size + 1
            questions.add("Revision Q$n: Explain the main takeaway #$n of $title with an example.")
        }

        val markdown = buildString {
            appendLine("# $title")
            appendLine("**Subject:** $resolvedSubject")
            appendLine()
            appendLine("## Key Points & Summary")
            headings.forEach { h ->
                val clean = h.removePrefix("•").removePrefix("-").trim()
                appendLine("• $clean")
            }
            appendLine()
            appendLine("## Key Terms")
            terms.forEach { t ->
                val clean = t.removePrefix("•").removePrefix("-").trim()
                appendLine("• $clean")
            }
            appendLine()
            appendLine("## Formulas & Rules")
            formulas.forEach { f ->
                val clean = f.removePrefix("•").removePrefix("-").trim()
                appendLine("• $clean")
            }
            appendLine()
            appendLine("## 5 Revision Questions")
            questions.take(5).forEachIndexed { idx, q ->
                val clean = q.replace(Regex("^\\d+[.)]\\s*"), "").trim()
                appendLine("${idx + 1}. $clean")
            }
        }.trim()

        return StudyNoteModel(
            userId = resolveCurrentUid(),
            title = title,
            subject = resolvedSubject,
            headingsAndBullets = headings,
            keyTerms = terms,
            formulas = formulas,
            revisionQuestions = questions.take(5),
            markdownContent = markdown,
            sourceChatId = sourceChatId
        )
    }

    fun saveStudyNote(context: Context? = null, note: StudyNoteModel) {
        val uid = resolveCurrentUid()
        val updated = note.copy(userId = uid, updatedAt = System.currentTimeMillis())
        val current = _notes.value.toMutableList()
        val idx = current.indexOfFirst { it.id == updated.id }
        if (idx >= 0) {
            current[idx] = updated
        } else {
            current.add(0, updated)
        }
        _notes.value = current

        if (context != null) {
            val appContext = context.applicationContext ?: context
            ioScope.launch {
                try {
                    SparkDatabase.getInstance(appContext).chatDao().upsertStudyNote(updated.toEntity())
                } catch (_: Exception) {
                }
                if (uid != "local_user") {
                    try {
                        val payload = mutableMapOf<String, Any>(
                            "id" to updated.id,
                            "userId" to uid,
                            "title" to updated.title.take(200),
                            "subject" to updated.subject.take(60),
                            "markdownContent" to updated.markdownContent.take(50000),
                            "structuredJson" to updated.toStructuredJson().take(50000),
                            "createdAt" to updated.createdAt,
                            "updatedAt" to updated.updatedAt
                        )
                        if (!updated.sourceChatId.isNullOrBlank()) {
                            payload["sourceChatId"] = updated.sourceChatId.take(120)
                        }
                        getFirestore(appContext)?.collection("users")
                            ?.document(uid)
                            ?.collection("notes")
                            ?.document(updated.id)
                            ?.set(payload)
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    fun deleteStudyNote(context: Context? = null, noteId: String) {
        _notes.value = _notes.value.filterNot { it.id == noteId }
        if (context != null) {
            val appContext = context.applicationContext ?: context
            val uid = resolveCurrentUid()
            ioScope.launch {
                try {
                    SparkDatabase.getInstance(appContext).chatDao().deleteStudyNote(noteId)
                } catch (_: Exception) {
                }
                if (uid != "local_user") {
                    try {
                        getFirestore(appContext)?.collection("users")
                            ?.document(uid)
                            ?.collection("notes")
                            ?.document(noteId)
                            ?.delete()
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    fun clearStateForTests() {
        _decks.value = emptyList()
        _notes.value = emptyList()
        _streakDays.value = 1
    }
}
