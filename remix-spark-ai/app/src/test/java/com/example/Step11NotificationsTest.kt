package com.example

import com.example.data.notifications.InAppNotificationBannerItem
import com.example.data.notifications.NotificationDeliveryMode
import com.example.data.notifications.NotificationSettings
import com.example.data.notifications.PersonalizedTipScheduler
import com.example.data.notifications.SparkNotificationCategory
import com.example.data.notifications.SparkNotificationCenter
import java.util.Calendar
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Step 11 unit tests for notification settings, quiet-hours range math,
 * daily tip scheduling delay, and FIFO foreground banner queueing.
 * (Deferred from immediate execution per user instruction; run during final test batch.)
 */
class Step11NotificationsTest {

    @After
    fun tearDown() {
        SparkNotificationCenter.clearBannerQueue()
    }

    @Test
    fun deliveryModeWireParsingAndCapabilities() {
        assertEquals(
            NotificationDeliveryMode.PUSH_AND_IN_APP,
            NotificationDeliveryMode.fromWireId("push_and_in_app")
        )
        assertEquals(
            NotificationDeliveryMode.IN_APP_ONLY,
            NotificationDeliveryMode.fromWireId("in_app_only")
        )
        assertEquals(
            NotificationDeliveryMode.OFF,
            NotificationDeliveryMode.fromWireId("off")
        )
        assertEquals(
            NotificationDeliveryMode.PUSH_AND_IN_APP,
            NotificationDeliveryMode.fromWireId("unknown_mode")
        )

        assertTrue(NotificationDeliveryMode.PUSH_AND_IN_APP.allowsPush)
        assertTrue(NotificationDeliveryMode.PUSH_AND_IN_APP.allowsInApp)
        assertFalse(NotificationDeliveryMode.IN_APP_ONLY.allowsPush)
        assertTrue(NotificationDeliveryMode.IN_APP_ONLY.allowsInApp)
        assertFalse(NotificationDeliveryMode.OFF.allowsPush)
        assertFalse(NotificationDeliveryMode.OFF.allowsInApp)
    }

    @Test
    fun quietHoursHandlesOvernightAndSameDayWindows() {
        val overnight = NotificationSettings(
            quietHoursEnabled = true,
            quietStartMinute = 22 * 60, // 10:00 PM
            quietEndMinute = 7 * 60     // 7:00 AM
        )
        assertTrue(overnight.isInQuietHours(22 * 60))
        assertTrue(overnight.isInQuietHours(23 * 60 + 45))
        assertTrue(overnight.isInQuietHours(0))
        assertTrue(overnight.isInQuietHours(6 * 60 + 59))
        assertFalse(overnight.isInQuietHours(7 * 60))
        assertFalse(overnight.isInQuietHours(15 * 60))

        val sameDay = NotificationSettings(
            quietHoursEnabled = true,
            quietStartMinute = 13 * 60,
            quietEndMinute = 15 * 60
        )
        assertFalse(sameDay.isInQuietHours(12 * 60 + 59))
        assertTrue(sameDay.isInQuietHours(13 * 60))
        assertTrue(sameDay.isInQuietHours(14 * 60 + 30))
        assertFalse(sameDay.isInQuietHours(15 * 60))

        val disabled = overnight.copy(quietHoursEnabled = false)
        assertFalse(disabled.isInQuietHours(23 * 60))
    }

    @Test
    fun settingsSummaryAndCategoryMutationWork() {
        val defaults = NotificationSettings()
        assertEquals("On", defaults.summaryForSettingsRow())
        assertEquals("Muted", defaults.copy(muteAll = true).summaryForSettingsRow())
        assertEquals("Quiet hours", defaults.copy(quietHoursEnabled = true).summaryForSettingsRow())

        var allOff = defaults
        SparkNotificationCategory.entries.forEach { cat ->
            allOff = allOff.withCategoryMode(cat, NotificationDeliveryMode.OFF)
        }
        assertEquals("Off", allOff.summaryForSettingsRow())
    }

    @Test
    fun formatMinuteOfDayCoversBoundaryTimes() {
        assertEquals("12:00 AM", NotificationSettings.formatMinuteOfDay(0))
        assertEquals("9:05 AM", NotificationSettings.formatMinuteOfDay(9 * 60 + 5))
        assertEquals("12:00 PM", NotificationSettings.formatMinuteOfDay(12 * 60))
        assertEquals("10:30 PM", NotificationSettings.formatMinuteOfDay(22 * 60 + 30))
    }

    @Test
    fun dailyTipSchedulerComputesNextOccurrenceDelay() {
        val now = Calendar.getInstance().apply {
            set(Calendar.YEAR, 2026)
            set(Calendar.MONTH, Calendar.JUNE)
            set(Calendar.DAY_OF_MONTH, 15)
            set(Calendar.HOUR_OF_DAY, 8)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        // Same day 9:00 AM -> 1 hour later
        val sameDayDelay = PersonalizedTipScheduler.computeNextDelayMillis(9 * 60, now)
        assertEquals(60L * 60L * 1000L, sameDayDelay)

        // Past time 7:00 AM -> next day (23 hours later)
        val nextDayDelay = PersonalizedTipScheduler.computeNextDelayMillis(7 * 60, now)
        assertEquals(23L * 60L * 60L * 1000L, nextDayDelay)
    }

    @Test
    fun bannerQueueIsStrictlyFifoAndNeverStacks() {
        SparkNotificationCenter.clearBannerQueue()
        val first = InAppNotificationBannerItem(
            id = "b1",
            category = SparkNotificationCategory.SCHEDULES,
            title = "First",
            body = "Body 1"
        )
        val second = InAppNotificationBannerItem(
            id = "b2",
            category = SparkNotificationCategory.TASKS,
            title = "Second",
            body = "Body 2"
        )

        SparkNotificationCenter.enqueueInAppBanner(first)
        SparkNotificationCenter.enqueueInAppBanner(second)

        assertEquals("b1", SparkNotificationCenter.activeBanner.value?.id)

        // Dismissing a wrong ID does not pop the active banner
        SparkNotificationCenter.dismissActiveBanner("non_matching")
        assertEquals("b1", SparkNotificationCenter.activeBanner.value?.id)

        // Dismissing active banner advances FIFO queue to second
        SparkNotificationCenter.dismissActiveBanner("b1")
        assertEquals("b2", SparkNotificationCenter.activeBanner.value?.id)

        // Dismissing second leaves queue empty
        SparkNotificationCenter.dismissActiveBanner("b2")
        assertNull(SparkNotificationCenter.activeBanner.value)
    }
}
