package com.example.data.home

import android.content.Context
import com.example.data.plugins.GooglePluginAuthManager
import com.example.data.plugins.GooglePluginConnectionUiStatus
import com.example.data.plugins.GoogleWorkspaceBackendClient
import com.example.data.plugins.PluginRegistry
import com.example.util.SparkAppLanguage
import com.example.util.UiPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class HomepageSuggestionKind {
    GMAIL_UNREAD,
    CALENDAR_TODAY,
    PROMPT_IDEA
}

data class HomepageSuggestionItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val prompt: String,
    val badge: String,
    val kind: HomepageSuggestionKind
)

/**
 * Step 12: Homepage suggestions engine.
 * Combines real connected plugin items (important unread Gmail + today's Google Calendar events)
 * with localized prompt ideas, cached for 30 minutes per user & language.
 * Returns empty when `UiPrefs.homepageSuggestionsEnabled` is OFF.
 */
object HomepageSuggestionsEngine {
    const val CACHE_TTL_MS = 30L * 60L * 1000L

    private data class CacheEntry(
        val cacheKey: String,
        val cachedAtMs: Long,
        val items: List<HomepageSuggestionItem>
    )

    @Volatile
    private var cache: CacheEntry? = null

    private val _suggestions = MutableStateFlow<List<HomepageSuggestionItem>>(emptyList())
    val suggestions: StateFlow<List<HomepageSuggestionItem>> = _suggestions.asStateFlow()

    fun invalidateCache() {
        cache = null
    }

    suspend fun loadSuggestions(
        context: Context,
        uid: String?,
        language: SparkAppLanguage,
        forceRefresh: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): List<HomepageSuggestionItem> = withContext(Dispatchers.IO) {
        if (!UiPrefs.stateFlow.value.homepageSuggestionsEnabled) {
            _suggestions.value = emptyList()
            return@withContext emptyList()
        }

        val appCtx = context.applicationContext ?: context
        val effectiveUid = uid?.takeIf { it.isNotBlank() } ?: "guest"
        val states = GooglePluginAuthManager.uiStates.value
        val gmailConnected = states[PluginRegistry.ID_GMAIL_PLUGIN]?.status == GooglePluginConnectionUiStatus.CONNECTED
        val calendarConnected = states[PluginRegistry.ID_GOOGLE_CALENDAR_PLUGIN]?.status == GooglePluginConnectionUiStatus.CONNECTED
        val cacheKey = "$effectiveUid|${language.tag}|g=$gmailConnected|c=$calendarConnected"

        val existing = cache
        if (!forceRefresh && existing != null && existing.cacheKey == cacheKey && (nowMs - existing.cachedAtMs) < CACHE_TTL_MS) {
            _suggestions.value = existing.items
            return@withContext existing.items
        }

        val items = mutableListOf<HomepageSuggestionItem>()
        val isHindi = language == SparkAppLanguage.HINDI

        // 1. Real connected Gmail: important unread emails (no fake fallback if disconnected/token needs interactive consent)
        if (gmailConnected && !uid.isNullOrBlank()) {
            runCatching {
                val (_, emails) = GoogleWorkspaceBackendClient.searchMessages(
                    context = appCtx,
                    query = "is:unread is:important",
                    maxResults = 2,
                    fromBackground = true
                )
                emails.take(2).forEach { msg ->
                    val subject = msg.subject.trim().ifBlank { if (isHindi) "नया ईमेल" else "Unread email" }
                    val sender = msg.senderName.trim().ifBlank { msg.senderEmail.trim() }
                    items.add(
                        HomepageSuggestionItem(
                            id = "gmail_${msg.messageId}",
                            title = subject,
                            subtitle = if (sender.isNotBlank()) sender else msg.snippet.take(64),
                            prompt = if (isHindi) {
                                "मेरे अनपढ़े महत्वपूर्ण ईमेल \"$subject\" का सारांश दें और उत्तर का ड्राफ्ट तैयार करें।"
                            } else {
                                "Summarize my unread important email \"$subject\" from $sender and draft a concise reply."
                            },
                            badge = "Gmail",
                            kind = HomepageSuggestionKind.GMAIL_UNREAD
                        )
                    )
                }
            }
        }

        // 2. Real connected Google Calendar: today's events
        if (calendarConnected && !uid.isNullOrBlank()) {
            runCatching {
                val (startIso, endIso) = todayIsoBounds(nowMs)
                val (_, events) = GoogleWorkspaceBackendClient.listCalendarEvents(
                    context = appCtx,
                    ownerId = uid,
                    timeMinIso = startIso,
                    timeMaxIso = endIso,
                    maxResults = 2,
                    fromBackground = true
                )
                events.take(2).forEach { ev ->
                    val title = ev.title.trim().ifBlank { if (isHindi) "आज का इवेंट" else "Today's event" }
                    val timeLabel = formatEventTime(ev.startEpochMs)
                    val descSummary = ev.description.trim().lineSequence().firstOrNull().orEmpty().take(48)
                    items.add(
                        HomepageSuggestionItem(
                            id = "cal_${ev.eventId}",
                            title = title,
                            subtitle = if (descSummary.isNotBlank()) "$timeLabel • $descSummary" else timeLabel,
                            prompt = if (isHindi) {
                                "आज के मेरे कैलेंडर इवेंट \"$title\" ($timeLabel) के लिए तैयारी के मुख्य बिंदु बनाएँ।"
                            } else {
                                "Help me prepare a quick agenda and key points for today's event \"$title\" at $timeLabel."
                            },
                            badge = if (isHindi) "कैलेंडर" else "Today",
                            kind = HomepageSuggestionKind.CALENDAR_TODAY
                        )
                    )
                }
            }
        }

        // 3. Curated prompt ideas (localized English / Hindi) to keep the section helpful
        val ideas = defaultPromptIdeas(isHindi)
        val neededIdeas = (4 - items.size).coerceAtLeast(2)
        items.addAll(ideas.take(neededIdeas))

        cache = CacheEntry(cacheKey = cacheKey, cachedAtMs = nowMs, items = items)
        _suggestions.value = items
        items
    }

    private fun defaultPromptIdeas(isHindi: Boolean): List<HomepageSuggestionItem> {
        return if (isHindi) {
            listOf(
                HomepageSuggestionItem(
                    id = "idea_plan_day",
                    title = "आज की योजना बनाएँ",
                    subtitle = "मुख्य कार्यों की प्राथमिकता तय करें",
                    prompt = "आज के मेरे दिन के लिए एक व्यावहारिक और संतुलित समय-सारणी बनाने में मदद करें।",
                    badge = "सुझाव",
                    kind = HomepageSuggestionKind.PROMPT_IDEA
                ),
                HomepageSuggestionItem(
                    id = "idea_explain",
                    title = "किसी विषय को सरल बनाएं",
                    subtitle = "उदाहरणों के साथ स्पष्ट व्याख्या",
                    prompt = "मुझे क्वांटम कंप्यूटिंग सरल हिंदी में रोज़मर्रा के उदाहरणों के साथ समझाएँ।",
                    badge = "सीखें",
                    kind = HomepageSuggestionKind.PROMPT_IDEA
                ),
                HomepageSuggestionItem(
                    id = "idea_space",
                    title = "मेरे Spark स्पेस में खोजें",
                    subtitle = "पिछली चैट, मेमोरी और फ़ाइलें",
                    prompt = "हमने पिछली बातचीत में किन मुख्य विषयों पर चर्चा की थी?",
                    badge = "स्पेस",
                    kind = HomepageSuggestionKind.PROMPT_IDEA
                ),
                HomepageSuggestionItem(
                    id = "idea_write",
                    title = "पेशेवर संदेश लिखें",
                    subtitle = "स्पष्ट और संक्षिप्त ड्राफ्ट",
                    prompt = "एक विनम्र और संक्षिप्त फ़ॉलो-अप ईमेल लिखने में मेरी मदद करें।",
                    badge = "लेखन",
                    kind = HomepageSuggestionKind.PROMPT_IDEA
                )
            )
        } else {
            listOf(
                HomepageSuggestionItem(
                    id = "idea_plan_day",
                    title = "Plan my day",
                    subtitle = "Prioritize focus blocks & breaks",
                    prompt = "Help me build a focused, realistic plan for today with clear priorities.",
                    badge = "Idea",
                    kind = HomepageSuggestionKind.PROMPT_IDEA
                ),
                HomepageSuggestionItem(
                    id = "idea_explain",
                    title = "Explain something clearly",
                    subtitle = "Visual breakdown with examples",
                    prompt = "Explain how transformers in modern AI work using a clear, everyday analogy.",
                    badge = "Learn",
                    kind = HomepageSuggestionKind.PROMPT_IDEA
                ),
                HomepageSuggestionItem(
                    id = "idea_space",
                    title = "Recall from my Space",
                    subtitle = "Search chats, memories & saved files",
                    prompt = "What did we discuss most recently across my chats and saved memories?",
                    badge = "Space",
                    kind = HomepageSuggestionKind.PROMPT_IDEA
                ),
                HomepageSuggestionItem(
                    id = "idea_write",
                    title = "Draft a crisp message",
                    subtitle = "Clear, warm & concise tone",
                    prompt = "Help me write a concise, polite follow-up message I can send today.",
                    badge = "Write",
                    kind = HomepageSuggestionKind.PROMPT_IDEA
                )
            )
        }
    }

    private fun todayIsoBounds(nowMs: Long): Pair<String, String> {
        val calStart = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val calEnd = Calendar.getInstance().apply {
            timeInMillis = calStart.timeInMillis
            add(Calendar.DAY_OF_YEAR, 1)
        }
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(Date(calStart.timeInMillis)) to fmt.format(Date(calEnd.timeInMillis))
    }

    private fun formatEventTime(millis: Long): String {
        if (millis <= 0L) return "Today"
        return SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(millis))
    }
}
