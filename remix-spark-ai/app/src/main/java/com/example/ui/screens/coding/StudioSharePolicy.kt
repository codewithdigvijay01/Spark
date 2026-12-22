package com.example.ui.screens.coding

/** Early device-side screening. The server independently validates every input and tool output. */
private val studioSensitive = listOf(
    Regex("""-----BEGIN [^\n-]*PRIVATE KEY-----""", RegexOption.IGNORE_CASE),
    Regex("""(?:sk-(?:or-v1-|proj-)?|AIza|gh[pousr]_|github_pat_|xox[baprs]-|ya29\.|AKIA|ASIA|glpat-|npm_)[A-Za-z0-9._-]{12,}"""),
    Regex("""(?i)(?:Bearer\s+|eyJ[A-Za-z0-9_-]{5,}\.)[\w.+/=-]{8,}"""),
    Regex("""(?i)(?:password|api[_-]?key|client[_-]?secret|access[_-]?token|refresh[_-]?token|private[_-]?key)["']?\s*[:=]\s*["'][^"'\r\n]{4,}"""),
    Regex("""[\w.+-]{1,80}@[\w.-]{1,250}\.[a-zA-Z]{2,24}""")
)

internal fun screenStudioText(value: String) {
    if (studioSensitive.any { it.containsMatchIn(value) }) {
        throw StudioInputError("Remove credentials and personal information before sharing this project.")
    }
}
