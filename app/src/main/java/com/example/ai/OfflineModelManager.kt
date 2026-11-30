package com.example.ai

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.core.diagnostics.DiagnosticCategory
import com.example.core.diagnostics.DiagnosticsTracker
import com.example.data.local.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

sealed interface ModelDownloadState {
    data object Idle : ModelDownloadState
    data class Downloading(
        val label: String,
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val progress: Float?
    ) : ModelDownloadState
    data class Extracting(val label: String) : ModelDownloadState
    data class Completed(val message: String) : ModelDownloadState
    data class Error(val message: String) : ModelDownloadState
}

class OfflineModelManager(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val diagnostics: DiagnosticsTracker? = null
) {
    companion object {
        const val VOSK_SMALL_EN_URL = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"
        const val VOSK_APPROX_SIZE_LABEL = "~40 MB ZIP (128 MB extracted)"
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    private val modelsRoot: File
        get() = File(context.filesDir, "models").apply { mkdirs() }

    private val _llmDownloadState = MutableStateFlow<ModelDownloadState>(ModelDownloadState.Idle)
    val llmDownloadState: StateFlow<ModelDownloadState> = _llmDownloadState.asStateFlow()

    private val _wakeWordDownloadState = MutableStateFlow<ModelDownloadState>(ModelDownloadState.Idle)
    val wakeWordDownloadState: StateFlow<ModelDownloadState> = _wakeWordDownloadState.asStateFlow()

    private var activeLlmJob: Job? = null
    private var activeWakeWordJob: Job? = null

    fun isValidVoskModelDir(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        val dir = File(path)
        if (!dir.exists() || !dir.isDirectory) return false
        val hasAcoustic = File(dir, "am/final.mdl").exists()
        val hasConf = File(dir, "conf/mfcc.conf").exists() || File(dir, "conf/model.conf").exists()
        return hasAcoustic && hasConf
    }

    fun getFileSizeFormatted(path: String?): String {
        if (path.isNullOrBlank()) return "Not installed"
        val file = File(path)
        if (!file.exists()) return "Missing"
        val bytes = if (file.isDirectory) dirSize(file) else file.length()
        return formatBytes(bytes)
    }

    private fun dirSize(dir: File): Long {
        var total = 0L
        dir.listFiles()?.forEach { child ->
            total += if (child.isDirectory) dirSize(child) else child.length()
        }
        return total
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) String.format("%.1f MB", mb) else String.format("%.0f KB", bytes / 1024.0)
    }

    fun cancelLlmDownload() {
        activeLlmJob?.cancel()
        activeLlmJob = null
    }

    fun cancelWakeWordDownload() {
        activeWakeWordJob?.cancel()
        activeWakeWordJob = null
    }

    suspend fun importLocalLlmModel(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        activeLlmJob = currentCoroutineContext()[Job]
        try {
            val fileName = queryDisplayName(uri) ?: "local_llm.task"
            if (!fileName.endsWith(".task", ignoreCase = true) && !fileName.endsWith(".bin", ignoreCase = true)) {
                val err = "Unsupported model file '$fileName'. Select a MediaPipe .task or .bin LLM model."
                _llmDownloadState.value = ModelDownloadState.Error(err)
                return@withContext Result.failure(IllegalArgumentException(err))
            }
            val destFile = File(modelsRoot, "offline_llm_$fileName")
            val partFile = File(modelsRoot, "offline_llm_$fileName.part")
            _llmDownloadState.value = ModelDownloadState.Downloading(fileName, 0L, -1L, null)

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(partFile).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var copied = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        copied += read
                        _llmDownloadState.value = ModelDownloadState.Downloading(fileName, copied, -1L, null)
                    }
                }
            } ?: return@withContext Result.failure(IllegalStateException("Unable to open selected model file."))

            if (partFile.length() < 1024L) {
                partFile.delete()
                val err = "Selected model file is too small or empty."
                _llmDownloadState.value = ModelDownloadState.Error(err)
                return@withContext Result.failure(IllegalStateException(err))
            }

            if (destFile.exists()) destFile.delete()
            if (!partFile.renameTo(destFile)) {
                partFile.copyTo(destFile, overwrite = true)
                partFile.delete()
            }

            // Never mark verified merely from existence — requires explicit runtime verification.
            settingsRepository.setOfflineLlmModel(destFile.absolutePath, fileName, verified = false)
            _llmDownloadState.value = ModelDownloadState.Completed(
                "Imported $fileName (${formatBytes(destFile.length())}). Tap Verify Model to initialize and test."
            )
            Result.success(destFile.absolutePath)
        } catch (e: CancellationException) {
            _llmDownloadState.value = ModelDownloadState.Error("Model import cancelled.")
            throw e
        } catch (e: Exception) {
            val msg = e.localizedMessage ?: "Failed to import model."
            diagnostics?.recordError(DiagnosticCategory.OFFLINE_MODEL, "Offline Model Import Failed", msg, e)
            _llmDownloadState.value = ModelDownloadState.Error(msg)
            Result.failure(e)
        } finally {
            activeLlmJob = null
        }
    }

    suspend fun downloadLlmModelFromUrl(url: String): Result<String> = withContext(Dispatchers.IO) {
        activeLlmJob = currentCoroutineContext()[Job]
        if (!url.startsWith("https://", ignoreCase = true)) {
            val err = "Model URL must use HTTPS."
            _llmDownloadState.value = ModelDownloadState.Error(err)
            return@withContext Result.failure(IllegalArgumentException(err))
        }
        val fileName = url.substringAfterLast('/').substringBefore('?').ifBlank { "offline_llm.task" }
        val tempFile = File(modelsRoot, "$fileName.part")
        val finalFile = File(modelsRoot, "offline_llm_$fileName")

        try {
            downloadFileWithProgress(url, tempFile, fileName) { bytes, total, progress ->
                _llmDownloadState.value = ModelDownloadState.Downloading(fileName, bytes, total, progress)
            }
            if (tempFile.length() < 1024L) {
                throw IllegalStateException("Downloaded file is empty or too small to be a valid LLM model.")
            }
            if (finalFile.exists()) finalFile.delete()
            if (!tempFile.renameTo(finalFile)) {
                tempFile.copyTo(finalFile, overwrite = true)
                tempFile.delete()
            }
            settingsRepository.setOfflineLlmModel(finalFile.absolutePath, fileName, verified = false)
            _llmDownloadState.value = ModelDownloadState.Completed(
                "Downloaded $fileName (${formatBytes(finalFile.length())}). Tap Verify Model to initialize and test."
            )
            Result.success(finalFile.absolutePath)
        } catch (e: CancellationException) {
            tempFile.delete()
            _llmDownloadState.value = ModelDownloadState.Error("Download cancelled.")
            throw e
        } catch (e: Exception) {
            tempFile.delete()
            val msg = e.localizedMessage ?: "Download failed."
            diagnostics?.recordError(DiagnosticCategory.OFFLINE_MODEL, "Offline Model Download Failed", msg, e)
            _llmDownloadState.value = ModelDownloadState.Error(msg)
            Result.failure(e)
        } finally {
            activeLlmJob = null
        }
    }

    suspend fun deleteOfflineLlmModel(currentPath: String?) = withContext(Dispatchers.IO) {
        cancelLlmDownload()
        currentPath?.let { File(it).delete() }
        settingsRepository.setOfflineLlmModel(null, null, verified = false)
        _llmDownloadState.value = ModelDownloadState.Idle
    }

    suspend fun downloadAndInstallVoskWakeWordModel(): Result<String> = withContext(Dispatchers.IO) {
        activeWakeWordJob = currentCoroutineContext()[Job]
        val zipFile = File(modelsRoot, "vosk-model-small-en-us.zip.part")
        val targetDir = File(modelsRoot, "vosk-en-us")
        try {
            downloadFileWithProgress(
                VOSK_SMALL_EN_URL,
                zipFile,
                "Vosk English Acoustic Model"
            ) { bytes, total, progress ->
                _wakeWordDownloadState.value = ModelDownloadState.Downloading(
                    "Vosk English Acoustic Model",
                    bytes,
                    total,
                    progress
                )
            }

            _wakeWordDownloadState.value = ModelDownloadState.Extracting("Extracting acoustic model...")
            if (targetDir.exists()) targetDir.deleteRecursively()
            targetDir.mkdirs()

            extractZipStrippingTopDir(zipFile, targetDir)
            zipFile.delete()

            if (!isValidVoskModelDir(targetDir.absolutePath)) {
                targetDir.deleteRecursively()
                throw IllegalStateException("Extracted acoustic model is incomplete or missing required files (am/final.mdl, conf/mfcc.conf).")
            }

            settingsRepository.setWakeWordModelPath(targetDir.absolutePath)
            _wakeWordDownloadState.value = ModelDownloadState.Completed(
                "Wake-word acoustic model installed (${getFileSizeFormatted(targetDir.absolutePath)})."
            )
            Result.success(targetDir.absolutePath)
        } catch (e: CancellationException) {
            zipFile.delete()
            _wakeWordDownloadState.value = ModelDownloadState.Error("Acoustic model download cancelled.")
            throw e
        } catch (e: Exception) {
            zipFile.delete()
            val msg = e.localizedMessage ?: "Failed to install wake-word model."
            diagnostics?.recordError(DiagnosticCategory.WAKE_WORD, "Wake-Word Model Install Failed", msg, e)
            _wakeWordDownloadState.value = ModelDownloadState.Error(msg)
            Result.failure(e)
        } finally {
            activeWakeWordJob = null
        }
    }

    suspend fun deleteVoskModel(currentPath: String?) = withContext(Dispatchers.IO) {
        cancelWakeWordDownload()
        currentPath?.let { File(it).deleteRecursively() }
        File(modelsRoot, "vosk-en-us").deleteRecursively()
        settingsRepository.setWakeWordEnabled(false)
        settingsRepository.setWakeWordModelPath(null)
        _wakeWordDownloadState.value = ModelDownloadState.Idle
    }

    private suspend fun downloadFileWithProgress(
        url: String,
        destination: File,
        label: String,
        onProgress: (Long, Long, Float?) -> Unit
    ) {
        val request = Request.Builder().url(url).build()
        val call = client.newCall(request)
        call.execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code} downloading $label")
            }
            val body = response.body ?: throw IllegalStateException("Empty response body for $label")
            val total = body.contentLength()
            body.byteStream().use { input ->
                FileOutputStream(destination).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var downloaded = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val progress = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
                        onProgress(downloaded, total, progress)
                    }
                }
            }
        }
    }

    private fun extractZipStrippingTopDir(zipFile: File, targetDir: File) {
        val canonicalTarget = targetDir.canonicalPath + File.separator
        ZipInputStream(BufferedInputStream(zipFile.inputStream())).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val relativePath = entry.name.substringAfter('/', entry.name)
                if (relativePath.isNotBlank()) {
                    val outFile = File(targetDir, relativePath)
                    if (!outFile.canonicalPath.startsWith(canonicalTarget)) {
                        throw SecurityException("Invalid zip entry path: ${entry.name}")
                    }
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { fos ->
                            zis.copyTo(fos)
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
        }
    }
}
