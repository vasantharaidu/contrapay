package com.example

import com.example.data.AppReleaseNote
import com.example.data.AppUpdateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateManagerTest {

    @Test
    fun compareVersions_detectsNewerBuildAndSemverFormats() {
        assertTrue(AppUpdateManager.compareVersions("1.6.24", "1.6.23") > 0)
        assertTrue(AppUpdateManager.compareVersions("v1.6.24", "1.6.23") > 0)
        assertTrue(AppUpdateManager.compareVersions("1.8.25", "1.6.24") > 0)
        assertTrue(AppUpdateManager.compareVersions("1.8.0+24", "1.8.0+23") > 0)
        assertEquals(0, AppUpdateManager.compareVersions("v1.6.23", "1.6.23"))
        assertTrue(AppUpdateManager.compareVersions("1.6.22", "1.6.23") < 0)
    }

    @Test
    fun selectBestUpdateCandidate_detectsActionsBuild24WhenInstalledIs23() {
        val release23 = AppReleaseNote(
            versionName = "1.6.23",
            releaseDate = "2026-12-12",
            title = "ContraPay v1.6.23",
            highlights = listOf("Release 23"),
            releaseUrl = "https://github.com/vasantharaidu/contrapay/releases/tag/v1.6.23",
            isFromRemote = true,
            buildNumber = 23
        )
        val actionsBuild24 = AppReleaseNote(
            versionName = "Build #24",
            releaseDate = "2026-12-13",
            title = "ContraPay Build #24",
            highlights = listOf("Latest commit"),
            releaseUrl = "https://github.com/vasantharaidu/contrapay/actions/runs/123456",
            isFromRemote = true,
            buildNumber = 24,
            isActionsBuild = true
        )

        val candidate = AppUpdateManager.selectBestUpdateCandidate(
            releasesAndTags = listOf(release23),
            actionsBuilds = listOf(actionsBuild24),
            currentVersion = "1.6.23",
            currentVersionCode = 23
        )

        assertNotNull(candidate)
        assertEquals(24, candidate?.buildNumber)
        assertEquals("Build #24", candidate?.displayVersionLabel)
    }

    @Test
    fun selectBestUpdateCandidate_prefersPublishedReleaseApkOverSameBuildActionsRun() {
        val release24 = AppReleaseNote(
            versionName = "1.6.24",
            releaseDate = "2026-12-13",
            title = "ContraPay v1.6.24 (Build #24)",
            highlights = listOf("Release 24"),
            releaseUrl = "https://github.com/vasantharaidu/contrapay/releases/tag/v1.6.24",
            apkDownloadUrl = "https://github.com/vasantharaidu/contrapay/releases/download/v1.6.24/ContraPay-v1.6.24.apk",
            isFromRemote = true,
            buildNumber = 24
        )
        val actionsBuild24 = AppReleaseNote(
            versionName = "Build #24",
            releaseDate = "2026-12-13",
            title = "ContraPay Build #24",
            highlights = listOf("Latest commit"),
            releaseUrl = "https://github.com/vasantharaidu/contrapay/actions/runs/123456",
            isFromRemote = true,
            buildNumber = 24,
            isActionsBuild = true
        )

        val candidate = AppUpdateManager.selectBestUpdateCandidate(
            releasesAndTags = listOf(release24),
            actionsBuilds = listOf(actionsBuild24),
            currentVersion = "1.6.23",
            currentVersionCode = 23
        )

        assertNotNull(candidate)
        assertFalse(candidate!!.isActionsBuild)
        assertEquals("1.6.24", candidate.normalizedVersion)
        assertNotNull(candidate.apkDownloadUrl)
    }

    @Test
    fun selectBestUpdateCandidate_returnsNullWhenAlreadyOnBuild24() {
        val actionsBuild24 = AppReleaseNote(
            versionName = "Build #24",
            releaseDate = "2026-12-13",
            title = "ContraPay Build #24",
            highlights = listOf("Latest commit"),
            releaseUrl = "https://github.com/vasantharaidu/contrapay/actions/runs/123456",
            isFromRemote = true,
            buildNumber = 24,
            isActionsBuild = true
        )

        val candidate = AppUpdateManager.selectBestUpdateCandidate(
            releasesAndTags = emptyList(),
            actionsBuilds = listOf(actionsBuild24),
            currentVersion = "1.6.24",
            currentVersionCode = 24
        )

        assertNull(candidate)
    }

    @Test
    fun parseReleasesAtom_parsesPublishedReleasesWithoutApiRateLimit() {
        val sampleXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <entry>
                <id>tag:github.com,2008:Repository/123/v1.6.24</id>
                <updated>2026-12-13T06:00:00Z</updated>
                <link rel="alternate" type="text/html" href="https://github.com/vasantharaidu/contrapay/releases/tag/v1.6.24"/>
                <title>ContraPay v1.6.24 (Build #24)</title>
              </entry>
              <entry>
                <id>tag:github.com,2008:Repository/123/v1.6.23</id>
                <updated>2026-12-12T06:00:00Z</updated>
                <link rel="alternate" type="text/html" href="https://github.com/vasantharaidu/contrapay/releases/tag/v1.6.23"/>
                <title>ContraPay v1.6.23</title>
              </entry>
            </feed>
        """.trimIndent()

        val parsed = AppUpdateManager.parseReleasesAtom(sampleXml)
        assertEquals(2, parsed.size)
        assertEquals("1.6.24", parsed[0].normalizedVersion)
        assertEquals(24, parsed[0].buildNumber)
        assertEquals("2026-12-13", parsed[0].releaseDate)
    }

    @Test
    fun extractBuildHint_and_isRemoteNewer_handlesSameVersionNewerBuild() {
        assertEquals(24, AppUpdateManager.extractBuildHint("v1.6.24", "ContraPay v1.6.24"))
        assertEquals(25, AppUpdateManager.extractBuildHint("1.8.0", "ContraPay v1.8.0 (Build #25)"))

        val sameSemverNewerBuild = AppReleaseNote(
            versionName = "1.8.0",
            releaseDate = "2026-12-13",
            title = "ContraPay v1.8.0 (Build #24)",
            highlights = listOf("Build 24"),
            isFromRemote = true,
            buildNumber = 24
        )
        assertTrue(AppUpdateManager.isRemoteNewer(sameSemverNewerBuild, "1.8.0", 23))
        assertFalse(AppUpdateManager.isRemoteNewer(sameSemverNewerBuild, "1.8.0", 24))
    }

    @Test
    fun resolveShareDownloadFromState_prefersDirectApkDownloadUrl() {
        val release = AppReleaseNote(
            versionName = "1.8.24",
            releaseDate = "2026-12-18",
            title = "ContraPay v1.8.24",
            highlights = listOf("Latest build"),
            releaseUrl = "https://github.com/vasantharaidu/contrapay/releases/tag/v1.8.24",
            apkDownloadUrl = "https://github.com/vasantharaidu/contrapay/releases/download/v1.8.24/ContraPay-v1.8.24.apk",
            isFromRemote = true,
            buildNumber = 24
        )
        val state = com.example.data.UpdateCheckState.UpToDate(
            currentVersion = "1.8.24",
            latestVersion = "1.8.24",
            history = listOf(release),
            checkedAtMillis = 1L,
            detailNote = "Up to date"
        )

        val resolved = AppUpdateManager.resolveShareDownloadFromState(state)
        assertNotNull(resolved)
        assertTrue(resolved!!.isDirectApkFile)
        assertEquals(
            "https://github.com/vasantharaidu/contrapay/releases/download/v1.8.24/ContraPay-v1.8.24.apk",
            resolved.downloadUrl
        )
    }

    @Test
    fun buildAppInviteMessage_includesAppDownloadFileUrl() {
        val apkUrl = "https://github.com/vasantharaidu/contrapay/releases/download/v1.8.24/ContraPay-v1.8.24.apk"
        val msg = com.example.domain.ContraPaiseEngine.buildAppInviteMessage(
            inviterName = "Vasanth",
            optionalGroup = null,
            language = com.example.data.AppLanguage.EN,
            downloadUrl = apkUrl
        )
        assertTrue(msg.contains(apkUrl))
        assertTrue(msg.contains("Download ContraPay App File"))
    }
}
