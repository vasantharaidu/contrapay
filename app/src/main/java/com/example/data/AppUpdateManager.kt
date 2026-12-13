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
    val isFromRemote: Boolean = false
) {
    val normalizedVersion: String
        get() = AppUpdateManager.normalizeVersion(versionName)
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
    const val ACTIONS_PAGE_URL = "$REPO_BASE_URL/actions"
    const val COMMITS_PAGE_URL = "$REPO_BASE_URL/commits"
    private const val REPO_API_URL = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME"
    private const val RELEASES_API_URL = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases?per_page=20"
    private const val TAGS_API_URL = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/tags?per_page=15"
    private const val COMMITS_API_URL = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/commits?per_page=10"

    val bundledVersionHistory: List<AppReleaseNote> = listOf(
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

    fun normalizeVersion(raw: String): String =
        raw.trim().removePrefix("v").removePrefix("V")

    /**
     * Compares two semantic version strings (e.g. "v1.6.0" vs "1.5.2" or "1.10.0" vs "1.9.0").
     * Returns > 0 if [a] is newer than [b], < 0 if older, 0 if equal.
     */
    fun compareVersions(a: String, b: String): Int {
        val partsA = normalizeVersion(a)
            .split(".", "-", "_")
            .mapNotNull { seg -> seg.filter { it.isDigit() }.toIntOrNull() }
        val partsB = normalizeVersion(b)
            .split(".", "-", "_")
            .mapNotNull { seg -> seg.filter { it.isDigit() }.toIntOrNull() }

        val maxLen = maxOf(partsA.size, partsB.size, 3)
        for (i in 0 until maxLen) {
            val va = partsA.getOrElse(i) { 0 }
            val vb = partsB.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    fun isVerifiedContraPayUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val trimmed = url.trim()
        return trimmed.startsWith("$REPO_BASE_URL/") || trimmed == REPO_BASE_URL
    }

    fun openVerifiedUpdateUrl(context: Context, url: String): Result<Unit> = runCatching {
        val safeUrl = if (isVerifiedContraPayUrl(url)) url.trim() else RELEASES_PAGE_URL
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    suspend fun checkForUpdates(
        currentVersion: String = currentInstalledVersion()
    ): UpdateCheckState = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        try {
            val remoteReleases = fetchGitHubReleases()
            val merged = mergeReleaseHistories(remoteReleases, bundledVersionHistory)

            val newestRemote = remoteReleases.maxWithOrNull { x, y ->
                compareVersions(x.versionName, y.versionName)
            }

            if (newestRemote != null && compareVersions(newestRemote.versionName, currentVersion) > 0) {
                return@withContext UpdateCheckState.UpdateAvailable(
                    currentVersion = currentVersion,
                    latestRelease = newestRemote,
                    history = merged,
                    checkedAtMillis = now
                )
            }

            if (newestRemote != null) {
                return@withContext UpdateCheckState.UpToDate(
                    currentVersion = currentVersion,
                    latestVersion = newestRemote.normalizedVersion,
                    history = merged,
                    checkedAtMillis = now,
                    detailNote = "You are running the latest version of ContraPay."
                )
            }

            // Fallback: check git tags if a version tag was pushed without a formal release
            val tags = fetchGitHubTags()
            val newestTag = tags.maxWithOrNull { x, y ->
                compareVersions(x.versionName, y.versionName)
            }
            val mergedWithTags = mergeReleaseHistories(tags, bundledVersionHistory)

            if (newestTag != null && compareVersions(newestTag.versionName, currentVersion) > 0) {
                return@withContext UpdateCheckState.UpdateAvailable(
                    currentVersion = currentVersion,
                    latestRelease = newestTag,
                    history = mergedWithTags,
                    checkedAtMillis = now
                )
            }

            UpdateCheckState.UpToDate(
                currentVersion = currentVersion,
                latestVersion = normalizeVersion(currentVersion),
                history = mergedWithTags,
                checkedAtMillis = now,
                detailNote = "You are running the latest version of ContraPay."
            )
        } catch (_: Exception) {
            UpdateCheckState.Error(
                message = "Could not check for updates right now. Please check your internet connection and try again.",
                currentVersion = currentVersion,
                history = bundledVersionHistory,
                checkedAtMillis = now
            )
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

            val releases = runCatching { fetchGitHubReleases() }.getOrDefault(emptyList())
            val tags = runCatching { fetchGitHubTags() }.getOrDefault(emptyList())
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

    private fun fetchGitHubReleases(): List<AppReleaseNote> {
        val body = httpGetJson(RELEASES_API_URL) ?: return emptyList()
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
                    isFromRemote = true
                )
            )
        }
        return result
    }

    private fun fetchGitHubTags(): List<AppReleaseNote> {
        val body = httpGetJson(TAGS_API_URL) ?: return emptyList()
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
                    isFromRemote = true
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
