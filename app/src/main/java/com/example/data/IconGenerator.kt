package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.graphics.createBitmap
import androidx.core.graphics.toColorInt
import com.example.model.GeneratedArtifact
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class LauncherIconConfig(
    val appLabel: String = "MyApp",
    val monogram: String = "EX",
    val backgroundHex: String = "#0B1220",
    val foregroundHex: String = "#3B82F6",
    val textHex: String = "#FFFFFF",
    val cornerRadiusFraction: Float = 0.24f
)

/**
 * Generates real Android adaptive launcher icon resources (XML + rendered PNGs across mdpi..xxxhdpi)
 * and packages them as an Android Studio res/ ZIP ready to drop into app/src/main/res/.
 */
object IconGenerator {
    private val DENSITIES = listOf(
        "mipmap-mdpi" to 48,
        "mipmap-hdpi" to 72,
        "mipmap-xhdpi" to 96,
        "mipmap-xxhdpi" to 144,
        "mipmap-xxxhdpi" to 192
    )

    fun isValidHex(hex: String): Boolean = Regex("^#[0-9A-Fa-f]{6}$").matches(hex.trim())

    suspend fun generateIconPackZip(
        context: Context,
        config: LauncherIconConfig
    ): Result<GeneratedArtifact> = withContext(Dispatchers.IO) {
        try {
            val bgHex = if (isValidHex(config.backgroundHex)) config.backgroundHex.trim() else "#0B1220"
            val fgHex = if (isValidHex(config.foregroundHex)) config.foregroundHex.trim() else "#3B82F6"
            val txtHex = if (isValidHex(config.textHex)) config.textHex.trim() else "#FFFFFF"
            val label = config.monogram.trim().uppercase(Locale.ROOT).take(3).ifBlank { "A" }
            val slug = config.appLabel.lowercase(Locale.ROOT)
                .replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "launcher_icon" }

            val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val outFile = File(exportsDir, "${slug}_adaptive_icons.zip")

            ZipOutputStream(FileOutputStream(outFile)).use { zip ->
                writeText(zip, "res/drawable/ic_launcher_background.xml", backgroundXml(bgHex))
                writeText(zip, "res/drawable/ic_launcher_foreground.xml", foregroundXml(fgHex, txtHex, label))
                writeText(zip, "res/mipmap-anydpi-v26/ic_launcher.xml", adaptiveXml())
                writeText(zip, "res/mipmap-anydpi-v26/ic_launcher_round.xml", adaptiveXml())

                DENSITIES.forEach { (dir, px) ->
                    val squarePng = renderPng(px, bgHex, fgHex, txtHex, label, round = false, config.cornerRadiusFraction)
                    writeBytes(zip, "res/$dir/ic_launcher.png", squarePng)
                    val roundPng = renderPng(px, bgHex, fgHex, txtHex, label, round = true, config.cornerRadiusFraction)
                    writeBytes(zip, "res/$dir/ic_launcher_round.png", roundPng)
                }

                writeText(
                    zip,
                    "README_ICONS.md",
                    "# Adaptive Icon Pack — ${config.appLabel}\n\n" +
                        "Copy the `res/` directory into `app/src/main/res/` in your Android Studio project.\n" +
                        "Includes `anydpi-v26` adaptive XMLs plus rendered PNG mipmaps (`mdpi` through `xxxhdpi`).\n"
                )
            }

            Result.success(
                GeneratedArtifact(
                    fileName = outFile.name,
                    localPath = outFile.absolutePath,
                    sizeBytes = outFile.length(),
                    description = "Adaptive launcher icon XML + mdpi..xxxhdpi square & round PNG mipmap ZIP."
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun renderPng(
        sizePx: Int,
        bgHex: String,
        fgHex: String,
        txtHex: String,
        monogram: String,
        round: Boolean,
        cornerFrac: Float
    ): ByteArray {
        val bitmap = createBitmap(sizePx, sizePx)
        val canvas = Canvas(bitmap)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgHex.toColorInt() }
        val rect = RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat())
        if (round) {
            canvas.drawOval(rect, bgPaint)
        } else {
            val r = sizePx * cornerFrac.coerceIn(0f, 0.5f)
            canvas.drawRoundRect(rect, r, r, bgPaint)
        }

        val inset = sizePx * 0.22f
        val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fgHex.toColorInt() }
        val innerRect = RectF(inset, inset, sizePx - inset, sizePx - inset)
        canvas.drawRoundRect(innerRect, sizePx * 0.16f, sizePx * 0.16f, innerPaint)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = txtHex.toColorInt()
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = if (monogram.length <= 2) sizePx * 0.30f else sizePx * 0.23f
        }
        val textY = sizePx / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(monogram, sizePx / 2f, textY, textPaint)

        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)
        bitmap.recycle()
        return baos.toByteArray()
    }

    private fun backgroundXml(bgHex: String) = """
        <vector xmlns:android="http://schemas.android.com/apk/res/android"
            android:width="108dp"
            android:height="108dp"
            android:viewportWidth="108"
            android:viewportHeight="108">
            <path android:fillColor="$bgHex" android:pathData="M0,0h108v108h-108z"/>
        </vector>
    """.trimIndent() + "\n"

    private fun foregroundXml(fgHex: String, txtHex: String, monogram: String) = """
        <!-- Safe-zone centered foreground glyph ($monogram) -->
        <vector xmlns:android="http://schemas.android.com/apk/res/android"
            android:width="108dp"
            android:height="108dp"
            android:viewportWidth="108"
            android:viewportHeight="108">
            <path
                android:fillColor="$fgHex"
                android:pathData="M34,26h40c4.4,0 8,3.6 8,8v40c0,4.4 -3.6,8 -8,8h-40c-4.4,0 -8,-3.6 -8,-8v-40c0,-4.4 3.6,-8 8,-8z"/>
            <path
                android:fillColor="$txtHex"
                android:pathData="M42,46h24v6h-24zM42,56h16v6h-16z"/>
        </vector>
    """.trimIndent() + "\n"

    private fun adaptiveXml() = """
        <?xml version="1.0" encoding="utf-8"?>
        <adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
            <background android:drawable="@drawable/ic_launcher_background" />
            <foreground android:drawable="@drawable/ic_launcher_foreground" />
        </adaptive-icon>
    """.trimIndent() + "\n"

    private fun writeText(zip: ZipOutputStream, path: String, content: String) {
        writeBytes(zip, path, content.toByteArray(Charsets.UTF_8))
    }

    private fun writeBytes(zip: ZipOutputStream, path: String, data: ByteArray) {
        zip.putNextEntry(ZipEntry(path))
        zip.write(data)
        zip.closeEntry()
    }
}
