package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.ProjectZipGenerator
import com.example.model.AppDestination
import com.example.ui.components.BadgeTone
import com.example.ui.components.CodeBlockView
import com.example.ui.components.HonestNoticeBanner
import com.example.ui.components.KeyValueRow
import com.example.ui.components.ScreenHeader
import com.example.ui.components.StatusBadge
import com.example.ui.components.StudioCard

private data class RoadmapStage(
    val number: String,
    val title: String,
    val status: String,
    val tone: BadgeTone,
    val summary: String,
    val target: AppDestination,
    val actionLabel: String,
    val icon: ImageVector
)

private val ROADMAP_STAGES = listOf(
    RoadmapStage(
        number = "01",
        title = "Foundation",
        status = "Complete",
        tone = BadgeTone.SUCCESS,
        summary = "Responsive Studio dashboard, Google Sign-In via Credential Manager, Cloud Firestore per-user isolation, and Firebase AI Logic (Gemini with App Check).",
        target = AppDestination.SETTINGS,
        actionLabel = "Settings & Gemini Check",
        icon = Icons.Rounded.VerifiedUser
    ),
    RoadmapStage(
        number = "02",
        title = "Conversion",
        status = "Complete",
        tone = BadgeTone.SUCCESS,
        summary = "Static EXE/MSI PE header & import analyzer (never executed), AI source-code Android rebuilder with GitHub repo import, and hardened Web-to-APK wrapper.",
        target = AppDestination.EXE_ANALYSIS,
        actionLabel = "Open EXE Analyzer",
        icon = Icons.Rounded.Memory
    ),
    RoadmapStage(
        number = "03",
        title = "Build Infrastructure",
        status = "Complete",
        tone = BadgeTone.SUCCESS,
        summary = "Exportable Android Studio Kotlin/Compose ZIPs, Windows local Gradle guides, and GitHub Actions CI workflows with live run, step, and artifact tracking.",
        target = AppDestination.BUILD_CENTER,
        actionLabel = "Open Build Center",
        icon = Icons.Rounded.Build
    ),
    RoadmapStage(
        number = "04",
        title = "Quality & Security",
        status = "Verified",
        tone = BadgeTone.INFO,
        summary = "Automated JVM & Robolectric test coverage, Zip Slip blocking, APK permission & DEX heuristic scanner, optional VirusTotal hash lookup, and AI log repair.",
        target = AppDestination.SECURITY_SCAN,
        actionLabel = "Open Security Lab",
        icon = Icons.Rounded.Security
    ),
    RoadmapStage(
        number = "05",
        title = "Release & Packaging",
        status = "Ready",
        tone = BadgeTone.SUCCESS,
        summary = "Secret-based release signing (keytool + GitHub Secrets), adaptive icon pack ZIP export, AAB packaging guide, and Play Policy compliance checklist.",
        target = AppDestination.ICON_GENERATOR,
        actionLabel = "Open Icon Generator",
        icon = Icons.Rounded.RocketLaunch
    )
)

@Composable
fun HelpDocsScreen(
    onNavigate: (AppDestination) -> Unit = {}
) {
    val apkVerifyCommands = """
        # 1. Verify APK v2/v3/v4 signature & signer certificate fingerprint
        apksigner verify --verbose --print-certs app-release.apk

        # 2. Compute and compare SHA-256 checksum (Windows PowerShell)
        Get-FileHash -Algorithm SHA256 app-release.apk

        # 3. Inspect packaged permissions and targetSdk via aapt2
        aapt2 dump badging app-release.apk | Select-String "package:|sdkVersion:|uses-permission:"

        # 4. Validate release Android App Bundle (.aab) with bundletool
        bundletool validate --bundle=app-release.aab
    """.trimIndent()

    val releaseChecklist = """
        1. Run unit & Robolectric tests:
           ./gradlew :app:testDebugUnitTest
        2. Run static APK permission & DEX check in Security Lab (no restricted flags).
        3. Generate release keystore locally (keep .jks out of Git & Firestore).
        4. Set GitHub Secrets: ANDROID_KEYSTORE_BASE64, ANDROID_STORE_PASSWORD,
           ANDROID_KEY_ALIAS, ANDROID_KEY_PASSWORD.
        5. Build signed bundle:
           ./gradlew :app:bundleRelease
        6. Verify signature & SHA-256 with apksigner before uploading to Google Play Console.
        7. Enroll in Play App Signing, upload to Internal Testing track first,
           and complete Data Safety + App Content declarations.
    """.trimIndent()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            ScreenHeader(
                eyebrow = "Roadmap, Verification & Release Docs",
                title = "Help & Build Architecture",
                subtitle = "Full 5-stage EXE2APK AI delivery roadmap, APK verification commands, release packaging workflow, and honest security guarantees."
            )
        }

        item {
            Text(
                text = "Development Roadmap",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        items(ROADMAP_STAGES.size) { index ->
            val stage = ROADMAP_STAGES[index]
            StudioCard(
                onClick = { onNavigate(stage.target) },
                modifier = Modifier.testTag("roadmap_stage_${stage.number}")
            ) {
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
                            imageVector = stage.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "${stage.number} • ${stage.title}",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    StatusBadge(stage.status, stage.tone)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stage.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stage.actionLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        item {
            CodeBlockView(
                title = "APK Signature & Integrity Verification",
                content = apkVerifyCommands
            )
        }

        item {
            CodeBlockView(
                title = "Release Packaging & Play Deployment Checklist",
                content = releaseChecklist
            )
        }

        item {
            StudioCard {
                Text("Packaging & Deployment Targets", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                KeyValueRow("Debug APK", "app/build/outputs/apk/debug/app-debug.apk", monospace = true)
                KeyValueRow("Release AAB", "app/build/outputs/bundle/release/app-release.aab", monospace = true)
                KeyValueRow("Signing Mode", "Env vars / GitHub Secrets only")
                KeyValueRow("Distribution", "Google Play Internal Testing -> Production")
                KeyValueRow("Permissions Policy", "INTERNET & ACCESS_NETWORK_STATE only")
            }
        }

        item {
            StudioCard {
                Text("Why can't raw .exe files become native APKs?", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Windows executables (.exe/.msi) contain x86/x64 PE machine code calling Win32/DirectX APIs. Android requires DEX/ART bytecode or ARM native code linked against Android APIs. No honest tool can convert an arbitrary closed-source .exe directly into a native APK.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            StudioCard {
                Text("Supported Paths to Run or Migrate", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    "1. Winlator / Wine / Box64: Best for closed-source Windows desktop apps & games (see Workflow 1 report).\n" +
                        "2. Source-Code Rebuild: Best if you own the source repository (C#, Python, React, C++). Upload ZIP or import a public GitHub repo in Workflow 2 for a Gemini Kotlin/Compose migration plan.\n" +
                        "3. Web-to-APK Wrapper: Best for web apps/portals you own. Export a hardened Android Studio WebView wrapper in Workflow 3.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            CodeBlockView(
                title = "Windows Local Gradle Build (PowerShell)",
                content = ProjectZipGenerator.windowsBuildGuide("YourApp", "com.example.yourapp")
            )
        }

        item {
            CodeBlockView(
                title = "GitHub Actions CI Workflow (.github/workflows/android-apk.yml)",
                content = ProjectZipGenerator.githubActionsWorkflow("your_app")
            )
        }

        item {
            HonestNoticeBanner(
                title = "Security & Privacy Guarantees",
                body = "• Uploaded binaries are inspected read-only and never executed.\n• Temporary inspection files are deleted immediately.\n• ZIP archives block Zip Slip (../, absolute paths, drive letters).\n• Firestore rules strictly scope records to your authenticated UID.\n• Gemini runs via Firebase AI Logic with App Check — zero client API keys.",
                icon = Icons.Outlined.VerifiedUser,
                tone = BadgeTone.INFO
            )
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}
