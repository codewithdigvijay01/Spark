package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Structured developer card configuration for Settings -> "Meet the developer".
 * Optional fields (`age`, `city`, `funFact`) stay empty and hidden by default until populated.
 *
 * PRIVACY RULE: Never render [contactEmail] as visible text anywhere in UI; use [launchContactEmail].
 */
object DeveloperProfile {
    const val name: String = "Digvijay Kumar"
    const val role: String = "Founder and developer of Spark AI"
    const val bio: String = "Student developer from India"
    const val contactEmail: String = "kdigvijay400@gmail.com"
    const val age: String = ""
    const val city: String = ""
    const val funFact: String = ""

    fun launchContactEmail(context: Context, subject: String = "Spark AI Feedback & Inquiry"): Boolean {
        return try {
            val mailtoIntent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("mailto:$contactEmail")
                putExtra(Intent.EXTRA_SUBJECT, subject)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(mailtoIntent)
            true
        } catch (_: Exception) {
            try {
                val fallbackIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "message/rfc822"
                    putExtra(Intent.EXTRA_EMAIL, arrayOf(contactEmail))
                    putExtra(Intent.EXTRA_SUBJECT, subject)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(Intent.createChooser(fallbackIntent, "Contact developer").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
                true
            } catch (_: Exception) {
                false
            }
        }
    }
}
