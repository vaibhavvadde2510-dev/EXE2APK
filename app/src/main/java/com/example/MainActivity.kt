package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Help
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.AiMigrationRepository
import com.example.data.AppStrings
import com.example.data.FirestoreRepository
import com.example.data.SettingsDataStore
import com.example.model.AppDestination
import com.example.security.configureAppCheck
import com.example.ui.components.AuthScreen
import com.example.ui.components.ProjectDetailSheet
import com.example.ui.components.signOutUser
import com.example.ui.screens.AiAssistantScreen
import com.example.ui.screens.BatchAnalysisScreen
import com.example.ui.screens.BuildCenterScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.ExeAnalysisScreen
import com.example.ui.screens.HelpDocsScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.IconGeneratorScreen
import com.example.ui.screens.SecurityScanScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SourceRebuildScreen
import com.example.ui.screens.WebToApkScreen
import com.example.ui.theme.Exe2ApkTheme
import com.example.viewmodel.MainViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before UI/ViewModels
        configureAppCheck(this, intent)
        enableEdgeToEdge()

        setContent {
            val context = LocalContext.current
            val settingsStore = remember { SettingsDataStore(context.applicationContext) }
            val userSettings by settingsStore.settings.collectAsStateWithLifecycle(
                initialValue = com.example.data.UserSettings()
            )

            Exe2ApkTheme(darkTheme = userSettings.darkMode) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AppRoot(settingsStore = settingsStore)
                }
            }
        }
    }
}

@Composable
private fun AppRoot(settingsStore: SettingsDataStore) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        val uid = user.uid
        val email = user.email
        key(uid) {
            val context = LocalContext.current
            val vm: MainViewModel = viewModel(
                key = uid,
                factory = viewModelFactory {
                    initializer {
                        MainViewModel(
                            firestoreRepo = FirestoreRepository(context.applicationContext),
                            aiRepo = AiMigrationRepository(),
                            settingsStore = settingsStore,
                            appContext = context.applicationContext
                        )
                    }
                }
            )
            Exe2ApkShell(userEmail = email, viewModel = vm)
        }
    }
}

private data class NavItem(
    val destination: AppDestination,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val primaryNavItems = listOf(
    NavItem(AppDestination.DASHBOARD, "Dashboard", Icons.Rounded.Dashboard, Icons.Outlined.Dashboard),
    NavItem(AppDestination.EXE_ANALYSIS, "EXE", Icons.Rounded.Memory, Icons.Outlined.Memory),
    NavItem(AppDestination.SOURCE_REBUILD, "Rebuild", Icons.Rounded.Code, Icons.Outlined.Code),
    NavItem(AppDestination.BUILD_CENTER, "Builds", Icons.Rounded.Build, Icons.Outlined.Build),
    NavItem(AppDestination.AI_ASSISTANT, "AI", Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome)
)

private val sidebarNavItems = listOf(
    NavItem(AppDestination.DASHBOARD, "Dashboard", Icons.Rounded.Dashboard, Icons.Outlined.Dashboard),
    NavItem(AppDestination.EXE_ANALYSIS, "EXE Analyzer", Icons.Rounded.Memory, Icons.Outlined.Memory),
    NavItem(AppDestination.SOURCE_REBUILD, "Android Rebuilder", Icons.Rounded.Code, Icons.Outlined.Code),
    NavItem(AppDestination.WEB_TO_APK, "Web-to-APK", Icons.Rounded.Language, Icons.Outlined.Language),
    NavItem(AppDestination.BUILD_CENTER, "Build Center", Icons.Rounded.Build, Icons.Outlined.Build),
    NavItem(AppDestination.SECURITY_SCAN, "Security Lab", Icons.Rounded.Security, Icons.Outlined.Security),
    NavItem(AppDestination.BATCH_ANALYSIS, "Batch Analysis", Icons.Rounded.Layers, Icons.Outlined.Layers),
    NavItem(AppDestination.ICON_GENERATOR, "Icon Generator", Icons.Rounded.Palette, Icons.Outlined.Palette),
    NavItem(AppDestination.HISTORY, "Project History", Icons.Rounded.History, Icons.Outlined.History),
    NavItem(AppDestination.AI_ASSISTANT, "AI Assistant", Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome),
    NavItem(AppDestination.SETTINGS, "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings),
    NavItem(AppDestination.HELP, "Help & Docs", Icons.AutoMirrored.Rounded.Help, Icons.AutoMirrored.Outlined.HelpOutline)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Exe2ApkShell(
    userEmail: String?,
    viewModel: MainViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    val destination by viewModel.currentDestination.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val projectsState by viewModel.projectsState.collectAsStateWithLifecycle()
    val buildJobsState by viewModel.buildJobsState.collectAsStateWithLifecycle()
    val userProfileState by viewModel.userProfileState.collectAsStateWithLifecycle()
    val profileSaveState by viewModel.profileSaveState.collectAsStateWithLifecycle()
    val exeReportState by viewModel.exeReportState.collectAsStateWithLifecycle()
    val exeAiState by viewModel.exeAiState.collectAsStateWithLifecycle()
    val exeArtifact by viewModel.exeArtifact.collectAsStateWithLifecycle()
    val sourceZipState by viewModel.sourceZipState.collectAsStateWithLifecycle()
    val sourceAiState by viewModel.sourceAiState.collectAsStateWithLifecycle()
    val sourceArtifact by viewModel.sourceArtifact.collectAsStateWithLifecycle()
    val webConfig by viewModel.webConfig.collectAsStateWithLifecycle()
    val webZipState by viewModel.webZipState.collectAsStateWithLifecycle()
    val webGenerationState by viewModel.webGenerationState.collectAsStateWithLifecycle()
    val selectedProject by viewModel.selectedProject.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val chatUiState by viewModel.chatUiState.collectAsStateWithLifecycle()
    val connectionTestState by viewModel.connectionTestState.collectAsStateWithLifecycle()
    val buildCenterArtifact by viewModel.buildCenterArtifact.collectAsStateWithLifecycle()
    val gitHubRunsState by viewModel.gitHubRunsState.collectAsStateWithLifecycle()
    val gitHubRunDetailsState by viewModel.gitHubRunDetailsState.collectAsStateWithLifecycle()
    val apkSecurityState by viewModel.apkSecurityState.collectAsStateWithLifecycle()
    val virusTotalState by viewModel.virusTotalState.collectAsStateWithLifecycle()
    val batchState by viewModel.batchState.collectAsStateWithLifecycle()
    val iconExportState by viewModel.iconExportState.collectAsStateWithLifecycle()
    val errorRepairState by viewModel.errorRepairState.collectAsStateWithLifecycle()
    val appLang = settings.appLanguage

    LaunchedEffect(viewModel) {
        viewModel.toastEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Back navigation returns secondary tabs to Dashboard
    BackHandler(enabled = destination != AppDestination.DASHBOARD) {
        viewModel.navigate(AppDestination.DASHBOARD)
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier
                    .width(280.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.exe2apk_launcher_icon_1797953095816),
                        contentDescription = "EXE2APK AI logo",
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                    )
                    Column {
                        Text("EXE2APK AI", style = MaterialTheme.typography.titleMedium)
                        Text(
                            userEmail ?: "Workspace",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                Spacer(Modifier.height(8.dp))
                sidebarNavItems.forEach { item ->
                    NavigationDrawerItem(
                        label = {
                            Column {
                                Text(AppStrings.destinationLabel(item.destination, appLang), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    AppStrings.destinationPurpose(item.destination, appLang),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        selected = destination == item.destination,
                        onClick = {
                            viewModel.navigate(item.destination)
                            scope.launch { drawerState.close() }
                        },
                        icon = {
                            Icon(
                                if (destination == item.destination) item.selectedIcon else item.unselectedIcon,
                                contentDescription = null
                            )
                        },
                        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                    )
                }
            }
        }
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isExpanded = maxWidth >= 840.dp

            Row(modifier = Modifier.fillMaxSize()) {
                if (isExpanded) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        header = {
                            Image(
                                painter = painterResource(id = R.drawable.exe2apk_launcher_icon_1797953095816),
                                contentDescription = "EXE2APK AI logo",
                                modifier = Modifier
                                    .padding(top = 12.dp, bottom = 8.dp)
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                        }
                    ) {
                        Column(
                            modifier = Modifier.verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            sidebarNavItems.forEach { item ->
                                val localized = AppStrings.destinationLabel(item.destination, appLang)
                                NavigationRailItem(
                                    selected = destination == item.destination,
                                    onClick = { viewModel.navigate(item.destination) },
                                    icon = {
                                        Icon(
                                            if (destination == item.destination) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = localized
                                        )
                                    },
                                    label = { Text(localized, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                            }
                        }
                    }
                }

                Scaffold(
                    modifier = Modifier.weight(1f),
                    containerColor = MaterialTheme.colorScheme.background,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    topBar = {
                        TopAppBar(
                            title = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = if (destination == AppDestination.DASHBOARD) "EXE2APK AI" else AppStrings.destinationLabel(destination, appLang),
                                        style = MaterialTheme.typography.titleLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            },
                            navigationIcon = {
                                if (!isExpanded) {
                                    IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                        Icon(Icons.Rounded.Menu, contentDescription = "Open navigation menu")
                                    }
                                }
                            },
                            actions = {
                                IconButton(onClick = { viewModel.navigate(AppDestination.HELP) }) {
                                    Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = "Help and docs")
                                }
                                IconButton(onClick = { viewModel.navigate(AppDestination.SETTINGS) }) {
                                    Icon(Icons.Outlined.Settings, contentDescription = "Settings")
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surface,
                                titleContentColor = MaterialTheme.colorScheme.onSurface
                            )
                        )
                    },
                    bottomBar = {
                        if (!isExpanded) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                windowInsets = WindowInsets.navigationBars
                            ) {
                                primaryNavItems.forEach { item ->
                                    NavigationBarItem(
                                        selected = destination == item.destination,
                                        onClick = { viewModel.navigate(item.destination) },
                                        icon = {
                                            Icon(
                                                if (destination == item.destination) item.selectedIcon else item.unselectedIcon,
                                                contentDescription = item.label
                                            )
                                        },
                                        label = { Text(item.label, maxLines = 1) }
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 920.dp)
                        ) {
                            when (destination) {
                                AppDestination.DASHBOARD -> DashboardScreen(
                                    userEmail = userEmail,
                                    projectsState = projectsState,
                                    buildJobsState = buildJobsState,
                                    onNavigate = viewModel::navigate,
                                    onLoadDemoSamples = viewModel::seedDemoSamples,
                                    onSelectProject = viewModel::selectProjectForDetail
                                )
                                AppDestination.EXE_ANALYSIS -> ExeAnalysisScreen(
                                    maxUploadMb = settings.maxUploadMb,
                                    reportState = exeReportState,
                                    aiState = exeAiState,
                                    exportedArtifact = exeArtifact,
                                    onPickExe = viewModel::inspectExeFile,
                                    onAskGemini = viewModel::runExeAiGuidance,
                                    onExportReport = viewModel::exportExeReportZip,
                                    onShareArtifact = viewModel::shareArtifact
                                )
                                AppDestination.SOURCE_REBUILD -> SourceRebuildScreen(
                                    maxUploadMb = settings.maxUploadMb,
                                    zipState = sourceZipState,
                                    aiState = sourceAiState,
                                    exportedArtifact = sourceArtifact,
                                    onPickZip = viewModel::inspectSourceZip,
                                    onImportGitHubRepo = viewModel::importGitHubRepository,
                                    onGeneratePlan = viewModel::generateSourceMigrationPlan,
                                    onExportZip = viewModel::exportSourceMigrationZip,
                                    onShareArtifact = viewModel::shareArtifact
                                )
                                AppDestination.WEB_TO_APK -> WebToApkScreen(
                                    maxUploadMb = settings.maxUploadMb,
                                    config = webConfig,
                                    zipState = webZipState,
                                    generationState = webGenerationState,
                                    onUpdateConfig = viewModel::updateWebConfig,
                                    onPickWebZip = viewModel::inspectWebZip,
                                    onGeneratePackage = viewModel::generateWebToApkPackage,
                                    onShareArtifact = viewModel::shareArtifact
                                )
                                AppDestination.BUILD_CENTER -> BuildCenterScreen(
                                    buildJobsState = buildJobsState,
                                    exportedArtifact = buildCenterArtifact,
                                    gitHubRunsState = gitHubRunsState,
                                    gitHubRunDetailsState = gitHubRunDetailsState,
                                    errorRepairState = errorRepairState,
                                    onCreateBuildJob = viewModel::createBuildCenterJob,
                                    onExportProjectZip = viewModel::exportBuildCenterProjectZip,
                                    onShareArtifact = viewModel::shareArtifact,
                                    onFetchGitHubRuns = viewModel::fetchGitHubRuns,
                                    onFetchGitHubRunDetails = viewModel::fetchGitHubRunDetails,
                                    onDiagnoseBuildError = viewModel::diagnoseBuildError,
                                    onUpdateBuildJobStatus = viewModel::updateBuildJobStatus,
                                    onDeleteBuildJob = viewModel::deleteBuildJob,
                                    onNotify = viewModel::notifyUser
                                )
                                AppDestination.SECURITY_SCAN -> SecurityScanScreen(
                                    maxUploadMb = settings.maxUploadMb,
                                    reportState = apkSecurityState,
                                    virusTotalState = virusTotalState,
                                    onPickApk = viewModel::analyzeApkForSecurity,
                                    onLookupVirusTotal = viewModel::lookupVirusTotalHash
                                )
                                AppDestination.BATCH_ANALYSIS -> BatchAnalysisScreen(
                                    maxUploadMb = settings.maxUploadMb,
                                    batchState = batchState,
                                    onPickFiles = viewModel::runBatchAnalysis,
                                    onClearBatch = viewModel::clearBatchAnalysis
                                )
                                AppDestination.ICON_GENERATOR -> IconGeneratorScreen(
                                    iconExportState = iconExportState,
                                    onExportIconPack = viewModel::exportIconPack,
                                    onShareArtifact = viewModel::shareArtifact
                                )
                                AppDestination.HISTORY -> HistoryScreen(
                                    projectsState = projectsState,
                                    buildJobsState = buildJobsState,
                                    onLoadDemoSamples = viewModel::seedDemoSamples,
                                    onSelectProject = viewModel::selectProjectForDetail,
                                    onDeleteProject = viewModel::deleteProject,
                                    onUpdateBuildJobStatus = viewModel::updateBuildJobStatus,
                                    onDeleteBuildJob = viewModel::deleteBuildJob
                                )
                                AppDestination.AI_ASSISTANT -> AiAssistantScreen(
                                    messages = chatMessages,
                                    chatUiState = chatUiState,
                                    appLanguage = appLang,
                                    onSendMessage = viewModel::sendChatMessage,
                                    onClearChat = viewModel::clearChat,
                                    onNotify = viewModel::notifyUser
                                )
                                AppDestination.SETTINGS -> SettingsScreen(
                                    userEmail = userEmail,
                                    settings = settings,
                                    userProfileState = userProfileState,
                                    profileSaveState = profileSaveState,
                                    onSaveProfile = viewModel::saveUserProfile,
                                    connectionTestState = connectionTestState,
                                    onTestGeminiConnection = viewModel::testGeminiConnection,
                                    onToggleDarkMode = viewModel::setDarkMode,
                                    onChangeLanguage = viewModel::setAppLanguage,
                                    onChangeMaxUploadMb = viewModel::setMaxUploadMb,
                                    onToggleEnforceHttps = viewModel::setEnforceHttpsDefault,
                                    onToggleDisableJs = viewModel::setDisableJsDefault,
                                    onSignOut = {
                                        signOutUser(credentialManager, scope) { }
                                    }
                                )
                                AppDestination.HELP -> HelpDocsScreen(
                                    onNavigate = viewModel::navigate
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    selectedProject?.let { proj ->
        ProjectDetailSheet(
            project = proj,
            onUpdateProjectStatus = viewModel::updateProjectStatus,
            onDismiss = { viewModel.selectProjectForDetail(null) }
        )
    }
}
