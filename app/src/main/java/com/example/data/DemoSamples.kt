package com.example.data

import com.example.model.BuildJob
import com.example.model.BuildRoute
import com.example.model.BuildStatus
import com.example.model.MigrationProject
import com.example.model.ProjectStatus
import com.example.model.WorkflowType

/**
 * Clearly labeled DEMO sample records so first-time users can explore all 3 workflows
 * without fabricating any real EXE conversion or fake APK artifact.
 */
object DemoSamples {
    val projects: List<MigrationProject> = listOf(
        MigrationProject(
            id = "demo_exe_01",
            title = "DEMO • WinNotes Portable",
            workflow = WorkflowType.EXE_ANALYSIS.wireName,
            status = ProjectStatus.DEMO.wireName,
            sourceFileName = "winnotes_x64.exe",
            sourceFileSizeBytes = 1_482_240L,
            sha256Hash = "DEMO_SAMPLE_NOT_A_REAL_BINARY_HASH",
            architecture = "x64 (64-bit AMD64)",
            compatibilityLevel = "High — Wine / Winlator",
            summary = "Sample PE32+ GUI executable report showing standard Win32 DLL imports without kernel drivers.",
            highlights = "PE32+ Header\nSubsystem: Windows GUI\nNo UPX/VMProtect packer\nImports: kernel32, user32, comctl32",
            aiReport = "DEMO NOTE: Raw .exe binaries are NOT converted into APKs.\n\nRecommended Winlator Setup:\n- Wine 9.x + Box64 (Stability preset)\n- Graphics Driver: VirGL or Turnip (DXVK disabled for 2D GDI)\n- Resolution: 1280x720 with desktop scaling",
            demoSample = true
        ),
        MigrationProject(
            id = "demo_src_01",
            title = "DEMO • InvoiceTracker (C# WinForms)",
            workflow = WorkflowType.SOURCE_REBUILD.wireName,
            status = ProjectStatus.DEMO.wireName,
            sourceFileName = "invoice_tracker_src.zip",
            sourceFileSizeBytes = 384_512L,
            sha256Hash = "DEMO_SAMPLE_ARCHIVE",
            architecture = "C# / .NET / WinForms",
            compatibilityLevel = "Source Migration Ready",
            summary = "Sample source-code migration plan mapping WinForms tabs, invoice grid, and SQLite layer to Jetpack Compose.",
            highlights = "Blocked traversal entries: 0\nManifests: InvoiceTracker.csproj\nTarget: Kotlin + Compose + Material 3",
            aiReport = "DEMO PLAN:\n1. Port data models to Kotlin data classes.\n2. Replace DataGridView with LazyColumn cards.\n3. Use Room or Firestore for persistent invoice records.\n4. Export starter Gradle ZIP and build via Android Studio or GitHub Actions.",
            demoSample = true
        ),
        MigrationProject(
            id = "demo_web_01",
            title = "DEMO • SupportDesk Portal",
            workflow = WorkflowType.WEB_TO_APK.wireName,
            status = ProjectStatus.DEMO.wireName,
            sourceFileName = "https://example.com",
            sourceFileSizeBytes = 0L,
            sha256Hash = "DEMO_WEB_TARGET",
            architecture = "Android WebView Wrapper",
            compatibilityLevel = "Secure Wrapper Exportable",
            summary = "Sample HTTPS-only Kotlin/Compose WebView configuration with JavaScript disabled by default.",
            highlights = "HTTPS-only enabled\nJavaScript: Disabled\nSame-host allowlist enforced\nGitHub Actions YAML included",
            aiReport = "DEMO CONFIG: Use Workflow 3 to export a real Android Studio ZIP containing MainActivity.kt, AndroidManifest.xml, Windows Gradle guide, and GitHub Actions YAML.",
            demoSample = true
        )
    )

    val buildJobs: List<BuildJob> = listOf(
        BuildJob(
            id = "demo_job_01",
            projectId = "demo_web_01",
            projectTitle = "DEMO • SupportDesk Portal",
            route = BuildRoute.GITHUB_ACTIONS.wireName,
            status = BuildStatus.AWAITING_ARTIFACT.wireName,
            packageName = "com.example.supportdesk",
            appName = "Support Desk",
            artifactNote = "DEMO: No APK artifact exists yet — push exported ZIP to GitHub Actions to produce a real APK.",
            demoSample = true
        )
    )
}
