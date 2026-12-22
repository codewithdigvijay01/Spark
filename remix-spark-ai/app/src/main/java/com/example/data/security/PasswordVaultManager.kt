package com.example.data.security

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.math.log2

data class VaultPasswordEntry(
    val id: String = UUID.randomUUID().toString(),
    val serviceName: String,
    val username: String,
    val password: String,
    val websiteUrl: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

enum class PasswordStrengthLevel(val label: String) {
    WEAK("Weak"),
    FAIR("Fair"),
    STRONG("Strong"),
    VERY_STRONG("Very strong")
}

data class PasswordStrengthResult(
    val level: PasswordStrengthLevel,
    val scoreFraction: Float,
    val entropyBits: Int
)

/**
 * Strictly on-device AES-256-GCM encrypted Passwords Vault backed by Android Keystore.
 * - NOTHING is ever sent to Gemini, Firebase, or logs.
 * - Auto-locks after 1 minute (60,000 ms) of inactivity or backgrounding.
 * - Clipboard copies mark data sensitive (API 33+) and auto-clear after 30 seconds.
 */
object PasswordVaultManager {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_LENGTH_BITS = 128
    private const val AUTO_LOCK_TIMEOUT_MS = 60_000L
    private const val CLIPBOARD_CLEAR_TIMEOUT_MS = 30_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val secureRandom = SecureRandom()

    private val _isUnlocked = MutableStateFlow(false)
    val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()

    private val _entries = MutableStateFlow<List<VaultPasswordEntry>>(emptyList())
    val entries: StateFlow<List<VaultPasswordEntry>> = _entries.asStateFlow()

    private val _entryCount = MutableStateFlow(0)
    val entryCount: StateFlow<Int> = _entryCount.asStateFlow()

    private val _clipboardCountdownSeconds = MutableStateFlow(0)
    val clipboardCountdownSeconds: StateFlow<Int> = _clipboardCountdownSeconds.asStateFlow()

    @Volatile
    private var lastActivityTimestampMs: Long = 0L

    private var clipboardClearJob: Job? = null
    private var lastCopiedSecret: String? = null

    private fun currentUserKey(): String {
        return try {
            val user = Firebase.auth.currentUser
            if (user != null && !user.isAnonymous) user.uid else "guest"
        } catch (_: Exception) {
            "guest"
        }
    }

    private fun keyAlias(): String = "spark_vault_aes256_${currentUserKey()}"

    private fun vaultFile(context: Context): File {
        val appCtx = context.applicationContext ?: context
        return File(appCtx.filesDir, "spark_password_vault_${currentUserKey()}.enc")
    }

    private fun metaPrefs(context: Context): android.content.SharedPreferences {
        val appCtx = context.applicationContext ?: context
        return appCtx.getSharedPreferences("spark_vault_meta_${currentUserKey()}", Context.MODE_PRIVATE)
    }

    fun refreshMetadataCount(context: Context) {
        val prefs = metaPrefs(context)
        val hasFile = vaultFile(context).exists()
        _entryCount.value = if (hasFile) prefs.getInt("saved_count", 0).coerceAtLeast(0) else 0
    }

    fun touchActivity() {
        if (_isUnlocked.value) {
            lastActivityTimestampMs = System.currentTimeMillis()
        }
    }

    fun checkAutoLock() {
        if (!_isUnlocked.value) return
        val elapsed = System.currentTimeMillis() - lastActivityTimestampMs
        if (elapsed >= AUTO_LOCK_TIMEOUT_MS) {
            lockVault()
        }
    }

    fun lockVault() {
        _isUnlocked.value = false
        _entries.value = emptyList()
        lastActivityTimestampMs = 0L
    }

    fun unlockVault(context: Context): Result<List<VaultPasswordEntry>> {
        return try {
            val loaded = readAndDecryptVault(context)
            _entries.value = loaded.sortedByDescending { it.updatedAt }
            _entryCount.value = loaded.size
            metaPrefs(context).edit().putInt("saved_count", loaded.size).apply()
            _isUnlocked.value = true
            lastActivityTimestampMs = System.currentTimeMillis()
            Result.success(_entries.value)
        } catch (e: Exception) {
            lockVault()
            Result.failure(e)
        }
    }

    fun addOrUpdateEntry(
        context: Context,
        existingId: String?,
        serviceName: String,
        username: String,
        password: String,
        websiteUrl: String = "",
        notes: String = ""
    ): Result<VaultPasswordEntry> {
        if (!_isUnlocked.value) {
            return Result.failure(IllegalStateException("Vault is locked."))
        }
        touchActivity()
        val cleanService = serviceName.trim().take(120)
        val cleanUsername = username.trim().take(180)
        val cleanUrl = websiteUrl.trim().take(300)
        val cleanNotes = notes.trim().take(500)
        if (cleanService.isEmpty()) {
            return Result.failure(IllegalArgumentException("Service or website name is required."))
        }
        if (password.isEmpty()) {
            return Result.failure(IllegalArgumentException("Password cannot be empty."))
        }

        val now = System.currentTimeMillis()
        val current = _entries.value.toMutableList()
        val existingIdx = existingId?.let { id -> current.indexOfFirst { it.id == id } } ?: -1
        val item = if (existingIdx >= 0) {
            current[existingIdx].copy(
                serviceName = cleanService,
                username = cleanUsername,
                password = password,
                websiteUrl = cleanUrl,
                notes = cleanNotes,
                updatedAt = now
            ).also { current[existingIdx] = it }
        } else {
            VaultPasswordEntry(
                id = UUID.randomUUID().toString(),
                serviceName = cleanService,
                username = cleanUsername,
                password = password,
                websiteUrl = cleanUrl,
                notes = cleanNotes,
                createdAt = now,
                updatedAt = now
            ).also { current.add(0, it) }
        }

        val sorted = current.sortedByDescending { it.updatedAt }
        return try {
            encryptAndWriteVault(context, sorted)
            _entries.value = sorted
            _entryCount.value = sorted.size
            metaPrefs(context).edit().putInt("saved_count", sorted.size).apply()
            Result.success(item)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun deleteEntry(context: Context, entryId: String): Result<Unit> {
        if (!_isUnlocked.value) {
            return Result.failure(IllegalStateException("Vault is locked."))
        }
        touchActivity()
        val updated = _entries.value.filterNot { it.id == entryId }
        return try {
            encryptAndWriteVault(context, updated)
            _entries.value = updated
            _entryCount.value = updated.size
            metaPrefs(context).edit().putInt("saved_count", updated.size).apply()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun wipeVault(context: Context) {
        lockVault()
        clearClipboardNow(context)
        runCatching { vaultFile(context).delete() }
        runCatching { metaPrefs(context).edit().clear().apply() }
        _entryCount.value = 0
    }

    fun copyPasswordWithAutoClear(context: Context, password: String) {
        if (password.isEmpty()) return
        touchActivity()
        val appCtx = context.applicationContext ?: context
        val clipboard = appCtx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return

        val clip = ClipData.newPlainText("Vault Password", password)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        clipboard.setPrimaryClip(clip)
        lastCopiedSecret = password

        clipboardClearJob?.cancel()
        clipboardClearJob = scope.launch {
            var remaining = (CLIPBOARD_CLEAR_TIMEOUT_MS / 1000L).toInt()
            while (remaining > 0) {
                _clipboardCountdownSeconds.value = remaining
                delay(1_000L)
                remaining -= 1
            }
            clearClipboardIfMatching(appCtx, password)
            _clipboardCountdownSeconds.value = 0
        }
    }

    fun clearClipboardNow(context: Context) {
        val secret = lastCopiedSecret
        clipboardClearJob?.cancel()
        _clipboardCountdownSeconds.value = 0
        if (secret != null) {
            clearClipboardIfMatching(context.applicationContext ?: context, secret)
            lastCopiedSecret = null
        }
    }

    private fun clearClipboardIfMatching(context: Context, expectedSecret: String) {
        try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
            val primary = clipboard.primaryClip
            val currentText = primary?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
            if (currentText == expectedSecret) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    clipboard.clearPrimaryClip()
                } else {
                    clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
                }
            }
        } catch (_: Exception) {
        }
    }

    fun generateSecurePassword(
        length: Int = 16,
        includeUppercase: Boolean = true,
        includeLowercase: Boolean = true,
        includeDigits: Boolean = true,
        includeSymbols: Boolean = true
    ): String {
        val targetLength = length.coerceIn(8, 32)
        val upper = "ABCDEFGHJKLMNPQRSTUVWXYZ"
        val lower = "abcdefghijkmnopqrstuvwxyz"
        val digits = "23456789"
        val symbols = "!@#\$%^&*()-_=+[]{};:,.?"

        val pools = mutableListOf<String>()
        if (includeUppercase) pools.add(upper)
        if (includeLowercase) pools.add(lower)
        if (includeDigits) pools.add(digits)
        if (includeSymbols) pools.add(symbols)
        if (pools.isEmpty()) {
            pools.add(lower)
            pools.add(digits)
        }

        val combinedPool = pools.joinToString("")
        val chars = CharArray(targetLength)

        var idx = 0
        // Guarantee at least one character from each enabled class
        for (pool in pools) {
            if (idx < targetLength) {
                chars[idx++] = pool[secureRandom.nextInt(pool.length)]
            }
        }
        while (idx < targetLength) {
            chars[idx++] = combinedPool[secureRandom.nextInt(combinedPool.length)]
        }

        // Unbiased Fisher-Yates shuffle using SecureRandom
        for (i in chars.lastIndex downTo 1) {
            val j = secureRandom.nextInt(i + 1)
            val tmp = chars[i]
            chars[i] = chars[j]
            chars[j] = tmp
        }
        return String(chars)
    }

    fun evaluateStrength(password: String): PasswordStrengthResult {
        if (password.isEmpty()) {
            return PasswordStrengthResult(PasswordStrengthLevel.WEAK, 0.05f, 0)
        }
        var poolSize = 0
        var classes = 0
        if (password.any { it in 'a'..'z' }) {
            poolSize += 26
            classes++
        }
        if (password.any { it in 'A'..'Z' }) {
            poolSize += 26
            classes++
        }
        if (password.any { it in '0'..'9' }) {
            poolSize += 10
            classes++
        }
        if (password.any { !it.isLetterOrDigit() }) {
            poolSize += 32
            classes++
        }
        val effectivePool = poolSize.coerceAtLeast(1)
        val entropy = (password.length * log2(effectivePool.toDouble())).toInt()

        val level = when {
            password.length < 8 || entropy < 36 || classes <= 1 -> PasswordStrengthLevel.WEAK
            entropy < 55 || (password.length < 11 && classes < 3) -> PasswordStrengthLevel.FAIR
            entropy < 75 -> PasswordStrengthLevel.STRONG
            else -> PasswordStrengthLevel.VERY_STRONG
        }
        val fraction = when (level) {
            PasswordStrengthLevel.WEAK -> 0.25f
            PasswordStrengthLevel.FAIR -> 0.52f
            PasswordStrengthLevel.STRONG -> 0.78f
            PasswordStrengthLevel.VERY_STRONG -> 1.0f
        }
        return PasswordStrengthResult(level, fraction, entropy)
    }

    private fun getOrCreateKeystoreSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val alias = keyAlias()
        val existing = keyStore.getKey(alias, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encryptAndWriteVault(context: Context, items: List<VaultPasswordEntry>) {
        val json = serializeEntries(items).toByteArray(StandardCharsets.UTF_8)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKeystoreSecretKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(json)

        val out = ByteArrayOutputStream(4 + iv.size + ciphertext.size)
        out.write(ByteBuffer.allocate(4).putInt(iv.size).array())
        out.write(iv)
        out.write(ciphertext)

        val target = vaultFile(context)
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeBytes(out.toByteArray())
        if (!tmp.renameTo(target)) {
            target.writeBytes(out.toByteArray())
            tmp.delete()
        }
    }

    private fun readAndDecryptVault(context: Context): List<VaultPasswordEntry> {
        val file = vaultFile(context)
        if (!file.exists()) return emptyList()
        val raw = file.readBytes()
        if (raw.size < 8) return emptyList()

        val ivLen = ByteBuffer.wrap(raw, 0, 4).int
        if (ivLen <= 0 || ivLen > 32 || 4 + ivLen >= raw.size) {
            return emptyList()
        }
        val iv = raw.copyOfRange(4, 4 + ivLen)
        val ciphertext = raw.copyOfRange(4 + ivLen, raw.size)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            getOrCreateKeystoreSecretKey(),
            GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
        )
        val plaintext = cipher.doFinal(ciphertext)
        return parseEntries(String(plaintext, StandardCharsets.UTF_8))
    }

    private fun serializeEntries(items: List<VaultPasswordEntry>): String {
        val arr = JSONArray()
        items.forEach { entry ->
            arr.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("serviceName", entry.serviceName)
                    put("username", entry.username)
                    put("password", entry.password)
                    put("websiteUrl", entry.websiteUrl)
                    put("notes", entry.notes)
                    put("createdAt", entry.createdAt)
                    put("updatedAt", entry.updatedAt)
                }
            )
        }
        return arr.toString()
    }

    private fun parseEntries(rawJson: String): List<VaultPasswordEntry> {
        return try {
            val arr = JSONArray(rawJson)
            val result = mutableListOf<VaultPasswordEntry>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val service = obj.optString("serviceName").trim()
                val pw = obj.optString("password")
                if (service.isNotEmpty() && pw.isNotEmpty()) {
                    result.add(
                        VaultPasswordEntry(
                            id = obj.optString("id", UUID.randomUUID().toString()),
                            serviceName = service,
                            username = obj.optString("username"),
                            password = pw,
                            websiteUrl = obj.optString("websiteUrl"),
                            notes = obj.optString("notes"),
                            createdAt = obj.optLong("createdAt", 0L),
                            updatedAt = obj.optLong("updatedAt", 0L)
                        )
                    )
                }
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }
}
