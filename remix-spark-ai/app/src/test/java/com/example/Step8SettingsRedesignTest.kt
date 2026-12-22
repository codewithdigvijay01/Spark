package com.example

import android.content.Context
import android.os.Build
import androidx.compose.ui.graphics.Color
import com.example.ui.screens.settings.SettingsDestination
import com.example.ui.screens.settings.SettingsSearchAction
import com.example.ui.screens.settings.SettingsSearchRegistry
import com.example.ui.theme.SparkAccent
import com.example.ui.theme.ThemeMode
import com.example.util.DeveloperProfile
import com.example.util.GlassSurfaceLevel
import com.example.util.UiPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.TIRAMISU])
class Step8SettingsRedesignTest {

    @Test
    fun sparkAccent_hasTenCuratedColoursAndBlackDefault() {
        assertEquals(10, SparkAccent.entries.size)
        assertEquals(SparkAccent.BLACK, SparkAccent.DEFAULT)
        assertEquals(
            listOf("Blue", "Cyan", "Green", "Lime", "Yellow", "Orange", "Pink", "Magenta", "Purple", "Black"),
            SparkAccent.entries.map { it.label }
        )
    }

    @Test
    fun sparkAccent_migratesLegacyKeysAndEnforcesContrast() {
        assertEquals(SparkAccent.BLACK, SparkAccent.fromKey("monochrome"))
        assertEquals(SparkAccent.PURPLE, SparkAccent.fromKey("indigo"))
        assertEquals(SparkAccent.BLACK, SparkAccent.fromKey(null))

        // Black adapts in Dark mode to crisp white with dark foreground text
        assertEquals(Color(0xFF0B0B0F), SparkAccent.BLACK.fillColor(isDark = false))
        assertEquals(Color.White, SparkAccent.BLACK.onFillColor(isDark = false))
        assertEquals(Color.White, SparkAccent.BLACK.fillColor(isDark = true))
        assertEquals(Color(0xFF0B0B0F), SparkAccent.BLACK.onFillColor(isDark = true))

        // Lime and Yellow always pair with dark #0B0B0F foreground for readable contrast
        assertEquals(Color(0xFF0B0B0F), SparkAccent.LIME.onFillColor(isDark = false))
        assertEquals(Color(0xFF0B0B0F), SparkAccent.LIME.onFillColor(isDark = true))
        assertEquals(Color(0xFF0B0B0F), SparkAccent.YELLOW.onFillColor(isDark = false))
        assertEquals(Color(0xFF0B0B0F), SparkAccent.YELLOW.onFillColor(isDark = true))
    }

    @Test
    fun themeMode_hasOnlySystemLightAndDarkNoBlackTheme() {
        assertEquals(listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.SYSTEM), ThemeMode.entries)
        assertFalse(ThemeMode.entries.any { it.label.equals("Black", ignoreCase = true) })
        assertEquals("Light", ThemeMode.LIGHT.label)
        assertEquals("Dark", ThemeMode.DARK.label)
        assertEquals("System", ThemeMode.SYSTEM.label)
    }

    @Test
    fun uiPrefs_defaultsAndLegacyMigrationWork() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("spark_ui_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        UiPrefs.init(context)
        val initial = UiPrefs.stateFlow.value
        assertEquals(ThemeMode.LIGHT, initial.themeMode)
        assertEquals("black", initial.accentStyle)
        assertEquals(GlassSurfaceLevel.LIGHT, initial.glassSurfaceLevel)
        assertFalse(initial.glassBlur)
        assertTrue(initial.translucentBackground)
        assertFalse(initial.edgeLightingEnabled)
        assertTrue(initial.haptics)
        assertTrue(initial.personasEnabled)
        assertTrue(initial.customInstructionsEnabled)

        // Simulate legacy "indigo" accent & legacy glass_blur = true without v2 glass key
        prefs.edit()
            .remove("glass_surface_level_v2")
            .putString("accent_style", "indigo")
            .putBoolean("glass_blur", true)
            .commit()
        UiPrefs.init(context)
        val migrated = UiPrefs.stateFlow.value
        assertEquals("purple", migrated.accentStyle)
        assertEquals(GlassSurfaceLevel.FULL, migrated.glassSurfaceLevel)
        assertTrue(migrated.glassBlur)

        UiPrefs.setGlassSurfaceLevel(context, GlassSurfaceLevel.OFF)
        assertFalse(UiPrefs.stateFlow.value.translucentBackground)
        assertFalse(UiPrefs.stateFlow.value.glassBlur)
        assertEquals(GlassSurfaceLevel.OFF, UiPrefs.stateFlow.value.glassSurfaceLevel)
    }

    @Test
    fun developerProfile_hasExpectedCopyAndHiddenOptionalFields() {
        assertEquals("Digvijay Kumar", DeveloperProfile.name)
        assertEquals("Founder and developer of Spark AI", DeveloperProfile.role)
        assertEquals("Student developer from India", DeveloperProfile.bio)
        assertTrue(DeveloperProfile.age.isBlank())
        assertTrue(DeveloperProfile.city.isBlank())
        assertTrue(DeveloperProfile.contactEmail.contains("@"))
    }

    @Test
    fun settingsSearchRegistry_findsExpectedEntriesByKeyword() {
        val memoryResults = SettingsSearchRegistry.search("memory")
        assertTrue(memoryResults.any { it.action == SettingsSearchAction.OPEN_CUSTOMIZE_HUB })

        val blurResults = SettingsSearchRegistry.search("blur")
        assertTrue(blurResults.any { it.destination == SettingsDestination.ANIMATIONS_GLASS })

        val hapticsResults = SettingsSearchRegistry.search("haptics")
        assertTrue(hapticsResults.any { it.destination == SettingsDestination.ANIMATIONS_GLASS })

        val accentResults = SettingsSearchRegistry.search("accent")
        assertTrue(accentResults.any { it.action == SettingsSearchAction.OPEN_ACCENT_POPOVER })

        val devResults = SettingsSearchRegistry.search("developer")
        assertTrue(devResults.any { it.action == SettingsSearchAction.SCROLL_TO_DEVELOPER })

        val a11yResults = SettingsSearchRegistry.search("accessibility")
        assertTrue(a11yResults.any { it.destination == SettingsDestination.ASSISTANT_PERMISSIONS })
    }
}
