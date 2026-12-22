package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.GitHubActionsClient
import com.example.model.BuildRoute
import com.example.model.GeneratedArtifact
import com.example.model.SourceMigrationPlan
import com.example.model.UiState
import com.example.model.ZipInspectionReport
import com.example.ui.components.BadgeTone
import com.example.ui.components.CodeBlockView
import com.example.ui.components.HonestNoticeBanner
import com.example.ui.components.KeyValueRow
import com.example.ui.components.ScreenHeader
import com.example.ui.components.StatusBadge
import com.example.ui.components.StudioCard
import com.example.ui.components.UploadDropzoneCard
import com.example.ui.components.formatBytes

@Composable
fun SourceRebuildScreen(
    maxUploadMb: Int,
    zipState: UiState<ZipInspectionReport>,
    aiState: UiState<SourceMigrationPlan>,
    exportedArtifact: GeneratedArtifact?,
    onPickZip: (Uri) -> Unit,
    onImportGitHubRepo: (String) -> Unit,
    onGeneratePlan: (String) -> Unit,
    onExportZip: (String, String, BuildRoute) -> Unit,
    onShareArtifact: (GeneratedArtifact) -> Unit
) {
    var userGoal by remember { mutableStateOf("") }
    var githubRepo by remember { mutableStateOf("") }
    var appName by remember { mutableStateOf("Migrated Android App") }
    var packageName by remember { mutableStateOf("com.example.migratedapp") }
    var selectedRoute by remember { mutableStateOf(BuildRoute.GITHUB_ACTIONS) }
    var showRawPlanJson by remember { mutableStateOf(false) }
    val repoError = remember(githubRepo) {
        if (githubRepo.isBlank()) null else GitHubActionsClient.validateRepoSlug(githubRepo)
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onPickZip(uri)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            ScreenHeader(
                eyebrow = "Workflow 2 • AI Source Migration",
                title = "Source-Code Android Rebuild",
                subtitle = "Safely inspect ZIP source archives, generate a Gemini Kotlin/Compose migration plan, and export a starter Gradle ZIP."
            )
        }

        item {
            HonestNoticeBanner(
                title = "Source code required",
                body = "ZIP archives are scanned in memory with Zip Slip path traversal guards and size limits. Arbitrary compiled binaries cannot be reverse-engineered into original source.",
                icon = Icons.Rounded.Security,
                tone = BadgeTone.INFO
            )
        }

        item {
            UploadDropzoneCard(
                title = "Select source project ZIP",
                subtitle = "Detects manifests, stack (C#/.NET, React/Web, Python, C++), and captures bounded snippets for Gemini. Max $maxUploadMb MB.",
                acceptLabel = ".ZIP ARCHIVE",
                buttonLabel = "Choose Source ZIP",
                icon = Icons.Outlined.FolderZip,
                isLoading = zipState is UiState.Loading,
                testTag = "source_zip_picker_button",
                onPickClick = { picker.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) }
            )
        }

        item {
            StudioCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.CloudDownload, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Or Import Public GitHub Repository", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Fetches tree metadata, language stats, and up to 4 manifest files over HTTPS without executing code.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = githubRepo,
                    onValueChange = { githubRepo = it.trim() },
                    label = { Text("GitHub Repo (owner/repo)") },
                    placeholder = { Text("e.g., octocat/hello-world") },
                    isError = repoError != null,
                    supportingText = repoError?.let { { Text(it) } },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("source_github_repo_input")
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { onImportGitHubRepo(githubRepo) },
                    enabled = githubRepo.isNotBlank() && repoError == null && zipState !is UiState.Loading,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("source_github_import_button")
                ) {
                    Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Import & Analyze Repo")
                }
            }
        }

        when (zipState) {
            is UiState.Error -> {
                item {
                    HonestNoticeBanner(
                        title = "ZIP inspection failed",
                        body = zipState.message,
                        icon = Icons.Rounded.ErrorOutline,
                        tone = BadgeTone.ERROR
                    )
                }
            }
            is UiState.Success -> {
                val z = zipState.data
                item {
                    StudioCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(z.fileName, style = MaterialTheme.typography.titleLarge)
                                Text(
                                    "${z.totalEntries} entries • ${formatBytes(z.totalUncompressedBytes)} uncompressed",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusBadge(
                                text = if (z.rejectedTraversalPaths.isEmpty()) "Safe" else "${z.rejectedTraversalPaths.size} Blocked",
                                tone = if (z.rejectedTraversalPaths.isEmpty()) BadgeTone.SUCCESS else BadgeTone.WARNING
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        KeyValueRow("Detected Stack", z.detectedStack)
                        KeyValueRow("Manifests", z.manifestFiles.take(4).joinToString().ifBlank { "None detected" })
                        KeyValueRow("SHA-256", z.sha256Hash.take(28) + "...", monospace = true)
                        if (z.warnings.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            z.warnings.forEach { w ->
                                Text("⚠ $w", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }

                if (z.languageBreakdown.isNotEmpty() || z.detectedDependencies.isNotEmpty()) {
                    item {
                        StudioCard {
                            Text("Languages & Dependencies", style = MaterialTheme.typography.titleMedium)
                            if (z.languageBreakdown.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                Text("Languages Detected", style = MaterialTheme.typography.labelLarge)
                                Spacer(Modifier.height(4.dp))
                                z.languageBreakdown.entries.take(8).forEach { (lang, count) ->
                                    KeyValueRow(lang, "$count file(s)", monospace = true)
                                }
                            }
                            if (z.detectedDependencies.isNotEmpty()) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                Text("Dependencies (${z.detectedDependencies.size})", style = MaterialTheme.typography.labelLarge)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    z.detectedDependencies.take(20).joinToString("  •  "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (z.detectedStack.startsWith("C / C++") || z.detectedStack == "General Source Archive") {
                    item {
                        HonestNoticeBanner(
                            title = "Manual porting required",
                            body = "This archive contains native or unclassified code that cannot be automatically rebuilt into Kotlin/Compose. The exported ZIP will include an honest scaffold, inspection JSON, and migration plan without inventing missing code.",
                            icon = Icons.Rounded.WarningAmber,
                            tone = BadgeTone.WARNING
                        )
                    }
                }

                item {
                    StudioCard {
                        Text("AI Migration Planning (Gemini)", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = userGoal,
                            onValueChange = { userGoal = it },
                            label = { Text("Migration goal (optional)") },
                            placeholder = { Text("e.g., Convert WinForms tabs to Compose bottom bar") },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 2,
                            maxLines = 4
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = { onGeneratePlan(userGoal) },
                            enabled = aiState !is UiState.Loading && aiState !is UiState.Streaming,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("source_generate_plan_button")
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (aiState is UiState.Streaming) "Streaming Plan..." else "Generate Migration Plan")
                        }
                    }
                }

                when (aiState) {
                    is UiState.Loading -> {
                        item {
                            StudioCard {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Text("Generating structured Kotlin/Compose migration JSON...", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                    is UiState.Success -> {
                        val plan = aiState.data
                        item {
                            StudioCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Structured Migration Plan", style = MaterialTheme.typography.titleMedium)
                                    StatusBadge(
                                        text = "${plan.effortLevel} Effort",
                                        tone = when (plan.effortLevel) {
                                            "Low" -> BadgeTone.SUCCESS
                                            "Medium" -> BadgeTone.WARNING
                                            else -> BadgeTone.ERROR
                                        }
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(plan.feasibilitySummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(6.dp))
                                KeyValueRow("Model", plan.modelUsed, monospace = true)
                                if (plan.recommendedStack.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text("Recommended Stack", style = MaterialTheme.typography.labelLarge)
                                    plan.recommendedStack.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                }
                                if (plan.componentMappings.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text("Component Mappings", style = MaterialTheme.typography.labelLarge)
                                    plan.componentMappings.forEach { m ->
                                        KeyValueRow(m.sourceComponent, "${m.androidEquivalent}\n${m.notes}")
                                    }
                                }
                                if (plan.migrationPhases.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text("Phases", style = MaterialTheme.typography.labelLarge)
                                    plan.migrationPhases.forEachIndexed { idx, p ->
                                        Text("${idx + 1}. $p", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                if (plan.securityChecklist.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text("Security Checklist", style = MaterialTheme.typography.labelLarge)
                                    plan.securityChecklist.forEach { Text("☐ $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                }
                                TextButton(
                                    onClick = { showRawPlanJson = !showRawPlanJson },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text(if (showRawPlanJson) "Hide Structured JSON" else "View Structured JSON")
                                }
                                if (showRawPlanJson) {
                                    CodeBlockView(title = "migration_plan.json", content = plan.rawJson)
                                }
                            }
                        }
                    }
                    is UiState.Error -> {
                        item {
                            HonestNoticeBanner(
                                title = "Gemini Error",
                                body = aiState.message,
                                icon = Icons.Rounded.ErrorOutline,
                                tone = BadgeTone.ERROR
                            )
                        }
                    }
                    else -> Unit
                }

                item {
                    StudioCard {
                        Text("Package Starter Android Studio Project", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = appName,
                            onValueChange = { appName = it },
                            label = { Text("App Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = packageName,
                            onValueChange = { packageName = it },
                            label = { Text("Package Name (applicationId)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        Text("Preferred Build Route", style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BuildRoute.entries.forEach { route ->
                                FilterChip(
                                    selected = selectedRoute == route,
                                    onClick = { selectedRoute = route },
                                    label = { Text(route.label) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = { onExportZip(appName, packageName, selectedRoute) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("source_export_zip_button")
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Package Android Project ZIP")
                        }
                    }
                }

                exportedArtifact?.let { art ->
                    item {
                        HonestNoticeBanner(
                            title = "Starter ZIP Exported: ${art.fileName}",
                            body = "${formatBytes(art.sizeBytes)} • No APK built yet. Open in Android Studio on Windows or run the included GitHub Actions workflow.",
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
                            Text("Share Migration Pack ZIP")
                        }
                    }
                }
            }
            else -> Unit
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}
