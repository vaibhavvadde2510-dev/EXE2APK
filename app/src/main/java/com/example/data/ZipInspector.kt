package com.example.data

import android.content.Context
import android.net.Uri
import com.example.model.ZipInspectionReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URI
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * Safe in-memory ZIP archive inspector with Zip Slip path traversal protection,
 * entry count limits, and decompression size guards. Never writes untrusted files to disk.
 */
object ZipInspector {
    private const val MAX_ENTRIES = 1200
    private const val MAX_TOTAL_UNCOMPRESSED_BYTES = 120L * 1024L * 1024L // 120 MB
    private const val MAX_SINGLE_SNIPPET_BYTES = 4096
    private const val MAX_SNIPPET_FILES = 6

    private val MANIFEST_FILENAMES = setOf(
        "package.json", "index.html", "vite.config.ts", "vite.config.js",
        "tsconfig.json", "androidmanifest.xml", "build.gradle", "build.gradle.kts",
        "pom.xml", "requirements.txt", "pyproject.toml", "cargo.toml", "pubspec.yaml",
        "capacitor.config.json", "manifest.json", "cmakelists.txt"
    )

    private val CODE_EXTENSIONS = setOf(
        "kt", "java", "ts", "tsx", "js", "jsx", "html", "css", "json", "py", "cs", "xml", "gradle", "kts"
    )

    suspend fun inspectUri(
        context: Context,
        uri: Uri,
        maxCompressedSizeBytes: Long
    ): Result<ZipInspectionReport> = withContext(Dispatchers.IO) {
        try {
            val fileName = PeAnalyzer.sanitizeFileName(PeAnalyzer.queryDisplayName(context, uri))
            val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            if (ext != "zip") {
                return@withContext Result.failure(
                    IllegalArgumentException("Unsupported archive '.$ext'. Please select a .zip source project.")
                )
            }

            // Read digest + enforce compressed size cap
            val digest = MessageDigest.getInstance("SHA-256")
            var compressedBytes = 0L
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val r = stream.read(buf)
                    if (r == -1) break
                    compressedBytes += r
                    if (compressedBytes > maxCompressedSizeBytes) {
                        return@withContext Result.failure(
                            IllegalArgumentException(
                                "ZIP exceeds maximum limit of ${maxCompressedSizeBytes / (1024 * 1024)} MB."
                            )
                        )
                    }
                    digest.update(buf, 0, r)
                }
            } ?: return@withContext Result.failure(IllegalStateException("Unable to open ZIP archive."))

            val sha256 = digest.digest().joinToString("") { "%02x".format(it) }

            val rejectedPaths = mutableListOf<String>()
            val manifestFiles = mutableListOf<String>()
            val samplePaths = mutableListOf<String>()
            val snippets = linkedMapOf<String, String>()
            val warnings = mutableListOf<String>()
            val languageCounts = linkedMapOf<String, Int>()
            val dependencies = linkedSetOf<String>()
            val externalHosts = linkedSetOf<String>()

            var entryCount = 0
            var totalUncompressed = 0L
            var hasIndexHtml = false
            var hasPackageJson = false
            var hasCsharp = false
            var hasPython = false
            var hasReactOrWeb = false
            var hasFlutter = false
            var hasAndroid = false
            var hasCpp = false
            var htmlFileCount = 0
            var cssFileCount = 0
            var jsFileCount = 0
            var hasInlineScript = false

            context.contentResolver.openInputStream(uri)?.use { raw ->
                ZipInputStream(raw).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        entryCount++
                        if (entryCount > MAX_ENTRIES) {
                            warnings.add("Entry inspection stopped at $MAX_ENTRIES files (safety limit).")
                            break
                        }

                        val rawName = entry.name
                        if (isUnsafePath(rawName)) {
                            rejectedPaths.add(rawName.take(120))
                            zis.closeEntry()
                            entry = zis.nextEntry
                            continue
                        }

                        if (!entry.isDirectory) {
                            val cleanName = rawName.removePrefix("./")
                            val inGeneratedDir = cleanName.contains("node_modules/") ||
                                cleanName.contains("/dist/") ||
                                cleanName.contains("/build/")
                            val baseName = cleanName.substringAfterLast('/').lowercase(Locale.ROOT)
                            val entryExt = baseName.substringAfterLast('.', "")

                            if (!inGeneratedDir) {
                                extensionToLanguage(entryExt)?.let { lang ->
                                    languageCounts[lang] = (languageCounts[lang] ?: 0) + 1
                                }
                                when (entryExt) {
                                    "html", "htm" -> htmlFileCount++
                                    "css", "scss", "sass" -> cssFileCount++
                                    "js", "mjs", "cjs", "jsx", "ts", "tsx" -> jsFileCount++
                                }
                            }

                            if (baseName == "index.html") hasIndexHtml = true
                            if (baseName == "package.json") hasPackageJson = true
                            if (entryExt in setOf("cs", "csproj", "sln")) hasCsharp = true
                            if (entryExt == "py" || baseName == "requirements.txt") hasPython = true
                            if (entryExt in setOf("tsx", "jsx", "ts", "js", "html", "htm", "css")) hasReactOrWeb = true
                            if (baseName == "pubspec.yaml" || entryExt == "dart") hasFlutter = true
                            if (baseName == "androidmanifest.xml" || entryExt == "kt") hasAndroid = true
                            if (entryExt in setOf("cpp", "hpp", "c") || baseName == "cmakelists.txt") hasCpp = true

                            if (baseName in MANIFEST_FILENAMES || entryExt in setOf("csproj", "sln")) {
                                manifestFiles.add(cleanName)
                            }
                            if (samplePaths.size < 25) samplePaths.add(cleanName)

                            val isWebAssetForInspect = !inGeneratedDir && entryExt in setOf("html", "htm", "css", "js", "ts", "tsx", "jsx")
                            val isManifestForDeps = !inGeneratedDir && (
                                baseName in setOf("package.json", "requirements.txt", "build.gradle", "build.gradle.kts", "pubspec.yaml") ||
                                    entryExt == "csproj"
                                )
                            val shouldCaptureSnippet = snippets.size < MAX_SNIPPET_FILES &&
                                (baseName in MANIFEST_FILENAMES || entryExt in CODE_EXTENSIONS) &&
                                !inGeneratedDir
                            val shouldBuffer = shouldCaptureSnippet || isManifestForDeps || (isWebAssetForInspect && externalHosts.size < 20)

                            val snippetOut = if (shouldBuffer) ByteArrayOutputStream() else null
                            val maxBufBytes = if (isManifestForDeps) 64 * 1024 else MAX_SINGLE_SNIPPET_BYTES
                            val buf = ByteArray(8192)
                            var entryBytes = 0L
                            while (true) {
                                val read = zis.read(buf)
                                if (read == -1) break
                                entryBytes += read
                                totalUncompressed += read
                                if (totalUncompressed > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                                    warnings.add("Uncompressed size guard (${MAX_TOTAL_UNCOMPRESSED_BYTES / (1024 * 1024)} MB) reached; stopped early.")
                                    break
                                }
                                if (snippetOut != null && snippetOut.size() < maxBufBytes) {
                                    val remain = maxBufBytes - snippetOut.size()
                                    snippetOut.write(buf, 0, minOf(read, remain))
                                }
                            }

                            if (snippetOut != null && snippetOut.size() > 0) {
                                val text = snippetOut.toString(Charsets.UTF_8.name())
                                    .replace('\u0000', ' ')
                                    .trim()
                                if (text.isNotBlank()) {
                                    if (shouldCaptureSnippet) {
                                        snippets[cleanName] = text.take(MAX_SINGLE_SNIPPET_BYTES)
                                    }
                                    if (isManifestForDeps && dependencies.size < 40) {
                                        extractDependencies(baseName, entryExt, text, dependencies)
                                    }
                                    if (isWebAssetForInspect) {
                                        if (entryExt in setOf("html", "htm") &&
                                            Regex("<script(?![^>]*\\bsrc=)[^>]*>", RegexOption.IGNORE_CASE).containsMatchIn(text)
                                        ) {
                                            hasInlineScript = true
                                        }
                                        extractExternalHosts(text, externalHosts)
                                    }
                                }
                            }

                            if (totalUncompressed > MAX_TOTAL_UNCOMPRESSED_BYTES) break
                        }

                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }

            if (rejectedPaths.isNotEmpty()) {
                warnings.add("Blocked ${rejectedPaths.size} unsafe ZIP path traversal entry/entries.")
            }

            val detectedStack = when {
                hasAndroid -> "Existing Android (Kotlin / Gradle)"
                hasFlutter -> "Flutter (Dart)"
                hasCsharp -> "C# / .NET / WinForms / WPF"
                hasPackageJson && hasIndexHtml -> "Web App (Vite / React / Node + HTML)"
                hasIndexHtml -> "Static Web Site (HTML / CSS / JS)"
                hasReactOrWeb -> "JavaScript / TypeScript Project"
                hasPython -> "Python Application"
                hasCpp -> "C / C++ Native Project"
                else -> "General Source Archive"
            }

            val sortedLanguages = languageCounts.entries
                .sortedByDescending { it.value }
                .associate { it.key to it.value }

            Result.success(
                ZipInspectionReport(
                    fileName = fileName,
                    fileSizeBytes = compressedBytes,
                    sha256Hash = sha256,
                    totalEntries = entryCount,
                    totalUncompressedBytes = totalUncompressed,
                    rejectedTraversalPaths = rejectedPaths,
                    detectedStack = detectedStack,
                    manifestFiles = manifestFiles.take(20),
                    sampleFilePaths = samplePaths,
                    codeSnippets = snippets,
                    languageBreakdown = sortedLanguages,
                    detectedDependencies = dependencies.take(40),
                    htmlFileCount = htmlFileCount,
                    cssFileCount = cssFileCount,
                    jsFileCount = jsFileCount,
                    hasInlineScript = hasInlineScript,
                    detectedExternalHosts = externalHosts.take(15),
                    hasIndexHtml = hasIndexHtml,
                    hasPackageJson = hasPackageJson,
                    warnings = warnings
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Blocks absolute paths, Windows drive letters, backslashes, and '..' directory traversal. */
    fun isUnsafePath(entryName: String): Boolean {
        if (entryName.isBlank()) return true
        val normalized = entryName.replace('\\', '/')
        if (normalized.startsWith("/") || normalized.contains("..")) return true
        if (Regex("^[a-zA-Z]:").containsMatchIn(normalized)) return true
        if (normalized.contains('\u0000')) return true
        return false
    }

    private fun extensionToLanguage(ext: String): String? = when (ext) {
        "kt", "kts" -> "Kotlin"
        "java" -> "Java"
        "ts", "tsx" -> "TypeScript"
        "js", "jsx", "mjs", "cjs" -> "JavaScript"
        "html", "htm" -> "HTML"
        "css", "scss", "sass" -> "CSS"
        "cs" -> "C#"
        "py" -> "Python"
        "dart" -> "Dart"
        "cpp", "cc", "cxx", "c", "h", "hpp" -> "C/C++"
        "xml" -> "XML"
        "json" -> "JSON"
        "rs" -> "Rust"
        "go" -> "Go"
        else -> null
    }

    private fun extractDependencies(
        baseName: String,
        ext: String,
        content: String,
        out: MutableSet<String>
    ) {
        when {
            baseName == "package.json" -> runCatching {
                val obj = JSONObject(content)
                obj.optJSONObject("dependencies")?.keys()?.forEach { out.add("npm:$it") }
                obj.optJSONObject("devDependencies")?.keys()?.forEach { out.add("npm-dev:$it") }
            }
            baseName == "requirements.txt" -> {
                content.lineSequence()
                    .map { it.trim() }
                    .filter { it.isNotBlank() && !it.startsWith("#") }
                    .take(20)
                    .forEach { out.add("pip:${it.take(50)}") }
            }
            baseName == "build.gradle" || baseName == "build.gradle.kts" -> {
                Regex("(?:implementation|api)\\s*\\(?\\s*[\"']([^\"']+)[\"']").findAll(content)
                    .take(20)
                    .forEach { out.add("gradle:${it.groupValues[1]}") }
            }
            ext == "csproj" -> {
                Regex("PackageReference\\s+Include=\"([^\"]+)\"").findAll(content)
                    .take(20)
                    .forEach { out.add("nuget:${it.groupValues[1]}") }
            }
            baseName == "pubspec.yaml" -> {
                Regex("^\\s{2}([a-zA-Z0-9_]+):\\s*", RegexOption.MULTILINE).findAll(content)
                    .map { it.groupValues[1] }
                    .filter { it !in setOf("sdk", "flutter", "uses-material-design", "version", "name") }
                    .take(20)
                    .forEach { out.add("pub:$it") }
            }
        }
    }

    private fun extractExternalHosts(content: String, out: MutableSet<String>) {
        if (out.size >= 15) return
        Regex("https?://([a-zA-Z0-9.-]+\\.[a-zA-Z]{2,})(?::\\d+)?").findAll(content)
            .take(15)
            .forEach { match ->
                val host = match.groupValues[1].lowercase(Locale.ROOT)
                if (host !in setOf("localhost", "www.w3.org", "schemas.android.com")) {
                    out.add(host)
                }
            }
    }
}
