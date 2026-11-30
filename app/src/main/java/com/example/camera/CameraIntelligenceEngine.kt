package com.example.camera

import android.graphics.Bitmap
import com.example.ai.OnlineGeminiEngine
import com.example.core.diagnostics.DiagnosticCategory
import com.example.core.diagnostics.DiagnosticsTracker
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class ImageLabelItem(
    val text: String,
    val confidence: Float
)

class CameraIntelligenceEngine(
    private val onlineGeminiEngine: OnlineGeminiEngine,
    private val diagnostics: DiagnosticsTracker? = null
) {
    suspend fun recognizeTextOnDevice(bitmap: Bitmap): Result<String> {
        if (bitmap.isRecycled) {
            return Result.failure(IllegalStateException("Captured image is no longer available."))
        }
        return try {
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val inputImage = InputImage.fromBitmap(bitmap, 0)
            val resultText = suspendCancellableCoroutine<String> { cont ->
                recognizer.process(inputImage)
                    .addOnSuccessListener { visionText ->
                        cont.resume(visionText.text.trim())
                    }
                    .addOnFailureListener { exc ->
                        cont.resumeWithException(exc)
                    }
            }
            if (resultText.isBlank()) {
                Result.success("On-device OCR found no readable text in this image.")
            } else {
                Result.success(resultText)
            }
        } catch (e: Throwable) {
            val msg = e.localizedMessage ?: "On-device OCR failed."
            diagnostics?.recordError(DiagnosticCategory.CAMERA, "On-Device OCR Failed", msg, e)
            Result.failure(if (e is Exception) e else IllegalStateException(msg, e))
        }
    }

    suspend fun labelImageOnDevice(bitmap: Bitmap): Result<List<ImageLabelItem>> {
        if (bitmap.isRecycled) {
            return Result.failure(IllegalStateException("Captured image is no longer available."))
        }
        return try {
            val labeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
            val inputImage = InputImage.fromBitmap(bitmap, 0)
            val labels = suspendCancellableCoroutine<List<ImageLabelItem>> { cont ->
                labeler.process(inputImage)
                    .addOnSuccessListener { results ->
                        cont.resume(
                            results.map { ImageLabelItem(it.text, it.confidence) }
                        )
                    }
                    .addOnFailureListener { exc ->
                        cont.resumeWithException(exc)
                    }
            }
            Result.success(labels)
        } catch (e: Throwable) {
            val msg = e.localizedMessage ?: "On-device image labeling failed."
            diagnostics?.recordError(DiagnosticCategory.CAMERA, "On-Device Labeling Failed", msg, e)
            Result.failure(if (e is Exception) e else IllegalStateException(msg, e))
        }
    }

    suspend fun analyzeImageOnline(bitmap: Bitmap, prompt: String): Result<String> {
        if (bitmap.isRecycled) {
            return Result.failure(IllegalStateException("Captured image is no longer available."))
        }
        return try {
            val description = onlineGeminiEngine.analyzeImage(
                bitmap = bitmap,
                prompt = prompt.ifBlank { "Describe what you see clearly and concisely." }
            )
            Result.success(description)
        } catch (e: Throwable) {
            val msg = e.localizedMessage ?: "Online vision analysis failed."
            diagnostics?.recordError(DiagnosticCategory.CAMERA, "Online Vision Failed", msg, e)
            Result.failure(if (e is Exception) e else IllegalStateException(msg, e))
        }
    }
}
