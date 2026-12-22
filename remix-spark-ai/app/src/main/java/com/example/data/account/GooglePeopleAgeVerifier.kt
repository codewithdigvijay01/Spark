package com.example.data.account

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.activity.result.IntentSenderRequest
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

sealed class GoogleBirthdayAuthOutcome {
    data class Verified(val ageGroup: SparkAgeGroup) : GoogleBirthdayAuthOutcome()
    data class NeedsResolution(val intentSenderRequest: IntentSenderRequest) : GoogleBirthdayAuthOutcome()
    data class MissingBirthday(val reason: String) : GoogleBirthdayAuthOutcome()
    data class Cancelled(val message: String = "Google verification was cancelled.") : GoogleBirthdayAuthOutcome()
    data class Failed(
        val userMessage: String,
        val details: String
    ) : GoogleBirthdayAuthOutcome()
}

/**
 * Fetches Google account birthday on-device via Play Services Authorization API + Google People API.
 * Privacy & security invariants:
 * - No web client ID in code (reuses Android OAuth client for package + SHA-1).
 * - Scope (`user.birthday.read`) is requested ONLY when the user explicitly taps Verify.
 * - Access token stays in RAM only during the call; NEVER persisted or logged.
 * - Exact birthday from People API is immediately classified into [SparkAgeGroup] on-device and discarded; NEVER stored or logged.
 */
object GooglePeopleAgeVerifier {
    private const val TAG = "GooglePeopleAgeVerifier"
    const val SCOPE_USER_BIRTHDAY_READ = "https://www.googleapis.com/auth/user.birthday.read"
    private const val PEOPLE_BIRTHDAYS_ENDPOINT =
        "https://people.googleapis.com/v1/people/me?personFields=birthdays"

    private val defaultHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Test hook for unit tests; production uses live [Identity.getAuthorizationClient] + [defaultHttpClient].
     */
    @Volatile
    internal var customPeopleFetcher: ((accessToken: String) -> Pair<Int, String>)? = null

    /**
     * Starts Play Services Authorization for `user.birthday.read`.
     * Returns [GoogleBirthdayAuthOutcome.NeedsResolution] if consent UI is needed,
     * otherwise immediately fetches and classifies the People API birthday.
     */
    suspend fun requestBirthdayVerification(
        context: Context,
        accountEmail: String? = null
    ): GoogleBirthdayAuthOutcome = withContext(Dispatchers.IO) {
        try {
            val client = Identity.getAuthorizationClient(context.applicationContext)
            val requestBuilder = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope(SCOPE_USER_BIRTHDAY_READ)))
            // Only supply account hint if non-blank; Play Services matches against device accounts.
            val cleanEmail = accountEmail?.trim()?.takeIf { it.isNotBlank() }
            if (cleanEmail != null) {
                requestBuilder.setAccount(android.accounts.Account(cleanEmail, "com.google"))
            }

            val authResult = client.authorize(requestBuilder.build()).await()
            if (authResult.hasResolution()) {
                val pendingIntent = authResult.pendingIntent
                    ?: return@withContext GoogleBirthdayAuthOutcome.Failed(
                        userMessage = "Google consent screen couldn't be opened.",
                        details = "AuthorizationResult.hasResolution() was true but pendingIntent was null."
                    )
                val senderRequest = IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                return@withContext GoogleBirthdayAuthOutcome.NeedsResolution(senderRequest)
            }
            handleAuthorizationResult(authResult)
        } catch (e: ApiException) {
            mapApiExceptionToOutcome(e)
        } catch (e: Exception) {
            Log.w(TAG, "Authorization launch failed: ${e::class.java.simpleName}")
            GoogleBirthdayAuthOutcome.Failed(
                userMessage = "Couldn't start Google age verification.",
                details = e.localizedMessage ?: e::class.java.simpleName
            )
        }
    }

    /**
     * Completes Play Services Authorization after the consent [ActivityResult].
     */
    suspend fun handleResolutionActivityResult(
        context: Context,
        resultCode: Int,
        data: Intent?
    ): GoogleBirthdayAuthOutcome = withContext(Dispatchers.IO) {
        if (resultCode != Activity.RESULT_OK || data == null) {
            return@withContext GoogleBirthdayAuthOutcome.Cancelled(
                "Google birthday permission was cancelled before completing."
            )
        }
        try {
            val authResult = Identity.getAuthorizationClient(context.applicationContext)
                .getAuthorizationResultFromIntent(data)
            handleAuthorizationResult(authResult)
        } catch (e: ApiException) {
            mapApiExceptionToOutcome(e)
        } catch (e: Exception) {
            Log.w(TAG, "Authorization resolution failed: ${e::class.java.simpleName}")
            GoogleBirthdayAuthOutcome.Failed(
                userMessage = "Couldn't verify with your Google account.",
                details = e.localizedMessage ?: e::class.java.simpleName
            )
        }
    }

    private suspend fun handleAuthorizationResult(
        authResult: AuthorizationResult
    ): GoogleBirthdayAuthOutcome {
        val token = authResult.accessToken
        if (token.isNullOrBlank()) {
            return GoogleBirthdayAuthOutcome.Failed(
                userMessage = "Google authorization didn't return an access token.",
                details = "AuthorizationResult.accessToken was null or blank."
            )
        }
        return fetchAndClassifyPeopleBirthday(token)
    }

    /**
     * Executes GET `people/me?personFields=birthdays` using Bearer token in memory only.
     */
    internal suspend fun fetchAndClassifyPeopleBirthday(
        accessToken: String,
        today: LocalDate = LocalDate.now()
    ): GoogleBirthdayAuthOutcome = withContext(Dispatchers.IO) {
        try {
            val (code, body) = customPeopleFetcher?.invoke(accessToken) ?: run {
                val request = Request.Builder()
                    .url(PEOPLE_BIRTHDAYS_ENDPOINT)
                    .get()
                    .addHeader("Authorization", "Bearer $accessToken")
                    .addHeader("Accept", "application/json")
                    .build()
                defaultHttpClient.newCall(request).execute().use { response ->
                    response.code to response.body?.string().orEmpty()
                }
            }

            when {
                code in 200..299 -> parseBirthdayAndClassify(body, today)
                code == 401 -> GoogleBirthdayAuthOutcome.Failed(
                    userMessage = "Google session expired. Please try again.",
                    details = "People API returned HTTP 401 Unauthorized."
                )
                code == 403 -> {
                    val lower = body.lowercase()
                    val msg = if (lower.contains("people api") && lower.contains("not been used")) {
                        "Google People API isn't enabled for this app project yet. Use month & year below for now."
                    } else {
                        "Google birthday access wasn't granted or People API permission is missing."
                    }
                    GoogleBirthdayAuthOutcome.Failed(
                        userMessage = msg,
                        details = "People API HTTP 403 Forbidden"
                    )
                }
                code == 429 -> GoogleBirthdayAuthOutcome.Failed(
                    userMessage = "Too many verification requests. Wait a moment and try again.",
                    details = "People API HTTP 429 Rate Limited"
                )
                else -> GoogleBirthdayAuthOutcome.Failed(
                    userMessage = "Google People API returned an unexpected response (HTTP $code).",
                    details = "People API HTTP $code"
                )
            }
        } catch (io: IOException) {
            GoogleBirthdayAuthOutcome.Failed(
                userMessage = "Network unavailable. Connect to the internet to check your Google birthday.",
                details = io::class.java.simpleName
            )
        } catch (e: Exception) {
            GoogleBirthdayAuthOutcome.Failed(
                userMessage = "Couldn't read birthday from Google account.",
                details = e::class.java.simpleName
            )
        }
    }

    /**
     * Parses People API `birthdays` array purely in memory and computes [SparkAgeGroup] on-device.
     * Prioritizes entries with `metadata.primary == true` or `ACCOUNT` source that include a valid birth year.
     * NEVER logs parsed year/month/day values.
     */
    fun parseBirthdayAndClassify(
        jsonBody: String,
        today: LocalDate = LocalDate.now()
    ): GoogleBirthdayAuthOutcome {
        if (jsonBody.isBlank()) {
            return GoogleBirthdayAuthOutcome.MissingBirthday(
                "Your Google account returned no birthday details."
            )
        }
        return try {
            val root = JSONObject(jsonBody)
            val birthdays = root.optJSONArray("birthdays")
            if (birthdays == null || birthdays.length() == 0) {
                return GoogleBirthdayAuthOutcome.MissingBirthday(
                    "Your Google account doesn't have a birthday set."
                )
            }

            data class CandidateDate(
                val year: Int,
                val month: Int,
                val day: Int?,
                val priority: Int
            )

            val candidates = mutableListOf<CandidateDate>()
            var sawYearlessBirthday = false

            for (i in 0 until birthdays.length()) {
                val entry = birthdays.optJSONObject(i) ?: continue
                val dateObj = entry.optJSONObject("date") ?: continue
                val year = dateObj.optInt("year", 0)
                val month = dateObj.optInt("month", 0)
                val day = dateObj.optInt("day", 0).takeIf { it in 1..31 }

                if (year <= 0) {
                    if (month in 1..12) {
                        sawYearlessBirthday = true
                    }
                    continue
                }
                if (month !in 1..12) continue

                val meta = entry.optJSONObject("metadata")
                val isPrimary = meta?.optBoolean("primary", false) == true
                val sourceType = meta?.optJSONObject("source")?.optString("type").orEmpty()
                val priority = when {
                    isPrimary && sourceType.equals("ACCOUNT", ignoreCase = true) -> 3
                    isPrimary -> 2
                    sourceType.equals("ACCOUNT", ignoreCase = true) -> 1
                    else -> 0
                }
                candidates.add(CandidateDate(year = year, month = month, day = day, priority = priority))
            }

            val best = candidates.maxByOrNull { it.priority }
            if (best == null) {
                val reason = if (sawYearlessBirthday) {
                    "Your Google account only lists a birth month and day without a birth year."
                } else {
                    "Your Google account doesn't have a complete birthday on file."
                }
                return GoogleBirthdayAuthOutcome.MissingBirthday(reason)
            }

            val computed = AgeGroupProvider.classifyBirthdayOnDevice(
                year = best.year,
                month = best.month,
                day = best.day,
                today = today
            )
            if (computed == SparkAgeGroup.UNVERIFIED) {
                return GoogleBirthdayAuthOutcome.MissingBirthday(
                    "Your Google account birthday couldn't be verified as a valid past date."
                )
            }
            GoogleBirthdayAuthOutcome.Verified(computed)
        } catch (_: Exception) {
            GoogleBirthdayAuthOutcome.Failed(
                userMessage = "Received an unreadable response from Google account verification.",
                details = "People API birthday JSON parse error"
            )
        }
    }

    private fun mapApiExceptionToOutcome(e: ApiException): GoogleBirthdayAuthOutcome {
        return when (e.statusCode) {
            CommonStatusCodes.CANCELED -> GoogleBirthdayAuthOutcome.Cancelled()
            CommonStatusCodes.DEVELOPER_ERROR -> GoogleBirthdayAuthOutcome.Failed(
                userMessage = "App signature or People API OAuth scope isn't registered for this build.",
                details = "Authorization statusCode=10 (DEVELOPER_ERROR)"
            )
            CommonStatusCodes.SIGN_IN_REQUIRED -> GoogleBirthdayAuthOutcome.Failed(
                userMessage = "Sign in with Google on this device to verify your age.",
                details = "Authorization statusCode=${e.statusCode} (SIGN_IN_REQUIRED)"
            )
            CommonStatusCodes.NETWORK_ERROR -> GoogleBirthdayAuthOutcome.Failed(
                userMessage = "Network error while contacting Google. Check your connection and retry.",
                details = "Authorization statusCode=${e.statusCode} (NETWORK_ERROR)"
            )
            else -> GoogleBirthdayAuthOutcome.Failed(
                userMessage = "Google verification couldn't complete right now.",
                details = "Authorization statusCode=${e.statusCode}"
            )
        }
    }
}
