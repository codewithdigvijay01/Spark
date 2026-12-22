package com.example

import com.example.ui.screens.auth.*
import com.example.ui.screens.splash.invalidateSession
import com.example.ui.components.BottomInputDock
import com.example.ui.components.SparkComposerMetrics
import com.google.i18n.phonenumbers.PhoneNumberUtil
import org.junit.Assert.*
import org.junit.Test

class SparkAuthPolicyTest {
    @Test fun smsRequiresTwoGates() {
        val rc = mapOf("auth_phone_enabled" to "true")
        assertFalse(AuthPolicy.parse(rc, false).phone)
        assertFalse(AuthPolicy.parse(emptyMap(), true).phone)
        assertTrue(AuthPolicy.parse(rc, true).phone)
        assertFalse(AuthPolicy.parse(rc + ("auth_config_version" to "2"), true).phone)
        assertFalse(AuthPolicy.parse(mapOf("auth_phone_enabled" to "yes"), true).phone)
        assertTrue(AuthPolicy.parse(mapOf("spark_phone_auth_enabled" to "true"), true).phone)
        assertFalse(AuthPolicy.parse(mapOf("spark_phone_auth_enabled" to "true", "auth_phone_enabled" to "false"), true).phone)
        assertFalse(BuildConfig.SPARK_PHONE_AUTH_APPROVED)
    }

    @Test fun defaultsAndOverrides() {
        assertEquals(AuthPolicy(), AuthPolicy.parse(emptyMap(), false))
        val policy = AuthPolicy.parse(mapOf("auth_maintenance_mode" to "true",
            "auth_support_enabled" to "false", "auth_email_enabled" to "false"), false)
        assertTrue(policy.maintenance)
        assertFalse(policy.email)
        assertFalse(policy.support)
        assertTrue(AuthPolicy.parse(mapOf("auth_min_supported_version" to "999"), false).updateRequired)
        assertFalse(AuthPolicy.parse(mapOf("auth_animated_intro_enabled" to "false"), false).animatedIntro)
    }

    @Test fun staleSessionsAndAnonymousCallbacksCannotAuthenticate() {
        assertFalse(matchingSession(null, "old", false))
        assertFalse(matchingSession("new", "old", false))
        assertFalse(matchingSession("old", "old", true))
        assertFalse(matchingSession("", "", false))
        assertTrue(matchingSession("new", "new", false))
    }

    @Test fun tokenFailureMustBeDefinitiveAndBelongToTheCurrentSession() {
        assertTrue(invalidateSession("ERROR_USER_DISABLED", "a", "a"))
        assertTrue(invalidateSession("ERROR_INVALID_USER_TOKEN", "a", "a"))
        assertFalse(invalidateSession("ERROR_INVALID_USER_TOKEN", "a", "b"))
        assertFalse(invalidateSession("ERROR_NETWORK_REQUEST_FAILED", "a", "a"))
        assertFalse(invalidateSession(null, "a", "a"))
    }

    @Test fun authMessagesDoNotExposeUserOrServiceDetails() {
        val example = "private@example.org"
        assertFalse(mapAuthErrorMessage(IllegalArgumentException(example)).contains(example))
        assertEquals("p•••@example.org", maskIdentity(example))
        assertEquals("••• ••• 123", maskIdentity("+14155550123"))
        assertEquals(authIssue("ERROR_USER_NOT_FOUND"), authIssue("ERROR_WRONG_PASSWORD"))
        assertEquals(AuthIssue.COLLISION, authIssue("ERROR_CREDENTIAL_ALREADY_IN_USE"))
        assertEquals(AuthIssue.THROTTLED, authIssue("ERROR_QUOTA_EXCEEDED"))
        assertEquals(AuthIssue.EXPIRED, authIssue("ERROR_SESSION_EXPIRED"))
        assertEquals(AuthIssue.OTP, authIssue("ERROR_INVALID_VERIFICATION_CODE"))
    }

    @Test fun realNumberParsingAndRegionMismatch() {
        val util = PhoneNumberUtil.getInstance()
        assertEquals("+14155550123", validatedNumber("(415) 555-0123", "US", util))
        assertEquals("+442079460123", validatedNumber("020 7946 0123", "GB", util))
        assertNull(validatedNumber("555", "US", util))
        assertNull(validatedNumber("02079460123", "US", util))
        assertNull(validatedNumber("4155550123ext55", "US", util))
    }

    @Test fun codesAndCooldownBoundaries() {
        assertEquals("123456", codeDigits("12 34-56 7"))
        assertEquals("", codeDigits("invalid"))
        assertEquals(60, resendSeconds(90_000,30_000))
        assertEquals(1, resendSeconds(90_000,89_999))
        assertEquals(0, resendSeconds(90_000,90_000))
        assertEquals(0, resendSeconds(90_000,92_000))
    }

    @Test fun restingComposerUsesTheSharedDock() {
        assertEquals(BottomInputDock.height, SparkComposerMetrics.MINI_MIN_HEIGHT)
        assertEquals(BottomInputDock.radius, SparkComposerMetrics.MINI_CORNER_RADIUS)
        assertTrue(SparkComposerMetrics.EXPANDED_MIN_HEIGHT > BottomInputDock.height)
    }
}
