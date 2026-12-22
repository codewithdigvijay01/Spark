package com.example.data

import com.example.data.memory.SparkMemoryEngine

object SparkAIOrchestrator {

    /**
     * Enhances system instructions with Neural Memory and structured workspace context.
     */
    fun buildOrchestratedSystemPrompt(
        baseInstruction: String,
        userQuery: String,
        isDeepThinking: Boolean = false,
        isHomeworkOrScience: Boolean = false
    ): String {
        val memoryContext = SparkMemoryEngine.buildPromptContext(userQuery)
        val sb = StringBuilder(baseInstruction)

        if (memoryContext.isNotBlank()) {
            sb.append("\n\n").append(memoryContext)
        }

        if (isDeepThinking) {
            sb.append("\n\n[REASONING MODE ACTIVE]: Provide an in-depth, structured solution. Start with underlying concepts, outline edge cases, and provide verified implementations.")
        }

        if (isHomeworkOrScience) {
            sb.append("\n\n[WORKBENCH MODE ACTIVE]: Break the solution down into distinct numbered steps. Highlight primary formulas in `code` or bold. Provide intuitive conceptual checks.")
        }

        return sb.toString()
    }

    /**
     * Determines whether a query contains slash commands or tool triggers.
     */
    fun parseSlashCommand(input: String): Pair<String?, String> {
        val trimmed = input.trim()
        if (!trimmed.startsWith("/")) return null to trimmed

        val parts = trimmed.split(Regex("""\s+"""), limit = 2)
        val command = parts.firstOrNull()?.lowercase()
        val query = parts.getOrNull(1)?.trim() ?: ""
        return command to query
    }
}
