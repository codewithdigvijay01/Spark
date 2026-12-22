package com.example.data.account

import android.content.Context
import android.content.SharedPreferences
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.time.LocalDate
import java.time.Period
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Coarse age bracket stored and exposed across Spark.
 * Privacy invariant: exact date of birth and exact numeric age are NEVER persisted or logged.
 */
enum class SparkAgeGroup(
    val wireKey: String,
    val displayLabel: String,
    val shortLabel: String
) {
    UNVERIFIED("unverified", "Unverified", "Unverified"),
    CHILD_UNDER_13("child_under_13", "Child under 13", "Child under 13"),
    TEEN_13_17("teen_13_17", "Teen 13–17", "Teen"),
    ADULT_18_PLUS("adult_18_plus", "Adult 18+", "Adult");

    val isVerified: Boolean
        get() = this != UNVERIFIED

    val isUnder13: Boolean
        get() = this == CHILD_UNDER_13

    val isMinor: Boolean
        get() = this == CHILD_UNDER_13 || this == TEEN_13_17

    companion object {
        fun fromWireKey(raw: String?): SparkAgeGroup {
            if (raw.isNullOrBlank()) return UNVERIFIED
            return entries.firstOrNull { it.wireKey.equals(raw.trim(), ignoreCase = true) }
                ?: UNVERIFIED
        }

        fun classifyYears(years: Int): SparkAgeGroup {
            return when {
                years < 13 -> CHILD_UNDER_13
                years in 13..17 -> TEEN_13_17
                else -> ADULT_18_PLUS
            }
        }
    }
}

enum class AgeVerificationSource(val wireKey: String, val label: String) {
    NONE("none", ""),
    GOOGLE("google", "Verified by Google account"),
    SELF("self", "Self-declared");

    companion object {
        fun fromWireKey(raw: String?): AgeVerificationSource {
            if (raw.isNullOrBlank()) return NONE
            return entries.firstOrNull { it.wireKey.equals(raw.trim(), ignoreCase = true) } ?: NONE
        }
    }
}

/**
 * Public age-group state exposed by [AgeGroupProvider] for Safety (Step 13) and AI context (Step 12).
 * Contains zero DOB fields (no day, month, year, or exact numeric age).
 */
data class AgeVerificationState(
    val ownerUid: String = GUEST_OWNER_KEY,
    val ageGroup: SparkAgeGroup = SparkAgeGroup.UNVERIFIED,
    val source: AgeVerificationSource = AgeVerificationSource.NONE,
    val verifiedAt: Long = 0L
) {
    val isUnder13Blocked: Boolean
        get() = ageGroup == SparkAgeGroup.CHILD_UNDER_13

    val isTeenMode: Boolean
        get() = ageGroup == SparkAgeGroup.TEEN_13_17

    companion object {
        const val GUEST_OWNER_KEY = "guest_local"
    }
}

/**
 * Single source-of-truth provider for user [SparkAgeGroup] and [AgeVerificationState].
 * Step 12 (AI context) and Step 13 (Safety) read directly from [AgeGroupProvider.ageGroup] / [AgeGroupProvider.state].
 *
 * Strictly stores ONLY (ageGroup, source, verifiedAt) per UID — NEVER exact DOB or birth year/month/day.
 */
object AgeGroupProvider {
    private const val PREFS_NAME = "spark_age_group_provider_v1"
    private const val KEY_GROUP_PREFIX = "age_group_"
    private const val KEY_SOURCE_PREFIX = "age_source_"
    private const val KEY_VERIFIED_AT_PREFIX = "age_verified_at_"


    private val _state = MutableStateFlow(AgeVerificationState())
    val state: StateFlow<AgeVerificationState> = _state.asStateFlow()

    private val _ageGroup = MutableStateFlow(SparkAgeGroup.UNVERIFIED)
    val ageGroup: StateFlow<SparkAgeGroup> = _ageGroup.asStateFlow()

    private val _blocked = MutableStateFlow(false)
    val isUnder13Blocked: StateFlow<Boolean> = _blocked.asStateFlow()

    // Publish the restrictive state before any observer can act on a new account.
    // Release it only after both views reflect the newly loaded account.
    @Synchronized
    private fun publish(next: AgeVerificationState) {
        if (next.isUnder13Blocked) _blocked.value = true
        _state.value = next
        _ageGroup.value = next.ageGroup
        _blocked.value = next.isUnder13Blocked
    }

    private fun resolveActiveUid(): String {
        return try {
            val user = Firebase.auth.currentUser
            if (user != null && !user.isAnonymous && user.uid.isNotBlank()) {
                user.uid
            } else {
                AgeVerificationState.GUEST_OWNER_KEY
            }
        } catch (_: Exception) {
            AgeVerificationState.GUEST_OWNER_KEY
        }
    }

    private fun prefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    /**
     * Loads coarse age group metadata for the current signed-in UID (or guest).
     */
    fun refreshForCurrentUser(context: Context, overrideUid: String? = null): AgeVerificationState {
        val uid = overrideUid?.takeIf { it.isNotBlank() } ?: resolveActiveUid()
        val p = prefs(context)
        val group = SparkAgeGroup.fromWireKey(p.getString("$KEY_GROUP_PREFIX$uid", null))
        val source = if (group == SparkAgeGroup.UNVERIFIED) {
            AgeVerificationSource.NONE
        } else {
            AgeVerificationSource.fromWireKey(p.getString("$KEY_SOURCE_PREFIX$uid", null))
        }
        val verifiedAt = if (group == SparkAgeGroup.UNVERIFIED) {
            0L
        } else {
            p.getLong("$KEY_VERIFIED_AT_PREFIX$uid", 0L)
        }
        val next = AgeVerificationState(
            ownerUid = uid,
            ageGroup = group,
            source = source,
            verifiedAt = verifiedAt
        )
        publish(next)
        return next
    }

    /**
     * Computes coarse [SparkAgeGroup] purely on-device from an exact Google birthday (or fallback month/year).
     * Returns [SparkAgeGroup.UNVERIFIED] if inputs are implausible/incomplete.
     * Caller MUST immediately discard all DOB components after obtaining the returned group.
     */
    fun classifyBirthdayOnDevice(
        year: Int,
        month: Int,
        day: Int? = null,
        today: LocalDate = LocalDate.now()
    ): SparkAgeGroup {
        if (year !in 1900..today.year || month !in 1..12) {
            return SparkAgeGroup.UNVERIFIED
        }
        val maxDayInMonth = runCatching { LocalDate.of(year, month, 1).lengthOfMonth() }.getOrElse { 28 }
        val resolvedDay = (day ?: 1).coerceIn(1, maxDayInMonth)
        val birthDate = runCatching { LocalDate.of(year, month, resolvedDay) }.getOrNull()
            ?: return SparkAgeGroup.UNVERIFIED
        if (birthDate.isAfter(today)) {
            return SparkAgeGroup.UNVERIFIED
        }
        val years = Period.between(birthDate, today).years.coerceAtLeast(0)
        return SparkAgeGroup.classifyYears(years)
    }

    /**
     * Records verified coarse age bracket locally per UID without storing any DOB.
     */
    fun setVerifiedAgeGroup(
        context: Context,
        ageGroup: SparkAgeGroup,
        source: AgeVerificationSource,
        verifiedAt: Long = System.currentTimeMillis(),
        overrideUid: String? = null
    ): AgeVerificationState {
        if (ageGroup == SparkAgeGroup.UNVERIFIED) {
            return clearForUid(context, overrideUid)
        }
        val uid = overrideUid?.takeIf { it.isNotBlank() } ?: resolveActiveUid()
        val effectiveSource = if (source == AgeVerificationSource.NONE) AgeVerificationSource.SELF else source
        val effectiveTs = verifiedAt.coerceAtLeast(1L)

        prefs(context).edit()
            .putString("$KEY_GROUP_PREFIX$uid", ageGroup.wireKey)
            .putString("$KEY_SOURCE_PREFIX$uid", effectiveSource.wireKey)
            .putLong("$KEY_VERIFIED_AT_PREFIX$uid", effectiveTs)
            .apply()

        val next = AgeVerificationState(
            ownerUid = uid,
            ageGroup = ageGroup,
            source = effectiveSource,
            verifiedAt = effectiveTs
        )
        publish(next)
        return next
    }

    /**
     * Hydrates local state from Firestore `/users/{uid}` fields (`ageGroup`, `ageSource`, `ageVerifiedAt`).
     */
    fun applyCloudAgeMetadata(
        context: Context,
        uid: String,
        ageGroupWire: String?,
        ageSourceWire: String?,
        ageVerifiedAt: Long?
    ): AgeVerificationState {
        if (uid.isBlank()) return _state.value
        val parsedGroup = SparkAgeGroup.fromWireKey(ageGroupWire)
        if (parsedGroup == SparkAgeGroup.UNVERIFIED) {
            // Do not overwrite an already verified local state if cloud hasn't backfilled yet unless explicit clear
            return if (_state.value.ownerUid == uid && _state.value.ageGroup.isVerified) {
                _state.value
            } else {
                refreshForCurrentUser(context, uid)
            }
        }
        val parsedSource = AgeVerificationSource.fromWireKey(ageSourceWire)
        val ts = (ageVerifiedAt ?: 0L).takeIf { it > 0L } ?: System.currentTimeMillis()
        return setVerifiedAgeGroup(
            context = context,
            ageGroup = parsedGroup,
            source = if (parsedSource == AgeVerificationSource.NONE) AgeVerificationSource.SELF else parsedSource,
            verifiedAt = ts,
            overrideUid = uid
        )
    }

    fun clearForUid(context: Context, overrideUid: String? = null): AgeVerificationState {
        val uid = overrideUid?.takeIf { it.isNotBlank() } ?: resolveActiveUid()
        prefs(context).edit()
            .remove("$KEY_GROUP_PREFIX$uid")
            .remove("$KEY_SOURCE_PREFIX$uid")
            .remove("$KEY_VERIFIED_AT_PREFIX$uid")
            .apply()
        val cleared = AgeVerificationState(ownerUid = uid)
        if (_state.value.ownerUid == uid) {
            publish(cleared)
        }
        return cleared
    }
}
