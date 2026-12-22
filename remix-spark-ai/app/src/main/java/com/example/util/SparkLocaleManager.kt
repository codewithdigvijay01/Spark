package com.example.util

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Step 12: Supported per-app UI languages (English and Hindi only).
 */
enum class SparkAppLanguage(
    val tag: String,
    val nativeLabel: String,
    val englishName: String
) {
    ENGLISH("en", "English", "English"),
    HINDI("hi", "हिन्दी", "Hindi");

    companion object {
        fun fromTag(raw: String?): SparkAppLanguage {
            val cleaned = raw?.trim()?.lowercase(Locale.US).orEmpty()
            return if (cleaned == "hi" || cleaned.startsWith("hi-") || cleaned.startsWith("hi_")) {
                HINDI
            } else {
                ENGLISH
            }
        }
    }
}

/**
 * Applies and persists per-app locale (English / Hindi) immediately across Android 8–16:
 * - Android 13+: syncs with system `LocaleManager.applicationLocales` (per-app language settings)
 * - All API levels: updates `Locale.setDefault`, wraps `MainActivity.attachBaseContext`, and emits
 *   on [languageFlow] so Jetpack Compose recomposes instantly without restarting or losing state.
 */
object SparkLocaleManager {
    private const val PREFS_NAME = "spark_ui_prefs"
    private const val KEY_APP_LANGUAGE = "app_language_tag_v1"

    private val _languageFlow = MutableStateFlow(SparkAppLanguage.ENGLISH)
    val languageFlow: StateFlow<SparkAppLanguage> = _languageFlow.asStateFlow()

    fun init(context: Context): SparkAppLanguage {
        val appCtx = context.applicationContext ?: context
        val storedTag = try {
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_APP_LANGUAGE, null)
        } catch (_: Exception) {
            null
        }
        val systemAppTag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val lm = appCtx.getSystemService(LocaleManager::class.java)
                lm?.applicationLocales?.takeIf { !it.isEmpty }?.get(0)?.language
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
        val resolved = SparkAppLanguage.fromTag(storedTag ?: systemAppTag ?: "en")
        _languageFlow.value = resolved
        applyDefaultLocale(resolved)
        return resolved
    }

    fun setLanguage(context: Context, language: SparkAppLanguage) {
        val appCtx = context.applicationContext ?: context
        _languageFlow.value = language
        applyDefaultLocale(language)
        try {
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_APP_LANGUAGE, language.tag)
                .commit()
        } catch (_: Exception) {
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val lm = appCtx.getSystemService(LocaleManager::class.java)
                lm?.applicationLocales = LocaleList.forLanguageTags(language.tag)
            } catch (_: Exception) {
            }
        }
        UiPrefs.setAppLanguage(appCtx, language.tag)
    }

    fun wrapContext(base: Context): Context {
        val savedTag = try {
            base.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_APP_LANGUAGE, null)
        } catch (_: Exception) {
            null
        }
        val lang = if (savedTag != null) SparkAppLanguage.fromTag(savedTag) else _languageFlow.value
        val locale = Locale.forLanguageTag(lang.tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }

    fun localizedConfiguration(base: Configuration, language: SparkAppLanguage): Configuration {
        val locale = Locale.forLanguageTag(language.tag)
        return Configuration(base).apply {
            setLocale(locale)
            setLocales(LocaleList(locale))
        }
    }

    private fun applyDefaultLocale(language: SparkAppLanguage) {
        runCatching {
            Locale.setDefault(Locale.forLanguageTag(language.tag))
        }
    }
}

/**
 * Localized UI strings for English and Hindi across Settings, General, Safety, Security,
 * Storage, Privacy, History, Home/Chat greetings, and Owner context.
 */
data class SparkLocalizedStrings(
    val language: SparkAppLanguage,
    // Settings Root & Common
    val settingsTitle: String,
    val accountSection: String,
    val usageAndLimits: String,
    val parentalControls: String,
    val email: String,
    val age: String,
    val appearance: String,
    val accentColour: String,
    val customizeSpark: String,
    val customizeSubtitle: String,
    val general: String,
    val notifications: String,
    val voice: String,
    val animationsAndGlass: String,
    val assistantAndPermissions: String,
    val safetyAndWellbeing: String,
    val securityAndLogin: String,
    val storage: String,
    val privacyCenter: String,
    val historyAndData: String,
    val aboutSpark: String,
    val sendFeedback: String,
    val version: String,
    val meetTheDeveloper: String,
    val signOut: String,
    val searchSettingsPlaceholder: String,
    val save: String,
    val cancel: String,
    val done: String,
    val onLabel: String,
    val offLabel: String,
    val newBadge: String,
    // Step 12: General Screen
    val profileAndIdentitySection: String,
    val nicknameTitle: String,
    val nicknamePlaceholder: String,
    val nicknameSubtitle: String,
    val appLanguageTitle: String,
    val appLanguageSubtitle: String,
    val whatSparkKnowsTitle: String,
    val whatSparkKnowsSubtitle: String,
    val shareExactAgeTitle: String,
    val shareExactAgeSubtitle: String,
    val exactAgeInputLabel: String,
    val answersAndSpeedSection: String,
    val visualAnswersTitle: String,
    val visualAnswersDefault: String,
    val visualAnswersMinimal: String,
    val visualAnswersRich: String,
    val visualAnswersDefaultDesc: String,
    val visualAnswersMinimalDesc: String,
    val visualAnswersRichDesc: String,
    val fastAnswersTitle: String,
    val fastAnswersSubtitle: String,
    val fastTagLabel: String,
    val homepageSuggestionsTitle: String,
    val homepageSuggestionsSubtitle: String,
    val searchAndResearchSection: String,
    val webSearchTitle: String,
    val webSearchSubtitle: String,
    val deepResearchTitle: String,
    val deepResearchSubtitle: String,
    val spaceSearchTitle: String,
    val spaceSearchSubtitle: String,
    val aiToolsSection: String,
    // Step 12: Home / Chat greetings
    val goodMorning: String,
    val goodAfternoon: String,
    val goodEvening: String,
    val hello: String,
    val guestName: String,
    val whatCanIHelpWith: String,
    val spaceSearchPlaceholder: String,
    val spaceSearchSectionHeader: String,
    // Step 13: Safety & Wellbeing
    val teenSafeguardsTitle: String,
    val teenSafeguardsSubtitle: String,
    val teenSafeguardsLockedNotice: String,
    val breakRemindersTitle: String,
    val breakRemindersSubtitle: String,
    val breakEvery30Min: String,
    val breakEvery60Min: String,
    val quietHoursTitle: String,
    val quietHoursSharedSubtitle: String,
    val needToTalkTitle: String,
    val needToTalkBody: String,
    val callTeleManasButton: String,
    val teleManasVerifyNote: String,
    // Step 13: Security & Login
    val signedInAccountTitle: String,
    val appLockTitle: String,
    val appLockSubtitle: String,
    val lockTimeoutTitle: String,
    val timeoutImmediately: String,
    val timeout1Min: String,
    val timeout5Min: String,
    val timeout15Min: String,
    val hidePreviewsTitle: String,
    val hidePreviewsSubtitle: String,
    val deleteAccountTitle: String,
    val deleteAccountSubtitle: String,
    // Step 13: Storage, Privacy, History
    val storageChatsLabel: String,
    val storageImagesLabel: String,
    val storageCacheLabel: String,
    val clearCacheTitle: String,
    val clearCacheSubtitle: String,
    val privacyPolicyTitle: String,
    val termsOfServiceTitle: String,
    val permissionOverviewTitle: String,
    val activityAndPrivacyTitle: String,
    val activityAndPrivacySubtitle: String,
    val dataControlsSection: String,
    val downloadMyDataTitle: String,
    val clearChatHistoryTitle: String,
    val clearChatHistorySubtitle: String,
    val deleteAccountDataTitle: String,
    val deleteAccountDataSubtitle: String
)

object SparkStrings {
    val English = SparkLocalizedStrings(
        language = SparkAppLanguage.ENGLISH,
        settingsTitle = "Settings",
        accountSection = "ACCOUNT",
        usageAndLimits = "Usage and limits",
        parentalControls = "Parental controls",
        email = "Email",
        age = "Age",
        appearance = "Appearance",
        accentColour = "Accent colour",
        customizeSpark = "Customize Spark",
        customizeSubtitle = "Personality, memory, plugins and more",
        general = "General",
        notifications = "Notifications",
        voice = "Voice",
        animationsAndGlass = "Animations & glass",
        assistantAndPermissions = "Assistant & permissions",
        safetyAndWellbeing = "Safety & wellbeing",
        securityAndLogin = "Security and login",
        storage = "Storage",
        privacyCenter = "Privacy center",
        historyAndData = "History and data",
        aboutSpark = "About Spark",
        sendFeedback = "Send Feedback",
        version = "Version",
        meetTheDeveloper = "Meet the developer",
        signOut = "Sign out",
        searchSettingsPlaceholder = "Search settings",
        save = "Save",
        cancel = "Cancel",
        done = "Done",
        onLabel = "On",
        offLabel = "Off",
        newBadge = "New",
        profileAndIdentitySection = "IDENTITY & LANGUAGE",
        nicknameTitle = "Nickname",
        nicknamePlaceholder = "What should Spark call you?",
        nicknameSubtitle = "Used in greetings and AI conversations",
        appLanguageTitle = "App language",
        appLanguageSubtitle = "Instant app-wide interface language",
        whatSparkKnowsTitle = "What Spark knows about you",
        whatSparkKnowsSubtitle = "Read-only summary shared with Spark on each request",
        shareExactAgeTitle = "Share exact age with Spark",
        shareExactAgeSubtitle = "Off by default; otherwise Spark only knows your age group",
        exactAgeInputLabel = "Your exact age (years)",
        answersAndSpeedSection = "ANSWERS & HOME",
        visualAnswersTitle = "Visual answers",
        visualAnswersDefault = "Default",
        visualAnswersMinimal = "Minimal",
        visualAnswersRich = "Rich",
        visualAnswersDefaultDesc = "Balanced text with cards when helpful",
        visualAnswersMinimalDesc = "Plain text only — no tables, diagrams, or visual cards",
        visualAnswersRichDesc = "Tables, structured lists, diagrams, and image results",
        fastAnswersTitle = "Fast answers",
        fastAnswersSubtitle = "Simple general-knowledge queries use the fast model without memory",
        fastTagLabel = "Fast",
        homepageSuggestionsTitle = "Homepage suggestions",
        homepageSuggestionsSubtitle = "Unread important mail, today's events & prompt ideas (30m cache)",
        searchAndResearchSection = "SEARCH & SPACE",
        webSearchTitle = "Web search",
        webSearchSubtitle = "Google Search grounding with live source chips",
        deepResearchTitle = "Deep research",
        deepResearchSubtitle = "Multi-step plan, search, page reading & cited synthesis",
        spaceSearchTitle = "Space search",
        spaceSearchSubtitle = "Search your chats, memories, files, images & schedules",
        aiToolsSection = "AI TOOLS",
        goodMorning = "Good morning",
        goodAfternoon = "Good afternoon",
        goodEvening = "Good evening",
        hello = "Hello",
        guestName = "Guest",
        whatCanIHelpWith = "What can I help with?",
        spaceSearchPlaceholder = "Search chats & your Spark space",
        spaceSearchSectionHeader = "FROM YOUR SPACE",
        teenSafeguardsTitle = "Teen safeguards",
        teenSafeguardsSubtitle = "Stricter safety filters and zero mature content",
        teenSafeguardsLockedNotice = "Locked ON for Child/Teen age groups",
        breakRemindersTitle = "Break reminders",
        breakRemindersSubtitle = "Gentle nudge during continuous Spark sessions",
        breakEvery30Min = "Every 30 min",
        breakEvery60Min = "Every 60 min",
        quietHoursTitle = "Quiet hours",
        quietHoursSharedSubtitle = "Shared with Notifications",
        needToTalkTitle = "Need to talk to someone?",
        needToTalkBody = "Free, confidential 24×7 mental health support is available through Tele-MANAS (India).",
        callTeleManasButton = "Call Tele-MANAS 14416",
        teleManasVerifyNote = "Helpline number 14416 (India National Tele Mental Health Programme — verify regional number before release).",
        signedInAccountTitle = "Signed-in account",
        appLockTitle = "App lock",
        appLockSubtitle = "Require fingerprint, face, or device PIN when opening Spark",
        lockTimeoutTitle = "Lock timeout",
        timeoutImmediately = "Immediately",
        timeout1Min = "After 1 minute",
        timeout5Min = "After 5 minutes",
        timeout15Min = "After 15 minutes",
        hidePreviewsTitle = "Hide previews in recents",
        hidePreviewsSubtitle = "Block screenshots and hide app preview in recent tasks",
        deleteAccountTitle = "Delete account",
        deleteAccountSubtitle = "Re-authenticate and permanently wipe your Spark account & data",
        storageChatsLabel = "Chats & local database",
        storageImagesLabel = "Images & saved media",
        storageCacheLabel = "Temporary cache",
        clearCacheTitle = "Clear cache",
        clearCacheSubtitle = "Remove temporary files, thumbnails & audio cache",
        privacyPolicyTitle = "Privacy Policy",
        termsOfServiceTitle = "Terms of Service",
        permissionOverviewTitle = "Permission overview",
        activityAndPrivacyTitle = "Activity & privacy",
        activityAndPrivacySubtitle = "Review & undo recent phone, mode, and assistant actions",
        dataControlsSection = "DATA CONTROLS",
        downloadMyDataTitle = "Download my data",
        clearChatHistoryTitle = "Clear chat history",
        clearChatHistorySubtitle = "Permanently delete all conversations from this device and cloud",
        deleteAccountDataTitle = "Delete account data",
        deleteAccountDataSubtitle = "Wipe saved memories, custom personas & instructions"
    )

    val Hindi = SparkLocalizedStrings(
        language = SparkAppLanguage.HINDI,
        settingsTitle = "सेटिंग्स",
        accountSection = "खाता",
        usageAndLimits = "उपयोग और सीमाएँ",
        parentalControls = "अभिभावक नियंत्रण",
        email = "ईमेल",
        age = "आयु",
        appearance = "रूप-रंग",
        accentColour = "एक्सेंट रंग",
        customizeSpark = "Spark कस्टमाइज़ करें",
        customizeSubtitle = "व्यक्तित्व, मेमोरी, प्लगइन और अधिक",
        general = "सामान्य",
        notifications = "सूचनाएँ",
        voice = "आवाज़",
        animationsAndGlass = "एनिमेशन और ग्लास",
        assistantAndPermissions = "असिस्टेंट और अनुमतियाँ",
        safetyAndWellbeing = "सुरक्षा और कल्याण",
        securityAndLogin = "सुरक्षा और लॉगिन",
        storage = "स्टोरेज",
        privacyCenter = "गोपनीयता केंद्र",
        historyAndData = "इतिहास और डेटा",
        aboutSpark = "Spark के बारे में",
        sendFeedback = "फ़ीडबैक भेजें",
        version = "संस्करण",
        meetTheDeveloper = "डेवलपर से मिलें",
        signOut = "साइन आउट",
        searchSettingsPlaceholder = "सेटिंग्स खोजें",
        save = "सहेजें",
        cancel = "रद्द करें",
        done = "पूर्ण",
        onLabel = "चालू",
        offLabel = "बंद",
        newBadge = "नया",
        profileAndIdentitySection = "पहचान और भाषा",
        nicknameTitle = "उपनाम (Nickname)",
        nicknamePlaceholder = "Spark आपको किस नाम से बुलाए?",
        nicknameSubtitle = "अभिवादन और AI बातचीत में उपयोग किया जाता है",
        appLanguageTitle = "ऐप भाषा",
        appLanguageSubtitle = "तुरंत लागू होने वाली ऐप भाषा",
        whatSparkKnowsTitle = "Spark आपके बारे में क्या जानता है",
        whatSparkKnowsSubtitle = "हर अनुरोध पर साझा किया जाने वाला केवल-पढ़ने योग्य सारांश",
        shareExactAgeTitle = "Spark के साथ सटीक आयु साझा करें",
        shareExactAgeSubtitle = "डिफ़ॉल्ट रूप से बंद; अन्यथा Spark केवल आपका आयु वर्ग जानता है",
        exactAgeInputLabel = "आपकी सटीक आयु (वर्षों में)",
        answersAndSpeedSection = "उत्तर और होम",
        visualAnswersTitle = "विज़ुअल उत्तर",
        visualAnswersDefault = "डिफ़ॉल्ट",
        visualAnswersMinimal = "न्यूनतम",
        visualAnswersRich = "समृद्ध",
        visualAnswersDefaultDesc = "संतुलित टेक्स्ट और उपयोगी होने पर कार्ड",
        visualAnswersMinimalDesc = "केवल सादा टेक्स्ट — कोई तालिका, आरेख या विज़ुअल कार्ड नहीं",
        visualAnswersRichDesc = "तालिकाएँ, संरचित सूचियाँ, आरेख और छवि परिणाम",
        fastAnswersTitle = "त्वरित उत्तर (Fast answers)",
        fastAnswersSubtitle = "सामान्य ज्ञान के सरल प्रश्न बिना मेमोरी के तेज़ मॉडल पर चलते हैं",
        fastTagLabel = "तेज़",
        homepageSuggestionsTitle = "होमपेज सुझाव",
        homepageSuggestionsSubtitle = "ज़रूरी अनपढ़े ईमेल, आज के इवेंट और प्रॉम्प्ट सुझाव (30 मिनट कैश)",
        searchAndResearchSection = "खोज और स्पेस",
        webSearchTitle = "वेब खोज",
        webSearchSubtitle = "लाइव स्रोत चिप्स के साथ Google Search ग्राउंडिंग",
        deepResearchTitle = "डीप रिसर्च",
        deepResearchSubtitle = "बहु-चरणीय योजना, वेब खोज, पृष्ठ पढ़ना और स्रोतों सहित सारांश",
        spaceSearchTitle = "स्पेस सर्च",
        spaceSearchSubtitle = "अपनी चैट, मेमोरी, फ़ाइलें, छवियाँ और शेड्यूल खोजें",
        aiToolsSection = "AI टूल्स",
        goodMorning = "सुप्रभात",
        goodAfternoon = "नमस्कार",
        goodEvening = "शुभ संध्या",
        hello = "नमस्ते",
        guestName = "अतिथि",
        whatCanIHelpWith = "मैं आपकी क्या मदद कर सकता हूँ?",
        spaceSearchPlaceholder = "चैट और अपना Spark स्पेस खोजें",
        spaceSearchSectionHeader = "आपके स्पेस से",
        teenSafeguardsTitle = "किशोर सुरक्षा (Teen safeguards)",
        teenSafeguardsSubtitle = "सख्त सुरक्षा फ़िल्टर और कोई वयस्क सामग्री नहीं",
        teenSafeguardsLockedNotice = "बच्चों/किशोर खातों के लिए लॉक और चालू",
        breakRemindersTitle = "ब्रेक रिमाइंडर",
        breakRemindersSubtitle = "लगातार उपयोग के दौरान आराम का सौम्य संकेत",
        breakEvery30Min = "हर 30 मिनट",
        breakEvery60Min = "हर 60 मिनट",
        quietHoursTitle = "शांत समय (Quiet hours)",
        quietHoursSharedSubtitle = "सूचनाओं के साथ साझा किया गया",
        needToTalkTitle = "क्या किसी से बात करनी है?",
        needToTalkBody = "टेली-मानस (भारत) पर 24×7 निःशुल्क और गोपनीय मानसिक स्वास्थ्य सहायता उपलब्ध है।",
        callTeleManasButton = "Tele-MANAS 14416 पर कॉल करें",
        teleManasVerifyNote = "हेल्पलाइन नंबर 14416 (राष्ट्रीय टेली मानसिक स्वास्थ्य कार्यक्रम — रिलीज़ से पहले क्षेत्रीय नंबर सत्यापित करें)।",
        signedInAccountTitle = "साइन-इन खाता",
        appLockTitle = "ऐप लॉक",
        appLockSubtitle = "Spark खोलते समय फ़िंगरप्रिंट, फेस या डिवाइस पिन आवश्यक करें",
        lockTimeoutTitle = "लॉक टाइमआउट",
        timeoutImmediately = "तुरंत",
        timeout1Min = "1 मिनट बाद",
        timeout5Min = "5 मिनट बाद",
        timeout15Min = "15 मिनट बाद",
        hidePreviewsTitle = "रीसेंट में प्रीव्यू छिपाएँ",
        hidePreviewsSubtitle = "स्क्रीनशॉट रोकें और रीसेंट ऐप्स में प्रीव्यू छिपाएँ",
        deleteAccountTitle = "खाता हटाएँ",
        deleteAccountSubtitle = "पुनः सत्यापन करें और अपना Spark खाता व सारा डेटा स्थायी रूप से मिटाएँ",
        storageChatsLabel = "चैट और स्थानीय डेटाबेस",
        storageImagesLabel = "छवियाँ और सहेजा गया मीडिया",
        storageCacheLabel = "अस्थायी कैश",
        clearCacheTitle = "कैश साफ़ करें",
        clearCacheSubtitle = "अस्थायी फ़ाइलें, थंबनेल और ऑडियो कैश हटाएँ",
        privacyPolicyTitle = "गोपनीयता नीति",
        termsOfServiceTitle = "सेवा की शर्तें",
        permissionOverviewTitle = "अनुमतियों का सारांश",
        activityAndPrivacyTitle = "गतिविधि और गोपनीयता",
        activityAndPrivacySubtitle = "हाल के फ़ोन, मोड और असिस्टेंट कार्यों की समीक्षा व पूर्ववत करें",
        dataControlsSection = "डेटा नियंत्रण",
        downloadMyDataTitle = "मेरा डेटा डाउनलोड करें",
        clearChatHistoryTitle = "चैट इतिहास साफ़ करें",
        clearChatHistorySubtitle = "इस डिवाइस और क्लाउड से सभी बातचीत स्थायी रूप से हटाएँ",
        deleteAccountDataTitle = "खाता डेटा हटाएँ",
        deleteAccountDataSubtitle = "सहेजी गई मेमोरी, कस्टम पर्सोना और निर्देश मिटाएँ"
    )

    fun forLanguage(language: SparkAppLanguage): SparkLocalizedStrings =
        if (language == SparkAppLanguage.HINDI) Hindi else English
}

val LocalSparkStrings = compositionLocalOf { SparkStrings.English }

@Composable
fun sparkStrings(): SparkLocalizedStrings = LocalSparkStrings.current
