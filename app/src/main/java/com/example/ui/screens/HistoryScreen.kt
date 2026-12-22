package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.BuildJob
import com.example.model.BuildRoute
import com.example.model.BuildStatus
import com.example.model.MigrationProject
import com.example.model.UiState
import com.example.ui.components.BadgeTone
import com.example.ui.components.HonestNoticeBanner
import com.example.ui.components.KeyValueRow
import com.example.ui.components.ScreenHeader
import com.example.ui.components.StatusBadge
import com.example.ui.components.StudioCard

@Composable
fun HistoryScreen(
    projectsState: UiState<List<MigrationProject>>,
    buildJobsState: UiState<List<BuildJob>>,
    onLoadDemoSamples: () -> Unit,
    onSelectProject: (MigrationProject) -> Unit,
    onDeleteProject: (String) -> Unit,
    onUpdateBuildJobStatus: (jobId: String, status: BuildStatus, artifactNote: String) -> Unit,
    onDeleteBuildJob: (String) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val projects = (projectsState as? UiState.Success)?.data.orEmpty()
    val jobs = (buildJobsState as? UiState.Success)?.data.orEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenHeader(
                eyebrow = "Cloud History",
                title = "Projects & Build Jobs",
                subtitle = "User-isolated history synced via Cloud Firestore. APK links appear only when a real build artifact exists."
            )
        }

        item {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Projects (${projects.size})")
                }
                SegmentedButton(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Build Jobs (${jobs.size})")
                }
            }
        }

        if (selectedTab == 0) {
            when (projectsState) {
                is UiState.Loading -> item {
                    StudioCard { Text("Loading your projects...") }
                }
                is UiState.Error -> item {
                    HonestNoticeBanner("Sync error", projectsState.message, Icons.Rounded.ErrorOutline, BadgeTone.ERROR)
                }
                else -> {
                    if (projects.isEmpty()) {
                        item {
                            StudioCard {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(34.dp))
                                    Text("No projects recorded yet", style = MaterialTheme.typography.titleMedium)
                                    OutlinedButton(
                                        onClick = onLoadDemoSamples,
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("history_load_demo")
                                    ) {
                                        Text("Load DEMO Samples")
                                    }
                                }
                            }
                        }
                    } else {
                        items(projects, key = { it.id }) { proj ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                ProjectSummaryRow(project = proj, onClick = { onSelectProject(proj) })
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    TextButton(
                                        onClick = { onDeleteProject(proj.id) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Outlined.Delete, contentDescription = "Delete project", modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Delete")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            when (buildJobsState) {
                is UiState.Loading -> item {
                    StudioCard { Text("Loading build jobs...") }
                }
                is UiState.Error -> item {
                    HonestNoticeBanner("Sync error", buildJobsState.message, Icons.Rounded.ErrorOutline, BadgeTone.ERROR)
                }
                else -> {
                    if (jobs.isEmpty()) {
                        item {
                            StudioCard {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Outlined.Build, contentDescription = null, modifier = Modifier.size(34.dp))
                                    Text("No build jobs exported yet", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Export a project ZIP from Source Rebuild or Web-to-APK to track Windows Gradle or GitHub Actions build jobs.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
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
                                        StatusBadge(status.label, if (job.demoSample) BadgeTone.DEMO else BadgeTone.WARNING)
                                    }
                                    IconButton(onClick = { onDeleteBuildJob(job.id) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete build job")
                                    }
                                }
                                Text(job.projectTitle, style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(4.dp))
                                KeyValueRow("Route", route.label)
                                KeyValueRow("Package", job.packageName, monospace = true)
                                KeyValueRow("APK Artifact", "Not built yet (run Gradle or CI)")
                                if (job.artifactNote.isNotBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        job.artifactNote,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    "Update status",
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
                                                        BuildStatus.GUIDE_READY -> "Windows Gradle guide ready. Run .\\gradlew.bat assembleDebug locally."
                                                        BuildStatus.WORKFLOW_EXPORTED -> "GitHub Actions YAML exported. Trigger CI to build a real APK."
                                                        BuildStatus.AWAITING_ARTIFACT -> "Build queued externally. Waiting for real APK/AAB artifact."
                                                        BuildStatus.FAILED -> "External build failed. Review Gradle or Actions logs."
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
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}
