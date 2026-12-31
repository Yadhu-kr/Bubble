package com.manglish.app.system.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import io.github.cayde6.tinyasr.Model
import io.github.cayde6.tinyasr.RecognitionEvent
import io.github.cayde6.tinyasr.Word
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

sealed class VoiceDictationState {
    data object Idle : VoiceDictationState()
    data class Loading(val language: VoiceLanguage) : VoiceDictationState()
    data class Listening(
        val language: VoiceLanguage,
        val committedText: String,
        val partialText: String,
        val level: Float
    ) : VoiceDictationState() {
        val combinedText: String
            get() = VoiceTranscriptAccumulator.combine(committedText, partialText)
    }
    data object Finalizing : VoiceDictationState()
    data class Error(val message: String) : VoiceDictationState()
}

object VoiceTranscriptAccumulator {

    fun combine(committed: String, partial: String): String {
        val c = committed.trim()
        val p = partial.trim()
        return when {
            c.isEmpty() -> p
            p.isEmpty() -> c
            else -> "$c $p"
        }.replace(Regex("""[ \t]{2,}"""), " ").trim()
    }

    fun pcm16ToFloatNormalized(shorts: ShortArray, count: Int): FloatArray {
        val n = count.coerceIn(0, shorts.size)
        val out = FloatArray(n)
        for (i in 0 until n) {
            out[i] = (shorts[i] / 32768f).coerceIn(-1f, 1f)
        }
        return out
    }

    fun computeRmsLevel(samples: FloatArray): Float {
        if (samples.isEmpty()) return 0f
        var sumSq = 0.0
        for (s in samples) {
            val v = s.toDouble()
            sumSq += v * v
        }
        val rms = sqrt(sumSq / samples.size).toFloat()
        return (rms * 4.5f).coerceIn(0f, 1f)
    }
}

class TinyAsrVoiceEngine private constructor(private val appContext: Context) {

    companion object {
        private const val SAMPLE_RATE_HZ = 16_000
        private const val CHUNK_SAMPLES = 3_200 // 200 ms at 16 kHz

        @Volatile
        private var instance: TinyAsrVoiceEngine? = null

        fun shared(context: Context): TinyAsrVoiceEngine {
            return instance ?: synchronized(this) {
                instance ?: TinyAsrVoiceEngine(context.applicationContext).also { instance = it }
            }
        }
    }

    private val modelLock = Any()
    private var cachedModel: Model? = null
    private var loadedLanguage: VoiceLanguage? = null

    private val isRecording = AtomicBoolean(false)
    private val isCancelled = AtomicBoolean(false)
    private var activeJob: Job? = null

    private val _state = MutableStateFlow<VoiceDictationState>(VoiceDictationState.Idle)
    val state: StateFlow<VoiceDictationState> = _state.asStateFlow()

    val isActive: Boolean
        get() = _state.value is VoiceDictationState.Loading ||
            _state.value is VoiceDictationState.Listening ||
            _state.value is VoiceDictationState.Finalizing

    fun hasRecordPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    fun startListening(
        language: VoiceLanguage,
        scope: CoroutineScope,
        onFinalTranscript: (String) -> Unit,
        onLiveTranscript: (String) -> Unit = {},
        onLevel: (Float) -> Unit = {},
        onFinished: () -> Unit = {}
    ) {
        if (!hasRecordPermission()) {
            _state.value = VoiceDictationState.Error("Microphone permission required")
            onFinished()
            return
        }
        if (!TinyAsrModelManager.isReady(appContext, language)) {
            _state.value = VoiceDictationState.Error("${language.label} model not downloaded")
            onFinished()
            return
        }

        // Cancel any previous session cleanly before starting a new one
        if (activeJob?.isActive == true) {
            cancelListening()
        }

        isCancelled.set(false)
        isRecording.set(true)
        _state.value = VoiceDictationState.Loading(language)

        activeJob = scope.launch(Dispatchers.IO) {
            var recorder: AudioRecord? = null
            var committed = ""
            var partial = ""

            fun applyEvents(events: List<RecognitionEvent>) {
                for (event in events) {
                    when (event) {
                        is RecognitionEvent.Commit -> {
                            val chunk = Word.render(event.words).trim()
                            if (chunk.isNotEmpty()) {
                                committed = VoiceTranscriptAccumulator.combine(committed, chunk)
                            }
                            partial = ""
                        }
                        is RecognitionEvent.Replace -> {
                            committed = Word.render(event.words).trim()
                            partial = ""
                        }
                        is RecognitionEvent.Partial -> {
                            val combinedPartial = Word.render(event.open + event.tail).trim()
                            partial = combinedPartial
                        }
                        is RecognitionEvent.EndOfUtterance,
                        is RecognitionEvent.Unknown -> Unit
                    }
                }
            }

            try {
                val model = loadOrReuseModel(language)
                if (isCancelled.get() || !isRecording.get()) {
                    _state.value = VoiceDictationState.Idle
                    withContext(Dispatchers.Main) { onFinished() }
                    return@launch
                }

                val minBufBytes = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE_HZ,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(CHUNK_SAMPLES * 4)

                recorder = createAudioRecord(minBufBytes * 2)
                if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
                    throw IllegalStateException("Microphone unavailable")
                }

                val shortBuf = ShortArray(CHUNK_SAMPLES)
                recorder.startRecording()
                _state.value = VoiceDictationState.Listening(language, "", "", 0f)

                model.makeStreamingRecognizer(language = language.code).use { stream ->
                    while (isRecording.get() && !isCancelled.get()) {
                        val read = recorder.read(shortBuf, 0, shortBuf.size)
                        if (read > 0) {
                            val pcm = VoiceTranscriptAccumulator.pcm16ToFloatNormalized(shortBuf, read)
                            val level = VoiceTranscriptAccumulator.computeRmsLevel(pcm)
                            applyEvents(stream.push(pcm))
                            val live = VoiceTranscriptAccumulator.combine(committed, partial)
                            _state.value = VoiceDictationState.Listening(
                                language = language,
                                committedText = committed,
                                partialText = partial,
                                level = level
                            )
                            withContext(Dispatchers.Main) {
                                if (!isCancelled.get()) {
                                    onLevel(level)
                                    if (live.isNotEmpty()) onLiveTranscript(live)
                                }
                            }
                        } else if (read < 0) {
                            break
                        }
                    }

                    runCatching { recorder.stop() }

                    if (!isCancelled.get()) {
                        _state.value = VoiceDictationState.Finalizing
                        applyEvents(stream.finish())
                    }
                }

                val finalResult = VoiceTranscriptAccumulator.combine(committed, partial)
                _state.value = VoiceDictationState.Idle

                if (!isCancelled.get()) {
                    withContext(Dispatchers.Main) {
                        if (finalResult.isNotBlank()) {
                            onFinalTranscript(finalResult)
                        }
                        onFinished()
                    }
                } else {
                    withContext(Dispatchers.Main) { onFinished() }
                }
            } catch (e: Exception) {
                val msg = e.localizedMessage?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
                _state.value = if (isCancelled.get()) VoiceDictationState.Idle else VoiceDictationState.Error(msg)
                withContext(Dispatchers.Main) { onFinished() }
            } finally {
                isRecording.set(false)
                runCatching { recorder?.stop() }
                runCatching { recorder?.release() }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(bufferSizeBytes: Int): AudioRecord? {
        val sources = listOf(MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC)
        for (source in sources) {
            val candidate = try {
                AudioRecord(
                    source,
                    SAMPLE_RATE_HZ,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSizeBytes
                )
            } catch (_: Exception) {
                null
            }
            if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
                return candidate
            }
            runCatching { candidate?.release() }
        }
        return null
    }

    private fun loadOrReuseModel(language: VoiceLanguage): Model = synchronized(modelLock) {
        val existing = cachedModel
        if (existing != null && loadedLanguage == language) {
            return existing
        }
        runCatching { existing?.close() }
        cachedModel = null
        loadedLanguage = null

        val asrFile = TinyAsrModelManager.modelFile(appContext, language)
        val vadFile = TinyAsrModelManager.vadFile(appContext)
        val loaded = Model(asrFile, vadFile)
        cachedModel = loaded
        loadedLanguage = language
        return loaded
    }

    fun stopListening() {
        isRecording.set(false)
    }

    fun cancelListening() {
        isCancelled.set(true)
        isRecording.set(false)
        _state.value = VoiceDictationState.Idle
    }

    fun releaseIfLoaded(language: VoiceLanguage) = synchronized(modelLock) {
        if (loadedLanguage == language) {
            releaseModelLocked()
        }
    }

    fun releaseModel() = synchronized(modelLock) {
        releaseModelLocked()
    }

    private fun releaseModelLocked() {
        runCatching { cachedModel?.close() }
        cachedModel = null
        loadedLanguage = null
    }
}
