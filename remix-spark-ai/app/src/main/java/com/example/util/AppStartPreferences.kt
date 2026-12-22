package com.example.util

import android.app.Activity
import android.content.Context
import androidx.compose.runtime.Composable
import com.example.ui.screens.main.MainTab

object AppStartPreferences {
    private const val PREFS_NAME = "spark_app_start_prefs"
    private const val KEY_FIRST_HOME_SHOWN = "first_home_shown"
    private const val KEY_START_SCREEN = "start_screen"

    fun init(context: Context) {
        UiPrefs.init(context)
    }

    fun isFirstHomeShown(context: Context): Boolean {
        return try {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_FIRST_HOME_SHOWN, false)
        } catch (_: Exception) {
            false
        }
    }

    fun markFirstHomeShown(context: Context) {
        try {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_FIRST_HOME_SHOWN, true)
                .apply()
        } catch (_: Exception) {
        }
    }

    fun resolveNormalStartTab(context: Context): MainTab {
        val mode = try {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_START_SCREEN, "chat") ?: "chat"
        } catch (_: Exception) {
            "chat"
        }
        return when (mode) {
            "aera" -> MainTab.AERA
            "projects" -> MainTab.PROJECTS
            "code" -> MainTab.CODE
            "artifacts", "hub" -> MainTab.HUB
            else -> MainTab.CHAT
        }
    }

    fun shouldOpenLastChatOnStart(context: Context): Boolean {
        return try {
            val mode = context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_START_SCREEN, "chat") ?: "chat"
            mode == "last_chat"
        } catch (_: Exception) {
            false
        }
    }

    fun consumeSignUpOrFirstGuestTab(context: Context): MainTab {
        if (!isFirstHomeShown(context)) {
            markFirstHomeShown(context)
        }
        return resolveNormalStartTab(context)
    }
}

