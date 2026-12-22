package com.example

import com.example.data.AiMigrationRepository
import com.example.data.AppStrings
import com.example.data.GitHubActionsClient
import com.example.data.IconGenerator
import com.example.data.PeAnalyzer
import com.example.data.ProjectZipGenerator
import com.example.data.ZipInspector
import com.example.model.AppDestination
import com.example.model.BuildStatus
import com.example.model.ProjectStatus
import com.example.model.WorkflowType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * Pure JVM unit tests covering EXE2APK AI validation, Zip Slip protection,
 * localization completeness, enum wire contracts, and AI error handling.
 */
class ExampleUnitTest {

    @Test
    fun zipSlip_blocksUnsafeTraversalPaths() {
        assertTrue(ZipInspector.isUnsafePath("../secret.txt"))
        assertTrue(ZipInspector.isUnsafePath("src/../../etc/passwd"))
        assertTrue(ZipInspector.isUnsafePath("/etc/shadow"))
        assertTrue(ZipInspector.isUnsafePath("C:\\Windows\\System32\\cmd.exe"))
        assertTrue(ZipInspector.isUnsafePath("dir\\..\\evil.kt"))
        assertFalse(ZipInspector.isUnsafePath("app/src/main/MainActivity.kt"))
        assertFalse(ZipInspector.isUnsafePath("package.json"))
    }

    @Test
    fun packageNameValidation_acceptsValidAndRejectsInvalid() {
        assertNull(ProjectZipGenerator.validatePackageName("com.example.migrated_app"))
        assertNull(ProjectZipGenerator.validatePackageName("io.github.user1.portal"))
        assertNotNull(ProjectZipGenerator.validatePackageName("InvalidPackage"))
        assertNotNull(ProjectZipGenerator.validatePackageName("com.123bad.app"))
        assertNotNull(ProjectZipGenerator.validatePackageName("singleword"))
    }

    @Test
    fun urlValidation_enforcesHttpsAndBlocksUnsafeSchemes() {
        assertNull(ProjectZipGenerator.validateUrl("https://example.com/app", enforceHttpsOnly = true))
        assertNotNull(ProjectZipGenerator.validateUrl("http://example.com", enforceHttpsOnly = true))
        assertNull(ProjectZipGenerator.validateUrl("http://example.com", enforceHttpsOnly = false))
        assertNotNull(ProjectZipGenerator.validateUrl("javascript:alert(1)", enforceHttpsOnly = false))
        assertNotNull(ProjectZipGenerator.validateUrl("file:///etc/passwd", enforceHttpsOnly = false))
        assertNotNull(ProjectZipGenerator.validateUrl("", enforceHttpsOnly = true))
    }

    @Test
    fun accentHexValidation_matchesSixDigitHexOnly() {
        assertNull(ProjectZipGenerator.validateAccentHex("#3B82F6"))
        assertNull(ProjectZipGenerator.validateAccentHex("#0b1220"))
        assertNotNull(ProjectZipGenerator.validateAccentHex("3B82F6"))
        assertNotNull(ProjectZipGenerator.validateAccentHex("#FFF"))
        assertNotNull(ProjectZipGenerator.validateAccentHex("#ZZZZZZ"))
        assertTrue(IconGenerator.isValidHex("#10B981"))
        assertFalse(IconGenerator.isValidHex("not-a-color"))
    }

    @Test
    fun githubRepoValidation_normalizesAndValidates() {
        assertNull(GitHubActionsClient.validateRepoSlug("octocat/hello-world"))
        assertNull(GitHubActionsClient.validateRepoSlug("https://github.com/octocat/hello-world/"))
        assertEquals("octocat/hello-world", GitHubActionsClient.normalizeRepoSlug("https://github.com/octocat/hello-world/"))
        assertNotNull(GitHubActionsClient.validateRepoSlug("only-owner"))
        assertNotNull(GitHubActionsClient.validateRepoSlug("a/b/c"))
    }

    @Test
    fun sanitizeFileName_stripsTraversalSegments() {
        val clean = PeAnalyzer.sanitizeFileName("../../evil:app?.exe")
        assertFalse(clean.contains(".."))
        assertFalse(clean.contains("/"))
        assertFalse(clean.contains("?"))
        assertTrue(clean.endsWith(".exe"))
    }

    @Test
    fun localization_providesLabelsAndPurposesForAllDestinations() {
        val languages = listOf("en", "es", "hi")
        for (lang in languages) {
            for (dest in AppDestination.entries) {
                assertTrue(
                    "Missing label for $dest ($lang)",
                    AppStrings.destinationLabel(dest, lang).isNotBlank()
                )
                assertTrue(
                    "Missing purpose for $dest ($lang)",
                    AppStrings.destinationPurpose(dest, lang).isNotBlank()
                )
            }
        }
    }

    @Test
    fun wireEnums_roundTripSafely() {
        WorkflowType.entries.forEach { assertEquals(it, WorkflowType.fromWire(it.wireName)) }
        ProjectStatus.entries.forEach { assertEquals(it, ProjectStatus.fromWire(it.wireName)) }
        BuildStatus.entries.forEach { assertEquals(it, BuildStatus.fromWire(it.wireName)) }
    }

    @Test
    fun aiErrorMessages_translateCommonFailuresClearly() {
        assertTrue(
            AiMigrationRepository.friendlyErrorMessage(IOException("HTTP 429 resource_exhausted"))
                .contains("429")
        )
        assertTrue(
            AiMigrationRepository.friendlyErrorMessage(IllegalStateException("App Check failed (403)"))
                .contains("App Check")
        )
        assertTrue(
            AiMigrationRepository.friendlyErrorMessage(IOException("Unable to resolve host"))
                .contains("network", ignoreCase = true)
        )
    }

    @Test
    fun releaseWorkflowAndKeytoolTemplates_containNoHardcodedSecrets() {
        val yaml = ProjectZipGenerator.githubActionsReleaseWorkflow("sample_app")
        assertTrue(yaml.contains("secrets.ANDROID_KEYSTORE_BASE64"))
        assertTrue(yaml.contains("secrets.ANDROID_STORE_PASSWORD"))
        assertTrue(yaml.contains("bundleRelease"))

        val keytool = ProjectZipGenerator.keytoolReleaseCommand("upload")
        assertTrue(keytool.contains("-alias upload"))
        assertTrue(keytool.contains("-keyalg RSA"))

        val ci = ProjectZipGenerator.githubActionsWorkflow("sample_app")
        assertTrue(ci.contains("setup-android"))
        assertTrue(ci.contains("assembleDebug"))
    }
}
