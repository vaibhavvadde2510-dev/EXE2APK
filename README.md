# EXE2APK AI — Windows-to-Android Migration Studio

**EXE2APK AI** is a native **Android (Kotlin + Jetpack Compose + Material 3)** migration studio built in Google AI Studio Build mode, powered by **Firebase AI Logic (Gemini)**, **Firebase Authentication (Google Sign-In)**, and **Cloud Firestore**.

> **Environment Note:** This workspace runs an Android Gradle build environment (Kotlin/Jetpack Compose with Streaming Android Emulator), not a React/Node.js web runtime. All requested workflows, security controls, AI planning, and Gradle/GitHub Actions project exports are implemented natively in Kotlin/Compose.

## Core Workflows

1. **EXE / MSI Compatibility Analysis (`PeAnalyzer`)**
   - Strictly static, read-only parsing of PE32/PE32+ (`.exe`/`.dll`) and OLE2 (`.msi`) headers.
   - Zero execution of uploaded binaries; temporary inspection cache files are deleted immediately after parsing.
   - Computes real SHA-256 digest, machine architecture (x86/x64/ARM/ARM64), subsystem, entry point, sections, packer/installer hints, and DLL references.
   - Streams Gemini compatibility & **Winlator / Wine / Box64** guidance and exports `winlator_profile.json` + `COMPATIBILITY_REPORT.md`.
   - Never claims raw `.exe` binaries have been converted into APKs.

2. **Source-Code Android Rebuild (`ZipInspector` + Gemini)**
   - In-memory inspection of user-provided `.zip` archives with **Zip Slip path traversal blocking**, entry count cap, and uncompressed size guard.
   - Detects stack/manifests (C#/.NET, React/Web, Python, C++, Flutter, Android) and streams a tailored Kotlin/Jetpack Compose migration plan via Gemini.
   - Exports a starter Android Studio Gradle ZIP containing `MIGRATION_PLAN.md`, `SOURCE_INSPECTION.json`, `.github/workflows/android-apk.yml`, and `BUILD_GUIDE_WINDOWS.md`.

3. **Web-to-APK Wrapper (`ProjectZipGenerator`)**
   - Validates HTTPS/HTTP URLs and Android package IDs.
   - **JavaScript is disabled by default** (explicit opt-in toggle required), cleartext HTTP blocked by default, and same-host navigation locking enforced.
   - Exports a complete Android Studio Kotlin/Compose WebView project ZIP + `.github/workflows/android-apk.yml` + Windows PowerShell build guide.
   - Never fabricates APK build success or download links—real `.apk` artifacts are produced when you run Gradle locally on Windows or run the included GitHub Actions workflow.

## Security Architecture

- **Firebase AI Logic + App Check**: Gemini (`gemini-4-hydrogen` with automatic transient failover to `gemini-3.5-flash-lite`) is called securely with App Check attestation—no client-side `GEMINI_API_KEY` is required or embedded in the APK.
- **Google Sign-In via Credential Manager**: Single-option `GetCredentialRequest` flows with user-isolated Firestore paths (`/users/{uid}/projects`, `/users/{uid}/buildJobs`).
- **Firestore Rules**: Verified via `firestore.test.js` enforcing schema types, size limits, timestamp bounds, immutable ownership fields, and strict tenant isolation.
- **Export Safety**: Generated ZIP archives are shared via Android `FileProvider` and auto-cleaned after 24 hours.

## What Requires External Setup / Future Work

- **Building Real APKs from Exported ZIPs**: This app cannot execute Gradle on your Windows PC directly. Run **Android Studio / PowerShell Gradle** locally (see `BUILD_GUIDE_WINDOWS.md` inside each exported ZIP) or push the exported ZIP to GitHub to run `.github/workflows/android-apk.yml`.
- **Optional Future Local Build Agent**: A separately installed desktop companion agent could be added later to trigger local Gradle builds over an authenticated tunnel.

## Demo Data

The **Load DEMO Samples** button seeds three clearly labeled `DEMO` records (one per workflow) so you can inspect sample layouts without fabricating any real conversion or APK artifact.
