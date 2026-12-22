package com.example.data

import com.example.model.ZipInspectionReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

data class GitHubWorkflowRun(
    val id: Long,
    val name: String,
    val status: String,        // queued, in_progress, completed
    val conclusion: String,    // success, failure, cancelled, skipped, or empty
    val headBranch: String,
    val headShaShort: String,
    val event: String,
    val updatedAt: String,
    val htmlUrl: String
) {
    val isCompletedSuccess: Boolean
        get() = status == "completed" && conclusion == "success"
    val isFailure: Boolean
        get() = status == "completed" && conclusion in setOf("failure", "timed_out", "action_required", "startup_failure")
}

data class GitHubJobStep(
    val number: Int,
    val name: String,
    val status: String,
    val conclusion: String
)

data class GitHubWorkflowJob(
    val id: Long,
    val name: String,
    val status: String,
    val conclusion: String,
    val htmlUrl: String,
    val steps: List<GitHubJobStep>
)

data class GitHubArtifact(
    val id: Long,
    val name: String,
    val sizeInBytes: Long,
    val expired: Boolean,
    val archiveDownloadUrl: String,
    val webUrl: String
)

data class GitHubRunDetails(
    val runId: Long,
    val jobs: List<GitHubWorkflowJob>,
    val artifacts: List<GitHubArtifact>
)

/**
 * Read-only HTTPS client for inspecting real public GitHub Actions workflow runs,
 * step logs/failure states, and real APK build artifacts.
 * Never fabricates build success or fake download URLs.
 */
object GitHubActionsClient {
    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 12_000
    private val REPO_REGEX = Regex("^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$")

    fun validateRepoSlug(raw: String): String? {
        val cleaned = raw.trim().removePrefix("https://github.com/").removeSuffix("/")
        return if (!REPO_REGEX.matches(cleaned)) {
            "Enter a public GitHub repository as owner/repo (e.g., octocat/hello-android)."
        } else null
    }

    fun normalizeRepoSlug(raw: String): String =
        raw.trim().removePrefix("https://github.com/").removeSuffix("/")

    suspend fun fetchRecentRuns(rawRepo: String): Result<List<GitHubWorkflowRun>> =
        withContext(Dispatchers.IO) {
            try {
                val repo = normalizeRepoSlug(rawRepo)
                val err = validateRepoSlug(repo)
                if (err != null) return@withContext Result.failure(IllegalArgumentException(err))

                val body = httpGet("https://api.github.com/repos/$repo/actions/runs?per_page=8")
                val root = JSONObject(body)
                val array = root.optJSONArray("workflow_runs") ?: return@withContext Result.success(emptyList())
                val runs = (0 until array.length()).map { idx ->
                    val o = array.getJSONObject(idx)
                    GitHubWorkflowRun(
                        id = o.getLong("id"),
                        name = o.optString("name", "Workflow Run"),
                        status = o.optString("status", "unknown"),
                        conclusion = if (o.isNull("conclusion")) "" else o.optString("conclusion", ""),
                        headBranch = o.optString("head_branch", "main"),
                        headShaShort = o.optString("head_sha", "").take(7),
                        event = o.optString("event", "push"),
                        updatedAt = o.optString("updated_at", ""),
                        htmlUrl = o.optString("html_url", "")
                    )
                }
                Result.success(runs)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun fetchRunDetails(rawRepo: String, runId: Long): Result<GitHubRunDetails> =
        withContext(Dispatchers.IO) {
            try {
                val repo = normalizeRepoSlug(rawRepo)
                val err = validateRepoSlug(repo)
                if (err != null) return@withContext Result.failure(IllegalArgumentException(err))

                val jobsJson = JSONObject(httpGet("https://api.github.com/repos/$repo/actions/runs/$runId/jobs"))
                val jobsArr = jobsJson.optJSONArray("jobs")
                val jobs = buildList {
                    if (jobsArr != null) {
                        for (i in 0 until jobsArr.length()) {
                            val j = jobsArr.getJSONObject(i)
                            val stepsArr = j.optJSONArray("steps")
                            val steps = buildList {
                                if (stepsArr != null) {
                                    for (s in 0 until stepsArr.length()) {
                                        val so = stepsArr.getJSONObject(s)
                                        add(
                                            GitHubJobStep(
                                                number = so.optInt("number", s + 1),
                                                name = so.optString("name", "Step"),
                                                status = so.optString("status", "unknown"),
                                                conclusion = if (so.isNull("conclusion")) "" else so.optString("conclusion", "")
                                            )
                                        )
                                    }
                                }
                            }
                            add(
                                GitHubWorkflowJob(
                                    id = j.getLong("id"),
                                    name = j.optString("name", "Job"),
                                    status = j.optString("status", "unknown"),
                                    conclusion = if (j.isNull("conclusion")) "" else j.optString("conclusion", ""),
                                    htmlUrl = j.optString("html_url", ""),
                                    steps = steps
                                )
                            )
                        }
                    }
                }

                val artifactsJson = JSONObject(httpGet("https://api.github.com/repos/$repo/actions/runs/$runId/artifacts"))
                val artArr = artifactsJson.optJSONArray("artifacts")
                val runWebUrl = "https://github.com/$repo/actions/runs/$runId"
                val artifacts = buildList {
                    if (artArr != null) {
                        for (i in 0 until artArr.length()) {
                            val a = artArr.getJSONObject(i)
                            add(
                                GitHubArtifact(
                                    id = a.getLong("id"),
                                    name = a.optString("name", "artifact"),
                                    sizeInBytes = a.optLong("size_in_bytes", 0L),
                                    expired = a.optBoolean("expired", true),
                                    archiveDownloadUrl = a.optString("archive_download_url", ""),
                                    webUrl = "$runWebUrl/artifacts/${a.getLong("id")}"
                                )
                            )
                        }
                    }
                }

                Result.success(GitHubRunDetails(runId = runId, jobs = jobs, artifacts = artifacts))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /**
     * Imports metadata, directory tree, languages, dependencies, and bounded manifest snippets
     * from a public GitHub repository over HTTPS (never executes downloaded code).
     */
    suspend fun importRepository(rawRepo: String): Result<ZipInspectionReport> =
        withContext(Dispatchers.IO) {
            try {
                val repo = normalizeRepoSlug(rawRepo)
                val err = validateRepoSlug(repo)
                if (err != null) return@withContext Result.failure(IllegalArgumentException(err))

                val repoMeta = JSONObject(httpGet("https://api.github.com/repos/$repo"))
                val defaultBranch = repoMeta.optString("default_branch", "main").ifBlank { "main" }
                val treeJson = JSONObject(httpGet("https://api.github.com/repos/$repo/git/trees/$defaultBranch?recursive=1"))
                val treeArr = treeJson.optJSONArray("tree")
                val languageCounts = linkedMapOf<String, Int>()
                val manifestFiles = mutableListOf<String>()
                val samplePaths = mutableListOf<String>()
                val snippets = linkedMapOf<String, String>()
                val dependencies = linkedSetOf<String>()
                var htmlCount = 0
                var cssCount = 0
                var jsCount = 0
                var hasIndexHtml = false
                var hasPackageJson = false
                var totalEntries = 0
                var totalBytes = 0L

                val manifestNames = setOf(
                    "package.json", "index.html", "build.gradle", "build.gradle.kts",
                    "androidmanifest.xml", "requirements.txt", "pubspec.yaml", "cmakelists.txt"
                )

                if (treeArr != null) {
                    for (i in 0 until minOf(treeArr.length(), 1500)) {
                        val item = treeArr.getJSONObject(i)
                        if (item.optString("type") != "blob") continue
                        val path = item.optString("path", "")
                        if (path.isBlank() || ZipInspector.isUnsafePath(path)) continue
                        if (path.contains("node_modules/") || path.contains("/dist/") || path.contains("/build/")) continue
                        totalEntries++
                        totalBytes += item.optLong("size", 0L)
                        val base = path.substringAfterLast('/').lowercase(Locale.ROOT)
                        val ext = base.substringAfterLast('.', "")
                        if (base == "index.html") hasIndexHtml = true
                        if (base == "package.json") hasPackageJson = true
                        when (ext) {
                            "html", "htm" -> htmlCount++
                            "css", "scss", "sass" -> cssCount++
                            "js", "jsx", "ts", "tsx" -> jsCount++
                        }
                        when (ext) {
                            "kt", "kts" -> languageCounts["Kotlin"] = (languageCounts["Kotlin"] ?: 0) + 1
                            "java" -> languageCounts["Java"] = (languageCounts["Java"] ?: 0) + 1
                            "ts", "tsx" -> languageCounts["TypeScript"] = (languageCounts["TypeScript"] ?: 0) + 1
                            "js", "jsx" -> languageCounts["JavaScript"] = (languageCounts["JavaScript"] ?: 0) + 1
                            "html", "htm" -> languageCounts["HTML"] = (languageCounts["HTML"] ?: 0) + 1
                            "css", "scss" -> languageCounts["CSS"] = (languageCounts["CSS"] ?: 0) + 1
                            "cs" -> languageCounts["C#"] = (languageCounts["C#"] ?: 0) + 1
                            "py" -> languageCounts["Python"] = (languageCounts["Python"] ?: 0) + 1
                            "dart" -> languageCounts["Dart"] = (languageCounts["Dart"] ?: 0) + 1
                            "cpp", "c", "h" -> languageCounts["C/C++"] = (languageCounts["C/C++"] ?: 0) + 1
                        }
                        if (base in manifestNames || ext == "csproj") manifestFiles.add(path)
                        if (samplePaths.size < 25) samplePaths.add(path)
                    }
                }

                // Fetch up to 4 small manifest snippets from raw.githubusercontent.com
                manifestFiles.take(4).forEach { mPath ->
                    runCatching {
                        val content = httpGet("https://raw.githubusercontent.com/$repo/$defaultBranch/$mPath").take(4096)
                        if (content.isNotBlank()) {
                            snippets[mPath] = content
                            if (mPath.endsWith("package.json", ignoreCase = true)) {
                                runCatching {
                                    val obj = JSONObject(content)
                                    obj.optJSONObject("dependencies")?.keys()?.forEach { dependencies.add("npm:$it") }
                                    obj.optJSONObject("devDependencies")?.keys()?.forEach { dependencies.add("npm-dev:$it") }
                                }
                            } else if (mPath.endsWith("requirements.txt", ignoreCase = true)) {
                                content.lineSequence().map { it.trim() }.filter { it.isNotBlank() && !it.startsWith("#") }
                                    .take(15).forEach { dependencies.add("pip:${it.take(40)}") }
                            }
                        }
                    }
                }

                val stack = when {
                    languageCounts.containsKey("Kotlin") && manifestFiles.any { it.contains("build.gradle") } -> "Existing Android (Kotlin / Gradle)"
                    languageCounts.containsKey("Dart") -> "Flutter (Dart)"
                    languageCounts.containsKey("C#") -> "C# / .NET"
                    hasPackageJson && hasIndexHtml -> "Web App (React / Vite / HTML)"
                    hasIndexHtml -> "Static Web Site (HTML / CSS / JS)"
                    languageCounts.containsKey("TypeScript") || languageCounts.containsKey("JavaScript") -> "JavaScript / TypeScript Project"
                    languageCounts.containsKey("Python") -> "Python Application"
                    languageCounts.containsKey("C/C++") -> "C / C++ Native Project"
                    else -> "GitHub Repository ($defaultBranch)"
                }

                val digest = MessageDigest.getInstance("SHA-256")
                    .digest("$repo@$defaultBranch:$totalEntries".toByteArray(Charsets.UTF_8))
                    .joinToString("") { "%02x".format(it) }

                Result.success(
                    ZipInspectionReport(
                        fileName = "${repo.replace('/', '_')}.github",
                        fileSizeBytes = totalBytes,
                        sha256Hash = digest,
                        totalEntries = totalEntries,
                        totalUncompressedBytes = totalBytes,
                        rejectedTraversalPaths = emptyList(),
                        detectedStack = stack,
                        manifestFiles = manifestFiles.take(20),
                        sampleFilePaths = samplePaths,
                        codeSnippets = snippets,
                        languageBreakdown = languageCounts.entries.sortedByDescending { it.value }.associate { it.key to it.value },
                        detectedDependencies = dependencies.take(30),
                        htmlFileCount = htmlCount,
                        cssFileCount = cssCount,
                        jsFileCount = jsCount,
                        hasIndexHtml = hasIndexHtml,
                        hasPackageJson = hasPackageJson,
                        warnings = listOf("Imported read-only from public GitHub repo '$repo' (branch '$defaultBranch').")
                    )
                )
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private fun httpGet(urlString: String): String {
        val url = URL(urlString)
        require(url.protocol == "https") { "Only HTTPS requests are permitted." }
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "EXE2APK-AI-Android")
        }
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let { BufferedReader(InputStreamReader(it)).use { r -> r.readText() } }.orEmpty()
            if (code !in 200..299) {
                val msg = when (code) {
                    404 -> "Repository or workflow run not found (HTTP 404). Verify it exists and is public."
                    403 -> "GitHub API rate limit reached or access denied (HTTP 403). Retry later."
                    else -> {
                        val apiMsg = runCatching { JSONObject(body).optString("message") }.getOrNull().orEmpty()
                        "GitHub API error (HTTP $code): ${apiMsg.ifBlank { conn.responseMessage }}"
                    }
                }
                throw IllegalStateException(msg)
            }
            return body
        } finally {
            conn.disconnect()
        }
    }
}
