package com.example.data.privacy

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SparkPrivateMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val isStreaming: Boolean = false,
    val errorText: String? = null,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class SparkPrivateSessionState(
    val isActive: Boolean = false,
    val sessionId: String? = null,
    val messages: List<SparkPrivateMessage> = emptyList(),
    val isGenerating: Boolean = false,
    val keystoreBacked: Boolean = false,
    val encryptedScratchExists: Boolean = false,
    val showExitConfirmation: Boolean = false,
    val lastWipedAtMs: Long? = null
)

/**
 * Ephemeral, stateless Private Session (Incognito Chat) controller.
 *
 * Isolation & zero-persistence contract:
 * - Zero Room database writes or reads
 * - Zero Firestore / cloud history writes or reads
 * - Zero SparkMemoryEngine / Persona / Custom-Instructions injection
 * - Zero Web Search tool attachment
 * - Zero prompt/response logging or crash-report retention
 * - Conversation lives strictly in volatile RAM and is erased immediately when closed
 *   (optional Keystore-backed AES-256-GCM ephemeral snapshot only when requested for crash protection,
 *   and always zeroed/deleted on exit & next launch via [sweepOrphanedPrivateArtifacts]).
 */
object SparkPrivateSessionManager {

    private const val ANDROID_KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS_PREFIX = "spark_private_ephemeral_"
    private const val SCRATCH_DIR_NAME = "spark_private_ephemeral"
    private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_IV_LENGTH_BYTES = 12
    private const val GCM_TAG_LENGTH_BITS = 128

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(SparkPrivateSessionState())
    val state: StateFlow<SparkPrivateSessionState> = _state.asStateFlow()

    @Volatile
    private var activeStreamJob: Job? = null

    @Volatile
    private var activeKeyAlias: String? = null

    @Volatile
    private var activeJvmFallbackKey: SecretKey? = null

    @Volatile
    private var activeScratchFile: File? = null

    @Volatile
    private var sessionUseEncryptedSnapshot: Boolean = false

    fun startSession(
        context: Context,
        useEncryptedSnapshot: Boolean = false
    ): SparkPrivateSessionState {
        cancelActiveStreamOnly()
        wipeAllEphemeralArtifacts(context)

        val newSessionId = UUID.randomUUID().toString().replace("-", "").take(16)
        sessionUseEncryptedSnapshot = useEncryptedSnapshot

        var keystoreReady = false
        if (useEncryptedSnapshot) {
            val alias = "$KEY_ALIAS_PREFIX$newSessionId"
            keystoreReady = createEphemeralKey(alias)
            activeKeyAlias = alias
            val scratchDir = File(context.applicationContext.noBackupFilesDir, SCRATCH_DIR_NAME).apply {
                mkdirs()
            }
            activeScratchFile = File(scratchDir, "$newSessionId.enc")
        }

        val next = SparkPrivateSessionState(
            isActive = true,
            sessionId = newSessionId,
            messages = emptyList(),
            isGenerating = false,
            keystoreBacked = keystoreReady,
            encryptedScratchExists = false,
            showExitConfirmation = false,
            lastWipedAtMs = _state.value.lastWipedAtMs
        )
        _state.value = next
        return next
    }

    fun sendMessage(
        context: Context,
        rawText: String,
        useEncryptedSnapshot: Boolean = sessionUseEncryptedSnapshot
    ): SparkPrivateSessionState {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return _state.value
        val current = if (_state.value.isActive) {
            _state.value
        } else {
            startSession(context, useEncryptedSnapshot)
        }
        val activeSessionId = current.sessionId ?: return current

        cancelActiveStreamOnly()

        val userMsg = SparkPrivateMessage(isUser = true, text = trimmed)
        val assistantId = UUID.randomUUID().toString()
        val assistantPlaceholder = SparkPrivateMessage(
            id = assistantId,
            isUser = false,
            text = "",
            isStreaming = true,
            errorText = null
        )

        val historyBeforeAssistant = current.messages
            .map { if (it.isStreaming) it.copy(isStreaming = false) else it } + userMsg
        val updatedMessages = historyBeforeAssistant + assistantPlaceholder
        val scratchWritten = if (sessionUseEncryptedSnapshot) {
            writeEncryptedScratch(updatedMessages.joinToString("\n") { it.text })
        } else {
            false
        }

        val next = current.copy(
            messages = updatedMessages,
            isGenerating = true,
            encryptedScratchExists = scratchWritten,
            showExitConfirmation = false
        )
        _state.value = next

        launchStatelessStream(
            context = context,
            expectedSessionId = activeSessionId,
            assistantMessageId = assistantId,
            historySnapshot = historyBeforeAssistant
        )
        return _state.value
    }

    fun stopGeneration(): SparkPrivateSessionState {
        cancelActiveStreamOnly()
        val current = _state.value
        if (!current.isActive) return current
        val updated = current.messages.map { msg ->
            if (msg.isStreaming) msg.copy(isStreaming = false) else msg
        }
        val next = current.copy(
            messages = updated,
            isGenerating = false
        )
        _state.value = next
        return next
    }

    fun retryLastMessage(context: Context): SparkPrivateSessionState {
        val current = _state.value
        if (!current.isActive) return current
        val activeSessionId = current.sessionId ?: return current

        cancelActiveStreamOnly()

        val lastUserIdx = current.messages.indexOfLast { it.isUser }
        if (lastUserIdx < 0) return current

        val historyThroughLastUser = current.messages.take(lastUserIdx + 1)
            .map { if (it.isStreaming) it.copy(isStreaming = false) else it }

        val existingAiAfter = current.messages.drop(lastUserIdx + 1).lastOrNull { !it.isUser }
        val assistantId = existingAiAfter?.id ?: UUID.randomUUID().toString()
        val resetAiMsg = SparkPrivateMessage(
            id = assistantId,
            isUser = false,
            text = "",
            isStreaming = true,
            errorText = null
        )
        val updatedMessages = historyThroughLastUser + resetAiMsg
        _state.value = current.copy(
            messages = updatedMessages,
            isGenerating = true,
            showExitConfirmation = false
        )

        launchStatelessStream(
            context = context,
            expectedSessionId = activeSessionId,
            assistantMessageId = assistantId,
            historySnapshot = historyThroughLastUser
        )
        return _state.value
    }

    fun requestExit(context: Context): SparkPrivateSessionState {
        val current = _state.value
        if (!current.isActive) return current
        return if (current.messages.isEmpty()) {
            endSession(context)
        } else {
            val next = current.copy(showExitConfirmation = true)
            _state.value = next
            next
        }
    }

    fun dismissExitConfirmation(): SparkPrivateSessionState {
        val current = _state.value
        if (!current.showExitConfirmation) return current
        val next = current.copy(showExitConfirmation = false)
        _state.value = next
        return next
    }

    fun confirmExit(context: Context): SparkPrivateSessionState = endSession(context)

    fun endSession(context: Context): SparkPrivateSessionState {
        cancelActiveStreamOnly()
        wipeAllEphemeralArtifacts(context)
        sessionUseEncryptedSnapshot = false
        val wipedAt = System.currentTimeMillis()
        val next = SparkPrivateSessionState(
            isActive = false,
            sessionId = null,
            messages = emptyList(),
            isGenerating = false,
            keystoreBacked = false,
            encryptedScratchExists = false,
            showExitConfirmation = false,
            lastWipedAtMs = wipedAt
        )
        _state.value = next
        return next
    }

    /**
     * Startup safeguard: deletes any leftover Private Session scratch files or ephemeral Keystore
     * aliases that could remain if the OS terminated the process mid-session.
     */
    fun sweepOrphanedPrivateArtifacts(context: Context) {
        val appCtx = context.applicationContext ?: context
        runCatching {
            val scratchDir = File(appCtx.noBackupFilesDir, SCRATCH_DIR_NAME)
            if (scratchDir.exists()) {
                scratchDir.listFiles()?.forEach { secureDeleteFile(it) }
                scratchDir.delete()
            }
        }
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER).apply { load(null) }
            val aliases = ks.aliases().toList()
            aliases.forEach { alias ->
                if (alias.startsWith(KEY_ALIAS_PREFIX)) {
                    runCatching { ks.deleteEntry(alias) }
                }
            }
        }
    }

    fun activeSensitiveStringsSnapshot(): List<String> {
        val current = _state.value
        if (!current.isActive || current.messages.isEmpty()) return emptyList()
        return current.messages.asSequence()
            .map { it.text.trim() }
            .filter { it.length >= 4 }
            .toList()
    }

    private fun launchStatelessStream(
        context: Context,
        expectedSessionId: String,
        assistantMessageId: String,
        historySnapshot: List<SparkPrivateMessage>
    ) {
        val appCtx = context.applicationContext ?: context
        activeStreamJob = scope.launch {
            PrivateChatRepository.streamStatelessReply(appCtx, historySnapshot)
                .collect { event ->
                    val live = _state.value
                    if (!live.isActive || live.sessionId != expectedSessionId) return@collect

                    val nextState = when (event) {
                        is PrivateChatStreamEvent.Delta -> {
                            val nextMessages = live.messages.map { msg ->
                                if (msg.id == assistantMessageId) {
                                    msg.copy(
                                        text = event.accumulatedText,
                                        isStreaming = true,
                                        errorText = null
                                    )
                                } else {
                                    msg
                                }
                            }
                            val scratchOk = if (sessionUseEncryptedSnapshot) {
                                writeEncryptedScratch(nextMessages.joinToString("\n") { it.text })
                            } else {
                                false
                            }
                            live.copy(
                                messages = nextMessages,
                                isGenerating = true,
                                encryptedScratchExists = scratchOk
                            )
                        }

                        is PrivateChatStreamEvent.Completed -> {
                            val nextMessages = live.messages.map { msg ->
                                if (msg.id == assistantMessageId) {
                                    msg.copy(
                                        text = event.finalText.ifBlank { msg.text },
                                        isStreaming = false,
                                        errorText = null
                                    )
                                } else {
                                    msg
                                }
                            }
                            val scratchOk = if (sessionUseEncryptedSnapshot) {
                                writeEncryptedScratch(nextMessages.joinToString("\n") { it.text })
                            } else {
                                false
                            }
                            live.copy(
                                messages = nextMessages,
                                isGenerating = false,
                                encryptedScratchExists = scratchOk
                            )
                        }

                        is PrivateChatStreamEvent.Failure -> {
                            val nextMessages = live.messages.map { msg ->
                                if (msg.id == assistantMessageId) {
                                    msg.copy(
                                        isStreaming = false,
                                        errorText = event.message
                                    )
                                } else {
                                    msg
                                }
                            }
                            live.copy(
                                messages = nextMessages,
                                isGenerating = false
                            )
                        }
                    }
                    _state.value = nextState
                }

            val afterCollect = _state.value
            if (afterCollect.isActive && afterCollect.sessionId == expectedSessionId && afterCollect.isGenerating) {
                _state.value = afterCollect.copy(
                    messages = afterCollect.messages.map { msg ->
                        if (msg.id == assistantMessageId && msg.isStreaming) {
                            msg.copy(isStreaming = false)
                        } else {
                            msg
                        }
                    },
                    isGenerating = false
                )
            }
        }
    }

    private fun cancelActiveStreamOnly() {
        activeStreamJob?.cancel()
        activeStreamJob = null
    }

    /**
     * Encrypts plaintext using the active ephemeral AES-256-GCM key (Android Keystore when available,
     * otherwise ephemeral in-memory AES-256 key).
     */
    fun encryptEphemeralBytes(plaintext: ByteArray): ByteArray? {
        val secretKey = resolveActiveSecretKey() ?: return null
        return runCatching {
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            val iv: ByteArray
            if (activeJvmFallbackKey != null) {
                iv = ByteArray(GCM_IV_LENGTH_BYTES).also { SecureRandom().nextBytes(it) }
                cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            } else {
                cipher.init(Cipher.ENCRYPT_MODE, secretKey)
                iv = cipher.iv
            }
            val ciphertext = cipher.doFinal(plaintext)
            ByteArray(1 + iv.size + ciphertext.size).apply {
                this[0] = iv.size.toByte()
                System.arraycopy(iv, 0, this, 1, iv.size)
                System.arraycopy(ciphertext, 0, this, 1 + iv.size, ciphertext.size)
            }
        }.getOrNull()
    }

    fun decryptEphemeralBytes(payload: ByteArray): ByteArray? {
        if (payload.size <= 1 + GCM_IV_LENGTH_BYTES) return null
        val secretKey = resolveActiveSecretKey() ?: return null
        return runCatching {
            val ivLen = payload[0].toInt() and 0xFF
            if (ivLen <= 0 || payload.size <= 1 + ivLen) return null
            val iv = payload.copyOfRange(1, 1 + ivLen)
            val ciphertext = payload.copyOfRange(1 + ivLen, payload.size)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            cipher.doFinal(ciphertext)
        }.getOrNull()
    }

    fun getActiveScratchFileForVerification(): File? = activeScratchFile

    private fun writeEncryptedScratch(content: String): Boolean {
        val file = activeScratchFile ?: return false
        val encrypted = encryptEphemeralBytes(content.toByteArray(Charsets.UTF_8)) ?: return false
        return runCatching {
            file.parentFile?.mkdirs()
            file.writeBytes(encrypted)
            true
        }.getOrDefault(false)
    }

    private fun createEphemeralKey(alias: String): Boolean {
        activeJvmFallbackKey = null
        val keystoreSuccess = runCatching {
            val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE_PROVIDER)
            val spec = KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
            keyGenerator.init(spec)
            keyGenerator.generateKey()
            true
        }.getOrDefault(false)

        if (!keystoreSuccess) {
            val rawKey = ByteArray(32).also { SecureRandom().nextBytes(it) }
            activeJvmFallbackKey = SecretKeySpec(rawKey, "AES")
        }
        return keystoreSuccess
    }

    private fun resolveActiveSecretKey(): SecretKey? {
        activeJvmFallbackKey?.let { return it }
        val alias = activeKeyAlias ?: return null
        return runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER).apply { load(null) }
            ks.getKey(alias, null) as? SecretKey
        }.getOrNull()
    }

    private fun wipeAllEphemeralArtifacts(context: Context) {
        runCatching {
            val scratchDir = File(context.applicationContext.noBackupFilesDir, SCRATCH_DIR_NAME)
            if (scratchDir.exists()) {
                scratchDir.listFiles()?.forEach { file ->
                    secureDeleteFile(file)
                }
                scratchDir.delete()
            }
        }
        activeScratchFile?.let { secureDeleteFile(it) }
        activeScratchFile = null

        val aliasToDelete = activeKeyAlias
        activeKeyAlias = null
        activeJvmFallbackKey = null
        if (!aliasToDelete.isNullOrBlank()) {
            runCatching {
                val ks = KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER).apply { load(null) }
                if (ks.containsAlias(aliasToDelete)) {
                    ks.deleteEntry(aliasToDelete)
                }
            }
        }
    }

    private fun secureDeleteFile(file: File) {
        runCatching {
            if (file.exists() && file.isFile) {
                val len = file.length().coerceAtMost(256 * 1024L).toInt()
                if (len > 0) {
                    file.writeBytes(ByteArray(len))
                }
                file.delete()
            }
        }
    }
}
