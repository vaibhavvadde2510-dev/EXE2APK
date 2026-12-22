package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.data.ProjectZipGenerator
import com.example.model.BuildErrorRepairPlan
import com.example.model.UiState

@Composable
fun ReleaseSigningCard(
    artifactSlug: String,
    onNotify: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var aliasName by remember { mutableStateOf("upload") }
    var showReleaseYaml by remember { mutableStateOf(false) }

    val keytoolText = remember(aliasName) { ProjectZipGenerator.keytoolReleaseCommand(aliasName) }
    val gradleSnippet = remember(aliasName) { ProjectZipGenerator.releaseSigningGradleSnippet(aliasName) }

    StudioCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Release Signing Setup", style = MaterialTheme.typography.titleMedium)
            }
            StatusBadge("Secrets Only", BadgeTone.SUCCESS)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Keep your .jks keystore outside Git. Pass passwords strictly through environment variables or GitHub Actions Secrets.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = aliasName,
            onValueChange = { aliasName = it.filter { ch -> ch.isLetterOrDigit() || ch == '_' || ch == '-' }.take(24) },
            label = { Text("Signing Key Alias") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        CodeBlockView(title = "Keytool Command", content = keytoolText)
        Spacer(Modifier.height(8.dp))
        CodeBlockView(title = "Gradle Release Config", content = gradleSnippet)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    clipboard.setText(AnnotatedString("$keytoolText\n\n$gradleSnippet"))
                    onNotify("Copied release signing configuration.")
                },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Copy Config")
            }
            TextButton(
                onClick = { showReleaseYaml = !showReleaseYaml },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) {
                Text(if (showReleaseYaml) "Hide Release CI" else "Show Release CI")
            }
        }
        if (showReleaseYaml) {
            Spacer(Modifier.height(8.dp))
            CodeBlockView(
                title = "release-signed.yml",
                content = ProjectZipGenerator.githubActionsReleaseWorkflow(artifactSlug)
            )
        }
    }
}

@Composable
fun BuildErrorRepairCard(
    buildRouteLabel: String,
    repairState: UiState<BuildErrorRepairPlan>,
    onDiagnose: (logText: String, routeLabel: String) -> Unit
) {
    var logInput by remember { mutableStateOf("") }
    val matchedLines = remember(logInput) {
        logInput.lineSequence()
            .filter { line ->
                val lower = line.lowercase()
                "error" in lower || "failure:" in lower || "exception" in lower || "unresolved" in lower
            }
            .take(5)
            .toList()
    }

    StudioCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text("Logs Diagnostics & AI Repair", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Paste a failing Gradle or CI log to highlight error lines and generate a structured Gemini repair plan.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = logInput,
            onValueChange = { logInput = it.take(6000) },
            label = { Text("Build Error Log") },
            placeholder = { Text("Paste Gradle or Actions error output...") },
            minLines = 3,
            maxLines = 6,
            modifier = Modifier.fillMaxWidth().testTag("build_error_log_input")
        )
        if (matchedLines.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("Highlighted Lines (${matchedLines.size})", style = MaterialTheme.typography.labelLarge)
            matchedLines.forEach { line ->
                Text("• ${line.take(140)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = { onDiagnose(logInput, buildRouteLabel) },
            enabled = logInput.isNotBlank() && repairState !is UiState.Loading,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("ai_error_repair_button")
        ) {
            if (repairState is UiState.Loading) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.width(8.dp))
                Text("Analyzing Log...")
            } else {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Repair with Gemini")
            }
        }
        when (repairState) {
            is UiState.Error -> {
                Spacer(Modifier.height(8.dp))
                HonestNoticeBanner("Diagnosis Error", repairState.message, Icons.Rounded.ErrorOutline, BadgeTone.ERROR)
            }
            is UiState.Success -> {
                val plan = repairState.data
                Spacer(Modifier.height(10.dp))
                HorizontalDivider()
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Diagnosis Result", style = MaterialTheme.typography.titleSmall)
                    StatusBadge(plan.severity, if (plan.severity in setOf("Critical", "High")) BadgeTone.ERROR else BadgeTone.WARNING)
                }
                Spacer(Modifier.height(4.dp))
                Text(plan.rootCause, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                KeyValueRow("Location", plan.affectedLocation, monospace = true)
                KeyValueRow("Model", plan.modelUsed, monospace = true)
                if (plan.fixSteps.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    plan.fixSteps.forEachIndexed { idx, step ->
                        Text("${idx + 1}. $step", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (plan.suggestedCommandOrSnippet.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    CodeBlockView(title = "Suggested Fix", content = plan.suggestedCommandOrSnippet)
                }
                if (plan.preventionTip.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text("Tip: ${plan.preventionTip}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            else -> Unit
        }
    }
}
