package com.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Acceptance test suite validating the complete integration and geometry lock
 * of the official Spark AI logo across the Android project.
 */
class SparkBrandLogoAcceptanceTest {

    @Test
    fun officialBrandAssetsExistAndAreNonEmpty() {
        val masterBlackPng = File("src/main/res/drawable/ic_spark_brand_black.png")
        val masterWhitePng = File("src/main/res/drawable/ic_spark_brand_white.png")
        val vectorDrawable = File("src/main/res/drawable/ic_spark_brand_logo.xml")

        assertTrue("Master black PNG logo must exist", masterBlackPng.exists())
        assertTrue("Master black PNG logo must not be empty", masterBlackPng.length() > 1000)

        assertTrue("Master white PNG logo must exist", masterWhitePng.exists())
        assertTrue("Master white PNG logo must not be empty", masterWhitePng.length() > 1000)

        assertTrue("Official Vector Drawable must exist", vectorDrawable.exists())
        val vectorXml = vectorDrawable.readText()
        assertTrue("Vector drawable must contain path data", vectorXml.contains("android:pathData"))
    }

    @Test
    fun launcherIconsHavePureWhiteBackgroundAndOfficialLogo() {
        val launcherBg = File("src/main/res/drawable/ic_launcher_background.xml")
        val launcherFg = File("src/main/res/drawable/ic_launcher_foreground.xml")

        assertTrue(launcherBg.exists())
        assertTrue(launcherFg.exists())

        val bgContent = launcherBg.readText()
        val fgContent = launcherFg.readText()

        assertTrue("Background must be pure white (#FFFFFFFF)", bgContent.contains("#FFFFFFFF"))
        assertTrue("Foreground must reference official black brand logo", fgContent.contains("@drawable/ic_spark_brand_black"))

        val densities = listOf("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi")
        for (density in densities) {
            val iconSquare = File("src/main/res/mipmap-$density/ic_launcher.png")
            val iconRound = File("src/main/res/mipmap-$density/ic_launcher_round.png")
            assertTrue("Square icon exists for $density", iconSquare.exists())
            assertTrue("Round icon exists for $density", iconRound.exists())
            assertTrue("Square icon is valid PNG for $density", iconSquare.length() > 200)
            assertTrue("Round icon is valid PNG for $density", iconRound.length() > 200)
        }
    }

    @Test
    fun centralizedBrandComponentConfiguredCorrectly() {
        val logoComponent = File("src/main/java/com/example/ui/components/SparkBrandLogo.kt")
        assertTrue("SparkBrandLogo component file must exist", logoComponent.exists())

        val content = logoComponent.readText()
        assertTrue("Must contain drawOfficialSparkBrandEmblem", content.contains("drawOfficialSparkBrandEmblem"))
        assertTrue("Must support 5-blade rotational symmetry", content.contains("revealBladeCount") || content.contains("bladesToDraw"))
        assertTrue("Must define central 4-point star", content.contains("starPath") || content.contains("starScale"))
        assertTrue("Must support SparkLogoSize", content.contains("enum class SparkLogoSize"))
    }

    @Test
    fun splashScreenUsesThemeAndOfficialLogoOnlyDuringSessionRestore() {
        val splashFile = File("src/main/java/com/example/ui/screens/splash/SplashScreen.kt")
        assertTrue(splashFile.exists())

        val content = splashFile.readText()
        assertTrue("Splash uses the active theme", content.contains("t.iosBackground"))
        assertTrue("Splash invokes the shared brand component", content.contains("SparkBrandLogo("))
        assertTrue("Splash waits on session restoration", content.contains("getIdToken(false).await()"))
        assertTrue("No fixed splash delay", !content.contains("delay("))
    }
}
