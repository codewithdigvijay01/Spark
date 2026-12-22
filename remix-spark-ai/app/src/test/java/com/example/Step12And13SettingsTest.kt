package com.example

import com.example.data.account.OwnerContext
import com.example.data.account.OwnerContextProvider
import com.example.data.account.SparkAgeGroup
import com.example.data.engine.FastAnswerRouter
import com.example.data.security.SparkSecurityLockManager
import com.example.data.space.SpaceContentKind
import com.example.data.space.SpaceSearchEngine
import com.example.data.space.SpaceSearchHit
import com.example.util.AppLockTimeout
import com.example.util.BreakReminderInterval
import com.example.util.SparkAppLanguage
import com.example.util.SparkStrings
import com.example.util.VisualAnswersMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deferred JVM unit tests for Step 12 (General Settings, OwnerContext, English/Hindi,
 * Visual Answers, Fast Answers, Space Search) and Step 13 (Teen Safeguards, Break Reminders,
 * App Lock Timeout).
 */
class Step12And13SettingsTest {

    @Test
    fun ownerContext_englishAndHindiNameAndAgeRules_exactAgeOffNeverSharesNumber() {
        val ownerEn = OwnerContext(
            name = "Aarav Sharma",
            nickname = "Aaru",
            language = SparkAppLanguage.ENGLISH,
            ageGroup = SparkAgeGroup.ADULT_18_PLUS,
            country = "India",
            shareExactAge = false,
            exactAgeYears = 24
        )
        assertNull(ownerEn.effectiveSharedExactAge)
        assertEquals("Aaru", ownerEn.preferredGreetingName)

        val promptEn = OwnerContextProvider.buildSystemPromptBlock(ownerEn)
        assertTrue(promptEn.contains("Owner Name: Aarav Sharma"))
        assertTrue(promptEn.contains("Preferred Nickname: Aaru"))
        assertTrue(promptEn.contains("Country: India"))
        assertTrue(promptEn.contains("Exact Age: NOT shared"))
        assertFalse(promptEn.contains("24 years old"))
        assertTrue(promptEn.contains("what's my name?"))
        assertTrue(promptEn.contains("मेरा नाम क्या है?"))
        assertTrue(promptEn.contains("how old am I?"))
        assertTrue(promptEn.contains("मेरी उम्र कितनी है?"))
    }

    @Test
    fun ownerContext_exactAgeOnSharesVerifiedNumericAge_andNeverIncludesCity() {
        val ownerHi = OwnerContext(
            name = "Priya Verma",
            nickname = "Piyu",
            language = SparkAppLanguage.HINDI,
            ageGroup = SparkAgeGroup.ADULT_18_PLUS,
            country = "India",
            shareExactAge = true,
            exactAgeYears = 22
        )
        assertEquals(22, ownerHi.effectiveSharedExactAge)
        val promptHi = OwnerContextProvider.buildSystemPromptBlock(ownerHi)
        assertTrue(promptHi.contains("Preferred App Language: Hindi (hi)"))
        assertTrue(promptHi.contains("Exact Age (explicitly shared by user): 22 years old"))
        assertTrue(promptHi.contains("never claim to know the user's city"))

        val rowsHi = OwnerContextProvider.buildReadOnlySummaryRows(ownerHi, isHindi = true)
        assertTrue(rowsHi.any { it.second.contains("22 वर्ष") })
        assertTrue(rowsHi.any { it.first.contains("देश") && it.second == "India" })
    }

    @Test
    fun ownerContext_teenAndChildLockTeenSafeguards() {
        val teen = OwnerContext(
            name = "Rohan",
            nickname = "",
            language = SparkAppLanguage.ENGLISH,
            ageGroup = SparkAgeGroup.TEEN_13_17,
            country = "India",
            shareExactAge = false,
            exactAgeYears = null
        )
        assertTrue(teen.requiresTeenSafeguards)
        val block = OwnerContextProvider.buildSystemPromptBlock(teen)
        assertTrue(block.contains("TEEN SAFEGUARDS ACTIVE (LOCKED)"))

        val adult = teen.copy(ageGroup = SparkAgeGroup.ADULT_18_PLUS)
        assertFalse(adult.requiresTeenSafeguards)
    }

    @Test
    fun fastAnswerRouter_routesSimpleGeneralKnowledgeOnly() {
        assertTrue(
            FastAnswerRouter.shouldUseFastPath(
                fastAnswersEnabled = true,
                userQuery = "What is the capital of Japan?",
                attachments = emptyList(),
                selectedTool = null,
                explicitWebSearch = false,
                deepResearchEnabled = false,
                shouldWebSearch = false,
                reasoningIntensity = com.example.data.gemini.ReasoningIntensity.LOW,
                historyTurnCount = 1
            )
        )
        // Personal/memory/name queries must NOT take the fast no-memory path
        assertFalse(
            FastAnswerRouter.shouldUseFastPath(
                fastAnswersEnabled = true,
                userQuery = "What's my name?",
                attachments = emptyList(),
                selectedTool = null,
                explicitWebSearch = false,
                deepResearchEnabled = false,
                shouldWebSearch = false,
                reasoningIntensity = com.example.data.gemini.ReasoningIntensity.LOW,
                historyTurnCount = 1
            )
        )
        assertFalse(
            FastAnswerRouter.shouldUseFastPath(
                fastAnswersEnabled = true,
                userQuery = "How old am I?",
                attachments = emptyList(),
                selectedTool = null,
                explicitWebSearch = false,
                deepResearchEnabled = false,
                shouldWebSearch = false,
                reasoningIntensity = com.example.data.gemini.ReasoningIntensity.LOW,
                historyTurnCount = 1
            )
        )
        assertFalse(
            FastAnswerRouter.shouldUseFastPath(
                fastAnswersEnabled = false,
                userQuery = "What is the capital of Japan?",
                attachments = emptyList(),
                selectedTool = null,
                explicitWebSearch = false,
                deepResearchEnabled = false,
                shouldWebSearch = false,
                reasoningIntensity = com.example.data.gemini.ReasoningIntensity.LOW,
                historyTurnCount = 1
            )
        )
    }

    @Test
    fun spaceSearchEngine_capsModelPromptToTopFiveSnippetsAndBuildsSafeFtsQuery() {
        val fts = SpaceSearchEngine.buildFtsMatchQuery("budget plan 2026!")
        assertTrue(fts.contains("budget*"))
        assertTrue(fts.contains("plan*"))
        assertTrue(fts.contains("2026*"))

        val hits = (1..8).map { i ->
            SpaceSearchHit(
                itemKey = "chat:$i",
                uid = "user_1",
                kind = SpaceContentKind.CHAT,
                sourceId = "s$i",
                title = "Chat $i",
                snippet = "Snippet number $i",
                updatedAt = i.toLong()
            )
        }
        val block = SpaceSearchEngine.buildToolPromptSnippetBlock(hits)
        assertTrue(block.contains("5."))
        assertFalse(block.contains("6."))
        assertTrue(SpaceSearchEngine.shouldInvokeSpaceSearchTool("what did we discuss about Goa trip?"))
        assertTrue(SpaceSearchEngine.shouldInvokeSpaceSearchTool("हमने प्रोजेक्ट के बारे में क्या बात की थी?"))
    }

    @Test
    fun sparkStrings_hindiAndEnglishBothPopulated() {
        val en = SparkStrings.forLanguage(SparkAppLanguage.ENGLISH)
        val hi = SparkStrings.forLanguage(SparkAppLanguage.HINDI)
        assertEquals(SparkAppLanguage.ENGLISH, en.language)
        assertEquals(SparkAppLanguage.HINDI, hi.language)
        assertNotNull(hi.general)
        assertTrue(hi.general.isNotBlank())
        assertTrue(hi.safetyAndWellbeing.isNotBlank())
        assertTrue(hi.callTeleManasButton.contains("14416"))
        assertEquals(2, SparkAppLanguage.entries.size)
        assertEquals(3, VisualAnswersMode.entries.size)
        assertEquals(3, BreakReminderInterval.entries.size)
    }

    @Test
    fun appLockTimeout_locksOnlyAfterConfiguredDuration() {
        val base = 1_000_000L
        assertFalse(
            SparkSecurityLockManager.shouldLockAfterElapsed(
                appLockEnabled = false,
                timeout = AppLockTimeout.IMMEDIATELY,
                backgroundedAtMs = base,
                nowMs = base + 60_000L
            )
        )
        assertTrue(
            SparkSecurityLockManager.shouldLockAfterElapsed(
                appLockEnabled = true,
                timeout = AppLockTimeout.IMMEDIATELY,
                backgroundedAtMs = base,
                nowMs = base + 10L
            )
        )
        assertFalse(
            SparkSecurityLockManager.shouldLockAfterElapsed(
                appLockEnabled = true,
                timeout = AppLockTimeout.FIVE_MIN,
                backgroundedAtMs = base,
                nowMs = base + 120_000L
            )
        )
        assertTrue(
            SparkSecurityLockManager.shouldLockAfterElapsed(
                appLockEnabled = true,
                timeout = AppLockTimeout.FIVE_MIN,
                backgroundedAtMs = base,
                nowMs = base + 300_000L
            )
        )
    }
}
