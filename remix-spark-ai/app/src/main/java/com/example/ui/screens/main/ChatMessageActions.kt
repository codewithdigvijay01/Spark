package com.example.ui.screens.main

import android.content.Context
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.outlined.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import com.example.data.gemini.ResolvedInlineAttachment
import com.example.data.memory.SparkMemoryEngine
import com.example.data.study.StudyToolsEngine
import com.example.ui.components.MemoryUsedDetailSheet
import com.example.ui.components.SparkPersonaSheet
import com.example.ui.theme.LocalSparkTokens
import com.example.util.SparkHaptics
import com.example.util.UiPrefs
import kotlinx.coroutines.launch

@Stable
internal class ChatMessageDialogState {
    var dislikeModalTargetMessage by mutableStateOf<ChatMessage?>(null)
    var exportDialogTargetMessage by mutableStateOf<ChatMessage?>(null)
    var showExportDialogForWholeChat by mutableStateOf(false)
    var showMissingVoiceDataDialog by mutableStateOf(false)
    var previewLinkedMessage by mutableStateOf<ChatMessage?>(null)
    var fullScreenPreviewAttachment by mutableStateOf<ResolvedInlineAttachment?>(null)
    var longPressMenuTargetMessage by mutableStateOf<ChatMessage?>(null)
    var showPersonaSheet by mutableStateOf(false)
    var memoryUsedSheetIds by mutableStateOf<List<String>?>(null)
}

@Composable
internal fun ChatMessageDialogState.MessageDialogs(
    chatViewModel: ChatViewModel,
    scroll: ChatScrollState,
    tools: ChatToolState,
    onEditMessage: (ChatMessage) -> Unit,
    showMissingData: Boolean,
    isBookToolActive: Boolean,
    activePersonaId: String
) {
    val context = LocalContext.current
    val tokens = LocalSparkTokens.current
    val coroutineScope = rememberCoroutineScope()
    val currentSessionTitle by chatViewModel.currentSessionTitle.collectAsState()
    val currentSessionId by chatViewModel.currentSessionId.collectAsState()
    val uiPrefs by UiPrefs.stateFlow.collectAsState()
    val triggerMakeFlashcards: (String, String) -> Unit = { sourceText, titleHint ->
        if (sourceText.isNotBlank()) {
            chatViewModel.showStatusMessage("Generating 10 flashcards...")
            coroutineScope.launch {
                val deck = StudyToolsEngine.generateFlashcardDeck(
                    context = context,
                    sourceText = sourceText,
                    titleHint = titleHint.ifBlank { currentSessionTitle.ifBlank { "Study Deck" } }
                )
                tools.activeFlashcardDeck = deck
                chatViewModel.showStatusMessage("Flashcard deck ready (${deck.flashcards.size} cards)")
            }
        }
    }

    val triggerMakeQuiz: (String, String) -> Unit = { sourceText, titleHint ->
        if (sourceText.isNotBlank()) {
            chatViewModel.showStatusMessage("Generating 10-question quiz...")
            coroutineScope.launch {
                val deck = StudyToolsEngine.generateQuizDeck(
                    context = context,
                    sourceText = sourceText,
                    titleHint = titleHint.ifBlank { currentSessionTitle.ifBlank { "Quiz" } }
                )
                tools.activeQuizDeck = deck
                chatViewModel.showStatusMessage("Quiz ready (${deck.quizQuestions.size} questions)")
            }
        }
    }

    val triggerMakeStudyNotes: (String, String) -> Unit = { sourceText, titleHint ->
        if (sourceText.isNotBlank()) {
            chatViewModel.showStatusMessage("Creating structured study notes...")
            coroutineScope.launch {
                val note = StudyToolsEngine.generateStructuredStudyNote(
                    context = context,
                    sourceText = sourceText,
                    titleHint = titleHint.ifBlank { currentSessionTitle.ifBlank { "Study Notes" } },
                    subject = "General",
                    sourceChatId = currentSessionId
                )
                StudyToolsEngine.saveStudyNote(context, note)
                tools.activeStudyNote = note
                chatViewModel.showStatusMessage("Saved to Study Notes")
            }
        }
    }

    // Spark Persona Picker & Custom Persona Sheet
    if (showPersonaSheet) {
        SparkPersonaSheet(
            selectedPersonaId = activePersonaId,
            isDefaultSelectorMode = false,
            isDark = tokens.isDark,
            onSelectPersona = { chosenId ->
                chatViewModel.selectPersonaForCurrentChat(chosenId, context)
                val chosenName = SparkMemoryEngine.resolvePersona(chosenId).name
                chatViewModel.showStatusMessage("Persona: $chosenName")
            },
            onDismiss = { showPersonaSheet = false }
        )
    }

    // Memory Used Detail Sheet (lists items used and lets user remove them)
    memoryUsedSheetIds?.let { usedIds ->
        MemoryUsedDetailSheet(
            usedMemoryIds = usedIds,
            isDark = tokens.isDark,
            onRemoveMemory = { memoryId ->
                SparkHaptics.warning(context)
                chatViewModel.removeUsedMemory(memoryId, context)
                chatViewModel.showStatusMessage("Removed from memory")
            },
            onDismiss = { memoryUsedSheetIds = null }
        )
    }

    // Dislike Feedback Modal
    dislikeModalTargetMessage?.let { msg ->
        DislikeFeedbackDialog(
            tokens = tokens,
            onDismiss = { dislikeModalTargetMessage = null },
            onSubmit = { reason ->
                chatViewModel.rateMessage(msg.id, "down", reason, context)
                dislikeModalTargetMessage = null
                chatViewModel.showStatusMessage("Feedback submitted")
            }
        )
    }

    // Export Choice Dialog
    if (exportDialogTargetMessage != null || showExportDialogForWholeChat) {
        ExportChoiceDialog(
            targetMessage = exportDialogTargetMessage,
            isBookMode = isBookToolActive,
            onDismiss = {
                exportDialogTargetMessage = null
                showExportDialogForWholeChat = false
            },
            onExport = { isSingleAnswer, isPdf ->
                val target = exportDialogTargetMessage
                exportDialogTargetMessage = null
                showExportDialogForWholeChat = false
                chatViewModel.exportContent(
                    context = context,
                    singleMessage = if (isSingleAnswer) target else null,
                    isPdf = isPdf
                )
            },
            onExportAsBook = if (isBookToolActive) {
                {
                    exportDialogTargetMessage = null
                    showExportDialogForWholeChat = false
                    chatViewModel.exportBook(context)
                }
            } else {
                null
            }
        )
    }

    // Missing Voice Data Dialog
    if (showMissingVoiceDataDialog || showMissingData) {
        MissingVoiceDataDialog(
            context = context,
            onDismiss = {
                showMissingVoiceDataDialog = false
                chatViewModel.dismissTtsMissingDialog()
            }
        )
    }

    // Linked Message Preview Sheet
    previewLinkedMessage?.let { linkedMsg ->
        LinkedMessagePreviewDialog(
            tokens = tokens,
            linkedMessage = linkedMsg,
            onDismiss = { previewLinkedMessage = null },
            onOpenOriginalChat = {
                val targetChatId = linkedMsg.linkedChatId
                val targetMsgId = linkedMsg.linkedMessageId
                previewLinkedMessage = null
                if (!targetChatId.isNullOrBlank()) {
                    chatViewModel.selectSession(targetChatId, context)
                    if (!targetMsgId.isNullOrBlank()) {
                        chatViewModel.setHighlightedMessage(targetMsgId)
                    }
                }
            }
        )
    }

    // Fullscreen Image Attachment Viewer
    fullScreenPreviewAttachment?.let { inlineAtt ->
        FullscreenAttachmentLightbox(
            attachment = inlineAtt,
            onDismiss = { fullScreenPreviewAttachment = null }
        )
    }

    // Long-Press Message Context Sheet
    longPressMenuTargetMessage?.let { targetMsg ->
        MessageLongPressContextMenu(
            tokens = tokens,
            message = targetMsg,
            onDismiss = { longPressMenuTargetMessage = null },
            onCopy = {
                longPressMenuTargetMessage = null
                copyToClipboard(context, targetMsg.text)
                chatViewModel.showStatusMessage("Copied to clipboard")
            },
            onSelectText = {
                longPressMenuTargetMessage = null
                chatViewModel.showStatusMessage("Tap and hold directly on the text to select words")
            },
            onSpeak = {
                longPressMenuTargetMessage = null
                chatViewModel.speakMessage(context, targetMsg.id, targetMsg.text)
            },
            onShare = {
                longPressMenuTargetMessage = null
                shareText(context, targetMsg.text)
            },
            onExport = {
                longPressMenuTargetMessage = null
                exportDialogTargetMessage = targetMsg
            },
            onContinueInNewChat = {
                longPressMenuTargetMessage = null
                chatViewModel.continueInNewChat(targetMsg, context)
            },
            onRegenerate = {
                longPressMenuTargetMessage = null
                scroll.autoScrollLocked = true
                val lastAiId = chatViewModel.messages.value.lastOrNull { !it.isUser }?.id
                if (lastAiId != null) {
                    chatViewModel.regenerateMessage(lastAiId, context)
                }
            },
            onEdit = {
                longPressMenuTargetMessage = null
                onEditMessage(targetMsg)
            },
            studyToolsEnabled = uiPrefs.studyToolsEnabled,
            onMakeFlashcards = {
                longPressMenuTargetMessage = null
                triggerMakeFlashcards(targetMsg.text, currentSessionTitle)
            },
            onMakeQuiz = {
                longPressMenuTargetMessage = null
                triggerMakeQuiz(targetMsg.text, currentSessionTitle)
            },
            onMakeStudyNotes = {
                longPressMenuTargetMessage = null
                triggerMakeStudyNotes(targetMsg.text, currentSessionTitle)
            }
        )
    }

}
