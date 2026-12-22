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
import com.example.data.ProjectZipGenerator
import com.example.model.BuildRoute
import com.example.model.GeneratedArtifact
import com.example.model.UiState
import com.example.model.WebWrapperConfig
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
fun WebToApkScreen(
    maxUploadMb: Int,
    config: WebWrapperConfig,
    zipState: UiState<ZipInspectionReport>,
    generationState: UiState<GeneratedArtifact>,
    onUpdateConfig: ((WebWrapperConfig) -> WebWrapperConfig) -> Unit,
    onPickWebZip: (Uri) -> Unit,
    onGeneratePackage: (BuildRoute) -> Unit,
    onShareArtifact: (GeneratedArtifact) -> Unit
) {
    var selectedRoute by remember { mutableStateOf(BuildRoute.GITHUB_ACTIONS) }
    var showWorkflowPreview by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onPickWebZip(uri)
    }

    val urlError = remember(config.targetUrl, config.enforceHttpsOnly) {
        ProjectZipGenerator.validateUrl(config.targetUrl, config.enforceHttpsOnly)
    }
    val pkgError = remember(config.packageName) {
        ProjectZipGenerator.validatePackageName(config.packageName)
    }
    val hexError = remember(config.accentHex) {
        ProjectZipGenerator.validateAccentHex(config.accentHex)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            ScreenHeader(
                eyebrow = "Workflow 3 • Secure WebView",
                title = "Web-to-APK Wrapper Generator",
                subtitle = "Generate an Android Studio Kotlin/Compose WebView project with strict URL validation, safe navigation, and CI build workflows."
            )
        }

        item {
            UploadDropzoneCard(
                title = "Inspect Web Project ZIP (Optional)",
                subtitle = "Optionally attach a React/HTML ZIP to detect stack & manifests safely. Max $maxUploadMb MB.",
                acceptLabel = "OPTIONAL .ZIP",
                buttonLabel = "Inspect Web ZIP",
                icon = Icons.Outlined.Language,
                isLoading = zipState is UiState.Loading,
                testTag = "web_zip_picker_button",
                onPickClick = { picker.launch(arrayOf("application/zip", "*/*")) }
            )
        }

        if (zipState is UiState.Success) {
            item {
                val z = zipState.data
                StudioCard {
                    Text("Attached Web Archive: ${z.fileName}", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(4.dp))
                    KeyValueRow("Stack", z.detectedStack)
                    KeyValueRow("HTML / CSS / JS", "${z.htmlFileCount} HTML • ${z.cssFileCount} CSS • ${z.jsFileCount} JS/TS", monospace = true)
                    KeyValueRow("index.html", if (z.hasIndexHtml) "Found" else "Not found")
                    KeyValueRow("Inline <script>", if (z.hasInlineScript) "Detected (review JS opt-in)" else "None detected")
                    KeyValueRow("package.json", if (z.hasPackageJson) "Found" else "Not found")
                    KeyValueRow("Blocked Paths", z.rejectedTraversalPaths.size.toString())
                    if (z.detectedExternalHosts.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "External Hosts Referenced: ${z.detectedExternalHosts.take(6).joinToString(", ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else if (zipState is UiState.Error) {
            item {
                HonestNoticeBanner(
                    title = "Web ZIP error",
                    body = zipState.message,
                    icon = Icons.Rounded.ErrorOutline,
                    tone = BadgeTone.ERROR
                )
            }
        }

        item {
            StudioCard {
                Text("Wrapper Configuration", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = config.appName,
                    onValueChange = { value -> onUpdateConfig { it.copy(appName = value.take(40)) } },
                    label = { Text("App Name (launcher label)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("web_app_name_input")
                )
                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = config.packageName,
                    onValueChange = { value -> onUpdateConfig { it.copy(packageName = value.trim()) } },
                    label = { Text("Package Name (applicationId)") },
                    isError = pkgError != null,
                    supportingText = pkgError?.let { { Text(it) } },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("web_package_input")
                )
                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = config.targetUrl,
                    onValueChange = { value -> onUpdateConfig { it.copy(targetUrl = value.trim()) } },
                    label = { Text("Target Web URL") },
                    isError = urlError != null,
                    supportingText = urlError?.let { { Text(it) } },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("web_url_input")
                )
                Spacer(Modifier.height(10.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = config.versionName,
                        onValueChange = { value -> onUpdateConfig { it.copy(versionName = value.take(16)) } },
                        label = { Text("Version") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = config.accentHex,
                        onValueChange = { value -> onUpdateConfig { it.copy(accentHex = value.take(7)) } },
                        label = { Text("Icon Accent Hex") },
                        isError = hexError != null,
                        supportingText = hexError?.let { { Text(it) } },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            StudioCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("WebView Security Hardening", style = MaterialTheme.typography.titleMedium)
                    StatusBadge(
                        text = if (!config.enableJavaScript && config.enforceHttpsOnly) "Hardened" else "Review",
                        tone = if (!config.enableJavaScript && config.enforceHttpsOnly) BadgeTone.SUCCESS else BadgeTone.WARNING
                    )
                }
                Spacer(Modifier.height(8.dp))

                SecurityToggleRow(
                    title = "Enforce HTTPS only",
                    subtitle = "Disables cleartext HTTP traffic in AndroidManifest.xml.",
                    checked = config.enforceHttpsOnly,
                    onCheckedChange = { onUpdateConfig { c -> c.copy(enforceHttpsOnly = it) } }
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                SecurityToggleRow(
                    title = "Lock navigation to same host",
                    subtitle = "Blocks external redirects, file://, content://, and javascript: URIs.",
                    checked = config.allowSameHostNavigationOnly,
                    onCheckedChange = { onUpdateConfig { c -> c.copy(allowSameHostNavigationOnly = it) } }
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                SecurityToggleRow(
                    title = "Enable JavaScript (Explicit Opt-In)",
                    subtitle = "Disabled by default for safety. Enable only if your trusted site requires JS.",
                    checked = config.enableJavaScript,
                    onCheckedChange = { onUpdateConfig { c -> c.copy(enableJavaScript = it) } }
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                SecurityToggleRow(
                    title = "Request INTERNET permission",
                    subtitle = "Required for remote http(s) URLs. Zero camera, location, or storage permissions are ever added.",
                    checked = config.includeInternetPermission,
                    onCheckedChange = { onUpdateConfig { c -> c.copy(includeInternetPermission = it) } }
                )
                if (config.enableJavaScript) {
                    Spacer(Modifier.height(6.dp))
                    HonestNoticeBanner(
                        title = "JavaScript enabled",
                        body = "Only wrap domains you own and trust. Keep same-host lock and HTTPS enabled to reduce XSS/redirect exposure.",
                        icon = Icons.Rounded.WarningAmber,
                        tone = BadgeTone.WARNING
                    )
                }
            }
        }

        item {
            StudioCard {
                Text("Build Route for Real APK", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "The hosted studio cannot execute Gradle directly on your Windows PC. Export the generated project and build via either supported route:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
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
                    onClick = { onGeneratePackage(selectedRoute) },
                    enabled = generationState !is UiState.Loading && urlError == null && pkgError == null && hexError == null,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("web_generate_zip_button")
                ) {
                    if (generationState is UiState.Loading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Icon(Icons.Rounded.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("Generate Android Studio ZIP")
                }

                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = { showWorkflowPreview = !showWorkflowPreview },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Outlined.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (showWorkflowPreview) "Hide Build YAML & Guide" else "Preview GitHub Actions YAML & Windows Guide")
                }
            }
        }

        if (showWorkflowPreview) {
            val slug = config.appName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "web_wrapper" }
            item {
                CodeBlockView(
                    title = ".github/workflows/android-apk.yml",
                    content = ProjectZipGenerator.githubActionsWorkflow(slug)
                )
            }
            item {
                CodeBlockView(
                    title = "BUILD_GUIDE_WINDOWS.md",
                    content = ProjectZipGenerator.windowsBuildGuide(config.appName, config.packageName)
                )
            }
        }

        when (generationState) {
            is UiState.Success -> {
                val art = generationState.data
                item {
                    HonestNoticeBanner(
                        title = "Project ZIP Generated: ${art.fileName}",
                        body = "${formatBytes(art.sizeBytes)} • Ready for Android Studio or GitHub Actions. No APK link is shown until you actually build the artifact.",
                        icon = Icons.Rounded.CheckCircle,
                        tone = BadgeTone.SUCCESS
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { onShareArtifact(art) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("web_share_zip_button")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Download / Share Project ZIP")
                    }
                }
            }
            is UiState.Error -> {
                item {
                    HonestNoticeBanner(
                        title = "Generation error",
                        body = generationState.message,
                        icon = Icons.Rounded.ErrorOutline,
                        tone = BadgeTone.ERROR
                    )
                }
            }
            else -> Unit
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun SecurityToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
