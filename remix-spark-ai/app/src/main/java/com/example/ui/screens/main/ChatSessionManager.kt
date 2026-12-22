package com.example.ui.screens.main

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide ChatSession(activeChatId) manager.
 * Coordinates with SavedStateHandle in ChatViewModel and guarantees that
 * cold-start new-chat creation and process-death recovery run at most once per process.
 */
object ChatSessionManager {
    private val _activeChatId = MutableStateFlow<String?>(null)
    val activeChatId: StateFlow<String?> = _activeChatId.asStateFlow()

    @Volatile
    var hasHandledColdStart: Boolean = false

    private val recoveredUids = mutableSetOf<String>()

    fun setActiveChat(chatId: String?) {
        _activeChatId.value = chatId
    }

    @Synchronized
    fun shouldRunProcessDeathRecovery(uid: String): Boolean {
        if (uid.isBlank()) return false
        return recoveredUids.add(uid)
    }

    @Synchronized
    fun resetForTests() {
        _activeChatId.value = null
        hasHandledColdStart = false
        recoveredUids.clear()
    }
}
