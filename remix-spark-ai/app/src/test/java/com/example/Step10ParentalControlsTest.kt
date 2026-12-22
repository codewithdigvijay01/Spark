package com.example

import com.example.data.family.ContentSafetyLevel
import com.example.data.family.FamilyInviteRelation
import com.example.data.family.ParentalAppGateState
import com.example.data.family.ParentalControlsManager
import com.example.data.family.ParentalRestrictionConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZonedDateTime
import java.time.ZoneOffset

class Step10ParentalControlsTest {

    @Test
    fun emailValidation_acceptsValidAndRejectsInvalidEmails() {
        assertTrue(ParentalControlsManager.isValidEmail("parent@example.com"))
        assertTrue(ParentalControlsManager.isValidEmail("  Alex.Child+1@sub.school.edu "))
        assertFalse(ParentalControlsManager.isValidEmail(""))
        assertFalse(ParentalControlsManager.isValidEmail("not-an-email"))
        assertFalse(ParentalControlsManager.isValidEmail("missing@domain"))
        assertFalse(ParentalControlsManager.isValidEmail("@nodomain.com"))
    }

    @Test
    fun phoneValidationAndHashing_normalizesAndHashesWithoutRawPhoneLeakage() {
        assertTrue(ParentalControlsManager.isValidPhone("+1 (415) 555-2671"))
        assertTrue(ParentalControlsManager.isValidPhone("9876543210"))
        assertFalse(ParentalControlsManager.isValidPhone("12345"))
        assertFalse(ParentalControlsManager.isValidPhone("abcdefg"))

        val hashA = ParentalControlsManager.sha256PhoneHash("+1 (415) 555-2671")
        val hashB = ParentalControlsManager.sha256PhoneHash("+14155552671")
        assertEquals("Normalized phone numbers must produce identical SHA-256 hash", hashA, hashB)
        assertEquals(64, hashA.length)
        assertFalse("Hash must never contain raw phone digits", hashA.contains("4155552671"))
    }

    @Test
    fun inviteCodeGeneration_produces8CharUnambiguousAlphanumericCodes() {
        val codes = (1..25).map { ParentalControlsManager.generateInviteCode() }.toSet()
        assertTrue("Generated codes should be unique", codes.size >= 24)
        codes.forEach { code ->
            assertEquals(8, code.length)
            assertTrue(code.all { it.isUpperCase() || it.isDigit() })
            assertFalse(code.contains('O') || code.contains('0') || code.contains('I') || code.contains('1'))
        }
    }

    @Test
    fun quietHoursAndDailyLimitEvaluation_blocksAndAllowsDeterministically() {
        val config = ParentalRestrictionConfig(
            childUid = "child_1",
            parentUid = "parent_1",
            parentName = "Sarah",
            dailyLimitEnabled = true,
            dailyLimitMinutes = 60,
            quietHoursEnabled = true,
            quietStartMinuteOfDay = 21 * 60, // 9:00 PM
            quietEndMinuteOfDay = 7 * 60,    // 7:00 AM
            timezoneId = "UTC",
            imageGenAllowed = false,
            webSearchAllowed = false,
            pluginsAllowed = false,
            phoneControlAllowed = false,
            voiceAllowed = false,
            contentSafetyMode = ContentSafetyLevel.STRICT
        )

        val lateNight = ZonedDateTime.of(2026, 11, 15, 22, 30, 0, 0, ZoneOffset.UTC).toInstant()
        val earlyMorning = ZonedDateTime.of(2026, 11, 16, 6, 15, 0, 0, ZoneOffset.UTC).toInstant()
        val afternoon = ZonedDateTime.of(2026, 11, 16, 14, 0, 0, 0, ZoneOffset.UTC).toInstant()

        assertTrue(config.isCurrentlyInQuietHours(lateNight))
        assertTrue(config.isCurrentlyInQuietHours(earlyMorning))
        assertFalse(config.isCurrentlyInQuietHours(afternoon))

        val gateDuringQuiet = ParentalControlsManager.computeGate(
            isSupervised = true,
            parentName = "Sarah",
            restrictions = config,
            usedMinutesToday = 15,
            nowInstant = lateNight
        )
        assertTrue(gateDuringQuiet is ParentalAppGateState.QuietHoursActive)

        val gateWhenLimitReached = ParentalControlsManager.computeGate(
            isSupervised = true,
            parentName = "Sarah",
            restrictions = config,
            usedMinutesToday = 60,
            nowInstant = afternoon
        )
        assertTrue(gateWhenLimitReached is ParentalAppGateState.DailyLimitReached)

        val gateWhenAllowed = ParentalControlsManager.computeGate(
            isSupervised = true,
            parentName = "Sarah",
            restrictions = config,
            usedMinutesToday = 45,
            nowInstant = afternoon
        )
        assertEquals(ParentalAppGateState.Allowed, gateWhenAllowed)
        assertTrue(FamilyInviteRelation.entries.isNotEmpty())
    }
}
