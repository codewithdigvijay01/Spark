package com.example.data.notifications

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.memory.SparkMemoryEngine
import com.example.util.UiPrefs
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * Schedules a single daily AI-written personalized tip via WorkManager at the user's chosen time.
 * Automatically cancels when muted or Personalized Tips is Off.
 */
object PersonalizedTipScheduler {
    const val UNIQUE_WORK_NAME = "spark_daily_personalized_tip_v1"
    private const val TAG = "PersonalizedTipSched"

    fun computeNextDelayMillis(
        dailyTipMinute: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): Long {
        val clamped = dailyTipMinute.coerceIn(0, 1439)
        val targetHour = clamped / 60
        val targetMin = clamped % 60

        val nowCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val nextCal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, targetHour)
            set(Calendar.MINUTE, targetMin)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= nowCal.timeInMillis + 30_000L) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return (nextCal.timeInMillis - nowCal.timeInMillis).coerceAtLeast(60_000L)
    }

    fun syncSchedule(
        context: Context,
        settings: NotificationSettings = NotificationPreferencesRepository.currentSettings(context)
    ) {
        val appCtx = context.applicationContext ?: context
        val wm = try {
            WorkManager.getInstance(appCtx)
        } catch (e: Exception) {
            Log.w(TAG, "WorkManager unavailable: ${e.message}")
            return
        }

        val shouldSchedule = !settings.muteAll &&
            settings.personalizedTips != NotificationDeliveryMode.OFF

        if (!shouldSchedule) {
            wm.cancelUniqueWork(UNIQUE_WORK_NAME)
            return
        }

        val delayMs = computeNextDelayMillis(settings.dailyTipMinute)
        val request = OneTimeWorkRequestBuilder<PersonalizedTipWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()

        wm.enqueueUniqueWork(
            UNIQUE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }
}

/**
 * WorkManager worker that writes ONE short personalized daily tip grounded in active Spark Memories
 * using Firebase AI Logic (Gemini). Strictly skipped when Spark Memory is turned off.
 */
class PersonalizedTipWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        UiPrefs.init(ctx)
        val settings = NotificationPreferencesRepository.currentSettings(ctx)

        // Always reschedule tomorrow's slot at the end if still enabled
        try {
            if (settings.muteAll || settings.personalizedTips == NotificationDeliveryMode.OFF) {
                return Result.success()
            }

            // Strictly skip when Spark Memory is turned off
            if (!UiPrefs.stateFlow.value.memoryEnabled) {
                Log.d(TAG, "Skipping daily personalized tip because Spark Memory is off.")
                return Result.success()
            }

            SparkMemoryEngine.init(ctx)
            val activeMemories = SparkMemoryEngine.memories.value
                .filter { it.isActive && !SparkMemoryEngine.isSensitiveMemoryTopic(it.content) }
                .take(6)

            if (activeMemories.isEmpty()) {
                Log.d(TAG, "Skipping daily personalized tip because no active memories exist.")
                return Result.success()
            }

            val tipText = generateShortPersonalizedTip(activeMemories.map { it.content })
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: return Result.success()

            val encodedPrompt = Uri.encode("Tell me more about today's tip: $tipText")
            SparkNotificationCenter.dispatch(
                context = ctx,
                category = SparkNotificationCategory.PERSONALIZED_TIPS,
                eventKey = "daily_tip_${System.currentTimeMillis() / 86_400_000L}",
                title = "Today's Spark tip",
                body = tipText,
                deepLinkUri = "spark://notifications/tip?prompt=$encodedPrompt",
                extraActionLabel = "Explore in Spark"
            )
            return Result.success()
        } catch (e: Exception) {
            Log.w(TAG, "PersonalizedTipWorker error: ${e.message}")
            return Result.success()
        } finally {
            PersonalizedTipScheduler.syncSchedule(ctx, settings)
        }
    }

    private suspend fun generateShortPersonalizedTip(memoryFacts: List<String>): String? {
        val memoryLines = memoryFacts.joinToString(separator = "\n") { "- ${it.take(120)}" }
        val prompt = """
            Write ONE short, friendly, actionable daily tip (1 sentence, under 125 characters, no quotes, no hashtags, no markdown) personalized to the user's interests below:
            $memoryLines
        """.trimIndent()

        return try {
            val model = Firebase.ai.generativeModel(modelName = "gemini-2.5-flash")
            val response = model.generateContent(prompt)
            response.text
                ?.replace("\n", " ")
                ?.replace(Regex("\\s+"), " ")
                ?.trim()
                ?.removeSurrounding("\"")
                ?.take(140)
        } catch (e: Exception) {
            Log.w(TAG, "Gemini tip generation skipped: ${e.message}")
            null
        }
    }

    companion object {
        private const val TAG = "PersonalizedTipWorker"
    }
}
