package com.example

import android.content.Context
import android.os.Build
import com.example.data.account.AccountUsageRepository
import com.example.data.account.AgeGroupProvider
import com.example.data.account.AgeVerificationSource
import com.example.data.account.AgeVerificationState
import com.example.data.account.GoogleBirthdayAuthOutcome
import com.example.data.account.GooglePeopleAgeVerifier
import com.example.data.account.SparkAgeGroup
import com.example.ui.screens.settings.SettingsDestination
import com.example.ui.screens.settings.SettingsSearchAction
import com.example.ui.screens.settings.SettingsSearchRegistry
import com.example.util.UiPrefs
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.TIRAMISU])
class Step9AccountSectionTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("spark_age_group_provider_v1", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("spark_account_daily_usage_v1", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("spark_ui_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        GooglePeopleAgeVerifier.customPeopleFetcher = null
        AgeGroupProvider.refreshForCurrentUser(context, AgeVerificationState.GUEST_OWNER_KEY)
    }

    @After
    fun tearDown() {
        GooglePeopleAgeVerifier.customPeopleFetcher = null
    }

    @Test
    fun classifyBirthdayOnDevice_boundariesAreExact() {
        val today = LocalDate.of(2026, 6, 15)

        // 12y 11m 30d -> Child under 13
        assertEquals(
            SparkAgeGroup.CHILD_UNDER_13,
            AgeGroupProvider.classifyBirthdayOnDevice(2013, 6, 16, today)
        )
        // Turns 13 today -> Teen 13-17
        assertEquals(
            SparkAgeGroup.TEEN_13_17,
            AgeGroupProvider.classifyBirthdayOnDevice(2013, 6, 15, today)
        )
        // 17y 11m 30d -> Teen 13-17
        assertEquals(
            SparkAgeGroup.TEEN_13_17,
            AgeGroupProvider.classifyBirthdayOnDevice(2008, 6, 16, today)
        )
        // Turns 18 today -> Adult 18+
        assertEquals(
            SparkAgeGroup.ADULT_18_PLUS,
            AgeGroupProvider.classifyBirthdayOnDevice(2008, 6, 15, today)
        )
        // Future or invalid dates -> Unverified
        assertEquals(
            SparkAgeGroup.UNVERIFIED,
            AgeGroupProvider.classifyBirthdayOnDevice(2028, 1, 1, today)
        )
        assertEquals(
            SparkAgeGroup.UNVERIFIED,
            AgeGroupProvider.classifyBirthdayOnDevice(0, 5, 5, today)
        )
    }

    @Test
    fun ageGroupProvider_persistsOnlyCoarseMetadataAndNeverDob() {
        val state = AgeGroupProvider.setVerifiedAgeGroup(
            context = context,
            ageGroup = SparkAgeGroup.CHILD_UNDER_13,
            source = AgeVerificationSource.GOOGLE,
            verifiedAt = 1_750_000_000_000L,
            overrideUid = "uid_child_1"
        )
        assertEquals(SparkAgeGroup.CHILD_UNDER_13, state.ageGroup)
        assertEquals(AgeVerificationSource.GOOGLE, state.source)
        assertTrue(state.isUnder13Blocked)
        assertTrue(AgeGroupProvider.isUnder13Blocked.value)

        val rawMap = context.getSharedPreferences("spark_age_group_provider_v1", Context.MODE_PRIVATE).all
        assertTrue(rawMap.keys.all {
            it.startsWith("age_group_") || it.startsWith("age_source_") || it.startsWith("age_verified_at_")
        })
        assertFalse(rawMap.keys.any {
            it.contains("dob", ignoreCase = true) ||
                it.contains("birth", ignoreCase = true) ||
                it.contains("year", ignoreCase = true)
        })

        // Switching to guest clears under-13 block if guest isn't under 13
        val guestState = AgeGroupProvider.refreshForCurrentUser(context, AgeVerificationState.GUEST_OWNER_KEY)
        assertEquals(SparkAgeGroup.UNVERIFIED, guestState.ageGroup)
        assertFalse(guestState.isUnder13Blocked)
    }

    @Test
    fun googlePeopleParser_handlesPrimaryBirthdayMissingYearAndErrors() = runBlocking {
        val fixedToday = LocalDate.of(2026, 6, 15)

        val teenJson = """
            {
              "birthdays": [
                {
                  "metadata": { "primary": true, "source": { "type": "ACCOUNT" } },
                  "date": { "year": 2010, "month": 3, "day": 10 }
                }
              ]
            }
        """.trimIndent()
        val verified = GooglePeopleAgeVerifier.parseBirthdayAndClassify(teenJson, fixedToday)
        assertEquals(GoogleBirthdayAuthOutcome.Verified(SparkAgeGroup.TEEN_13_17), verified)

        // Yearless birthday must return MissingBirthday (never fake verified)
        val yearlessJson = """
            {
              "birthdays": [
                {
                  "metadata": { "primary": true, "source": { "type": "ACCOUNT" } },
                  "date": { "month": 4, "day": 21 }
                }
              ]
            }
        """.trimIndent()
        val yearless = GooglePeopleAgeVerifier.parseBirthdayAndClassify(yearlessJson, fixedToday)
        assertTrue(yearless is GoogleBirthdayAuthOutcome.MissingBirthday)

        // Empty birthdays array -> MissingBirthday
        val emptyJson = """{ "birthdays": [] }"""
        val empty = GooglePeopleAgeVerifier.parseBirthdayAndClassify(emptyJson, fixedToday)
        assertTrue(empty is GoogleBirthdayAuthOutcome.MissingBirthday)

        // HTTP 403 -> Failed
        GooglePeopleAgeVerifier.customPeopleFetcher = {
            403 to """{"error":{"message":"People API has not been used"}}"""
        }
        val forbidden = GooglePeopleAgeVerifier.fetchAndClassifyPeopleBirthday("tok", fixedToday)
        assertTrue(forbidden is GoogleBirthdayAuthOutcome.Failed)
    }

    @Test
    fun accountUsageRepository_tracksCountersAndResetsAtMidnight() = runBlocking {
        val day1 = 20_500L
        val day2 = 20_501L
        val uid = "usage_test_uid"

        AccountUsageRepository.recordUserMessageSent(context, overrideUid = uid, todayDay = day1)
        AccountUsageRepository.recordUserMessageSent(context, overrideUid = uid, todayDay = day1)
        AccountUsageRepository.recordImageGenerated(context, overrideUid = uid, todayDay = day1)
        AccountUsageRepository.recordPluginAction(context, overrideUid = uid, todayDay = day1)
        AccountUsageRepository.recordVoiceElapsedMs(context, elapsedMs = 125_000L, overrideUid = uid, todayDay = day1)

        val prefs = context.getSharedPreferences("spark_account_daily_usage_v1", Context.MODE_PRIVATE)
        assertEquals(2, prefs.getInt("msg_count_$uid", 0))
        assertEquals(1, prefs.getInt("img_count_$uid", 0))
        assertEquals(1, prefs.getInt("plugin_count_$uid", 0))
        assertEquals(125_000L, prefs.getLong("voice_ms_$uid", 0L))

        // Next calendar day triggers automatic midnight reset
        AccountUsageRepository.recordUserMessageSent(context, overrideUid = uid, todayDay = day2)
        assertEquals(1, prefs.getInt("msg_count_$uid", 0))
        assertEquals(0, prefs.getInt("img_count_$uid", 0))
        assertEquals(0, prefs.getInt("plugin_count_$uid", 0))
        assertEquals(0L, prefs.getLong("voice_ms_$uid", 0L))
    }

    @Test
    fun uiPrefs_purgesLegacyExactAgePreferenceAndSearchRoutesToAgeDestination() {
        val prefs = context.getSharedPreferences("spark_ui_prefs", Context.MODE_PRIVATE)
        prefs.edit().putString("user_age", "19").commit()
        UiPrefs.init(context)
        assertFalse(prefs.contains("user_age"))
        UiPrefs.setUserAge(context, "21")
        assertFalse(prefs.contains("user_age"))
        assertEquals("", UiPrefs.stateFlow.value.userAge)

        val ageResults = SettingsSearchRegistry.search("birthday")
        assertTrue(ageResults.any {
            it.destination == SettingsDestination.ACCOUNT_AGE &&
                it.action == SettingsSearchAction.OPEN_DESTINATION
        })
    }
}
