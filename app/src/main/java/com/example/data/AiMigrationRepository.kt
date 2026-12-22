package com.example.data

import android.util.Log
import com.example.model.BuildErrorRepairPlan
import com.example.model.ChatMessage
import com.example.model.ComponentMappingItem
import com.example.model.ExeAiInsight
import com.example.model.GeminiConnectionStatus
import com.example.model.PeAnalysisReport
import com.example.model.SourceMigrationPlan
import com.example.model.ZipInspectionReport
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseStoppedException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "AiMigrationRepo"
private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val HEALTH_CHECK_TIMEOUT_MS = 15_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

/**
 * Reusable Gemini AI migration service powered by Firebase AI Logic + App Check.
 * No GEMINI_API_KEY is stored or exposed in client code or the APK.
 */
class AiMigrationRepository {

    private val systemPrompt = """
        You are EXE2APK AI, a senior Windows-to-Android migration architect.
        Strict honesty rules:
        - NEVER claim an arbitrary Windows .exe/.msi binary can be converted or decompiled directly into a native Android APK.
        - Clearly distinguish between emulation (Winlator, Wine, Box64/Box86, DOSBox) and true Android rebuilding from source code.
        - Provide accurate, practical engineering recommendations with clear risk notes.
    """.trimIndent()

    // --- Structured JSON Schemas ---
    private val exeInsightSchema = Schema.obj(
        properties = mapOf(
            "executiveSummary" to Schema.string("Concise 2-3 sentence assessment of the Windows binary"),
            "compatibilityRating" to Schema.enumeration(listOf("High", "Moderate", "Low", "Unsupported"), "Wine/Winlator likelihood"),
            "recommendedRuntime" to Schema.string("Recommended runtime or migration path"),
            "winlatorSettings" to Schema.array(Schema.string(), "Specific Winlator/Wine/Box64 settings"),
            "potentialBlockers" to Schema.array(Schema.string(), "Likely DLL, DirectX, driver, or packer blockers"),
            "androidAlternatives" to Schema.array(Schema.string(), "Realistic Android rebuilding or web wrapper alternatives"),
            "honestyDisclaimer" to Schema.string("Explicit reminder that raw .exe files are not converted into APKs")
        )
    )

    private val sourcePlanSchema = Schema.obj(
        properties = mapOf(
            "feasibilitySummary" to Schema.string("Realistic summary of migrating this source archive to Android"),
            "effortLevel" to Schema.enumeration(listOf("Low", "Medium", "High"), "Estimated migration effort"),
            "recommendedStack" to Schema.array(Schema.string(), "Kotlin, Jetpack Compose, and Android library recommendations"),
            "componentMappings" to Schema.array(
                Schema.obj(
                    properties = mapOf(
                        "sourceComponent" to Schema.string("Original file/module/UI pattern"),
                        "androidEquivalent" to Schema.string("Target Kotlin/Compose component"),
                        "notes" to Schema.string("Key porting notes or caveats")
                    )
                ),
                "Key mappings from source components to Compose equivalents"
            ),
            "migrationPhases" to Schema.array(Schema.string(), "Sequential engineering phases"),
            "securityChecklist" to Schema.array(Schema.string(), "Security and Google Play policy items")
        )
    )

    private val connectionTestSchema = Schema.obj(
        properties = mapOf(
            "status" to Schema.enumeration(listOf("ok"), "Connection health indicator"),
            "message" to Schema.string("Brief confirmation sentence")
        )
    )

    private val errorRepairSchema = Schema.obj(
        properties = mapOf(
            "rootCause" to Schema.string("Clear explanation of the root build failure"),
            "severity" to Schema.enumeration(listOf("Critical", "High", "Medium", "Low"), "Issue severity"),
            "affectedLocation" to Schema.string("File, Gradle task, or line reference if visible"),
            "fixSteps" to Schema.array(Schema.string(), "Ordered actionable fix steps"),
            "suggestedCommandOrSnippet" to Schema.string("Exact Gradle command or Kotlin/Gradle patch snippet"),
            "preventionTip" to Schema.string("How to prevent this failure in CI or local builds")
        )
    )

    private fun createTextModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            },
            systemInstruction = content { text(systemPrompt) }
        )

    private fun createJsonModel(modelName: String, level: ThinkingLevel, schema: Schema, maxTokens: Int = 4096): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = schema
                maxOutputTokens = maxTokens
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            },
            systemInstruction = content { text(systemPrompt) }
        )

    // Lazy initialization so Firebase.ai is only evaluated on first request
    private val primaryChatModel by lazy { createTextModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW) }
    private val fallbackChatModel by lazy { createTextModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL) }

    private val primaryExeJsonModel by lazy { createJsonModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW, exeInsightSchema) }
    private val fallbackExeJsonModel by lazy { createJsonModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL, exeInsightSchema) }

    private val primarySourceJsonModel by lazy { createJsonModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW, sourcePlanSchema, maxTokens = 6144) }
    private val fallbackSourceJsonModel by lazy { createJsonModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL, sourcePlanSchema, maxTokens = 6144) }

    private val healthCheckModel by lazy { createJsonModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL, connectionTestSchema, maxTokens = 1024) }
    private val primaryErrorRepairModel by lazy { createJsonModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW, errorRepairSchema) }
    private val fallbackErrorRepairModel by lazy { createJsonModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL, errorRepairSchema) }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun collectJsonWithFailover(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        prompt: String
    ): Pair<String, String> {
        try {
            val raw = withTimeout(PRIMARY_TIMEOUT_MS) {
                val sb = StringBuilder()
                primary.generateContentStream(prompt).collect { chunk ->
                    sb.append(chunk.text.orEmpty())
                }
                sb.toString()
            }
            if (raw.isNotBlank()) return raw to PRIMARY_MODEL_NAME
            throw IllegalStateException("Primary Gemini model returned an empty JSON response.")
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary structured JSON timed out; failing over to $FALLBACK_MODEL_NAME", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary structured JSON hit transient error; failing over to $FALLBACK_MODEL_NAME", e)
        }

        val fallbackRaw = withTimeout(FALLBACK_TIMEOUT_MS) {
            val sb = StringBuilder()
            fallback.generateContentStream(prompt).collect { chunk ->
                sb.append(chunk.text.orEmpty())
            }
            sb.toString()
        }
        if (fallbackRaw.isBlank()) {
            throw IllegalStateException("Gemini returned an empty structured JSON response.")
        }
        return fallbackRaw to FALLBACK_MODEL_NAME
    }

    suspend fun explainExeStructured(report: PeAnalysisReport): ExeAiInsight {
        val prompt = """
            Analyze this static Windows binary inspection report and populate the structured JSON fields.
            NEVER claim the binary can be converted directly into a native Android APK.
            - File: ${report.fileName} (${report.fileSizeBytes} bytes, MIME: ${report.reportedMimeType})
            - Format: ${report.fileFormat}
            - Architecture: ${report.architecture}
            - Subsystem: ${report.subsystem}
            - .NET CLR Assembly: ${report.dotNetAssembly}
            - Installer Hint: ${report.installerHint ?: "None detected"}
            - Packer Hint: ${report.packedHint ?: "None detected"}
            - Sections: ${report.sections.joinToString { it.name }.ifBlank { "None" }}
            - PE Import Table DLLs: ${report.peImportTableDlls.joinToString().ifBlank { "None parsed" }}
            - Combined DLL References: ${report.detectedImports.joinToString().ifBlank { "None detected" }}
            - Dependency Categories: ${report.dependencyCategories.joinToString().ifBlank { "None classified" }}
            - Suggested Winlator Baseline: ${report.winlatorConfig.entries.joinToString { "${it.key}=${it.value}" }.ifBlank { "None" }}
            - Heuristic Compatibility Score: ${report.compatibilityScore}/100 (${report.compatibilityVerdict})
        """.trimIndent()

        val (rawJson, modelUsed) = collectJsonWithFailover(primaryExeJsonModel, fallbackExeJsonModel, prompt)
        val json = JSONObject(rawJson)
        return ExeAiInsight(
            executiveSummary = json.optString("executiveSummary", "Static PE analysis completed."),
            compatibilityRating = json.optString("compatibilityRating", "Moderate"),
            recommendedRuntime = json.optString("recommendedRuntime", report.recommendedRuntime),
            winlatorSettings = json.optJSONArray("winlatorSettings").toStringList(),
            potentialBlockers = json.optJSONArray("potentialBlockers").toStringList(),
            androidAlternatives = json.optJSONArray("androidAlternatives").toStringList(),
            honestyDisclaimer = json.optString(
                "honestyDisclaimer",
                "Raw Windows .exe/.msi binaries cannot be directly converted into native Android .apk files."
            ),
            rawJson = rawJson,
            modelUsed = modelUsed
        )
    }

    suspend fun planSourceMigrationStructured(
        report: ZipInspectionReport,
        userGoal: String
    ): SourceMigrationPlan {
        val snippetBlock = report.codeSnippets.entries.joinToString("\n\n") { (path, content) ->
            "--- FILE: $path ---\n${content.take(1800)}"
        }
        val prompt = """
            Build a structured Android (Kotlin + Jetpack Compose + Material 3) migration plan JSON for this source ZIP archive.
            Do NOT claim compiled binaries can be reverse-engineered into source code.
            - Archive: ${report.fileName} (${report.totalEntries} entries, ${report.totalUncompressedBytes / 1024} KB uncompressed)
            - Detected Stack: ${report.detectedStack}
            - Programming Languages: ${report.languageBreakdown.entries.joinToString { "${it.key} (${it.value})" }.ifBlank { "None detected" }}
            - Detected Dependencies: ${report.detectedDependencies.take(25).joinToString().ifBlank { "None detected" }}
            - Manifests: ${report.manifestFiles.joinToString().ifBlank { "None detected" }}
            - Blocked Zip Slip Entries: ${report.rejectedTraversalPaths.size}
            - User Goal: ${userGoal.ifBlank { "Rebuild as a modern native Android Jetpack Compose app" }}
            - Sample Tree: ${report.sampleFilePaths.take(20).joinToString(", ")}

            Inspected Code Snippets:
            ${snippetBlock.ifBlank { "(No text snippets captured)" }}
        """.trimIndent()

        val (rawJson, modelUsed) = collectJsonWithFailover(primarySourceJsonModel, fallbackSourceJsonModel, prompt)
        val json = JSONObject(rawJson)
        val mappingArray = json.optJSONArray("componentMappings") ?: JSONArray()
        val mappings = (0 until mappingArray.length()).mapNotNull { i ->
            val obj = mappingArray.optJSONObject(i) ?: return@mapNotNull null
            ComponentMappingItem(
                sourceComponent = obj.optString("sourceComponent", ""),
                androidEquivalent = obj.optString("androidEquivalent", ""),
                notes = obj.optString("notes", "")
            )
        }
        return SourceMigrationPlan(
            feasibilitySummary = json.optString("feasibilitySummary", "Migration plan ready."),
            effortLevel = json.optString("effortLevel", "Medium"),
            recommendedStack = json.optJSONArray("recommendedStack").toStringList(),
            componentMappings = mappings,
            migrationPhases = json.optJSONArray("migrationPhases").toStringList(),
            securityChecklist = json.optJSONArray("securityChecklist").toStringList(),
            rawJson = rawJson,
            modelUsed = modelUsed
        )
    }

    suspend fun diagnoseBuildErrorStructured(
        logText: String,
        buildRoute: String
    ): BuildErrorRepairPlan {
        val clipped = logText.trim().take(6000)
        require(clipped.isNotEmpty()) { "Paste a Gradle or GitHub Actions error log first." }
        val prompt = """
            Analyze this Android/Gradle/GitHub Actions build log and return a structured JSON repair plan.
            Do NOT claim the build succeeded. Focus on concrete, safe fixes (never suggest disabling TLS or signing checks).
            - Build Route: $buildRoute
            - Log Snippet:
            $clipped
        """.trimIndent()
        val (rawJson, modelUsed) = collectJsonWithFailover(primaryErrorRepairModel, fallbackErrorRepairModel, prompt)
        val json = JSONObject(rawJson)
        return BuildErrorRepairPlan(
            rootCause = json.optString("rootCause", "Build failure detected; review the stacktrace lines."),
            severity = json.optString("severity", "High"),
            affectedLocation = json.optString("affectedLocation", "See stacktrace"),
            fixSteps = json.optJSONArray("fixSteps").toStringList(),
            suggestedCommandOrSnippet = json.optString("suggestedCommandOrSnippet", ""),
            preventionTip = json.optString("preventionTip", "Run gradle assembleDebug --stacktrace locally before pushing."),
            rawJson = rawJson,
            modelUsed = modelUsed
        )
    }

    suspend fun testConnection(): GeminiConnectionStatus {
        val start = System.currentTimeMillis()
        val prompt = "Confirm connectivity for EXE2APK AI by returning status 'ok' and a short readiness message."
        val raw = withTimeout(HEALTH_CHECK_TIMEOUT_MS) {
            val sb = StringBuilder()
            healthCheckModel.generateContentStream(prompt).collect { chunk ->
                sb.append(chunk.text.orEmpty())
            }
            sb.toString()
        }
        val elapsed = System.currentTimeMillis() - start
        if (raw.isBlank()) {
            throw IllegalStateException("Gemini responded with empty content.")
        }
        val json = JSONObject(raw)
        val ok = json.optString("status") == "ok"
        return GeminiConnectionStatus(
            connected = ok,
            modelUsed = FALLBACK_MODEL_NAME,
            latencyMs = elapsed,
            message = json.optString("message", "Gemini connection verified via Firebase AI Logic."),
            rawJson = raw
        )
    }

    fun streamAssistantChat(
        history: List<ChatMessage>,
        userMessage: String
    ): Flow<String> = flow {
        val sdkHistory = history.takeLast(12).map { msg ->
            content(if (msg.isUser) "user" else "model") { text(msg.text) }
        }
        val emitted = StringBuilder()
        var succeeded = false
        try {
            withTimeout(PRIMARY_TIMEOUT_MS) {
                val chat = primaryChatModel.startChat(history = sdkHistory)
                chat.sendMessageStream(userMessage).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        emitted.append(delta)
                        emit(emitted.toString())
                    }
                }
            }
            succeeded = true
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary chat timed out; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary chat hit transient error; failing over", e)
        }

        if (!succeeded) {
            emitted.clear()
            withTimeout(FALLBACK_TIMEOUT_MS) {
                val chat = fallbackChatModel.startChat(history = sdkHistory)
                chat.sendMessageStream(userMessage).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        emitted.append(delta)
                        emit(emitted.toString())
                    }
                }
            }
        }

        if (emitted.isBlank()) {
            throw IllegalStateException("Gemini returned an empty reply.")
        }
    }

    companion object {
        fun friendlyErrorMessage(error: Throwable): String {
            val raw = error.message.orEmpty()
            val lower = raw.lowercase()
            return when {
                error is TimeoutCancellationException || error is RequestTimeoutException ->
                    "Gemini request timed out. Check your connection and retry in a few seconds."
                error is QuotaExceededException || "429" in lower || "quota" in lower || "resource_exhausted" in lower ->
                    "Gemini quota or rate limit reached (HTTP 429). Wait briefly and try again."
                error is ResponseStoppedException ->
                    "Gemini stopped before finishing the response (output token limit reached). Try a smaller archive or shorter prompt."
                "app check" in lower || "403" in lower ->
                    "App Check attestation failed (HTTP 403). Ensure Firebase AI Logic is provisioned for this app build."
                "503" in lower || "unavailable" in lower || "overloaded" in lower ->
                    "Gemini service is temporarily busy (HTTP 503). Automatic fallback also failed; retry shortly."
                "network" in lower || "unable to resolve host" in lower || "connect" in lower ->
                    "No network connection to Firebase AI Logic. Verify internet access and retry."
                else -> error.localizedMessage ?: "Gemini request failed. Please try again."
            }
        }
    }
}

private fun JSONArray?.toStringList(): List<String> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { optString(it).takeIf(String::isNotBlank) }
}
