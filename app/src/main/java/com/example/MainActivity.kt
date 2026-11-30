package com.example

import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import com.example.core.appcheck.configureAppCheck
import com.example.ui.CameraViewModel
import com.example.ui.JarvisAppRoot
import com.example.ui.JarvisViewModel

class MainActivity : ComponentActivity() {

    private lateinit var container: JarvisContainer
    private lateinit var jarvisViewModel: JarvisViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI, ViewModel, or Firebase call.
        configureAppCheck(this, intent)

        // STEP 2: Enable edge-to-edge display respecting display cutouts & system bars.
        enableEdgeToEdge()

        // Show the real system wallpaper through the translucent JARVIS window.
        window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            window.attributes = window.attributes.apply {
                setWallpaperTouchEventsEnabled(false)
            }
        }
        window.setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
        window.decorView.setBackgroundColor(AndroidColor.TRANSPARENT)

        // Use Android native blur-behind when the device currently supports it.
        // The translucent blue HUD remains visible when system blur is disabled.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            windowManager.isCrossWindowBlurEnabled
        ) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.apply {
                blurBehindRadius = 28
            }
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
        }

        container = JarvisContainer(applicationContext)
        jarvisViewModel = ViewModelProvider(
            this,
            JarvisViewModel.Factory(container)
        )[JarvisViewModel::class.java]
        val cameraViewModel = ViewModelProvider(
            this,
            CameraViewModel.Factory(container)
        )[CameraViewModel::class.java]

        setContent {
            JarvisAppRoot(
                jarvisViewModel = jarvisViewModel,
                cameraViewModel = cameraViewModel,
                canWriteBrightnessProvider = { Settings.System.canWrite(this) }
            )
        }
    }

    override fun onStart() {
        super.onStart()
        if (::jarvisViewModel.isInitialized) {
            jarvisViewModel.setAppForeground(true)
        }
    }

    override fun onStop() {
        if (::jarvisViewModel.isInitialized) {
            jarvisViewModel.setAppForeground(false)
        }
        super.onStop()
    }

    override fun onDestroy() {
        if (isFinishing) {
            container.release()
        }
        super.onDestroy()
    }
}