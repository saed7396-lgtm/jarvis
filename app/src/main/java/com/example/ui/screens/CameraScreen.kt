package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.core.design.HudCrimsonError
import com.example.core.design.HudEmeraldOk
import com.example.core.design.HudObsidian
import com.example.core.design.HudPanelSurface
import com.example.ui.VisionResultState

@Composable
fun CameraScreen(
    capturedBitmap: Bitmap?,
    visionState: VisionResultState,
    isOnlineReady: Boolean,
    onCapturedBytes: (ByteArray, Int) -> Unit,
    onPickedUri: (android.content.Context, android.net.Uri) -> Unit,
    onClearImage: () -> Unit,
    onRunOcr: () -> Unit,
    onRunLabeling: () -> Unit,
    onRunOnlineVision: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var visionPrompt by remember { mutableStateOf("Describe what is in this image and identify key details.") }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .build()
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) {
            cameraError = "Camera permission denied. You can still select a photo using Android Photo Picker."
        } else {
            cameraError = null
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onPickedUri(context, uri)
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
            Text(
                text = "CAMERA INTELLIGENCE",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "On-device ML Kit OCR & labeling run locally. Online AI Vision uses Gemini.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Camera preview or captured bitmap
        item {
            Card(colors = CardDefaults.cardColors(containerColor = HudPanelSurface)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (capturedBitmap != null) {
                        Image(
                            bitmap = capturedBitmap.asImageBitmap(),
                            contentDescription = "Captured image for analysis",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(240.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onClearImage, modifier = Modifier.weight(1f)) {
                                Text("Retake / Live Preview")
                            }
                            OutlinedButton(
                                onClick = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Pick Photo")
                            }
                        }
                    } else if (hasCameraPermission) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(250.dp)
                                .clip(RoundedCornerShape(12.dp))
                        ) {
                            AndroidView(
                                factory = { ctx ->
                                    PreviewView(ctx).apply {
                                        scaleType = PreviewView.ScaleType.FILL_CENTER
                                    }
                                },
                                update = { previewView ->
                                    val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
                                    cameraProviderFuture.addListener({
                                        try {
                                            val provider = cameraProviderFuture.get()
                                            val preview = Preview.Builder().build().also {
                                                it.surfaceProvider = previewView.surfaceProvider
                                            }
                                            provider.unbindAll()
                                            provider.bindToLifecycle(
                                                lifecycleOwner,
                                                CameraSelector.DEFAULT_BACK_CAMERA,
                                                preview,
                                                imageCapture
                                            )
                                        } catch (e: Exception) {
                                            Log.e("CameraScreen", "CameraX bind failed", e)
                                            cameraError = "Camera unavailable: ${e.localizedMessage ?: "No back camera"}"
                                        }
                                    }, ContextCompat.getMainExecutor(context))
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        DisposableEffect(lifecycleOwner) {
                            onDispose {
                                runCatching {
                                    ProcessCameraProvider.getInstance(context).get().unbindAll()
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    imageCapture.takePicture(
                                        ContextCompat.getMainExecutor(context),
                                        object : ImageCapture.OnImageCapturedCallback() {
                                            override fun onCaptureSuccess(image: ImageProxy) {
                                                val bytes = extractJpegBytes(image)
                                                val rotation = image.imageInfo.rotationDegrees
                                                image.close()
                                                if (bytes != null) {
                                                    cameraError = null
                                                    onCapturedBytes(bytes, rotation)
                                                } else {
                                                    cameraError = "Failed to extract captured frame."
                                                }
                                            }

                                            override fun onError(exception: ImageCaptureException) {
                                                cameraError = exception.localizedMessage ?: "Capture failed."
                                            }
                                        }
                                    )
                                },
                                modifier = Modifier.weight(1f).height(48.dp).testTag("camera_capture_button")
                            ) {
                                Icon(Icons.Filled.CameraAlt, contentDescription = stringResource(R.string.cd_capture_image))
                                Spacer(Modifier.width(6.dp))
                                Text("Capture")
                            }
                            OutlinedButton(
                                onClick = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Filled.PhotoLibrary, contentDescription = "Pick photo")
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Camera permission is required for live capture.",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                                    modifier = Modifier.testTag("grant_camera_permission_button")
                                ) {
                                    Text("Grant Camera")
                                }
                                OutlinedButton(
                                    onClick = {
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                                ) {
                                    Text("Photo Picker")
                                }
                            }
                        }
                    }

                    cameraError?.let {
                        Text(it, color = HudCrimsonError, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        // Analysis actions (distinct On-Device vs Online AI)
        item {
            Card(colors = CardDefaults.cardColors(containerColor = HudPanelSurface)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Analysis Mode", style = MaterialTheme.typography.titleMedium)

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = onRunOcr,
                            enabled = capturedBitmap != null && visionState !is VisionResultState.Loading,
                            modifier = Modifier.weight(1f).height(48.dp).testTag("btn_ocr_on_device")
                        ) {
                            Icon(Icons.Filled.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("On-Device OCR")
                        }
                        FilledTonalButton(
                            onClick = onRunLabeling,
                            enabled = capturedBitmap != null && visionState !is VisionResultState.Loading,
                            modifier = Modifier.weight(1f).height(48.dp).testTag("btn_label_on_device")
                        ) {
                            Icon(Icons.Filled.ImageSearch, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("On-Device Labels")
                        }
                    }

                    OutlinedTextField(
                        value = visionPrompt,
                        onValueChange = { visionPrompt = it },
                        label = { Text("Online Gemini Vision Prompt") },
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = { onRunOnlineVision(visionPrompt) },
                        enabled = capturedBitmap != null && visionState !is VisionResultState.Loading,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("btn_vision_online")
                    ) {
                        Icon(Icons.Filled.Psychology, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (isOnlineReady) "Analyze with Online AI (Gemini)"
                            else "Analyze with Online AI (Requires Internet)"
                        )
                    }
                }
            }
        }

        // Vision Output Card
        item {
            when (visionState) {
                is VisionResultState.Idle -> Unit
                is VisionResultState.Loading -> {
                    Card(colors = CardDefaults.cardColors(containerColor = HudPanelSurface)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(12.dp))
                            Text("Running ${visionState.modeLabel}...")
                        }
                    }
                }
                is VisionResultState.OcrSuccess -> {
                    VisionOutputCard("On-Device OCR Result", HudEmeraldOk, visionState.text)
                }
                is VisionResultState.LabelsSuccess -> {
                    val formatted = if (visionState.labels.isEmpty()) {
                        "No confident labels detected by on-device model."
                    } else {
                        visionState.labels.joinToString("\n") {
                            "• ${it.text} (${(it.confidence * 100).toInt()}%)"
                        }
                    }
                    VisionOutputCard("On-Device Image Recognition", HudEmeraldOk, formatted)
                }
                is VisionResultState.OnlineAiSuccess -> {
                    VisionOutputCard("Online AI Vision (Gemini)", MaterialTheme.colorScheme.primary, visionState.description)
                }
                is VisionResultState.Error -> {
                    VisionOutputCard("${visionState.modeLabel} Error", HudCrimsonError, visionState.message)
                }
            }
        }
    }
}

@Composable
private fun VisionOutputCard(
    title: String,
    accent: androidx.compose.ui.graphics.Color,
    body: String
) {
    Card(colors = CardDefaults.cardColors(containerColor = HudPanelSurface)) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = accent, fontWeight = FontWeight.Bold)
            Text(body, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

private fun extractJpegBytes(image: ImageProxy): ByteArray? {
    val buffer = image.planes.firstOrNull()?.buffer ?: return null
    val bytes = ByteArray(buffer.remaining())
    buffer.get(bytes)
    return bytes
}
