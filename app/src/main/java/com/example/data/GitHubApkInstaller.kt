package com.example.data

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

sealed class GitHubApkInstallState {
    data object Idle : GitHubApkInstallState()

    data class Resolving(val versionLabel: String) : GitHubApkInstallState()

    data class Downloading(
        val versionLabel: String,
        val bytesDownloaded: Long,
        val totalBytes: Long
    ) : GitHubApkInstallState() {
        val progressFraction: Float
            get() = if (totalBytes > 0L) {
                (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
    }

    data class NeedsInstallPermission(
        val apkFile: File,
        val versionLabel: String
    ) : GitHubApkInstallState()

    data class ReadyToInstall(
        val apkFile: File,
        val versionLabel: String
    ) : GitHubApkInstallState()

    data class Failed(
        val message: String,
        val fallbackUrl: String?,
        val release: AppReleaseNote?
    ) : GitHubApkInstallState()
}

/**
 * Downloads verified ContraPay release APKs directly from GitHub into app-private cache
 * and launches Android's package installer via FileProvider for GitHub-only builds.
 */
class GitHubApkInstaller(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var downloadJob: Job? = null
    private var pendingPermissionApk: File? = null
    private var pendingPermissionVersion: String? = null

    private val _state = MutableStateFlow<GitHubApkInstallState>(GitHubApkInstallState.Idle)
    val state: StateFlow<GitHubApkInstallState> = _state.asStateFlow()

    private val updatesDir: File
        get() = File(appContext.cacheDir, UPDATES_DIR_NAME).apply { mkdirs() }

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                appContext.packageManager.canRequestPackageInstalls()
            }.getOrDefault(false)
        } else {
            true
        }
    }

    fun openInstallUnknownAppsSettings(): Result<Unit> = runCatching {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${appContext.packageName}")
            )
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        appContext.startActivity(intent)
    }

    fun isBusy(): Boolean {
        val current = _state.value
        return current is GitHubApkInstallState.Resolving || current is GitHubApkInstallState.Downloading
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _state.value = GitHubApkInstallState.Idle
    }

    fun reset() {
        downloadJob?.cancel()
        downloadJob = null
        pendingPermissionApk = null
        pendingPermissionVersion = null
        _state.value = GitHubApkInstallState.Idle
    }

    fun startDownloadAndInstall(
        release: AppReleaseNote,
        cachedUpdateState: UpdateCheckState? = null,
        autoLaunchInstallerWhenReady: Boolean = true,
        activityContext: Activity? = null,
        onStatusMessage: (String) -> Unit = {}
    ) {
        if (isBusy()) return
        val versionLabel = release.displayVersionLabel

        // Reuse already downloaded verified APK for the same version if present
        val existingReady = _state.value as? GitHubApkInstallState.ReadyToInstall
        if (existingReady != null &&
            existingReady.versionLabel == versionLabel &&
            existingReady.apkFile.exists() &&
            existingReady.apkFile.length() > MIN_VALID_APK_BYTES
        ) {
            triggerInstallOrRequestPermission(
                apkFile = existingReady.apkFile,
                versionLabel = versionLabel,
                autoLaunchInstaller = autoLaunchInstallerWhenReady,
                activityContext = activityContext,
                onStatusMessage = onStatusMessage
            )
            return
        }

        downloadJob?.cancel()
        downloadJob = scope.launch {
            _state.value = GitHubApkInstallState.Resolving(versionLabel)

            val apkUrl = withContext(Dispatchers.IO) {
                resolveDirectApkUrl(release, cachedUpdateState)
            }

            if (apkUrl.isNullOrBlank()) {
                val fallback = release.releaseUrl?.takeIf { AppUpdateManager.isVerifiedContraPayUrl(it) }
                    ?: AppUpdateManager.RELEASES_PAGE_URL
                val msg = if (release.isActionsBuild) {
                    "This is a workflow build without a direct APK file attached. Open GitHub Actions or wait for the published Release."
                } else {
                    "No direct APK file was found on GitHub for $versionLabel. You can open the release page to download it."
                }
                _state.value = GitHubApkInstallState.Failed(
                    message = msg,
                    fallbackUrl = fallback,
                    release = release
                )
                onStatusMessage("Direct APK file not found for $versionLabel")
                return@launch
            }

            val downloadResult = withContext(Dispatchers.IO) {
                try {
                    Result.success(
                        downloadVerifiedApk(apkUrl, release) { downloaded, total ->
                            _state.value = GitHubApkInstallState.Downloading(
                                versionLabel = versionLabel,
                                bytesDownloaded = downloaded,
                                totalBytes = total
                            )
                        }
                    )
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    Result.failure(t)
                }
            }

            downloadResult
                .onSuccess { apkFile ->
                    triggerInstallOrRequestPermission(
                        apkFile = apkFile,
                        versionLabel = versionLabel,
                        autoLaunchInstaller = autoLaunchInstallerWhenReady,
                        activityContext = activityContext,
                        onStatusMessage = onStatusMessage
                    )
                }
                .onFailure { err ->
                    val fallback = release.releaseUrl?.takeIf { AppUpdateManager.isVerifiedContraPayUrl(it) }
                        ?: apkUrl.takeIf { AppUpdateManager.isVerifiedContraPayUrl(it) }
                        ?: AppUpdateManager.RELEASES_PAGE_URL
                    val detail = err.message?.takeIf { it.isNotBlank() }
                        ?: "Download failed. Check your internet connection and retry."
                    _state.value = GitHubApkInstallState.Failed(
                        message = detail,
                        fallbackUrl = fallback,
                        release = release
                    )
                    onStatusMessage("Update download failed")
                }
        }
    }

    fun resumePendingInstallIfPermitted(
        activityContext: Activity? = null,
        onStatusMessage: (String) -> Unit = {}
    ): Boolean {
        val apk = pendingPermissionApk ?: return false
        val version = pendingPermissionVersion ?: "Update"
        if (!apk.exists() || !canRequestPackageInstalls()) return false

        pendingPermissionApk = null
        pendingPermissionVersion = null
        _state.value = GitHubApkInstallState.ReadyToInstall(apk, version)
        val result = launchSystemInstaller(apk, activityContext)
        result.onFailure {
            onStatusMessage("Could not open Android installer. Tap Install Now to retry.")
        }
        return result.isSuccess
    }

    fun installDownloadedApk(
        activityContext: Activity? = null,
        onStatusMessage: (String) -> Unit = {}
    ): Boolean {
        val current = _state.value
        val (apk, version) = when (current) {
            is GitHubApkInstallState.ReadyToInstall -> current.apkFile to current.versionLabel
            is GitHubApkInstallState.NeedsInstallPermission -> current.apkFile to current.versionLabel
            else -> return false
        }
        if (!apk.exists()) {
            _state.value = GitHubApkInstallState.Idle
            onStatusMessage("Update file expired. Please download again.")
            return false
        }
        return triggerInstallOrRequestPermission(
            apkFile = apk,
            versionLabel = version,
            autoLaunchInstaller = true,
            activityContext = activityContext,
            onStatusMessage = onStatusMessage
        )
    }

    private fun triggerInstallOrRequestPermission(
        apkFile: File,
        versionLabel: String,
        autoLaunchInstaller: Boolean,
        activityContext: Activity?,
        onStatusMessage: (String) -> Unit
    ): Boolean {
        if (!canRequestPackageInstalls()) {
            pendingPermissionApk = apkFile
            pendingPermissionVersion = versionLabel
            _state.value = GitHubApkInstallState.NeedsInstallPermission(apkFile, versionLabel)
            onStatusMessage("Allow ContraPay to install updates to finish updating")
            return false
        }

        pendingPermissionApk = null
        pendingPermissionVersion = null
        _state.value = GitHubApkInstallState.ReadyToInstall(apkFile, versionLabel)
        if (!autoLaunchInstaller) {
            onStatusMessage("$versionLabel ready — tap Install Now to apply")
            return true
        }
        val result = launchSystemInstaller(apkFile, activityContext)
        result.onFailure { err ->
            _state.value = GitHubApkInstallState.Failed(
                message = err.message ?: "Could not launch Android package installer.",
                fallbackUrl = AppUpdateManager.RELEASES_PAGE_URL,
                release = null
            )
            onStatusMessage("Could not start installer")
        }
        return result.isSuccess
    }

    private fun launchSystemInstaller(
        apkFile: File,
        activityContext: Activity? = null
    ): Result<Unit> = runCatching {
        if (!apkFile.exists() || apkFile.length() < MIN_VALID_APK_BYTES) {
            throw IllegalStateException("Update file is missing or incomplete. Please download again.")
        }
        if (!hasZipApkHeader(apkFile)) {
            throw IllegalStateException("Update file is corrupted. Please download again.")
        }
        val apkUri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            apkFile
        )
        val launcherContext: Context = activityContext?.takeIf { !it.isFinishing && !it.isDestroyed } ?: appContext
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, APK_MIME_TYPE)
            clipData = ClipData.newRawUri("ContraPay Update", apkUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (launcherContext !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
        }
        val pm = appContext.packageManager
        val resolvedActivities = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(installIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(installIntent, 0)
        }
        if (resolvedActivities.isEmpty()) {
            throw IllegalStateException("No Android package installer is available on this device.")
        }
        // Explicitly grant temporary read permission to every resolved installer package (fixes OEM crashes)
        for (info in resolvedActivities) {
            val targetPkg = info.activityInfo?.packageName ?: continue
            runCatching {
                appContext.grantUriPermission(targetPkg, apkUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        launcherContext.startActivity(installIntent)
    }

    private suspend fun resolveDirectApkUrl(
        release: AppReleaseNote,
        cachedUpdateState: UpdateCheckState?
    ): String? {
        val directFromRelease = release.apkDownloadUrl?.trim()
        if (!directFromRelease.isNullOrBlank() && AppUpdateManager.isVerifiedContraPayUrl(directFromRelease)) {
            return directFromRelease
        }

        val probeState = cachedUpdateState ?: UpdateCheckState.UpdateAvailable(
            currentVersion = BuildConfig.VERSION_NAME,
            latestRelease = release,
            history = listOf(release),
            checkedAtMillis = System.currentTimeMillis()
        )
        val resolved = runCatching { AppUpdateManager.fetchLatestShareDownloadInfo(probeState) }.getOrNull()
        if (resolved != null &&
            resolved.isDirectApkFile &&
            AppUpdateManager.isVerifiedContraPayUrl(resolved.downloadUrl)
        ) {
            return resolved.downloadUrl
        }

        // Direct probe using workflow release naming conventions
        val basePrefix = AppUpdateManager.normalizeVersion(BuildConfig.VERSION_NAME)
            .split(".")
            .take(2)
            .joinToString(".")
            .ifBlank { "1.8" }
        val inferredTags = buildList {
            if (!release.isActionsBuild) add("v${release.normalizedVersion}")
            if (release.buildNumber != null) add("v$basePrefix.${release.buildNumber}")
        }.distinct()
        val candidateUrls = inferredTags.flatMap { tag ->
            listOf(
                "${AppUpdateManager.REPO_BASE_URL}/releases/download/$tag/ContraPay-$tag.apk",
                "${AppUpdateManager.REPO_BASE_URL}/releases/download/$tag/app-release.apk"
            )
        }
        for (candidate in candidateUrls) {
            if (AppUpdateManager.isVerifiedContraPayUrl(candidate) && AppUpdateManager.isUrlReachable(candidate)) {
                return candidate
            }
        }
        return null
    }

    private suspend fun downloadVerifiedApk(
        initialUrl: String,
        release: AppReleaseNote,
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit
    ): File = withContext(Dispatchers.IO) {
        if (!AppUpdateManager.isVerifiedContraPayUrl(initialUrl)) {
            throw SecurityException("Refused to download update from an unverified URL.")
        }

        cleanupOldUpdateFiles()

        val safeTag = release.normalizedVersion.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val partFile = File(updatesDir, "ContraPay-$safeTag.apk.part")
        val finalFile = File(updatesDir, "ContraPay-$safeTag.apk")
        if (partFile.exists()) partFile.delete()

        val connection = openTrustedRedirectConnection(initialUrl)
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("GitHub returned HTTP $code while downloading update.")
            }

            val contentType = connection.contentType.orEmpty().lowercase()
            if (contentType.contains("text/html")) {
                throw IllegalStateException("Expected an APK file but GitHub returned a web page.")
            }

            val totalBytes = connection.contentLengthLong.coerceAtLeast(0L)
            var downloadedBytes = 0L
            var lastEmitMs = 0L
            onProgress(0L, totalBytes)

            connection.inputStream.use { input ->
                partFile.parentFile?.mkdirs()
                FileOutputStream(partFile).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 4)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloadedBytes += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmitMs >= PROGRESS_EMIT_INTERVAL_MS || (totalBytes > 0L && downloadedBytes >= totalBytes)) {
                            lastEmitMs = now
                            onProgress(downloadedBytes, totalBytes)
                        }
                    }
                    output.flush()
                }
            }

            if (partFile.length() < MIN_VALID_APK_BYTES) {
                partFile.delete()
                throw IllegalStateException("Downloaded file is incomplete or invalid.")
            }

            if (!hasZipApkHeader(partFile)) {
                partFile.delete()
                throw IllegalStateException("Downloaded file is not a valid Android APK package.")
            }

            validateArchivePackageName(partFile)

            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }
            onProgress(finalFile.length(), finalFile.length())
            finalFile
        } finally {
            connection.disconnect()
        }
    }

    private fun openTrustedRedirectConnection(startUrl: String): HttpURLConnection {
        var currentUrl = startUrl
        var redirects = 0
        while (redirects <= MAX_REDIRECTS) {
            val parsed = URL(currentUrl)
            if (!parsed.protocol.equals("https", ignoreCase = true) || !isTrustedGitHubHost(parsed.host)) {
                throw SecurityException("Blocked redirect to untrusted host: ${parsed.host}")
            }
            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "ContraPay-Android/${BuildConfig.VERSION_NAME}")
                setRequestProperty("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location").orEmpty().trim()
                conn.disconnect()
                if (location.isBlank()) {
                    throw IllegalStateException("Update server sent an empty redirect.")
                }
                currentUrl = URL(parsed, location).toString()
                redirects++
                continue
            }
            return conn
        }
        throw IllegalStateException("Too many redirects while downloading update.")
    }

    private fun validateArchivePackageName(apkFile: File) {
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.packageManager.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                appContext.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
            }
        }.getOrNull() ?: return

        if (!info.packageName.isNullOrBlank() && info.packageName != appContext.packageName) {
            apkFile.delete()
            throw SecurityException("Downloaded APK package (${info.packageName}) does not match ContraPay.")
        }
    }

    private fun hasZipApkHeader(file: File): Boolean {
        return runCatching {
            file.inputStream().use { input ->
                val b0 = input.read()
                val b1 = input.read()
                b0 == 0x50 && b1 == 0x4B // 'P' 'K'
            }
        }.getOrDefault(false)
    }

    private fun cleanupOldUpdateFiles() {
        runCatching {
            updatesDir.listFiles()?.forEach { file ->
                if (file.isFile) file.delete()
            }
        }
    }

    companion object {
        private const val UPDATES_DIR_NAME = "updates"
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        private const val MAX_REDIRECTS = 5
        private const val PROGRESS_EMIT_INTERVAL_MS = 250L
        private const val MIN_VALID_APK_BYTES = 100_000L

        internal fun isTrustedGitHubHost(host: String?): Boolean {
            val h = host?.trim()?.lowercase().orEmpty()
            return h == "github.com" || h.endsWith(".githubusercontent.com")
        }
    }
}
