package com.example.controls

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.provider.Settings
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

data class BatteryTelemetry(
    val levelPercent: Int,
    val isCharging: Boolean,
    val statusLabel: String,
    val pluggedSource: String,
    val temperatureCelsius: Float
)

data class DeviceTelemetry(
    val manufacturer: String,
    val model: String,
    val androidVersion: String,
    val sdkInt: Int,
    val cpuCores: Int,
    val totalRamMb: Long,
    val availableRamMb: Long,
    val totalStorageGb: Double,
    val availableStorageGb: Double
)

data class InstalledAppInfo(
    val appName: String,
    val packageName: String
)

data class ControlActionResult(
    val success: Boolean,
    val message: String,
    val requiresPermissionAction: Boolean = false
)

open class PhoneControlManager(
    private val context: Context,
    private val canWriteSystemSettingsOverride: (() -> Boolean)? = null
) {

    fun getBatteryTelemetry(): BatteryTelemetry {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val percent = if (level >= 0 && scale > 0) ((level * 100f) / scale).roundToInt() else -1

        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val statusLabel = when (status) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not Charging"
            else -> "Unknown"
        }

        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val pluggedSource = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC Adapter"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            else -> "Battery"
        }

        val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        return BatteryTelemetry(
            levelPercent = percent,
            isCharging = isCharging,
            statusLabel = statusLabel,
            pluggedSource = pluggedSource,
            temperatureCelsius = tempTenths / 10f
        )
    }

    fun getDeviceTelemetry(): DeviceTelemetry {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)

        val stat = StatFs(Environment.getDataDirectory().path)
        val totalBytes = stat.totalBytes
        val availBytes = stat.availableBytes

        return DeviceTelemetry(
            manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() },
            model = Build.MODEL,
            androidVersion = Build.VERSION.RELEASE ?: "Unknown",
            sdkInt = Build.VERSION.SDK_INT,
            cpuCores = Runtime.getRuntime().availableProcessors(),
            totalRamMb = memInfo.totalMem / (1024 * 1024),
            availableRamMb = memInfo.availMem / (1024 * 1024),
            totalStorageGb = totalBytes / (1024.0 * 1024.0 * 1024.0),
            availableStorageGb = availBytes / (1024.0 * 1024.0 * 1024.0)
        )
    }

    fun getCurrentDateTimeText(): String {
        val dateFormat = DateFormat.getDateTimeInstance(DateFormat.FULL, DateFormat.SHORT)
        return dateFormat.format(Date())
    }

    fun getMediaVolumePercent(): Int {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return 0
        val current = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return ((current * 100f) / max).roundToInt()
    }

    fun setMediaVolumePercent(percent: Int): ControlActionResult {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return ControlActionResult(false, "AudioManager unavailable.")
        val clamped = percent.coerceIn(0, 100)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val targetIndex = ((clamped / 100f) * max).roundToInt().coerceIn(0, max)
        return try {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, targetIndex, 0)
            val verified = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            val verifiedPercent = ((verified * 100f) / max).roundToInt()
            ControlActionResult(true, "Media volume set to $verifiedPercent% ($verified/$max).")
        } catch (e: SecurityException) {
            ControlActionResult(false, "System blocked volume adjustment (Do Not Disturb policy active).")
        } catch (e: Exception) {
            ControlActionResult(false, e.localizedMessage ?: "Failed to adjust media volume.")
        }
    }

    fun canWriteSystemSettings(): Boolean =
        canWriteSystemSettingsOverride?.invoke() ?: Settings.System.canWrite(context)

    fun getScreenBrightnessPercent(): Int {
        val raw = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        }.getOrDefault(128)
        return ((raw * 100f) / 255f).roundToInt().coerceIn(0, 100)
    }

    fun setScreenBrightnessPercent(percent: Int): ControlActionResult {
        if (!canWriteSystemSettings()) {
            return ControlActionResult(
                success = false,
                message = "Modify System Settings permission is not granted. Open Settings to allow or adjust brightness manually.",
                requiresPermissionAction = true
            )
        }
        val clamped = percent.coerceIn(5, 100)
        val value = ((clamped / 100f) * 255f).roundToInt().coerceIn(1, 255)
        return try {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, value)
            val actual = getScreenBrightnessPercent()
            ControlActionResult(true, "Screen brightness set to $actual%.")
        } catch (e: Exception) {
            ControlActionResult(false, e.localizedMessage ?: "Unable to write brightness setting.")
        }
    }

    fun openWriteSettingsPermissionScreen(): ControlActionResult {
        val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startSafeActivity(intent, "Opened Modify System Settings screen.")
    }

    fun openWifiSettings(): ControlActionResult {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_WIFI)
        } else {
            Intent(Settings.ACTION_WIFI_SETTINGS)
        }.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

        val firstTry = startSafeActivity(intent, "Opened Wi-Fi settings.")
        if (firstTry.success) return firstTry

        val fallback = Intent(Settings.ACTION_WIFI_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startSafeActivity(fallback, "Opened Wi-Fi settings.")
    }

    fun openBluetoothSettings(): ControlActionResult {
        val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startSafeActivity(intent, "Opened Bluetooth settings.")
    }

    fun openDisplaySettings(): ControlActionResult {
        val intent = Intent(Settings.ACTION_DISPLAY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startSafeActivity(intent, "Opened Display & Brightness settings.")
    }

    fun openSystemSettings(): ControlActionResult {
        val intent = Intent(Settings.ACTION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startSafeActivity(intent, "Opened Android System Settings.")
    }

    fun openSystemCamera(): ControlActionResult {
        val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startSafeActivity(intent, "Opened Camera app.")
    }

    fun getInstalledLaunchableApps(): List<InstalledAppInfo> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(mainIntent, 0)
        }
        return resolveInfos
            .asSequence()
            .filter { it.activityInfo.packageName != context.packageName }
            .map {
                InstalledAppInfo(
                    appName = it.loadLabel(pm).toString(),
                    packageName = it.activityInfo.packageName
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.appName.lowercase() }
            .toList()
    }

    fun launchApp(query: String): ControlActionResult {
        val clean = query.trim()
        if (clean.isEmpty()) {
            return ControlActionResult(false, "No app name specified.")
        }
        val apps = getInstalledLaunchableApps()
        val match = apps.firstOrNull { it.appName.equals(clean, ignoreCase = true) }
            ?: apps.firstOrNull { it.packageName.equals(clean, ignoreCase = true) }
            ?: apps.firstOrNull { it.appName.contains(clean, ignoreCase = true) }

        if (match == null) {
            return ControlActionResult(false, "Could not find an installed launchable app matching \"$clean\".")
        }

        val launchIntent = context.packageManager.getLaunchIntentForPackage(match.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return ControlActionResult(false, "${match.appName} does not expose a launcher activity.")

        return startSafeActivity(launchIntent, "Launched ${match.appName}.")
    }

    open fun tryExecuteLocalCommand(rawText: String): ControlActionResult? {
        val text = rawText.trim().lowercase()
        return when {
            text.contains("battery") && (text.contains("status") || text.contains("level") || text.contains("check") || text.contains("how much")) -> {
                val b = getBatteryTelemetry()
                ControlActionResult(
                    true,
                    "Battery is at ${b.levelPercent}% (${b.statusLabel}, ${b.pluggedSource}, ${b.temperatureCelsius}°C)."
                )
            }
            text.contains("storage") && (text.contains("status") || text.contains("free") || text.contains("available") || text.contains("check")) -> {
                val d = getDeviceTelemetry()
                ControlActionResult(
                    true,
                    String.format(
                        "Available internal storage: %.1f GB free of %.1f GB total. Available RAM: %d MB / %d MB.",
                        d.availableStorageGb, d.totalStorageGb, d.availableRamMb, d.totalRamMb
                    )
                )
            }
            text == "what time is it" || text == "what is the time" || text == "current time" || text == "date and time" -> {
                ControlActionResult(true, "Current date and time: ${getCurrentDateTimeText()}.")
            }
            text.contains("wi-fi settings") || text.contains("wifi settings") || text == "open wifi" || text == "open wi-fi" -> {
                openWifiSettings()
            }
            text.contains("bluetooth settings") || text == "open bluetooth" -> {
                openBluetoothSettings()
            }
            text.contains("brightness settings") || text.contains("display settings") -> {
                openDisplaySettings()
            }
            text == "open settings" -> {
                openSystemSettings()
            }
            text == "open camera" -> {
                openSystemCamera()
            }
            text.startsWith("set volume to ") || text.startsWith("set media volume to ") -> {
                val num = Regex("\\d+").find(text)?.value?.toIntOrNull()
                if (num != null) setMediaVolumePercent(num)
                else ControlActionResult(false, "Specify a volume percentage from 0 to 100.")
            }
            text == "mute volume" || text == "mute media" -> {
                setMediaVolumePercent(0)
            }
            text == "max volume" || text == "maximum volume" -> {
                setMediaVolumePercent(100)
            }
            text.startsWith("set brightness to ") || text.startsWith("set screen brightness to ") -> {
                val num = Regex("\\d+").find(text)?.value?.toIntOrNull()
                if (num != null) setScreenBrightnessPercent(num)
                else ControlActionResult(false, "Specify a brightness percentage from 5 to 100.")
            }
            text.startsWith("open ") && text.length > 5 -> {
                val appTarget = rawText.trim().substring(5).trim()
                launchApp(appTarget)
            }
            text.startsWith("launch ") && text.length > 7 -> {
                val appTarget = rawText.trim().substring(7).trim()
                launchApp(appTarget)
            }
            else -> null
        }
    }

    private fun startSafeActivity(intent: Intent, successMsg: String): ControlActionResult {
        return try {
            context.startActivity(intent)
            ControlActionResult(true, successMsg)
        } catch (e: Exception) {
            ControlActionResult(false, "Unable to complete action: ${e.localizedMessage ?: "No handler found"}")
        }
    }
}
