package com.manglish.app.system.voice

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

enum class VoiceLanguage(
    val code: String,
    val label: String,
    val remoteFileName: String,
    val localFileName: String,
    val approxSizeMb: Int
) {
    MALAYALAM(
        code = "ml",
        label = "Malayalam",
        remoteFileName = "ta-te-kn-ml.tzf.gz",
        localFileName = "ta-te-kn-ml.tzf",
        approxSizeMb = 37
    ),
    ENGLISH(
        code = "en",
        label = "English",
        remoteFileName = "en-fa.tzf.gz",
        localFileName = "en-fa.tzf",
        approxSizeMb = 29
    );

    companion object {
        fun fromCode(code: String?): VoiceLanguage {
            return entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) } ?: MALAYALAM
        }
    }
}

sealed class ModelDownloadState {
    data object Idle : ModelDownloadState()
    data class Downloading(
        val language: VoiceLanguage,
        val progress: Float,
        val statusLabel: String
    ) : ModelDownloadState()
    data class Error(
        val language: VoiceLanguage,
        val message: String
    ) : ModelDownloadState()
}

object TinyAsrModelManager {

    const val MODEL_VERSION_DIR = "tinyasr/0.3.0"
    const val VAD_REMOTE_NAME = "silero_vad.onnx.gz"
    const val VAD_LOCAL_NAME = "silero_vad.onnx"
    private const val HF_BASE_URL =
        "https://huggingface.co/TelegramMessenger/TinyASR/resolve/0b8ad96c026b90e3d47e20fa2b3d7b0c87a68239/models/"
    private const val MAX_REDIRECTS = 6

    private val _downloadState = MutableStateFlow<ModelDownloadState>(ModelDownloadState.Idle)
    val downloadState: StateFlow<ModelDownloadState> = _downloadState.asStateFlow()

    fun resolveDownloadUrl(remoteFileName: String): String =
        HF_BASE_URL + remoteFileName.trimStart('/')

    fun modelDir(context: Context): File = File(context.applicationContext.filesDir, MODEL_VERSION_DIR)

    fun vadFile(context: Context): File = File(modelDir(context), VAD_LOCAL_NAME)

    fun modelFile(context: Context, language: VoiceLanguage): File =
        File(modelDir(context), language.localFileName)

    fun isVadReady(context: Context): Boolean {
        val f = vadFile(context)
        return f.exists() && f.length() > 100_000L
    }

    fun isReady(context: Context, language: VoiceLanguage): Boolean {
        val m = modelFile(context, language)
        return isVadReady(context) && m.exists() && m.length() > 1_000_000L
    }

    fun readyLanguages(context: Context): List<VoiceLanguage> =
        VoiceLanguage.entries.filter { isReady(context, it) }

    fun installedSizeBytes(context: Context): Long {
        val dir = modelDir(context)
        if (!dir.exists()) return 0L
        return dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") }?.sumOf { it.length() } ?: 0L
    }

    suspend fun downloadPack(context: Context, language: VoiceLanguage): Result<Unit> =
        withContext(Dispatchers.IO) {
            val appCtx = context.applicationContext
            val dir = modelDir(appCtx)
            if (!dir.exists() && !dir.mkdirs()) {
                val err = "Cannot create model directory"
                _downloadState.value = ModelDownloadState.Error(language, err)
                return@withContext Result.failure(IllegalStateException(err))
            }

            try {
                if (!isVadReady(appCtx)) {
                    _downloadState.value = ModelDownloadState.Downloading(language, 0.02f, "Downloading VAD...")
                    downloadAndGunzip(
                        remoteFileName = VAD_REMOTE_NAME,
                        targetFile = vadFile(appCtx),
                        onProgress = { p ->
                            _downloadState.value = ModelDownloadState.Downloading(
                                language = language,
                                progress = p * 0.08f,
                                statusLabel = "VAD ${(p * 100).toInt()}%"
                            )
                        },
                        onUnpacking = {
                            _downloadState.value = ModelDownloadState.Downloading(
                                language = language,
                                progress = 0.09f,
                                statusLabel = "Unpacking VAD..."
                            )
                        }
                    )
                }

                val target = modelFile(appCtx, language)
                _downloadState.value = ModelDownloadState.Downloading(
                    language = language,
                    progress = 0.10f,
                    statusLabel = "Downloading ${language.label}..."
                )
                downloadAndGunzip(
                    remoteFileName = language.remoteFileName,
                    targetFile = target,
                    onProgress = { p ->
                        val total = 0.10f + p * 0.80f
                        _downloadState.value = ModelDownloadState.Downloading(
                            language = language,
                            progress = total.coerceIn(0f, 0.90f),
                            statusLabel = "${language.label} ${(p * 100).toInt()}%"
                        )
                    },
                    onUnpacking = {
                        _downloadState.value = ModelDownloadState.Downloading(
                            language = language,
                            progress = 0.94f,
                            statusLabel = "Unpacking ${language.label}..."
                        )
                    }
                )

                _downloadState.value = ModelDownloadState.Idle
                Result.success(Unit)
            } catch (e: Exception) {
                val msg = e.localizedMessage?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
                _downloadState.value = ModelDownloadState.Error(language, msg)
                Result.failure(e)
            }
        }

    fun deletePack(context: Context, language: VoiceLanguage) {
        TinyAsrVoiceEngine.shared(context).releaseIfLoaded(language)
        runCatching { modelFile(context, language).delete() }
        // Remove VAD too if no language packs remain
        if (readyLanguages(context).isEmpty()) {
            runCatching { vadFile(context).delete() }
        }
    }

    fun deleteAll(context: Context) {
        TinyAsrVoiceEngine.shared(context).releaseModel()
        val dir = modelDir(context)
        if (dir.exists()) {
            dir.listFiles()?.forEach { runCatching { it.delete() } }
        }
    }

    private suspend fun downloadAndGunzip(
        remoteFileName: String,
        targetFile: File,
        onProgress: (Float) -> Unit,
        onUnpacking: () -> Unit
    ) {
        val gzTmp = File(targetFile.parentFile, "${targetFile.name}.gz.tmp")
        val unpackTmp = File(targetFile.parentFile, "${targetFile.name}.unpack.tmp")
        try {
            val urlStr = resolveDownloadUrl(remoteFileName)
            var connection = openWithRedirects(urlStr)
            try {
                val code = connection.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("Download failed (HTTP $code)")
                }
                val contentLen = connection.contentLengthLong
                BufferedInputStream(connection.inputStream, 32 * 1024).use { input ->
                    BufferedOutputStream(FileOutputStream(gzTmp), 32 * 1024).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var copied = 0L
                        var lastReportMs = 0L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            copied += read
                            val now = System.currentTimeMillis()
                            if (contentLen > 0 && now - lastReportMs >= 80L) {
                                lastReportMs = now
                                onProgress((copied.toFloat() / contentLen.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                        output.flush()
                    }
                }
            } finally {
                connection.disconnect()
            }

            currentCoroutineContext().ensureActive()
            onUnpacking()

            GZIPInputStream(BufferedInputStream(FileInputStream(gzTmp), 32 * 1024), 32 * 1024).use { gzIn ->
                BufferedOutputStream(FileOutputStream(unpackTmp), 32 * 1024).use { out ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = gzIn.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                    }
                    out.flush()
                }
            }

            if (unpackTmp.length() <= 0L) {
                throw IllegalStateException("Unpacked model is empty")
            }
            if (targetFile.exists() && !targetFile.delete()) {
                throw IllegalStateException("Could not replace existing model file")
            }
            if (!unpackTmp.renameTo(targetFile)) {
                unpackTmp.copyTo(targetFile, overwrite = true)
            }
        } finally {
            runCatching { gzTmp.delete() }
            runCatching { unpackTmp.delete() }
        }
    }

    private fun openWithRedirects(initialUrl: String): HttpURLConnection {
        var currentUrl = initialUrl
        repeat(MAX_REDIRECTS) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "Bubble-Android")
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_MOVED_PERM ||
                code == HttpURLConnection.HTTP_MOVED_TEMP ||
                code == HttpURLConnection.HTTP_SEE_OTHER ||
                code == 307 ||
                code == 308
            ) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("Redirect missing Location header (HTTP $code)")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many redirects downloading model")
    }
}
