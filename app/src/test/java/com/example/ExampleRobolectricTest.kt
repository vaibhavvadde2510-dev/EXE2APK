package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.ApkSecurityAnalyzer
import com.example.data.IconGenerator
import com.example.data.LauncherIconConfig
import com.example.model.PermissionRisk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertTrue("Expected non-blank app_name", appName.isNotBlank())
    }

    @Test
    fun `icon generator exports adaptive xml and all mipmap png densities`() {
        runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val result = IconGenerator.generateIconPackZip(
            context = context,
            config = LauncherIconConfig(
                appLabel = "UnitTestApp",
                monogram = "UT",
                backgroundHex = "#0B1220",
                foregroundHex = "#3B82F6",
                textHex = "#FFFFFF",
                cornerRadiusFraction = 0.24f
            )
        )
        assertTrue("Icon generation should succeed: ${result.exceptionOrNull()}", result.isSuccess)
        val artifact = result.getOrThrow()
        val zipFile = File(artifact.localPath)
        assertTrue("Exported ZIP should exist", zipFile.exists())
        assertTrue("Exported ZIP should be non-empty", zipFile.length() > 500L)

        ZipFile(zipFile).use { zip ->
            val entries = zip.entries().toList().map { it.name }.toSet()
            assertTrue(entries.contains("res/drawable/ic_launcher_background.xml"))
            assertTrue(entries.contains("res/mipmap-anydpi-v26/ic_launcher.xml"))
            assertTrue(entries.contains("res/mipmap-mdpi/ic_launcher.png"))
            assertTrue(entries.contains("res/mipmap-xxxhdpi/ic_launcher.png"))
            assertTrue(entries.contains("res/mipmap-xxxhdpi/ic_launcher_round.png"))
        }
        zipFile.delete()
        }
    }

    @Test
    fun `apk security analyzer flags restricted permissions signatures and dex indicators`() {
        runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val apkFile = File(context.cacheDir, "synthetic_sample.apk")
        ZipOutputStream(FileOutputStream(apkFile)).use { zos ->
            zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
            val manifest = """
                <manifest>
                    <uses-permission android:name="android.permission.INTERNET" />
                    <uses-permission android:name="android.permission.READ_SMS" />
                    <uses-permission android:name="android.permission.CAMERA" />
                </manifest>
            """.trimIndent()
            zos.write(manifest.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("classes.dex"))
            zos.write("dalvik.system.DexClassLoader http://insecure.example.com".toByteArray(Charsets.ISO_8859_1))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("META-INF/CERT.RSA"))
            zos.write(byteArrayOf(0x30, 0x82.toByte(), 0x01, 0x00))
            zos.closeEntry()
        }

        val uri = Uri.fromFile(apkFile)
        val result = ApkSecurityAnalyzer.analyzeApkUri(context, uri, 20L * 1024L * 1024L)
        apkFile.delete()

        assertTrue("APK analysis should succeed: ${result.exceptionOrNull()}", result.isSuccess)
        val report = result.getOrThrow()
        assertEquals(64, report.sha256Hash.length)
        assertEquals(1, report.dexCount)
        assertTrue(report.signatureFiles.contains("CERT.RSA"))
        assertTrue(report.permissions.any { it.name == "android.permission.READ_SMS" && it.risk == PermissionRisk.RESTRICTED })
        assertTrue(report.permissions.any { it.name == "android.permission.CAMERA" && it.risk == PermissionRisk.DANGEROUS })
        assertTrue(report.permissions.any { it.name == "android.permission.INTERNET" && it.risk == PermissionRisk.NORMAL })
        assertTrue("Expected dynamic class loader heuristic flag", report.malwareIndicators.isNotEmpty())
        assertTrue("Expected elevated risk score", report.riskScore >= 40)
        assertFalse(report.riskVerdict.isBlank())
        }
    }
}
