package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt
import com.example.data.IconGenerator
import com.example.data.LauncherIconConfig
import com.example.model.GeneratedArtifact
import com.example.model.UiState
import com.example.ui.components.BadgeTone
import com.example.ui.components.HonestNoticeBanner
import com.example.ui.components.ScreenHeader
import com.example.ui.components.StudioCard
import com.example.ui.components.formatBytes

@Composable
fun IconGeneratorScreen(
    iconExportState: UiState<GeneratedArtifact>,
    onExportIconPack: (LauncherIconConfig) -> Unit,
    onShareArtifact: (GeneratedArtifact) -> Unit
) {
    var appLabel by remember { mutableStateOf("MyApp") }
    var monogram by remember { mutableStateOf("EX") }
    var backgroundHex by remember { mutableStateOf("#0B1220") }
    var foregroundHex by remember { mutableStateOf("#3B82F6") }
    var textHex by remember { mutableStateOf("#FFFFFF") }
    var cornerFrac by remember { mutableFloatStateOf(0.24f) }

    val bgColor = remember(backgroundHex) { parseSafeColor(backgroundHex, Color(0xFF0B1220)) }
    val fgColor = remember(foregroundHex) { parseSafeColor(foregroundHex, Color(0xFF3B82F6)) }
    val txtColor = remember(textHex) { parseSafeColor(textHex, Color.White) }
    val allValid = IconGenerator.isValidHex(backgroundHex) &&
        IconGenerator.isValidHex(foregroundHex) &&
        IconGenerator.isValidHex(textHex)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            ScreenHeader(
                eyebrow = "Medium Priority • Branding Tool",
                title = "Adaptive Icon Generator",
                subtitle = "Design and export real Android adaptive launcher icon XMLs plus square & round PNG mipmaps (mdpi through xxxhdpi)."
            )
        }

        item {
            StudioCard {
                Text("Live Adaptive Preview", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Squircle preview
                    Box(modifier = Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawRoundRect(
                                color = bgColor,
                                cornerRadius = CornerRadius(size.width * cornerFrac, size.height * cornerFrac)
                            )
                            val inset = size.width * 0.22f
                            drawRoundRect(
                                color = fgColor,
                                topLeft = Offset(inset, inset),
                                size = Size(size.width - inset * 2, size.height - inset * 2),
                                cornerRadius = CornerRadius(size.width * 0.16f, size.height * 0.16f)
                            )
                        }
                        Text(
                            monogram.uppercase().take(3).ifBlank { "A" },
                            color = txtColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (monogram.length <= 2) 26.sp else 20.sp
                        )
                    }
                    // Circle preview
                    Box(modifier = Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawCircle(color = bgColor)
                            val inset = size.width * 0.22f
                            drawRoundRect(
                                color = fgColor,
                                topLeft = Offset(inset, inset),
                                size = Size(size.width - inset * 2, size.height - inset * 2),
                                cornerRadius = CornerRadius(size.width * 0.16f, size.height * 0.16f)
                            )
                        }
                        Text(
                            monogram.uppercase().take(3).ifBlank { "A" },
                            color = txtColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (monogram.length <= 2) 26.sp else 20.sp
                        )
                    }
                }
            }
        }

        item {
            StudioCard {
                Text("Customize Colors & Glyph", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = appLabel,
                        onValueChange = { appLabel = it.take(30) },
                        label = { Text("App Name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = monogram,
                        onValueChange = { monogram = it.take(3).uppercase() },
                        label = { Text("Monogram (1-3)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = backgroundHex,
                        onValueChange = { backgroundHex = it.take(7) },
                        label = { Text("Background") },
                        isError = !IconGenerator.isValidHex(backgroundHex),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = foregroundHex,
                        onValueChange = { foregroundHex = it.take(7) },
                        label = { Text("Badge") },
                        isError = !IconGenerator.isValidHex(foregroundHex),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = textHex,
                        onValueChange = { textHex = it.take(7) },
                        label = { Text("Text") },
                        isError = !IconGenerator.isValidHex(textHex),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text("Corner Roundness: ${(cornerFrac * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
                Slider(value = cornerFrac, onValueChange = { cornerFrac = it }, valueRange = 0.05f..0.48f)
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        onExportIconPack(
                            LauncherIconConfig(
                                appLabel = appLabel.ifBlank { "MyApp" },
                                monogram = monogram.ifBlank { "A" },
                                backgroundHex = backgroundHex,
                                foregroundHex = foregroundHex,
                                textHex = textHex,
                                cornerRadiusFraction = cornerFrac
                            )
                        )
                    },
                    enabled = allValid && iconExportState !is UiState.Loading,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("export_icon_pack_button")
                ) {
                    if (iconExportState is UiState.Loading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Icon(Icons.Rounded.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("Export Adaptive Icon ZIP")
                }
            }
        }

        when (iconExportState) {
            is UiState.Error -> item {
                HonestNoticeBanner("Export Failed", iconExportState.message, Icons.Rounded.ErrorOutline, BadgeTone.ERROR)
            }
            is UiState.Success -> {
                val art = iconExportState.data
                item {
                    HonestNoticeBanner(
                        title = "Icon Pack Ready: ${art.fileName}",
                        body = "${formatBytes(art.sizeBytes)} • Includes anydpi-v26 XMLs + square & round PNG mipmaps (mdpi..xxxhdpi).",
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
                        Text("Share Icon Pack ZIP")
                    }
                }
            }
            else -> Unit
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

private fun parseSafeColor(hex: String, fallback: Color): Color =
    runCatching { Color(hex.trim().toColorInt()) }.getOrDefault(fallback)
