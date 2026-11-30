package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.AiRouterStatus
import com.example.ai.OnlineHealthState
import com.example.controls.BatteryTelemetry
import com.example.controls.DeviceTelemetry
import com.example.core.design.HexPanelData
import com.example.core.design.HoneycombHudDashboard
import com.example.core.design.HudAmberWarn
import com.example.core.design.HudCrimsonError
import com.example.core.design.HudDeepSpace
import com.example.core.design.HudEmeraldOk
import com.example.core.design.HudObsidian
import com.example.core.design.HudPanelSurface
import com.example.data.local.JarvisSettings
import com.example.voice.AudioSessionState
import com.example.voice.WakeWordStatus

@Composable
fun DashboardScreen(
    settings: JarvisSettings,
    routerStatus: AiRouterStatus,
    battery: BatteryTelemetry,
    device: DeviceTelemetry,
    audioSessionState: AudioSessionState,
    wakeWordStatus: WakeWordStatus,
    memoryCount: Int,
    pendingRemindersCount: Int,
    onRefreshTelemetry: () -> Unit,
    onNavigateToChat: (startVoice: Boolean) -> Unit,
    onNavigateToControls: () -> Unit,
    onNavigateToMemory: (tab: Int) -> Unit,
    onNavigateToCamera: () -> Unit,
    onNavigateToSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) {
        onRefreshTelemetry()
    }

    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary

    val aiHexColor = when {
        routerStatus.onlineHealthState == OnlineHealthState.READY || routerStatus.isOfflineReady -> HudEmeraldOk
        routerStatus.onlineHealthState == OnlineHealthState.CONFIGURED_UNTESTED ||
            routerStatus.onlineHealthState == OnlineHealthState.REQUEST_IN_PROGRESS -> primary
        routerStatus.onlineHealthState == OnlineHealthState.NO_INTERNET -> HudAmberWarn
        else -> HudCrimsonError
    }
    val aiSecondaryLabel = when {
        routerStatus.isOnlineReady -> "Verified"
        routerStatus.isOfflineReady -> "Local Ready"
        routerStatus.onlineHealthState == OnlineHealthState.CONFIGURED_UNTESTED -> "Configured"
        routerStatus.onlineHealthState == OnlineHealthState.NO_INTERNET -> "No Net"
        routerStatus.onlineHealthState == OnlineHealthState.APP_CHECK_FAILED -> "Auth Err"
        routerStatus.onlineHealthState == OnlineHealthState.AUTH_CONFIG_FAILED -> "Config Err"
        routerStatus.onlineHealthState == OnlineHealthState.TIMEOUT -> "Timeout"
        routerStatus.onlineHealthState == OnlineHealthState.MODEL_UNAVAILABLE -> "No Model"
        routerStatus.onlineHealthState == OnlineHealthState.REQUEST_FAILED -> "Failed"
        else -> "Standby"
    }
    val batteryColor = when {
        battery.levelPercent in 0..19 && !battery.isCharging -> HudCrimsonError
        battery.isCharging -> HudEmeraldOk
        else -> secondary
    }
    val voiceColor = when (wakeWordStatus) {
        is WakeWordStatus.Listening -> HudEmeraldOk
        is WakeWordStatus.Starting,
        is WakeWordStatus.LoadingModel,
        is WakeWordStatus.PausedForCommand -> primary
        is WakeWordStatus.MicrophoneUnavailable,
        is WakeWordStatus.ServiceFailed -> HudCrimsonError
        is WakeWordStatus.Stopping,
        is WakeWordStatus.PermissionMissing,
        is WakeWordStatus.ModelMissing -> HudAmberWarn
        is WakeWordStatus.Disabled -> primary
    }

    val wakeWordLabel = when (audioSessionState) {
        AudioSessionState.COMMAND_LISTENING -> "Cmd Mic"
        AudioSessionState.COMMAND_PROCESSING -> "Processing"
        AudioSessionState.TTS_SPEAKING -> "Speaking"
        AudioSessionState.TTS_FINISHED -> "TTS Done"
        AudioSessionState.WAKE_WORD_STOPPING,
        AudioSessionState.MICROPHONE_RELEASED -> "Handoff"
        AudioSessionState.WAKE_WORD_RESTARTING -> "Restarting"
        AudioSessionState.WAKE_WORD_STARTING,
        AudioSessionState.WAKE_WORD_LOADING_MODEL -> "Starting"
        AudioSessionState.WAKE_WORD_LISTENING -> "Wake: Active"
        AudioSessionState.DISABLED -> when (wakeWordStatus) {
            is WakeWordStatus.Listening -> "Wake: Active"
            is WakeWordStatus.PausedForCommand -> "Wake: Paused"
            is WakeWordStatus.Starting,
            is WakeWordStatus.LoadingModel -> "Wake: Starting"
            is WakeWordStatus.Stopping -> "Stopping"
            is WakeWordStatus.MicrophoneUnavailable -> "Mic Busy"
            is WakeWordStatus.ServiceFailed -> "Wake: Error"
            is WakeWordStatus.PermissionMissing,
            is WakeWordStatus.ModelMissing -> "Manual Mic"
            is WakeWordStatus.Disabled -> "Wake: Off"
        }
    }

    val hexPanels = listOf(
        HexPanelData(
            id = "ai_status",
            title = "AI STATUS",
            primaryValue = settings.aiEngineMode.name,
            secondaryValue = aiSecondaryLabel,
            icon = Icons.Filled.Psychology,
            accentColor = aiHexColor,
            testTag = "hex_ai_status",
            onClick = { onNavigateToChat(false) }
        ),
        HexPanelData(
            id = "battery",
            title = "BATTERY",
            primaryValue = if (battery.levelPercent >= 0) "${battery.levelPercent}%" else "N/A",
            secondaryValue = battery.statusLabel,
            icon = if (battery.isCharging) Icons.Filled.BatteryChargingFull else Icons.Filled.BatteryStd,
            accentColor = batteryColor,
            testTag = "hex_battery",
            onClick = onNavigateToControls
        ),
        HexPanelData(
            id = "cpu_device",
            title = "CPU / DEVICE",
            primaryValue = "${device.cpuCores} Cores",
            secondaryValue = "${device.availableRamMb / 1024}G Free",
            icon = Icons.Filled.Memory,
            accentColor = secondary,
            testTag = "hex_device",
            onClick = onNavigateToControls
        ),
        HexPanelData(
            id = "voice",
            title = "VOICE",
            primaryValue = if (settings.ttsEnabled) "TTS On" else "TTS Off",
            secondaryValue = wakeWordLabel,
            icon = Icons.Filled.Mic,
            accentColor = voiceColor,
            testTag = "hex_voice",
            onClick = { onNavigateToChat(true) }
        ),
        HexPanelData(
            id = "memory",
            title = "MEMORY",
            primaryValue = if (settings.memoryEnabled) "$memoryCount Saved" else "Paused",
            secondaryValue = "$pendingRemindersCount Alerts",
            icon = Icons.Filled.NotificationsActive,
            accentColor = if (settings.memoryEnabled) primary else HudAmberWarn,
            testTag = "hex_memory",
            onClick = { onNavigateToMemory(0) }
        ),
        HexPanelData(
            id = "system",
            title = "SYSTEM",
            primaryValue = "Android ${device.androidVersion}",
            secondaryValue = "Controls",
            icon = Icons.Filled.Tune,
            accentColor = secondary,
            testTag = "hex_system",
            onClick = onNavigateToControls
        )
    )

    val reactorStatus = when {
        audioSessionState == AudioSessionState.COMMAND_LISTENING -> "COMMAND"
        audioSessionState == AudioSessionState.TTS_SPEAKING -> "SPEAKING"
        wakeWordStatus is WakeWordStatus.Listening -> "LISTENING"
        routerStatus.isOnlineReady -> "VERIFIED"
        routerStatus.isOfflineReady -> "LOCAL AI"
        routerStatus.onlineHealthState == OnlineHealthState.CONFIGURED_UNTESTED -> "READY"
        routerStatus.onlineHealthState == OnlineHealthState.APP_CHECK_FAILED ||
            routerStatus.onlineHealthState == OnlineHealthState.AUTH_CONFIG_FAILED ||
            routerStatus.onlineHealthState == OnlineHealthState.TIMEOUT ||
            routerStatus.onlineHealthState == OnlineHealthState.REQUEST_FAILED -> "AI ERROR"
        else -> "STANDBY"
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(HudDeepSpace, HudObsidian)
                )
            )
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        val isWide = maxWidth > maxHeight * 1.2f

        if (isWide) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1.3f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center
                ) {
                    HoneycombHudDashboard(
                        panels = hexPanels,
                        reactorStatusText = reactorStatus,
                        isActivePulse = routerStatus.isOnlineReady || wakeWordStatus is WakeWordStatus.Listening,
                        animateReactor = settings.startupAnimationEnabled,
                        onReactorClick = { onNavigateToChat(false) },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    HudHeaderBanner(routerStatus, onNavigateToSettings)
                    HudQuickCommandPanel(
                        onNavigateToChat = onNavigateToChat,
                        onNavigateToCamera = onNavigateToCamera,
                        onNavigateToMemory = { onNavigateToMemory(1) },
                        onNavigateToControls = onNavigateToControls
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                HudHeaderBanner(routerStatus, onNavigateToSettings)

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    HoneycombHudDashboard(
                        panels = hexPanels,
                        reactorStatusText = reactorStatus,
                        isActivePulse = routerStatus.isOnlineReady || wakeWordStatus is WakeWordStatus.Listening,
                        animateReactor = settings.startupAnimationEnabled,
                        onReactorClick = { onNavigateToChat(false) },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                HudQuickCommandPanel(
                    onNavigateToChat = onNavigateToChat,
                    onNavigateToCamera = onNavigateToCamera,
                    onNavigateToMemory = { onNavigateToMemory(1) },
                    onNavigateToControls = onNavigateToControls
                )
            }
        }
    }
}

@Composable
private fun HudHeaderBanner(
    routerStatus: AiRouterStatus,
    onNavigateToSettings: () -> Unit
) {
    Surface(
        color = HudPanelSurface.copy(alpha = 0.85f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "J.A.R.V.I.S. CORE",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = routerStatus.statusDetail,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            AssistChip(
                onClick = onNavigateToSettings,
                label = { Text("Settings", style = MaterialTheme.typography.labelSmall) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = "Open Settings",
                        modifier = Modifier.size(16.dp)
                    )
                },
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                ),
                modifier = Modifier.testTag("dashboard_settings_chip")
            )
        }
    }
}

@Composable
private fun HudQuickCommandPanel(
    onNavigateToChat: (Boolean) -> Unit,
    onNavigateToCamera: () -> Unit,
    onNavigateToMemory: () -> Unit,
    onNavigateToControls: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(
                onClick = { onNavigateToChat(false) },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("quick_chat_button")
            ) {
                Icon(Icons.Filled.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Ask JARVIS", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            FilledTonalButton(
                onClick = { onNavigateToChat(true) },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("quick_voice_button")
            ) {
                Icon(Icons.Filled.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Speak", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(
                onClick = onNavigateToCamera,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("quick_camera_button")
            ) {
                Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Vision", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            FilledTonalButton(
                onClick = onNavigateToMemory,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("quick_reminders_button")
            ) {
                Icon(Icons.Filled.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Alerts", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}