package com.example.data.family

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class InviteMethod(val firestoreKey: String, val label: String) {
    EMAIL("email", "Email"),
    PHONE("phone", "Phone");

    companion object {
        fun fromKey(key: String?): InviteMethod =
            entries.firstOrNull { it.firestoreKey.equals(key, ignoreCase = true) } ?: EMAIL
    }
}

/**
 * Relationship of the *invitee* relative to the *sender*:
 * - [MY_PARENT_OR_GUARDIAN] ("parent"): Sender is the child; invitee will become the supervising parent/guardian.
 * - [MY_CHILD] ("child"): Sender is the parent/guardian; invitee will become the supervised child.
 */
enum class FamilyInviteRelation(
    val firestoreKey: String,
    val title: String,
    val subtitle: String,
    val permissionSummary: String
) {
    MY_PARENT_OR_GUARDIAN(
        firestoreKey = "parent",
        title = "My parent or guardian",
        subtitle = "Invite a parent or guardian to manage supervision for your account",
        permissionSummary = "They will be able to set daily time limits, quiet hours, feature permissions, and content safety for your account. Your chats remain private."
    ),
    MY_CHILD(
        firestoreKey = "child",
        title = "My child",
        subtitle = "Invite your child's account to manage their Spark safety and time settings",
        permissionSummary = "Once accepted, you can configure daily usage limits, quiet hours, feature access, and content safety from your Parent Dashboard."
    );

    companion object {
        fun fromKey(key: String?): FamilyInviteRelation =
            entries.firstOrNull { it.firestoreKey.equals(key, ignoreCase = true) }
                ?: MY_CHILD
    }
}

enum class FamilyInviteStatus(val firestoreKey: String, val badgeLabel: String) {
    PENDING("pending", "Pending"),
    ACCEPTED("accepted", "Active"),
    DECLINED("declined", "Declined"),
    EXPIRED("expired", "Expired"),
    CANCELLED("cancelled", "Cancelled");

    companion object {
        fun fromKey(key: String?): FamilyInviteStatus =
            entries.firstOrNull { it.firestoreKey.equals(key, ignoreCase = true) } ?: PENDING
    }
}

enum class ContentSafetyLevel(
    val firestoreKey: String,
    val title: String,
    val description: String
) {
    STANDARD(
        firestoreKey = "standard",
        title = "Standard",
        description = "Balanced safety thresholds suitable for general audiences."
    ),
    STRICT(
        firestoreKey = "strict",
        title = "Strict",
        description = "Applies stricter safety filtering across responses, study tools, and prompts."
    );

    companion object {
        fun fromKey(key: String?): ContentSafetyLevel =
            entries.firstOrNull { it.firestoreKey.equals(key, ignoreCase = true) } ?: STANDARD
    }
}

data class FamilyInviteItem(
    val inviteId: String,
    val fromUid: String,
    val fromName: String,
    val fromEmail: String = "",
    val inviteMethod: InviteMethod = InviteMethod.EMAIL,
    val toEmail: String = "",
    val phoneHash: String = "",
    val relation: FamilyInviteRelation = FamilyInviteRelation.MY_CHILD,
    val status: FamilyInviteStatus = FamilyInviteStatus.PENDING,
    val code: String = "",
    val acceptedByUid: String = "",
    val acceptedByName: String = "",
    val createdAt: Long = 0L,
    val expiresAt: Long = 0L,
    val updatedAt: Long = 0L
) {
    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean =
        expiresAt in 1 until nowMs || status == FamilyInviteStatus.EXPIRED

    fun effectiveStatus(nowMs: Long = System.currentTimeMillis()): FamilyInviteStatus =
        if (status == FamilyInviteStatus.PENDING && isExpired(nowMs)) FamilyInviteStatus.EXPIRED else status
}

data class FamilyLinkItem(
    val linkId: String,
    val parentUid: String,
    val parentName: String,
    val parentEmail: String = "",
    val childUid: String,
    val childName: String,
    val childEmail: String = "",
    val status: String = "active",
    val inviteId: String = "",
    val unlinkedByUid: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
) {
    val isActive: Boolean get() = status.equals("active", ignoreCase = true)

    fun roleForViewer(viewerUid: String): String =
        if (viewerUid == parentUid) "Child" else "Parent / Guardian"

    fun otherMemberName(viewerUid: String): String =
        if (viewerUid == parentUid) childName else parentName

    fun otherMemberEmail(viewerUid: String): String =
        if (viewerUid == parentUid) childEmail else parentEmail

    fun otherMemberUid(viewerUid: String): String =
        if (viewerUid == parentUid) childUid else parentUid
}

data class ParentalRestrictionConfig(
    val childUid: String,
    val parentUid: String,
    val parentName: String,
    val dailyLimitEnabled: Boolean = false,
    val dailyLimitMinutes: Int = 90,
    val quietHoursEnabled: Boolean = false,
    val quietStartMinuteOfDay: Int = 21 * 60, // 9:00 PM
    val quietEndMinuteOfDay: Int = 7 * 60,    // 7:00 AM
    val quietDaysMask: Int = ALL_DAYS_MASK,   // Mon..Sun bitmask (bit 0 = Mon .. bit 6 = Sun)
    val timezoneId: String = ZoneId.systemDefault().id,
    val imageGenAllowed: Boolean = true,
    val webSearchAllowed: Boolean = true,
    val pluginsAllowed: Boolean = true,
    val phoneControlAllowed: Boolean = true,
    val voiceAllowed: Boolean = true,
    val contentSafetyMode: ContentSafetyLevel = ContentSafetyLevel.STRICT,
    val updatedAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val ALL_DAYS_MASK = 0b1111111 // 127 (Mon..Sun)
        const val WEEKDAYS_MASK = 0b0011111 // 31 (Mon..Fri)

        fun defaultForChild(
            childUid: String,
            parentUid: String,
            parentName: String,
            nowMs: Long = System.currentTimeMillis()
        ): ParentalRestrictionConfig = ParentalRestrictionConfig(
            childUid = childUid,
            parentUid = parentUid,
            parentName = parentName.ifBlank { "Parent / Guardian" },
            dailyLimitEnabled = false,
            dailyLimitMinutes = 90,
            quietHoursEnabled = false,
            quietStartMinuteOfDay = 21 * 60,
            quietEndMinuteOfDay = 7 * 60,
            quietDaysMask = ALL_DAYS_MASK,
            timezoneId = runCatching { ZoneId.systemDefault().id }.getOrDefault("UTC"),
            imageGenAllowed = true,
            webSearchAllowed = true,
            pluginsAllowed = true,
            phoneControlAllowed = true,
            voiceAllowed = true,
            contentSafetyMode = ContentSafetyLevel.STRICT,
            updatedAt = nowMs
        )

        fun isDayEnabledInMask(mask: Int, dayOfWeek: DayOfWeek): Boolean {
            val bitIndex = dayOfWeek.value - 1 // MONDAY = 0 .. SUNDAY = 6
            return (mask and (1 shl bitIndex)) != 0
        }

        fun toggleDayInMask(mask: Int, dayOfWeek: DayOfWeek): Int {
            val bitIndex = dayOfWeek.value - 1
            val next = mask xor (1 shl bitIndex)
            return if (next == 0) (1 shl bitIndex) else next
        }

        fun formatMinuteOfDay(minuteOfDay: Int): String {
            val safe = minuteOfDay.coerceIn(0, 1439)
            val time = LocalTime.of(safe / 60, safe % 60)
            return time.format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))
        }
    }

    /**
     * Checks whether current time (in the configured or local timezone) falls inside Quiet Hours.
     */
    fun isCurrentlyInQuietHours(nowInstant: Instant = Instant.now()): Boolean {
        if (!quietHoursEnabled || quietDaysMask == 0) return false
        val zone = runCatching { ZoneId.of(timezoneId) }.getOrElse { ZoneId.systemDefault() }
        val zonedNow = ZonedDateTime.ofInstant(nowInstant, zone)
        val currentMinute = zonedNow.hour * 60 + zonedNow.minute
        val todayDow = zonedNow.dayOfWeek
        val yesterdayDow = todayDow.minus(1)

        val start = quietStartMinuteOfDay.coerceIn(0, 1439)
        val end = quietEndMinuteOfDay.coerceIn(0, 1439)

        return if (start == end) {
            isDayEnabledInMask(quietDaysMask, todayDow)
        } else if (start < end) {
            // Same-day window (e.g. 13:00 to 16:00)
            isDayEnabledInMask(quietDaysMask, todayDow) && currentMinute in start until end
        } else {
            // Overnight window (e.g. 21:00 to 07:00)
            val inEveningPart = currentMinute >= start && isDayEnabledInMask(quietDaysMask, todayDow)
            val inMorningPart = currentMinute < end && isDayEnabledInMask(quietDaysMask, yesterdayDow)
            inEveningPart || inMorningPart
        }
    }

    fun formattedQuietHoursRange(): String =
        "${formatMinuteOfDay(quietStartMinuteOfDay)} – ${formatMinuteOfDay(quietEndMinuteOfDay)}"

    fun formattedEndTime(): String = formatMinuteOfDay(quietEndMinuteOfDay)
}

data class ChildDailyUsageSummary(
    val childUid: String,
    val parentUid: String,
    val dayEpoch: Long = LocalDate.now().toEpochDay(),
    val dateLabel: String = LocalDate.now().toString(),
    val usedMinutesToday: Int = 0,
    val weeklyMinutesMap: Map<String, Int> = emptyMap(),
    val updatedAt: Long = 0L
)

sealed class ParentalAppGateState {
    data object Allowed : ParentalAppGateState()

    data class QuietHoursActive(
        val parentName: String,
        val endTimeFormatted: String,
        val quietRangeFormatted: String
    ) : ParentalAppGateState() {
        val message: String
            get() = "Spark is resting. Your available usage time starts again at $endTimeFormatted."
    }

    data class DailyLimitReached(
        val parentName: String,
        val dailyLimitMinutes: Int,
        val usedMinutesToday: Int
    ) : ParentalAppGateState() {
        val message: String
            get() = "Your daily Spark time is complete. You can use Spark again when your daily limit resets."
    }
}

data class FamilyOverviewState(
    val currentUid: String? = null,
    val currentUserEmail: String? = null,
    val currentUserName: String = "",
    val isSupervisedChild: Boolean = false,
    val activeParentLink: FamilyLinkItem? = null,
    val activeChildRestrictions: ParentalRestrictionConfig? = null,
    val linkedChildren: List<FamilyLinkItem> = emptyList(),
    val incomingPendingInvites: List<FamilyInviteItem> = emptyList(),
    val outgoingPendingInvites: List<FamilyInviteItem> = emptyList(),
    val childRestrictionsByUid: Map<String, ParentalRestrictionConfig> = emptyMap(),
    val childUsageByUid: Map<String, ChildDailyUsageSummary> = emptyMap(),
    val usedMinutesTodaySelf: Int = 0,
    val appGateState: ParentalAppGateState = ParentalAppGateState.Allowed,
    val isLoading: Boolean = false,
    val lastSyncAtMs: Long = 0L
) {
    val managedByParentName: String?
        get() = if (isSupervisedChild) {
            activeChildRestrictions?.parentName?.takeIf { it.isNotBlank() }
                ?: activeParentLink?.parentName?.takeIf { it.isNotBlank() }
                ?: "Parent / Guardian"
        } else {
            null
        }

    val remainingDailyMinutesSelf: Int?
        get() {
            val rules = activeChildRestrictions ?: return null
            if (!isSupervisedChild || !rules.dailyLimitEnabled) return null
            return (rules.dailyLimitMinutes - usedMinutesTodaySelf).coerceAtLeast(0)
        }
}
