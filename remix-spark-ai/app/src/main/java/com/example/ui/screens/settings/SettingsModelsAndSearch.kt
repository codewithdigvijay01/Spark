package com.example.ui.screens.settings

/**
 * Navigation destinations inside the redesigned Settings architecture (Step 8).
 */
enum class SettingsDestination(
    val order: Int,
    val title: String
) {
    HOME(0, "Settings"),
    ACCOUNT_USAGE(1, "Usage and limits"),
    ACCOUNT_PARENTAL(2, "Parental controls"),
    GENERAL(3, "General"),
    NOTIFICATIONS(4, "Notifications"),
    VOICE(5, "Voice"),
    ANIMATIONS_GLASS(6, "Animations & glass"),
    ASSISTANT_PERMISSIONS(7, "Assistant & permissions"),
    SAFETY_WELLBEING(8, "Safety & wellbeing"),
    SECURITY_LOGIN(9, "Security and login"),
    STORAGE(10, "Storage"),
    PRIVACY_CENTER(11, "Privacy center"),
    HISTORY_DATA(12, "History and data"),
    ABOUT_SPARK(13, "About Spark"),
    ACCOUNT_AGE(14, "Age"),
    FONT_TYPOGRAPHY(15, "Font"),
    CALL_ASSISTANT(16, "Call Assistant")
}

enum class SettingsSearchAction {
    OPEN_DESTINATION,
    OPEN_MODELS,
    OPEN_CONNECTIONS,
    EDIT_TABS,
    SCREENSHOT_PROMPTS,
    OPEN_CUSTOMIZE_HUB,
    OPEN_APPEARANCE_POPOVER,
    OPEN_ACCENT_POPOVER,
    OPEN_EMAIL_SHEET,
    OPEN_AGE_SHEET,
    OPEN_FEEDBACK_SHEET,
    SCROLL_TO_DEVELOPER
}

/**
 * Search index entry used by the floating "Search settings" pill.
 * Tapping a search result opens [destination] (or executes [action]) and highlights [rowKey].
 */
data class SettingsSearchEntry(
    val id: String,
    val title: String,
    val sectionLabel: String,
    val keywords: List<String>,
    val destination: SettingsDestination,
    val rowKey: String,
    val action: SettingsSearchAction = SettingsSearchAction.OPEN_DESTINATION,
    val subtitle: String? = null
)

object SettingsSearchRegistry {
    val entries: List<SettingsSearchEntry> = listOf(
        SettingsSearchEntry("models", "Chat models", "Chat and tools",
            listOf("model", "gemini", "pro", "core", "reasoning", "length", "मॉडल"),
            SettingsDestination.HOME, "models", SettingsSearchAction.OPEN_MODELS),
        SettingsSearchEntry("connections", "Connected tools", "Chat and tools",
            listOf("plugins", "connected", "apps", "integrations", "tools", "कनेक्शन"),
            SettingsDestination.HOME, "connections", SettingsSearchAction.OPEN_CONNECTIONS),
        SettingsSearchEntry("tabs", "Tab bar", "Appearance",
            listOf("pin", "unpin", "order", "tabs", "navigation", "shortcuts", "टैब"),
            SettingsDestination.HOME, "tabs", SettingsSearchAction.EDIT_TABS),
        SettingsSearchEntry("capture", "Screenshot reminders", "Privacy",
            listOf("screenshot", "capture", "card", "share", "photo", "स्क्रीनशॉट"),
            SettingsDestination.HOME, "capture", SettingsSearchAction.SCREENSHOT_PROMPTS),
        // Account card
        SettingsSearchEntry(
            id = "usage_limits",
            title = "Usage and limits",
            sectionLabel = "Account",
            keywords = listOf("usage", "limits", "plan", "quota", "chats", "tier", "pro", "core"),
            destination = SettingsDestination.ACCOUNT_USAGE,
            rowKey = "usage_plan"
        ),
        SettingsSearchEntry(
            id = "parental_controls",
            title = "Parental controls",
            sectionLabel = "Account",
            keywords = listOf("parental", "family", "kids", "teen", "safe", "filter", "controls"),
            destination = SettingsDestination.ACCOUNT_PARENTAL,
            rowKey = "parental_master"
        ),
        SettingsSearchEntry(
            id = "account_email",
            title = "Email",
            sectionLabel = "Account",
            keywords = listOf("email", "google", "account", "address"),
            destination = SettingsDestination.HOME,
            rowKey = "account_email",
            action = SettingsSearchAction.OPEN_EMAIL_SHEET
        ),
        SettingsSearchEntry(
            id = "account_age",
            title = "Age",
            sectionLabel = "Account",
            keywords = listOf("age", "birthday", "birthdate", "years", "verify"),
            destination = SettingsDestination.ACCOUNT_AGE,
            rowKey = "account_age",
            action = SettingsSearchAction.OPEN_DESTINATION
        ),

        // Appearance & Accent
        SettingsSearchEntry(
            id = "appearance",
            title = "Appearance",
            sectionLabel = "Theme & Accent",
            keywords = listOf("appearance", "theme", "light", "dark", "system", "mode"),
            destination = SettingsDestination.HOME,
            rowKey = "appearance",
            action = SettingsSearchAction.OPEN_APPEARANCE_POPOVER
        ),
        SettingsSearchEntry(
            id = "accent_colour",
            title = "Accent colour",
            sectionLabel = "Theme & Accent",
            keywords = listOf(
                "accent", "colour", "color", "blue", "cyan", "green", "lime",
                "yellow", "orange", "pink", "magenta", "purple", "black"
            ),
            destination = SettingsDestination.HOME,
            rowKey = "accent_colour",
            action = SettingsSearchAction.OPEN_ACCENT_POPOVER
        ),
        SettingsSearchEntry(
            id = "font_typography",
            title = "Font & Typography",
            sectionLabel = "Theme & Accent",
            keywords = listOf(
                "font", "spark sans", "typography", "text size", "chat size",
                "code font", "hindi", "devanagari", "weight", "inter", "jetbrains"
            ),
            destination = SettingsDestination.FONT_TYPOGRAPHY,
            rowKey = "font_typography",
            subtitle = "Spark Sans, chat output size, headings and code"
        ),

        // Customize Spark
        SettingsSearchEntry(
            id = "customize_spark",
            title = "Customize Spark",
            sectionLabel = "Customize",
            keywords = listOf(
                "customize", "personality", "persona", "memory", "vault", "instructions",
                "modes", "plugins", "integrations", "connectors", "calendar", "gmail", "drive"
            ),
            destination = SettingsDestination.HOME,
            rowKey = "customize_spark",
            action = SettingsSearchAction.OPEN_CUSTOMIZE_HUB,
            subtitle = "Personality, memory, plugins and more"
        ),

        // General (Step 12)
        SettingsSearchEntry(
            id = "general_nickname",
            title = "Nickname",
            sectionLabel = "General",
            keywords = listOf("nickname", "name", "call me", "greeting", "owner"),
            destination = SettingsDestination.GENERAL,
            rowKey = "general_nickname"
        ),
        SettingsSearchEntry(
            id = "general_app_language",
            title = "App language",
            sectionLabel = "General",
            keywords = listOf("language", "english", "hindi", "locale", "bhasha", "हिन्दी"),
            destination = SettingsDestination.GENERAL,
            rowKey = "general_app_language"
        ),
        SettingsSearchEntry(
            id = "general_what_spark_knows",
            title = "What Spark knows about you",
            sectionLabel = "General",
            keywords = listOf("owner", "context", "knows", "profile", "country", "name", "age"),
            destination = SettingsDestination.GENERAL,
            rowKey = "general_what_spark_knows"
        ),
        SettingsSearchEntry(
            id = "general_share_exact_age",
            title = "Share exact age with Spark",
            sectionLabel = "General",
            keywords = listOf("exact age", "age", "how old", "privacy", "share"),
            destination = SettingsDestination.GENERAL,
            rowKey = "general_share_exact_age"
        ),
        SettingsSearchEntry(
            id = "general_visual_responses",
            title = "Visual answers",
            sectionLabel = "General",
            keywords = listOf("visual", "default", "minimal", "rich", "cards", "diagrams", "tables", "charts"),
            destination = SettingsDestination.GENERAL,
            rowKey = "general_visual_responses"
        ),
        SettingsSearchEntry(
            id = "general_fast_answers",
            title = "Fast answers",
            sectionLabel = "General",
            keywords = listOf("fast", "quick", "speed", "instant", "general knowledge"),
            destination = SettingsDestination.GENERAL,
            rowKey = "general_fast_answers"
        ),
        SettingsSearchEntry(
            id = "general_homepage_suggestions",
            title = "Homepage suggestions",
            sectionLabel = "General",
            keywords = listOf("homepage", "home", "suggestions", "gmail", "calendar", "prompts"),
            destination = SettingsDestination.GENERAL,
            rowKey = "general_homepage_suggestions"
        ),
        SettingsSearchEntry(
            id = "general_web_research",
            title = "Web search",
            sectionLabel = "General",
            keywords = listOf("web", "research", "search", "live", "internet", "google", "general"),
            destination = SettingsDestination.GENERAL,
            rowKey = "general_web_research"
        ),
        SettingsSearchEntry(
            id = "general_deep_research",
            title = "Deep research",
            sectionLabel = "General",
            keywords = listOf("deep research", "multi-step", "citations", "sources", "plan", "web"),
            destination = SettingsDestination.GENERAL,
            rowKey = "general_deep_research"
        ),
        SettingsSearchEntry(
            id = "general_research_activity",
            title = "Research Activity Visibility",
            sectionLabel = "General",
            keywords = listOf("research", "activity", "sources", "progress"),
            destination = SettingsDestination.GENERAL,
            rowKey = "general_research_activity"
        ),
        SettingsSearchEntry(
            id = "general_space_search",
            title = "Space search",
            sectionLabel = "General",
            keywords = listOf("space", "search", "chats", "memories", "files", "images", "schedules", "discuss"),
            destination = SettingsDestination.GENERAL,
            rowKey = "general_space_search"
        ),
        SettingsSearchEntry(
            id = "general_smart_input",
            title = "Smart Input Tools",
            sectionLabel = "General",
            keywords = listOf("smart input", "wand", "link", "document", "voice note", "tools"),
            destination = SettingsDestination.GENERAL,
            rowKey = "general_smart_input"
        ),
        SettingsSearchEntry(
            id = "general_study_tools",
            title = "Study Tools",
            sectionLabel = "General",
            keywords = listOf("study", "flashcards", "quiz", "solver", "exam"),
            destination = SettingsDestination.GENERAL,
            rowKey = "general_study_tools"
        ),
        SettingsSearchEntry(
            id = "general_custom_tools",
            title = "My Tools & Guided Tools",
            sectionLabel = "General",
            keywords = listOf("my tools", "guided tools", "custom tools"),
            destination = SettingsDestination.GENERAL,
            rowKey = "general_custom_tools"
        ),
        SettingsSearchEntry(
            id = "general_response_length",
            title = "Default response length",
            sectionLabel = "General",
            keywords = listOf("response length", "short", "balanced", "detailed", "speed"),
            destination = SettingsDestination.GENERAL,
            rowKey = "general_response_length"
        ),

        // Notifications (Step 11)
        SettingsSearchEntry(
            id = "notifications",
            title = "Notifications & Mute all",
            sectionLabel = "Notifications",
            keywords = listOf("notifications", "alerts", "push", "mute", "mute all", "banners"),
            destination = SettingsDestination.NOTIFICATIONS,
            rowKey = "notif_master"
        ),
        SettingsSearchEntry(
            id = "notifications_quiet_hours",
            title = "Quiet hours",
            sectionLabel = "Notifications",
            keywords = listOf("quiet hours", "bedtime", "sleep", "silence", "do not disturb", "notifications"),
            destination = SettingsDestination.NOTIFICATIONS,
            rowKey = "notif_quiet_hours"
        ),
        SettingsSearchEntry(
            id = "notifications_schedules",
            title = "Schedules notifications",
            sectionLabel = "Notifications",
            keywords = listOf("schedules", "reminders", "scheduled tasks", "notifications"),
            destination = SettingsDestination.NOTIFICATIONS,
            rowKey = "notif_cat_schedules"
        ),
        SettingsSearchEntry(
            id = "notifications_spark_agent",
            title = "Spark Agent notifications",
            sectionLabel = "Notifications",
            keywords = listOf("spark agent", "approval", "task finished", "agent", "notifications"),
            destination = SettingsDestination.NOTIFICATIONS,
            rowKey = "notif_cat_sparkAgent"
        ),
        SettingsSearchEntry(
            id = "notifications_responses",
            title = "Responses notifications",
            sectionLabel = "Notifications",
            keywords = listOf("responses", "long reply", "background", "completed", "notifications"),
            destination = SettingsDestination.NOTIFICATIONS,
            rowKey = "notif_cat_responses"
        ),
        SettingsSearchEntry(
            id = "notifications_tasks",
            title = "Tasks & Modes notifications",
            sectionLabel = "Notifications",
            keywords = listOf("tasks", "timers", "alarms", "modes", "notifications"),
            destination = SettingsDestination.NOTIFICATIONS,
            rowKey = "notif_cat_tasks"
        ),
        SettingsSearchEntry(
            id = "notifications_tips",
            title = "Personalized tips",
            sectionLabel = "Notifications",
            keywords = listOf("personalized tips", "daily tip", "ai tip", "memory", "notifications"),
            destination = SettingsDestination.NOTIFICATIONS,
            rowKey = "notif_cat_personalizedTips"
        ),
        SettingsSearchEntry(
            id = "notifications_usage",
            title = "Usage & break reminders",
            sectionLabel = "Notifications",
            keywords = listOf("usage", "break", "limit", "parental", "time limit", "notifications"),
            destination = SettingsDestination.NOTIFICATIONS,
            rowKey = "notif_cat_usage"
        ),
        SettingsSearchEntry(
            id = "notifications_projects",
            title = "Projects notifications",
            sectionLabel = "Notifications",
            keywords = listOf("projects", "workspace", "file indexing", "notifications"),
            destination = SettingsDestination.NOTIFICATIONS,
            rowKey = "notif_cat_projects"
        ),

        // Voice
        SettingsSearchEntry(
            id = "voice_spark",
            title = "Spark Voice",
            sectionLabel = "Voice",
            keywords = listOf("voice", "aarav", "kavya", "tone", "language", "hinglish", "hindi"),
            destination = SettingsDestination.VOICE,
            rowKey = "voice_spark_voice"
        ),
        SettingsSearchEntry(
            id = "voice_auto_listen",
            title = "Auto-listen on summon",
            sectionLabel = "Voice",
            keywords = listOf("mic", "microphone", "auto listen", "hands-free", "speak answers"),
            destination = SettingsDestination.VOICE,
            rowKey = "voice_start_with_mic"
        ),
        SettingsSearchEntry(
            id = "voice_style",
            title = "System voice",
            sectionLabel = "Voice",
            keywords = listOf("system voice", "tts", "read aloud", "listen"),
            destination = SettingsDestination.VOICE,
            rowKey = "voice_style"
        ),

        // Animations & glass
        SettingsSearchEntry(
            id = "animations_tier",
            title = "Animations & motion tier",
            sectionLabel = "Animations & glass",
            keywords = listOf("animations", "motion", "auto", "off", "lite", "full", "ultra", "effects"),
            destination = SettingsDestination.ANIMATIONS_GLASS,
            rowKey = "anim_tier"
        ),
        SettingsSearchEntry(
            id = "glass_and_blur",
            title = "Glass & blur",
            sectionLabel = "Animations & glass",
            keywords = listOf("glass", "blur", "translucent", "frosted", "rendereffect", "lighting"),
            destination = SettingsDestination.ANIMATIONS_GLASS,
            rowKey = "glass_level"
        ),
        SettingsSearchEntry(
            id = "edge_lighting",
            title = "Edge lighting",
            sectionLabel = "Animations & glass",
            keywords = listOf("edge lighting", "glow", "rim"),
            destination = SettingsDestination.ANIMATIONS_GLASS,
            rowKey = "edge_lighting"
        ),
        SettingsSearchEntry(
            id = "haptics",
            title = "Haptics",
            sectionLabel = "Animations & glass",
            keywords = listOf("haptics", "vibration", "tactile", "feedback"),
            destination = SettingsDestination.ANIMATIONS_GLASS,
            rowKey = "haptics"
        ),

        // Assistant & permissions
        SettingsSearchEntry(
            id = "assistant_activation",
            title = "Spark Assistant activation",
            sectionLabel = "Assistant & permissions",
            keywords = listOf("assistant", "default assistant", "power button", "summon"),
            destination = SettingsDestination.ASSISTANT_PERMISSIONS,
            rowKey = "perm_assistant"
        ),
        SettingsSearchEntry(
            id = "perm_microphone",
            title = "Microphone",
            sectionLabel = "Assistant & permissions",
            keywords = listOf("microphone", "audio", "permission", "record"),
            destination = SettingsDestination.ASSISTANT_PERMISSIONS,
            rowKey = "perm_mic"
        ),
        SettingsSearchEntry(
            id = "perm_screen_context",
            title = "Screen context",
            sectionLabel = "Assistant & permissions",
            keywords = listOf("screen context", "screenshot", "overlay", "permissions"),
            destination = SettingsDestination.ASSISTANT_PERMISSIONS,
            rowKey = "perm_screen_context"
        ),
        SettingsSearchEntry(
            id = "perm_phone_control",
            title = "Phone control & Accessibility",
            sectionLabel = "Assistant & permissions",
            keywords = listOf(
                "phone control", "accessibility", "write settings", "do not disturb",
                "calls", "contacts", "permissions"
            ),
            destination = SettingsDestination.ASSISTANT_PERMISSIONS,
            rowKey = "perm_phone_control"
        ),
        SettingsSearchEntry(
            id = "call_assistant",
            title = "Call Assistant (Optional)",
            sectionLabel = "Assistant & permissions",
            keywords = listOf(
                "call assistant", "call screening", "screen calls", "phone", "caller",
                "answering", "transparent", "unknown callers", "voicemail"
            ),
            destination = SettingsDestination.CALL_ASSISTANT,
            rowKey = "call_assistant_master",
            subtitle = "Transparent AI call screening & rules (off by default)"
        ),

        // Safety & wellbeing (Step 13)
        SettingsSearchEntry(
            id = "safety_teen_safeguards",
            title = "Teen safeguards",
            sectionLabel = "Safety & wellbeing",
            keywords = listOf("teen", "safeguards", "minor", "safety", "filter", "age"),
            destination = SettingsDestination.SAFETY_WELLBEING,
            rowKey = "safety_teen_safeguards"
        ),
        SettingsSearchEntry(
            id = "safety_wellbeing",
            title = "Break reminders",
            sectionLabel = "Safety & wellbeing",
            keywords = listOf("safety", "wellbeing", "break", "reminders", "30", "60", "healthy", "safe mode"),
            destination = SettingsDestination.SAFETY_WELLBEING,
            rowKey = "safety_breaks"
        ),
        SettingsSearchEntry(
            id = "safety_quiet_hours",
            title = "Quiet hours (Safety)",
            sectionLabel = "Safety & wellbeing",
            keywords = listOf("quiet hours", "wellbeing", "bedtime", "sleep"),
            destination = SettingsDestination.SAFETY_WELLBEING,
            rowKey = "safety_quiet_hours"
        ),
        SettingsSearchEntry(
            id = "safety_helpline",
            title = "Need to talk to someone? (Tele-MANAS 14416)",
            sectionLabel = "Safety & wellbeing",
            keywords = listOf("tele-manas", "14416", "helpline", "support", "talk", "mental health", "crisis"),
            destination = SettingsDestination.SAFETY_WELLBEING,
            rowKey = "safety_breaks"
        ),

        // Security and login (Step 13)
        SettingsSearchEntry(
            id = "security_app_lock",
            title = "App lock",
            sectionLabel = "Security and login",
            keywords = listOf("app lock", "biometric", "fingerprint", "face", "unlock", "security"),
            destination = SettingsDestination.SECURITY_LOGIN,
            rowKey = "security_app_lock"
        ),
        SettingsSearchEntry(
            id = "security_lock_timeout",
            title = "Lock timeout",
            sectionLabel = "Security and login",
            keywords = listOf("timeout", "immediately", "1 min", "5 min", "15 min", "lock"),
            destination = SettingsDestination.SECURITY_LOGIN,
            rowKey = "security_lock_timeout"
        ),
        SettingsSearchEntry(
            id = "security_hide_recents",
            title = "Hide previews in recents",
            sectionLabel = "Security and login",
            keywords = listOf("recents", "previews", "screenshots", "flag_secure", "privacy", "switcher"),
            destination = SettingsDestination.SECURITY_LOGIN,
            rowKey = "security_hide_recents"
        ),
        SettingsSearchEntry(
            id = "security_login",
            title = "Spark lock password",
            sectionLabel = "Security and login",
            keywords = listOf("security", "login", "lock", "biometric", "fingerprint", "password", "passcode"),
            destination = SettingsDestination.SECURITY_LOGIN,
            rowKey = "security_lock"
        ),
        SettingsSearchEntry(
            id = "security_delete_account",
            title = "Delete account",
            sectionLabel = "Security and login",
            keywords = listOf("delete account", "remove account", "reauthenticate", "close account"),
            destination = SettingsDestination.SECURITY_LOGIN,
            rowKey = "security_delete_account"
        ),

        // Storage (Step 13)
        SettingsSearchEntry(
            id = "storage_cache",
            title = "Storage & cache",
            sectionLabel = "Storage",
            keywords = listOf("storage", "cache", "space", "clear", "chats", "images", "media", "sync", "inspector"),
            destination = SettingsDestination.STORAGE,
            rowKey = "storage_cache"
        ),

        // Privacy center (Step 13)
        SettingsSearchEntry(
            id = "privacy_center",
            title = "Privacy center",
            sectionLabel = "Privacy center",
            keywords = listOf("privacy", "policy", "terms", "data protection"),
            destination = SettingsDestination.PRIVACY_CENTER,
            rowKey = "privacy_policy"
        ),
        SettingsSearchEntry(
            id = "privacy_activity",
            title = "Activity & privacy",
            sectionLabel = "Privacy center",
            keywords = listOf("activity", "privacy", "telemetry", "logs", "controls"),
            destination = SettingsDestination.PRIVACY_CENTER,
            rowKey = "privacy_activity"
        ),

        // History and data (Step 13)
        SettingsSearchEntry(
            id = "history_export",
            title = "Download my data",
            sectionLabel = "History and data",
            keywords = listOf("history", "data", "export", "download", "backup"),
            destination = SettingsDestination.HISTORY_DATA,
            rowKey = "data_export"
        ),
        SettingsSearchEntry(
            id = "history_clear_chats",
            title = "Clear chat history",
            sectionLabel = "History and data",
            keywords = listOf("clear", "chat history", "conversations", "delete chats", "wipe"),
            destination = SettingsDestination.HISTORY_DATA,
            rowKey = "data_clear_chats"
        ),
        SettingsSearchEntry(
            id = "history_delete",
            title = "Delete account data",
            sectionLabel = "History and data",
            keywords = listOf("delete", "wipe", "erase", "clear", "account data", "history"),
            destination = SettingsDestination.HISTORY_DATA,
            rowKey = "data_delete"
        ),

        // About & Meet developer
        SettingsSearchEntry(
            id = "about_spark",
            title = "About Spark",
            sectionLabel = "About",
            keywords = listOf("about", "spark", "version", "release", com.example.BuildConfig.VERSION_NAME),
            destination = SettingsDestination.ABOUT_SPARK,
            rowKey = "about_version"
        ),
        SettingsSearchEntry(
            id = "send_feedback",
            title = "Send Feedback",
            sectionLabel = "About",
            keywords = listOf("feedback", "bug", "report", "suggestion"),
            destination = SettingsDestination.HOME,
            rowKey = "about_feedback",
            action = SettingsSearchAction.OPEN_FEEDBACK_SHEET
        ),
        SettingsSearchEntry(
            id = "meet_developer",
            title = "Meet the developer",
            sectionLabel = "Developer",
            keywords = listOf("developer", "digvijay", "founder", "creator", "contact", "india"),
            destination = SettingsDestination.HOME,
            rowKey = "meet_developer",
            action = SettingsSearchAction.SCROLL_TO_DEVELOPER
        )
    )

    fun search(query: String): List<SettingsSearchEntry> {
        val trimmed = query.trim().lowercase()
        if (trimmed.isBlank()) return emptyList()
        val tokens = trimmed.split(Regex("\\s+")).filter { it.isNotBlank() }
        return entries.mapNotNull { entry ->
            val titleLower = entry.title.lowercase()
            val sectionLower = entry.sectionLabel.lowercase()
            val haystack = buildString {
                append(titleLower).append(' ')
                append(sectionLower).append(' ')
                append(entry.subtitle.orEmpty().lowercase()).append(' ')
                entry.keywords.forEach { append(it.lowercase()).append(' ') }
            }
            if (tokens.all { haystack.contains(it) }) {
                val score = when {
                    titleLower.startsWith(trimmed) -> 3
                    titleLower.contains(trimmed) -> 2
                    else -> 1
                }
                entry to score
            } else {
                null
            }
        }
            .sortedByDescending { it.second }
            .map { it.first }
    }
}
