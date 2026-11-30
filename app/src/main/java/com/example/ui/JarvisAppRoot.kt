package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.core.design.HudObsidian
import com.example.core.design.HudPanelSurface
import com.example.core.design.JarvisTheme
import com.example.core.navigation.JarvisRoute
import com.example.ui.screens.CameraScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.ControlsScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.MemoryRemindersScreen
import com.example.ui.screens.SettingsScreen

private data class TopNavItem(
    val label: String,
    val icon: ImageVector,
    val route: JarvisRoute,
    val testTag: String
)

@Composable
fun JarvisAppRoot(
    jarvisViewModel: JarvisViewModel,
    cameraViewModel: CameraViewModel,
    canWriteBrightnessProvider: () -> Boolean
) {
    val settings by jarvisViewModel.settings.collectAsStateWithLifecycle()
    val routerStatus by jarvisViewModel.routerStatus.collectAsStateWithLifecycle()
    val lastConnectionTest by jarvisViewModel.lastConnectionTest.collectAsStateWithLifecycle()
    val connectionTestInProgress by jarvisViewModel.connectionTestInProgress.collectAsStateWithLifecycle()
    val chatMessages by jarvisViewModel.chatMessages.collectAsStateWithLifecycle()
    val streamingState by jarvisViewModel.streamingState.collectAsStateWithLifecycle()
    val speechInputState by jarvisViewModel.speechInputState.collectAsStateWithLifecycle()
    val ttsState by jarvisViewModel.ttsState.collectAsStateWithLifecycle()
    val audioSessionState by jarvisViewModel.audioSessionState.collectAsStateWithLifecycle()
    val audioRecordState by jarvisViewModel.audioRecordState.collectAsStateWithLifecycle()
    val wakeWordStatus by jarvisViewModel.wakeWordStatus.collectAsStateWithLifecycle()
    val battery by jarvisViewModel.battery.collectAsStateWithLifecycle()
    val device by jarvisViewModel.device.collectAsStateWithLifecycle()
    val mediaVolume by jarvisViewModel.mediaVolume.collectAsStateWithLifecycle()
    val brightnessPercent by jarvisViewModel.brightnessPercent.collectAsStateWithLifecycle()
    val installedApps by jarvisViewModel.installedApps.collectAsStateWithLifecycle()
    val memories by jarvisViewModel.memories.collectAsStateWithLifecycle()
    val reminders by jarvisViewModel.reminders.collectAsStateWithLifecycle()
    val routines by jarvisViewModel.routines.collectAsStateWithLifecycle()
    val llmDownloadState by jarvisViewModel.llmDownloadState.collectAsStateWithLifecycle()
    val wakeWordDownloadState by jarvisViewModel.wakeWordDownloadState.collectAsStateWithLifecycle()
    val diagnosticEvents by jarvisViewModel.diagnosticEvents.collectAsStateWithLifecycle()
    val lastDiagnosticError by jarvisViewModel.lastDiagnosticError.collectAsStateWithLifecycle()
    val actionBanner by jarvisViewModel.actionBanner.collectAsStateWithLifecycle()

    val capturedBitmap by cameraViewModel.capturedBitmap.collectAsStateWithLifecycle()
    val visionState by cameraViewModel.visionState.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination
    val snackbarHostState = remember { SnackbarHostState() }
    var autoStartVoiceInChat by remember { mutableStateOf(false) }

    LaunchedEffect(actionBanner) {
        val msg = actionBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            jarvisViewModel.clearActionBanner()
        }
    }

    val navItems = remember {
        listOf(
            TopNavItem("HUD", Icons.Filled.Hub, JarvisRoute.Dashboard, "nav_hud"),
            TopNavItem("Comms", Icons.Filled.Chat, JarvisRoute.Chat, "nav_comms"),
            TopNavItem("Controls", Icons.Filled.Tune, JarvisRoute.Controls, "nav_controls"),
            TopNavItem("Memory", Icons.Filled.NotificationsActive, JarvisRoute.MemoryReminders(0), "nav_memory"),
            TopNavItem("Vision", Icons.Filled.CameraAlt, JarvisRoute.Camera, "nav_vision"),
            TopNavItem("Settings", Icons.Filled.Settings, JarvisRoute.Settings, "nav_settings")
        )
    }

    val navigateToTop: (JarvisRoute) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    JarvisTheme(themeMode = settings.hudThemeMode) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                containerColor = androidx.compose.ui.graphics.Color.Transparent,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useRail) {
                        NavigationBar(containerColor = HudPanelSurface) {
                            navItems.forEach { item ->
                                val selected = when (item.route) {
                                    is JarvisRoute.Dashboard -> currentDest?.hasRoute<JarvisRoute.Dashboard>() == true
                                    is JarvisRoute.Chat -> currentDest?.hasRoute<JarvisRoute.Chat>() == true
                                    is JarvisRoute.Controls -> currentDest?.hasRoute<JarvisRoute.Controls>() == true
                                    is JarvisRoute.MemoryReminders -> currentDest?.hasRoute<JarvisRoute.MemoryReminders>() == true
                                    is JarvisRoute.Camera -> currentDest?.hasRoute<JarvisRoute.Camera>() == true
                                    is JarvisRoute.Settings -> currentDest?.hasRoute<JarvisRoute.Settings>() == true ||
                                        currentDest?.hasRoute<JarvisRoute.Diagnostics>() == true
                                    is JarvisRoute.Diagnostics -> false
                                }
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateToTop(item.route) },
                                    icon = { Icon(item.icon, contentDescription = item.label) },
                                    label = { Text(item.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    modifier = Modifier.testTag(item.testTag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .consumeWindowInsets(innerPadding)
                        .padding(innerPadding)
                ) {
                    if (useRail) {
                        NavigationRail(
                            containerColor = HudPanelSurface,
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            navItems.forEach { item ->
                                val selected = when (item.route) {
                                    is JarvisRoute.Dashboard -> currentDest?.hasRoute<JarvisRoute.Dashboard>() == true
                                    is JarvisRoute.Chat -> currentDest?.hasRoute<JarvisRoute.Chat>() == true
                                    is JarvisRoute.Controls -> currentDest?.hasRoute<JarvisRoute.Controls>() == true
                                    is JarvisRoute.MemoryReminders -> currentDest?.hasRoute<JarvisRoute.MemoryReminders>() == true
                                    is JarvisRoute.Camera -> currentDest?.hasRoute<JarvisRoute.Camera>() == true
                                    is JarvisRoute.Settings -> currentDest?.hasRoute<JarvisRoute.Settings>() == true ||
                                        currentDest?.hasRoute<JarvisRoute.Diagnostics>() == true
                                    is JarvisRoute.Diagnostics -> false
                                }
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateToTop(item.route) },
                                    icon = { Icon(item.icon, contentDescription = item.label) },
                                    label = { Text(item.label) },
                                    modifier = Modifier.testTag(item.testTag)
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        NavHost(
                            navController = navController,
                            startDestination = JarvisRoute.Dashboard
                        ) {
                            composable<JarvisRoute.Dashboard> {
                                DashboardScreen(
                                    settings = settings,
                                    routerStatus = routerStatus,
                                    battery = battery,
                                    device = device,
                                    audioSessionState = audioSessionState,
                                    wakeWordStatus = wakeWordStatus,
                                    memoryCount = memories.size,
                                    pendingRemindersCount = reminders.count { !it.isCompleted },
                                    onRefreshTelemetry = jarvisViewModel::refreshTelemetry,
                                    onNavigateToChat = { startVoice ->
                                        autoStartVoiceInChat = startVoice
                                        navigateToTop(JarvisRoute.Chat)
                                    },
                                    onNavigateToControls = { navigateToTop(JarvisRoute.Controls) },
                                    onNavigateToMemory = { tab ->
                                        navController.navigate(JarvisRoute.MemoryReminders(tab)) {
                                            launchSingleTop = true
                                        }
                                    },
                                    onNavigateToCamera = { navigateToTop(JarvisRoute.Camera) },
                                    onNavigateToSettings = { navigateToTop(JarvisRoute.Settings) }
                                )
                            }

                            composable<JarvisRoute.Chat> {
                                ChatScreen(
                                    messages = chatMessages,
                                    streamingState = streamingState,
                                    routerStatus = routerStatus,
                                    speechInputState = speechInputState,
                                    ttsState = ttsState,
                                    audioSessionState = audioSessionState,
                                    isVoskInstalled = jarvisViewModel.isVoskModelInstalled(),
                                    autoStartVoice = autoStartVoiceInChat,
                                    onAutoStartVoiceConsumed = { autoStartVoiceInChat = false },
                                    onSendMessage = { jarvisViewModel.sendMessage(it) },
                                    onRetryLastMessage = jarvisViewModel::retryLastMessage,
                                    onStopGeneration = jarvisViewModel::stopGeneration,
                                    onClearHistory = jarvisViewModel::clearChatHistory,
                                    onStartVoiceInput = { useOfflineVosk -> jarvisViewModel.startVoiceInput(useOfflineVosk) },
                                    onStopVoiceInput = jarvisViewModel::stopVoiceInput,
                                    onCancelVoiceInput = jarvisViewModel::cancelVoiceInput,
                                    onSpeakText = jarvisViewModel::speakText,
                                    onStopSpeaking = jarvisViewModel::stopSpeaking
                                )
                            }

                            composable<JarvisRoute.Controls> {
                                ControlsScreen(
                                    battery = battery,
                                    device = device,
                                    mediaVolumePercent = mediaVolume,
                                    brightnessPercent = brightnessPercent,
                                    canWriteBrightness = canWriteBrightnessProvider(),
                                    installedApps = installedApps,
                                    onRefresh = {
                                        jarvisViewModel.refreshTelemetry()
                                        jarvisViewModel.loadInstalledApps()
                                    },
                                    onVolumeChange = jarvisViewModel::updateMediaVolume,
                                    onBrightnessChange = { jarvisViewModel.updateBrightness(it) },
                                    onOpenWriteSettingsPermission = jarvisViewModel::openWriteSettingsPermission,
                                    onOpenWifi = jarvisViewModel::openWifiSettings,
                                    onOpenBluetooth = jarvisViewModel::openBluetoothSettings,
                                    onOpenDisplay = jarvisViewModel::openDisplaySettings,
                                    onOpenCamera = jarvisViewModel::openSystemCamera,
                                    onLaunchApp = jarvisViewModel::launchInstalledApp
                                )
                            }

                            composable<JarvisRoute.MemoryReminders> { entry ->
                                val routeArgs = entry.toRoute<JarvisRoute.MemoryReminders>()
                                MemoryRemindersScreen(
                                    initialTab = routeArgs.initialTab,
                                    memoryEnabled = settings.memoryEnabled,
                                    memories = memories,
                                    reminders = reminders,
                                    routines = routines,
                                    hasNotificationPermission = jarvisViewModel.hasNotificationPermission(),
                                    canScheduleExactAlarms = jarvisViewModel.canScheduleExactAlarms(),
                                    decodeSteps = jarvisViewModel::decodeSteps,
                                    onToggleMemory = jarvisViewModel::setMemoryEnabled,
                                    onSaveMemory = jarvisViewModel::saveMemory,
                                    onDeleteMemory = jarvisViewModel::deleteMemory,
                                    onClearMemories = jarvisViewModel::clearAllMemories,
                                    onSaveReminder = { id, title, notes, triggerAt ->
                                        jarvisViewModel.createOrUpdateReminder(id, title, notes, triggerAt)
                                    },
                                    onDeleteReminder = jarvisViewModel::deleteReminder,
                                    onTestNotification = jarvisViewModel::testReminderNotification,
                                    onOpenExactAlarmSettings = jarvisViewModel::openExactAlarmSettings,
                                    onSaveRoutine = jarvisViewModel::saveRoutine,
                                    onRunRoutine = jarvisViewModel::runRoutine,
                                    onDeleteRoutine = jarvisViewModel::deleteRoutine
                                )
                            }

                            composable<JarvisRoute.Camera> {
                                CameraScreen(
                                    capturedBitmap = capturedBitmap,
                                    visionState = visionState,
                                    isOnlineReady = routerStatus.isOnlineReady,
                                    onCapturedBytes = cameraViewModel::processCapturedBytes,
                                    onPickedUri = cameraViewModel::loadPickedUri,
                                    onClearImage = cameraViewModel::clearCapturedImage,
                                    onRunOcr = cameraViewModel::runOnDeviceOcr,
                                    onRunLabeling = cameraViewModel::runOnDeviceLabeling,
                                    onRunOnlineVision = cameraViewModel::runOnlineVisionAnalysis
                                )
                            }

                            composable<JarvisRoute.Settings> {
                                SettingsScreen(
                                    settings = settings,
                                    routerStatus = routerStatus,
                                    lastConnectionTest = lastConnectionTest,
                                    connectionTestInProgress = connectionTestInProgress,
                                    ttsState = ttsState,
                                    audioSessionState = audioSessionState,
                                    wakeWordStatus = wakeWordStatus,
                                    llmDownloadState = llmDownloadState,
                                    wakeWordDownloadState = wakeWordDownloadState,
                                    isVoskInstalled = jarvisViewModel.isVoskModelInstalled(),
                                    offlineModelSize = jarvisViewModel.getModelSizeLabel(settings.offlineLlmModelPath),
                                    wakeWordModelSize = jarvisViewModel.getModelSizeLabel(settings.wakeWordModelPath),
                                    isIgnoringBatteryOptimizations = jarvisViewModel.isIgnoringBatteryOptimizations(),
                                    hasNotificationPermission = jarvisViewModel.hasNotificationPermission(),
                                    canScheduleExactAlarms = jarvisViewModel.canScheduleExactAlarms(),
                                    lastDiagnosticError = lastDiagnosticError,
                                    onSelectAiMode = jarvisViewModel::setAiEngineMode,
                                    onUpdateOnlineModelId = jarvisViewModel::setOnlineModelId,
                                    onTestAiConnection = jarvisViewModel::testAiConnection,
                                    onImportLocalLlm = jarvisViewModel::importLocalLlmModel,
                                    onDownloadLlmFromUrl = jarvisViewModel::downloadLlmModelFromUrl,
                                    onCancelLlmDownload = jarvisViewModel::cancelLlmDownload,
                                    onVerifyOfflineLlm = jarvisViewModel::verifyOfflineLlmModel,
                                    onDeleteOfflineLlm = jarvisViewModel::deleteOfflineLlmModel,
                                    onToggleTts = jarvisViewModel::setTtsEnabled,
                                    onSpeechRateChange = jarvisViewModel::setTtsSpeechRate,
                                    onSelectTtsVoice = jarvisViewModel::setTtsVoice,
                                    onToggleWakeWord = jarvisViewModel::setWakeWordEnabled,
                                    onDownloadWakeWordModel = jarvisViewModel::downloadWakeWordModel,
                                    onCancelWakeWordDownload = jarvisViewModel::cancelWakeWordDownload,
                                    onDeleteWakeWordModel = jarvisViewModel::deleteWakeWordModel,
                                    onOpenBatteryOptimizationSettings = jarvisViewModel::openBatteryOptimizationSettings,
                                    onToggleMemory = jarvisViewModel::setMemoryEnabled,
                                    onOpenExactAlarmSettings = jarvisViewModel::openExactAlarmSettings,
                                    onSelectTheme = jarvisViewModel::setHudThemeMode,
                                    onToggleStartupAnimation = jarvisViewModel::setStartupAnimationEnabled,
                                    onSelectLanguage = jarvisViewModel::setLanguage,
                                    onTestSpeech = {
                                        jarvisViewModel.speakText("JARVIS voice systems are operational.")
                                    },
                                    onOpenDiagnostics = {
                                        navController.navigate(JarvisRoute.Diagnostics) {
                                            launchSingleTop = true
                                        }
                                    }
                                )
                            }

                            composable<JarvisRoute.Diagnostics> {
                                DiagnosticsScreen(
                                    settings = settings,
                                    routerStatus = routerStatus,
                                    lastConnectionTest = lastConnectionTest,
                                    connectionTestInProgress = connectionTestInProgress,
                                    firebaseConfigured = jarvisViewModel.isFirebaseConfigured(),
                                    hasMicPermission = jarvisViewModel.hasRecordAudioPermission(),
                                    speechServiceAvailable = jarvisViewModel.isSpeechRecognitionAvailable(),
                                    speechInputState = speechInputState,
                                    audioSessionState = audioSessionState,
                                    currentAudioOwner = jarvisViewModel.currentAudioOwner(),
                                    audioRecordState = audioRecordState,
                                    wakeWordStatus = wakeWordStatus,
                                    isIgnoringBatteryOptimizations = jarvisViewModel.isIgnoringBatteryOptimizations(),
                                    ttsState = ttsState,
                                    hasNotificationPermission = jarvisViewModel.hasNotificationPermission(),
                                    canScheduleExactAlarms = jarvisViewModel.canScheduleExactAlarms(),
                                    diagnosticEvents = diagnosticEvents,
                                    onTestAiConnection = jarvisViewModel::testAiConnection,
                                    onBuildReportText = jarvisViewModel::buildDiagnosticsReport,
                                    onClearDiagnostics = jarvisViewModel::clearDiagnostics,
                                    onNavigateBack = { navController.popBackStack() }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
