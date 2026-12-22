package com.example.ui.theme

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Spark Sans — Spark AI's signature composite typeface:
 * Built on SIL OFL-1.1 DM Sans (geometric, slightly distinctive modern letterforms with high small-size clarity)
 * paired with Noto Sans Devanagari for native Hindi & Devanagari glyph rendering.
 */
val SparkSansFont: FontFamily = FontFamily(
    Font(R.font.dm_sans, FontWeight.Normal),
    Font(R.font.dm_sans, FontWeight.Medium),
    Font(R.font.dm_sans, FontWeight.SemiBold),
    Font(R.font.dm_sans, FontWeight.Bold),
    Font(R.font.noto_sans_devanagari, FontWeight.Normal),
    Font(R.font.noto_sans_devanagari, FontWeight.Medium),
    Font(R.font.noto_sans_devanagari, FontWeight.SemiBold),
    Font(R.font.noto_sans_devanagari, FontWeight.Bold)
)

/**
 * Plus Jakarta Sans paired with Noto Sans Devanagari fallback.
 */
val PlusJakartaDevanagariFont: FontFamily = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans, FontWeight.Bold),
    Font(R.font.noto_sans_devanagari, FontWeight.Normal),
    Font(R.font.noto_sans_devanagari, FontWeight.Medium),
    Font(R.font.noto_sans_devanagari, FontWeight.SemiBold),
    Font(R.font.noto_sans_devanagari, FontWeight.Bold)
)

/**
 * Outfit paired with Noto Sans Devanagari fallback.
 */
val OutfitDevanagariFont: FontFamily = FontFamily(
    Font(R.font.outfit, FontWeight.Normal),
    Font(R.font.outfit, FontWeight.Medium),
    Font(R.font.outfit, FontWeight.SemiBold),
    Font(R.font.outfit, FontWeight.Bold),
    Font(R.font.noto_sans_devanagari, FontWeight.Normal),
    Font(R.font.noto_sans_devanagari, FontWeight.Medium),
    Font(R.font.noto_sans_devanagari, FontWeight.SemiBold),
    Font(R.font.noto_sans_devanagari, FontWeight.Bold)
)

/**
 * JetBrains Mono for crisp code blocks and inline code tokens.
 */
val SparkMonoFont: FontFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium),
    Font(R.font.jetbrains_mono, FontWeight.SemiBold),
    Font(R.font.jetbrains_mono, FontWeight.Bold)
)

enum class SparkFontChoice(
    val storageKey: String,
    val displayName: String,
    val subtitle: String,
    val licenseNote: String
) {
    SPARK_SANS(
        storageKey = "spark_sans",
        displayName = "Spark Sans",
        subtitle = "Clean modern letterforms · English & Hindi",
        licenseNote = "Built on DM Sans + Noto Sans Devanagari (SIL OFL 1.1)"
    ),
    INTER(
        storageKey = "inter",
        displayName = "Inter",
        subtitle = "Neutral editorial clarity · English & Hindi",
        licenseNote = "Inter + Noto Sans Devanagari (SIL OFL 1.1)"
    ),
    PLUS_JAKARTA(
        storageKey = "plus_jakarta",
        displayName = "Plus Jakarta Sans",
        subtitle = "Warm contemporary geometric · English & Hindi",
        licenseNote = "Plus Jakarta Sans + Noto Sans Devanagari (SIL OFL 1.1)"
    ),
    OUTFIT(
        storageKey = "outfit",
        displayName = "Outfit",
        subtitle = "Soft structured precision · English & Hindi",
        licenseNote = "Outfit + Noto Sans Devanagari (SIL OFL 1.1)"
    ),
    SYSTEM(
        storageKey = "system",
        displayName = "System Default",
        subtitle = "Native Android device typeface",
        licenseNote = "Device system sans-serif"
    );

    fun resolveFontFamily(): FontFamily = when (this) {
        SPARK_SANS -> SparkSansFont
        INTER -> InterFont
        PLUS_JAKARTA -> PlusJakartaDevanagariFont
        OUTFIT -> OutfitDevanagariFont
        SYSTEM -> FontFamily.SansSerif
    }

    companion object {
        fun fromKey(key: String?): SparkFontChoice =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: SPARK_SANS
    }
}

enum class SparkWeightPreference(
    val storageKey: String,
    val label: String,
    val bodyWeight: FontWeight,
    val emphasisWeight: FontWeight,
    val headingWeight: FontWeight
) {
    REGULAR(
        storageKey = "regular",
        label = "Balanced",
        bodyWeight = FontWeight.Normal,
        emphasisWeight = FontWeight.Medium,
        headingWeight = FontWeight.SemiBold
    ),
    MEDIUM(
        storageKey = "medium",
        label = "Crisp Medium",
        bodyWeight = FontWeight.Medium,
        emphasisWeight = FontWeight.SemiBold,
        headingWeight = FontWeight.Bold
    );

    companion object {
        fun fromKey(key: String?): SparkWeightPreference =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: REGULAR
    }
}

/**
 * Independent persisted typography configuration covering all 5 required profiles:
 * 1. Application UI
 * 2. Chat user messages
 * 3. AI response content (compact 15–16sp default vs oversized legacy output)
 * 4. Headings & section labels (section 20–23sp, main 24–28sp)
 * 5. Code blocks (JetBrains Mono)
 */
@Immutable
data class SparkTypographyConfig(
    val fontChoice: SparkFontChoice = SparkFontChoice.SPARK_SANS,
    val weightPreference: SparkWeightPreference = SparkWeightPreference.REGULAR,
    val subtleObliqueAccents: Boolean = true,
    // Profile 1: Application UI base body size (sp)
    val uiBodySizeSp: Float = DEFAULT_UI_BODY_SP,
    // Profile 2: Chat user message size (sp)
    val userMessageSizeSp: Float = DEFAULT_USER_MESSAGE_SP,
    // Profile 3: AI response content size (sp) — refined compact default 15.5sp
    val aiResponseSizeSp: Float = DEFAULT_AI_RESPONSE_SP,
    // Profile 4: Headings & section labels scale factor (default 1.0 -> section 21sp, main 25sp)
    val headingScale: Float = DEFAULT_HEADING_SCALE,
    // Profile 5: Code block monospace size (sp)
    val codeSizeSp: Float = DEFAULT_CODE_SP
) {
    val primaryFontFamily: FontFamily
        get() = fontChoice.resolveFontFamily()

    val codeFontFamily: FontFamily
        get() = SparkMonoFont

    val uiScaleRatio: Float
        get() = (uiBodySizeSp / DEFAULT_UI_BODY_SP).coerceIn(0.85f, 1.25f)

    // Profile 1: Application UI styles
    val uiBody: TextStyle
        get() = TextStyle(
            fontFamily = primaryFontFamily,
            fontWeight = weightPreference.bodyWeight,
            fontStyle = FontStyle.Normal,
            fontSize = uiBodySizeSp.sp,
            lineHeight = (uiBodySizeSp * 1.42f).sp,
            letterSpacing = (-0.05).sp
        )

    val uiSecondary: TextStyle
        get() = TextStyle(
            fontFamily = primaryFontFamily,
            fontWeight = weightPreference.bodyWeight,
            fontStyle = FontStyle.Normal,
            fontSize = (uiBodySizeSp - 1.5f).coerceIn(12f, 15.5f).sp,
            lineHeight = ((uiBodySizeSp - 1.5f).coerceIn(12f, 15.5f) * 1.4f).sp,
            letterSpacing = 0.sp
        )

    val uiLabel: TextStyle
        get() = TextStyle(
            fontFamily = primaryFontFamily,
            fontWeight = weightPreference.emphasisWeight,
            fontStyle = FontStyle.Normal,
            fontSize = (uiBodySizeSp - 2.0f).coerceIn(11.5f, 14.5f).sp,
            lineHeight = ((uiBodySizeSp - 2.0f).coerceIn(11.5f, 14.5f) * 1.35f).sp,
            letterSpacing = 0.1.sp
        )

    // Profile 2: Chat user messages
    val userMessage: TextStyle
        get() = TextStyle(
            fontFamily = primaryFontFamily,
            fontWeight = weightPreference.bodyWeight,
            fontStyle = FontStyle.Normal,
            fontSize = userMessageSizeSp.sp,
            lineHeight = (userMessageSizeSp * 1.44f).sp,
            letterSpacing = (-0.05).sp
        )

    // Profile 3: AI response content (compact, comfortable reading cadence)
    val aiResponseBody: TextStyle
        get() = TextStyle(
            fontFamily = primaryFontFamily,
            fontWeight = weightPreference.bodyWeight,
            fontStyle = FontStyle.Normal,
            fontSize = aiResponseSizeSp.sp,
            lineHeight = (aiResponseSizeSp * 1.50f).sp,
            letterSpacing = (-0.05).sp
        )

    val aiResponseSecondary: TextStyle
        get() = TextStyle(
            fontFamily = primaryFontFamily,
            fontWeight = weightPreference.bodyWeight,
            fontStyle = FontStyle.Normal,
            fontSize = (aiResponseSizeSp - 2.0f).coerceIn(12.5f, 15f).sp,
            lineHeight = ((aiResponseSizeSp - 2.0f).coerceIn(12.5f, 15f) * 1.42f).sp,
            letterSpacing = 0.sp
        )

    // Profile 4: Headings and section labels (Main: 24-28sp, Section: 20-23sp)
    val mainHeadingSizeSp: Float
        get() = (25.0f * headingScale).coerceIn(22f, 30f)

    val sectionHeadingSizeSp: Float
        get() = (21.0f * headingScale).coerceIn(18f, 26f)

    val subHeadingSizeSp: Float
        get() = (17.5f * headingScale).coerceIn(15.5f, 22f)

    val mainHeading: TextStyle
        get() = TextStyle(
            fontFamily = primaryFontFamily,
            fontWeight = weightPreference.headingWeight,
            fontStyle = FontStyle.Normal,
            fontSize = mainHeadingSizeSp.sp,
            lineHeight = (mainHeadingSizeSp * 1.24f).sp,
            letterSpacing = (-0.35).sp
        )

    val sectionHeading: TextStyle
        get() = TextStyle(
            fontFamily = primaryFontFamily,
            fontWeight = weightPreference.headingWeight,
            fontStyle = FontStyle.Normal,
            fontSize = sectionHeadingSizeSp.sp,
            lineHeight = (sectionHeadingSizeSp * 1.28f).sp,
            letterSpacing = (-0.2).sp
        )

    val subHeading: TextStyle
        get() = TextStyle(
            fontFamily = primaryFontFamily,
            fontWeight = weightPreference.emphasisWeight,
            fontStyle = FontStyle.Normal,
            fontSize = subHeadingSizeSp.sp,
            lineHeight = (subHeadingSizeSp * 1.32f).sp,
            letterSpacing = (-0.1).sp
        )

    val sectionLabel: TextStyle
        get() = TextStyle(
            fontFamily = primaryFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontStyle = FontStyle.Normal,
            fontSize = (12.0f * headingScale).coerceIn(11f, 14f).sp,
            lineHeight = (16.0f * headingScale).coerceIn(14f, 18f).sp,
            letterSpacing = 0.6.sp
        )

    // Restrained oblique visual accent ONLY for selected micro-accents (never normal body copy)
    val accentSubtitle: TextStyle
        get() = TextStyle(
            fontFamily = primaryFontFamily,
            fontWeight = weightPreference.bodyWeight,
            fontStyle = if (subtleObliqueAccents) FontStyle.Italic else FontStyle.Normal,
            fontSize = (uiBodySizeSp - 1.0f).coerceIn(13f, 16f).sp,
            lineHeight = ((uiBodySizeSp - 1.0f).coerceIn(13f, 16f) * 1.38f).sp,
            letterSpacing = 0.sp
        )

    // Profile 5: Code blocks
    val codeBlock: TextStyle
        get() = TextStyle(
            fontFamily = codeFontFamily,
            fontWeight = FontWeight.Normal,
            fontStyle = FontStyle.Normal,
            fontSize = codeSizeSp.sp,
            lineHeight = (codeSizeSp * 1.48f).sp,
            letterSpacing = 0.sp
        )

    val inlineCode: TextStyle
        get() = TextStyle(
            fontFamily = codeFontFamily,
            fontWeight = FontWeight.Medium,
            fontStyle = FontStyle.Normal,
            fontSize = (codeSizeSp + 0.25f).coerceIn(11.5f, 16.5f).sp,
            lineHeight = ((codeSizeSp + 0.25f) * 1.35f).sp
        )

    fun toMaterialTypography(): Typography {
        val family = primaryFontFamily
        return Typography(
            displayLarge = TextStyle(
                fontFamily = family,
                fontWeight = FontWeight.Bold,
                fontSize = (32f * headingScale).coerceIn(28f, 38f).sp,
                lineHeight = (38f * headingScale).coerceIn(34f, 44f).sp,
                letterSpacing = (-0.5).sp
            ),
            displayMedium = TextStyle(
                fontFamily = family,
                fontWeight = weightPreference.headingWeight,
                fontSize = (28f * headingScale).coerceIn(24f, 33f).sp,
                lineHeight = (34f * headingScale).coerceIn(30f, 39f).sp,
                letterSpacing = (-0.35).sp
            ),
            headlineLarge = mainHeading,
            headlineMedium = sectionHeading,
            headlineSmall = subHeading,
            titleLarge = sectionHeading,
            titleMedium = subHeading,
            titleSmall = TextStyle(
                fontFamily = family,
                fontWeight = weightPreference.emphasisWeight,
                fontSize = uiBodySizeSp.sp,
                lineHeight = (uiBodySizeSp * 1.35f).sp,
                letterSpacing = (-0.05).sp
            ),
            bodyLarge = uiBody,
            bodyMedium = uiSecondary,
            bodySmall = TextStyle(
                fontFamily = family,
                fontWeight = weightPreference.bodyWeight,
                fontSize = (uiBodySizeSp - 2.5f).coerceIn(11.5f, 14f).sp,
                lineHeight = ((uiBodySizeSp - 2.5f).coerceIn(11.5f, 14f) * 1.38f).sp
            ),
            labelLarge = TextStyle(
                fontFamily = family,
                fontWeight = weightPreference.emphasisWeight,
                fontSize = (uiBodySizeSp - 1.0f).coerceIn(12.5f, 15.5f).sp,
                lineHeight = ((uiBodySizeSp - 1.0f).coerceIn(12.5f, 15.5f) * 1.35f).sp
            ),
            labelMedium = uiLabel,
            labelSmall = TextStyle(
                fontFamily = family,
                fontWeight = FontWeight.Medium,
                fontSize = (uiBodySizeSp - 3.5f).coerceIn(10.5f, 13f).sp,
                lineHeight = ((uiBodySizeSp - 3.5f).coerceIn(10.5f, 13f) * 1.3f).sp,
                letterSpacing = 0.2.sp
            )
        )
    }

    companion object {
        const val DEFAULT_UI_BODY_SP = 15.0f
        const val DEFAULT_USER_MESSAGE_SP = 15.5f
        const val DEFAULT_AI_RESPONSE_SP = 15.5f
        const val DEFAULT_HEADING_SCALE = 1.0f
        const val DEFAULT_CODE_SP = 13.5f

        val MIN_UI_BODY_SP = 13.0f
        val MAX_UI_BODY_SP = 18.0f
        val MIN_CHAT_SP = 13.0f
        val MAX_CHAT_SP = 19.5f
        val MIN_HEADING_SCALE = 0.88f
        val MAX_HEADING_SCALE = 1.16f
        val MIN_CODE_SP = 11.5f
        val MAX_CODE_SP = 16.5f
    }
}

val LocalSparkTypography = staticCompositionLocalOf { SparkTypographyConfig() }

/**
 * Persistent typography store (SharedPreferences-backed) with instant reactive StateFlow updates.
 */
object SparkTypographyStore {
    private const val PREFS_NAME = "spark_typography_v1"
    private const val KEY_FONT_CHOICE = "font_choice"
    private const val KEY_WEIGHT_PREF = "weight_pref"
    private const val KEY_OBLIQUE_ACCENTS = "subtle_oblique_accents"
    private const val KEY_UI_SIZE_SP = "ui_body_size_sp"
    private const val KEY_USER_MSG_SIZE_SP = "user_msg_size_sp"
    private const val KEY_AI_RESP_SIZE_SP = "ai_resp_size_sp"
    private const val KEY_HEADING_SCALE = "heading_scale"
    private const val KEY_CODE_SIZE_SP = "code_size_sp"

    @Volatile
    private var initialized = false

    private val _config = MutableStateFlow(SparkTypographyConfig())
    val config: StateFlow<SparkTypographyConfig> = _config.asStateFlow()

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            _config.value = readFromPrefs(prefs(context))
            initialized = true
        }
    }

    fun reloadFromStorage(context: Context) {
        synchronized(this) {
            _config.value = readFromPrefs(prefs(context))
            initialized = true
        }
    }

    private fun readFromPrefs(p: SharedPreferences): SparkTypographyConfig {
        return SparkTypographyConfig(
            fontChoice = SparkFontChoice.fromKey(p.getString(KEY_FONT_CHOICE, SparkFontChoice.SPARK_SANS.storageKey)),
            weightPreference = SparkWeightPreference.fromKey(p.getString(KEY_WEIGHT_PREF, SparkWeightPreference.REGULAR.storageKey)),
            subtleObliqueAccents = p.getBoolean(KEY_OBLIQUE_ACCENTS, true),
            uiBodySizeSp = p.getFloat(KEY_UI_SIZE_SP, SparkTypographyConfig.DEFAULT_UI_BODY_SP)
                .coerceIn(SparkTypographyConfig.MIN_UI_BODY_SP, SparkTypographyConfig.MAX_UI_BODY_SP),
            userMessageSizeSp = p.getFloat(KEY_USER_MSG_SIZE_SP, SparkTypographyConfig.DEFAULT_USER_MESSAGE_SP)
                .coerceIn(SparkTypographyConfig.MIN_CHAT_SP, SparkTypographyConfig.MAX_CHAT_SP),
            aiResponseSizeSp = p.getFloat(KEY_AI_RESP_SIZE_SP, SparkTypographyConfig.DEFAULT_AI_RESPONSE_SP)
                .coerceIn(SparkTypographyConfig.MIN_CHAT_SP, SparkTypographyConfig.MAX_CHAT_SP),
            headingScale = p.getFloat(KEY_HEADING_SCALE, SparkTypographyConfig.DEFAULT_HEADING_SCALE)
                .coerceIn(SparkTypographyConfig.MIN_HEADING_SCALE, SparkTypographyConfig.MAX_HEADING_SCALE),
            codeSizeSp = p.getFloat(KEY_CODE_SIZE_SP, SparkTypographyConfig.DEFAULT_CODE_SP)
                .coerceIn(SparkTypographyConfig.MIN_CODE_SP, SparkTypographyConfig.MAX_CODE_SP)
        )
    }

    private fun persist(context: Context, cfg: SparkTypographyConfig) {
        _config.value = cfg
        initialized = true
        prefs(context).edit()
            .putString(KEY_FONT_CHOICE, cfg.fontChoice.storageKey)
            .putString(KEY_WEIGHT_PREF, cfg.weightPreference.storageKey)
            .putBoolean(KEY_OBLIQUE_ACCENTS, cfg.subtleObliqueAccents)
            .putFloat(KEY_UI_SIZE_SP, cfg.uiBodySizeSp)
            .putFloat(KEY_USER_MSG_SIZE_SP, cfg.userMessageSizeSp)
            .putFloat(KEY_AI_RESP_SIZE_SP, cfg.aiResponseSizeSp)
            .putFloat(KEY_HEADING_SCALE, cfg.headingScale)
            .putFloat(KEY_CODE_SIZE_SP, cfg.codeSizeSp)
            .apply()
    }

    fun update(context: Context, transform: (SparkTypographyConfig) -> SparkTypographyConfig) {
        init(context)
        val next = transform(_config.value)
        val clamped = next.copy(
            uiBodySizeSp = next.uiBodySizeSp.coerceIn(SparkTypographyConfig.MIN_UI_BODY_SP, SparkTypographyConfig.MAX_UI_BODY_SP),
            userMessageSizeSp = next.userMessageSizeSp.coerceIn(SparkTypographyConfig.MIN_CHAT_SP, SparkTypographyConfig.MAX_CHAT_SP),
            aiResponseSizeSp = next.aiResponseSizeSp.coerceIn(SparkTypographyConfig.MIN_CHAT_SP, SparkTypographyConfig.MAX_CHAT_SP),
            headingScale = next.headingScale.coerceIn(SparkTypographyConfig.MIN_HEADING_SCALE, SparkTypographyConfig.MAX_HEADING_SCALE),
            codeSizeSp = next.codeSizeSp.coerceIn(SparkTypographyConfig.MIN_CODE_SP, SparkTypographyConfig.MAX_CODE_SP)
        )
        persist(context, clamped)
    }

    fun setFontChoice(context: Context, choice: SparkFontChoice) =
        update(context) { it.copy(fontChoice = choice) }

    fun setWeightPreference(context: Context, weight: SparkWeightPreference) =
        update(context) { it.copy(weightPreference = weight) }

    fun setSubtleObliqueAccents(context: Context, enabled: Boolean) =
        update(context) { it.copy(subtleObliqueAccents = enabled) }

    fun setUiBodySize(context: Context, sizeSp: Float) =
        update(context) { it.copy(uiBodySizeSp = sizeSp) }

    fun setUserMessageSize(context: Context, sizeSp: Float) =
        update(context) { it.copy(userMessageSizeSp = sizeSp) }

    fun setAiResponseSize(context: Context, sizeSp: Float) =
        update(context) { it.copy(aiResponseSizeSp = sizeSp) }

    fun setHeadingScale(context: Context, scale: Float) =
        update(context) { it.copy(headingScale = scale) }

    fun setCodeSize(context: Context, sizeSp: Float) =
        update(context) { it.copy(codeSizeSp = sizeSp) }

    fun resetToDefault(context: Context) {
        persist(context, SparkTypographyConfig())
    }

    fun resetInMemoryForTest() {
        synchronized(this) {
            initialized = false
            _config.value = SparkTypographyConfig()
        }
    }
}
