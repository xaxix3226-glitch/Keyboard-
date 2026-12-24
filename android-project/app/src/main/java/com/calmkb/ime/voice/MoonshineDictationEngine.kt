package com.calmkb.ime.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import ai.moonshine.voice.AssetDownloader
import ai.moonshine.voice.JNI
import ai.moonshine.voice.ModelCache
import ai.moonshine.voice.ModelSpec
import ai.moonshine.voice.Transcriber
import ai.moonshine.voice.TranscriberOption
import ai.moonshine.voice.TranscriptEvent
import ai.moonshine.voice.TranscriptEventListener
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * English-only offline Moonshine streaming models.
 * - FAST:     tiny-streaming-en  (JNI.MOONSHINE_MODEL_ARCH_TINY_STREAMING)
 * - ACCURATE: small-streaming-en (JNI.MOONSHINE_MODEL_ARCH_SMALL_STREAMING)
 *
 * Files used inside each English model directory:
 * frontend.ort, encoder.ort, adapter.ort, cross_kv.ort, decoder_kv.ort,
 * streaming_config.json, tokenizer.bin
 */
enum class VoiceModel(
    val id: String,
    val label: String,
    val repoFolder: String,
    val sizeLabel: String,
    val arch: Int
) {
    FAST(
        id = "tiny_streaming_en",
        label = "Fast",
        repoFolder = "tiny-streaming-en",
        sizeLabel = "~45 MB",
        arch = JNI.MOONSHINE_MODEL_ARCH_TINY_STREAMING
    ),
    ACCURATE(
        id = "small_streaming_en",
        label = "Accurate",
        repoFolder = "small-streaming-en",
        sizeLabel = "~170 MB",
        arch = JNI.MOONSHINE_MODEL_ARCH_SMALL_STREAMING
    );

    companion object {
        const val LANGUAGE_CODE = "en"
        val REQUIRED_FILES = listOf(
            "frontend.ort",
            "encoder.ort",
            "adapter.ort",
            "cross_kv.ort",
            "decoder_kv.ort",
            "streaming_config.json",
            "tokenizer.bin"
        )

        fun fromId(id: String?): VoiceModel =
            entries.firstOrNull { it.id == id } ?: FAST
    }
}

/**
 * English-only offline streaming speech-to-text engine powered exclusively by Moonshine Voice.
 * No language detection, no language picker, no SpeechRecognizer, no cloud service.
 *
 * Stop behavior:
 * - Recording stops immediately on stop().
 * - Remaining hardware audio buffer is drained non-blockingly into the FIFO queue.
 * - Consumer thread continues transcribing every single queued chunk without discarding any.
 * - Only after queue drain + engine.stop() flush + final text committed into the text field
 *   does State.IDLE fire so Enter and "Copy transcript" are re-enabled.
 */
class MoonshineDictationEngine(private val context: Context) {

    interface Listener {
        fun onPartialSentence(activePartial: String)
        fun onSentenceCommitted(sentence: String, fullTranscript: String)
        fun onFinalTranscript(transcript: String)
        fun onStateChanged(state: State)
        fun onAmplitude(level: Float) {}
        fun onError(message: String)
    }

    enum class State {
        IDLE,
        LISTENING,
        DRAINING
    }

    private val prefs = context.getSharedPreferences(PREFS_MODELS, Context.MODE_PRIVATE)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val isRecording = AtomicBoolean(false)
    private val isRunning = AtomicBoolean(false)
    private val sessionLock = Any()

    private var audioQueue = LinkedBlockingQueue<FloatArray>()
    private var recorderThread: Thread? = null
    private var consumerThread: Thread? = null
    private var transcriber: Transcriber? = null
    private var loadedModelDir: String? = null
    private var loadedModelArch: Int = -1

    private val committedSentences = ArrayList<String>()
    private var activePartialText: String = ""
    private var activeListener: Listener? = null

    fun getSelectedModel(): VoiceModel =
        VoiceModel.fromId(prefs.getString(KEY_SELECTED_MODEL, VoiceModel.FAST.id))

    fun setSelectedModel(model: VoiceModel) {
        prefs.edit().putString(KEY_SELECTED_MODEL, model.id).apply()
        if (loadedModelArch != model.arch) {
            runCatching { transcriber?.stop() }
            transcriber = null
            loadedModelDir = null
            loadedModelArch = -1
        }
    }

    fun modelDirectory(model: VoiceModel = getSelectedModel()): File =
        ModelCache.directoryFor(context, specFor(model), null)

    fun isModelDownloaded(model: VoiceModel = getSelectedModel()): Boolean {
        val dir = modelDirectory(model)
        if (!dir.exists() || !dir.isDirectory) return false
        val fileNames = dir.listFiles().orEmpty().map { it.name }.toSet()
        // Verify core English streaming files exist (accepts either frontend.ort or split frontend.model/weights.ort)
        val hasFrontend = "frontend.ort" in fileNames ||
            ("frontend.model.ort" in fileNames && "frontend.weights.ort" in fileNames)
        return hasFrontend &&
            "encoder.ort" in fileNames &&
            "adapter.ort" in fileNames &&
            "cross_kv.ort" in fileNames &&
            "streaming_config.json" in fileNames &&
            "decoder_kv.ort" in fileNames &&
            "tokenizer.bin" in fileNames
    }

    fun warmUpInBackground() {
        val selected = getSelectedModel()
        if (!isModelDownloaded(selected)) return
        Thread({
            runCatching { ensureTranscriberLoaded(selected) }
        }, "MoonshineWarmUp-en").start()
    }

    fun downloadModel(
        model: VoiceModel,
        onProgress: (percent: Int) -> Unit,
        onComplete: () -> Unit,
        onError: (String) -> Unit
    ) {
        Thread({
            try {
                val spec = specFor(model)
                val dir = ModelCache.directoryFor(context, spec, null)
                if (!dir.exists()) dir.mkdirs()

                mainHandler.post { onProgress(4) }
                AssetDownloader().ensureModelPresent(dir, spec) { _, index, total, done, size ->
                    // Overall progress: files before this one plus the fraction of the current file
                    val fileFraction = if (size > 0L) done.toDouble() / size else 0.0
                    val overall = (index + fileFraction) / total.coerceAtLeast(1)
                    val pct = (overall * 100.0).toInt().coerceIn(4, 99)
                    mainHandler.post { onProgress(pct) }
                }
                mainHandler.post {
                    onProgress(100)
                    onComplete()
                }
            } catch (e: Exception) {
                mainHandler.post {
                    onError(e.message ?: "Failed to download ${model.label} model")
                }
            }
        }, "MoonshineModelDownload-${model.repoFolder}").start()
    }

    fun deleteModel(model: VoiceModel): Boolean {
        val dir = modelDirectory(model)
        if (loadedModelDir == dir.absolutePath) {
            runCatching { transcriber?.stop() }
            transcriber = null
            loadedModelDir = null
            loadedModelArch = -1
        }
        return if (dir.exists()) dir.deleteRecursively() else true
    }

    @SuppressLint("MissingPermission")
    fun start(listener: Listener): Boolean {
        if (isRunning.get()) return false
        val selected = getSelectedModel()
        if (!isModelDownloaded(selected)) {
            listener.onError("${selected.label} model not downloaded")
            return false
        }

        synchronized(sessionLock) {
            committedSentences.clear()
            activePartialText = ""
            activeListener = listener
        }
        audioQueue = LinkedBlockingQueue()

        isRecording.set(true)
        isRunning.set(true)

        val localQueue = audioQueue
        val recordingReadyLatch = CountDownLatch(1)
        var startFailed = false

        // Producer: captures 16 kHz mono PCM into unbounded FIFO queue; emits smoothed RMS amplitude
        recorderThread = Thread({
            val minBufferBytes = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(CHUNK_SAMPLES * 2)

            val record = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBufferBytes * 8
            )

            if (record.state != AudioRecord.STATE_INITIALIZED) {
                startFailed = true
                isRecording.set(false)
                recordingReadyLatch.countDown()
                localQueue.offer(END_OF_STREAM)
                mainHandler.post {
                    isRunning.set(false)
                    listener.onStateChanged(State.IDLE)
                    listener.onError("Microphone could not start")
                }
                return@Thread
            }

            val pcmBuffer = ShortArray(CHUNK_SAMPLES)
            var lastAmpReportMs = 0L
            try {
                record.startRecording()
                recordingReadyLatch.countDown()
                mainHandler.post { listener.onStateChanged(State.LISTENING) }

                while (isRecording.get()) {
                    val read = record.read(pcmBuffer, 0, pcmBuffer.size)
                    if (read > 0) {
                        val floats = pcmToFloatArray(pcmBuffer, read)
                        localQueue.offer(floats)

                        val now = System.currentTimeMillis()
                        if (now - lastAmpReportMs >= 45L) {
                            lastAmpReportMs = now
                            val rms = computeRms(floats)
                            val normalized = (rms * 5.2f).coerceIn(0f, 1f)
                            mainHandler.post { listener.onAmplitude(normalized) }
                        }
                    }
                }

                // Final non-blocking hardware ring-buffer drain so last spoken syllables are never lost
                runCatching { record.stop() }
                drainRemainingHardwareBuffer(record, pcmBuffer, localQueue)
            } catch (e: Exception) {
                mainHandler.post { listener.onError(e.message ?: "Audio capture error") }
            } finally {
                recordingReadyLatch.countDown()
                runCatching { record.stop() }
                runCatching { record.release() }
                localQueue.offer(END_OF_STREAM)
            }
        }, "MoonshineAudioProducer").also { it.priority = Thread.MAX_PRIORITY }

        // Consumer: processes EVERY queued frame in FIFO order until END_OF_STREAM, never cuts off audio
        consumerThread = Thread({
            try {
                val engine = ensureTranscriberLoaded(selected)
                engine.start()

                while (true) {
                    val chunk = localQueue.take()
                    if (chunk === END_OF_STREAM) {
                        break
                    }
                    engine.addAudio(chunk, SAMPLE_RATE)
                }

                engine.stop()

                val trailingCommit = synchronized(sessionLock) {
                    val leftover = activePartialText.trim()
                    activePartialText = ""
                    if (leftover.isNotEmpty() && committedSentences.lastOrNull() != leftover) {
                        committedSentences.add(leftover)
                        leftover
                    } else {
                        null
                    }
                }

                val fullTranscript = synchronized(sessionLock) {
                    committedSentences.joinToString(" ").trim()
                }

                // Commit final text into the text field FIRST, then transition to IDLE to re-enable Enter & Copy transcript
                mainHandler.post {
                    if (trailingCommit != null) {
                        listener.onSentenceCommitted(trailingCommit, fullTranscript)
                    }
                    listener.onFinalTranscript(fullTranscript)
                    isRunning.set(false)
                    synchronized(sessionLock) { activeListener = null }
                    listener.onStateChanged(State.IDLE)
                }
            } catch (e: Exception) {
                mainHandler.post {
                    isRunning.set(false)
                    synchronized(sessionLock) { activeListener = null }
                    listener.onStateChanged(State.IDLE)
                    listener.onError(e.message ?: "Transcription error")
                }
            }
        }, "MoonshineAudioConsumer")

        recorderThread?.start()
        recordingReadyLatch.await(800, TimeUnit.MILLISECONDS)
        if (startFailed) return false

        consumerThread?.start()
        return true
    }

    fun stop(listener: Listener) {
        if (!isRunning.get()) return
        if (isRecording.compareAndSet(true, false)) {
            mainHandler.post { listener.onStateChanged(State.DRAINING) }
        }
    }

    fun release() {
        isRecording.set(false)
        audioQueue.offer(END_OF_STREAM)
        runCatching { transcriber?.stop() }
        transcriber = null
        loadedModelDir = null
        loadedModelArch = -1
        synchronized(sessionLock) { activeListener = null }
    }

    private fun drainRemainingHardwareBuffer(
        record: AudioRecord,
        pcmBuffer: ShortArray,
        queue: LinkedBlockingQueue<FloatArray>
    ) {
        var reads = 0
        while (reads < 12) {
            val read = record.read(pcmBuffer, 0, pcmBuffer.size, AudioRecord.READ_NON_BLOCKING)
            if (read > 0) {
                queue.offer(pcmToFloatArray(pcmBuffer, read))
                reads += 1
            } else {
                break
            }
        }
    }

    private fun pcmToFloatArray(buffer: ShortArray, length: Int): FloatArray {
        val out = FloatArray(length)
        for (i in 0 until length) {
            out[i] = buffer[i] / 32768.0f
        }
        return out
    }

    private fun computeRms(samples: FloatArray): Float {
        if (samples.isEmpty()) return 0f
        var sum = 0.0
        for (s in samples) sum += s * s
        return sqrt(sum / samples.size).toFloat()
    }

    private fun ensureTranscriberLoaded(model: VoiceModel): Transcriber {
        val dir = modelDirectory(model).absolutePath
        synchronized(this) {
            val existing = transcriber
            if (existing != null && loadedModelDir == dir && loadedModelArch == model.arch) {
                return existing
            }

            // English comes from the model files; the library rejects a "language" option here
            val options = listOf(
                TranscriberOption("max_tokens_per_second", "13.0"),
                TranscriberOption("return_audio_data", "false"),
                TranscriberOption("decode_incomplete_lines", "true")
            )

            val created = Transcriber(options).apply {
                addListener { event ->
                    event.accept(object : TranscriptEventListener() {
                        override fun onLineTextChanged(e: TranscriptEvent.LineTextChanged) {
                            val cleaned = e.line.text.trim()
                            if (cleaned.isEmpty()) return
                            val target = synchronized(sessionLock) {
                                if (committedSentences.lastOrNull() == cleaned) return
                                activePartialText = cleaned
                                activeListener
                            } ?: return
                            mainHandler.post { target.onPartialSentence(cleaned) }
                        }

                        override fun onLineCompleted(e: TranscriptEvent.LineCompleted) {
                            val finalized = e.line.text.trim()
                            if (finalized.isEmpty()) return
                            var fullSnapshot = ""
                            val target = synchronized(sessionLock) {
                                if (committedSentences.lastOrNull() == finalized) return
                                committedSentences.add(finalized)
                                if (activePartialText.isNotEmpty() &&
                                    (finalized.startsWith(activePartialText, ignoreCase = true) ||
                                        activePartialText.equals(finalized, ignoreCase = true))
                                ) {
                                    activePartialText = ""
                                }
                                fullSnapshot = committedSentences.joinToString(" ").trim()
                                activeListener
                            } ?: return
                            mainHandler.post { target.onSentenceCommitted(finalized, fullSnapshot) }
                        }
                    })
                }
            }

            created.loadFromFiles(dir, model.arch)
            transcriber = created
            loadedModelDir = dir
            loadedModelArch = model.arch
            return created
        }
    }

    private fun specFor(model: VoiceModel): ModelSpec =
        ModelSpec.stt(VoiceModel.LANGUAGE_CODE, model.arch, false)

    companion object {
        private const val PREFS_MODELS = "calmkeys_voice_models"
        private const val KEY_SELECTED_MODEL = "selected_model"
        private const val SAMPLE_RATE = 16000
        private const val CHUNK_SAMPLES = 1600
        private val END_OF_STREAM = FloatArray(0)
    }
}
