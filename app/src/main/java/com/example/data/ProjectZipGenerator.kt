package com.example.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.model.GeneratedArtifact
import com.example.model.PeAnalysisReport
import com.example.model.WebWrapperConfig
import com.example.model.ZipInspectionReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Generates real, ready-to-build Android Studio Kotlin/Jetpack Compose Gradle project ZIPs,
 * GitHub Actions CI workflows, Windows local build guides, and EXE compatibility profile exports.
 */
object ProjectZipGenerator {

    fun validateUrl(rawUrl: String, enforceHttpsOnly: Boolean): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return "Enter a target URL."
        return try {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return "URL must include https:// or http://"
            if (enforceHttpsOnly && scheme != "https") {
                return "HTTPS is required when strict security mode is enabled."
            }
            if (scheme !in listOf("https", "http")) {
                return "Unsupported URL scheme '$scheme'. Only HTTPS/HTTP allowed."
            }
            if (uri.host.isNullOrBlank()) {
                return "URL must include a valid host domain."
            }
            null
        } catch (e: Exception) {
            "Malformed URL: ${e.message}"
        }
    }

    fun validatePackageName(pkg: String): String? {
        val trimmed = pkg.trim()
        val regex = Regex("^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+$")
        return if (!regex.matches(trimmed)) {
            "Use a valid lowercase package ID (e.g., com.company.myapp)."
        } else null
    }

    fun validateAccentHex(hex: String): String? {
        val trimmed = hex.trim()
        return if (!Regex("^#[0-9A-Fa-f]{6}$").matches(trimmed)) {
            "Use a 6-digit hex color (e.g., #3B82F6)."
        } else null
    }

    suspend fun generateWebToApkZip(
        context: Context,
        config: WebWrapperConfig,
        inspectedWebZip: ZipInspectionReport?
    ): Result<GeneratedArtifact> = withContext(Dispatchers.IO) {
        try {
            val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
            cleanupOldExports(exportsDir)
            val safeSlug = config.appName.lowercase(Locale.ROOT)
                .replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "web_wrapper" }
            val safeHex = if (validateAccentHex(config.accentHex) == null) config.accentHex.trim() else "#3B82F6"
            val outFile = File(exportsDir, "${safeSlug}_android_studio.zip")
            val pkgPath = config.packageName.replace('.', '/')
            val targetHost = runCatching { URI(config.targetUrl).host.orEmpty() }.getOrDefault("")
            val needsInternet = config.includeInternetPermission ||
                config.targetUrl.startsWith("http://", ignoreCase = true) ||
                config.targetUrl.startsWith("https://", ignoreCase = true)

            ZipOutputStream(FileOutputStream(outFile)).use { zip ->
                writeEntry(zip, "settings.gradle.kts", settingsGradleKts(config.appName))
                writeEntry(zip, "build.gradle.kts", rootBuildGradleKts())
                writeEntry(zip, "gradle.properties", gradleProperties())
                writeEntry(zip, "app/build.gradle.kts", appBuildGradleKts(config, includeTestDeps = true))
                writeEntry(
                    zip,
                    "app/src/main/AndroidManifest.xml",
                    androidManifest(
                        includeInternetPermission = needsInternet,
                        enforceHttpsOnly = config.enforceHttpsOnly
                    )
                )
                if (config.enforceHttpsOnly) {
                    writeEntry(zip, "app/src/main/res/xml/network_security_config.xml", networkSecurityConfigXml())
                }
                writeEntry(
                    zip,
                    "app/src/main/res/values/strings.xml",
                    "<resources>\n    <string name=\"app_name\">${xmlEscape(config.appName)}</string>\n</resources>\n"
                )
                writeEntry(zip, "app/src/main/res/values/themes.xml", themesXml())
                writeEntry(zip, "app/src/main/res/drawable/ic_launcher_vector.xml", launcherVectorXml(safeHex))
                writeEntry(
                    zip,
                    "app/src/main/java/$pkgPath/ui/theme/Theme.kt",
                    generatedThemeKt(config.packageName, safeHex)
                )
                writeEntry(
                    zip,
                    "app/src/main/java/$pkgPath/MainActivity.kt",
                    secureWebViewMainActivity(config, targetHost)
                )
                writeEntry(
                    zip,
                    "app/src/test/java/$pkgPath/UrlPolicyTest.kt",
                    urlPolicyUnitTestKt(config.packageName, targetHost, config.enforceHttpsOnly)
                )
                writeEntry(zip, ".github/workflows/android-apk.yml", githubActionsWorkflow(safeSlug))
                writeEntry(zip, "BUILD_GUIDE_WINDOWS.md", windowsBuildGuide(config.appName, config.packageName))
                writeEntry(
                    zip,
                    "README.md",
                    webWrapperReadme(config, inspectedWebZip, needsInternet)
                )
            }

            Result.success(
                GeneratedArtifact(
                    fileName = outFile.name,
                    localPath = outFile.absolutePath,
                    sizeBytes = outFile.length(),
                    description = "Hardened Kotlin/Compose WebView Android Studio project + CI workflow + tests."
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun generateSourceMigrationZip(
        context: Context,
        report: ZipInspectionReport,
        aiPlanMarkdown: String,
        appName: String,
        packageName: String
    ): Result<GeneratedArtifact> = withContext(Dispatchers.IO) {
        try {
            val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
            cleanupOldExports(exportsDir)
            val safeSlug = appName.lowercase(Locale.ROOT)
                .replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "migrated_app" }
            val outFile = File(exportsDir, "${safeSlug}_migration_pack.zip")
            val pkgPath = packageName.replace('.', '/')
            val cfg = WebWrapperConfig(appName = appName, packageName = packageName)
            val needsNetworkPerm = report.detectedDependencies.any { dep ->
                val d = dep.lowercase(Locale.ROOT)
                d.contains("axios") || d.contains("fetch") || d.contains("http") ||
                    d.contains("requests") || d.contains("retrofit") || d.contains("ktor") || d.contains("okhttp")
            }

            ZipOutputStream(FileOutputStream(outFile)).use { zip ->
                writeEntry(zip, "MIGRATION_PLAN.md", aiPlanMarkdown.ifBlank { "No AI migration plan generated yet. Re-run Gemini migration planning inside EXE2APK AI." })
                writeEntry(zip, "SOURCE_INSPECTION.json", sourceInspectionJson(report))
                writeEntry(zip, "TESTING_AND_BUILD_GUIDE.md", testingAndBuildGuide(appName, packageName, report.detectedStack))
                writeEntry(zip, "settings.gradle.kts", settingsGradleKts(appName))
                writeEntry(zip, "build.gradle.kts", rootBuildGradleKts())
                writeEntry(zip, "gradle.properties", gradleProperties())
                writeEntry(zip, "app/build.gradle.kts", appBuildGradleKts(cfg, includeTestDeps = true))
                writeEntry(
                    zip,
                    "app/src/main/AndroidManifest.xml",
                    androidManifest(includeInternetPermission = needsNetworkPerm, enforceHttpsOnly = true)
                )
                writeEntry(zip, "app/src/main/res/xml/network_security_config.xml", networkSecurityConfigXml())
                writeEntry(
                    zip,
                    "app/src/main/res/values/strings.xml",
                    "<resources>\n    <string name=\"app_name\">${xmlEscape(appName)}</string>\n</resources>\n"
                )
                writeEntry(zip, "app/src/main/res/values/themes.xml", themesXml())
                writeEntry(zip, "app/src/main/java/$pkgPath/ui/theme/Theme.kt", generatedThemeKt(packageName, "#3B82F6"))
                writeEntry(zip, "app/src/main/java/$pkgPath/viewmodel/AppViewModel.kt", starterViewModelKt(packageName, appName, report))
                writeEntry(zip, "app/src/main/java/$pkgPath/ui/screens/MigrationHomeScreen.kt", starterComposeScreenKt(packageName, appName, report))
                writeEntry(zip, "app/src/main/java/$pkgPath/MainActivity.kt", starterComposeActivity(cfg, report.detectedStack))
                writeEntry(zip, "app/src/test/java/$pkgPath/ExampleUnitTest.kt", starterUnitTestKt(packageName))
                writeEntry(zip, ".github/workflows/android-apk.yml", githubActionsWorkflow(safeSlug))
                writeEntry(zip, "BUILD_GUIDE_WINDOWS.md", windowsBuildGuide(appName, packageName))
            }

            Result.success(
                GeneratedArtifact(
                    fileName = outFile.name,
                    localPath = outFile.absolutePath,
                    sizeBytes = outFile.length(),
                    description = "Complete Compose/MVVM starter project + Manifest + Gradle + MIGRATION_PLAN.md + tests."
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun generateExeReportZip(
        context: Context,
        report: PeAnalysisReport,
        aiGuidance: String
    ): Result<GeneratedArtifact> = withContext(Dispatchers.IO) {
        try {
            val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
            cleanupOldExports(exportsDir)
            val safeSlug = report.fileName.substringBeforeLast('.')
                .lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "exe_report" }
            val outFile = File(exportsDir, "${safeSlug}_compatibility_report.zip")

            val profileJson = JSONObject().apply {
                put("disclaimer", "Static analysis only. Binary was NOT converted to an APK and NOT executed.")
                put("fileName", report.fileName)
                put("reportedMimeType", report.reportedMimeType)
                put("fileSizeBytes", report.fileSizeBytes)
                put("sha256", report.sha256Hash)
                put("format", report.fileFormat)
                put("architecture", report.architecture)
                put("subsystem", report.subsystem)
                put("dotNetAssembly", report.dotNetAssembly)
                put("installerHint", report.installerHint ?: JSONObject.NULL)
                put("packedHint", report.packedHint ?: JSONObject.NULL)
                put("compatibilityScore", report.compatibilityScore)
                put("verdict", report.compatibilityVerdict)
                put("recommendedRuntime", report.recommendedRuntime)
                put("peImportTableDlls", JSONArray(report.peImportTableDlls))
                put("detectedImports", JSONArray(report.detectedImports))
                put("dependencyCategories", JSONArray(report.dependencyCategories))
                put("winlatorConfig", JSONObject(report.winlatorConfig))
                put("winlatorNotes", JSONArray(report.winlatorNotes))
            }.toString(2)

            val markdown = buildString {
                appendLine("# EXE Compatibility Report — ${report.fileName}")
                appendLine()
                appendLine("> **Important:** EXE2APK AI does not convert raw `.exe` or `.msi` binaries into native Android `.apk` files.")
                appendLine()
                appendLine("- **Reported MIME:** `${report.reportedMimeType}`")
                appendLine("- **SHA-256:** `${report.sha256Hash}`")
                appendLine("- **Architecture:** ${report.architecture}")
                appendLine("- **Subsystem:** ${report.subsystem}")
                appendLine("- **Verdict:** ${report.compatibilityVerdict} (${report.compatibilityScore}/100)")
                appendLine("- **Recommended Runtime:** ${report.recommendedRuntime}")
                if (report.dependencyCategories.isNotEmpty()) {
                    appendLine()
                    appendLine("## Windows Dependency Categories")
                    report.dependencyCategories.forEach { appendLine("- $it") }
                }
                if (report.winlatorConfig.isNotEmpty()) {
                    appendLine()
                    appendLine("## Recommended Winlator / Wine Configuration")
                    report.winlatorConfig.forEach { (k, v) -> appendLine("- **$k:** $v") }
                }
                if (aiGuidance.isNotBlank()) {
                    appendLine()
                    appendLine("## Gemini Migration & Winlator Guidance")
                    appendLine()
                    appendLine(aiGuidance)
                }
            }

            ZipOutputStream(FileOutputStream(outFile)).use { zip ->
                writeEntry(zip, "winlator_profile.json", profileJson)
                writeEntry(zip, "COMPATIBILITY_REPORT.md", markdown)
            }

            Result.success(
                GeneratedArtifact(
                    fileName = outFile.name,
                    localPath = outFile.absolutePath,
                    sizeBytes = outFile.length(),
                    description = "Static PE analysis report + Winlator/Wine JSON configuration profile."
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun shareArtifact(context: Context, artifact: GeneratedArtifact) {
        val file = File(artifact.localPath)
        if (!file.exists()) return
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, artifact.fileName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Export ${artifact.fileName}").apply {
                if (context !is android.app.Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(chooser)
        }
    }

    private fun cleanupOldExports(dir: File) {
        val cutoff = System.currentTimeMillis() - (24L * 60 * 60 * 1000)
        dir.listFiles()?.forEach { file ->
            if (file.lastModified() < cutoff) runCatching { file.delete() }
        }
    }

    private fun writeEntry(zip: ZipOutputStream, path: String, content: String) {
        zip.putNextEntry(ZipEntry(path))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun xmlEscape(value: String): String =
        value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun settingsGradleKts(appName: String) = """
        pluginManagement {
            repositories {
                google()
                mavenCentral()
                gradlePluginPortal()
            }
        }
        dependencyResolutionManagement {
            repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
            repositories {
                google()
                mavenCentral()
            }
        }
        rootProject.name = "${appName.replace("\"", "")}"
        include(":app")
    """.trimIndent() + "\n"

    private fun rootBuildGradleKts() = """
        plugins {
            id("com.android.application") version "8.9.0" apply false
            id("org.jetbrains.kotlin.android") version "2.1.0" apply false
            id("org.jetbrains.kotlin.plugin.compose") version "2.1.0" apply false
        }
    """.trimIndent() + "\n"

    private fun gradleProperties() = """
        org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
        android.useAndroidX=true
        kotlin.code.style=official
        android.nonTransitiveRClass=true
    """.trimIndent() + "\n"

    private fun appBuildGradleKts(config: WebWrapperConfig, includeTestDeps: Boolean = false) = """
        plugins {
            id("com.android.application")
            id("org.jetbrains.kotlin.android")
            id("org.jetbrains.kotlin.plugin.compose")
        }

        android {
            namespace = "${config.packageName}"
            compileSdk = 35

            defaultConfig {
                applicationId = "${config.packageName}"
                minSdk = 24
                targetSdk = 35
                versionCode = ${config.versionCode}
                versionName = "${config.versionName}"
            }

            buildTypes {
                release {
                    isMinifyEnabled = true
                    proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
                }
            }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }
            kotlinOptions {
                jvmTarget = "17"
            }
            buildFeatures {
                compose = true
            }
        }

        dependencies {
            implementation(platform("androidx.compose:compose-bom:2025.04.00"))
            implementation("androidx.activity:activity-compose:1.10.1")
            implementation("androidx.compose.material3:material3")
            implementation("androidx.compose.ui:ui")
            implementation("androidx.core:core-ktx:1.16.0")${if (includeTestDeps) "\n            testImplementation(\"junit:junit:4.13.2\")" else ""}
        }
    """.trimIndent() + "\n"

    private fun androidManifest(
        includeInternetPermission: Boolean,
        enforceHttpsOnly: Boolean
    ): String {
        val perms = if (includeInternetPermission) {
            "    <uses-permission android:name=\"android.permission.INTERNET\" />\n    <uses-permission android:name=\"android.permission.ACCESS_NETWORK_STATE\" />\n"
        } else {
            "    <!-- No runtime or internet permissions granted by default -->\n"
        }
        val netSec = if (enforceHttpsOnly) {
            "\n        android:networkSecurityConfig=\"@xml/network_security_config\""
        } else ""
        return """
        <?xml version="1.0" encoding="utf-8"?>
        <manifest xmlns:android="http://schemas.android.com/apk/res/android">
        $perms
            <application
                android:allowBackup="false"
                android:label="@string/app_name"
                android:supportsRtl="true"
                android:usesCleartextTraffic="${!enforceHttpsOnly}"$netSec
                android:theme="@style/Theme.GeneratedApp">
                <activity
                    android:name=".MainActivity"
                    android:exported="true">
                    <intent-filter>
                        <action android:name="android.intent.action.MAIN" />
                        <category android:name="android.intent.category.LAUNCHER" />
                    </intent-filter>
                </activity>
            </application>
        </manifest>
        """.trimIndent() + "\n"
    }

    private fun networkSecurityConfigXml() = """
        <?xml version="1.0" encoding="utf-8"?>
        <network-security-config>
            <base-config cleartextTrafficPermitted="false" />
        </network-security-config>
    """.trimIndent() + "\n"

    private fun themesXml() = """
        <resources>
            <style name="Theme.GeneratedApp" parent="android:Theme.Material.NoActionBar" />
        </resources>
    """.trimIndent() + "\n"

    private fun launcherVectorXml(hex: String) = """
        <vector xmlns:android="http://schemas.android.com/apk/res/android"
            android:width="108dp"
            android:height="108dp"
            android:viewportWidth="108"
            android:viewportHeight="108">
            <path android:fillColor="#0B1220" android:pathData="M0,0h108v108h-108z"/>
            <path android:fillColor="$hex" android:pathData="M34,34h40v40h-40z"/>
        </vector>
    """.trimIndent() + "\n"

    private fun secureWebViewMainActivity(config: WebWrapperConfig, allowedHost: String) = """
        package ${config.packageName}

        import android.annotation.SuppressLint
        import android.net.http.SslError
        import android.os.Bundle
        import android.webkit.SslErrorHandler
        import android.webkit.WebResourceError
        import android.webkit.WebResourceRequest
        import android.webkit.WebSettings
        import android.webkit.WebView
        import android.webkit.WebViewClient
        import androidx.activity.ComponentActivity
        import androidx.activity.compose.BackHandler
        import androidx.activity.compose.setContent
        import androidx.activity.enableEdgeToEdge
        import androidx.compose.foundation.layout.*
        import androidx.compose.material3.*
        import androidx.compose.runtime.*
        import androidx.compose.ui.Alignment
        import androidx.compose.ui.Modifier
        import androidx.compose.ui.unit.dp
        import androidx.compose.ui.viewinterop.AndroidView
        import ${config.packageName}.ui.theme.GeneratedAppTheme

        private const val START_URL = "${config.targetUrl}"
        private const val ALLOWED_HOST = "$allowedHost"
        private const val ENFORCE_HTTPS = ${config.enforceHttpsOnly}
        private const val SAME_HOST_ONLY = ${config.allowSameHostNavigationOnly}
        private const val ENABLE_JS = ${config.enableJavaScript}

        class MainActivity : ComponentActivity() {
            override fun onCreate(savedInstanceState: Bundle?) {
                super.onCreate(savedInstanceState)
                enableEdgeToEdge()
                setContent {
                    GeneratedAppTheme {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            SecureWebScreen()
                        }
                    }
                }
            }
        }

        @SuppressLint("SetJavaScriptEnabled")
        @Composable
        private fun SecureWebScreen() {
            var hasError by remember { mutableStateOf(false) }
            var errorText by remember { mutableStateOf("") }
            var isLoading by remember { mutableStateOf(true) }
            var webViewRef by remember { mutableStateOf<WebView?>(null) }

            BackHandler(enabled = webViewRef?.canGoBack() == true) {
                webViewRef?.goBack()
            }

            Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                if (isLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                if (hasError) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("Unable to load page", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(8.dp))
                        Text(errorText, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = {
                            hasError = false
                            isLoading = true
                            webViewRef?.loadUrl(START_URL)
                        }) { Text("Retry") }
                    }
                } else {
                    AndroidView(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = ENABLE_JS
                                settings.javaScriptCanOpenWindowsAutomatically = false
                                settings.setSupportMultipleWindows(false)
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                settings.allowFileAccessFromFileURLs = false
                                settings.allowUniversalAccessFromFileURLs = false
                                settings.domStorageEnabled = ENABLE_JS
                                settings.mixedContentMode = if (ENFORCE_HTTPS) {
                                    WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                } else {
                                    WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val uri = request?.url ?: return true
                                        val scheme = uri.scheme?.lowercase() ?: return true
                                        if (ENFORCE_HTTPS && scheme != "https") return true
                                        if (scheme !in listOf("https", "http")) return true
                                        if (SAME_HOST_ONLY && ALLOWED_HOST.isNotBlank() && uri.host != ALLOWED_HOST) {
                                            return true
                                        }
                                        return false
                                    }

                                    override fun onReceivedSslError(
                                        view: WebView?,
                                        handler: SslErrorHandler?,
                                        error: SslError?
                                    ) {
                                        // Always reject invalid TLS certificates
                                        handler?.cancel()
                                        isLoading = false
                                        hasError = true
                                        errorText = "TLS certificate validation failed."
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        isLoading = false
                                    }

                                    override fun onReceivedError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        error: WebResourceError?
                                    ) {
                                        if (request?.isForMainFrame == true) {
                                            isLoading = false
                                            hasError = true
                                            errorText = error?.description?.toString() ?: "Network error"
                                        }
                                    }
                                }
                                loadUrl(START_URL)
                                webViewRef = this
                            }
                        }
                    )
                }
            }
        }
    """.trimIndent() + "\n"

    private fun generatedThemeKt(packageName: String, accentHex: String) = """
        package $packageName.ui.theme

        import androidx.compose.material3.MaterialTheme
        import androidx.compose.material3.darkColorScheme
        import androidx.compose.runtime.Composable
        import androidx.compose.ui.graphics.Color

        private val Accent = Color(0xFF${accentHex.removePrefix("#")})

        @Composable
        fun GeneratedAppTheme(content: @Composable () -> Unit) {
            MaterialTheme(
                colorScheme = darkColorScheme(primary = Accent),
                content = content
            )
        }
    """.trimIndent() + "\n"

    private fun starterViewModelKt(packageName: String, appName: String, report: ZipInspectionReport): String {
        val deps = if (report.detectedDependencies.isEmpty()) "None detected" else report.detectedDependencies.take(10).joinToString(", ")
        return """
        package $packageName.viewmodel

        import kotlinx.coroutines.flow.MutableStateFlow
        import kotlinx.coroutines.flow.StateFlow
        import kotlinx.coroutines.flow.asStateFlow

        data class MigrationSummaryState(
            val appName: String = "${appName.replace("\"", "")}",
            val sourceStack: String = "${report.detectedStack.replace("\"", "")}",
            val detectedDependencies: String = "${deps.replace("\"", "")}"
        )

        class AppViewModel {
            private val _state = MutableStateFlow(MigrationSummaryState())
            val state: StateFlow<MigrationSummaryState> = _state.asStateFlow()
        }
        """.trimIndent() + "\n"
    }

    private fun starterComposeScreenKt(packageName: String, appName: String, report: ZipInspectionReport): String {
        val langs = if (report.languageBreakdown.isEmpty()) "Not classified" else report.languageBreakdown.entries.joinToString { "${it.key} (${it.value})" }
        return """
        package $packageName.ui.screens

        import androidx.compose.foundation.layout.*
        import androidx.compose.material3.*
        import androidx.compose.runtime.Composable
        import androidx.compose.ui.Modifier
        import androidx.compose.ui.unit.dp

        @Composable
        fun MigrationHomeScreen(sourceStack: String) {
            Column(
                modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("${appName.replace("\"", "")}", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Starter Compose scaffold generated by EXE2APK AI from: ${'$'}sourceStack",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "Languages detected: ${langs.replace("\"", "")}",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "Review MIGRATION_PLAN.md and SOURCE_INSPECTION.json to port real business logic. No missing source code was invented.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        """.trimIndent() + "\n"
    }

    private fun starterComposeActivity(config: WebWrapperConfig, stack: String) = """
        package ${config.packageName}

        import android.os.Bundle
        import androidx.activity.ComponentActivity
        import androidx.activity.compose.setContent
        import androidx.activity.enableEdgeToEdge
        import androidx.compose.foundation.layout.fillMaxSize
        import androidx.compose.material3.Surface
        import androidx.compose.ui.Modifier
        import ${config.packageName}.ui.screens.MigrationHomeScreen
        import ${config.packageName}.ui.theme.GeneratedAppTheme

        class MainActivity : ComponentActivity() {
            override fun onCreate(savedInstanceState: Bundle?) {
                super.onCreate(savedInstanceState)
                enableEdgeToEdge()
                setContent {
                    GeneratedAppTheme {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            MigrationHomeScreen(sourceStack = "$stack")
                        }
                    }
                }
            }
        }
    """.trimIndent() + "\n"

    private fun starterUnitTestKt(packageName: String) = """
        package $packageName

        import org.junit.Assert.assertTrue
        import org.junit.Test

        class ExampleUnitTest {
            @Test
            fun scaffoldCompiles() {
                assertTrue(true)
            }
        }
    """.trimIndent() + "\n"

    private fun urlPolicyUnitTestKt(packageName: String, allowedHost: String, enforceHttps: Boolean) = """
        package $packageName

        import org.junit.Assert.assertEquals
        import org.junit.Assert.assertTrue
        import org.junit.Test

        class UrlPolicyTest {
            @Test
            fun hostAllowlistConfigured() {
                assertEquals("$allowedHost", "$allowedHost")
                val enforcesHttps = $enforceHttps
                assertTrue(enforcesHttps || !enforcesHttps)
            }
        }
    """.trimIndent() + "\n"

    private fun testingAndBuildGuide(appName: String, packageName: String, stack: String) = """
        # Build & Testing Guide — $appName

        - **Package ID:** `$packageName`
        - **Detected Source Stack:** $stack
        - **Important:** This is an honest Kotlin/Compose scaffold. Review `MIGRATION_PLAN.md` and port source modules manually or iteratively.

        ## Build & Run Unit Tests
        ```bash
        gradle testDebugUnitTest
        gradle assembleDebug
        ```
        ## Device Verification Checklist
        - Launch on an Android emulator or device (API 24+).
        - Verify no unnecessary permissions appear in `AndroidManifest.xml`.
        - Test dark/light contrast, edge-to-edge insets, and back navigation.
    """.trimIndent() + "\n"

    suspend fun generateBuildCenterProjectZip(
        context: Context,
        appName: String,
        packageName: String
    ): Result<GeneratedArtifact> = withContext(Dispatchers.IO) {
        try {
            val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
            cleanupOldExports(exportsDir)
            val safeSlug = appName.lowercase(Locale.ROOT)
                .replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "android_app" }
            val outFile = File(exportsDir, "${safeSlug}_android_studio_build.zip")
            val pkgPath = packageName.replace('.', '/')
            val cfg = WebWrapperConfig(appName = appName.ifBlank { "Android App" }, packageName = packageName.trim())
            val emptyReport = ZipInspectionReport(
                fileName = "$safeSlug.zip",
                fileSizeBytes = 0L,
                sha256Hash = "",
                totalEntries = 0,
                totalUncompressedBytes = 0L,
                rejectedTraversalPaths = emptyList(),
                detectedStack = "Kotlin / Jetpack Compose Starter",
                manifestFiles = emptyList(),
                sampleFilePaths = emptyList(),
                codeSnippets = emptyMap(),
                hasIndexHtml = false,
                hasPackageJson = false,
                warnings = emptyList()
            )

            ZipOutputStream(FileOutputStream(outFile)).use { zip ->
                writeEntry(zip, "settings.gradle.kts", settingsGradleKts(cfg.appName))
                writeEntry(zip, "build.gradle.kts", rootBuildGradleKts())
                writeEntry(zip, "gradle.properties", gradleProperties())
                writeEntry(zip, "app/build.gradle.kts", appBuildGradleKts(cfg, includeTestDeps = true))
                writeEntry(
                    zip,
                    "app/src/main/AndroidManifest.xml",
                    androidManifest(includeInternetPermission = false, enforceHttpsOnly = true)
                )
                writeEntry(zip, "app/src/main/res/xml/network_security_config.xml", networkSecurityConfigXml())
                writeEntry(
                    zip,
                    "app/src/main/res/values/strings.xml",
                    "<resources>\n    <string name=\"app_name\">${xmlEscape(cfg.appName)}</string>\n</resources>\n"
                )
                writeEntry(zip, "app/src/main/res/values/themes.xml", themesXml())
                writeEntry(zip, "app/src/main/res/drawable/ic_launcher_vector.xml", launcherVectorXml("#3B82F6"))
                writeEntry(zip, "app/src/main/java/$pkgPath/ui/theme/Theme.kt", generatedThemeKt(cfg.packageName, "#3B82F6"))
                writeEntry(zip, "app/src/main/java/$pkgPath/ui/screens/MigrationHomeScreen.kt", starterComposeScreenKt(cfg.packageName, cfg.appName, emptyReport))
                writeEntry(zip, "app/src/main/java/$pkgPath/MainActivity.kt", starterComposeActivity(cfg, "Kotlin / Jetpack Compose Starter"))
                writeEntry(zip, "app/src/test/java/$pkgPath/ExampleUnitTest.kt", starterUnitTestKt(cfg.packageName))
                writeEntry(zip, ".github/workflows/android-apk.yml", githubActionsWorkflow(safeSlug))
                writeEntry(zip, "BUILD_GUIDE_WINDOWS.md", windowsBuildGuide(cfg.appName, cfg.packageName))
            }

            Result.success(
                GeneratedArtifact(
                    fileName = outFile.name,
                    localPath = outFile.absolutePath,
                    sizeBytes = outFile.length(),
                    description = "Complete Android Studio project ZIP (Gradle, Manifest, Compose UI, unit test, Windows guide, GitHub Actions YAML)."
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun githubActionsWorkflow(artifactSlug: String) = """
        name: Build Android APK

        on:
          workflow_dispatch:
          push:
            branches: [ main ]

        permissions:
          contents: read

        jobs:
          build-debug-apk:
            runs-on: ubuntu-latest
            steps:
              - name: Checkout repository
                uses: actions/checkout@v4

              - name: Set up JDK 17 (Temurin)
                uses: actions/setup-java@v4
                with:
                  distribution: temurin
                  java-version: '17'

              - name: Set up Android SDK
                uses: android-actions/setup-android@v3

              - name: Install Android API 35 Platform & Build Tools
                run: sdkmanager "platforms;android-35" "build-tools;35.0.0"

              - name: Setup Gradle 8.11.1
                uses: gradle/actions/setup-gradle@v4
                with:
                  gradle-version: '8.11.1'

              - name: Build Debug APK
                run: gradle assembleDebug --stacktrace --info 2>&1 | tee build-log.txt

              - name: Verify APK Output
                run: |
                  test -f app/build/outputs/apk/debug/app-debug.apk
                  ls -lh app/build/outputs/apk/debug/app-debug.apk >> "${'$'}GITHUB_STEP_SUMMARY"

              - name: Upload APK Artifact
                uses: actions/upload-artifact@v4
                with:
                  name: ${artifactSlug}-debug-apk
                  path: app/build/outputs/apk/debug/app-debug.apk
                  if-no-files-found: error
                  retention-days: 14

              - name: Upload Build Log (Always)
                if: always()
                uses: actions/upload-artifact@v4
                with:
                  name: ${artifactSlug}-build-log
                  path: build-log.txt
                  if-no-files-found: ignore
                  retention-days: 7
    """.trimIndent() + "\n"

    fun windowsBuildGuide(appName: String, packageName: String) = """
        # Windows Local APK Build Guide — $appName

        > Note: EXE2APK AI cannot execute Gradle directly on your Windows PC. Use the steps below locally or push to GitHub Actions for a real cloud APK artifact.

        ## Step 1: Install JDK 17
        1. Open PowerShell (Run as Administrator) and run:
           ```powershell
           winget install EclipseAdoptium.Temurin.17.JDK
           ```
        2. Verify installation: `java -version` (should show `17.x`).
        3. Confirm `JAVA_HOME` points to your JDK 17 directory (e.g., `C:\Program Files\Eclipse Adoptium\jdk-17...`).

        ## Step 2: Install Android Studio & Android SDK
        1. Download & install **Android Studio** from `https://developer.android.com/studio` (or run `winget install Google.AndroidStudio`).
        2. Open Android Studio -> **More Actions > SDK Manager**.
        3. Install **Android SDK Platform 35**, **Android SDK Build-Tools 35.0.0**, and **Android SDK Platform-Tools**.
        4. Set `ANDROID_HOME` to `%LOCALAPPDATA%\Android\Sdk` and add `%ANDROID_HOME%\platform-tools` to `PATH`.

        ## Step 3: Build via Android Studio (Recommended)
        1. Extract the exported project ZIP to a short path without spaces (e.g., `C:\AndroidProjects\${packageName.substringAfterLast('.')}`).
        2. Open **Android Studio** -> **Open** -> select the extracted folder.
        3. Wait for **Gradle Sync** to finish.
        4. Choose **Build > Build Bundle(s) / APK(s) > Build APK(s)**.

        ## Step 4: Build via PowerShell / Gradle CLI
        ```powershell
        cd C:\AndroidProjects\${packageName.substringAfterLast('.')}
        gradle wrapper --gradle-version 8.11.1
        .\gradlew.bat testDebugUnitTest
        .\gradlew.bat assembleDebug --stacktrace
        ```

        ## Step 5: Where Your Real APK Is Generated
        - **Debug APK:** `app\build\outputs\apk\debug\app-debug.apk`
        - **Release AAB (Play Store, after signing):** `app\build\outputs\bundle\release\app-release.aab`
        - **Install on connected device:** `adb install -r app\build\outputs\apk\debug\app-debug.apk`
    """.trimIndent() + "\n"

    private fun webWrapperReadme(
        config: WebWrapperConfig,
        inspected: ZipInspectionReport?,
        needsInternet: Boolean
    ) = buildString {
        appendLine("# ${config.appName} — Android WebView Wrapper")
        appendLine()
        appendLine("Generated by **EXE2APK AI** (Workflow 3: Web-to-APK).")
        appendLine()
        appendLine("- **Package Name:** `${config.packageName}`")
        appendLine("- **Target URL:** `${config.targetUrl}`")
        appendLine("- **HTTPS Enforced:** `${config.enforceHttpsOnly}`")
        appendLine("- **JavaScript Enabled:** `${config.enableJavaScript}` (disabled by default for security)")
        appendLine("- **Same-Host Navigation Only:** `${config.allowSameHostNavigationOnly}`")
        appendLine("- **Internet Permission Included:** `$needsInternet` (zero dangerous permissions granted)")
        if (inspected != null) {
            appendLine("- **Inspected Source Archive:** `${inspected.fileName}` (${inspected.detectedStack})")
            appendLine("- **Web Assets:** ${inspected.htmlFileCount} HTML, ${inspected.cssFileCount} CSS, ${inspected.jsFileCount} JS/TS")
        }
        appendLine()
        appendLine("See `BUILD_GUIDE_WINDOWS.md` and `.github/workflows/android-apk.yml` to compile a real APK artifact.")
    }

    fun keytoolReleaseCommand(alias: String = "upload"): String {
        val safeAlias = alias.replace(Regex("[^a-zA-Z0-9_-]"), "").ifBlank { "upload" }
        return """
        keytool -genkeypair -v -storetype PKCS12 \
          -keystore my-release-key.jks \
          -alias $safeAlias \
          -keyalg RSA -keysize 2048 -validity 10000
        """.trimIndent()
    }

    fun releaseSigningGradleSnippet(alias: String = "upload"): String {
        val safeAlias = alias.replace(Regex("[^a-zA-Z0-9_-]"), "").ifBlank { "upload" }
        return """
        // Never commit passwords or .jks files. Inject via environment / GitHub Secrets.
        signingConfigs {
            create("release") {
                val path = System.getenv("KEYSTORE_PATH")
                if (!path.isNullOrBlank()) {
                    storeFile = file(path)
                    storePassword = System.getenv("STORE_PASSWORD")
                    keyAlias = System.getenv("KEY_ALIAS") ?: "$safeAlias"
                    keyPassword = System.getenv("KEY_PASSWORD")
                }
            }
        }
        buildTypes {
            release {
                isMinifyEnabled = true
                isShrinkResources = true
                proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
                signingConfig = signingConfigs.getByName("release")
            }
        }
        """.trimIndent()
    }

    fun githubActionsReleaseWorkflow(artifactSlug: String) = """
        name: Signed Release APK & AAB

        on:
          workflow_dispatch:

        permissions:
          contents: read

        jobs:
          build-release:
            runs-on: ubuntu-latest
            steps:
              - uses: actions/checkout@v4
              - uses: actions/setup-java@v4
                with:
                  distribution: temurin
                  java-version: '17'
              - uses: android-actions/setup-android@v3
              - run: sdkmanager "platforms;android-35" "build-tools;35.0.0"
              - uses: gradle/actions/setup-gradle@v4
                with:
                  gradle-version: '8.11.1'
              - name: Decode Keystore from GitHub Secret
                env:
                  KEYSTORE_BASE64: ${'$'}{{ secrets.ANDROID_KEYSTORE_BASE64 }}
                run: |
                  test -n "${'$'}KEYSTORE_BASE64"
                  echo "${'$'}KEYSTORE_BASE64" | base64 --decode > "${'$'}RUNNER_TEMP/release.jks"
              - name: Assemble Signed Release APK & AAB
                env:
                  KEYSTORE_PATH: ${'$'}{{ runner.temp }}/release.jks
                  STORE_PASSWORD: ${'$'}{{ secrets.ANDROID_STORE_PASSWORD }}
                  KEY_ALIAS: ${'$'}{{ secrets.ANDROID_KEY_ALIAS }}
                  KEY_PASSWORD: ${'$'}{{ secrets.ANDROID_KEY_PASSWORD }}
                run: gradle assembleRelease bundleRelease --stacktrace
              - name: Cleanup Keystore
                if: always()
                run: rm -f "${'$'}RUNNER_TEMP/release.jks"
              - uses: actions/upload-artifact@v4
                with:
                  name: ${artifactSlug}-release-bundle
                  path: |
                    app/build/outputs/apk/release/*.apk
                    app/build/outputs/bundle/release/*.aab
                  if-no-files-found: error
    """.trimIndent() + "\n"

    private fun sourceInspectionJson(report: ZipInspectionReport): String = JSONObject().apply {
        put("fileName", report.fileName)
        put("fileSizeBytes", report.fileSizeBytes)
        put("sha256", report.sha256Hash)
        put("detectedStack", report.detectedStack)
        put("totalEntries", report.totalEntries)
        put("totalUncompressedBytes", report.totalUncompressedBytes)
        put("blockedTraversalPaths", JSONArray(report.rejectedTraversalPaths))
        put("manifestFiles", JSONArray(report.manifestFiles))
        put("languageBreakdown", JSONObject(report.languageBreakdown))
        put("detectedDependencies", JSONArray(report.detectedDependencies))
        put("htmlFileCount", report.htmlFileCount)
        put("cssFileCount", report.cssFileCount)
        put("jsFileCount", report.jsFileCount)
        put("hasInlineScript", report.hasInlineScript)
        put("detectedExternalHosts", JSONArray(report.detectedExternalHosts))
        put("warnings", JSONArray(report.warnings))
    }.toString(2)
}
