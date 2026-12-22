package com.example.data.context

import android.content.Context
import android.content.SharedPreferences
import com.example.data.gemini.ReasoningIntensity
import com.example.data.gemini.SparkAiModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Persistence mode for Part 9 (Think Harder).
 */
enum class ThinkHarderPersistenceMode(
    val storageKey: String,
    val label: String,
    val description: String
) {
    PERSISTENT(
        storageKey = "persistent",
        label = "Stay enabled",
        description = "Applies automatically to all future messages and survives app restarts until you turn it off."
    ),
    ONE_MESSAGE_ONLY(
        storageKey = "one_message_only",
        label = "Next message only",
        description = "Applies deeper reasoning to your next message, then returns to standard reasoning automatically."
    ),
    TASK_SCOPED(
        storageKey = "task_scoped",
        label = "This task only",
        description = "Applies deeper reasoning to the current outgoing task and its follow-up steps without leaking to new chats."
    );

    companion object {
        fun fromKey(key: String?): ThinkHarderPersistenceMode =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: PERSISTENT
    }
}

data class ThinkHarderState(
    val enabled: Boolean = false,
    val persistenceMode: ThinkHarderPersistenceMode = ThinkHarderPersistenceMode.PERSISTENT,
    val hasAcknowledgedCostDisclosure: Boolean = false,
    val activeTaskConversationId: String? = null
) {
    /**
     * Resolves the effective [ReasoningIntensity] honoring actual model capability
     * and task scoping (never leaks TASK_SCOPED into an unrelated new chat).
     */
    fun resolveEffectiveIntensity(
        baseIntensity: ReasoningIntensity,
        model: SparkAiModel,
        conversationId: String? = null
    ): ReasoningIntensity {
        if (!isEffectiveForConversation(conversationId)) return baseIntensity
        if (!model.supportsReasoningControl) return baseIntensity
        return ReasoningIntensity.HIGH
    }

    fun isEffectiveForConversation(conversationId: String?): Boolean {
        if (!enabled) return false
        if (persistenceMode == ThinkHarderPersistenceMode.TASK_SCOPED) {
            val bound = activeTaskConversationId
            if (bound != null && conversationId != null && bound != conversationId) {
                return false
            }
        }
        return true
    }

    fun isActuallySupportedBy(model: SparkAiModel): Boolean = model.supportsReasoningControl

    val composerChipLabel: String
        get() = when {
            !enabled -> "Think Harder"
            persistenceMode == ThinkHarderPersistenceMode.ONE_MESSAGE_ONLY -> "Think Harder · 1 msg"
            persistenceMode == ThinkHarderPersistenceMode.TASK_SCOPED -> "Think Harder · Task"
            else -> "Think Harder"
        }
}

/**
 * Persistent store for Spark AI's Think Harder deeper reasoning mode (Part 9 + Phase 2).
 */
object SparkThinkHarderStore {
    private const val PREFS_NAME = "spark_think_harder_v1"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_PERSISTENCE_MODE = "persistence_mode"
    private const val KEY_ACK_COST = "ack_cost_disclosure"

    const val COST_AND_USAGE_DISCLOSURE: String =
        "Think Harder uses higher provider reasoning token budgets (up to 8,192 reasoning tokens on supported Spark models). " +
            "Responses may take slightly longer and count more heavily toward daily usage limits. " +
            "Spark will present clear conclusions, key assumptions, and concise rationale without exposing raw hidden model scratchpads."

    @Volatile
    private var initialized = false

    private val _state = MutableStateFlow(ThinkHarderState())
    val state: StateFlow<ThinkHarderState> = _state.asStateFlow()

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            _state.value = readFromPrefs(prefs(context))
            initialized = true
        }
    }

    fun reloadFromStorage(context: Context) {
        synchronized(this) {
            _state.value = readFromPrefs(prefs(context))
            initialized = true
        }
    }

    private fun readFromPrefs(p: SharedPreferences): ThinkHarderState {
        val mode = ThinkHarderPersistenceMode.fromKey(p.getString(KEY_PERSISTENCE_MODE, ThinkHarderPersistenceMode.PERSISTENT.storageKey))
        val savedEnabled = p.getBoolean(KEY_ENABLED, false)
        // One-message-only and task-scoped never silently persist across a cold restart
        val effectiveEnabled = if (mode == ThinkHarderPersistenceMode.PERSISTENT) savedEnabled else false
        return ThinkHarderState(
            enabled = effectiveEnabled,
            persistenceMode = mode,
            hasAcknowledgedCostDisclosure = p.getBoolean(KEY_ACK_COST, false),
            activeTaskConversationId = null
        )
    }

    private fun persist(context: Context, next: ThinkHarderState) {
        _state.value = next
        initialized = true
        val persistEnabled = next.enabled && next.persistenceMode == ThinkHarderPersistenceMode.PERSISTENT
        val modeToStore = if (next.persistenceMode == ThinkHarderPersistenceMode.TASK_SCOPED) {
            ThinkHarderPersistenceMode.ONE_MESSAGE_ONLY.storageKey
        } else {
            next.persistenceMode.storageKey
        }
        prefs(context).edit()
            .putBoolean(KEY_ENABLED, persistEnabled)
            .putString(KEY_PERSISTENCE_MODE, modeToStore)
            .putBoolean(KEY_ACK_COST, next.hasAcknowledgedCostDisclosure)
            .apply()
    }

    fun enable(
        context: Context,
        mode: ThinkHarderPersistenceMode = _state.value.persistenceMode,
        acknowledgeCost: Boolean = true,
        conversationId: String? = null
    ) {
        init(context)
        persist(
            context,
            _state.value.copy(
                enabled = true,
                persistenceMode = mode,
                hasAcknowledgedCostDisclosure = _state.value.hasAcknowledgedCostDisclosure || acknowledgeCost,
                activeTaskConversationId = if (mode == ThinkHarderPersistenceMode.TASK_SCOPED) conversationId else null
            )
        )
    }

    /**
     * Enables one-time / task-scoped Think Harder from the Home composer `+` menu.
     * Applies to the outgoing task & its follow-up steps in [conversationId], and
     * automatically clears on unrelated new chats.
     */
    fun enableForCurrentTask(
        context: Context,
        conversationId: String? = null
    ) {
        enable(
            context = context,
            mode = ThinkHarderPersistenceMode.TASK_SCOPED,
            acknowledgeCost = true,
            conversationId = conversationId
        )
    }

    fun bindTaskConversationIfUnset(conversationId: String) {
        val current = _state.value
        if (current.enabled &&
            current.persistenceMode == ThinkHarderPersistenceMode.TASK_SCOPED &&
            current.activeTaskConversationId.isNullOrBlank()
        ) {
            _state.value = current.copy(activeTaskConversationId = conversationId)
        }
    }

    fun clearTaskScopedOnNewChat(context: Context, newConversationId: String? = null) {
        init(context)
        val current = _state.value
        if (current.enabled && current.persistenceMode == ThinkHarderPersistenceMode.TASK_SCOPED) {
            if (newConversationId == null || current.activeTaskConversationId != newConversationId) {
                persist(context, current.copy(enabled = false, activeTaskConversationId = null))
            }
        }
    }

    fun disable(context: Context) {
        init(context)
        persist(context, _state.value.copy(enabled = false, activeTaskConversationId = null))
    }

    fun setPersistenceMode(context: Context, mode: ThinkHarderPersistenceMode) {
        init(context)
        persist(
            context,
            _state.value.copy(
                persistenceMode = mode,
                activeTaskConversationId = if (mode == ThinkHarderPersistenceMode.TASK_SCOPED) _state.value.activeTaskConversationId else null
            )
        )
    }

    /**
     * Call after sending a prompt.
     * - ONE_MESSAGE_ONLY: turns off immediately after that single prompt.
     * - TASK_SCOPED: binds to [conversationId] (for internal follow-ups) and clears after the task finishes or on new chat.
     * - PERSISTENT: retains active across messages.
     */
    fun consumeAfterMessageSent(context: Context, conversationId: String? = null) {
        init(context)
        val current = _state.value
        if (!current.enabled) return
        when (current.persistenceMode) {
            ThinkHarderPersistenceMode.ONE_MESSAGE_ONLY -> {
                persist(context, current.copy(enabled = false, activeTaskConversationId = null))
            }
            ThinkHarderPersistenceMode.TASK_SCOPED -> {
                if (!conversationId.isNullOrBlank() && current.activeTaskConversationId.isNullOrBlank()) {
                    _state.value = current.copy(activeTaskConversationId = conversationId)
                }
            }
            ThinkHarderPersistenceMode.PERSISTENT -> Unit
        }
    }

    fun finishTaskScopedAfterCompletion(context: Context, conversationId: String? = null) {
        init(context)
        val current = _state.value
        if (current.enabled && current.persistenceMode == ThinkHarderPersistenceMode.TASK_SCOPED) {
            if (conversationId == null || current.activeTaskConversationId == null || current.activeTaskConversationId == conversationId) {
                persist(context, current.copy(enabled = false, activeTaskConversationId = null))
            }
        }
    }

    fun resetInMemoryForTest() {
        synchronized(this) {
            initialized = false
            _state.value = ThinkHarderState()
        }
    }

    fun clearAllForTest(context: Context) {
        synchronized(this) {
            initialized = false
            prefs(context).edit().clear().commit()
            _state.value = ThinkHarderState()
        }
    }
}
