package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

data class GitHubCommitSummary(
    val shaShort: String,
    val message: String,
    val author: String,
    val dateLabel: String,
    val htmlUrl: String
)

data class GitHubRepoOverview(
    val fullName: String,
    val description: String,
    val defaultBranch: String,
    val visibility: String,
    val stars: Int,
    val forks: Int,
    val openIssues: Int,
    val lastPushedAt: String,
    val repoUrl: String,
    val releasesUrl: String,
    val actionsUrl: String,
    val commitsUrl: String,
    val remoteReleases: List<AppReleaseNote>,
    val remoteTags: List<AppReleaseNote>,
    val recentCommits: List<GitHubCommitSummary>,
    val fetchedAtMillis: Long
)

data class AppReleaseNote(
    val versionName: String,
    val releaseDate: String,
    val title: String,
    val highlights: List<String>,
    val releaseUrl: String? = null,
    val apkDownloadUrl: String? = null,
    val isFromRemote: Boolean = false,
    val buildNumber: Int? = null,
    val isActionsBuild: Boolean = false
) {
    val normalizedVersion: String
        get() = AppUpdateManager.normalizeVersion(versionName)

    val displayVersionLabel: String
        get() = when {
            isActionsBuild && buildNumber != null -> "Build #$buildNumber"
            buildNumber != null && !normalizedVersion.endsWith(".$buildNumber") ->
                "v$normalizedVersion (Build #$buildNumber)"
            else -> "v$normalizedVersion"
        }
}

sealed class UpdateCheckState {
    data object Idle : UpdateCheckState()
    data object Checking : UpdateCheckState()
    data class UpToDate(
        val currentVersion: String,
        val latestVersion: String,
        val history: List<AppReleaseNote>,
        val checkedAtMillis: Long,
        val detailNote: String
    ) : UpdateCheckState()

    data class UpdateAvailable(
        val currentVersion: String,
        val latestRelease: AppReleaseNote,
        val history: List<AppReleaseNote>,
        val checkedAtMillis: Long
    ) : UpdateCheckState()

    data class Error(
        val message: String,
        val currentVersion: String,
        val history: List<AppReleaseNote>,
        val checkedAtMillis: Long
    ) : UpdateCheckState()
}

object AppUpdateManager {

    const val REPO_OWNER = "vasantharaidu"
    const val REPO_NAME = "contrapay"
    const val REPO_BASE_URL = "https://github.com/$REPO_OWNER/$REPO_NAME"
    const val RELEASES_PAGE_URL = "$REPO_BASE_URL/releases"
    const val LATEST_RELEASE_PAGE_URL = "$RELEASES_PAGE_URL/latest"
    const val ACTIONS_PAGE_URL = "$REPO_BASE_URL/actions"
    const val COMMITS_PAGE_URL = "$REPO_BASE_URL/commits"
    private const val REPO_API_URL = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME"
    private const val RELEASES_API_URL = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases?per_page=100"
    private const val RELEASES_ATOM_URL = "$REPO_BASE_URL/releases.atom"
    private const val TAGS_API_URL = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/tags?per_page=100"
    private const val ACTIONS_RUNS_API_URL = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/actions/runs?status=success&per_page=20"
    private const val COMMITS_API_URL = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/commits?per_page=10"

    val bundledVersionHistory: List<AppReleaseNote> = listOf(
        AppReleaseNote(
            versionName = "1.8.0",
            releaseDate = "Dec 2026",
            title = "Smart Monthly Budget Planner, Archive Backups, Account Recovery & Reliable App Updates",
            highlights = listOf(
                "Upgraded Monthly Budget Planner: copy existing budgets or recurring bills as a clean reference (never copying paid details), adjust amounts inline, and mark Mandatory vs Optional expenses.",
                "Auto-Archive Before Clear Data: every personal ledger reset automatically saves a cloud archive snapshot you can inspect and restore anytime.",
                "Added Delete Account with Member User ID preservation & archived data recovery when signing back in.",
                "Improved App Update checker with rate-limit fallback and moved Admin Login strictly to the Sign-In page."
            ),
            releaseUrl = RELEASES_PAGE_URL
        ),
        AppReleaseNote(
            versionName = "1.7.0",
            releaseDate = "Dec 2026",
            title = "Charts & Trends, Online Purchase, Bill Attachment, By Person, Home Hub & FAQ/Feedback",
            highlights = listOf(
                "Added Charts & Spending Insights with Monthly (6M/12M) & Yearly trend charts, Category Donut, and Online Purchase tracking.",
                "Added 'Spent By (Person in Budget)' tracking and a dedicated 'By Person' chart showing who spent more or less.",
                "Auto-attach scanned paper bills & UPI screenshots to expenses with full-screen bill viewer & receipt sharing.",
                "Upgraded App Home with 1-tap Quick Actions, added step-by-step instructions during Google Signup, searchable FAQ, and cloud-backed Feedback & Star Ratings."
            ),
            releaseUrl = RELEASES_PAGE_URL
        ),
        AppReleaseNote(
            versionName = "1.6.1",
            releaseDate = "Dec 2026",
            title = "Daily Running Expenses (Newspaper, Milk, Tea) & Spent/Remaining",
            highlights = listOf(
                "Added Daily frequency for running household expenses (e.g., Newspaper, Daily Milk, Tea) that cannot be marked as Paid.",
                "Log daily spends anytime with live Budget, Spent, and Remaining (or Over by) amounts and progress bars.",
                "Upgraded all Monthly, Weekly, and Occasion budget cards to clearly show Budget, Spent, and Remaining amounts."
            ),
            releaseUrl = RELEASES_PAGE_URL
        ),
        AppReleaseNote(
            versionName = "1.6.0",
            releaseDate = "Dec 2026",
            title = "Auto & Manual Updates + Version History",
            highlights = listOf(
                "Added Auto-Check on launch and Manual Update checker powered by GitHub Releases.",
                "Added persistent Version History timeline showing every release and changelog.",
                "One-tap links to official GitHub Releases and APK Actions builds with Play-safe browser handoff."
            ),
            releaseUrl = RELEASES_PAGE_URL
        ),
        AppReleaseNote(
            versionName = "1.5.0",
            releaseDate = "Dec 2026",
            title = "Monthly, Weekly & Occasion Budgets + Fresh Start",
            highlights = listOf(
                "Added Monthly (with month picker & 1-tap Repull from previous month), Weekly, and Occasion/Event budgets (Marriage, Trip, Festival, Home Function, Custom).",
                "Added direct + Add Expense and full Edit controls on every budget and recurring bill without double-counting.",
                "Smart deduplication when reloading Excel/Notepad recurring bills (auto-skips exact matches and updates changed amounts).",
                "Added Clear All Data & Start Fresh in Profile with confirmation dialog."
            ),
            releaseUrl = RELEASES_PAGE_URL
        ),
        AppReleaseNote(
            versionName = "1.4.0",
            releaseDate = "Dec 2026",
            title = "Executive Monthly Excel Reconciliation Workbook",
            highlights = listOf(
                "Premium 5-sheet .xlsx Excel workbook export with live =SUM() formulas, frozen headers, and INR formatting.",
                "Added Month Picker (specific month or All Time) for Executive Summary, Cashbook, Budgets, Contra Net-Off, and Shared Groups."
            ),
            releaseUrl = RELEASES_PAGE_URL
        ),
        AppReleaseNote(
            versionName = "1.3.0",
            releaseDate = "Dec 2026",
            title = "Excel/Notepad Recurring Importer & Actual Paid Tracking",
            highlights = listOf(
                "Import recurring bills directly from Excel (.xlsx), CSV, or Notepad (.txt) with downloadable template.",
                "Track Budget vs Actual Paid on every recurring bill with instant variance indicators."
            ),
            releaseUrl = RELEASES_PAGE_URL
        ),
        AppReleaseNote(
            versionName = "1.2.0",
            releaseDate = "Dec 2026",
            title = "UPI QR & Receipt Scanner + Weekly Recurring Bills",
            highlights = listOf(
                "CameraX + ML Kit scanner to scan UPI QR codes or printed receipts (or pick from Gallery) and auto-fill expenses.",
                "Added Weekly recurring bills with quick presets for Milk, Fruits, and Veggies."
            ),
            releaseUrl = RELEASES_PAGE_URL
        ),
        AppReleaseNote(
            versionName = "1.1.0",
            releaseDate = "Dec 2026",
            title = "Shared Expense Groups & Instant Invite Codes",
            highlights = listOf(
                "Create and join shared expense groups (Trips, Roommates, Family, Office) with real-time cloud sync.",
                "Group expense splitting, settlement confirmation flow, archive protection, and WhatsApp/native invite sharing."
            ),
            releaseUrl = RELEASES_PAGE_URL
        ),
        AppReleaseNote(
            versionName = "1.0.0",
            releaseDate = "Dec 2026",
            title = "ContraPay Core Cashbook & Contra Net-Off",
            highlights = listOf(
                "Paise-exact Varavu (Credit) & Selavu (Debit) personal cashbook with 4 starter wallets.",
                "One-Tap Mutual Contra Net-Off, +91 WhatsApp reminders, UPI payment deep links, and 10 Theme Studio packs."
            ),
            releaseUrl = RELEASES_PAGE_URL
        )
    )

    fun currentInstalledVersion(): String = BuildConfig.VERSION_NAME

    fun currentInstalledVersionCode(): Int = BuildConfig.VERSION_CODE

    fun normalizeVersion(raw: String): String =
        raw.trim().removePrefix("v").removePrefix("V")

    /**
     * Compares two semantic version strings (e.g. "v1.6.24" vs "1.6.23" or "1.8.0+24" vs "1.8.0+23").
     * Returns > 0 if [a] is newer than [b], < 0 if older, 0 if equal.
     */
    fun compareVersions(a: String, b: String): Int {
        val partsA = normalizeVersion(a)
            .split(".", "-", "_", "+", " ", "(", ")")
            .mapNotNull { seg -> seg.filter { it.isDigit() }.toIntOrNull() }
        val partsB = normalizeVersion(b)
            .split(".", "-", "_", "+", " ", "(", ")")
            .mapNotNull { seg -> seg.filter { it.isDigit() }.toIntOrNull() }

        val maxLen = maxOf(partsA.size, partsB.size, 3)
        for (i in 0 until maxLen) {
            val va = partsA.getOrElse(i) { 0 }
            val vb = partsB.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    /**
     * Determines whether [remote] is strictly newer than the installed app version / build number.
     * Supports both formal GitHub Releases/Tags (semantic version + optional buildNumber)
     * and GitHub Actions APK builds (compared directly against BuildConfig.VERSION_CODE).
     */
    fun isRemoteNewer(
        remote: AppReleaseNote,
        currentVersion: String,
        currentVersionCode: Int
    ): Boolean {
        if (remote.isActionsBuild) {
            val remoteBuild = remote.buildNumber ?: return false
            return remoteBuild > currentVersionCode
        }
        val versionCmp = compareVersions(remote.versionName, currentVersion)
        if (versionCmp > 0) return true
        if (versionCmp == 0 && remote.buildNumber != null && remote.buildNumber > currentVersionCode) {
            return true
        }
        return false
    }

    /**
     * Picks the best available update candidate from discovered remote releases/tags and Actions runs.
     * Prefers formal GitHub Releases (with direct .apk attachment) over Actions workflow build links.
     */
    fun selectBestUpdateCandidate(
        releasesAndTags: List<AppReleaseNote>,
        actionsBuilds: List<AppReleaseNote>,
        currentVersion: String,
        currentVersionCode: Int
    ): AppReleaseNote? {
        val newestRelease = releasesAndTags.maxWithOrNull { x, y ->
            val cmp = compareVersions(x.versionName, y.versionName)
            if (cmp != 0) cmp
            else (x.buildNumber ?: 0).compareTo(y.buildNumber ?: 0)
        }
        val newestAction = actionsBuilds
            .filter { it.buildNumber != null }
            .maxByOrNull { it.buildNumber ?: 0 }

        val releaseIsNewer = newestRelease != null &&
            isRemoteNewer(newestRelease, currentVersion, currentVersionCode)
        val actionIsNewer = newestAction != null &&
            isRemoteNewer(newestAction, currentVersion, currentVersionCode)

        return when {
            releaseIsNewer && actionIsNewer -> {
                val relBuild = newestRelease.buildNumber
                    ?: extractBuildHint(newestRelease.versionName, newestRelease.title)
                val actBuild = newestAction.buildNumber ?: 0
                // If an Actions build is strictly ahead of the latest published Release (e.g. build 24 vs release 23),
                // surface the newer build; otherwise prefer the Release with direct APK download.
                if (relBuild != null && actBuild > relBuild) newestAction else newestRelease
            }
            releaseIsNewer -> newestRelease
            actionIsNewer -> newestAction
            else -> null
        }
    }

    internal fun extractBuildHint(versionName: String, title: String = ""): Int? {
        val titleMatch = Regex("""(?:build|run)\s*#?\s*(\d+)""", RegexOption.IGNORE_CASE)
            .find(title)
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()
        if (titleMatch != null) return titleMatch

        val segments = normalizeVersion(versionName)
            .split(".", "-", "_", "+", " ", "(", ")")
            .mapNotNull { seg -> seg.filter { it.isDigit() }.toIntOrNull() }
        // e.g. 1.6.24 or 1.8.24 -> 24 when 3+ segments and patch >= 10
        return if (segments.size >= 3 && segments.last() > 0) segments.last() else null
    }

    fun isVerifiedContraPayUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val trimmed = url.trim()
        return trimmed.startsWith("$REPO_BASE_URL/") || trimmed == REPO_BASE_URL
    }

    fun openVerifiedUpdateUrl(context: Context, url: String): Result<Unit> = runCatching {
        val safeUrl = if (isVerifiedContraPayUrl(url)) url.trim() else RELEASES_PAGE_URL
        val uri = Uri.parse(safeUrl)
        val browsableIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(browsableIntent)
        } catch (_: Exception) {
            val plainIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(plainIntent)
            } catch (_: Exception) {
                val chooser = Intent.createChooser(plainIntent, "Open ContraPay Update").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
            }
        }
    }

    data class ShareDownloadInfo(
        val downloadUrl: String,
        val versionLabel: String,
        val isDirectApkFile: Boolean
    )

    fun resolveShareDownloadFromState(updateState: UpdateCheckState?): ShareDownloadInfo? {
        val candidates: List<AppReleaseNote> = when (updateState) {
            is UpdateCheckState.UpdateAvailable -> listOf(updateState.latestRelease) + updateState.history
            is UpdateCheckState.UpToDate -> updateState.history
            is UpdateCheckState.Error -> updateState.history
            else -> emptyList()
        }
        val directApkRelease = candidates.firstOrNull { !it.apkDownloadUrl.isNullOrBlank() && isVerifiedContraPayUrl(it.apkDownloadUrl) }
        if (directApkRelease != null) {
            return ShareDownloadInfo(
                downloadUrl = directApkRelease.apkDownloadUrl!!.trim(),
                versionLabel = directApkRelease.displayVersionLabel,
                isDirectApkFile = true
            )
        }
        val remoteRelease = candidates.firstOrNull { it.isFromRemote && !it.isActionsBuild && isVerifiedContraPayUrl(it.releaseUrl) }
        if (remoteRelease != null) {
            return ShareDownloadInfo(
                downloadUrl = remoteRelease.releaseUrl!!.trim(),
                versionLabel = remoteRelease.displayVersionLabel,
                isDirectApkFile = false
            )
        }
        return null
    }

    suspend fun fetchLatestShareDownloadInfo(
        cachedState: UpdateCheckState? = null
    ): ShareDownloadInfo = withContext(Dispatchers.IO) {
        try {
            resolveShareDownloadFromState(cachedState)?.let { cached ->
                if (cached.isDirectApkFile) return@withContext cached
            }

            val releases = runCatching { fetchGitHubReleases() }.getOrNull().orEmpty()
            val releaseWithApk = releases
                .sortedWith { a, b -> compareVersions(b.versionName, a.versionName) }
                .firstOrNull { !it.apkDownloadUrl.isNullOrBlank() && isVerifiedContraPayUrl(it.apkDownloadUrl) }
            if (releaseWithApk != null) {
                return@withContext ShareDownloadInfo(
                    downloadUrl = releaseWithApk.apkDownloadUrl!!.trim(),
                    versionLabel = releaseWithApk.displayVersionLabel,
                    isDirectApkFile = true
                )
            }

            val latestCandidate = (cachedState as? UpdateCheckState.UpdateAvailable)?.latestRelease
            if (latestCandidate != null) {
                val inferredTag = if (latestCandidate.isActionsBuild && latestCandidate.buildNumber != null) {
                    val basePrefix = normalizeVersion(currentInstalledVersion()).split(".").take(2).joinToString(".").ifBlank { "1.8" }
                    "v$basePrefix.${latestCandidate.buildNumber}"
                } else {
                    "v${latestCandidate.normalizedVersion}"
                }
                val expectedApkUrl = "$REPO_BASE_URL/releases/download/$inferredTag/ContraPay-$inferredTag.apk"
                if (isVerifiedContraPayUrl(expectedApkUrl) && isUrlReachable(expectedApkUrl)) {
                    return@withContext ShareDownloadInfo(
                        downloadUrl = expectedApkUrl,
                        versionLabel = latestCandidate.displayVersionLabel,
                        isDirectApkFile = true
                    )
                }
            }

            val latestRedirect = runCatching { fetchLatestReleaseViaRedirect() }.getOrNull()
            if (latestRedirect != null) {
                val tag = "v${latestRedirect.normalizedVersion}"
                val expectedApkUrl = "$REPO_BASE_URL/releases/download/$tag/ContraPay-$tag.apk"
                if (isVerifiedContraPayUrl(expectedApkUrl) && isUrlReachable(expectedApkUrl)) {
                    return@withContext ShareDownloadInfo(
                        downloadUrl = expectedApkUrl,
                        versionLabel = latestRedirect.displayVersionLabel,
                        isDirectApkFile = true
                    )
                }
                val safeReleaseUrl = latestRedirect.releaseUrl?.takeIf { isVerifiedContraPayUrl(it) } ?: LATEST_RELEASE_PAGE_URL
                return@withContext ShareDownloadInfo(
                    downloadUrl = safeReleaseUrl,
                    versionLabel = latestRedirect.displayVersionLabel,
                    isDirectApkFile = false
                )
            }

            resolveShareDownloadFromState(cachedState) ?: ShareDownloadInfo(
                downloadUrl = LATEST_RELEASE_PAGE_URL,
                versionLabel = "v${normalizeVersion(currentInstalledVersion())}",
                isDirectApkFile = false
            )
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (_: Throwable) {
            resolveShareDownloadFromState(cachedState) ?: ShareDownloadInfo(
                downloadUrl = LATEST_RELEASE_PAGE_URL,
                versionLabel = "v${normalizeVersion(currentInstalledVersion())}",
                isDirectApkFile = false
            )
        }
    }

    internal fun isUrlReachable(urlString: String): Boolean {
        val headOk = runCatching {
            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                instanceFollowRedirects = false
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", "ContraPay-Android/${BuildConfig.VERSION_NAME}")
            }
            try {
                conn.responseCode in 200..399
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(false)
        if (headOk) return true

        // Fallback to 1-byte Range GET in case proxy/CDN rejects HEAD
        return runCatching {
            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("Range", "bytes=0-0")
                setRequestProperty("User-Agent", "ContraPay-Android/${BuildConfig.VERSION_NAME}")
            }
            try {
                conn.responseCode in 200..399
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(false)
    }

    fun shareAppDownloadLink(
        context: Context,
        shareText: String,
        chooserTitle: String = "Share ContraPay App Download Link"
    ): Result<Unit> = runCatching {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Download ContraPay App")
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    suspend fun checkForUpdates(
        currentVersion: String = currentInstalledVersion(),
        currentVersionCode: Int = currentInstalledVersionCode()
    ): UpdateCheckState = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        var hadAnyRemoteSuccess = false
        var hadRateLimit = false
        var hadNetworkFailure = false
        val collectedReleases = mutableListOf<AppReleaseNote>()
        val collectedActionsBuilds = mutableListOf<AppReleaseNote>()

        // 1. Official GitHub Releases API (up to 100 releases, includes direct .apk download URLs)
        runCatching { fetchGitHubReleases() }
            .onSuccess { list ->
                if (list != null) {
                    hadAnyRemoteSuccess = true
                    collectedReleases.addAll(list)
                }
            }
            .onFailure { err ->
                if (err.message?.contains("403") == true) hadRateLimit = true
                hadNetworkFailure = true
            }

        // 2. Zero-rate-limit GitHub Releases Atom feed (works even under 60/hr API rate limit and includes prereleases)
        if (collectedReleases.isEmpty()) {
            runCatching { fetchReleasesViaAtomFeed() }
                .onSuccess { list ->
                    if (list != null) {
                        hadAnyRemoteSuccess = true
                        collectedReleases.addAll(list)
                    }
                }
                .onFailure { hadNetworkFailure = true }
        }

        // 3. Zero-rate-limit GitHub /releases/latest redirect fallback
        if (collectedReleases.isEmpty()) {
            runCatching { fetchLatestReleaseViaRedirect() }
                .onSuccess { latest ->
                    if (latest != null) {
                        hadAnyRemoteSuccess = true
                        collectedReleases.add(latest)
                    }
                }
                .onFailure { hadNetworkFailure = true }
        }

        // 4. Git Tags API (up to 100 tags) if a version tag exists without a formal GitHub Release
        if (collectedReleases.isEmpty()) {
            runCatching { fetchGitHubTags() }
                .onSuccess { tags ->
                    if (tags != null) {
                        hadAnyRemoteSuccess = true
                        collectedReleases.addAll(tags)
                    }
                }
                .onFailure { err ->
                    if (err.message?.contains("403") == true) hadRateLimit = true
                    hadNetworkFailure = true
                }
        }

        // 5. Also check latest successful GitHub Actions APK builds so a newer build (e.g. Build #24
        //    vs installed Build #23) is detected even before a formal GitHub Release is published.
        runCatching { fetchSuccessfulActionsBuilds() }
            .onSuccess { runs ->
                if (runs != null) {
                    hadAnyRemoteSuccess = true
                    collectedActionsBuilds.addAll(runs)
                }
            }
            .onFailure { err ->
                if (err.message?.contains("403") == true) hadRateLimit = true
            }

        val merged = mergeReleaseHistories(collectedReleases, bundledVersionHistory)
        val bestUpdate = selectBestUpdateCandidate(
            releasesAndTags = collectedReleases,
            actionsBuilds = collectedActionsBuilds,
            currentVersion = currentVersion,
            currentVersionCode = currentVersionCode
        )

        if (bestUpdate != null) {
            return@withContext UpdateCheckState.UpdateAvailable(
                currentVersion = currentVersion,
                latestRelease = bestUpdate,
                history = merged,
                checkedAtMillis = now
            )
        }

        val newestRemoteRelease = collectedReleases.maxWithOrNull { x, y ->
            compareVersions(x.versionName, y.versionName)
        }
        val newestActionBuild = collectedActionsBuilds.maxByOrNull { it.buildNumber ?: 0 }

        if (hadAnyRemoteSuccess) {
            val latestLabel = newestRemoteRelease?.normalizedVersion
                ?: newestActionBuild?.buildNumber?.let { "Build #$it" }
                ?: normalizeVersion(currentVersion)
            return@withContext UpdateCheckState.UpToDate(
                currentVersion = currentVersion,
                latestVersion = latestLabel,
                history = merged,
                checkedAtMillis = now,
                detailNote = "You are running the latest version of ContraPay (v${normalizeVersion(currentVersion)}, Build #$currentVersionCode)."
            )
        }

        val errorMsg = when {
            hadRateLimit -> "Update server rate limit reached temporarily. Please wait a minute and tap Check for Updates Now."
            hadNetworkFailure -> "Could not reach the update server. Check your internet connection and tap Check for Updates Now."
            else -> "Unable to verify the latest release right now. Please tap Check for Updates Now to retry."
        }
        UpdateCheckState.Error(
            message = errorMsg,
            currentVersion = currentVersion,
            history = merged,
            checkedAtMillis = now
        )
    }

    /**
     * Zero-rate-limit fallback: parses GitHub's public Atom feed (/releases.atom).
     * Never hits the 60/hr unauthenticated GitHub REST API cap and includes prereleases.
     */
    private fun fetchReleasesViaAtomFeed(): List<AppReleaseNote>? {
        val conn = (URL(RELEASES_ATOM_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Accept", "application/atom+xml, application/xml, text/xml")
            setRequestProperty("User-Agent", "ContraPay-Android/${BuildConfig.VERSION_NAME}")
        }
        return try {
            val code = conn.responseCode
            if (code in 200..299) {
                val xml = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
                parseReleasesAtom(xml)
            } else if (code == 404) {
                null
            } else {
                throw IllegalStateException("Atom feed responded with HTTP $code")
            }
        } finally {
            conn.disconnect()
        }
    }

    internal fun parseReleasesAtom(xml: String): List<AppReleaseNote> {
        if (xml.isBlank()) return emptyList()
        val entryRegex = Regex("<entry>(.*?)</entry>", setOf(RegexOption.DOT_MATCHES_ALL))
        val linkRegex = Regex("""<link[^>]*href="([^"]+/releases/tag/([^"]+))"[^>]*/?>""")
        val titleRegex = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.DOT_MATCHES_ALL))
        val updatedRegex = Regex("<updated>(.*?)</updated>")

        val results = mutableListOf<AppReleaseNote>()
        entryRegex.findAll(xml).forEach { match ->
            val block = match.groupValues[1]
            val linkMatch = linkRegex.find(block) ?: return@forEach
            val href = linkMatch.groupValues[1].trim()
            val rawTag = linkMatch.groupValues[2].substringBefore("?").trim()
            if (rawTag.isBlank() || !rawTag.any { it.isDigit() }) return@forEach

            val rawTitle = titleRegex.find(block)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                .replace("&amp;", "&")
                .ifBlank { "ContraPay $rawTag" }
            val updatedRaw = updatedRegex.find(block)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            val dateLabel = if (updatedRaw.length >= 10) updatedRaw.substring(0, 10) else "Published"
            val safeUrl = if (isVerifiedContraPayUrl(href)) href else "$REPO_BASE_URL/releases/tag/$rawTag"

            results.add(
                AppReleaseNote(
                    versionName = normalizeVersion(rawTag),
                    releaseDate = dateLabel,
                    title = rawTitle,
                    highlights = listOf("Official release $rawTag ready to download."),
                    releaseUrl = safeUrl,
                    apkDownloadUrl = null,
                    isFromRemote = true,
                    buildNumber = extractBuildHint(rawTag, rawTitle)
                )
            )
        }
        return results
    }

    private fun fetchSuccessfulActionsBuilds(): List<AppReleaseNote>? {
        val body = httpGetJson(ACTIONS_RUNS_API_URL) ?: return null
        return parseActionsRunsJson(body)
    }

    internal fun parseActionsRunsJson(body: String): List<AppReleaseNote> {
        if (body.isBlank()) return emptyList()
        val root = JSONObject(body)
        val runs = root.optJSONArray("workflow_runs") ?: return emptyList()
        val results = mutableListOf<AppReleaseNote>()
        for (i in 0 until runs.length()) {
            val obj = runs.optJSONObject(i) ?: continue
            val conclusion = obj.optString("conclusion", "").trim()
            if (!conclusion.equals("success", ignoreCase = true)) continue
            val runNumber = obj.optInt("run_number", 0)
            if (runNumber <= 0) continue
            val workflowName = obj.optString("name", "").trim()
            val isApkWorkflow = workflowName.isBlank() ||
                workflowName.contains("apk", ignoreCase = true) ||
                workflowName.contains("build", ignoreCase = true) ||
                workflowName.contains("contrapay", ignoreCase = true)
            if (!isApkWorkflow) continue

            val htmlUrl = obj.optString("html_url", "").takeIf { isVerifiedContraPayUrl(it) } ?: ACTIONS_PAGE_URL
            val updatedRaw = obj.optString("updated_at", "").trim()
            val dateLabel = if (updatedRaw.length >= 10) updatedRaw.substring(0, 10) else "Latest Build"
            val commitMsg = obj.optJSONObject("head_commit")
                ?.optString("message", "")
                ?.lineSequence()
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
                .ifBlank { "Latest ContraPay build #$runNumber" }

            results.add(
                AppReleaseNote(
                    versionName = "Build #$runNumber",
                    releaseDate = dateLabel,
                    title = "ContraPay Build #$runNumber",
                    highlights = listOf(commitMsg),
                    releaseUrl = htmlUrl,
                    apkDownloadUrl = null,
                    isFromRemote = true,
                    buildNumber = runNumber,
                    isActionsBuild = true
                )
            )
        }
        return results
    }

    /**
     * Zero-rate-limit fallback: calls /releases/latest without following redirects.
     * GitHub responds with 302 Location: .../releases/tag/vX.Y.Z when a public release exists.
     */
    private fun fetchLatestReleaseViaRedirect(): AppReleaseNote? {
        val conn = (URL("$RELEASES_PAGE_URL/latest").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = false
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("User-Agent", "ContraPay-Android/${BuildConfig.VERSION_NAME}")
        }
        return try {
            val code = conn.responseCode
            val location = conn.getHeaderField("Location").orEmpty().trim()
            if (code in 300..399 && location.contains("/releases/tag/")) {
                val tag = location.substringAfterLast("/releases/tag/").substringBefore("?").trim()
                if (tag.isNotBlank() && tag.any { it.isDigit() }) {
                    val safeUrl = if (isVerifiedContraPayUrl(location)) location else "$REPO_BASE_URL/releases/tag/$tag"
                    AppReleaseNote(
                        versionName = normalizeVersion(tag),
                        releaseDate = "Latest Release",
                        title = "ContraPay $tag",
                        highlights = listOf("Latest official release $tag ready to download."),
                        releaseUrl = safeUrl,
                        apkDownloadUrl = null,
                        isFromRemote = true,
                        buildNumber = extractBuildHint(tag)
                    )
                } else {
                    null
                }
            } else {
                null
            }
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Admin-only live GitHub repository, releases, tags, and recent commits inspector.
     */
    suspend fun fetchAdminGitHubOverview(): Result<GitHubRepoOverview> = withContext(Dispatchers.IO) {
        runCatching {
            val repoBody = httpGetJson(REPO_API_URL)
            val repoObj = if (!repoBody.isNullOrBlank()) JSONObject(repoBody) else null
            val fullName = repoObj?.optString("full_name").takeUnless { it.isNullOrBlank() }
                ?: "$REPO_OWNER/$REPO_NAME"
            val description = repoObj?.optString("description").takeUnless { it.isNullOrBlank() || it == "null" }
                ?: "ContraPay Android household cashbook, budgets, bills & shared groups"
            val defaultBranch = repoObj?.optString("default_branch").takeUnless { it.isNullOrBlank() } ?: "main"
            val isPrivate = repoObj?.optBoolean("private", false) ?: false
            val visibility = if (isPrivate) "Private" else "Public"
            val stars = repoObj?.optInt("stargazers_count", 0) ?: 0
            val forks = repoObj?.optInt("forks_count", 0) ?: 0
            val openIssues = repoObj?.optInt("open_issues_count", 0) ?: 0
            val pushedRaw = repoObj?.optString("pushed_at").orEmpty().trim()
            val pushedLabel = if (pushedRaw.length >= 16) pushedRaw.substring(0, 16).replace("T", " ") + " UTC" else "Synced"

            val releases = runCatching { fetchGitHubReleases() }.getOrNull().orEmpty()
            val tags = runCatching { fetchGitHubTags() }.getOrNull().orEmpty()
            val commits = runCatching { fetchGitHubCommits() }.getOrDefault(emptyList())

            GitHubRepoOverview(
                fullName = fullName,
                description = description,
                defaultBranch = defaultBranch,
                visibility = visibility,
                stars = stars,
                forks = forks,
                openIssues = openIssues,
                lastPushedAt = pushedLabel,
                repoUrl = REPO_BASE_URL,
                releasesUrl = RELEASES_PAGE_URL,
                actionsUrl = ACTIONS_PAGE_URL,
                commitsUrl = COMMITS_PAGE_URL,
                remoteReleases = releases,
                remoteTags = tags,
                recentCommits = commits,
                fetchedAtMillis = System.currentTimeMillis()
            )
        }
    }

    private fun fetchGitHubCommits(): List<GitHubCommitSummary> {
        val body = httpGetJson(COMMITS_API_URL) ?: return emptyList()
        val arr = JSONArray(body)
        val result = mutableListOf<GitHubCommitSummary>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val sha = obj.optString("sha", "").trim()
            val commitObj = obj.optJSONObject("commit") ?: continue
            val rawMsg = commitObj.optString("message", "").trim()
            val firstLine = rawMsg.lineSequence().firstOrNull()?.trim().orEmpty().ifBlank { "Commit update" }
            val authorObj = commitObj.optJSONObject("author")
            val authorName = authorObj?.optString("name", "")?.trim().orEmpty().ifBlank { REPO_OWNER }
            val dateRaw = authorObj?.optString("date", "")?.trim().orEmpty()
            val dateLabel = if (dateRaw.length >= 10) dateRaw.substring(0, 10) else ""
            val htmlUrl = obj.optString("html_url", "").takeIf { isVerifiedContraPayUrl(it) } ?: COMMITS_PAGE_URL
            result.add(
                GitHubCommitSummary(
                    shaShort = sha.take(7).ifBlank { "HEAD" },
                    message = firstLine,
                    author = authorName,
                    dateLabel = dateLabel,
                    htmlUrl = htmlUrl
                )
            )
        }
        return result
    }

    private fun fetchGitHubReleases(): List<AppReleaseNote>? {
        val body = httpGetJson(RELEASES_API_URL) ?: return null
        val arr = JSONArray(body)
        val result = mutableListOf<AppReleaseNote>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.optBoolean("draft", false)) continue
            val tag = obj.optString("tag_name", "").trim()
            if (tag.isBlank()) continue
            val name = obj.optString("name", "").trim().ifBlank { "ContraPay $tag" }
            val publishedRaw = obj.optString("published_at", "").trim()
            val dateLabel = if (publishedRaw.length >= 10) publishedRaw.substring(0, 10) else "Published"
            val htmlUrl = obj.optString("html_url", "").takeIf { isVerifiedContraPayUrl(it) } ?: RELEASES_PAGE_URL
            val rawNotes = obj.optString("body", "").trim()
            val highlights = parseReleaseBullets(rawNotes)

            // Look for an attached .apk asset inside this release
            var apkUrl: String? = null
            val assets = obj.optJSONArray("assets")
            if (assets != null) {
                for (a in 0 until assets.length()) {
                    val assetObj = assets.optJSONObject(a) ?: continue
                    val assetName = assetObj.optString("name", "")
                    val downloadUrl = assetObj.optString("browser_download_url", "")
                    if (assetName.endsWith(".apk", ignoreCase = true) && isVerifiedContraPayUrl(downloadUrl)) {
                        apkUrl = downloadUrl
                        break
                    }
                }
            }

            result.add(
                AppReleaseNote(
                    versionName = normalizeVersion(tag),
                    releaseDate = dateLabel,
                    title = name,
                    highlights = highlights.ifEmpty { listOf("Official GitHub release $tag.") },
                    releaseUrl = htmlUrl,
                    apkDownloadUrl = apkUrl,
                    isFromRemote = true,
                    buildNumber = extractBuildHint(tag, name)
                )
            )
        }
        return result
    }

    private fun fetchGitHubTags(): List<AppReleaseNote>? {
        val body = httpGetJson(TAGS_API_URL) ?: return null
        val arr = JSONArray(body)
        val result = mutableListOf<AppReleaseNote>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val tag = obj.optString("name", "").trim()
            if (tag.isBlank() || !tag.any { it.isDigit() }) continue
            result.add(
                AppReleaseNote(
                    versionName = normalizeVersion(tag),
                    releaseDate = "Git Tag",
                    title = "ContraPay $tag",
                    highlights = listOf("Tagged build $tag available in repository releases / Actions."),
                    releaseUrl = "$REPO_BASE_URL/releases/tag/$tag",
                    apkDownloadUrl = null,
                    isFromRemote = true,
                    buildNumber = extractBuildHint(tag)
                )
            )
        }
        return result
    }

    private fun httpGetJson(urlString: String): String? {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "ContraPay-Android/${BuildConfig.VERSION_NAME}")
        }
        return try {
            val code = conn.responseCode
            if (code in 200..299) {
                BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
            } else if (code == 404) {
                null
            } else {
                throw IllegalStateException("Update service responded with HTTP $code")
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun parseReleaseBullets(rawBody: String): List<String> {
        if (rawBody.isBlank()) return emptyList()
        return rawBody
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { line ->
                line.removePrefix("- ")
                    .removePrefix("* ")
                    .removePrefix("• ")
                    .trim()
            }
            .filter { it.isNotBlank() }
            .take(8)
            .toList()
    }

    fun mergeReleaseHistories(
        remote: List<AppReleaseNote>,
        bundled: List<AppReleaseNote>
    ): List<AppReleaseNote> {
        val byVersion = LinkedHashMap<String, AppReleaseNote>()
        remote.forEach { item ->
            byVersion[item.normalizedVersion] = item
        }
        bundled.forEach { item ->
            val existing = byVersion[item.normalizedVersion]
            if (existing == null) {
                byVersion[item.normalizedVersion] = item
            } else if (existing.highlights.size <= 1 && item.highlights.size > 1) {
                // Enrich sparse tag/release notes with bundled changelog details while keeping remote URLs
                byVersion[item.normalizedVersion] = existing.copy(
                    title = item.title,
                    highlights = item.highlights
                )
            }
        }
        return byVersion.values.sortedWith { a, b ->
            compareVersions(b.versionName, a.versionName)
        }
    }
}
