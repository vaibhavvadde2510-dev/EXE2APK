package com.example.data

import android.content.Context
import android.net.Uri
import com.example.model.ApkPermissionItem
import com.example.model.ApkSecurityReport
import com.example.model.PermissionRisk
import com.example.model.VirusTotalHashResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * Pure static APK permission extractor and heuristic malware risk scanner.
 * Never installs, executes, or dynamically loads uploaded APKs.
 * Optionally performs read-only VirusTotal v3 SHA-256 hash lookups using an
 * ephemeral user-supplied API key (never persisted to disk or Firestore).
 */
object ApkSecurityAnalyzer {
    private const val MAX_ENTRIES = 4000
    private const val MAX_SCAN_DEX_BYTES = 8 * 1024 * 1024

    private val RESTRICTED_PERMS = setOf(
        "android.permission.READ_SMS",
        "android.permission.SEND_SMS",
        "android.permission.RECEIVE_SMS",
        "android.permission.READ_CALL_LOG",
        "android.permission.WRITE_CALL_LOG",
        "android.permission.PROCESS_OUTGOING_CALLS",
        "android.permission.MANAGE_EXTERNAL_STORAGE",
        "android.permission.REQUEST_INSTALL_PACKAGES",
        "android.permission.BIND_ACCESSIBILITY_SERVICE",
        "android.permission.BIND_DEVICE_ADMIN",
        "android.permission.QUERY_ALL_PACKAGES",
        "android.permission.SYSTEM_ALERT_WINDOW"
    )

    private val DANGEROUS_PERMS = setOf(
        "android.permission.CAMERA",
        "android.permission.RECORD_AUDIO",
        "android.permission.ACCESS_FINE_LOCATION",
        "android.permission.ACCESS_COARSE_LOCATION",
        "android.permission.ACCESS_BACKGROUND_LOCATION",
        "android.permission.READ_CONTACTS",
        "android.permission.WRITE_CONTACTS",
        "android.permission.READ_PHONE_STATE",
        "android.permission.CALL_PHONE",
        "android.permission.READ_MEDIA_IMAGES",
        "android.permission.READ_MEDIA_VIDEO",
        "android.permission.READ_MEDIA_AUDIO",
        "android.permission.READ_EXTERNAL_STORAGE",
        "android.permission.WRITE_EXTERNAL_STORAGE",
        "android.permission.POST_NOTIFICATIONS",
        "android.permission.BLUETOOTH_CONNECT",
        "android.permission.BLUETOOTH_SCAN"
    )

    private val SUSPICIOUS_SIGNATURES = listOf(
        "DexClassLoader" to "Dynamic code loading API (DexClassLoader) — Play Policy restricted",
        "PathClassLoader" to "Dynamic class loader reference",
        "Runtime.getRuntime" to "Shell/command execution call reference",
        "SmsManager" to "Programmatic SMS API reference",
        "su " to "Possible root-check or superuser command string",
        "http://" to "Cleartext HTTP endpoint reference detected in DEX strings",
        "addJavascriptInterface" to "WebView JavaScript bridge detected (review XSS exposure)",
        "setHostnameVerifier" to "Custom TLS hostname verifier detected (verify cert validation)"
    )

    suspend fun analyzeApkUri(
        context: Context,
        uri: Uri,
        maxSizeBytes: Long
    ): Result<ApkSecurityReport> = withContext(Dispatchers.IO) {
        try {
            val fileName = PeAnalyzer.sanitizeFileName(PeAnalyzer.queryDisplayName(context, uri))
            val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            if (ext !in setOf("apk", "aab", "zip")) {
                return@withContext Result.failure(
                    IllegalArgumentException("Unsupported file '.$ext'. Select an .apk or .aab archive.")
                )
            }

            val digest = MessageDigest.getInstance("SHA-256")
            var fileBytes = 0L
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val r = stream.read(buf)
                    if (r == -1) break
                    fileBytes += r
                    if (fileBytes > maxSizeBytes) {
                        return@withContext Result.failure(
                            IllegalArgumentException("APK exceeds maximum limit of ${maxSizeBytes / (1024 * 1024)} MB.")
                        )
                    }
                    digest.update(buf, 0, r)
                }
            } ?: return@withContext Result.failure(IllegalStateException("Unable to open selected APK."))

            val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
            val permsFound = linkedSetOf<String>()
            val sigFiles = mutableListOf<String>()
            val nativeLibs = mutableListOf<String>()
            val indicatorHits = linkedSetOf<String>()
            val warnings = mutableListOf<String>()
            var dexCount = 0
            var entryCount = 0
            var hasManifest = false
            var dexBytesScanned = 0

            context.contentResolver.openInputStream(uri)?.use { raw ->
                ZipInputStream(raw).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        entryCount++
                        if (entryCount > MAX_ENTRIES) {
                            warnings.add("Scan stopped at $MAX_ENTRIES ZIP entries (safety limit).")
                            break
                        }
                        val name = entry.name
                        if (!ZipInspector.isUnsafePath(name) && !entry.isDirectory) {
                            when {
                                name == "AndroidManifest.xml" || name.endsWith("/AndroidManifest.xml") -> {
                                    hasManifest = true
                                    val bytes = readBounded(zis, 1024 * 1024)
                                    extractPermissionsFromManifestBytes(bytes, permsFound)
                                }
                                name.endsWith(".dex") -> {
                                    dexCount++
                                    if (dexBytesScanned < MAX_SCAN_DEX_BYTES) {
                                        val maxForThis = minOf(2 * 1024 * 1024, MAX_SCAN_DEX_BYTES - dexBytesScanned)
                                        val bytes = readBounded(zis, maxForThis)
                                        dexBytesScanned += bytes.size
                                        val ascii = String(bytes, Charsets.ISO_8859_1)
                                        SUSPICIOUS_SIGNATURES.forEach { (needle, description) ->
                                            if (ascii.contains(needle)) indicatorHits.add(description)
                                        }
                                    }
                                }
                                name.startsWith("META-INF/") && (
                                    name.endsWith(".RSA") || name.endsWith(".DSA") ||
                                        name.endsWith(".EC") || name.endsWith(".SF")
                                    ) -> sigFiles.add(name.substringAfterLast('/'))
                                name.startsWith("lib/") && name.endsWith(".so") -> {
                                    if (nativeLibs.size < 25) nativeLibs.add(name.removePrefix("lib/"))
                                }
                            }
                        } else if (ZipInspector.isUnsafePath(name)) {
                            indicatorHits.add("Unsafe ZIP path traversal entry detected in archive")
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }

            if (!hasManifest) {
                warnings.add("AndroidManifest.xml not found — verify this is a valid Android APK/AAB.")
            }
            if (sigFiles.isEmpty()) {
                warnings.add("No v1 JAR signature files in META-INF (may be v2/v3 signed or unsigned).")
            }

            val permissionItems = permsFound.map { perm ->
                val short = perm.substringAfterLast('.')
                val (risk, guidance) = when {
                    perm in RESTRICTED_PERMS -> PermissionRisk.RESTRICTED to "Google Play restricted / high-sensitivity permission. Requires justification or safer alternative."
                    perm in DANGEROUS_PERMS -> PermissionRisk.DANGEROUS to "Runtime permission requiring explicit user prompt and justification."
                    else -> PermissionRisk.NORMAL to "Install-time normal permission."
                }
                ApkPermissionItem(perm, short, risk, guidance)
            }.sortedByDescending { it.risk.ordinal }

            val riskyCombos = buildList {
                val hasInternet = "android.permission.INTERNET" in permsFound
                if (hasInternet && ("android.permission.READ_SMS" in permsFound || "android.permission.RECEIVE_SMS" in permsFound)) {
                    add("INTERNET + SMS access (common SMS stealer / OTP exfiltration pattern)")
                }
                if (hasInternet && "android.permission.BIND_ACCESSIBILITY_SERVICE" in permsFound) {
                    add("INTERNET + Accessibility Service (elevated screen/input capture risk)")
                }
                if ("android.permission.REQUEST_INSTALL_PACKAGES" in permsFound && "android.permission.SYSTEM_ALERT_WINDOW" in permsFound) {
                    add("Install Packages + Overlay Window (dropper / tapjacking risk)")
                }
                if (hasInternet && "android.permission.READ_CONTACTS" in permsFound && "android.permission.ACCESS_FINE_LOCATION" in permsFound) {
                    add("INTERNET + Contacts + Precise Location (high privacy surface)")
                }
            }

            var riskScore = 0
            riskScore += permissionItems.count { it.risk == PermissionRisk.RESTRICTED } * 18
            riskScore += permissionItems.count { it.risk == PermissionRisk.DANGEROUS } * 6
            riskScore += indicatorHits.size * 10
            riskScore += riskyCombos.size * 22
            if (!hasManifest) riskScore += 15
            riskScore = riskScore.coerceIn(0, 100)

            val verdict = when {
                riskScore >= 60 -> "High Risk — Manual Security Audit Required"
                riskScore >= 30 -> "Moderate Risk — Review Permissions & Indicators"
                else -> "Low Heuristic Risk — Static Checks Clean"
            }

            warnings.add("Heuristic static scan only; it cannot replace Play Protect or a full sandboxed malware analysis.")

            Result.success(
                ApkSecurityReport(
                    fileName = fileName,
                    fileSizeBytes = fileBytes,
                    sha256Hash = sha256,
                    dexCount = dexCount,
                    nativeAbiLibs = nativeLibs,
                    permissions = permissionItems,
                    malwareIndicators = indicatorHits.toList(),
                    riskyCombinations = riskyCombos,
                    signatureFiles = sigFiles,
                    riskScore = riskScore,
                    riskVerdict = verdict,
                    warnings = warnings
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Optional read-only VirusTotal v3 hash lookup. Never uploads the APK binary. */
    suspend fun lookupVirusTotalHash(
        sha256: String,
        ephemeralApiKey: String
    ): Result<VirusTotalHashResult> = withContext(Dispatchers.IO) {
        val key = ephemeralApiKey.trim()
        if (key.isEmpty()) {
            return@withContext Result.failure(
                IllegalArgumentException("Enter your VirusTotal API key (used only in memory for this lookup, never stored).")
            )
        }
        val cleanHash = sha256.trim().lowercase(Locale.ROOT)
        if (!Regex("^[a-f0-9]{64}$").matches(cleanHash)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid SHA-256 hash."))
        }
        var conn: HttpURLConnection? = null
        try {
            val url = URL("https://www.virustotal.com/api/v3/files/$cleanHash")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12_000
                readTimeout = 12_000
                setRequestProperty("x-apikey", key)
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let { BufferedReader(InputStreamReader(it)).use { r -> r.readText() } }.orEmpty()
            when (code) {
                200 -> {
                    val stats = JSONObject(body)
                        .getJSONObject("data")
                        .getJSONObject("attributes")
                        .getJSONObject("last_analysis_stats")
                    val mal = stats.optInt("malicious", 0)
                    val sus = stats.optInt("suspicious", 0)
                    val harm = stats.optInt("harmless", 0)
                    val undet = stats.optInt("undetected", 0)
                    Result.success(
                        VirusTotalHashResult(
                            sha256 = cleanHash,
                            found = true,
                            maliciousCount = mal,
                            suspiciousCount = sus,
                            harmlessCount = harm,
                            undetectedCount = undet,
                            message = if (mal > 0 || sus > 0) "Flagged by $mal malicious / $sus suspicious engine(s)." else "No engines flagged this SHA-256 hash.",
                            permalink = "https://www.virustotal.com/gui/file/$cleanHash"
                        )
                    )
                }
                404 -> Result.success(
                    VirusTotalHashResult(
                        sha256 = cleanHash,
                        found = false,
                        maliciousCount = 0,
                        suspiciousCount = 0,
                        harmlessCount = 0,
                        undetectedCount = 0,
                        message = "Hash not found in VirusTotal database (file has not been previously submitted).",
                        permalink = "https://www.virustotal.com/gui/file/$cleanHash"
                    )
                )
                401, 403 -> Result.failure(IllegalStateException("VirusTotal rejected the API key (HTTP $code)."))
                429 -> Result.failure(IllegalStateException("VirusTotal rate limit reached (HTTP 429). Retry shortly."))
                else -> Result.failure(IllegalStateException("VirusTotal API error (HTTP $code)."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    private fun readBounded(zis: ZipInputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (out.size() < maxBytes) {
            val read = zis.read(buf, 0, minOf(buf.size, maxBytes - out.size()))
            if (read <= 0) break
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    /** Extracts android.permission.* strings from either text XML or binary AXML (UTF-8 / UTF-16LE). */
    private fun extractPermissionsFromManifestBytes(bytes: ByteArray, out: MutableSet<String>) {
        val permRegex = Regex("android\\.permission\\.[A-Z0-9_]{3,60}")
        val iso = String(bytes, Charsets.ISO_8859_1)
        permRegex.findAll(iso).forEach { out.add(it.value) }
        val utf16 = runCatching { String(bytes, Charsets.UTF_16LE) }.getOrDefault("")
        permRegex.findAll(utf16).forEach { out.add(it.value) }
    }
}
