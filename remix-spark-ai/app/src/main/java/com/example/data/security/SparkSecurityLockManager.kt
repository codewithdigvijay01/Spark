package com.example.data.security

import android.content.Context
import android.os.Build
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.example.util.AppLockTimeout
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * On-device security lock & Chat Lock manager.
 * Supports:
 * 1. Fingerprint / Biometric (BIOMETRIC_STRONG)
 * 2. Device screen lock (PIN / Pattern / Password via DEVICE_CREDENTIAL)
 * 3. Spark App-Lock Password (PBKDF2-HMAC-SHA256 salted hash stored locally per user)
 *
 * Completely isolated on device — nothing is ever sent to Gemini, Firebase, or logs.
 */
object SparkSecurityLockManager {
    private const val PREFS_PREFIX = "spark_security_lock_v1"
    private const val KEY_LOCKED_CHATS = "locked_chat_ids_json"
    private const val KEY_PASSWORD_HASH = "spark_lock_pw_hash"
    private const val KEY_PASSWORD_SALT = "spark_lock_pw_salt"
    private const val KEY_APP_LOCK_ENABLED = "app_lock_enabled_v1"
    private const val KEY_APP_LOCK_TIMEOUT = "app_lock_timeout_v1"
    private const val PBKDF2_ITERATIONS = 65_536
    private const val HASH_KEY_BITS = 256
    private const val CHAT_UNLOCK_TIMEOUT_MS = 60_000L

    private val secureRandom = SecureRandom()

    private val _lockedChatIds = MutableStateFlow<Set<String>>(emptySet())
    val lockedChatIds: StateFlow<Set<String>> = _lockedChatIds.asStateFlow()

    private val _hasSparkPassword = MutableStateFlow(false)
    val hasSparkPassword: StateFlow<Boolean> = _hasSparkPassword.asStateFlow()

    private val _appLockEnabled = MutableStateFlow(false)
    val appLockEnabled: StateFlow<Boolean> = _appLockEnabled.asStateFlow()

    private val _appLockTimeout = MutableStateFlow(AppLockTimeout.IMMEDIATELY)
    val appLockTimeout: StateFlow<AppLockTimeout> = _appLockTimeout.asStateFlow()

    private val _isAppLockedNow = MutableStateFlow(false)
    val isAppLockedNow: StateFlow<Boolean> = _isAppLockedNow.asStateFlow()

    private val tempUnlockedAtMs = ConcurrentHashMap<String, Long>()

    @Volatile
    private var lastBackgroundedAtMs: Long = 0L

    @Volatile
    private var hasUnlockedSinceLaunch: Boolean = false

    @Volatile
    private var loadedForKey: String? = null

    private fun currentUid(): String? {
        return try {
            val user = Firebase.auth.currentUser
            if (user != null && !user.isAnonymous) user.uid else null
        } catch (_: Exception) {
            null
        }
    }

    private fun prefsForCurrentUser(context: Context): android.content.SharedPreferences {
        val appCtx = context.applicationContext ?: context
        val key = currentUid() ?: "guest"
        return appCtx.getSharedPreferences("${PREFS_PREFIX}_$key", Context.MODE_PRIVATE)
    }

    fun ensureLoaded(context: Context) {
        val appCtx = context.applicationContext ?: context
        val key = currentUid() ?: "guest"
        if (loadedForKey == key) return
        synchronized(this) {
            if (loadedForKey == key) return
            val prefs = appCtx.getSharedPreferences("${PREFS_PREFIX}_$key", Context.MODE_PRIVATE)
            val rawJson = prefs.getString(KEY_LOCKED_CHATS, "[]") ?: "[]"
            val set = mutableSetOf<String>()
            try {
                val arr = JSONArray(rawJson)
                for (i in 0 until arr.length()) {
                    val id = arr.optString(i).trim()
                    if (id.isNotBlank()) set.add(id)
                }
            } catch (_: Exception) {
            }
            _lockedChatIds.value = set
            val hash = prefs.getString(KEY_PASSWORD_HASH, null)
            val salt = prefs.getString(KEY_PASSWORD_SALT, null)
            _hasSparkPassword.value = !hash.isNullOrBlank() && !salt.isNullOrBlank()
            val appLock = prefs.getBoolean(KEY_APP_LOCK_ENABLED, false)
            val timeout = AppLockTimeout.fromKey(prefs.getString(KEY_APP_LOCK_TIMEOUT, AppLockTimeout.IMMEDIATELY.storageKey))
            _appLockEnabled.value = appLock
            _appLockTimeout.value = timeout
            if (appLock && !hasUnlockedSinceLaunch) {
                _isAppLockedNow.value = true
            }
            tempUnlockedAtMs.clear()
            loadedForKey = key
        }
    }

    fun onAccountChanged(context: Context) {
        loadedForKey = null
        tempUnlockedAtMs.clear()
        hasUnlockedSinceLaunch = false
        lastBackgroundedAtMs = 0L
        _isAppLockedNow.value = false
        ensureLoaded(context)
    }

    fun setAppLockEnabled(context: Context, enabled: Boolean) {
        ensureLoaded(context)
        _appLockEnabled.value = enabled
        if (enabled) {
            hasUnlockedSinceLaunch = true
            _isAppLockedNow.value = false
        } else {
            _isAppLockedNow.value = false
            lastBackgroundedAtMs = 0L
        }
        prefsForCurrentUser(context).edit()
            .putBoolean(KEY_APP_LOCK_ENABLED, enabled)
            .apply()
    }

    fun setAppLockTimeout(context: Context, timeout: AppLockTimeout) {
        ensureLoaded(context)
        _appLockTimeout.value = timeout
        prefsForCurrentUser(context).edit()
            .putString(KEY_APP_LOCK_TIMEOUT, timeout.storageKey)
            .apply()
    }

    fun onAppBackgrounded(context: Context, nowMs: Long = System.currentTimeMillis()) {
        ensureLoaded(context)
        if (_appLockEnabled.value) {
            lastBackgroundedAtMs = nowMs
        }
    }

    fun shouldLockAfterElapsed(
        appLockEnabled: Boolean,
        timeout: AppLockTimeout,
        backgroundedAtMs: Long,
        nowMs: Long
    ): Boolean {
        if (!appLockEnabled) return false
        if (backgroundedAtMs <= 0L) return false
        val elapsed = (nowMs - backgroundedAtMs).coerceAtLeast(0L)
        return elapsed >= timeout.timeoutMs
    }

    fun onAppForegrounded(context: Context, nowMs: Long = System.currentTimeMillis()) {
        ensureLoaded(context)
        if (!_appLockEnabled.value) {
            _isAppLockedNow.value = false
            return
        }
        if (!hasUnlockedSinceLaunch) {
            _isAppLockedNow.value = true
            return
        }
        if (shouldLockAfterElapsed(_appLockEnabled.value, _appLockTimeout.value, lastBackgroundedAtMs, nowMs)) {
            _isAppLockedNow.value = true
        }
    }

    fun markAppUnlocked() {
        hasUnlockedSinceLaunch = true
        lastBackgroundedAtMs = 0L
        _isAppLockedNow.value = false
    }

    fun isChatLocked(context: Context, chatId: String?): Boolean {
        if (chatId.isNullOrBlank()) return false
        ensureLoaded(context)
        return _lockedChatIds.value.contains(chatId)
    }

    fun isChatTemporarilyUnlocked(chatId: String?): Boolean {
        if (chatId.isNullOrBlank()) return false
        val unlockedAt = tempUnlockedAtMs[chatId] ?: return false
        val elapsed = System.currentTimeMillis() - unlockedAt
        if (elapsed > CHAT_UNLOCK_TIMEOUT_MS) {
            tempUnlockedAtMs.remove(chatId)
            return false
        }
        return true
    }

    fun requiresUnlockToOpen(context: Context, chatId: String?): Boolean {
        if (!isChatLocked(context, chatId)) return false
        return !isChatTemporarilyUnlocked(chatId)
    }

    fun markChatTemporarilyUnlocked(chatId: String) {
        if (chatId.isBlank()) return
        tempUnlockedAtMs[chatId] = System.currentTimeMillis()
    }

    fun relockAllTemporaryUnlocks() {
        tempUnlockedAtMs.clear()
    }

    fun setChatLocked(context: Context, chatId: String, locked: Boolean) {
        if (chatId.isBlank()) return
        ensureLoaded(context)
        val updated = if (locked) {
            _lockedChatIds.value + chatId
        } else {
            tempUnlockedAtMs.remove(chatId)
            _lockedChatIds.value - chatId
        }
        _lockedChatIds.value = updated
        val arr = JSONArray()
        updated.forEach { arr.put(it) }
        prefsForCurrentUser(context).edit()
            .putString(KEY_LOCKED_CHATS, arr.toString())
            .apply()
    }

    fun setSparkPassword(context: Context, rawPassword: String): Boolean {
        val clean = rawPassword.trim()
        if (clean.length < 4) return false
        ensureLoaded(context)
        val salt = ByteArray(16)
        secureRandom.nextBytes(salt)
        val hash = derivePbkdf2(clean.toCharArray(), salt) ?: return false
        prefsForCurrentUser(context).edit()
            .putString(KEY_PASSWORD_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(KEY_PASSWORD_HASH, Base64.encodeToString(hash, Base64.NO_WRAP))
            .apply()
        _hasSparkPassword.value = true
        return true
    }

    fun verifySparkPassword(context: Context, attempt: String): Boolean {
        ensureLoaded(context)
        val clean = attempt.trim()
        if (clean.isEmpty()) return false
        val prefs = prefsForCurrentUser(context)
        val saltB64 = prefs.getString(KEY_PASSWORD_SALT, null) ?: return false
        val expectedHashB64 = prefs.getString(KEY_PASSWORD_HASH, null) ?: return false
        val salt = try {
            Base64.decode(saltB64, Base64.NO_WRAP)
        } catch (_: Exception) {
            return false
        }
        val expectedHash = try {
            Base64.decode(expectedHashB64, Base64.NO_WRAP)
        } catch (_: Exception) {
            return false
        }
        val candidateHash = derivePbkdf2(clean.toCharArray(), salt) ?: return false
        return MessageDigest.isEqual(expectedHash, candidateHash)
    }

    fun clearSparkPassword(context: Context) {
        ensureLoaded(context)
        prefsForCurrentUser(context).edit()
            .remove(KEY_PASSWORD_SALT)
            .remove(KEY_PASSWORD_HASH)
            .apply()
        _hasSparkPassword.value = false
    }

    private fun derivePbkdf2(passwordChars: CharArray, salt: ByteArray): ByteArray? {
        return try {
            val spec = PBEKeySpec(passwordChars, salt, PBKDF2_ITERATIONS, HASH_KEY_BITS)
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            factory.generateSecret(spec).encoded
        } catch (_: Exception) {
            null
        }
    }

    fun allowedAuthenticatorsFlag(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else {
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        }
    }

    fun canUseBiometricOrDeviceLock(context: Context): Boolean {
        return try {
            val manager = BiometricManager.from(context)
            manager.canAuthenticate(allowedAuthenticatorsFlag()) == BiometricManager.BIOMETRIC_SUCCESS
        } catch (_: Exception) {
            false
        }
    }

    fun launchBiometricOrDeviceUnlock(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (!canUseBiometricOrDeviceLock(activity)) {
            onError("Fingerprint or screen lock is not set up on this device.")
            return
        }
        try {
            val executor = ContextCompat.getMainExecutor(activity)
            val prompt = BiometricPrompt(
                activity,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        super.onAuthenticationSucceeded(result)
                        onSuccess()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        super.onAuthenticationError(errorCode, errString)
                        if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                            errorCode != BiometricPrompt.ERROR_CANCELED &&
                            errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                        ) {
                            onError(errString.toString().ifBlank { "Authentication failed." })
                        } else {
                            onError("")
                        }
                    }

                    override fun onAuthenticationFailed() {
                        super.onAuthenticationFailed()
                        onError("Not recognized. Try again or use another method.")
                    }
                }
            )

            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setAllowedAuthenticators(allowedAuthenticatorsFlag())
                .build()

            prompt.authenticate(promptInfo)
        } catch (e: Exception) {
            onError(e.message ?: "Unable to start authentication.")
        }
    }
}
