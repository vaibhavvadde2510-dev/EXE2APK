package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.model.BatchAnalysisItem
import com.example.model.UiState
import com.example.ui.components.BadgeTone
import com.example.ui.components.HonestNoticeBanner
import com.example.ui.components.KeyValueRow
import com.example.ui.components.ScreenHeader
import com.example.ui.components.StatusBadge
import com.example.ui.components.StudioCard
import com.example.ui.components.UploadDropzoneCard
import com.example.ui.components.formatBytes

@Composable
fun BatchAnalysisScreen(
    maxUploadMb: Int,
    batchState: UiState<List<BatchAnalysisItem>>,
    onPickFiles: (List<Uri>) -> Unit,
    onClearBatch: () -> Unit
) {
    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) onPickFiles(uris.take(15))
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            ScreenHeader(
                eyebrow = "Medium Priority • Batch Inspector",
                title = "Batch Project Analysis",
                subtitle = "Select up to 15 mixed files (.exe, .msi, .zip, .apk) to inspect sequentially on-device without executing binaries."
            )
        }

        item {
            UploadDropzoneCard(
                title = "Select multiple files to scan",
                subtitle = "Routes each file to the right static analyzer (PE header, ZIP stack, or APK permission/risk scanner). Max $maxUploadMb MB each.",
                acceptLabel = ".EXE • .MSI • .ZIP • .APK",
                buttonLabel = "Choose Multiple Files",
                icon = Icons.Outlined.Layers,
                isLoading = batchState is UiState.Loading,
                testTag = "batch_picker_button",
                onPickClick = { picker.launch(arrayOf("*/*")) }
            )
        }

        when (batchState) {
            is UiState.Loading -> item {
                StudioCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Inspecting selected files safely...", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            is UiState.Error -> item {
                HonestNoticeBanner("Batch Error", batchState.message, Icons.Rounded.ErrorOutline, BadgeTone.ERROR)
            }
            is UiState.Success -> {
                val results = batchState.data
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Batch Results (${results.size})", style = MaterialTheme.typography.titleLarge)
                        TextButton(onClick = onClearBatch, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Clear")
                        }
                    }
                }
                items(results) { item ->
                    StudioCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(item.fileName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            StatusBadge(item.scoreOrRisk, if (item.warning) BadgeTone.WARNING else BadgeTone.SUCCESS)
                        }
                        Spacer(Modifier.height(4.dp))
                        KeyValueRow("Type / Size", "${item.fileType} • ${formatBytes(item.fileSizeBytes)}")
                        Text(item.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            else -> Unit
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}
