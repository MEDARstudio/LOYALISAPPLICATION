package com.example

import com.example.data.remote.UpdateCheckResult
import com.example.data.remote.UpdateSecurityValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppUpdateManagerTest {

    private val appId = "com.aistudio.loyalistrans.arrntg"
    private val validSha = "a".repeat(64)

    @Test
    fun allowsOnlyTrustedHttpsGithubUrls() {
        assertTrue(UpdateSecurityValidator.isValidConfigUrl("https://raw.githubusercontent.com/org/repo/main/update.json"))
        assertTrue(UpdateSecurityValidator.isValidDownloadUrl("https://github.com/org/repo/releases/download/v2.1/app.apk"))
        assertTrue(UpdateSecurityValidator.isValidDownloadUrl("https://objects.githubusercontent.com/github-production-release-asset/123"))

        // Non-HTTPS, untrusted host, userinfo, non-standard port, IP literals
        assertFalse(UpdateSecurityValidator.isValidConfigUrl("http://raw.githubusercontent.com/org/repo/main/update.json"))
        assertFalse(UpdateSecurityValidator.isValidDownloadUrl("https://evil.example.com/app.apk"))
        assertFalse(UpdateSecurityValidator.isValidConfigUrl("https://user:pass@raw.githubusercontent.com/org/repo/main/update.json"))
        assertFalse(UpdateSecurityValidator.isValidConfigUrl("https://raw.githubusercontent.com:8443/org/repo/main/update.json"))
        assertFalse(UpdateSecurityValidator.isValidDownloadUrl("https://127.0.0.1/app.apk"))
        assertFalse(UpdateSecurityValidator.isValidDownloadUrl("file:///sdcard/app.apk"))
    }

    @Test
    fun returnsUpdateAvailableForValidStableNewerRelease() {
        val json = """
            {
              "enabled": true,
              "channel": "stable",
              "applicationId": "$appId",
              "latestVersionCode": 3,
              "latestVersionName": "2.1",
              "minSdk": 24,
              "forceUpdate": false,
              "publishedAt": "2026-12-22T10:00:00Z",
              "downloadUrl": "https://github.com/org/repo/releases/download/v2.1/loyalis.apk",
              "sha256": "$validSha",
              "message": "Corrections et améliorations."
            }
        """.trimIndent()

        val result = UpdateSecurityValidator.parseAndValidateManifest(
            jsonBody = json,
            expectedApplicationId = appId,
            currentVersionCode = 2,
            currentVersionName = "2.0",
            currentSdkInt = 34
        )

        assertTrue(result is UpdateCheckResult.UpdateAvailable)
        val manifest = (result as UpdateCheckResult.UpdateAvailable).manifest
        assertEquals(3, manifest.latestVersionCode)
        assertEquals("2.1", manifest.latestVersionName)
        assertEquals(validSha, manifest.sha256)
        assertEquals("Corrections et améliorations.", manifest.message)
    }

    @Test
    fun suppressesNotificationsWhenDisabledOrNonStableOrTest() {
        val disabledJson = """{"enabled": false, "channel": "stable", "latestVersionCode": 9, "latestVersionName": "9.0"}"""
        assertEquals(
            UpdateCheckResult.Disabled,
            UpdateSecurityValidator.parseAndValidateManifest(disabledJson, appId, 2, "2.0", 34)
        )

        val devJson = """
            {
              "enabled": true,
              "channel": "dev",
              "applicationId": "$appId",
              "latestVersionCode": 9,
              "latestVersionName": "9.0-dev",
              "downloadUrl": "https://github.com/org/repo/releases/download/v9.0/app.apk"
            }
        """.trimIndent()
        assertEquals(
            UpdateCheckResult.Disabled,
            UpdateSecurityValidator.parseAndValidateManifest(devJson, appId, 2, "2.0", 34)
        )

        val testFlagJson = """
            {
              "enabled": true,
              "channel": "stable",
              "isTest": true,
              "applicationId": "$appId",
              "latestVersionCode": 9,
              "latestVersionName": "9.0-test",
              "downloadUrl": "https://github.com/org/repo/releases/download/v9.0/app.apk"
            }
        """.trimIndent()
        assertEquals(
            UpdateCheckResult.Disabled,
            UpdateSecurityValidator.parseAndValidateManifest(testFlagJson, appId, 2, "2.0", 34)
        )
    }

    @Test
    fun rejectsMismatchedAppIdOldVersionInvalidHashAndUntrustedDownload() {
        val wrongAppId = """
            {
              "enabled": true,
              "channel": "stable",
              "applicationId": "com.other.app",
              "latestVersionCode": 5,
              "latestVersionName": "5.0",
              "downloadUrl": "https://github.com/org/repo/releases/download/v5.0/app.apk"
            }
        """.trimIndent()
        assertTrue(UpdateSecurityValidator.parseAndValidateManifest(wrongAppId, appId, 2, "2.0", 34) is UpdateCheckResult.Error)

        val sameVersion = """
            {
              "enabled": true,
              "channel": "stable",
              "applicationId": "$appId",
              "latestVersionCode": 2,
              "latestVersionName": "2.0",
              "downloadUrl": "https://github.com/org/repo/releases/download/v2.0/app.apk"
            }
        """.trimIndent()
        assertTrue(UpdateSecurityValidator.parseAndValidateManifest(sameVersion, appId, 2, "2.0", 34) is UpdateCheckResult.UpToDate)

        val badSha = """
            {
              "enabled": true,
              "channel": "stable",
              "applicationId": "$appId",
              "latestVersionCode": 5,
              "latestVersionName": "5.0",
              "downloadUrl": "https://github.com/org/repo/releases/download/v5.0/app.apk",
              "sha256": "not-a-valid-hash"
            }
        """.trimIndent()
        assertTrue(UpdateSecurityValidator.parseAndValidateManifest(badSha, appId, 2, "2.0", 34) is UpdateCheckResult.Error)

        val untrustedUrl = """
            {
              "enabled": true,
              "channel": "stable",
              "applicationId": "$appId",
              "latestVersionCode": 5,
              "latestVersionName": "5.0",
              "downloadUrl": "https://malicious.site/evil.apk"
            }
        """.trimIndent()
        assertTrue(UpdateSecurityValidator.parseAndValidateManifest(untrustedUrl, appId, 2, "2.0", 34) is UpdateCheckResult.Error)

        val incompatibleSdk = """
            {
              "enabled": true,
              "channel": "stable",
              "applicationId": "$appId",
              "latestVersionCode": 5,
              "latestVersionName": "5.0",
              "minSdk": 35,
              "downloadUrl": "https://github.com/org/repo/releases/download/v5.0/app.apk"
            }
        """.trimIndent()
        assertTrue(UpdateSecurityValidator.parseAndValidateManifest(incompatibleSdk, appId, 2, "2.0", 30) is UpdateCheckResult.Error)
    }
}
