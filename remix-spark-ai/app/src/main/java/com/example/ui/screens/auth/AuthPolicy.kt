package com.example.ui.screens.auth

import com.example.BuildConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import java.util.UUID

internal data class AuthPolicy(
    val google: Boolean = true, val email: Boolean = true, val phone: Boolean = false,
    val maintenance: Boolean = false, val support: Boolean = true,
    val animatedIntro: Boolean = true, val updateRequired: Boolean = false
) {
    companion object {
        fun parse(values: Map<String,String>, smsApproved: Boolean): AuthPolicy {
            fun flag(key: String, fallback: Boolean) = values[key]?.lowercase()?.toBooleanStrictOrNull() ?: fallback
            val version = values["auth_config_version"] ?: "1"
            val requiresUpdate = (values["auth_min_supported_version"]?.toIntOrNull() ?: 1) > BuildConfig.VERSION_CODE
            val delivery = flag("auth_phone_enabled", flag("spark_phone_auth_enabled", false))
            return AuthPolicy(
                google = flag("auth_google_enabled",true),
                email = flag("auth_email_enabled",true),
                phone = version == "1" && smsApproved && delivery,
                maintenance = flag("auth_maintenance_mode",false) || requiresUpdate,
                updateRequired = requiresUpdate,
                animatedIntro = flag("auth_animated_intro_enabled", true),
                support = flag("auth_support_enabled",true)
            )
        }
        fun current(): AuthPolicy = runCatching {
            val rc = FirebaseRemoteConfig.getInstance()
            val activated = rc.all.filterKeys { it.startsWith("auth_") || it == "spark_phone_auth_enabled" }.mapValues { it.value.asString() }
            parse(activated, BuildConfig.SPARK_PHONE_AUTH_APPROVED)
        }.getOrDefault(AuthPolicy())
    }
}

internal enum class AuthIssue(val explanation: String) {
    NO_ACCOUNT("No Google account available. Add one on your device or choose email."),
    NETWORK("Check your connection and try again."),
    TIMEOUT("Sign-in took too long. Check your connection and try again."),
    THROTTLED("Too many attempts. Wait a while before trying again."),
    BILLING("Text delivery is unavailable for this app. Use Google or email."),
    DISABLED("This sign-in method is unavailable. Try another method."),
    ACCOUNT("Check your sign-in details or reset your password."),
    CONFIG("Google sign-in needs an app configuration check. Try another sign-in method."),
    COLLISION("Sign in with your original method. No accounts were linked."),
    WEAK("Choose a stronger password of at least six characters."),
    PHONE("Check the country and phone number."),
    EXPIRED("This code expired. Request a new code."),
    OTP("That code was not accepted. Check all six digits."),
    UNKNOWN("Sign-in could not finish. Try again or use another method.");

    fun display(): String = "$explanation\nReference $name-${UUID.randomUUID().toString().take(6)}"
}

internal fun authIssue(code: String): AuthIssue = when (code) {
    "ERROR_NETWORK_REQUEST_FAILED" -> AuthIssue.NETWORK
    "ERROR_TOO_MANY_REQUESTS", "ERROR_QUOTA_EXCEEDED" -> AuthIssue.THROTTLED
    "ERROR_INVALID_VERIFICATION_CODE" -> AuthIssue.OTP
    "ERROR_SESSION_EXPIRED", "ERROR_INVALID_VERIFICATION_ID" -> AuthIssue.EXPIRED
    "ERROR_INVALID_PHONE_NUMBER", "ERROR_MISSING_PHONE_NUMBER" -> AuthIssue.PHONE
    "ERROR_APP_NOT_AUTHORIZED", "ERROR_INVALID_APP_CREDENTIAL", "DEVELOPER_ERROR" -> AuthIssue.CONFIG
    "ERROR_BILLING_NOT_ENABLED", "ERROR_SMS_NOT_ALLOWED" -> AuthIssue.BILLING
    "ERROR_OPERATION_NOT_ALLOWED" -> AuthIssue.DISABLED
    "ERROR_WEAK_PASSWORD" -> AuthIssue.WEAK
    "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL", "ERROR_CREDENTIAL_ALREADY_IN_USE" -> AuthIssue.COLLISION
    "ERROR_USER_DISABLED", "ERROR_INVALID_EMAIL", "ERROR_EMAIL_ALREADY_IN_USE", "ERROR_WRONG_PASSWORD",
    "ERROR_INVALID_CREDENTIAL", "ERROR_USER_NOT_FOUND", "ERROR_INVALID_LOGIN_CREDENTIALS" -> AuthIssue.ACCOUNT
    else -> AuthIssue.UNKNOWN
}

internal fun maskIdentity(value: String): String = when {
    '@' in value -> value.take(1) + "•••@" + value.substringAfterLast('@')
    value.startsWith('+') && value.length > 5 -> "••• ••• " + value.takeLast(3)
    else -> "•••"
}

internal fun matchingSession(result: String?, current: String?, anonymous: Boolean) =
    !anonymous && !result.isNullOrBlank() && result == current

internal fun resendSeconds(end: Long, now: Long) = ((end - now + 999L) / 1000L).coerceIn(0,60).toInt()
internal fun codeDigits(input: String) = input.filter { it in '0'..'9' }.take(6)
