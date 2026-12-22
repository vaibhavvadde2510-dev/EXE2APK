package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class WorkflowType(val wireName: String, val label: String, val shortLabel: String) {
    EXE_ANALYSIS("EXE_ANALYSIS", "EXE Compatibility Analysis", "EXE Analyze"),
    SOURCE_REBUILD("SOURCE_REBUILD", "Source-to-Android Rebuild", "Source Rebuild"),
    WEB_TO_APK("WEB_TO_APK", "Web-to-APK Wrapper", "Web-to-APK");

    companion object {
        fun fromWire(raw: String): WorkflowType =
            entries.firstOrNull { it.wireName == raw } ?: EXE_ANALYSIS
    }
}

enum class ProjectStatus(val wireName: String, val label: String) {
    ANALYZED("ANALYZED", "Analyzed"),
    PLAN_READY("PLAN_READY", "Plan Ready"),
    PROJECT_PACKAGED("PROJECT_PACKAGED", "ZIP Packaged"),
    DEMO("DEMO", "DEMO"),
    ERROR("ERROR", "Error");

    companion object {
        fun fromWire(raw: String): ProjectStatus =
            entries.firstOrNull { it.wireName == raw } ?: ANALYZED
    }
}

enum class BuildRoute(val wireName: String, val label: String) {
    LOCAL_GRADLE("LOCAL_GRADLE", "Windows Local Gradle"),
    GITHUB_ACTIONS("GITHUB_ACTIONS", "GitHub Actions CI");

    companion object {
        fun fromWire(raw: String): BuildRoute =
            entries.firstOrNull { it.wireName == raw } ?: LOCAL_GRADLE
    }
}

enum class BuildStatus(val wireName: String, val label: String) {
    GUIDE_READY("GUIDE_READY", "Guide Ready"),
    WORKFLOW_EXPORTED("WORKFLOW_EXPORTED", "Workflow Exported"),
    AWAITING_ARTIFACT("AWAITING_ARTIFACT", "Awaiting Artifact"),
    FAILED("FAILED", "Failed");

    companion object {
        fun fromWire(raw: String): BuildStatus =
            entries.firstOrNull { it.wireName == raw } ?: AWAITING_ARTIFACT
    }
}

enum class AppDestination(val label: String, val purpose: String) {
    DASHBOARD("Dashboard", "Project overview"),
    EXE_ANALYSIS("EXE Analyzer", "Inspect Windows files"),
    SOURCE_REBUILD("Android Rebuilder", "Migrate source code"),
    WEB_TO_APK("Web-to-APK", "Package web applications"),
    BUILD_CENTER("Build Center", "Windows and cloud builds"),
    SECURITY_SCAN("Security Lab", "APK permissions & malware scan"),
    BATCH_ANALYSIS("Batch Scan", "Multi-file project analysis"),
    ICON_GENERATOR("Icon Generator", "Adaptive launcher icons"),
    HISTORY("Project History", "Previous jobs"),
    AI_ASSISTANT("AI Assistant", "Gemini support"),
    SETTINGS("Settings", "Account and configuration"),
    HELP("Help & Docs", "Guides and security notes")
}

data class ChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String
)

sealed interface UiState<out T> {
    data object Idle : UiState<Nothing>
    data object Loading : UiState<Nothing>
    data class Streaming(val text: String) : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val organization: String = "",
    val preferredBuildRoute: String = BuildRoute.GITHUB_ACTIONS.wireName,
    val bio: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MigrationProject(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val workflow: String = WorkflowType.EXE_ANALYSIS.wireName,
    val status: String = ProjectStatus.ANALYZED.wireName,
    val sourceFileName: String = "",
    val sourceFileSizeBytes: Long = 0L,
    val sha256Hash: String = "",
    val architecture: String = "",
    val compatibilityLevel: String = "",
    val summary: String = "",
    val highlights: String = "",
    val aiReport: String = "",
    val demoSample: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class BuildJob(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val projectTitle: String = "",
    val route: String = BuildRoute.LOCAL_GRADLE.wireName,
    val status: String = BuildStatus.GUIDE_READY.wireName,
    val packageName: String = "",
    val appName: String = "",
    val artifactNote: String = "",
    val demoSample: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class PeSectionInfo(
    val name: String,
    val virtualSize: Long,
    val rawSize: Long,
    val characteristicsHex: String
)

data class PeAnalysisReport(
    val fileName: String,
    val fileSizeBytes: Long,
    val reportedMimeType: String = "application/octet-stream",
    val fileFormat: String,
    val sha256Hash: String,
    val validBinarySignature: Boolean,
    val architecture: String,
    val subsystem: String,
    val peType: String,
    val entryPointHex: String,
    val compileTimestampUtc: String,
    val dotNetAssembly: Boolean,
    val packedHint: String?,
    val installerHint: String?,
    val sections: List<PeSectionInfo>,
    val detectedImports: List<String>,
    val peImportTableDlls: List<String> = emptyList(),
    val dependencyCategories: List<String> = emptyList(),
    val winlatorConfig: Map<String, String> = emptyMap(),
    val compatibilityVerdict: String,
    val compatibilityScore: Int,
    val recommendedRuntime: String,
    val winlatorNotes: List<String>,
    val warnings: List<String>
)

data class ZipInspectionReport(
    val fileName: String,
    val fileSizeBytes: Long,
    val sha256Hash: String,
    val totalEntries: Int,
    val totalUncompressedBytes: Long,
    val rejectedTraversalPaths: List<String>,
    val detectedStack: String,
    val manifestFiles: List<String>,
    val sampleFilePaths: List<String>,
    val codeSnippets: Map<String, String>,
    val languageBreakdown: Map<String, Int> = emptyMap(),
    val detectedDependencies: List<String> = emptyList(),
    val htmlFileCount: Int = 0,
    val cssFileCount: Int = 0,
    val jsFileCount: Int = 0,
    val hasInlineScript: Boolean = false,
    val detectedExternalHosts: List<String> = emptyList(),
    val hasIndexHtml: Boolean,
    val hasPackageJson: Boolean,
    val warnings: List<String>
)

data class WebWrapperConfig(
    val appName: String = "My Web App",
    val packageName: String = "com.example.webapp",
    val targetUrl: String = "https://example.com",
    val enableJavaScript: Boolean = false,
    val enforceHttpsOnly: Boolean = true,
    val allowSameHostNavigationOnly: Boolean = true,
    val includeInternetPermission: Boolean = true,
    val enablePullToRefresh: Boolean = true,
    val versionName: String = "1.0.0",
    val versionCode: Int = 1,
    val accentHex: String = "#3B82F6"
)

data class GeneratedArtifact(
    val fileName: String,
    val localPath: String,
    val sizeBytes: Long,
    val description: String
)

data class ExeAiInsight(
    val executiveSummary: String,
    val compatibilityRating: String,
    val recommendedRuntime: String,
    val winlatorSettings: List<String>,
    val potentialBlockers: List<String>,
    val androidAlternatives: List<String>,
    val honestyDisclaimer: String,
    val rawJson: String,
    val modelUsed: String
) {
    fun toFormattedReport(): String = buildString {
        appendLine("## Executive Summary")
        appendLine(executiveSummary)
        appendLine()
        appendLine("- **Compatibility Rating:** $compatibilityRating")
        appendLine("- **Recommended Runtime:** $recommendedRuntime")
        appendLine("- **Model:** $modelUsed")
        appendLine()
        appendLine("## Winlator / Wine Settings")
        winlatorSettings.forEach { appendLine("- $it") }
        appendLine()
        appendLine("## Potential Blockers")
        potentialBlockers.forEach { appendLine("- $it") }
        appendLine()
        appendLine("## Android Migration Alternatives")
        androidAlternatives.forEach { appendLine("- $it") }
        appendLine()
        appendLine("> $honestyDisclaimer")
    }
}

data class ComponentMappingItem(
    val sourceComponent: String,
    val androidEquivalent: String,
    val notes: String
)

data class SourceMigrationPlan(
    val feasibilitySummary: String,
    val effortLevel: String,
    val recommendedStack: List<String>,
    val componentMappings: List<ComponentMappingItem>,
    val migrationPhases: List<String>,
    val securityChecklist: List<String>,
    val rawJson: String,
    val modelUsed: String
) {
    fun toFormattedMarkdown(): String = buildString {
        appendLine("# Android Migration Plan")
        appendLine()
        appendLine(feasibilitySummary)
        appendLine()
        appendLine("- **Estimated Effort:** $effortLevel")
        appendLine("- **Model:** $modelUsed")
        appendLine()
        appendLine("## Recommended Android Stack")
        recommendedStack.forEach { appendLine("- $it") }
        appendLine()
        appendLine("## Component Mapping")
        componentMappings.forEach { appendLine("- **${it.sourceComponent}** -> `${it.androidEquivalent}` (${it.notes})") }
        appendLine()
        appendLine("## Migration Phases")
        migrationPhases.forEachIndexed { idx, step -> appendLine("${idx + 1}. $step") }
        appendLine()
        appendLine("## Security & Play Policy Checklist")
        securityChecklist.forEach { appendLine("- [ ] $it") }
    }
}

data class GeminiConnectionStatus(
    val connected: Boolean,
    val modelUsed: String,
    val latencyMs: Long,
    val message: String,
    val rawJson: String = ""
)

enum class PermissionRisk { NORMAL, DANGEROUS, RESTRICTED }

data class ApkPermissionItem(
    val name: String,
    val shortName: String,
    val risk: PermissionRisk,
    val guidance: String
)

data class ApkSecurityReport(
    val fileName: String,
    val fileSizeBytes: Long,
    val sha256Hash: String,
    val dexCount: Int,
    val nativeAbiLibs: List<String>,
    val permissions: List<ApkPermissionItem>,
    val malwareIndicators: List<String>,
    val riskyCombinations: List<String>,
    val signatureFiles: List<String>,
    val riskScore: Int, // 0 (low risk) .. 100 (high risk)
    val riskVerdict: String,
    val warnings: List<String>
)

data class VirusTotalHashResult(
    val sha256: String,
    val found: Boolean,
    val maliciousCount: Int,
    val suspiciousCount: Int,
    val harmlessCount: Int,
    val undetectedCount: Int,
    val message: String,
    val permalink: String
)

data class BuildErrorRepairPlan(
    val rootCause: String,
    val severity: String,
    val affectedLocation: String,
    val fixSteps: List<String>,
    val suggestedCommandOrSnippet: String,
    val preventionTip: String,
    val rawJson: String,
    val modelUsed: String
)

data class BatchAnalysisItem(
    val fileName: String,
    val fileType: String,
    val fileSizeBytes: Long,
    val scoreOrRisk: String,
    val summary: String,
    val warning: Boolean = false
)
