package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.JarvisContainer
import com.example.camera.CameraIntelligenceEngine
import com.example.camera.ImageLabelItem
import com.example.core.diagnostics.DiagnosticCategory
import com.example.core.diagnostics.DiagnosticsTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface VisionResultState {
    data object Idle : VisionResultState
    data class Loading(val modeLabel: String) : VisionResultState
    data class OcrSuccess(val text: String) : VisionResultState
    data class LabelsSuccess(val labels: List<ImageLabelItem>) : VisionResultState
    data class OnlineAiSuccess(val description: String) : VisionResultState
    data class Error(val modeLabel: String, val message: String) : VisionResultState
}

class CameraViewModel(
    private val engine: CameraIntelligenceEngine,
    private val diagnostics: DiagnosticsTracker? = null
) : ViewModel() {

    private val _capturedBitmap = MutableStateFlow<Bitmap?>(null)
    val capturedBitmap: StateFlow<Bitmap?> = _capturedBitmap.asStateFlow()

    private val _visionState = MutableStateFlow<VisionResultState>(VisionResultState.Idle)
    val visionState: StateFlow<VisionResultState> = _visionState.asStateFlow()

    fun setCapturedImage(bitmap: Bitmap) {
        _capturedBitmap.value = bitmap
        _visionState.value = VisionResultState.Idle
    }

    fun processCapturedBytes(bytes: ByteArray, rotationDegrees: Int) {
        viewModelScope.launch {
            _visionState.value = VisionResultState.Loading("Decoding Captured Frame")
            val result = withContext(Dispatchers.IO) {
                decodeAndRotateSafely(bytes, rotationDegrees)
            }
            result.fold(
                onSuccess = { bmp ->
                    _capturedBitmap.value = bmp
                    _visionState.value = VisionResultState.Idle
                },
                onFailure = { err ->
                    val msg = err.localizedMessage ?: "Failed to decode camera frame."
                    diagnostics?.recordError(DiagnosticCategory.CAMERA, "Camera Decode Failed", msg, err)
                    _visionState.value = VisionResultState.Error("Camera Capture", msg)
                }
            )
        }
    }

    fun loadPickedUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            _visionState.value = VisionResultState.Loading("Loading Selected Photo")
            val appCtx = context.applicationContext
            val result = withContext(Dispatchers.IO) {
                try {
                    val bytes = appCtx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: return@withContext Result.failure(IllegalStateException("Unable to read selected photo."))
                    decodeAndRotateSafely(bytes, 0)
                } catch (e: OutOfMemoryError) {
                    Result.failure(IllegalStateException("Selected photo is too large to decode into memory.", e))
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
            result.fold(
                onSuccess = { bmp ->
                    _capturedBitmap.value = bmp
                    _visionState.value = VisionResultState.Idle
                },
                onFailure = { err ->
                    val msg = err.localizedMessage ?: "Failed to load selected photo."
                    diagnostics?.recordError(DiagnosticCategory.CAMERA, "Photo Picker Decode Failed", msg, err)
                    _visionState.value = VisionResultState.Error("Photo Picker", msg)
                }
            )
        }
    }

    fun clearCapturedImage() {
        _capturedBitmap.value = null
        _visionState.value = VisionResultState.Idle
    }

    fun runOnDeviceOcr() {
        val bitmap = _capturedBitmap.value ?: return
        viewModelScope.launch {
            _visionState.value = VisionResultState.Loading("On-Device OCR (ML Kit)")
            val res = engine.recognizeTextOnDevice(bitmap)
            _visionState.value = res.fold(
                onSuccess = { VisionResultState.OcrSuccess(it) },
                onFailure = {
                    VisionResultState.Error(
                        "On-Device OCR (ML Kit)",
                        it.localizedMessage ?: "OCR failed."
                    )
                }
            )
        }
    }

    fun runOnDeviceLabeling() {
        val bitmap = _capturedBitmap.value ?: return
        viewModelScope.launch {
            _visionState.value = VisionResultState.Loading("On-Device Image Recognition (ML Kit)")
            val res = engine.labelImageOnDevice(bitmap)
            _visionState.value = res.fold(
                onSuccess = { VisionResultState.LabelsSuccess(it) },
                onFailure = {
                    VisionResultState.Error(
                        "On-Device Image Recognition (ML Kit)",
                        it.localizedMessage ?: "Image labeling failed."
                    )
                }
            )
        }
    }

    fun runOnlineVisionAnalysis(prompt: String) {
        val bitmap = _capturedBitmap.value ?: return
        viewModelScope.launch {
            _visionState.value = VisionResultState.Loading("Online AI Vision (Gemini)")
            val res = engine.analyzeImageOnline(bitmap, prompt)
            _visionState.value = res.fold(
                onSuccess = { VisionResultState.OnlineAiSuccess(it) },
                onFailure = {
                    VisionResultState.Error(
                        "Online AI Vision (Gemini)",
                        it.localizedMessage ?: "Online vision analysis failed."
                    )
                }
            )
        }
    }

    private fun decodeAndRotateSafely(bytes: ByteArray, rotationDegrees: Int): Result<Bitmap> {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            // Preserve full resolution up to GPU texture limit (3072px), subsample larger sensors safely
            var sampleSize = 1
            while (maxDim / sampleSize > 3072) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                ?: return Result.failure(IllegalStateException("Image data could not be decoded."))

            if (rotationDegrees == 0) {
                return Result.success(decoded)
            }
            val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
            val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (rotated !== decoded && !decoded.isRecycled) {
                decoded.recycle()
            }
            Result.success(rotated)
        } catch (e: OutOfMemoryError) {
            Result.failure(IllegalStateException("Not enough RAM to decode full-resolution photo.", e))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun onCleared() {
        _capturedBitmap.value = null
        super.onCleared()
    }

    class Factory(private val container: JarvisContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CameraViewModel(
                engine = container.cameraIntelligenceEngine,
                diagnostics = container.diagnostics
            ) as T
        }
    }
}
