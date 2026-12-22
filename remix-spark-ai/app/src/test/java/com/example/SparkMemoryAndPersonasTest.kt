package com.example

import com.example.data.local.ChatEntity
import com.example.data.local.MessageEntity
import com.example.data.memory.MemoryCategory
import com.example.data.memory.SparkMemoryEngine
import com.example.data.repository.FirestoreChatMessage
import com.example.data.repository.FirestoreChatSession
import com.example.util.UiPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SparkMemoryAndPersonasTest {

    @Before
    fun setUp() {
        UiPrefs.setMemoryAndPersonasEnabled(null, true)
        SparkMemoryEngine.clearAllMemories(null, allowGuestOverrideForTests = true)
        SparkMemoryEngine.setMemoryPaused(null, false)
        SparkMemoryEngine.setDefaultPersonaId(null, SparkMemoryEngine.PERSONA_ID_DEFAULT)
    }

    @Test
    fun builtInPersonas_changeSystemPromptTone_andPersistAcrossSessionEntities() {
        // Verify all 8 built-in personas exist
        val ids = SparkMemoryEngine.BUILT_IN_PERSONAS.map { it.id }
        assertTrue(ids.containsAll(listOf("default", "teacher", "friend", "coder", "writer", "jarvis", "interviewer", "coach")))

        // Teacher persona changes system prompt tone
        val teacherPrompt = SparkMemoryEngine.buildPersonaSystemPromptBlock(
            context = null,
            personaId = "teacher",
            isGuest = false
        )
        assertTrue(teacherPrompt.contains("Teacher"))
        assertTrue(teacherPrompt.contains("step by step", ignoreCase = true))

        // Friend persona uses casual Hinglish
        val friendPrompt = SparkMemoryEngine.buildPersonaSystemPromptBlock(
            context = null,
            personaId = "friend",
            isGuest = false
        )
        assertTrue(friendPrompt.contains("Hinglish", ignoreCase = true))

        // Persist default persona & per-chat persona in ChatEntity & FirestoreChatSession
        SparkMemoryEngine.setDefaultPersonaId(null, "coder")
        assertEquals("coder", SparkMemoryEngine.defaultPersonaId.value)

        val entity = ChatEntity(
            id = "test_persona_chat_1",
            uid = "user_1",
            title = "Coding Session",
            preview = "Hello",
            personaId = "jarvis",
            dontUseMemory = false
        )
        assertEquals("jarvis", entity.personaId)
        assertFalse(entity.dontUseMemory)

        val session = FirestoreChatSession(
            id = "test_persona_chat_1",
            userId = "user_1",
            title = "Coding Session",
            personaId = "interviewer",
            dontUseMemory = true
        )
        assertEquals("interviewer", session.personaId)
        assertTrue(session.dontUseMemory)
    }

    @Test
    fun memorySuggestions_detectPreferences_blockSensitiveTopics_andRequireExplicitSave() {
        // Sensitive topics are strictly blocked
        assertTrue(SparkMemoryEngine.isSensitiveMemoryTopic("I have diabetes and take insulin"))
        assertTrue(SparkMemoryEngine.isSensitiveMemoryTopic("My salary is $120,000 and bank balance"))
        assertTrue(SparkMemoryEngine.isSensitiveMemoryTopic("I vote for a political party in the election"))
        assertTrue(SparkMemoryEngine.isSensitiveMemoryTopic("My religion is Hindu and I go to temple"))
        assertTrue(SparkMemoryEngine.isSensitiveMemoryTopic("My sexual orientation is bisexual"))
        assertTrue(SparkMemoryEngine.isSensitiveMemoryTopic("My 12 year old kid is in 7th grade"))

        // Non-sensitive durable preference is detected, but NOT saved automatically
        val prompt = "I prefer dark mode and concise Kotlin examples"
        assertTrue(SparkMemoryEngine.looksLikePersonalPreferenceOrFact(prompt))
        val extracted = SparkMemoryEngine.extractHeuristicFact(prompt)
        assertNotNull(extracted)
        // Verify nothing was added to SparkMemoryEngine.memories automatically
        assertTrue(SparkMemoryEngine.memories.value.isEmpty())

        // Only saved when user explicitly taps Save
        val saved = SparkMemoryEngine.addMemory(
            context = null,
            content = extracted!!,
            category = MemoryCategory.PREFERENCE,
            sourceChatId = "chat_101",
            sourceChatTitle = "Kotlin Prefs",
            allowGuestOverrideForTests = true
        )
        assertNotNull(saved)
        assertEquals(1, SparkMemoryEngine.memories.value.size)
        assertEquals("Kotlin Prefs", SparkMemoryEngine.memories.value.first().sourceChatTitle)
    }

    @Test
    fun memoryUsed_ranksByRelevance_andRemovingOneStopsItsUse() {
        val m1 = SparkMemoryEngine.addMemory(
            context = null,
            content = "User prefers Kotlin and Jetpack Compose for Android",
            category = MemoryCategory.PREFERENCE,
            sourceChatId = "c1",
            sourceChatTitle = "Android Dev",
            allowGuestOverrideForTests = true
        )
        val m2 = SparkMemoryEngine.addMemory(
            context = null,
            content = "User enjoys vegetarian pasta recipes",
            category = MemoryCategory.PREFERENCE,
            sourceChatId = "c2",
            sourceChatTitle = "Cooking",
            allowGuestOverrideForTests = true
        )
        assertNotNull(m1)
        assertNotNull(m2)

        val selectionBefore = SparkMemoryEngine.selectRelevantMemoriesForPrompt(
            context = null,
            userQuery = "Write a Jetpack Compose button in Kotlin",
            dontUseMemoryForChat = false,
            isGuest = false
        )
        assertEquals(2, selectionBefore.usedMemories.size)
        // Kotlin/Compose memory should rank first by keyword overlap
        assertEquals(m1!!.id, selectionBefore.usedMemories.first().id)

        // Removing m1 from "Memory used" immediately stops its use
        SparkMemoryEngine.deleteMemory(null, m1.id, allowGuestOverrideForTests = true)

        val selectionAfter = SparkMemoryEngine.selectRelevantMemoriesForPrompt(
            context = null,
            userQuery = "Write a Jetpack Compose button in Kotlin",
            dontUseMemoryForChat = false,
            isGuest = false
        )
        assertFalse(selectionAfter.usedMemories.any { it.id == m1.id })
        assertEquals(1, selectionAfter.usedMemories.size)

        // Verify MessageEntity & FirestoreChatMessage store usedMemoryIdsJson
        val msgEntity = MessageEntity(
            id = "m_1",
            chatId = "c1",
            role = "model",
            text = "Here is a Compose button",
            usedMemoryIdsJson = "[\"${m2!!.id}\"]"
        )
        val fsMsg = FirestoreChatMessage(
            id = "m_1",
            role = "model",
            text = "Here is a Compose button",
            usedMemoryIdsJson = msgEntity.usedMemoryIdsJson
        )
        assertEquals("[\"${m2.id}\"]", fsMsg.usedMemoryIdsJson)
    }

    @Test
    fun pause_clearAll_perChatOptOut_andFeatureFlag_workCorrectly() {
        SparkMemoryEngine.addMemory(
            context = null,
            content = "User lives in Mumbai and works as a software engineer",
            category = MemoryCategory.FACT,
            sourceChatId = "c1",
            sourceChatTitle = "Intro",
            allowGuestOverrideForTests = true
        )
        assertEquals(1, SparkMemoryEngine.memories.value.size)

        // 1. Per-chat opt-out ("Don't use memory")
        val optOutSelection = SparkMemoryEngine.selectRelevantMemoriesForPrompt(
            context = null,
            userQuery = "Where do I live?",
            dontUseMemoryForChat = true,
            isGuest = false
        )
        assertTrue(optOutSelection.usedMemories.isEmpty())
        assertTrue(optOutSelection.systemPromptBlock.isBlank())

        // 2. Pause switch
        SparkMemoryEngine.setMemoryPaused(null, true)
        val pausedSelection = SparkMemoryEngine.selectRelevantMemoriesForPrompt(
            context = null,
            userQuery = "Where do I live?",
            dontUseMemoryForChat = false,
            isGuest = false
        )
        assertTrue(pausedSelection.usedMemories.isEmpty())
        SparkMemoryEngine.setMemoryPaused(null, false)

        // 3. Performance & Features flag off -> costs nothing
        UiPrefs.setMemoryAndPersonasEnabled(null, false)
        val flagOffSelection = SparkMemoryEngine.selectRelevantMemoriesForPrompt(
            context = null,
            userQuery = "Where do I live?",
            dontUseMemoryForChat = false,
            isGuest = false
        )
        assertTrue(flagOffSelection.usedMemories.isEmpty())
        assertEquals("", SparkMemoryEngine.buildPersonaSystemPromptBlock(null, "teacher", isGuest = false))
        UiPrefs.setMemoryAndPersonasEnabled(null, true)

        // 4. Clear all
        SparkMemoryEngine.clearAllMemories(null, allowGuestOverrideForTests = true)
        assertTrue(SparkMemoryEngine.memories.value.isEmpty())
    }
}
