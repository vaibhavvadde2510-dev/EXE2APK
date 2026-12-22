package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.AppDestination
import com.example.model.BuildJob
import com.example.model.MigrationProject
import com.example.model.ProjectStatus
import com.example.model.UiState
import com.example.model.WorkflowType
import com.example.ui.components.BadgeTone
import com.example.ui.components.HonestNoticeBanner
import com.example.ui.components.ScreenHeader
import com.example.ui.components.StatusBadge
import com.example.ui.components.StudioCard

@Composable
fun DashboardScreen(
    userEmail: String?,
    projectsState: UiState<List<MigrationProject>>,
    buildJobsState: UiState<List<BuildJob>>,
    onNavigate: (AppDestination) -> Unit,
    onLoadDemoSamples: () -> Unit,
    onSelectProject: (MigrationProject) -> Unit
) {
    val projects = (projectsState as? UiState.Success)?.data.orEmpty()
    val jobs = (buildJobsState as? UiState.Success)?.data.orEmpty()
    val demoCount = projects.count { it.demoSample }
    val realProjects = projects.count { !it.demoSample }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            ScreenHeader(
                eyebrow = "Migration Workspace",
                title = "Welcome back",
                subtitle = userEmail ?: "Signed in with Google • Cloud Firestore isolated workspace"
            )
        }

        item {
            HonestNoticeBanner(
                title = "No fake binary conversions",
                body = "EXE2APK AI inspects real PE/MSI headers without executing binaries, plans source-code rebuilds with Gemini, and generates ready-to-build Android Studio + GitHub Actions ZIPs.",
                icon = Icons.Rounded.VerifiedUser,
                tone = BadgeTone.INFO
            )
        }

        // KPI Metric Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricTile(
                    label = "Projects",
                    value = realProjects.toString(),
                    icon = Icons.Outlined.Folder,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "Build Jobs",
                    value = jobs.size.toString(),
                    icon = Icons.Outlined.Build,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "DEMO Items",
                    value = demoCount.toString(),
                    icon = Icons.Outlined.Science,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Text(
                text = "Choose a workflow",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        item {
            WorkflowLaunchCard(
                badge = "Workflow 1",
                title = "EXE / MSI Compatibility Analysis",
                description = "Static PE header inspection, SHA-256 digest, DLL import scan, and Winlator/Wine guidance.",
                icon = Icons.Outlined.Memory,
                testTag = "launch_exe_workflow",
                onClick = { onNavigate(AppDestination.EXE_ANALYSIS) }
            )
        }

        item {
            WorkflowLaunchCard(
                badge = "Workflow 2",
                title = "Source-Code Android Rebuild",
                description = "Inspect ZIP archives safely (Zip Slip blocked), generate Gemini migration plans & Compose starter ZIP.",
                icon = Icons.Outlined.Code,
                testTag = "launch_source_workflow",
                onClick = { onNavigate(AppDestination.SOURCE_REBUILD) }
            )
        }

        item {
            WorkflowLaunchCard(
                badge = "Web-to-APK",
                title = "Package Web Applications",
                description = "Generate a secure Kotlin/Compose WebView project (JS off by default) + Windows Gradle & CI YAML.",
                icon = Icons.Outlined.Language,
                testTag = "launch_web_workflow",
                onClick = { onNavigate(AppDestination.WEB_TO_APK) }
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickSectionTile(
                    title = "Build Center",
                    subtitle = "Windows & cloud builds",
                    icon = Icons.Outlined.Build,
                    testTag = "launch_build_center",
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate(AppDestination.BUILD_CENTER) }
                )
                QuickSectionTile(
                    title = "AI Assistant",
                    subtitle = "Gemini support",
                    icon = Icons.Outlined.AutoAwesome,
                    testTag = "launch_ai_assistant",
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate(AppDestination.AI_ASSISTANT) }
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickSectionTile(
                    title = "Project History",
                    subtitle = "Previous jobs",
                    icon = Icons.Outlined.History,
                    testTag = "launch_history",
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate(AppDestination.HISTORY) }
                )
                QuickSectionTile(
                    title = "Settings",
                    subtitle = "Account & config",
                    icon = Icons.Outlined.Settings,
                    testTag = "launch_settings",
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate(AppDestination.SETTINGS) }
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickSectionTile(
                    title = "Security Lab",
                    subtitle = "APK scan & VT hash",
                    icon = Icons.Outlined.Security,
                    testTag = "launch_security_lab",
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate(AppDestination.SECURITY_SCAN) }
                )
                QuickSectionTile(
                    title = "Batch Analysis",
                    subtitle = "Multi-file scanner",
                    icon = Icons.Outlined.Layers,
                    testTag = "launch_batch_analysis",
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate(AppDestination.BATCH_ANALYSIS) }
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickSectionTile(
                    title = "Icon Generator",
                    subtitle = "Adaptive mipmap ZIP",
                    icon = Icons.Outlined.Palette,
                    testTag = "launch_icon_generator",
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate(AppDestination.ICON_GENERATOR) }
                )
                QuickSectionTile(
                    title = "Roadmap & Docs",
                    subtitle = "Verify & release",
                    icon = Icons.AutoMirrored.Outlined.HelpOutline,
                    testTag = "launch_help_docs",
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate(AppDestination.HELP) }
                )
            }
        }

        // Recent Activity Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Recent workspace activity",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                TextButton(
                    onClick = { onNavigate(AppDestination.HISTORY) },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("View all")
                }
            }
        }

        when (projectsState) {
            is UiState.Loading -> {
                item {
                    StudioCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text("Syncing your Firestore workspace...", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            is UiState.Error -> {
                item {
                    HonestNoticeBanner(
                        title = "Cloud sync error",
                        body = projectsState.message,
                        icon = Icons.Rounded.ErrorOutline,
                        tone = BadgeTone.ERROR
                    )
                }
            }
            else -> {
                if (projects.isEmpty()) {
                    item {
                        StudioCard {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Inbox,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    "No migration projects yet",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    "Start any workflow above, or load clearly labeled DEMO samples to preview reports.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedButton(
                                    onClick = onLoadDemoSamples,
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("load_demo_button")
                                ) {
                                    Icon(Icons.Outlined.Science, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Load DEMO Samples")
                                }
                            }
                        }
                    }
                } else {
                    items(projects.take(4), key = { it.id }) { project ->
                        ProjectSummaryRow(project = project, onClick = { onSelectProject(project) })
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    StudioCard(modifier = modifier) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun WorkflowLaunchCard(
    badge: String,
    title: String,
    description: String,
    icon: ImageVector,
    testTag: String,
    onClick: () -> Unit
) {
    StudioCard(
        modifier = Modifier.testTag(testTag),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                StatusBadge(text = badge, tone = BadgeTone.INFO)
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = "Open workflow",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun QuickSectionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    StudioCard(
        modifier = modifier.testTag(testTag),
        onClick = onClick
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun ProjectSummaryRow(
    project: MigrationProject,
    onClick: () -> Unit
) {
    val workflow = WorkflowType.fromWire(project.workflow)
    val status = ProjectStatus.fromWire(project.status)
    val tone = when {
        project.demoSample || status == ProjectStatus.DEMO -> BadgeTone.DEMO
        status == ProjectStatus.PROJECT_PACKAGED || status == ProjectStatus.PLAN_READY -> BadgeTone.SUCCESS
        status == ProjectStatus.ERROR -> BadgeTone.ERROR
        else -> BadgeTone.INFO
    }

    StudioCard(onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusBadge(
                        text = if (project.demoSample) "DEMO" else workflow.shortLabel,
                        tone = if (project.demoSample) BadgeTone.DEMO else BadgeTone.INFO
                    )
                    StatusBadge(text = status.label, tone = tone)
                }
                Text(
                    text = project.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${project.sourceFileName} • ${project.architecture.ifBlank { workflow.label }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = "Inspect report",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
