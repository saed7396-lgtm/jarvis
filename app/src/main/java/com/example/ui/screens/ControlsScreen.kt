package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.controls.BatteryTelemetry
import com.example.controls.DeviceTelemetry
import com.example.controls.InstalledAppInfo
import com.example.core.design.HudObsidian
import com.example.core.design.HudPanelSurface
import kotlin.math.roundToInt

@Composable
fun ControlsScreen(
    battery: BatteryTelemetry,
    device: DeviceTelemetry,
    mediaVolumePercent: Int,
    brightnessPercent: Int,
    canWriteBrightness: Boolean,
    installedApps: List<InstalledAppInfo>,
    onRefresh: () -> Unit,
    onVolumeChange: (Int) -> Unit,
    onBrightnessChange: (Int) -> Unit,
    onOpenWriteSettingsPermission: () -> Unit,
    onOpenWifi: () -> Unit,
    onOpenBluetooth: () -> Unit,
    onOpenDisplay: () -> Unit,
    onOpenCamera: () -> Unit,
    onLaunchApp: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) { onRefresh() }

    var volumeSlider by remember(mediaVolumePercent) { mutableFloatStateOf(mediaVolumePercent.toFloat()) }
    var brightnessSlider by remember(brightnessPercent) { mutableFloatStateOf(brightnessPercent.toFloat()) }
    var appFilter by remember { mutableStateOf("") }

    val filteredApps = remember(installedApps, appFilter) {
        if (appFilter.isBlank()) installedApps
        else installedApps.filter {
            it.appName.contains(appFilter, ignoreCase = true) ||
                it.packageName.contains(appFilter, ignoreCase = true)
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Transparent),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "PHONE CONTROLS & TELEMETRY",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                IconButton(onClick = onRefresh, modifier = Modifier.testTag("refresh_telemetry_button")) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh device telemetry")
                }
            }
        }

        // Battery & Device Card
        item {
            Card(colors = CardDefaults.cardColors(containerColor = HudPanelSurface)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.BatteryChargingFull, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Battery & Diagnostics", style = MaterialTheme.typography.titleMedium)
                    }
                    Text("Charge: ${battery.levelPercent}% (${battery.statusLabel} • ${battery.pluggedSource})")
                    Text("Battery Temp: ${battery.temperatureCelsius}°C")
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.PhoneAndroid, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(8.dp))
                        Text("${device.manufacturer} ${device.model}", fontWeight = FontWeight.SemiBold)
                    }
                    Text("Android ${device.androidVersion} (API ${device.sdkInt}) • ${device.cpuCores} CPU cores")
                    Text("RAM: ${device.availableRamMb} MB free / ${device.totalRamMb} MB total")
                    Text(String.format("Storage: %.1f GB free / %.1f GB total", device.availableStorageGb, device.totalStorageGb))
                }
            }
        }

        // Media Volume & Brightness
        item {
            Card(colors = CardDefaults.cardColors(containerColor = HudPanelSurface)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.VolumeUp, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Media Volume: ${volumeSlider.roundToInt()}%", style = MaterialTheme.typography.titleMedium)
                    }
                    Slider(
                        value = volumeSlider,
                        onValueChange = { volumeSlider = it },
                        onValueChangeFinished = { onVolumeChange(volumeSlider.roundToInt()) },
                        valueRange = 0f..100f,
                        modifier = Modifier.testTag("media_volume_slider")
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Brightness6, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(8.dp))
                        Text("Brightness: ${brightnessSlider.roundToInt()}%", style = MaterialTheme.typography.titleMedium)
                    }
                    if (canWriteBrightness) {
                        Slider(
                            value = brightnessSlider,
                            onValueChange = { brightnessSlider = it },
                            onValueChangeFinished = { onBrightnessChange(brightnessSlider.roundToInt()) },
                            valueRange = 5f..100f,
                            modifier = Modifier.testTag("brightness_slider")
                        )
                    } else {
                        Text(
                            text = "Android requires Modify System Settings access to change brightness directly, or you can open Display Settings.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onOpenWriteSettingsPermission) {
                                Text("Allow Brightness Control")
                            }
                            FilledTonalButton(onClick = onOpenDisplay) {
                                Text("Display Settings")
                            }
                        }
                    }
                }
            }
        }

        // Supported Android Settings Actions
        item {
            Card(colors = CardDefaults.cardColors(containerColor = HudPanelSurface)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Settings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Supported System Actions", style = MaterialTheme.typography.titleMedium)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = onOpenWifi,
                            modifier = Modifier.weight(1f).height(48.dp).testTag("btn_open_wifi")
                        ) {
                            Icon(Icons.Filled.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Wi-Fi")
                        }
                        FilledTonalButton(
                            onClick = onOpenBluetooth,
                            modifier = Modifier.weight(1f).height(48.dp).testTag("btn_open_bluetooth")
                        ) {
                            Icon(Icons.Filled.Bluetooth, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Bluetooth")
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = onOpenDisplay,
                            modifier = Modifier.weight(1f).height(48.dp).testTag("btn_open_display")
                        ) {
                            Icon(Icons.Filled.Brightness6, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Display")
                        }
                        FilledTonalButton(
                            onClick = onOpenCamera,
                            modifier = Modifier.weight(1f).height(48.dp).testTag("btn_open_system_camera")
                        ) {
                            Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Camera App")
                        }
                    }
                }
            }
        }

        // Installed Applications Launcher
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Apps, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("Installed Applications (${installedApps.size})", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = appFilter,
                onValueChange = { appFilter = it },
                label = { Text("Search installed apps") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (filteredApps.isEmpty()) {
            item {
                Text(
                    text = "No matching launchable applications found.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(filteredApps.take(40), key = { it.packageName }) { app ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = HudPanelSurface),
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
                            Text(app.appName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                app.packageName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(onClick = { onLaunchApp(app.packageName) }) {
                            Text("Open")
                        }
                    }
                }
            }
        }
    }
}
