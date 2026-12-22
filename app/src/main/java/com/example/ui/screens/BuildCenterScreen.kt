package com.example.ui.screens

import android.content.Intent
import androidx.core.net.toUri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.data.GitHubActionsClient
import com.example.data.GitHubRunDetails
import com.example.data.GitHubWorkflowRun
import com.example.data.ProjectZipGenerator
import com.example.model.BuildErrorRepairPlan
import com.example.model.BuildJob
import com.example.model.BuildRoute
import com.example.model.BuildStatus
import com.example.model.GeneratedArtifact
import com.example.model.UiState
import com.example.ui.components.BadgeTone
import com.example.ui.components.BuildErrorRepairCard
import com.example.ui.components.CodeBlockView
import com.example.ui.components.HonestNoticeBanner
import com.example.ui.components.KeyValueRow
import com.example.ui.components.ReleaseSigningCard
import com.example.ui.components.ScreenHeader
import com.example.ui.components.StatusBadge
import com.example.ui.components.StudioCard
import com.example.ui.components.formatBytes

@Composable
fun BuildCenterScreen(
    buildJobsState: UiState<List<BuildJob>>,
    exportedArtifact: GeneratedArtifact?,
    gitHubRunsState: UiState<List<GitHubWorkflowRun>>,
    gitHubRunDetailsState: UiState<GitHubRunDetails>,
    errorRepairState: UiState<BuildErrorRepairPlan>,
    onCreateBuildJob: (title: String, appName: String, packageName: String, route: BuildRoute) -> Unit,
    onExportProjectZip: (appName: String, packageName: String) -> Unit,
    onShareArtifact: (GeneratedArtifact) -> Unit,
    onFetchGitHubRuns: (repoSlug: String) -> Unit,
    onFetchGitHubRunDetails: (repoSlug: String, runId: Long) -> Unit,
    onDiagnoseBuildError: (logText: String, routeLabel: String) -> Unit,
    onUpdateBuildJobStatus: (jobId: String, status: BuildStatus, artifactNote: String) -> Unit,
    onDeleteBuildJob: (String) -> Unit,
    onNotify: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var selectedRoute by remember { mutableStateOf(BuildRoute.LOCAL_GRADLE) }
    var appName by remember { mutableStateOf("My Android App") }
    var packageName by remember { mutableStateOf("com.example.myandroidapp") }
    var repoSlug by remember { mutableStateOf("") }
    var selectedRunId by remember { mutableStateOf<Long?>(null) }

    val pkgError = remember(packageName) { ProjectZipGenerator.validatePackageName(packageName) }
    val repoError = remember(repoSlug) {
        if (repoSlug.isBlank()) null else GitHubActionsClient.validateRepoSlug(repoSlug)
    }
    val slug = remember(appName) {
        appName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "android_app" }
    }
    val generatedYaml = remember(slug) { ProjectZipGenerator.githubActionsWorkflow(slug) }
    val windowsGuide = remember(appName, packageName) {
        ProjectZipGenerator.windowsBuildGuide(
            appName.ifBlank { "My Android App" },
            packageName.ifBlank { "com.example.myandroidapp" }
        )
    }
    val gradleCommands = remember(packageName) {
        val folder = packageName.substringAfterLast('.').ifBlank { "myapp" }
        """
        cd C:\AndroidProjects\$folder
        gradle wrapper --gradle-version 8.11.1
        .\gradlew.bat testDebugUnitTest
        .\gradlew.bat assembleDebug --stacktrace
        # Release bundle (after signing):
        .\gradlew.bat bundleRelease
        """.trimIndent()
    }
    val jobs = (buildJobsState as? UiState.Success)?.data.orEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            ScreenHeader(
                eyebrow = "Build Center • Two Real Workflows",
                title = "Build Center",
                subtitle = "Export a complete Android Studio project for Windows local builds or run a real GitHub Actions cloud build with live status, logs, and artifacts."
            )
        }

        item {
            HonestNoticeBanner(
                title = "Real artifact policy",
                body = "This app never fabricates build success, fake logs, or fake APK download links. Downloads only appear when GitHub Actions confirms a real unexpired artifact.",
                icon = Icons.Rounded.VerifiedUser,
                tone = BadgeTone.INFO
            )
        }

        item {
            StudioCard {
                Text("Project Configuration & Build Route", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    BuildRoute.entries.forEachIndexed { idx, route ->
                        SegmentedButton(
                            selected = selectedRoute == route,
                            onClick = { selectedRoute = route },
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = BuildRoute.entries.size),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(if (route == BuildRoute.LOCAL_GRADLE) "Windows Local" else "Cloud CI (Actions)")
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = appName,
                    onValueChange = { appName = it.take(48) },
                    label = { Text("Target App Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("build_center_app_name")
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = packageName,
                    onValueChange = { packageName = it.trim() },
                    label = { Text("Android Package Name") },
                    isError = pkgError != null,
                    supportingText = pkgError?.let { { Text(it) } },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("build_center_package_name")
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (selectedRoute == BuildRoute.LOCAL_GRADLE) {
                        Button(
                            onClick = { onExportProjectZip(appName.ifBlank { "My Android App" }, packageName.trim()) },
                            enabled = pkgError == null && appName.isNotBlank(),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("build_center_export_zip")
                        ) {
                            Icon(Icons.Rounded.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Export Studio ZIP")
                        }
                    } else {
                        Button(
                            onClick = {
                                onCreateBuildJob(
                                    appName.ifBlank { "Android Build" },
                                    appName.ifBlank { "Android Build" },
                                    packageName.trim(),
                                    BuildRoute.GITHUB_ACTIONS
                                )
                            },
                            enabled = pkgError == null && appName.isNotBlank(),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("build_center_log_job")
                        ) {
                            Icon(Icons.Rounded.AddTask, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Track Cloud Job")
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            val textToCopy = if (selectedRoute == BuildRoute.GITHUB_ACTIONS) generatedYaml else windowsGuide
                            clipboard.setText(AnnotatedString(textToCopy))
                            onNotify(
                                if (selectedRoute == BuildRoute.GITHUB_ACTIONS) "Copied GitHub Actions YAML."
                                else "Copied Windows JDK/Gradle build guide."
                            )
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("build_center_copy")
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (selectedRoute == BuildRoute.GITHUB_ACTIONS) "Copy YAML" else "Copy Guide")
                    }
                }
            }
        }

        if (selectedRoute == BuildRoute.LOCAL_GRADLE) {
            exportedArtifact?.let { art ->
                item {
                    HonestNoticeBanner(
                        title = "Android Studio ZIP Ready: ${art.fileName}",
                        body = "${formatBytes(art.sizeBytes)} • Contains Gradle config, AndroidManifest.xml, Compose UI, unit test, Windows guide, and CI YAML.",
                        icon = Icons.Rounded.CheckCircle,
                        tone = BadgeTone.SUCCESS
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { onShareArtifact(art) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Share Android Studio ZIP")
                    }
                }
            }

            item {
                StudioCard {
                    Text("1. Install JDK 17 & Android Studio (Windows)", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    KeyValueRow("JDK 17", "winget install EclipseAdoptium.Temurin.17.JDK", monospace = true)
                    KeyValueRow("JAVA_HOME", "C:\\Program Files\\Eclipse Adoptium\\jdk-17...", monospace = true)
                    KeyValueRow("Android Studio", "developer.android.com/studio (or winget)")
                    KeyValueRow("SDK Components", "Platform 35, Build-Tools 35.0.0, Platform-Tools")
                    KeyValueRow("ANDROID_HOME", "%LOCALAPPDATA%\\Android\\Sdk", monospace = true)
                }
            }

            item {
                CodeBlockView(
                    title = "2. PowerShell Gradle Build Commands",
                    content = gradleCommands
                )
            }

            item {
                StudioCard {
                    Text("3. Where Your Real APK Is Generated", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    KeyValueRow("Debug APK", "app\\build\\outputs\\apk\\debug\\app-debug.apk", monospace = true)
                    KeyValueRow("Release AAB", "app\\build\\outputs\\bundle\\release\\app-release.aab", monospace = true)
                    KeyValueRow("Install via USB", "adb install -r app\\build\\outputs\\apk\\debug\\app-debug.apk", monospace = true)
                }
            }

            item {
                CodeBlockView(
                    title = "Full BUILD_GUIDE_WINDOWS.md",
                    content = windowsGuide
                )
            }
        } else {
            item {
                CodeBlockView(
                    title = ".github/workflows/android-apk.yml (JDK 17 + Android SDK + Artifact)",
                    content = generatedYaml
                )
            }

            // Live GitHub Actions Monitor (Real HTTPS API)
            item {
                StudioCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.CloudSync, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Live GitHub Actions Monitor", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Inspect real workflow runs, step logs, failure causes, and verified APK artifacts from your public GitHub repository.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = repoSlug,
                        onValueChange = { repoSlug = it.trim() },
                        label = { Text("Public GitHub Repo (owner/repo)") },
                        placeholder = { Text("e.g., your-user/my-android-app") },
                        isError = repoError != null,
                        supportingText = repoError?.let { { Text(it) } },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("github_repo_input")
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            selectedRunId = null
                            onFetchGitHubRuns(repoSlug)
                        },
                        enabled = repoSlug.isNotBlank() && repoError == null && gitHubRunsState !is UiState.Loading,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("github_fetch_runs_button")
                    ) {
                        if (gitHubRunsState is UiState.Loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Checking GitHub Actions...")
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Fetch Live Runs & Artifacts")
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    when (gitHubRunsState) {
                        is UiState.Error -> HonestNoticeBanner(
                            title = "GitHub Actions Error",
                            body = gitHubRunsState.message,
                            icon = Icons.Rounded.ErrorOutline,
                            tone = BadgeTone.ERROR
                        )
                        is UiState.Success -> {
                            val runs = gitHubRunsState.data
                            if (runs.isEmpty()) {
                                Text(
                                    "No workflow runs found for this repository yet. Push .github/workflows/android-apk.yml to trigger a real build.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    runs.forEach { run ->
                                        val tone = when {
                                            run.isCompletedSuccess -> BadgeTone.SUCCESS
                                            run.isFailure -> BadgeTone.ERROR
                                            else -> BadgeTone.WARNING
                                        }
                                        val label = if (run.conclusion.isNotBlank()) run.conclusion else run.status
                                        Surface(
                                            shape = MaterialTheme.shapes.medium,
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(run.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                                    StatusBadge(label, tone)
                                                }
                                                Text(
                                                    "Branch: ${run.headBranch} • SHA: ${run.headShaShort} • ${run.event}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    TextButton(
                                                        onClick = {
                                                            selectedRunId = run.id
                                                            onFetchGitHubRunDetails(repoSlug, run.id)
                                                        },
                                                        modifier = Modifier.heightIn(min = 48.dp)
                                                    ) {
                                                        Text("Inspect Steps & Artifacts")
                                                    }
                                                    if (run.htmlUrl.startsWith("https://")) {
                                                        TextButton(
                                                            onClick = {
                                                                runCatching {
                                                                    context.startActivity(Intent(Intent.ACTION_VIEW, run.htmlUrl.toUri()))
                                                                }.onFailure {
                                                                    onNotify("No browser app available to open GitHub logs.")
                                                                }
                                                            },
                                                            modifier = Modifier.heightIn(min = 48.dp)
                                                        ) {
                                                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open full logs", modifier = Modifier.size(16.dp))
                                                            Spacer(Modifier.width(4.dp))
                                                            Text("Full Logs")
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        else -> Unit
                    }

                    if (selectedRunId != null) {
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider()
                        Spacer(Modifier.height(10.dp))
                        Text("Run #$selectedRunId Details", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(6.dp))
                        when (gitHubRunDetailsState) {
                            is UiState.Loading -> Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text("Loading job steps and artifact verification...", style = MaterialTheme.typography.bodySmall)
                            }
                            is UiState.Error -> HonestNoticeBanner(
                                title = "Unable to inspect run",
                                body = gitHubRunDetailsState.message,
                                icon = Icons.Rounded.ErrorOutline,
                                tone = BadgeTone.ERROR
                            )
                            is UiState.Success -> {
                                val details = gitHubRunDetailsState.data
                                val parentRun = (gitHubRunsState as? UiState.Success)?.data?.firstOrNull { it.id == details.runId }
                                details.jobs.forEach { job ->
                                    Text("${job.name} (${job.conclusion.ifBlank { job.status }})", style = MaterialTheme.typography.labelLarge)
                                    job.steps.forEach { step ->
                                        val icon = when (step.conclusion) {
                                            "success" -> "✓"
                                            "failure" -> "✗"
                                            "skipped" -> "−"
                                            else -> "•"
                                        }
                                        Text(
                                            "$icon ${step.number}. ${step.name} [${step.conclusion.ifBlank { step.status }}]",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (step.conclusion == "failure") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (job.htmlUrl.startsWith("https://")) {
                                        TextButton(
                                            onClick = {
                                                runCatching {
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, job.htmlUrl.toUri()))
                                                }.onFailure {
                                                    onNotify("No browser app available to open job logs.")
                                                }
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open job logs", modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("View Raw Job Log on GitHub")
                                        }
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                val validArtifacts = details.artifacts.filter { !it.expired }
                                if (parentRun?.isCompletedSuccess == true && validArtifacts.isNotEmpty()) {
                                    Text("Verified Artifacts", style = MaterialTheme.typography.labelLarge)
                                    Spacer(Modifier.height(4.dp))
                                    validArtifacts.forEach { art ->
                                        OutlinedButton(
                                            onClick = {
                                                if (art.webUrl.startsWith("https://")) {
                                                    runCatching {
                                                        context.startActivity(Intent(Intent.ACTION_VIEW, art.webUrl.toUri()))
                                                    }.onFailure {
                                                        onNotify("No browser app available to download artifact.")
                                                    }
                                                } else {
                                                    onNotify("Blocked non-HTTPS artifact link.")
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                        ) {
                                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Download ${art.name} (${formatBytes(art.sizeInBytes)})")
                                        }
                                        Spacer(Modifier.height(6.dp))
                                    }
                                } else {
                                    HonestNoticeBanner(
                                        title = "No downloadable APK artifact",
                                        body = if (parentRun?.isFailure == true) {
                                            "This run failed. Check the failing step above or open raw job logs on GitHub."
                                        } else {
                                            "No unexpired artifact exists for this run yet. Downloads appear only after a successful build."
                                        },
                                        icon = Icons.Rounded.Info,
                                        tone = BadgeTone.WARNING
                                    )
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            }
        }

        item {
            ReleaseSigningCard(artifactSlug = slug, onNotify = onNotify)
        }

        item {
            BuildErrorRepairCard(
                buildRouteLabel = selectedRoute.label,
                repairState = errorRepairState,
                onDiagnose = onDiagnoseBuildError
            )
        }

        item {
            Text(
                text = "Tracked Build Jobs (${jobs.size})",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        when (buildJobsState) {
            is UiState.Loading -> item {
                StudioCard { Text("Loading tracked build jobs...") }
            }
            is UiState.Error -> item {
                HonestNoticeBanner("Cloud sync error", buildJobsState.message, Icons.Rounded.ErrorOutline, BadgeTone.ERROR)
            }
            else -> {
                if (jobs.isEmpty()) {
                    item {
                        StudioCard {
                            Text(
                                "No build jobs tracked yet. Export a Studio ZIP above or track a GitHub Actions cloud build job.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(jobs, key = { it.id }) { job ->
                        val status = BuildStatus.fromWire(job.status)
                        val route = BuildRoute.fromWire(job.route)
                        StudioCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (job.demoSample) StatusBadge("DEMO", BadgeTone.DEMO)
                                    StatusBadge(
                                        status.label,
                                        when {
                                            job.demoSample -> BadgeTone.DEMO
                                            status == BuildStatus.FAILED -> BadgeTone.ERROR
                                            else -> BadgeTone.WARNING
                                        }
                                    )
                                }
                                IconButton(onClick = { onDeleteBuildJob(job.id) }) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete build job")
                                }
                            }
                            Text(job.projectTitle, style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            KeyValueRow("Route", route.label)
                            KeyValueRow("Package", job.packageName, monospace = true)
                            KeyValueRow("APK Artifact", "Only linked after real CI build")
                            if (job.artifactNote.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(job.artifactNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "Update status (external build tracking)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                BuildStatus.entries.forEach { target ->
                                    FilterChip(
                                        selected = status == target,
                                        onClick = {
                                            if (status != target) {
                                                val note = when (target) {
                                                    BuildStatus.GUIDE_READY -> "Windows Gradle guide ready. Open ZIP in Android Studio or run .\\gradlew.bat assembleDebug."
                                                    BuildStatus.WORKFLOW_EXPORTED -> "GitHub Actions YAML exported. Push project and trigger workflow for a real APK."
                                                    BuildStatus.AWAITING_ARTIFACT -> "Build queued externally. Waiting for real APK/AAB artifact."
                                                    BuildStatus.FAILED -> "External build reported a failure. Inspect Gradle/Actions logs and retry."
                                                }
                                                onUpdateBuildJobStatus(job.id, target, note)
                                            }
                                        },
                                        label = { Text(target.label) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}
