package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.model.ApkSecurityReport
import com.example.model.PermissionRisk
import com.example.model.UiState
import com.example.model.VirusTotalHashResult
import com.example.ui.components.BadgeTone
import com.example.ui.components.HonestNoticeBanner
import com.example.ui.components.KeyValueRow
import com.example.ui.components.ScreenHeader
import com.example.ui.components.StatusBadge
import com.example.ui.components.StudioCard
import com.example.ui.components.UploadDropzoneCard
import com.example.ui.components.formatBytes

@Composable
fun SecurityScanScreen(
    maxUploadMb: Int,
    reportState: UiState<ApkSecurityReport>,
    virusTotalState: UiState<VirusTotalHashResult>,
    onPickApk: (Uri) -> Unit,
    onLookupVirusTotal: (sha256: String, ephemeralApiKey: String) -> Unit
) {
    val context = LocalContext.current
    var vtApiKey by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onPickApk(uri)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            ScreenHeader(
                eyebrow = "High Priority • Static Security Lab",
                title = "APK Permission & Malware Scan",
                subtitle = "Inspect declared Android permissions, Play Policy restricted flags, DEX heuristic risk indicators, and optional VirusTotal SHA-256 hash lookups."
            )
        }

        item {
            HonestNoticeBanner(
                title = "Zero execution & hash-only lookup",
                body = "APKs are scanned strictly read-only without installing or executing them. Optional VirusTotal checks send only the SHA-256 hash with an in-memory key—never stored and never uploading your binary.",
                icon = Icons.Rounded.Shield,
                tone = BadgeTone.INFO
            )
        }

        item {
            UploadDropzoneCard(
                title = "Select an APK or AAB to audit",
                subtitle = "Extracts permissions, native ABI libraries, DEX count, signatures, and risky API indicators. Max $maxUploadMb MB.",
                acceptLabel = ".APK • .AAB",
                buttonLabel = "Choose APK File",
                icon = Icons.Outlined.Security,
                isLoading = reportState is UiState.Loading,
                testTag = "apk_security_picker_button",
                onPickClick = { picker.launch(arrayOf("*/*")) }
            )
        }

        when (reportState) {
            is UiState.Error -> item {
                HonestNoticeBanner("Scan Error", reportState.message, Icons.Rounded.ErrorOutline, BadgeTone.ERROR)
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
                                    "${formatBytes(r.fileSizeBytes)} • ${r.dexCount} DEX file(s)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusBadge(
                                text = "Risk ${r.riskScore}/100",
                                tone = when {
                                    r.riskScore >= 60 -> BadgeTone.ERROR
                                    r.riskScore >= 30 -> BadgeTone.WARNING
                                    else -> BadgeTone.SUCCESS
                                }
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { (r.riskScore / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(6.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(r.riskVerdict, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(6.dp))
                        KeyValueRow("SHA-256", r.sha256Hash, monospace = true)
                        KeyValueRow("v1 Signature Files", r.signatureFiles.ifEmpty { listOf("None (v2/v3 or unsigned)") }.joinToString(", "))
                        if (r.nativeAbiLibs.isNotEmpty()) {
                            KeyValueRow("Native Libs (${r.nativeAbiLibs.size})", r.nativeAbiLibs.take(6).joinToString(", "), monospace = true)
                        }
                    }
                }

                if (r.riskyCombinations.isNotEmpty()) {
                    item {
                        HonestNoticeBanner(
                            title = "Risky Permission Combinations",
                            body = r.riskyCombinations.joinToString("\n• ", prefix = "• "),
                            icon = Icons.Rounded.GppBad,
                            tone = BadgeTone.ERROR
                        )
                    }
                }

                item {
                    StudioCard {
                        Text("Declared Permissions (${r.permissions.size})", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        if (r.permissions.isEmpty()) {
                            Text(
                                "No android.permission.* strings extracted from manifest.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                r.permissions.forEach { perm ->
                                    val tone = when (perm.risk) {
                                        PermissionRisk.RESTRICTED -> BadgeTone.ERROR
                                        PermissionRisk.DANGEROUS -> BadgeTone.WARNING
                                        PermissionRisk.NORMAL -> BadgeTone.SUCCESS
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                            Text(perm.shortName, style = MaterialTheme.typography.titleSmall)
                                            Text(perm.guidance, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        StatusBadge(perm.risk.name, tone)
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    StudioCard {
                        Text("Heuristic Malware Indicators (${r.malwareIndicators.size})", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        if (r.malwareIndicators.isEmpty()) {
                            Text(
                                "No suspicious API patterns matched inside scanned DEX bytes.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            r.malwareIndicators.forEach { hit ->
                                Text("• $hit", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        r.warnings.forEach { w ->
                            Text("Note: $w", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                // Optional VirusTotal v3 SHA-256 Lookup
                item {
                    StudioCard {
                        Text("VirusTotal Hash Reputation (Optional)", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Paste your own VirusTotal v3 API key to check this SHA-256 hash online. Key stays strictly in RAM for this call and is never saved.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = vtApiKey,
                            onValueChange = { vtApiKey = it.trim() },
                            label = { Text("VirusTotal API Key (Ephemeral)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("vt_api_key_input")
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = { onLookupVirusTotal(r.sha256Hash, vtApiKey) },
                            enabled = vtApiKey.isNotBlank() && virusTotalState !is UiState.Loading,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("vt_lookup_button")
                        ) {
                            if (virusTotalState is UiState.Loading) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                Spacer(Modifier.width(8.dp))
                                Text("Checking SHA-256...")
                            } else {
                                Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Check SHA-256 on VirusTotal")
                            }
                        }

                        when (virusTotalState) {
                            is UiState.Error -> {
                                Spacer(Modifier.height(8.dp))
                                HonestNoticeBanner("VirusTotal Error", virusTotalState.message, Icons.Rounded.ErrorOutline, BadgeTone.ERROR)
                            }
                            is UiState.Success -> {
                                val vt = virusTotalState.data
                                Spacer(Modifier.height(10.dp))
                                HonestNoticeBanner(
                                    title = if (vt.maliciousCount > 0) "Detections Found" else if (vt.found) "Clean Reputation" else "Not Indexed Yet",
                                    body = "${vt.message} (Malicious: ${vt.maliciousCount}, Suspicious: ${vt.suspiciousCount}, Harmless: ${vt.harmlessCount}, Undetected: ${vt.undetectedCount})",
                                    icon = if (vt.maliciousCount > 0) Icons.Rounded.WarningAmber else Icons.Rounded.CheckCircle,
                                    tone = if (vt.maliciousCount > 0) BadgeTone.ERROR else if (vt.found) BadgeTone.SUCCESS else BadgeTone.INFO
                                )
                                TextButton(
                                    onClick = {
                                        if (vt.permalink.startsWith("https://")) {
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, vt.permalink.toUri()))
                                            }
                                        }
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open VirusTotal report", modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Open VirusTotal Report")
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            }
            else -> Unit
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}
