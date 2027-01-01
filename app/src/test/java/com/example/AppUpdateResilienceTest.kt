package com.example

import com.example.data.AppReleaseNote
import com.example.data.AppUpdateManager
import com.example.data.GitHubApkInstallState
import com.example.data.GitHubApkInstaller
import com.example.data.UpdateCheckState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateResilienceTest {

    @Test
    fun downloadingProgressFraction_handlesZeroUnknownAndOverflowSafely() {
        val unknown = GitHubApkInstallState.Downloading("v1.8.33", bytesDownloaded = 1_024L, totalBytes = 0L)
        assertEquals(0f, unknown.progressFraction, 0.0001f)
        assertFalse(unknown.progressFraction.isNaN())

        val partial = GitHubApkInstallState.Downloading("v1.8.33", bytesDownloaded = 500L, totalBytes = 1_000L)
        assertEquals(0.5f, partial.progressFraction, 0.0001f)

        val overflow = GitHubApkInstallState.Downloading("v1.8.33", bytesDownloaded = 2_000L, totalBytes = 1_000L)
        assertEquals(1f, overflow.progressFraction, 0.0001f)
    }

    @Test
    fun trustedGitHubHost_allowsOnlyGitHubDomains() {
        assertTrue(GitHubApkInstaller.isTrustedGitHubHost("github.com"))
        assertTrue(GitHubApkInstaller.isTrustedGitHubHost("objects.githubusercontent.com"))
        assertTrue(GitHubApkInstaller.isTrustedGitHubHost("RELEASE-ASSETS.GITHUBUSERCONTENT.COM"))
        assertFalse(GitHubApkInstaller.isTrustedGitHubHost("evil-github.com"))
        assertFalse(GitHubApkInstaller.isTrustedGitHubHost("githubusercontent.com.evil.org"))
        assertFalse(GitHubApkInstaller.isTrustedGitHubHost(null))
    }

    @Test
    fun resolveShareDownloadFromState_prefersVerifiedDirectApk() {
        val directUrl = "${AppUpdateManager.REPO_BASE_URL}/releases/download/v1.9.0/ContraPay-v1.9.0.apk"
        val release = AppReleaseNote(
            versionName = "1.9.0",
            releaseDate = "2026-12-31",
            title = "ContraPay v1.9.0",
            highlights = listOf("Update"),
            releaseUrl = "${AppUpdateManager.REPO_BASE_URL}/releases/tag/v1.9.0",
            apkDownloadUrl = directUrl,
            isFromRemote = true
        )
        val state = UpdateCheckState.UpdateAvailable(
            currentVersion = "1.8.0",
            latestRelease = release,
            history = listOf(release),
            checkedAtMillis = 123L
        )

        val resolved = AppUpdateManager.resolveShareDownloadFromState(state)
        assertNotNull(resolved)
        assertEquals(directUrl, resolved!!.downloadUrl)
        assertTrue(resolved.isDirectApkFile)
    }

    @Test
    fun formatSpeedLabel_formatsBytesKilobytesAndMegabytes() {
        assertEquals("", GitHubApkInstaller.formatSpeedLabel(0L))
        assertEquals("", GitHubApkInstaller.formatSpeedLabel(-500L))
        assertEquals("512 KB/s", GitHubApkInstaller.formatSpeedLabel(512L * 1024L))
        assertEquals("2.5 MB/s", GitHubApkInstaller.formatSpeedLabel((2.5 * 1024 * 1024).toLong()))
    }

    @Test
    fun verifyingState_preservesVersionLabel() {
        val verifying = GitHubApkInstallState.Verifying("v1.9.0")
        assertEquals("v1.9.0", verifying.versionLabel)
    }
}
