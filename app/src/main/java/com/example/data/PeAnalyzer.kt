package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.model.PeAnalysisReport
import com.example.model.PeSectionInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.RandomAccessFile
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Pure static binary header inspector for Windows PE (.exe/.dll) and MSI (OLE2) files.
 * Never executes, loads, or dynamically interprets uploaded binaries.
 */
object PeAnalyzer {
    private const val MAX_SCAN_BYTES_FOR_STRINGS = 4 * 1024 * 1024 // 4 MB capped signature scan
    private val KNOWN_DLLS = listOf(
        "kernel32.dll", "user32.dll", "gdi32.dll", "advapi32.dll",
        "shell32.dll", "ole32.dll", "oleaut32.dll", "comctl32.dll",
        "comdlg32.dll", "ws2_32.dll", "winhttp.dll", "wininet.dll",
        "crypt32.dll", "mscoree.dll", "vcruntime140.dll", "msvcp140.dll",
        "ucrtbase.dll", "d3d9.dll", "d3d11.dll", "d3d12.dll",
        "dxgi.dll", "opengl32.dll", "vulkan-1.dll", "xinput1_3.dll",
        "webview2loader.dll", "node.dll", "libcef.dll", "qt5core.dll",
        "qt6core.dll", "sdl2.dll", "unityplayer.dll", "mono-2.0-bdwgc.dll"
    )

    private val OLE2_MAGIC = byteArrayOf(
        0xD0.toByte(), 0xCF.toByte(), 0x11.toByte(), 0xE0.toByte(),
        0xA1.toByte(), 0xB1.toByte(), 0x1A.toByte(), 0xE1.toByte()
    )

    suspend fun analyzeUri(
        context: Context,
        uri: Uri,
        maxFileSizeBytes: Long
    ): Result<PeAnalysisReport> = withContext(Dispatchers.IO) {
        var tempFile: File? = null
        try {
            val fileName = sanitizeFileName(queryDisplayName(context, uri))
            val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            if (ext !in listOf("exe", "msi", "dll")) {
                return@withContext Result.failure(
                    IllegalArgumentException("Unsupported file extension '.$ext'. Select an .exe, .msi, or .dll file.")
                )
            }

            val reportedMime = context.contentResolver.getType(uri).orEmpty().ifBlank { "application/octet-stream" }
            val mimeError = validateMimeType(reportedMime, ext)
            if (mimeError != null) {
                return@withContext Result.failure(IllegalArgumentException(mimeError))
            }

            val cacheDir = File(context.cacheDir, "inspect_tmp").apply { mkdirs() }
            tempFile = File(cacheDir, "bin_${System.nanoTime()}.tmp")

            val digest = MessageDigest.getInstance("SHA-256")
            var totalBytes = 0L
            context.contentResolver.openInputStream(uri)?.use { input ->
                tempFile.outputStream().use { out ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        totalBytes += read
                        if (totalBytes > maxFileSizeBytes) {
                            return@withContext Result.failure(
                                IllegalArgumentException(
                                    "File exceeds maximum limit of ${maxFileSizeBytes / (1024 * 1024)} MB."
                                )
                            )
                        }
                        digest.update(buffer, 0, read)
                        out.write(buffer, 0, read)
                    }
                }
            } ?: return@withContext Result.failure(IllegalStateException("Unable to open selected file."))

            if (totalBytes < 64L) {
                return@withContext Result.failure(
                    IllegalArgumentException("File is too small ($totalBytes bytes) to be a valid Windows binary.")
                )
            }

            val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
            val report = parseFile(tempFile, fileName, totalBytes, sha256, ext, reportedMime)
            Result.success(report)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            // Immediate temporary upload cleanup
            tempFile?.let { runCatching { it.delete() } }
        }
    }

    private fun validateMimeType(mime: String, ext: String): String? {
        val m = mime.lowercase(Locale.ROOT)
        val blockedPrefixes = listOf("image/", "video/", "audio/", "text/")
        val blockedExact = setOf("application/pdf", "application/zip", "application/json")
        if (blockedPrefixes.any { m.startsWith(it) } || m in blockedExact) {
            return "MIME type '$mime' does not match a Windows executable/installer (.$ext)."
        }
        return null
    }

    private fun parseFile(
        file: File,
        fileName: String,
        fileSizeBytes: Long,
        sha256: String,
        ext: String,
        reportedMime: String
    ): PeAnalysisReport {
        val headerSample = ByteArray(minOf(fileSizeBytes, MAX_SCAN_BYTES_FOR_STRINGS.toLong()).toInt())
        file.inputStream().use { it.read(headerSample) }
        val lowerAscii = String(headerSample, Charsets.ISO_8859_1).lowercase(Locale.ROOT)
        val detectedImports = KNOWN_DLLS.filter { dll -> lowerAscii.contains(dll) }

        val installerHint = when {
            ext == "msi" || startsWith(headerSample, OLE2_MAGIC) -> "Windows Installer (MSI / OLE2 Package)"
            lowerAscii.contains("nullsoft") || lowerAscii.contains("nsis error") -> "NSIS Installer"
            lowerAscii.contains("inno setup") -> "Inno Setup Installer"
            lowerAscii.contains("squirrel") -> "Squirrel / Electron Installer"
            lowerAscii.contains("wix toolset") -> "WiX Toolset Bootstrapper"
            else -> null
        }

        // Handle MSI (OLE2 compound file) cleanly
        if (startsWith(headerSample, OLE2_MAGIC)) {
            return PeAnalysisReport(
                fileName = fileName,
                fileSizeBytes = fileSizeBytes,
                reportedMimeType = reportedMime,
                fileFormat = "MSI (OLE2 Compound Document)",
                sha256Hash = sha256,
                validBinarySignature = true,
                architecture = "Container Package (Installer)",
                subsystem = "Windows Installer Service (msiexec)",
                peType = "OLE2 / CFB",
                entryPointHex = "N/A",
                compileTimestampUtc = "N/A",
                dotNetAssembly = false,
                packedHint = null,
                installerHint = installerHint ?: "Windows Installer (MSI)",
                sections = emptyList(),
                detectedImports = detectedImports,
                dependencyCategories = classifyDependencies(detectedImports, false),
                winlatorConfig = mapOf(
                    "Install Command" to "wine msiexec /i \"$fileName\"",
                    "Wine Version" to "Wine 9+ (WoW64 enabled)",
                    "DXVK / Turnip" to "Optional (enable only for 3D apps)",
                    "Alternative" to "Inspect contents with 7-Zip on desktop"
                ),
                compatibilityVerdict = "Moderate — Extract or install via Wine/Winlator",
                compatibilityScore = 52,
                recommendedRuntime = "Winlator (msiexec) or 7-Zip extraction on PC",
                winlatorNotes = listOf(
                    "MSI packages cannot run natively on Android or be converted into APKs.",
                    "Test installation inside a Winlator container using 'wine msiexec /i package.msi'.",
                    "If the app is open-source or yours, migrate the underlying source project instead."
                ),
                warnings = listOf(
                    "Static inspection only — the installer binary was never executed.",
                    "No APK was generated from this MSI file."
                )
            )
        }

        // Verify DOS MZ header
        if (headerSample[0] != 'M'.code.toByte() || headerSample[1] != 'Z'.code.toByte()) {
            return PeAnalysisReport(
                fileName = fileName,
                fileSizeBytes = fileSizeBytes,
                reportedMimeType = reportedMime,
                fileFormat = "Invalid / Non-PE File",
                sha256Hash = sha256,
                validBinarySignature = false,
                architecture = "Unknown",
                subsystem = "Unknown",
                peType = "Not MZ/PE",
                entryPointHex = "N/A",
                compileTimestampUtc = "N/A",
                dotNetAssembly = false,
                packedHint = null,
                installerHint = installerHint,
                sections = emptyList(),
                detectedImports = emptyList(),
                compatibilityVerdict = "Invalid Signature — File does not match PE/EXE or MSI",
                compatibilityScore = 0,
                recommendedRuntime = "None (verify file integrity)",
                winlatorNotes = listOf("The file header does not start with 'MZ' (DOS/PE) or OLE2 MSI magic bytes."),
                warnings = listOf("MIME/signature validation flagged this file as non-executable or corrupted.")
            )
        }

        RandomAccessFile(file, "r").use { raf ->
            raf.seek(0x3C)
            val peOffset = readUInt32LE(raf)
            if (peOffset < 0x40 || peOffset + 24 >= fileSizeBytes) {
                return invalidPeReport(fileName, fileSizeBytes, sha256, "Truncated PE header offset ($peOffset).")
            }
            raf.seek(peOffset)
            val sig = ByteArray(4)
            raf.readFully(sig)
            if (sig[0] != 'P'.code.toByte() || sig[1] != 'E'.code.toByte() || sig[2] != 0.toByte() || sig[3] != 0.toByte()) {
                return invalidPeReport(fileName, fileSizeBytes, sha256, "DOS MZ header found, but PE\\0\\0 signature is missing (possibly legacy 16-bit DOS/NE).")
            }

            // COFF File Header (20 bytes)
            val machine = readUInt16LE(raf)
            val numberOfSections = readUInt16LE(raf).coerceIn(0, 64)
            val timeDateStamp = readUInt32LE(raf)
            raf.skipBytes(8) // PointerToSymbolTable + NumberOfSymbols
            val sizeOfOptionalHeader = readUInt16LE(raf)
            raf.skipBytes(2) // Characteristics

            val archLabel = when (machine) {
                0x014C -> "x86 (32-bit I386)"
                0x8664 -> "x64 (64-bit AMD64)"
                0x01C0, 0x01C4 -> "ARM (32-bit)"
                0xAA64 -> "ARM64 (AArch64)"
                else -> "Unknown (0x${machine.toString(16).uppercase(Locale.ROOT)})"
            }

            val compileDate = if (timeDateStamp in 1L..4_102_444_800L) {
                val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm 'UTC'", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                fmt.format(Date(timeDateStamp * 1000L))
            } else {
                "Deterministic / Stripped"
            }

            // Optional Header
            val optionalStart = raf.filePointer
            var peType = "Unknown"
            var entryPointHex = "N/A"
            var subsystem = "Unknown"
            var dotNetAssembly = false

            var importDirRva = 0L
            var importDirSize = 0L
            if (sizeOfOptionalHeader >= 96 && optionalStart + sizeOfOptionalHeader <= fileSizeBytes) {
                val magic = readUInt16LE(raf)
                peType = when (magic) {
                    0x10B -> "PE32 (32-bit)"
                    0x20B -> "PE32+ (64-bit)"
                    0x107 -> "ROM Image"
                    else -> "Unknown (0x${magic.toString(16)})"
                }
                raf.seek(optionalStart + 16)
                val entryRva = readUInt32LE(raf)
                entryPointHex = "0x${entryRva.toString(16).uppercase(Locale.ROOT).padStart(8, '0')}"

                raf.seek(optionalStart + 68)
                val subVal = readUInt16LE(raf)
                subsystem = when (subVal) {
                    1 -> "Native (Driver / Kernel)"
                    2 -> "Windows GUI"
                    3 -> "Windows CUI (Console)"
                    9 -> "Windows CE GUI"
                    10 -> "EFI Application"
                    16 -> "Windows Boot App"
                    else -> "Subsystem #$subVal"
                }

                val dataDirOffset = if (magic == 0x20B) optionalStart + 112 else optionalStart + 96
                // Import Directory is index 1
                val impDirPos = dataDirOffset + (1 * 8)
                if (impDirPos + 8 <= optionalStart + sizeOfOptionalHeader && impDirPos + 8 <= fileSizeBytes) {
                    raf.seek(impDirPos)
                    importDirRva = readUInt32LE(raf)
                    importDirSize = readUInt32LE(raf)
                }

                // Check CLR Runtime Header data directory index 14
                val clrDirPos = dataDirOffset + (14 * 8)
                if (clrDirPos + 8 <= optionalStart + sizeOfOptionalHeader && clrDirPos + 8 <= fileSizeBytes) {
                    raf.seek(clrDirPos)
                    val clrRva = readUInt32LE(raf)
                    val clrSize = readUInt32LE(raf)
                    dotNetAssembly = clrRva > 0 && clrSize > 0
                }
            }

            // Section Headers (40 bytes each) — keep RVA mapping for Import Table resolution
            val sectionsOffset = optionalStart + sizeOfOptionalHeader
            val sections = mutableListOf<PeSectionInfo>()
            val sectionMap = mutableListOf<SectionMapping>()
            var pos = sectionsOffset
            for (i in 0 until numberOfSections) {
                if (pos + 40 > fileSizeBytes) break
                raf.seek(pos)
                val nameBytes = ByteArray(8)
                raf.readFully(nameBytes)
                val secName = String(nameBytes, Charsets.US_ASCII).trimEnd('\u0000').ifBlank { "sec_$i" }
                val vSize = readUInt32LE(raf)
                val vAddr = readUInt32LE(raf)
                val rawSize = readUInt32LE(raf)
                val rawPtr = readUInt32LE(raf)
                raf.skipBytes(12) // relocs + linenums
                val chars = readUInt32LE(raf)
                sections.add(
                    PeSectionInfo(
                        name = secName,
                        virtualSize = vSize,
                        rawSize = rawSize,
                        characteristicsHex = "0x${chars.toString(16).uppercase(Locale.ROOT)}"
                    )
                )
                sectionMap.add(SectionMapping(vAddr, maxOf(vSize, rawSize), rawPtr, rawSize))
                pos += 40
            }

            val peImportTableDlls = parseImportTableDlls(raf, importDirRva, importDirSize, sectionMap, fileSizeBytes)
            val combinedImports = (peImportTableDlls + detectedImports).distinctBy { it.lowercase(Locale.ROOT) }
            val dependencyCategories = classifyDependencies(combinedImports, dotNetAssembly)

            val packedHint = when {
                sections.any { it.name.startsWith("UPX", ignoreCase = true) } -> "UPX Packer detected"
                sections.any { it.name.contains("vmp", ignoreCase = true) } -> "VMProtect section detected"
                sections.any { it.name.contains("aspack", ignoreCase = true) } -> "ASPack section detected"
                else -> null
            }

            val hasHeavyGraphics = combinedImports.any {
                it.lowercase(Locale.ROOT) in listOf("d3d11.dll", "d3d12.dll", "dxgi.dll", "vulkan-1.dll", "opengl32.dll")
            }
            val isElectronLike = detectedImports.any { it in listOf("node.dll", "libcef.dll", "webview2loader.dll") }
            val isDriver = subsystem.startsWith("Native")

            val (score, verdict, runtime) = when {
                isDriver -> Triple(
                    12,
                    "Low — Kernel driver / Native Windows subsystem",
                    "Not supported under Wine/Winlator"
                )
                dotNetAssembly -> Triple(
                    72,
                    "High (.NET Managed) — Strong Wine Mono / migration path",
                    "Winlator + Wine Mono (or port C# UI to Compose/MAUI)"
                )
                isElectronLike -> Triple(
                    68,
                    "High (Web/Chromium Hybrid) — Best migrated via Web-to-APK",
                    "Web-to-APK wrapper or extract web assets"
                )
                machine == 0xAA64 -> Triple(
                    76,
                    "High (ARM64 PE) — Native ISA match for Wine/Hangover",
                    "Wine ARM64 / Winlator"
                )
                machine == 0x8664 && hasHeavyGraphics -> Triple(
                    58,
                    "Moderate (x64 DirectX/Vulkan) — Needs Box64 + DXVK",
                    "Winlator (Box64 + Turnip/DXVK)"
                )
                machine == 0x8664 -> Triple(
                    78,
                    "High (x64 Win32) — Good compatibility with Box64/Wine",
                    "Winlator (Box64 + Wine)"
                )
                machine == 0x014C -> Triple(
                    74,
                    "High (x86 Win32) — Good compatibility with Box86/Wine",
                    "Winlator (Box86/WoW64 + Wine)"
                )
                else -> Triple(
                    45,
                    "Uncertain — Uncommon architecture or stripped header",
                    "Manual testing in Winlator recommended"
                )
            }

            val notes = buildList {
                add("EXE2APK AI does NOT convert raw .exe binaries directly into native .apk files.")
                if (dotNetAssembly) add("CLR runtime detected — install Wine Mono inside Winlator, or rebuild from C# source.")
                if (isElectronLike) add("Web/Chromium runtime detected — use Workflow 3 (Web-to-APK) if you own the web frontend.")
                if (hasHeavyGraphics) add("DirectX/OpenGL/Vulkan imports detected — enable DXVK/Turnip driver in Winlator container settings.")
                if (machine == 0x8664) add("Use Box64 preset 'Performance' or 'Stability' with Wine 9+ inside Winlator.")
                if (machine == 0x014C) add("Use WoW64 / Box86 mode with 32-bit compatibility libraries inside Winlator.")
                if (packedHint != null) add("Warning: $packedHint. Packed binaries may trigger false positives or fail translation.")
            }

            val warnings = buildList {
                add("Static PE header inspection only — the binary was never executed.")
                add("Temporary analysis file was deleted immediately after header parsing.")
                if (isDriver) add("Kernel-mode drivers (.sys / Native subsystem) cannot run in Android user space.")
                if (packedHint != null) add("Executable appears compressed/protected ($packedHint); import list may be incomplete.")
            }

            val winlatorConfig = linkedMapOf(
                "Container Mode" to when (machine) {
                    0x8664 -> "Box64 (64-bit) + Wine 9+"
                    0x014C -> "Box86 / WoW64 (32-bit) + Wine 9+"
                    0xAA64 -> "Wine ARM64 / Hangover"
                    else -> "Manual Winlator selection"
                },
                "Box Preset" to if (hasHeavyGraphics) "Performance (verify stability)" else "Stability",
                "Graphics Driver" to if (hasHeavyGraphics) "Turnip + DXVK 2.x (or VirGL fallback)" else "WineD3D / VirGL",
                "Runtime Add-ons" to buildList {
                    if (dotNetAssembly) add("Wine Mono")
                    if (combinedImports.any { it.lowercase(Locale.ROOT).startsWith("vcruntime") || it.lowercase(Locale.ROOT).startsWith("msvcp") }) add("VC++ Redistributable")
                    if (isEmpty()) add("Standard Wine libraries")
                }.joinToString(", "),
                "Audio Driver" to "ALSA / PulseAudio",
                "Direct APK Path" to "Not supported (use source migration or Web-to-APK)"
            )

            return PeAnalysisReport(
                fileName = fileName,
                fileSizeBytes = fileSizeBytes,
                reportedMimeType = reportedMime,
                fileFormat = "$peType Executable",
                sha256Hash = sha256,
                validBinarySignature = true,
                architecture = archLabel,
                subsystem = subsystem,
                peType = peType,
                entryPointHex = entryPointHex,
                compileTimestampUtc = compileDate,
                dotNetAssembly = dotNetAssembly,
                packedHint = packedHint,
                installerHint = installerHint,
                sections = sections,
                detectedImports = combinedImports,
                peImportTableDlls = peImportTableDlls,
                dependencyCategories = dependencyCategories,
                winlatorConfig = winlatorConfig,
                compatibilityVerdict = verdict,
                compatibilityScore = score,
                recommendedRuntime = runtime,
                winlatorNotes = notes,
                warnings = warnings
            )
        }
    }

    private data class SectionMapping(
        val virtualAddress: Long,
        val virtualSpan: Long,
        val rawPointer: Long,
        val rawSize: Long
    )

    private fun rvaToOffset(rva: Long, sections: List<SectionMapping>): Long? {
        for (sec in sections) {
            if (rva >= sec.virtualAddress && rva < sec.virtualAddress + sec.virtualSpan) {
                val delta = rva - sec.virtualAddress
                if (delta < sec.rawSize) return sec.rawPointer + delta
            }
        }
        return null
    }

    /** Safely reads up to 64 DLL names from the PE Import Directory Table without executing code. */
    private fun parseImportTableDlls(
        raf: RandomAccessFile,
        importDirRva: Long,
        importDirSize: Long,
        sections: List<SectionMapping>,
        fileSizeBytes: Long
    ): List<String> {
        if (importDirRva <= 0L || importDirSize < 20L) return emptyList()
        val startOffset = rvaToOffset(importDirRva, sections) ?: return emptyList()
        val dlls = mutableListOf<String>()
        var descOffset = startOffset
        val maxDescriptors = 64
        for (i in 0 until maxDescriptors) {
            if (descOffset + 20L > fileSizeBytes) break
            raf.seek(descOffset)
            val originalFirstThunk = readUInt32LE(raf)
            val timeDateStamp = readUInt32LE(raf)
            val forwarderChain = readUInt32LE(raf)
            val nameRva = readUInt32LE(raf)
            val firstThunk = readUInt32LE(raf)
            if (originalFirstThunk == 0L && timeDateStamp == 0L && forwarderChain == 0L && nameRva == 0L && firstThunk == 0L) {
                break
            }
            val nameOffset = rvaToOffset(nameRva, sections)
            if (nameOffset != null && nameOffset < fileSizeBytes) {
                val name = readNullTerminatedAscii(raf, nameOffset, fileSizeBytes, 128)
                if (name.matches(Regex("^[a-zA-Z0-9._\\-]{2,120}$")) && name.contains('.')) {
                    dlls.add(name)
                }
            }
            descOffset += 20L
        }
        return dlls.distinctBy { it.lowercase(Locale.ROOT) }
    }

    private fun readNullTerminatedAscii(
        raf: RandomAccessFile,
        offset: Long,
        fileSizeBytes: Long,
        maxLen: Int
    ): String {
        val sb = StringBuilder()
        raf.seek(offset)
        val avail = minOf(maxLen.toLong(), fileSizeBytes - offset).toInt().coerceAtLeast(0)
        val buf = ByteArray(avail)
        raf.readFully(buf)
        for (b in buf) {
            if (b == 0.toByte()) break
            val ch = (b.toInt() and 0xFF).toChar()
            if (ch.code in 32..126) sb.append(ch) else break
        }
        return sb.toString()
    }

    private fun classifyDependencies(imports: List<String>, dotNet: Boolean): List<String> {
        val lower = imports.map { it.lowercase(Locale.ROOT) }
        return buildList {
            if (dotNet || lower.any { it == "mscoree.dll" || it.contains("mono") }) add(".NET / CLR Managed Runtime (needs Wine Mono)")
            if (lower.any { it.startsWith("vcruntime") || it.startsWith("msvcp") || it == "ucrtbase.dll" }) add("Visual C++ Redistributable (UCRT / MSVC)")
            if (lower.any { it in setOf("d3d9.dll", "d3d11.dll", "d3d12.dll", "dxgi.dll", "vulkan-1.dll", "opengl32.dll") }) add("3D Graphics Stack (DirectX / Vulkan / OpenGL)")
            if (lower.any { it in setOf("ws2_32.dll", "winhttp.dll", "wininet.dll", "crypt32.dll") }) add("Windows Networking & TLS (Winsock / WinHTTP)")
            if (lower.any { it in setOf("webview2loader.dll", "libcef.dll", "node.dll") }) add("Embedded Web Runtime (Electron / CEF / WebView2)")
            if (lower.any { it.startsWith("qt5") || it.startsWith("qt6") || it == "sdl2.dll" || it == "unityplayer.dll" }) add("Cross-Platform Framework (Qt / SDL2 / Unity)")
            if (lower.any { it in setOf("user32.dll", "gdi32.dll", "comctl32.dll", "comdlg32.dll") }) add("Win32 Desktop GUI (User32 / GDI32)")
            if (isEmpty() && imports.isNotEmpty()) add("Standard Win32 Core Libraries")
        }
    }

    private fun invalidPeReport(
        fileName: String,
        fileSizeBytes: Long,
        sha256: String,
        reason: String
    ) = PeAnalysisReport(
        fileName = fileName,
        fileSizeBytes = fileSizeBytes,
        fileFormat = "Unrecognized / Legacy MZ Binary",
        sha256Hash = sha256,
        validBinarySignature = false,
        architecture = "Unknown",
        subsystem = "Legacy DOS / Unknown",
        peType = "Non-PE",
        entryPointHex = "N/A",
        compileTimestampUtc = "N/A",
        dotNetAssembly = false,
        packedHint = null,
        installerHint = null,
        sections = emptyList(),
        detectedImports = emptyList(),
        compatibilityVerdict = "Legacy / DOS — Consider DOSBox if 16-bit",
        compatibilityScore = 30,
        recommendedRuntime = "DOSBox Pure / Magic DOSBox (if DOS)",
        winlatorNotes = listOf(reason, "If this is a 16-bit DOS game/tool, use a DOSBox emulator instead of Wine."),
        warnings = listOf(reason)
    )

    private fun startsWith(bytes: ByteArray, prefix: ByteArray): Boolean {
        if (bytes.size < prefix.size) return false
        for (i in prefix.indices) if (bytes[i] != prefix[i]) return false
        return true
    }

    private fun readUInt16LE(raf: RandomAccessFile): Int {
        val b = ByteArray(2)
        raf.readFully(b)
        return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
    }

    private fun readUInt32LE(raf: RandomAccessFile): Long {
        val b = ByteArray(4)
        raf.readFully(b)
        return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
    }

    fun sanitizeFileName(raw: String): String =
        raw.substringAfterLast('/').substringAfterLast('\\')
            .replace("..", "_")
            .replace(Regex("[^a-zA-Z0-9._\\- ]"), "_")
            .trim('.', ' ')
            .take(140)
            .ifBlank { "uploaded_file.exe" }

    fun queryDisplayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return c.getString(idx) ?: "selected_file"
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "selected_file"
    }
}
