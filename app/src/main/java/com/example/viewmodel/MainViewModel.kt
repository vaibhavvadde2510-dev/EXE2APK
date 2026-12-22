package com.example.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiMigrationRepository
import com.example.data.ApkSecurityAnalyzer
import com.example.data.DemoSamples
import com.example.data.FirestoreRepository
import com.example.data.GitHubActionsClient
import com.example.data.GitHubRunDetails
import com.example.data.GitHubWorkflowRun
import com.example.data.IconGenerator
import com.example.data.LauncherIconConfig
import com.example.data.PeAnalyzer
import com.example.data.ProjectZipGenerator
import com.example.data.SettingsDataStore
import com.example.data.UserSettings
import com.example.data.ZipInspector
import com.example.model.ApkSecurityReport
import com.example.model.AppDestination
import com.example.model.BatchAnalysisItem
import com.example.model.BuildErrorRepairPlan
import com.example.model.BuildJob
import com.example.model.BuildRoute
import com.example.model.BuildStatus
import com.example.model.ChatMessage
import com.example.model.ExeAiInsight
import com.example.model.GeminiConnectionStatus
import com.example.model.GeneratedArtifact
import com.example.model.MigrationProject
import com.example.model.PeAnalysisReport
import com.example.model.ProjectStatus
import com.example.model.SourceMigrationPlan
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.model.VirusTotalHashResult
import com.example.model.WebWrapperConfig
import com.example.model.WorkflowType
import com.example.model.ZipInspectionReport
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "MainViewModel"
private const val AI_COOLDOWN_MS = 4_000L

class MainViewModel(
    private val firestoreRepo: FirestoreRepository,
    private val aiRepo: AiMigrationRepository,
    private val settingsStore: SettingsDataStore,
    private val appContext: Context
) : ViewModel() {

    private var lastAiCallEpochMs = 0L

    private val _currentDestination = MutableStateFlow(AppDestination.DASHBOARD)
    val currentDestination: StateFlow<AppDestination> = _currentDestination.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    val settings: StateFlow<UserSettings> = settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UserSettings())

    // Firestore-backed per-user projects (with two-tier CancellationException unwrapping)
    val projectsState: StateFlow<UiState<List<MigrationProject>>> = firestoreRepo.observeProjects()
        .map<List<MigrationProject>, UiState<List<MigrationProject>>> { UiState.Success(it) }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            emit(UiState.Error(fsError?.message ?: error.message ?: "Unable to sync projects."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    // Firestore-backed per-user build jobs
    val buildJobsState: StateFlow<UiState<List<BuildJob>>> = firestoreRepo.observeBuildJobs()
        .map<List<BuildJob>, UiState<List<BuildJob>>> { UiState.Success(it) }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            emit(UiState.Error(fsError?.message ?: error.message ?: "Unable to sync build history."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    // Firestore-backed user profile document (/users/{uid})
    val userProfileState: StateFlow<UiState<UserProfile?>> = firestoreRepo.observeUserProfile()
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            emit(UiState.Error(fsError?.message ?: error.message ?: "Unable to load profile."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    private val _profileSaveState = MutableStateFlow<UiState<String>>(UiState.Idle)
    val profileSaveState: StateFlow<UiState<String>> = _profileSaveState.asStateFlow()

    // Workflow 1: EXE Compatibility Analysis
    private val _exeReportState = MutableStateFlow<UiState<PeAnalysisReport>>(UiState.Idle)
    val exeReportState: StateFlow<UiState<PeAnalysisReport>> = _exeReportState.asStateFlow()

    private val _exeAiState = MutableStateFlow<UiState<ExeAiInsight>>(UiState.Idle)
    val exeAiState: StateFlow<UiState<ExeAiInsight>> = _exeAiState.asStateFlow()

    private val _exeArtifact = MutableStateFlow<GeneratedArtifact?>(null)
    val exeArtifact: StateFlow<GeneratedArtifact?> = _exeArtifact.asStateFlow()

    private var lastSavedExeProjectId: String? = null

    // Workflow 2: Source-Code Android Rebuilding
    private val _sourceZipState = MutableStateFlow<UiState<ZipInspectionReport>>(UiState.Idle)
    val sourceZipState: StateFlow<UiState<ZipInspectionReport>> = _sourceZipState.asStateFlow()

    private val _sourceAiState = MutableStateFlow<UiState<SourceMigrationPlan>>(UiState.Idle)
    val sourceAiState: StateFlow<UiState<SourceMigrationPlan>> = _sourceAiState.asStateFlow()

    private val _sourceArtifact = MutableStateFlow<GeneratedArtifact?>(null)
    val sourceArtifact: StateFlow<GeneratedArtifact?> = _sourceArtifact.asStateFlow()

    private var lastSavedSourceProjectId: String? = null

    // Workflow 3: Web-to-APK Wrapper
    private val _webConfig = MutableStateFlow(WebWrapperConfig())
    val webConfig: StateFlow<WebWrapperConfig> = _webConfig.asStateFlow()

    private val _webZipState = MutableStateFlow<UiState<ZipInspectionReport>>(UiState.Idle)
    val webZipState: StateFlow<UiState<ZipInspectionReport>> = _webZipState.asStateFlow()

    private val _webGenerationState = MutableStateFlow<UiState<GeneratedArtifact>>(UiState.Idle)
    val webGenerationState: StateFlow<UiState<GeneratedArtifact>> = _webGenerationState.asStateFlow()

    // Selected project detail sheet in History / Dashboard
    private val _selectedProject = MutableStateFlow<MigrationProject?>(null)
    val selectedProject: StateFlow<MigrationProject?> = _selectedProject.asStateFlow()

    // Dedicated AI Assistant multi-turn chat
    private val _chatMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    private val _chatUiState = MutableStateFlow<UiState<String>>(UiState.Idle)
    val chatUiState: StateFlow<UiState<String>> = _chatUiState.asStateFlow()

    // Settings Gemini connection test
    private val _connectionTestState = MutableStateFlow<UiState<GeminiConnectionStatus>>(UiState.Idle)
    val connectionTestState: StateFlow<UiState<GeminiConnectionStatus>> = _connectionTestState.asStateFlow()

    // Build Center ZIP export + real GitHub Actions monitor
    private val _buildCenterArtifact = MutableStateFlow<GeneratedArtifact?>(null)
    val buildCenterArtifact: StateFlow<GeneratedArtifact?> = _buildCenterArtifact.asStateFlow()

    private val _gitHubRunsState = MutableStateFlow<UiState<List<GitHubWorkflowRun>>>(UiState.Idle)
    val gitHubRunsState: StateFlow<UiState<List<GitHubWorkflowRun>>> = _gitHubRunsState.asStateFlow()

    private val _gitHubRunDetailsState = MutableStateFlow<UiState<GitHubRunDetails>>(UiState.Idle)
    val gitHubRunDetailsState: StateFlow<UiState<GitHubRunDetails>> = _gitHubRunDetailsState.asStateFlow()

    // High & Medium priority roadmap state flows
    private val _apkSecurityState = MutableStateFlow<UiState<ApkSecurityReport>>(UiState.Idle)
    val apkSecurityState: StateFlow<UiState<ApkSecurityReport>> = _apkSecurityState.asStateFlow()

    private val _virusTotalState = MutableStateFlow<UiState<VirusTotalHashResult>>(UiState.Idle)
    val virusTotalState: StateFlow<UiState<VirusTotalHashResult>> = _virusTotalState.asStateFlow()

    private val _batchState = MutableStateFlow<UiState<List<BatchAnalysisItem>>>(UiState.Idle)
    val batchState: StateFlow<UiState<List<BatchAnalysisItem>>> = _batchState.asStateFlow()

    private val _iconExportState = MutableStateFlow<UiState<GeneratedArtifact>>(UiState.Idle)
    val iconExportState: StateFlow<UiState<GeneratedArtifact>> = _iconExportState.asStateFlow()

    private val _errorRepairState = MutableStateFlow<UiState<BuildErrorRepairPlan>>(UiState.Idle)
    val errorRepairState: StateFlow<UiState<BuildErrorRepairPlan>> = _errorRepairState.asStateFlow()

    fun navigate(dest: AppDestination) {
        _currentDestination.value = dest
    }

    fun selectProjectForDetail(project: MigrationProject?) {
        _selectedProject.value = project
    }

    // --- Workflow 1 Actions ---
    fun inspectExeFile(uri: Uri) {
        val maxBytes = settings.value.maxUploadMb * 1024L * 1024L
        _exeReportState.value = UiState.Loading
        _exeAiState.value = UiState.Idle
        _exeArtifact.value = null
        lastSavedExeProjectId = null

        viewModelScope.launch {
            val result = PeAnalyzer.analyzeUri(appContext, uri, maxBytes)
            result.fold(
                onSuccess = { report ->
                    _exeReportState.value = UiState.Success(report)
                    saveExeReportToFirestore(report)
                },
                onFailure = { err ->
                    _exeReportState.value = UiState.Error(err.message ?: "Failed to inspect binary.")
                }
            )
        }
    }

    private suspend fun saveExeReportToFirestore(report: PeAnalysisReport) {
        val project = MigrationProject(
            title = report.fileName.substringBeforeLast('.').take(90),
            workflow = WorkflowType.EXE_ANALYSIS.wireName,
            status = ProjectStatus.ANALYZED.wireName,
            sourceFileName = report.fileName,
            sourceFileSizeBytes = report.fileSizeBytes,
            sha256Hash = report.sha256Hash,
            architecture = report.architecture,
            compatibilityLevel = report.compatibilityVerdict.take(64),
            summary = "Static PE inspection (${report.compatibilityScore}/100): ${report.recommendedRuntime}".take(2000),
            highlights = (report.winlatorNotes + report.detectedImports.map { "Import: $it" }).joinToString("\n").take(4000),
            demoSample = false
        )
        firestoreRepo.saveProject(project).fold(
            onSuccess = { id ->
                lastSavedExeProjectId = id
                _toastEvents.emit("Analysis saved to your history.")
            },
            onFailure = { err ->
                _toastEvents.emit("Report ready locally; cloud save failed: ${err.message}")
            }
        )
    }

    fun runExeAiGuidance() {
        val report = (_exeReportState.value as? UiState.Success)?.data ?: return
        if (!checkAiRateLimit()) return
        _exeAiState.value = UiState.Loading
        viewModelScope.launch {
            try {
                val insight = aiRepo.explainExeStructured(report)
                _exeAiState.value = UiState.Success(insight)
                lastSavedExeProjectId?.let { id ->
                    firestoreRepo.updateProjectReport(id, ProjectStatus.PLAN_READY.wireName, insight.toFormattedReport())
                }
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) {
                    Log.e(TAG, "EXE AI guidance timed out", e)
                    _exeAiState.value = UiState.Error(AiMigrationRepository.friendlyErrorMessage(e))
                } else {
                    throw e
                }
            } catch (e: Exception) {
                Log.e(TAG, "EXE AI guidance failed", e)
                _exeAiState.value = UiState.Error(AiMigrationRepository.friendlyErrorMessage(e))
            }
        }
    }

    fun exportExeReportZip() {
        val report = (_exeReportState.value as? UiState.Success)?.data ?: return
        val aiText = (_exeAiState.value as? UiState.Success)?.data?.toFormattedReport().orEmpty()
        viewModelScope.launch {
            ProjectZipGenerator.generateExeReportZip(appContext, report, aiText).fold(
                onSuccess = { artifact ->
                    _exeArtifact.value = artifact
                    ProjectZipGenerator.shareArtifact(appContext, artifact)
                    _toastEvents.emit("Exported ${artifact.fileName}")
                },
                onFailure = { err ->
                    _toastEvents.emit("Export failed: ${err.message}")
                }
            )
        }
    }

    // --- Workflow 2 Actions ---
    fun inspectSourceZip(uri: Uri) {
        val maxBytes = settings.value.maxUploadMb * 1024L * 1024L
        _sourceZipState.value = UiState.Loading
        _sourceAiState.value = UiState.Idle
        _sourceArtifact.value = null
        lastSavedSourceProjectId = null

        viewModelScope.launch {
            ZipInspector.inspectUri(appContext, uri, maxBytes).fold(
                onSuccess = { report ->
                    _sourceZipState.value = UiState.Success(report)
                    val project = MigrationProject(
                        title = report.fileName.substringBeforeLast('.').take(90),
                        workflow = WorkflowType.SOURCE_REBUILD.wireName,
                        status = ProjectStatus.ANALYZED.wireName,
                        sourceFileName = report.fileName,
                        sourceFileSizeBytes = report.fileSizeBytes,
                        sha256Hash = report.sha256Hash,
                        architecture = report.detectedStack.take(64),
                        compatibilityLevel = if (report.rejectedTraversalPaths.isEmpty()) "Safe Archive" else "Traversal Blocked",
                        summary = "${report.totalEntries} entries inspected (${report.detectedStack}).".take(2000),
                        highlights = report.manifestFiles.joinToString("\n").take(4000),
                        demoSample = false
                    )
                    firestoreRepo.saveProject(project).onSuccess { id ->
                        lastSavedSourceProjectId = id
                    }
                    _toastEvents.emit("ZIP inspected safely (${report.totalEntries} entries).")
                },
                onFailure = { err ->
                    _sourceZipState.value = UiState.Error(err.message ?: "Unable to inspect ZIP archive.")
                }
            )
        }
    }

    fun generateSourceMigrationPlan(userGoal: String) {
        val report = (_sourceZipState.value as? UiState.Success)?.data ?: return
        if (!checkAiRateLimit()) return
        _sourceAiState.value = UiState.Loading
        viewModelScope.launch {
            try {
                val plan = aiRepo.planSourceMigrationStructured(report, userGoal)
                _sourceAiState.value = UiState.Success(plan)
                lastSavedSourceProjectId?.let { id ->
                    firestoreRepo.updateProjectReport(id, ProjectStatus.PLAN_READY.wireName, plan.toFormattedMarkdown())
                }
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) {
                    Log.e(TAG, "Source migration AI timed out", e)
                    _sourceAiState.value = UiState.Error(AiMigrationRepository.friendlyErrorMessage(e))
                } else {
                    throw e
                }
            } catch (e: Exception) {
                Log.e(TAG, "Source migration AI failed", e)
                _sourceAiState.value = UiState.Error(AiMigrationRepository.friendlyErrorMessage(e))
            }
        }
    }

    fun exportSourceMigrationZip(appName: String, packageName: String, route: BuildRoute) {
        val report = (_sourceZipState.value as? UiState.Success)?.data ?: return
        val pkgError = ProjectZipGenerator.validatePackageName(packageName)
        if (pkgError != null) {
            viewModelScope.launch { _toastEvents.emit(pkgError) }
            return
        }
        val aiText = (_sourceAiState.value as? UiState.Success)?.data?.toFormattedMarkdown().orEmpty()
        viewModelScope.launch {
            ProjectZipGenerator.generateSourceMigrationZip(appContext, report, aiText, appName.ifBlank { "Migrated App" }, packageName.trim()).fold(
                onSuccess = { artifact ->
                    _sourceArtifact.value = artifact
                    firestoreRepo.createBuildJob(
                        BuildJob(
                            projectId = lastSavedSourceProjectId ?: "source_export",
                            projectTitle = appName.ifBlank { report.fileName.substringBeforeLast('.') },
                            route = route.wireName,
                            status = if (route == BuildRoute.GITHUB_ACTIONS) BuildStatus.WORKFLOW_EXPORTED.wireName else BuildStatus.GUIDE_READY.wireName,
                            packageName = packageName.trim(),
                            appName = appName.ifBlank { "Migrated App" }.take(60),
                            artifactNote = "ZIP exported locally. No APK built until you run Gradle or GitHub Actions.",
                            demoSample = false
                        )
                    )
                    ProjectZipGenerator.shareArtifact(appContext, artifact)
                    _toastEvents.emit("Packaged ${artifact.fileName}")
                },
                onFailure = { err ->
                    _toastEvents.emit("Packaging failed: ${err.message}")
                }
            )
        }
    }

    // --- Workflow 3 Actions ---
    fun updateWebConfig(transform: (WebWrapperConfig) -> WebWrapperConfig) {
        _webConfig.value = transform(_webConfig.value)
    }

    fun inspectWebZip(uri: Uri) {
        val maxBytes = settings.value.maxUploadMb * 1024L * 1024L
        _webZipState.value = UiState.Loading
        viewModelScope.launch {
            ZipInspector.inspectUri(appContext, uri, maxBytes).fold(
                onSuccess = { report ->
                    _webZipState.value = UiState.Success(report)
                    _toastEvents.emit("Web ZIP inspected (${report.detectedStack}).")
                },
                onFailure = { err ->
                    _webZipState.value = UiState.Error(err.message ?: "Unable to inspect web ZIP.")
                }
            )
        }
    }

    fun generateWebToApkPackage(route: BuildRoute) {
        val cfg = _webConfig.value
        val urlError = ProjectZipGenerator.validateUrl(cfg.targetUrl, cfg.enforceHttpsOnly)
        if (urlError != null) {
            _webGenerationState.value = UiState.Error(urlError)
            return
        }
        val pkgError = ProjectZipGenerator.validatePackageName(cfg.packageName)
        if (pkgError != null) {
            _webGenerationState.value = UiState.Error(pkgError)
            return
        }
        if (cfg.appName.isBlank()) {
            _webGenerationState.value = UiState.Error("Enter an app name.")
            return
        }

        _webGenerationState.value = UiState.Loading
        val inspected = (_webZipState.value as? UiState.Success)?.data
        viewModelScope.launch {
            ProjectZipGenerator.generateWebToApkZip(appContext, cfg, inspected).fold(
                onSuccess = { artifact ->
                    _webGenerationState.value = UiState.Success(artifact)
                    val projectId = firestoreRepo.saveProject(
                        MigrationProject(
                            title = cfg.appName.take(90),
                            workflow = WorkflowType.WEB_TO_APK.wireName,
                            status = ProjectStatus.PROJECT_PACKAGED.wireName,
                            sourceFileName = cfg.targetUrl.take(200),
                            sourceFileSizeBytes = artifact.sizeBytes,
                            architecture = "Compose WebView Wrapper",
                            compatibilityLevel = if (cfg.enableJavaScript) "JS Enabled (User Opt-In)" else "Strict Safe (JS Off)",
                            summary = "Packaged Android Studio project for ${cfg.packageName}. Build APK via Windows Gradle or GitHub Actions.",
                            highlights = "HTTPS-only: ${cfg.enforceHttpsOnly}\nJS enabled: ${cfg.enableJavaScript}\nSame-host lock: ${cfg.allowSameHostNavigationOnly}",
                            demoSample = false
                        )
                    ).getOrNull() ?: "web_export"

                    firestoreRepo.createBuildJob(
                        BuildJob(
                            projectId = projectId,
                            projectTitle = cfg.appName.take(90),
                            route = route.wireName,
                            status = if (route == BuildRoute.GITHUB_ACTIONS) BuildStatus.WORKFLOW_EXPORTED.wireName else BuildStatus.GUIDE_READY.wireName,
                            packageName = cfg.packageName.trim(),
                            appName = cfg.appName.trim().take(60),
                            artifactNote = "ZIP exported with Android Studio Gradle project + workflow YAML. Run build to obtain a real APK.",
                            demoSample = false
                        )
                    )
                    _toastEvents.emit("Generated ${artifact.fileName}")
                },
                onFailure = { err ->
                    _webGenerationState.value = UiState.Error(err.message ?: "ZIP generation failed.")
                }
            )
        }
    }

    fun shareArtifact(artifact: GeneratedArtifact) {
        ProjectZipGenerator.shareArtifact(appContext, artifact)
    }

    // --- History & DEMO Actions ---
    fun seedDemoSamples() {
        viewModelScope.launch {
            var count = 0
            DemoSamples.projects.forEach { sample ->
                if (firestoreRepo.saveProject(sample).isSuccess) count++
            }
            DemoSamples.buildJobs.forEach { job ->
                firestoreRepo.createBuildJob(job)
            }
            _toastEvents.emit("Added $count clearly labeled DEMO samples.")
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            firestoreRepo.deleteProject(projectId).fold(
                onSuccess = {
                    if (_selectedProject.value?.id == projectId) _selectedProject.value = null
                    _toastEvents.emit("Project removed.")
                },
                onFailure = { _toastEvents.emit("Delete failed: ${it.message}") }
            )
        }
    }

    fun deleteBuildJob(jobId: String) {
        viewModelScope.launch {
            firestoreRepo.deleteBuildJob(jobId).fold(
                onSuccess = { _toastEvents.emit("Build record deleted.") },
                onFailure = { _toastEvents.emit("Delete failed: ${it.message}") }
            )
        }
    }

    fun updateProjectStatus(projectId: String, status: ProjectStatus) {
        viewModelScope.launch {
            firestoreRepo.updateProjectStatus(projectId, status.wireName).fold(
                onSuccess = {
                    val current = _selectedProject.value
                    if (current?.id == projectId) {
                        _selectedProject.value = current.copy(status = status.wireName)
                    }
                    _toastEvents.emit("Project status set to ${status.label}.")
                },
                onFailure = { err ->
                    _toastEvents.emit("Could not update status: ${err.message}")
                }
            )
        }
    }

    fun updateBuildJobStatus(jobId: String, status: BuildStatus, artifactNote: String) {
        viewModelScope.launch {
            firestoreRepo.updateBuildJobStatus(jobId, status.wireName, artifactNote).fold(
                onSuccess = { _toastEvents.emit("Build job marked ${status.label}.") },
                onFailure = { err ->
                    _toastEvents.emit("Could not update build job: ${err.message}")
                }
            )
        }
    }

    fun saveUserProfile(
        displayName: String,
        organization: String,
        preferredBuildRoute: BuildRoute,
        bio: String
    ) {
        val cleanName = displayName.trim()
        if (cleanName.isEmpty()) {
            _profileSaveState.value = UiState.Error("Display name is required.")
            return
        }
        _profileSaveState.value = UiState.Loading
        viewModelScope.launch {
            firestoreRepo.saveOrUpdateUserProfile(
                displayName = cleanName,
                organization = organization,
                preferredBuildRoute = preferredBuildRoute.wireName,
                bio = bio
            ).fold(
                onSuccess = {
                    _profileSaveState.value = UiState.Success("Profile saved to Cloud Firestore.")
                    _toastEvents.emit("Profile saved.")
                },
                onFailure = { err ->
                    val msg = err.message ?: "Unable to save profile."
                    _profileSaveState.value = UiState.Error(msg)
                    _toastEvents.emit("Profile save failed: $msg")
                }
            )
        }
    }

    // --- Settings Actions ---
    fun setDarkMode(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setDarkMode(enabled) }
    }

    fun setMaxUploadMb(mb: Int) {
        viewModelScope.launch { settingsStore.setMaxUploadMb(mb) }
    }

    fun setEnforceHttpsDefault(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setEnforceHttpsDefault(enabled)
            _webConfig.value = _webConfig.value.copy(enforceHttpsOnly = enabled)
        }
    }

    fun setDisableJsDefault(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setDisableJsDefault(enabled)
            _webConfig.value = _webConfig.value.copy(enableJavaScript = !enabled)
        }
    }

    fun setAppLanguage(code: String) {
        viewModelScope.launch {
            settingsStore.setAppLanguage(code)
            _toastEvents.emit("Language updated.")
        }
    }

    fun sendChatMessage(rawPrompt: String) {
        val text = rawPrompt.trim()
        if (text.isBlank()) return
        if (!checkAiRateLimit()) return
        val priorHistory = _chatMessages.value
        val userMsg = ChatMessage(id = "u_${System.nanoTime()}", isUser = true, text = text)
        _chatMessages.value = priorHistory + userMsg
        _chatUiState.value = UiState.Loading

        viewModelScope.launch {
            try {
                var finalReply = ""
                aiRepo.streamAssistantChat(priorHistory, text).collect { partial ->
                    finalReply = partial
                    _chatUiState.value = UiState.Streaming(partial)
                }
                val modelMsg = ChatMessage(id = "m_${System.nanoTime()}", isUser = false, text = finalReply)
                _chatMessages.value = _chatMessages.value + modelMsg
                _chatUiState.value = UiState.Idle
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Assistant chat timed out", e)
                _chatUiState.value = UiState.Error(AiMigrationRepository.friendlyErrorMessage(e))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Assistant chat failed", e)
                _chatUiState.value = UiState.Error(AiMigrationRepository.friendlyErrorMessage(e))
            }
        }
    }

    fun testGeminiConnection() {
        _connectionTestState.value = UiState.Loading
        viewModelScope.launch {
            try {
                val status = aiRepo.testConnection()
                _connectionTestState.value = UiState.Success(status)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Connection test timed out", e)
                _connectionTestState.value = UiState.Error(AiMigrationRepository.friendlyErrorMessage(e))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Connection test failed", e)
                _connectionTestState.value = UiState.Error(AiMigrationRepository.friendlyErrorMessage(e))
            }
        }
    }

    fun clearChat() {
        _chatMessages.value = emptyList()
        _chatUiState.value = UiState.Idle
    }

    fun createBuildCenterJob(
        title: String,
        appName: String,
        packageName: String,
        route: BuildRoute
    ) {
        val pkgError = ProjectZipGenerator.validatePackageName(packageName)
        if (pkgError != null) {
            viewModelScope.launch { _toastEvents.emit(pkgError) }
            return
        }
        viewModelScope.launch {
            val job = BuildJob(
                projectId = "build_center_${System.currentTimeMillis()}",
                projectTitle = title.trim().take(90),
                route = route.wireName,
                status = if (route == BuildRoute.GITHUB_ACTIONS) BuildStatus.WORKFLOW_EXPORTED.wireName else BuildStatus.GUIDE_READY.wireName,
                packageName = packageName.trim(),
                appName = appName.trim().take(60),
                artifactNote = if (route == BuildRoute.GITHUB_ACTIONS) {
                    "Workflow YAML ready. Push project ZIP to GitHub and run Actions for a real APK artifact."
                } else {
                    "Windows Gradle guide ready. Open exported ZIP in Android Studio or run .\\gradlew.bat assembleDebug."
                },
                demoSample = false
            )
            firestoreRepo.createBuildJob(job).fold(
                onSuccess = { _toastEvents.emit("Build job added to Build Center.") },
                onFailure = { _toastEvents.emit("Could not save build job: ${it.message}") }
            )
        }
    }

    fun exportBuildCenterProjectZip(appName: String, packageName: String) {
        val pkgError = ProjectZipGenerator.validatePackageName(packageName)
        if (pkgError != null) {
            viewModelScope.launch { _toastEvents.emit(pkgError) }
            return
        }
        viewModelScope.launch {
            ProjectZipGenerator.generateBuildCenterProjectZip(
                context = appContext,
                appName = appName.ifBlank { "My Android App" },
                packageName = packageName.trim()
            ).fold(
                onSuccess = { artifact ->
                    _buildCenterArtifact.value = artifact
                    firestoreRepo.createBuildJob(
                        BuildJob(
                            projectId = "local_zip_${System.currentTimeMillis()}",
                            projectTitle = appName.ifBlank { "My Android App" }.take(90),
                            route = BuildRoute.LOCAL_GRADLE.wireName,
                            status = BuildStatus.GUIDE_READY.wireName,
                            packageName = packageName.trim(),
                            appName = appName.ifBlank { "My Android App" }.take(60),
                            artifactNote = "Android Studio ZIP exported. Run .\\gradlew.bat assembleDebug on Windows to produce app-debug.apk.",
                            demoSample = false
                        )
                    )
                    ProjectZipGenerator.shareArtifact(appContext, artifact)
                    _toastEvents.emit("Exported ${artifact.fileName}")
                },
                onFailure = { err ->
                    _toastEvents.emit("ZIP export failed: ${err.message}")
                }
            )
        }
    }

    fun fetchGitHubRuns(repoSlug: String) {
        _gitHubRunsState.value = UiState.Loading
        _gitHubRunDetailsState.value = UiState.Idle
        viewModelScope.launch {
            GitHubActionsClient.fetchRecentRuns(repoSlug).fold(
                onSuccess = { runs -> _gitHubRunsState.value = UiState.Success(runs) },
                onFailure = { err -> _gitHubRunsState.value = UiState.Error(err.message ?: "Unable to fetch workflow runs.") }
            )
        }
    }

    fun fetchGitHubRunDetails(repoSlug: String, runId: Long) {
        _gitHubRunDetailsState.value = UiState.Loading
        viewModelScope.launch {
            GitHubActionsClient.fetchRunDetails(repoSlug, runId).fold(
                onSuccess = { details -> _gitHubRunDetailsState.value = UiState.Success(details) },
                onFailure = { err -> _gitHubRunDetailsState.value = UiState.Error(err.message ?: "Unable to load build logs/artifacts.") }
            )
        }
    }

    // --- Roadmap Actions (Security Lab, Batch, Icon Generator, AI Error Repair, GitHub Repo Import) ---
    fun importGitHubRepository(rawRepo: String) {
        _sourceZipState.value = UiState.Loading
        _sourceAiState.value = UiState.Idle
        _sourceArtifact.value = null
        lastSavedSourceProjectId = null

        viewModelScope.launch {
            GitHubActionsClient.importRepository(rawRepo).fold(
                onSuccess = { report ->
                    _sourceZipState.value = UiState.Success(report)
                    val project = MigrationProject(
                        title = report.fileName.substringBeforeLast('.').take(90),
                        workflow = WorkflowType.SOURCE_REBUILD.wireName,
                        status = ProjectStatus.ANALYZED.wireName,
                        sourceFileName = report.fileName,
                        sourceFileSizeBytes = report.fileSizeBytes,
                        sha256Hash = report.sha256Hash,
                        architecture = report.detectedStack.take(64),
                        compatibilityLevel = "GitHub Import",
                        summary = "${report.totalEntries} repo files inspected (${report.detectedStack}).".take(2000),
                        highlights = report.manifestFiles.joinToString("\n").take(4000),
                        demoSample = false
                    )
                    firestoreRepo.saveProject(project).onSuccess { id ->
                        lastSavedSourceProjectId = id
                    }
                    _toastEvents.emit("Imported ${report.fileName} (${report.totalEntries} files).")
                },
                onFailure = { err ->
                    _sourceZipState.value = UiState.Error(err.message ?: "Unable to import GitHub repository.")
                }
            )
        }
    }

    fun analyzeApkForSecurity(uri: Uri) {
        val maxBytes = settings.value.maxUploadMb * 1024L * 1024L
        _apkSecurityState.value = UiState.Loading
        _virusTotalState.value = UiState.Idle
        viewModelScope.launch {
            ApkSecurityAnalyzer.analyzeApkUri(appContext, uri, maxBytes).fold(
                onSuccess = { report ->
                    _apkSecurityState.value = UiState.Success(report)
                    _toastEvents.emit("Scanned ${report.fileName} (${report.permissions.size} permissions).")
                },
                onFailure = { err ->
                    _apkSecurityState.value = UiState.Error(err.message ?: "APK static scan failed.")
                }
            )
        }
    }

    fun lookupVirusTotalHash(sha256: String, ephemeralApiKey: String) {
        _virusTotalState.value = UiState.Loading
        viewModelScope.launch {
            ApkSecurityAnalyzer.lookupVirusTotalHash(sha256, ephemeralApiKey).fold(
                onSuccess = { res -> _virusTotalState.value = UiState.Success(res) },
                onFailure = { err -> _virusTotalState.value = UiState.Error(err.message ?: "VirusTotal lookup failed.") }
            )
        }
    }

    fun runBatchAnalysis(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val maxBytes = settings.value.maxUploadMb * 1024L * 1024L
        _batchState.value = UiState.Loading
        viewModelScope.launch {
            val results = uris.take(15).map { uri ->
                val displayName = resolveDisplayName(uri)
                val ext = displayName.substringAfterLast('.', "").lowercase()
                when (ext) {
                    "exe", "msi", "dll" -> PeAnalyzer.analyzeUri(appContext, uri, maxBytes).fold(
                        onSuccess = { r ->
                            BatchAnalysisItem(
                                fileName = r.fileName,
                                fileType = "PE Binary",
                                fileSizeBytes = r.fileSizeBytes,
                                scoreOrRisk = "${r.compatibilityScore}/100",
                                summary = "${r.architecture} • ${r.compatibilityVerdict}",
                                warning = r.warnings.isNotEmpty() || r.compatibilityScore < 50
                            )
                        },
                        onFailure = { e ->
                            BatchAnalysisItem(
                                fileName = displayName,
                                fileType = "PE Binary",
                                fileSizeBytes = 0L,
                                scoreOrRisk = "Error",
                                summary = e.message ?: "Inspection failed",
                                warning = true
                            )
                        }
                    )
                    "apk", "aab" -> ApkSecurityAnalyzer.analyzeApkUri(appContext, uri, maxBytes).fold(
                        onSuccess = { r ->
                            BatchAnalysisItem(
                                fileName = r.fileName,
                                fileType = "Android APK",
                                fileSizeBytes = r.fileSizeBytes,
                                scoreOrRisk = "Risk ${r.riskScore}/100",
                                summary = "${r.riskVerdict} • ${r.permissions.size} perms • ${r.malwareIndicators.size} flags",
                                warning = r.riskScore >= 40 || r.malwareIndicators.isNotEmpty()
                            )
                        },
                        onFailure = { e ->
                            BatchAnalysisItem(
                                fileName = displayName,
                                fileType = "Android APK",
                                fileSizeBytes = 0L,
                                scoreOrRisk = "Error",
                                summary = e.message ?: "APK scan failed",
                                warning = true
                            )
                        }
                    )
                    "zip" -> ZipInspector.inspectUri(appContext, uri, maxBytes).fold(
                        onSuccess = { r ->
                            BatchAnalysisItem(
                                fileName = r.fileName,
                                fileType = "Source ZIP",
                                fileSizeBytes = r.fileSizeBytes,
                                scoreOrRisk = "${r.totalEntries} files",
                                summary = r.detectedStack,
                                warning = r.rejectedTraversalPaths.isNotEmpty() || r.warnings.isNotEmpty()
                            )
                        },
                        onFailure = { e ->
                            BatchAnalysisItem(
                                fileName = displayName,
                                fileType = "Source ZIP",
                                fileSizeBytes = 0L,
                                scoreOrRisk = "Error",
                                summary = e.message ?: "ZIP inspection failed",
                                warning = true
                            )
                        }
                    )
                    else -> BatchAnalysisItem(
                        fileName = displayName,
                        fileType = ext.uppercase().ifBlank { "FILE" },
                        fileSizeBytes = 0L,
                        scoreOrRisk = "Skipped",
                        summary = "Unsupported extension. Supported: .exe, .msi, .dll, .zip, .apk, .aab.",
                        warning = true
                    )
                }
            }
            _batchState.value = UiState.Success(results)
            _toastEvents.emit("Batch scanned ${results.size} file(s).")
        }
    }

    fun clearBatchAnalysis() {
        _batchState.value = UiState.Idle
    }

    fun exportIconPack(config: LauncherIconConfig) {
        _iconExportState.value = UiState.Loading
        viewModelScope.launch {
            IconGenerator.generateIconPackZip(appContext, config).fold(
                onSuccess = { artifact ->
                    _iconExportState.value = UiState.Success(artifact)
                    ProjectZipGenerator.shareArtifact(appContext, artifact)
                    _toastEvents.emit("Exported ${artifact.fileName}")
                },
                onFailure = { err ->
                    _iconExportState.value = UiState.Error(err.message ?: "Icon pack export failed.")
                }
            )
        }
    }

    fun diagnoseBuildError(logText: String, routeLabel: String) {
        if (!checkAiRateLimit()) return
        _errorRepairState.value = UiState.Loading
        viewModelScope.launch {
            try {
                val plan = aiRepo.diagnoseBuildErrorStructured(logText, routeLabel)
                _errorRepairState.value = UiState.Success(plan)
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) {
                    Log.e(TAG, "Build error repair timed out", e)
                    _errorRepairState.value = UiState.Error(AiMigrationRepository.friendlyErrorMessage(e))
                } else {
                    throw e
                }
            } catch (e: Exception) {
                Log.e(TAG, "Build error repair failed", e)
                _errorRepairState.value = UiState.Error(AiMigrationRepository.friendlyErrorMessage(e))
            }
        }
    }

    private fun resolveDisplayName(uri: Uri): String {
        runCatching {
            appContext.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) return c.getString(0) ?: "unknown"
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "unknown"
    }

    fun notifyUser(message: String) {
        viewModelScope.launch { _toastEvents.emit(message) }
    }

    private fun checkAiRateLimit(): Boolean {
        val now = System.currentTimeMillis()
        val elapsed = now - lastAiCallEpochMs
        if (elapsed < AI_COOLDOWN_MS) {
            val waitSec = ((AI_COOLDOWN_MS - elapsed) / 1000L) + 1L
            viewModelScope.launch {
                _toastEvents.emit("Rate limit guard: please wait ${waitSec}s before retrying Gemini.")
            }
            return false
        }
        lastAiCallEpochMs = now
        return true
    }
}
