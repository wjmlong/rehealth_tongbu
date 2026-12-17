package com.rehealth.genie.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rehealth.genie.BuildConfig
import com.rehealth.genie.ReHealthApplication
import com.rehealth.genie.qa.FullChainSimulationReport
import com.rehealth.genie.ring.RingAcquisitionMode
import com.rehealth.genie.ring.RingMetricType
import com.rehealth.genie.work.GuestCleanupWorker
import com.rehealth.genie.ring.RingDevice
import com.rehealth.genie.ring.RingUiState
import com.rehealth.genie.ring.RingViewModel
import com.rehealth.genie.ui.theme.Canvas
import com.rehealth.genie.ui.theme.Mint
import com.rehealth.genie.ui.theme.Muted
import com.rehealth.genie.ui.components.QueueStatusBanner
import com.rehealth.genie.data.sync.QueueState
import com.rehealth.genie.network.AuthState
import com.rehealth.genie.network.PrivacyConsentStore
import com.rehealth.genie.work.MeasurementSyncWorker
import com.rehealth.genie.work.TelemetryUploadWorker
import kotlinx.coroutines.launch

internal enum class AppStage { Login, Register, BindPhone, InterviewSession, Main }

internal fun stageAfterAuthentication(requiresOnboarding: Boolean): AppStage =
    if (requiresOnboarding) AppStage.InterviewSession else AppStage.Main

internal fun shouldReturnToLogin(
    stage: AppStage,
    authState: AuthState,
    sessionExpired: Boolean,
): Boolean = stage == AppStage.Main &&
    authState == AuthState.Unauthorized &&
    sessionExpired

internal enum class MainTab(val label: String) {
    Home("首页"),
    Data("数据"),
    Attribution("洞察"),
    Profile("我的"),
}

private fun MainTab.icon(): ImageVector = when (this) {
    MainTab.Home -> Icons.Outlined.Home
    MainTab.Data -> Icons.Outlined.ShowChart
    MainTab.Attribution -> Icons.Outlined.Assessment
    MainTab.Profile -> Icons.Outlined.PersonOutline
}

@Composable
fun ReHealthApp() {
    val context = LocalContext.current
    val application = context.applicationContext as ReHealthApplication
    var privacyAccepted by remember(application) {
        mutableStateOf(PrivacyConsentStore.hasAccepted(application))
    }
    if (!privacyAccepted) {
        PrivacyConsentGateScreen(
            onAgree = {
                PrivacyConsentStore.accept(application)
                application.onPrivacyConsentGranted()
                privacyAccepted = true
            },
            onDecline = {
                context.findActivity()?.finish()
            },
        )
        return
    }
    // Draw the first frame before creating the wearable view model and login form.
    var showSplash by rememberSaveable { mutableStateOf(!application.sessionStore.isLoggedIn) }
    var ready by remember { mutableStateOf(!showSplash) }
    if (!ready) {
        LaunchedEffect(Unit) {
            withFrameNanos { }
            ready = true
        }
    }
    Box(Modifier.fillMaxSize()) {
        if (ready) {
            Box(if (showSplash) Modifier.clearAndSetSemantics { } else Modifier) {
                ReHealthAuthorizedApp(application)
            }
        }
        AnimatedVisibility(visible = showSplash, enter = fadeIn(), exit = fadeOut(tween(150))) {
            SplashScreen { showSplash = false }
        }
    }
}

@Composable
private fun ReHealthAuthorizedApp(application: ReHealthApplication) {
    var stage by remember(application) {
        mutableStateOf(
            if (application.sessionStore.isLoggedIn) {
                stageAfterAuthentication(
                    application.onboardingStore.requiresOnboarding(
                        application.sessionStore.userId,
                        application.sessionStore.username,
                    ),
                )
            } else {
                AppStage.Login
            },
        )
    }
    val ringViewModel: RingViewModel = viewModel(
        factory = remember(application) {
            RingViewModel.Factory(
                application.ringRepository,
                application.database.ringDataDao(),
                application.ringCloudRepository,
                application.activeWearableManager,
                BuildConfig.ALLOW_WEARABLE_PRODUCT_SWITCH,
                application.riskHistoryRepository,
                { application.sessionStore.userId },
            )
        },
    )
    val ringState by ringViewModel.uiState.collectAsState()
    val queueState by application.syncRepository.queueState.collectAsState()
    val sessionExpired by application.authenticatedApiClient.sessionExpired.collectAsState()
    val endSession: () -> Unit = {
        MeasurementSyncWorker.cancel(application)
        TelemetryUploadWorker.cancel(application)
        application.authenticatedApiClient.onLogout()
        application.syncRepository.resetQueueState()
        ringViewModel.stopBackgroundCollection(application, disableServerPlan = false)
        ringViewModel.disconnect()
        ringViewModel.clearPatientSession()
        stage = AppStage.Login
    }
    LaunchedEffect(stage, sessionExpired) {
        if (shouldReturnToLogin(stage, application.authenticatedApiClient.authState, sessionExpired)) {
            endSession()
        }
    }
    LaunchedEffect(stage) {
        if (stage == AppStage.Main) {
            ringViewModel.refreshBackgroundCollectionState(application)
            ringViewModel.refreshPatientMvp(silent = true)
            ringViewModel.restoreLastConnection()
        } else {
            ringViewModel.stopAutoCollection()
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, stage) {
        if (stage != AppStage.Main) {
            onDispose { }
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_START) {
                    ringViewModel.restoreLastConnection()
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
    }
    AnimatedContent(
        targetState = stage,
        transitionSpec = { fadeIn(tween(320)) togetherWith fadeOut(tween(220)) },
        label = "app-stage",
    ) { current ->
        when (current) {
            AppStage.Login -> LoginScreen(
                onLoginSuccess = {
                    ringViewModel.onSessionEntered()
                    stage = stageAfterAuthentication(
                        application.onboardingStore.requiresOnboarding(
                            application.sessionStore.userId,
                            application.sessionStore.username,
                        ),
                    )
                },
                onGuestBrowse = {
                    ringViewModel.onSessionEntered()
                    GuestCleanupWorker.schedule(application)
                    application.syncRepository.resetQueueState()
                    stage = AppStage.Main
                },
                onGoToRegister = { stage = AppStage.Register },
                onBindPhoneRequired = { stage = AppStage.BindPhone },
            )
            AppStage.Register -> RegisterScreen(
                onBackToLogin = { stage = AppStage.Login },
                onRegistered = {
                    ringViewModel.onSessionEntered()
                    stage = AppStage.InterviewSession
                },
            )
            AppStage.BindPhone -> BindPhoneScreen(
                onBound = {
                    ringViewModel.onSessionEntered()
                    stage = stageAfterAuthentication(
                        application.onboardingStore.requiresOnboarding(
                            application.sessionStore.userId,
                            application.sessionStore.username,
                        ),
                    )
                },
                onLoggedOut = { endSession() },
            )
            AppStage.InterviewSession -> HealthInterviewFlow(
                onBack = { stage = AppStage.Login },
                onComplete = {
                    application.onboardingStore.markComplete(
                        application.sessionStore.userId,
                        application.sessionStore.username,
                    )
                    stage = AppStage.Main
                },
                completionLabel = "进入首页",
            )
            AppStage.Main -> MainShell(
                ringState = ringState,
                ringViewModel = ringViewModel,
                onScan = ringViewModel::scan,
                onConnect = ringViewModel::connect,
                onDisconnect = ringViewModel::disconnect,
                onSync = ringViewModel::syncAll,
                onSwitchProduct = { productCode ->
                    ringViewModel.switchWearableProduct(application, productCode)
                },
                onMeasure = ringViewModel::measure,
                onRestartOnboarding = {
                    application.onboardingStore.markRequired(
                        application.sessionStore.userId,
                        application.sessionStore.username,
                    )
                    ringViewModel.disconnect()
                    stage = AppStage.InterviewSession
                },
                onGoToLogin = {
                    endSession()
                },
            )
        }
    }
}

@Composable
private fun MainShell(
    ringState: RingUiState,
    ringViewModel: RingViewModel,
    onScan: () -> Unit,
    onConnect: (RingDevice) -> Unit,
    onDisconnect: () -> Unit,
    onSync: () -> Unit,
    onSwitchProduct: (String) -> Unit,
    onMeasure: (RingMetricType) -> Unit,
    onRestartOnboarding: () -> Unit,
    onGoToLogin: () -> Unit,
) {
    val application = LocalContext.current.applicationContext as ReHealthApplication
    val ownerKey = remember(application.sessionStore.userId, application.sessionStore.username) {
        accountOwnerKey(application.sessionStore.userId, application.sessionStore.username)
    }
    var selected by rememberSaveable(ownerKey) { mutableStateOf(MainTab.Home) }
    var attributionReturnTab by rememberSaveable(ownerKey) { mutableStateOf(MainTab.Home) }
    // D3: observe upload queue state + pending feedback + sync upload queue for the status banner
    val queueState by application.syncRepository.queueState.collectAsState()
    val pendingFeedback by remember(application, ownerKey) {
        application.interventionFeedbackRepository.observePendingFeedback()
    }.collectAsState(initial = emptyList())
    val outstandingUploads by remember(application, ownerKey) {
        application.syncRepository.observeOutstanding()
    }.collectAsState(initial = emptyList())
    val syncingFeedbackCount = pendingFeedback.count {
        it.uploadStatus == "pending" || it.uploadStatus == "retry" || it.uploadStatus == "failed"
    }
    val activeUploadCount = outstandingUploads.count { it.status == "uploading" }
    val failedFeedbackCount = pendingFeedback.count { it.uploadStatus == "dead_letter" }
    val failedUploadCount = outstandingUploads.count { it.status == "dead_letter" }
    var showDeviceBinding by remember(ownerKey) { mutableStateOf(false) }
    var showInterview by remember(ownerKey) { mutableStateOf(false) }
    var showModelScreen by remember(ownerKey) { mutableStateOf(false) }
    var initialDetailMetric by remember(ownerKey) { mutableStateOf<RingMetricType?>(null) }
    val openDeviceBinding: () -> Unit = {
        ringViewModel.refreshBackgroundCollectionState(application)
        ringViewModel.refreshWearableDailySettingsIfNeeded()
        showDeviceBinding = true
    }
    BackHandler(
        enabled = selected == MainTab.Attribution &&
            !showInterview &&
            !showDeviceBinding &&
            !showModelScreen,
    ) {
        selected = attributionReturnTab
    }
    val simulationScope = rememberCoroutineScope()
    var simulationRunning by remember(ownerKey) { mutableStateOf(false) }
    var simulationReport by remember(ownerKey) { mutableStateOf<FullChainSimulationReport?>(null) }
    val canonicalRiskStatus = remember(ownerKey) { mutableStateOf<RemoteFeatureEvaluateStatus?>(null) }
    var featureRefreshKey by remember(ownerKey) { mutableIntStateOf(0) }
    LaunchedEffect(
        ownerKey,
        ringState.lastSyncAt,
        ringState.collectedMetricCount, application.sessionStore.userId,
        ringState.patientMvp?.profile?.updatedAt,
        featureRefreshKey,
    ) {
        refreshRemoteFeatureEvaluateStatus(application, ringState, canonicalRiskStatus)
    }
    LaunchedEffect(
        canonicalRiskStatus.value?.requestId,
        canonicalRiskStatus.value?.reachable,
    ) {
        if (canonicalRiskStatus.value?.reachable == true) {
            ringViewModel.refreshPatientMvp()
        }
    }
    if (showInterview) {
        HealthInterviewFlow(
            onBack = { showInterview = false },
            onComplete = {
                showInterview = false
                ringViewModel.refreshPatientMvp()
            },
        )
        return
    }
    if (showDeviceBinding) {
        DeviceBindingScreen(
            state = ringState,
            guestBluetooth = application.sessionStore.userId.isNullOrBlank() &&
                ringState.acquisitionMode == RingAcquisitionMode.BLUETOOTH,
            onBack = { showDeviceBinding = false },
            onScan = onScan,
            onConnect = onConnect,
            onReconnect = ringViewModel::reconnectBoundDevice,
            onDisconnect = onDisconnect,
            onConfirmCloudBinding = ringViewModel::confirmCloudBinding,
            onSync = onSync,
            onRefreshDailySettings = { ringViewModel.refreshWearableDailySettings() },
            onToggleDailySetting = ringViewModel::setWearableDailySetting,
            onFindWearableDevice = ringViewModel::findWearableDevice,
            onStartBackgroundCollection = { ringViewModel.startBackgroundCollection(application) },
            onStopBackgroundCollection = { ringViewModel.stopBackgroundCollection(application) },
            onMeasurementIntervalChanged = { ringViewModel.setMeasurementInterval(application, it) },
            onUploadIntervalChanged = { ringViewModel.setUploadInterval(application, it) },
            onSwitchProduct = onSwitchProduct,
            simulationAvailable = application.fullChainSimulationRunner.available,
            simulationRunning = simulationRunning,
            simulationReport = simulationReport,
            onRunFullChainSimulation = {
                if (!simulationRunning) {
                    simulationScope.launch {
                        simulationRunning = true
                        simulationReport = runCatching {
                            application.fullChainSimulationRunner.run()
                        }.getOrNull()
                        simulationRunning = false
                        ringViewModel.refreshPatientMvp()
                    }
                }
            },
        )
        return
    }
    if (showModelScreen) {
        ModelScreen(
            state = ringState,
            canonicalRiskStatus = canonicalRiskStatus,
            isLoggedIn = application.sessionStore.isLoggedIn,
            onBack = { showModelScreen = false },
        )
        return
    }
    Scaffold(
        containerColor = Canvas,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            Row(
                modifier = Modifier.fillMaxWidth().background(Color.White).navigationBarsPadding().height(66.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MainTab.entries.forEach { tab ->
                    Column(
                        modifier = Modifier.weight(1f).clickable {
                            if (tab == MainTab.Attribution && selected != tab) attributionReturnTab = selected
                            selected = tab
                        },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(tab.icon(), tab.label, tint = if (selected == tab) Mint else Muted, modifier = Modifier.size(22.dp))
                        Text(tab.label, color = if (selected == tab) Mint else Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 3.dp))
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                // D3: queue status banner (sync progress / session expired)
                QueueStatusBanner(
                    queueState = queueState,
                    pendingCount = syncingFeedbackCount + activeUploadCount,
                    failedCount = failedFeedbackCount + failedUploadCount,
                    onLoginClick = onGoToLogin,
                    isLoggedIn = application.sessionStore.isLoggedIn,
                )
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (selected) {
                        MainTab.Home -> HomeScreen(
                            ringState = ringState,
                            onOpenDeviceBinding = openDeviceBinding,
                            onSyncDevice = onSync,
                            onRefreshProfile = { ringViewModel.refreshPatientMvp(silent = true) },
                            onNavigateToData = {
                                initialDetailMetric = null
                                selected = MainTab.Data
                            },
                            onOpenMetricDetail = { metric ->
                                initialDetailMetric = metric
                                selected = MainTab.Data
                            },
                            onGoToLogin = onGoToLogin,
                        )
                        MainTab.Data -> DataScreen(
                            state = ringState,
                            ringViewModel = ringViewModel,
                            canonicalRiskStatus = canonicalRiskStatus,
                            onMeasure = onMeasure,
                            onSync = onSync,
                            onOpenDeviceBinding = openDeviceBinding,
                            onRefreshEvaluation = { featureRefreshKey += 1 },
                            initialDetailMetric = initialDetailMetric,
                            onInitialDetailMetricConsumed = { initialDetailMetric = null },
                        )
                        MainTab.Attribution -> AttributionScreen(
                            ringState = ringState,
                            evaluation = canonicalRiskStatus.value?.toAttributionRiskEvaluation(),
                            onGenerateIntervention = ringViewModel::generateIntervention,
                            onGoToLogin = onGoToLogin,
                            onRefreshEvaluation = { featureRefreshKey += 1 },
                        )
                        MainTab.Profile -> ProfileScreen(
                            state = ringState,
                            onDeviceBinding = openDeviceBinding,
                            onOpenModelScreen = { showModelScreen = true },
                            onRestartOnboarding = onRestartOnboarding,
                            onGoToLogin = onGoToLogin,
                            onStartInterview = { showInterview = true },
                            onProfileUpdated = ringViewModel::refreshPatientMvp,
                            onRefreshProfile = { ringViewModel.refreshPatientMvp(silent = true) },
                            onHealthMetricsUpdated = { featureRefreshKey += 1 },
                            onLocalHealthDataCleared = ringViewModel::onLocalHealthDataCleared,
                        )
                    }
                }
            }
        }
    }
}
