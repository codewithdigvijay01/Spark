package com.example.ui.screens.coding

/** Exact, single-line commands are local routes. Only a later explicit confirmation can publish or run Actions. */
internal data class StudioCommand(val verb: String, val argument: String = "") {
    val github get() = verb in setOf("github","repo","apk","fix-build")

    companion object {
        fun parse(text: String): StudioCommand? {
            val line = text.trim()
            if ('\n' in line || '\r' in line || !line.startsWith('/')) return null
            val name = line.substringBefore(' ').drop(1).lowercase()
            val value = line.substringAfter(' ', "").trim()
            return when (name) {
                "github", "fix-build" -> StudioCommand(name).takeIf { value.isEmpty() }
                "android" -> StudioCommand(name, value).takeIf { value.length <= 46 }
                "repo", "apk" -> StudioCommand(name, value).takeIf {
                    value.isEmpty() || value.matches(Regex("[A-Za-z0-9_-]{1,70}"))
                }
                else -> null
            }
        }
    }
}

internal fun Map<String,String>.hasAndroidAppModule() =
    ("settings.gradle.kts" in this || "settings.gradle" in this) &&
        ("app/build.gradle.kts" in this || "app/build.gradle" in this)

internal fun requiresActionsConsent(action: String, buildAfter: Boolean, existingWorkflows: List<String>) =
    action == "build" || buildAfter || existingWorkflows.isNotEmpty()
