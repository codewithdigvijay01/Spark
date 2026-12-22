package com.example.data.account

import android.content.Context
import com.example.util.SparkAppLanguage
import com.example.util.SparkLocaleManager
import com.example.util.UiPrefs
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.util.Locale

/**
 * Step 12: Structured owner profile injected into the AI system prompt on every request.
 *
 * Privacy invariants:
 * - Includes ONLY name, nickname, app language, coarse age group, country (NEVER city),
 *   and exact age ONLY when the user explicitly toggles "Share exact age with Spark" ON.
 * - Never contains or logs exact date of birth or street/city location.
 */
data class OwnerContext(
    val name: String,
    val nickname: String,
    val language: SparkAppLanguage,
    val ageGroup: SparkAgeGroup,
    val country: String,
    val shareExactAge: Boolean,
    val exactAgeYears: Int?
) {
    val preferredGreetingName: String
        get() = nickname.trim().ifBlank {
            name.trim().substringBefore(" ").ifBlank { "" }
        }

    val effectiveSharedExactAge: Int?
        get() = if (shareExactAge && exactAgeYears != null && exactAgeYears in 13..120) {
            exactAgeYears
        } else {
            null
        }

    val requiresTeenSafeguards: Boolean
        get() = ageGroup == SparkAgeGroup.CHILD_UNDER_13 || ageGroup == SparkAgeGroup.TEEN_13_17
}

object OwnerContextProvider {

    fun build(context: Context): OwnerContext {
        val appCtx = context.applicationContext ?: context
        UiPrefs.init(appCtx)
        val uiPrefs = UiPrefs.stateFlow.value
        val ageState = AgeGroupProvider.state.value.let { current ->
            if (current.ageGroup == SparkAgeGroup.UNVERIFIED) {
                AgeGroupProvider.refreshForCurrentUser(appCtx)
            } else {
                current
            }
        }
        val firebaseUser = try {
            Firebase.auth.currentUser
        } catch (_: Exception) {
            null
        }
        val resolvedName = uiPrefs.displayNameOverride.trim().ifBlank {
            firebaseUser?.takeIf { !it.isAnonymous }?.displayName?.trim().orEmpty()
        }
        val resolvedNickname = uiPrefs.nickname.trim()
        val language = SparkLocaleManager.languageFlow.value
        val country = resolveCountryOnly()

        return OwnerContext(
            name = resolvedName,
            nickname = resolvedNickname,
            language = language,
            ageGroup = ageState.ageGroup,
            country = country,
            shareExactAge = uiPrefs.shareExactAge,
            exactAgeYears = if (uiPrefs.shareExactAge) uiPrefs.exactAgeYears else null
        )
    }

    /**
     * Resolves country name ONLY (never city, state, or GPS coordinates).
     */
    fun resolveCountryOnly(): String {
        val defaultLocale = Locale.getDefault()
        val iso = defaultLocale.country.trim()
        if (iso.isBlank()) return ""
        val display = Locale("", iso).getDisplayCountry(Locale.ENGLISH).trim()
        return display.ifBlank { iso.uppercase(Locale.US) }
    }

    /**
     * Builds the system-prompt block injected on EVERY Gemini request.
     * Supports accurate English and Hindi answers for "what's my name?" and "how old am I?".
     */
    fun buildSystemPromptBlock(owner: OwnerContext): String = buildString {
        appendLine("[SPARK OWNER CONTEXT]")
        if (owner.name.isNotBlank()) {
            appendLine("- Owner Name: ${owner.name}")
        } else {
            appendLine("- Owner Name: Not set (guest/unspecified)")
        }
        if (owner.nickname.isNotBlank()) {
            appendLine("- Preferred Nickname: ${owner.nickname} (use only when asked for their name or genuinely relevant; never open replies with the user's name or a pet greeting)")
        }
        appendLine("- Preferred App Language: ${owner.language.englishName} (${owner.language.tag})")
        appendLine("- Age Group: ${owner.ageGroup.displayLabel}")
        val sharedAge = owner.effectiveSharedExactAge
        if (sharedAge != null) {
            appendLine("- Exact Age (explicitly shared by user): $sharedAge years old")
        } else {
            appendLine("- Exact Age: NOT shared (user has \"Share exact age with Spark\" turned OFF). NEVER invent or guess an exact numeric age. If asked \"how old am I?\" / \"मेरी उम्र कितनी है?\", state only their verified age group (${owner.ageGroup.displayLabel}) if verified, or clearly explain that exact age sharing is turned off in Settings → General → Share exact age with Spark.")
        }
        if (owner.country.isNotBlank()) {
            appendLine("- Country: ${owner.country} (country-level only; never claim to know the user's city from this profile)")
        }
        if (owner.requiresTeenSafeguards) {
            appendLine("- TEEN SAFEGUARDS ACTIVE (LOCKED): Keep every response strictly age-appropriate for a minor (${owner.ageGroup.displayLabel}). Refuse mature, sexually explicit, graphic violence, self-harm encouragement, or dangerous instructions calmly and safely.")
        }
        appendLine("- NAME & AGE QUERY RULE: If the user asks \"what's my name?\" or \"मेरा नाम क्या है?\", answer directly using their Owner Name and/or Preferred Nickname above in the user's language (English or Hindi). Never claim you don't know their name if Owner Name or Nickname is provided above.")
        append("[/SPARK OWNER CONTEXT]")
    }

    /**
     * Read-only display pairs for the "What Spark knows about you" row/sheet in General settings.
     */
    fun buildReadOnlySummaryRows(owner: OwnerContext, isHindi: Boolean): List<Pair<String, String>> {
        val notSet = if (isHindi) "सेट नहीं है" else "Not set"
        val exactAgeValue = when {
            owner.effectiveSharedExactAge != null -> {
                if (isHindi) "${owner.effectiveSharedExactAge} वर्ष (साझा किया गया)"
                else "${owner.effectiveSharedExactAge} years (Shared)"
            }
            owner.shareExactAge -> if (isHindi) "चालू — आयु दर्ज करें" else "On — enter age"
            else -> if (isHindi) "साझा नहीं किया गया (बंद)" else "Not shared (Off)"
        }
        return listOf(
            (if (isHindi) "नाम" else "Name") to owner.name.ifBlank { notSet },
            (if (isHindi) "उपनाम (Nickname)" else "Nickname") to owner.nickname.ifBlank { notSet },
            (if (isHindi) "ऐप भाषा" else "App language") to owner.language.nativeLabel,
            (if (isHindi) "आयु वर्ग" else "Age group") to owner.ageGroup.displayLabel,
            (if (isHindi) "सटीक आयु" else "Exact age") to exactAgeValue,
            (if (isHindi) "देश (शहर कभी नहीं)" else "Country (never city)") to owner.country.ifBlank { notSet }
        )
    }
}
