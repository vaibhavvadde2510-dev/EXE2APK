package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.example.data.AppStrings
import com.example.data.UserSettings
import com.example.model.BuildRoute
import com.example.model.GeminiConnectionStatus
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.ui.components.BadgeTone
import com.example.ui.components.CodeBlockView
import com.example.ui.components.HonestNoticeBanner
import com.example.ui.components.KeyValueRow
import com.example.ui.components.ScreenHeader
import com.example.ui.components.StatusBadge
import com.example.ui.components.StudioCard

@Composable
fun SettingsScreen(
    userEmail: String?,
    settings: UserSettings,
    userProfileState: UiState<UserProfile?>,
    profileSaveState: UiState<String>,
    onSaveProfile: (displayName: String, organization: String, preferredBuildRoute: BuildRoute, bio: String) -> Unit,
    connectionTestState: UiState<GeminiConnectionStatus>,
    onTestGeminiConnection: () -> Unit,
    onToggleDarkMode: (Boolean) -> Unit,
    onChangeLanguage: (String) -> Unit,
    onChangeMaxUploadMb: (Int) -> Unit,
    onToggleEnforceHttps: (Boolean) -> Unit,
    onToggleDisableJs: (Boolean) -> Unit,
    onSignOut: () -> Unit
) {
    var showRawHealthJson by remember { mutableStateOf(false) }

    val loadedProfile = (userProfileState as? UiState.Success)?.data
    var displayName by remember { mutableStateOf("") }
    var organization by remember { mutableStateOf("") }
    var preferredRoute by remember { mutableStateOf(BuildRoute.GITHUB_ACTIONS) }
    var bio by remember { mutableStateOf("") }
    var initializedFromProfile by remember { mutableStateOf(false) }

    LaunchedEffect(userProfileState) {
        if (userProfileState is UiState.Success) {
            val p = userProfileState.data
            if (p != null) {
                displayName = p.displayName
                organization = p.organization
                preferredRoute = BuildRoute.fromWire(p.preferredBuildRoute)
                bio = p.bio
                initializedFromProfile = true
            } else if (!initializedFromProfile) {
                displayName = userEmail?.substringBefore('@')?.take(60).orEmpty()
                initializedFromProfile = true
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            ScreenHeader(
                eyebrow = "Preferences & Security",
                title = "Settings",
                subtitle = "Manage your Firestore profile, inspection limits, WebView security defaults, Gemini health check, and account session."
            )
        }

        // User Profile Management Card (Cloud Firestore /users/{uid})
        item {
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
                        Icon(
                            imageVector = Icons.Rounded.ManageAccounts,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text("User Profile", style = MaterialTheme.typography.titleMedium)
                    }
                    when (userProfileState) {
                        is UiState.Loading -> StatusBadge("Loading", BadgeTone.INFO)
                        is UiState.Error -> StatusBadge("Error", BadgeTone.ERROR)
                        is UiState.Success -> StatusBadge(
                            if (loadedProfile != null) "Synced" else "Not Saved",
                            if (loadedProfile != null) BadgeTone.SUCCESS else BadgeTone.DEMO
                        )
                        else -> Unit
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Stored privately in Cloud Firestore under your user ID. Never store API keys or passwords in your profile.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))

                if (userProfileState is UiState.Error) {
                    HonestNoticeBanner(
                        title = "Profile Load Error",
                        body = userProfileState.message,
                        icon = Icons.Rounded.ErrorOutline,
                        tone = BadgeTone.ERROR
                    )
                    Spacer(Modifier.height(10.dp))
                }

                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it.take(60) },
                    label = { Text("Display Name") },
                    supportingText = { Text("${displayName.length}/60 characters") },
                    singleLine = true,
                    isError = displayName.isBlank(),
                    modifier = Modifier.fillMaxWidth().testTag("profile_display_name")
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = organization,
                    onValueChange = { organization = it.take(80) },
                    label = { Text("Organization / Team (Optional)") },
                    supportingText = { Text("${organization.length}/80 characters") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("profile_organization")
                )
                Spacer(Modifier.height(10.dp))
                Text("Preferred Build Route", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BuildRoute.entries.forEach { route ->
                        FilterChip(
                            selected = preferredRoute == route,
                            onClick = { preferredRoute = route },
                            label = { Text(route.label) },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("profile_route_${route.wireName.lowercase()}")
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = bio,
                    onValueChange = { bio = it.take(200) },
                    label = { Text("Migration Notes / Bio (Optional)") },
                    supportingText = { Text("${bio.length}/200 characters") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth().testTag("profile_bio")
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { onSaveProfile(displayName, organization, preferredRoute, bio) },
                    enabled = displayName.isNotBlank() && profileSaveState !is UiState.Loading,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("save_profile_button")
                ) {
                    if (profileSaveState is UiState.Loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Saving Profile...")
                    } else {
                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Save Profile")
                    }
                }
                when (profileSaveState) {
                    is UiState.Success -> {
                        Spacer(Modifier.height(8.dp))
                        HonestNoticeBanner(
                            title = "Saved",
                            body = profileSaveState.data,
                            icon = Icons.Rounded.CheckCircleOutline,
                            tone = BadgeTone.SUCCESS
                        )
                    }
                    is UiState.Error -> {
                        Spacer(Modifier.height(8.dp))
                        HonestNoticeBanner(
                            title = "Save Failed",
                            body = profileSaveState.message,
                            icon = Icons.Rounded.ErrorOutline,
                            tone = BadgeTone.ERROR
                        )
                    }
                    else -> Unit
                }
            }
        }

        // Gemini AI Connection Test Card
        item {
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
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text("Gemini AI Connection", style = MaterialTheme.typography.titleMedium)
                    }
                    when (connectionTestState) {
                        is UiState.Success -> StatusBadge(
                            if (connectionTestState.data.connected) "Connected" else "Check",
                            if (connectionTestState.data.connected) BadgeTone.SUCCESS else BadgeTone.WARNING
                        )
                        is UiState.Error -> StatusBadge("Error", BadgeTone.ERROR)
                        is UiState.Loading -> StatusBadge("Testing", BadgeTone.INFO)
                        else -> StatusBadge("Untested", BadgeTone.DEMO)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Uses Firebase AI Logic with App Check attestation (primary: gemini-4-hydrogen, fallback: gemini-3.5-flash-lite). Zero API keys are stored in client code or this APK.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onTestGeminiConnection,
                    enabled = connectionTestState !is UiState.Loading,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("test_gemini_connection_button")
                ) {
                    if (connectionTestState is UiState.Loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Testing Gemini Connection...")
                    } else {
                        Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Run Connection Test")
                    }
                }

                when (connectionTestState) {
                    is UiState.Success -> {
                        val s = connectionTestState.data
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider()
                        Spacer(Modifier.height(8.dp))
                        KeyValueRow("Status", if (s.connected) "OK (Live JSON Response)" else "Unexpected payload")
                        KeyValueRow("Model Verified", s.modelUsed, monospace = true)
                        KeyValueRow("Latency", "${s.latencyMs} ms", monospace = true)
                        KeyValueRow("Response", s.message)
                        if (s.rawJson.isNotBlank()) {
                            TextButton(
                                onClick = { showRawHealthJson = !showRawHealthJson },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(if (showRawHealthJson) "Hide Raw JSON" else "View Raw JSON")
                            }
                            if (showRawHealthJson) {
                                CodeBlockView(title = "Health Check JSON", content = s.rawJson)
                            }
                        }
                    }
                    is UiState.Error -> {
                        Spacer(Modifier.height(12.dp))
                        HonestNoticeBanner(
                            title = "Connection Test Failed",
                            body = connectionTestState.message,
                            icon = Icons.Rounded.ErrorOutline,
                            tone = BadgeTone.ERROR
                        )
                    }
                    else -> Unit
                }
            }
        }

        item {
            StudioCard {
                Text("Appearance & Language", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Dark Navy Studio Theme", style = MaterialTheme.typography.titleSmall)
                        Text("Toggle off for crisp light SaaS theme", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = settings.darkMode, onCheckedChange = onToggleDarkMode)
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Translate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text("Interface Language", style = MaterialTheme.typography.titleSmall)
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppStrings.supportedLanguages.forEach { option ->
                        FilterChip(
                            selected = settings.appLanguage == option.code,
                            onClick = { onChangeLanguage(option.code) },
                            label = { Text(option.nativeName) },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("lang_chip_${option.code}")
                        )
                    }
                }
            }
        }

        item {
            StudioCard {
                Text("Upload & Security Guardrails", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text("Maximum file inspection limit: ${settings.maxUploadMb} MB", style = MaterialTheme.typography.titleSmall)
                Slider(
                    value = settings.maxUploadMb.toFloat(),
                    onValueChange = { onChangeMaxUploadMb(it.toInt()) },
                    valueRange = 10f..200f,
                    steps = 18
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Enforce HTTPS by default", style = MaterialTheme.typography.titleSmall)
                        Text("Blocks cleartext HTTP in generated wrappers", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = settings.enforceHttpsByDefault, onCheckedChange = onToggleEnforceHttps)
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Disable WebView JS by default", style = MaterialTheme.typography.titleSmall)
                        Text("Requires explicit per-project opt-in", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = settings.disableJsByDefault, onCheckedChange = onToggleDisableJs)
                }
            }
        }

        item {
            StudioCard {
                Text("Google Account", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                KeyValueRow("Signed in as", userEmail ?: "Authenticated user")
                KeyValueRow("Storage Scope", "users/{uid}/ (Strict isolation)")
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onSignOut,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("sign_out_button"),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Sign Out")
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}
