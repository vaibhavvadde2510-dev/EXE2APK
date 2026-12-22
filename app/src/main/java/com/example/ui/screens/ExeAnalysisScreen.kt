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
import com.example.model.ExeAiInsight
import com.example.model.GeneratedArtifact
import com.example.model.PeAnalysisReport
import com.example.model.UiState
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
fun ExeAnalysisScreen(
    maxUploadMb: Int,
    reportState: UiState<PeAnalysisReport>,
    aiState: UiState<ExeAiInsight>,
    exportedArtifact: GeneratedArtifact?,
    onPickExe: (Uri) -> Unit,
    onAskGemini: () -> Unit,
    onExportReport: () -> Unit,
    onShareArtifact: (GeneratedArtifact) -> Unit
) {
    var showRawAiJson by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onPickExe(uri)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            ScreenHeader(
                eyebrow = "Workflow 1 • Static Inspector",
                title = "EXE / MSI Compatibility Analyzer",
                subtitle = "Inspect PE headers, architecture, sections, and DLL imports on-device without executing the binary."
            )
        }

        item {
            HonestNoticeBanner(
                title = "Important limitation",
                body = "Raw Windows .exe or .msi files are NEVER executed and CANNOT be directly converted into native Android .apk files. Use this report for Winlator/Wine setup or source migration planning.",
                icon = Icons.Rounded.WarningAmber,
                tone = BadgeTone.WARNING
            )
        }

        item {
            UploadDropzoneCard(
                title = "Select a Windows binary",
                subtitle = "Parsed strictly read-only in temporary cache and deleted immediately after scanning. Max $maxUploadMb MB.",
                acceptLabel = ".EXE • .MSI • .DLL",
                buttonLabel = "Choose Binary File",
                icon = Icons.Outlined.Memory,
                isLoading = reportState is UiState.Loading,
                testTag = "exe_picker_button",
                onPickClick = { picker.launch(arrayOf("*/*")) }
            )
        }

        when (reportState) {
            is UiState.Error -> {
                item {
                    HonestNoticeBanner(
                        title = "Validation error",
                        body = reportState.message,
                        icon = Icons.Rounded.ErrorOutline,
                        tone = BadgeTone.ERROR
                    )
                }
            }
            is UiState.Success -> {
                val r = reportState.data
                item {
                    StudioCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(r.fileName, style = MaterialTheme.typography.titleLarge)
                                Text(
                                    "${formatBytes(r.fileSizeBytes)} • ${r.fileFormat}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusBadge(
                                text = "${r.compatibilityScore}/100",
                                tone = when {
                                    !r.validBinarySignature || r.compatibilityScore < 30 -> BadgeTone.ERROR
                                    r.compatibilityScore >= 65 -> BadgeTone.SUCCESS
                                    else -> BadgeTone.WARNING
                                }
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { (r.compatibilityScore / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(6.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(r.compatibilityVerdict, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(10.dp))
                        KeyValueRow("Architecture", r.architecture)
                        KeyValueRow("PE Format", r.peType)
                        KeyValueRow("Reported MIME", r.reportedMimeType, monospace = true)
                        KeyValueRow("Subsystem", r.subsystem)
                        KeyValueRow("Entry Point", r.entryPointHex, monospace = true)
                        KeyValueRow("Compile Time", r.compileTimestampUtc)
                        KeyValueRow(".NET Assembly", if (r.dotNetAssembly) "Yes (CLR header)" else "No")
                        KeyValueRow("Recommended", r.recommendedRuntime)
                        r.installerHint?.let { KeyValueRow("Installer Hint", it) }
                        r.packedHint?.let { KeyValueRow("Packer Hint", it) }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        KeyValueRow("SHA-256", r.sha256Hash, monospace = true)
                    }
                }

                if (r.sections.isNotEmpty()) {
                    item {
                        StudioCard {
                            Text("PE Sections (${r.sections.size})", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(8.dp))
                            r.sections.take(12).forEach { sec ->
                                KeyValueRow(
                                    label = sec.name,
                                    value = "raw ${formatBytes(sec.rawSize)} • virt ${formatBytes(sec.virtualSize)} • ${sec.characteristicsHex}",
                                    monospace = true
                                )
                            }
                        }
                    }
                }

                if (r.dependencyCategories.isNotEmpty()) {
                    item {
                        StudioCard {
                            Text("Windows Dependency Profile", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(6.dp))
                            r.dependencyCategories.forEach { cat ->
                                Text(
                                    "• $cat",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 2.dp)
                                )
                            }
                        }
                    }
                }

                if (r.detectedImports.isNotEmpty()) {
                    item {
                        StudioCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Imported Libraries (${r.detectedImports.size})", style = MaterialTheme.typography.titleMedium)
                                if (r.peImportTableDlls.isNotEmpty()) {
                                    StatusBadge("PE Import Table", BadgeTone.SUCCESS)
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                r.detectedImports.joinToString("  •  "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                item {
                    StudioCard {
                        Text("Winlator / Wine Guidance", style = MaterialTheme.typography.titleMedium)
                        if (r.winlatorConfig.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            r.winlatorConfig.forEach { (k, v) ->
                                KeyValueRow(k, v)
                            }
                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        } else {
                            Spacer(Modifier.height(8.dp))
                        }
                        r.winlatorNotes.forEach { note ->
                            Text(
                                "• $note",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onAskGemini,
                                enabled = aiState !is UiState.Loading && aiState !is UiState.Streaming,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("exe_ai_button")
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("AI Analysis")
                            }
                            OutlinedButton(
                                onClick = onExportReport,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("exe_export_button")
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Export ZIP")
                            }
                        }
                    }
                }

                when (aiState) {
                    is UiState.Loading -> {
                        item {
                            StudioCard {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Text("Generating structured Gemini JSON analysis...", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                    is UiState.Success -> {
                        val insight = aiState.data
                        item {
                            StudioCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Gemini AI Explanation", style = MaterialTheme.typography.titleMedium)
                                    StatusBadge(
                                        text = insight.compatibilityRating,
                                        tone = when (insight.compatibilityRating) {
                                            "High" -> BadgeTone.SUCCESS
                                            "Moderate" -> BadgeTone.WARNING
                                            else -> BadgeTone.ERROR
                                        }
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(insight.executiveSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(8.dp))
                                KeyValueRow("Runtime Path", insight.recommendedRuntime)
                                KeyValueRow("Model", insight.modelUsed, monospace = true)
                                if (insight.winlatorSettings.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text("Winlator / Wine Settings", style = MaterialTheme.typography.labelLarge)
                                    insight.winlatorSettings.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                }
                                if (insight.potentialBlockers.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text("Potential Blockers", style = MaterialTheme.typography.labelLarge)
                                    insight.potentialBlockers.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                }
                                if (insight.androidAlternatives.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text("Android Alternatives", style = MaterialTheme.typography.labelLarge)
                                    insight.androidAlternatives.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                }
                                Spacer(Modifier.height(8.dp))
                                HonestNoticeBanner(
                                    title = "Honesty Note",
                                    body = insight.honestyDisclaimer,
                                    icon = Icons.Rounded.VerifiedUser,
                                    tone = BadgeTone.INFO
                                )
                                TextButton(
                                    onClick = { showRawAiJson = !showRawAiJson },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text(if (showRawAiJson) "Hide Structured JSON" else "View Structured JSON")
                                }
                                if (showRawAiJson) {
                                    CodeBlockView(title = "gemini_exe_insight.json", content = insight.rawJson)
                                }
                            }
                        }
                    }
                    is UiState.Error -> {
                        item {
                            HonestNoticeBanner(
                                title = "Gemini AI Error",
                                body = aiState.message,
                                icon = Icons.Rounded.ErrorOutline,
                                tone = BadgeTone.ERROR
                            )
                        }
                    }
                    else -> Unit
                }

                exportedArtifact?.let { art ->
                    item {
                        HonestNoticeBanner(
                            title = "Report ZIP Ready: ${art.fileName}",
                            body = "${formatBytes(art.sizeBytes)} • Contains winlator_profile.json + COMPATIBILITY_REPORT.md (no APK).",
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
                            Text("Share Report ZIP")
                        }
                    }
                }
            }
            else -> Unit
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}
