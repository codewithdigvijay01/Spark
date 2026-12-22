package com.example

import com.example.util.update.AppUpdateConfig
import com.example.util.update.RemoteAnnouncementPayload
import com.example.util.update.RemoteUpdatePayload
import com.example.util.update.UpdateDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
class AppUpdateDetectionTest {

    private fun samplePayload(
        latestVersionCode: Long = 2L,
        minimumSupportedVersionCode: Long = 1L,
        updateAvailable: Boolean = true,
        forceUpdate: Boolean = false,
        updateUrl: String = "https://play.google.com/store/apps/details?id=com.aistudio.applet.eshvtv"
    ) = RemoteUpdatePayload(
        latestVersionCode = latestVersionCode,
        minimumSupportedVersionCode = minimumSupportedVersionCode,
        updateAvailable = updateAvailable,
        updateTitle = "A New Update Is Available",
        updateMessage = "Update to get the latest Spark AI features.",
        updateButtonText = "Update Now",
        updateUrl = updateUrl,
        releaseNotes = "• Faster streaming\n• Bug fixes",
        forceUpdate = forceUpdate
    )

    @Test
    fun upToDate_whenInstalledMatchesOrExceedsLatestAndMinimum() {
        val decisionSame = AppUpdateConfig.evaluateUpdateDecision(
            installedVersionCode = 2L,
            payload = samplePayload(latestVersionCode = 2L, minimumSupportedVersionCode = 1L)
        )
        assertTrue(decisionSame is UpdateDecision.UpToDate)

        val decisionNewer = AppUpdateConfig.evaluateUpdateDecision(
            installedVersionCode = 3L,
            payload = samplePayload(latestVersionCode = 2L, minimumSupportedVersionCode = 2L)
        )
        assertTrue(decisionNewer is UpdateDecision.UpToDate)
    }

    @Test
    fun optionalUpdate_whenInstalledBelowLatestAndForceUpdateFalse() {
        val decision = AppUpdateConfig.evaluateUpdateDecision(
            installedVersionCode = 1L,
            payload = samplePayload(
                latestVersionCode = 2L,
                minimumSupportedVersionCode = 1L,
                updateAvailable = true,
                forceUpdate = false
            )
        )
        assertTrue(decision is UpdateDecision.OptionalUpdate)
        val model = (decision as UpdateDecision.OptionalUpdate).model
        assertFalse(model.isMandatory)
        assertEquals(2L, model.targetVersionCode)
    }

    @Test
    fun mandatoryUpdate_whenInstalledBelowMinimumSupportedVersion() {
        val decision = AppUpdateConfig.evaluateUpdateDecision(
            installedVersionCode = 1L,
            payload = samplePayload(
                latestVersionCode = 3L,
                minimumSupportedVersionCode = 2L,
                updateAvailable = false,
                forceUpdate = false
            )
        )
        assertTrue(decision is UpdateDecision.MandatoryUpdate)
        val model = (decision as UpdateDecision.MandatoryUpdate).model
        assertTrue(model.isMandatory)
    }

    @Test
    fun mandatoryUpdate_whenForceUpdateTrueAndUpdateAvailable() {
        val decision = AppUpdateConfig.evaluateUpdateDecision(
            installedVersionCode = 1L,
            payload = samplePayload(
                latestVersionCode = 2L,
                minimumSupportedVersionCode = 1L,
                updateAvailable = true,
                forceUpdate = true
            )
        )
        assertTrue(decision is UpdateDecision.MandatoryUpdate)
        assertTrue((decision as UpdateDecision.MandatoryUpdate).model.isMandatory)
    }

    @Test
    fun urlValidation_acceptsHttpsAndMarket_rejectsUnsafeSchemes() {
        assertTrue(AppUpdateConfig.isValidUpdateUrl("https://play.google.com/store/apps/details?id=com.example"))
        assertTrue(AppUpdateConfig.isValidUpdateUrl("market://details?id=com.example"))
        assertFalse(AppUpdateConfig.isValidUpdateUrl("http://insecure.example.com/app.apk"))
        assertFalse(AppUpdateConfig.isValidUpdateUrl("javascript:alert(1)"))
        assertFalse(AppUpdateConfig.isValidUpdateUrl("file:///sdcard/Download/app.apk"))

        val fallback = AppUpdateConfig.resolveSafeUpdateUrl(
            remoteUrl = "javascript:evil()",
            packageName = "com.aistudio.applet.eshvtv"
        )
        assertEquals(
            "https://play.google.com/store/apps/details?id=com.aistudio.applet.eshvtv",
            fallback
        )
    }

    @Test
    fun featureAnnouncement_respectsTargetVersionAndDismissal() {
        val payload = RemoteAnnouncementPayload(
            enabled = true,
            id = "release_v2",
            title = "Welcome to Spark AI 2.0",
            message = "Check out the new Spark Builder.",
            releaseNotes = "• Live Preview\n• Template Gallery",
            targetVersionCode = 2L,
            showOnce = true,
            buttonText = "Got It",
            destinationUrl = ""
        )

        // User still on v1 should not see v2 release announcement
        assertNull(
            AppUpdateConfig.evaluateAnnouncement(
                installedVersionCode = 1L,
                payload = payload,
                alreadyDismissedOrSeen = false
            )
        )

        // User on v2 who hasn't seen it yet should see it
        val shown = AppUpdateConfig.evaluateAnnouncement(
            installedVersionCode = 2L,
            payload = payload,
            alreadyDismissedOrSeen = false
        )
        assertNotNull(shown)
        assertEquals("Welcome to Spark AI 2.0", shown?.title)

        // User on v2 who already saw/dismissed it should not see it again
        assertNull(
            AppUpdateConfig.evaluateAnnouncement(
                installedVersionCode = 2L,
                payload = payload,
                alreadyDismissedOrSeen = true
            )
        )
    }
}
