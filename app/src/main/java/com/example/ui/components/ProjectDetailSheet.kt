package com.example.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.model.MigrationProject
import com.example.model.ProjectStatus
import com.example.model.WorkflowType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectDetailSheet(
    project: MigrationProject,
    onUpdateProjectStatus: (String, ProjectStatus) -> Unit,
    onDismiss: () -> Unit
) {
    val workflow = WorkflowType.fromWire(project.workflow)
    val status = ProjectStatus.fromWire(project.status)

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (project.demoSample) StatusBadge("DEMO", BadgeTone.DEMO)
                    StatusBadge(workflow.shortLabel, BadgeTone.INFO)
                    StatusBadge(status.label, if (project.demoSample) BadgeTone.DEMO else BadgeTone.SUCCESS)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close report")
                }
            }

            Text(project.title, style = MaterialTheme.typography.headlineSmall)
            if (project.summary.isNotBlank()) {
                Text(project.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            StudioCard {
                KeyValueRow("Source", project.sourceFileName)
                KeyValueRow("Size", formatBytes(project.sourceFileSizeBytes))
                if (project.architecture.isNotBlank()) KeyValueRow("Architecture / Stack", project.architecture)
                if (project.compatibilityLevel.isNotBlank()) KeyValueRow("Compatibility", project.compatibilityLevel)
                if (project.sha256Hash.isNotBlank()) KeyValueRow("SHA-256", project.sha256Hash, monospace = true)
            }

            if (!project.demoSample && project.id.isNotBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Project Status",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            ProjectStatus.ANALYZED,
                            ProjectStatus.PLAN_READY,
                            ProjectStatus.PROJECT_PACKAGED,
                            ProjectStatus.ERROR
                        ).forEach { target ->
                            FilterChip(
                                selected = status == target,
                                onClick = {
                                    if (status != target) onUpdateProjectStatus(project.id, target)
                                },
                                label = { Text(target.label) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                }
            }

            if (project.highlights.isNotBlank()) {
                CodeBlockView(title = "Inspection Highlights", content = project.highlights)
            }
            if (project.aiReport.isNotBlank()) {
                CodeBlockView(title = "AI Report / Guidance", content = project.aiReport)
            }
        }
    }
}
