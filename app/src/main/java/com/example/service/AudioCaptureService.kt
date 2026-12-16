package com.example.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.ServiceCompat
import com.example.audio.AudioUtils
import com.example.audio.NoiseReducer
import com.example.audio.NoiseReduction
import com.example.asr.ModelManager
import com.example.asr.SpeechRecognizerEngine
import com.example.asr.SpeechValidator
import com.example.audio.StreamingResampler
import com.example.audio.VoiceIsolationProcessor
import com.example.data.AppDatabase
import com.example.data.SettingsRepository
import com.example.data.SubtitleStore
import com.example.data.TranscriptEntity
import com.example.translate.LocalTranslatorEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class AudioCaptureService : Service() {

    private val TAG = "AudioCaptureService"
    private val serviceScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var captureJob: Job? = null
    // Counts captures, so a stop requested for an earlier capture never ends a newer one
    @Volatile private var captureGeneration = 0
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private var mediaProjection: MediaProjection? = null
    // Unregistered before the projection is stopped, so our own stop doesn't run stopCapture() again
    private var projectionCallback: MediaProjection.Callback? = null
    private var audioRecord: AudioRecord? = null
    @Volatile private var isCapturing = false
    private var wakeLock: PowerManager.WakeLock? = null
    private val pendingDrains = java.util.concurrent.atomic.AtomicInteger(0)
    @Volatile private var stopWhenDrained = false

    // Audio Pre-processing: Voice isolation (IIR Biquad 150Hz - 3500Hz) & Noise Gate
    private val voiceIsolationProcessor = VoiceIsolationProcessor()
    @Volatile private var isVoiceIsolationActive = true
    @Volatile private var noiseGateLevel = 0f
    @Volatile private var isQuietVoiceBoostActive = true
    @Volatile private var noiseReductionLevel = NoiseReduction.DEFAULT
    @Volatile private var isDebugRecordingActive = false
    // "Open subtitles when starting": the floating window it opened closes again with every stop
    @Volatile private var isAutoOverlayEnabled = true
    private var settingsObserverJob: Job? = null

    companion object {
        const val ACTION_START_INTERNAL_CAPTURE = "com.example.action.START_INTERNAL_CAPTURE"
        const val ACTION_START_MIC_CAPTURE = "com.example.action.START_MIC_CAPTURE"
        const val ACTION_STOP_CAPTURE = "com.example.action.STOP_CAPTURE"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        const val EXTRA_MEDIA_PROJECTION_DATA = "extra_media_projection_data"

        // Audio chunks waiting for the recognizer. One chunk is up to 4096 shorts read from
        // AudioRecord (~43 ms at 48 kHz stereo, ~256 ms at 16 kHz mono), so this holds
        // roughly 11-60 s of audio. When full, the oldest chunk is dropped to keep recent audio.
        const val AUDIO_BUFFER_CAPACITY = 256
        // At Stop: how long to wait for the audio thread to end, and for the recognizer to take
        // the audio captured before Stop (beyond that the rest is skipped)
        private const val AUDIO_THREAD_END_WAIT_MS = 3_000L
        private const val DRAIN_WAIT_MS = 5_000L

        // Global state for UI to observe
        private val _isServiceRunning = MutableStateFlow(false)
        val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

        private val _liveAudioDb = MutableStateFlow(0f)
        val liveAudioDb: StateFlow<Float> = _liveAudioDb.asStateFlow()

        // In-app error banner message for UI
        private val _serviceErrorMessage = MutableStateFlow<String?>(null)
        val serviceErrorMessage: StateFlow<String?> = _serviceErrorMessage.asStateFlow()

        // BUG 2 FIX: All shared singleton fields must be @Volatile to prevent instruction-reordering
        // NPE under concurrent access (e.g., Quick Settings tile + main app starting simultaneously).
        // Pattern mirrors AppDatabase.getInstance() which already does this correctly.
        @Volatile private var sharedModelManager: ModelManager? = null
        @Volatile private var sharedVoskModelStore: com.example.asr.VoskModelStore? = null
        // The noise remover is fetched at Start at most once per run, so a bad connection
        // doesn't slow every Start
        @Volatile private var triedDenoiserDownload = false
        @Volatile private var sharedSpeechEngine: SpeechRecognizerEngine? = null
        @Volatile private var sharedTranslatorEngine: LocalTranslatorEngine? = null

        fun getModelManager(context: Context): ModelManager {
            return sharedModelManager ?: synchronized(this) {
                sharedModelManager ?: ModelManager(context.applicationContext).also {
                    sharedModelManager = it
                }
            }
        }

        fun getVoskModelStore(context: Context): com.example.asr.VoskModelStore {
            return sharedVoskModelStore ?: synchronized(this) {
                sharedVoskModelStore ?: com.example.asr.VoskModelStore(context.applicationContext).also {
                    sharedVoskModelStore = it
                }
            }
        }

        fun getSpeechEngine(context: Context): SpeechRecognizerEngine {
            return sharedSpeechEngine ?: synchronized(this) {
                sharedSpeechEngine ?: SpeechRecognizerEngine(
                    context.applicationContext,
                    getModelManager(context),
                    getVoskModelStore(context)
                ).also {
                    sharedSpeechEngine = it
                }
            }
        }

        fun getTranslatorEngine(context: Context): LocalTranslatorEngine {
            return sharedTranslatorEngine ?: synchronized(this) {
                sharedTranslatorEngine ?: LocalTranslatorEngine(context.applicationContext).also {
                    sharedTranslatorEngine = it
                }
            }
        }

        private const val PIPELINE_TAG = "AudioCaptureService"
        // V4 Smart Dual-Stage draft throttling:
        // Only translate bottom-line drafts once >= 3 English words are present and >= 700ms elapsed
        // with >= 2 newly added words (uses local offline OPUS-MT in Smart Auto mode).
        private const val PARTIAL_DEBOUNCE_MS = 700L
        private const val PARTIAL_MAX_WAIT_MS = 1_100L
        private const val PARTIAL_MIN_WORDS_START = 3
        private const val PARTIAL_MIN_WORD_DELTA = 2
        @Volatile private var bottomLineEnglishOnlyEnabled = false

        private fun countWords(text: String): Int =
            text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }

        // Speech -> translation -> history runs for the whole process, not per capture. The last
        // sentence is flushed after the capture loop ends, and its translation finishes after
        // Stop; collectors tied to one capture were already cancelled by then, so it was lost.
        private val pipelineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        private val pipelineStarted = java.util.concurrent.atomic.AtomicBoolean(false)
        private val audioFeedScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        private val speechForwardingDispatcher = Dispatchers.Default.limitedParallelism(1)

        /**
         * Starts, once per process, forwarding recognized speech to the translator and saving
         * finished translations to history (also while the app is closed).
         */
        fun ensurePipeline(context: Context) {
            if (!pipelineStarted.compareAndSet(false, true)) return
            val appContext = context.applicationContext
            val speechEngine = getSpeechEngine(appContext)
            val translatorEngine = getTranslatorEngine(appContext)
            val transcriptDao = AppDatabase.getInstance(appContext).transcriptDao()

            // Partial drafts are throttled (~450 ms AND >= 2 new words, with a 900 ms max wait)
            // so English refreshes word-by-word while Chinese drafts don't flicker on word-order shifts.
            // Final utterances cancel any pending draft and immediately run a locked full translation.
            pipelineScope.launch(speechForwardingDispatcher) {
                var lastPartialSentAtMs = 0L
                var lastPartialUtteranceId = Long.MIN_VALUE
                var lastTranslatedWordCount = 0
                var delayedPartial: Job? = null
                var delayedPartialId = Long.MIN_VALUE
                fun sendPartial(partial: com.example.asr.AsrUtteranceEvent.Partial) {
                    lastPartialSentAtMs = SystemClock.elapsedRealtime()
                    lastPartialUtteranceId = partial.utteranceId
                    lastTranslatedWordCount = countWords(partial.text)
                    Log.d(PIPELINE_TAG, "Forwarding throttled partial draft (epoch=${partial.utteranceId}) to translator: \"${partial.text}\"")
                    translatorEngine.translateText(partial.text, isFinal = false, utteranceId = partial.utteranceId, languageHint = partial.language)
                }
                speechEngine.utteranceFlow.collect { event ->
                    // One bad event must not stop this collector: it runs once per process
                    try {
                        when (event) {
                            is com.example.asr.AsrUtteranceEvent.Partial -> {
                                if (SpeechValidator.isGenuineSpeech(event.text)) {
                                    // Single Source of Truth: immediately update live English draft
                                    SubtitleStore.upsertDraft(event.utteranceId, event.text)
                                }
                                if (!bottomLineEnglishOnlyEnabled && SpeechValidator.isGenuineSpeech(event.text)) {
                                    delayedPartial?.cancel()
                                    if (event.utteranceId != lastPartialUtteranceId) {
                                        lastTranslatedWordCount = 0
                                    }
                                    val wordCount = countWords(event.text)
                                    // Wait until at least 3 English words to avoid noisy fragment translations
                                    if (wordCount >= PARTIAL_MIN_WORDS_START) {
                                        val elapsedMs = SystemClock.elapsedRealtime() - lastPartialSentAtMs
                                        val wordDelta = wordCount - lastTranslatedWordCount
                                        val shouldSendNow = elapsedMs >= PARTIAL_DEBOUNCE_MS &&
                                            (lastTranslatedWordCount == 0 || wordDelta >= PARTIAL_MIN_WORD_DELTA || elapsedMs >= PARTIAL_MAX_WAIT_MS)
                                        if (shouldSendNow) {
                                            sendPartial(event)
                                        } else {
                                            val waitMs = if (wordDelta >= PARTIAL_MIN_WORD_DELTA || lastTranslatedWordCount == 0) {
                                                (PARTIAL_DEBOUNCE_MS - elapsedMs).coerceAtLeast(150L)
                                            } else {
                                                (PARTIAL_MAX_WAIT_MS - elapsedMs).coerceAtLeast(PARTIAL_DEBOUNCE_MS)
                                            }
                                            delayedPartialId = event.utteranceId
                                            delayedPartial = launch {
                                                delay(waitMs)
                                                try {
                                                    if (!bottomLineEnglishOnlyEnabled) sendPartial(event)
                                                } catch (e: Exception) {
                                                    Log.e(PIPELINE_TAG, "Could not forward a draft to the translator", e)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            is com.example.asr.AsrUtteranceEvent.Final -> {
                                if (delayedPartialId <= event.utteranceId) delayedPartial?.cancel()
                                if (SpeechValidator.isGenuineSpeech(event.text) && speechEngine.isConfirmedAsrEvent(event.text)) {
                                    // Atomically commit finalized English immediately, then enqueue into FIFO translator
                                    SubtitleStore.commitFinalEnglish(event.utteranceId, event.text, event.timestamp)
                                    Log.d(PIPELINE_TAG, "Forwarding confirmed Final utterance (epoch=${event.utteranceId}) to FIFO translator: \"${event.text}\"")
                                    translatorEngine.translateText(event.text, isFinal = true, utteranceId = event.utteranceId, languageHint = event.language)
                                }
                            }
                        }
                    } catch (e: Exception) {
                        Log.e(PIPELINE_TAG, "Could not forward speech to the translator", e)
                    }
                }
            }

            // FIFO translation result collector: NEVER drops late finalized translations for older IDs!
            pipelineScope.launch(Dispatchers.Default) {
                translatorEngine.translationFlow.collect { result ->
                    if (!result.status.isTranslation) return@collect
                    if (!SpeechValidator.isGenuineSpeech(result.originalText)) return@collect
                    val safeZh = if (SpeechValidator.isGenuineSpeech(result.translatedText)) result.translatedText else ""
                    if (result.isFinal) {
                        SubtitleStore.fillFinalTranslation(result.utteranceId, result.originalText, safeZh)
                    } else if (safeZh.isNotEmpty()) {
                        SubtitleStore.updateDraftTranslation(result.utteranceId, safeZh)
                    }
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.createNotificationChannels(this)

        val settingsRepo = SettingsRepository(this)
        val speechEngine = getSpeechEngine(this)
        val translatorEngine = getTranslatorEngine(this)
        ensurePipeline(this)

        settingsObserverJob?.cancel()
        settingsObserverJob = serviceScope.launch {
            settingsRepo.applyTunedDefaultsOnce()
            settingsRepo.settingsFlow.collect { settings ->
                isVoiceIsolationActive = settings.isVoiceIsolationEnabled
                isQuietVoiceBoostActive = settings.isQuietVoiceBoostEnabled
                noiseReductionLevel = NoiseReduction.fromCode(settings.noiseReduction)
                isDebugRecordingActive = settings.isDebugAudioRecordingEnabled
                noiseGateLevel = settings.noiseGateThreshold
                isAutoOverlayEnabled = settings.isAutoOverlayEnabled
                bottomLineEnglishOnlyEnabled = settings.bottomLineEnglishOnly

                speechEngine.silenceEndpointDelay = settings.silenceEndpointDelay
                speechEngine.maxUtteranceWindow = settings.maxUtteranceWindow
                speechEngine.noSpeechRestartDelay = settings.noSpeechRestartDelay
                speechEngine.minSentenceLength = settings.minSentenceLength
                speechEngine.singleCharacterMode = settings.singleCharacterMode
                speechEngine.joinSentencePieces = settings.isSentenceJoiningEnabled
                speechEngine.filterNoiseText = settings.isNoiseTextFilterEnabled
                speechEngine.isAntiFreezeWatchdogEnabled = settings.isAntiFreezeWatchdogEnabled

                translatorEngine.confidenceThreshold = settings.languageIdConfidence
                translatorEngine.setTranslationEngine(
                    com.example.translate.TranslationEngineType.fromCode(settings.translationEngine)
                )
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == null) {
            // System restart with a null intent: the MediaProjection token is gone, so don't idle
            stopSelf()
            return START_NOT_STICKY
        }

        when (action) {
            ACTION_STOP_CAPTURE -> {
                Log.d(TAG, "Stop capture requested via intent")
                stopCapture()
                return START_NOT_STICKY
            }

            ACTION_START_INTERNAL_CAPTURE -> {
                // Android 14+ requirement: Promote to foreground service of type MEDIA_PROJECTION
                // strictly BEFORE calling MediaProjectionManager.getMediaProjection().
                if (!startForegroundWithMediaProjection()) {
                    stopCapture()
                    return START_NOT_STICKY
                }
                if (isCapturing) {
                    Log.w(TAG, "Start ignored: a capture is already running")
                    return START_STICKY
                }

                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, android.app.Activity.RESULT_OK)
                val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_MEDIA_PROJECTION_DATA, Intent::class.java)
                        ?: intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_MEDIA_PROJECTION_DATA)
                        ?: @Suppress("DEPRECATION") intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }

                if (resultData == null) {
                    val msg = "系统内录启动失败：Intent 中缺少 MediaProjection 授权数据（resultCode=$resultCode，data=空）。"
                    Log.e(TAG, msg)
                    _serviceErrorMessage.value = msg
                    NotificationHelper.showErrorNotification(this, "内录权限异常", msg)
                    stopCapture()
                    return START_NOT_STICKY
                }

                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    val msg = "系统版本过低：手机内录需要 Android 10 (API 29) 及以上系统。"
                    _serviceErrorMessage.value = msg
                    NotificationHelper.showErrorNotification(this, "系统版本不支持", msg)
                    stopCapture()
                    return START_NOT_STICKY
                }

                val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                if (projectionManager == null) {
                    val msg = "系统内录启动失败：无法获取系统 MediaProjectionManager 服务。"
                    Log.e(TAG, msg)
                    _serviceErrorMessage.value = msg
                    NotificationHelper.showErrorNotification(this, "内录服务不可用", msg)
                    stopCapture()
                    return START_NOT_STICKY
                }

                var projectionError: Throwable? = null
                val projection = try {
                    projectionManager.getMediaProjection(resultCode, resultData)
                } catch (e: Throwable) {
                    projectionError = e
                    Log.e(TAG, "Failed to get MediaProjection token: ${e.javaClass.simpleName}: ${e.message}", e)
                    null
                }

                if (projection == null) {
                    val detail = projectionError?.let {
                        "${it.javaClass.simpleName}：${it.localizedMessage ?: "无详细信息"}"
                    } ?: "系统返回了空的 MediaProjection（resultCode=$resultCode）"
                    val msg = "获取系统内录令牌失败（$detail）。请确认已允许通知权限并重试。"
                    Log.e(TAG, msg)
                    _serviceErrorMessage.value = msg
                    NotificationHelper.showErrorNotification(this, "内录启动失败", msg)
                    stopCapture()
                    return START_NOT_STICKY
                }

                mediaProjection = projection
                _serviceErrorMessage.value = null
                startInternalPlaybackCaptureWithProjection(projection)
            }

            ACTION_START_MIC_CAPTURE -> {
                if (!startForegroundForMic()) {
                    stopCapture()
                    return START_NOT_STICKY
                }
                if (isCapturing) {
                    Log.w(TAG, "Start ignored: a capture is already running")
                    return START_STICKY
                }
                startMicrophoneCapture()
            }
        }

        return START_STICKY
    }

    private fun startForegroundWithMediaProjection(): Boolean {
        return try {
            val notification = NotificationHelper.buildCaptureNotification(this)
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            } else {
                0
            }
            ServiceCompat.startForeground(
                this,
                NotificationHelper.NOTIFICATION_CAPTURE_ID,
                notification,
                fgsType
            )
            _isServiceRunning.value = true
            acquireWakeLock()
            true
        } catch (t: Throwable) {
            val msg = "启动内录前台服务失败（${t.javaClass.simpleName}）：${t.localizedMessage ?: "请检查通知与后台保活权限"}"
            Log.e(TAG, msg, t)
            _serviceErrorMessage.value = msg
            NotificationHelper.showErrorNotification(this, "前台服务启动失败", msg)
            false
        }
    }

    private fun startForegroundForMic(): Boolean {
        return try {
            val notification = NotificationHelper.buildCaptureNotification(this)
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                0
            }
            ServiceCompat.startForeground(
                this,
                NotificationHelper.NOTIFICATION_CAPTURE_ID,
                notification,
                fgsType
            )
            _isServiceRunning.value = true
            acquireWakeLock()
            true
        } catch (t: Throwable) {
            val msg = "启动麦克风前台服务失败（${t.javaClass.simpleName}）：${t.localizedMessage ?: "请检查麦克风与通知权限"}"
            Log.e(TAG, msg, t)
            _serviceErrorMessage.value = msg
            NotificationHelper.showErrorNotification(this, "前台服务启动失败", msg)
            false
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock == null) {
            try {
                val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = powerManager?.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "LiveSub::AudioCaptureWakeLock"
                )?.apply {
                    setReferenceCounted(false)
                    acquire(24 * 60 * 60 * 1000L) // 24-hour safeguard timeout
                    Log.i(TAG, "PARTIAL_WAKE_LOCK acquired for background audio capture & ASR")
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to acquire PARTIAL_WAKE_LOCK: ${e.message}")
            }
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
                Log.i(TAG, "PARTIAL_WAKE_LOCK released")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error releasing WakeLock: ${e.message}")
        } finally {
            wakeLock = null
        }
    }

    private fun startInternalPlaybackCaptureWithProjection(projection: MediaProjection) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            NotificationHelper.showErrorNotification(
                this,
                "Unsupported Android Version",
                "Internal audio playback capture requires Android 10 (API 29) or higher."
            )
            stopSelf()
            return
        }

        try {
            val callback = object : MediaProjection.Callback() {
                override fun onStop() {
                    super.onStop()
                    Log.w(TAG, "MediaProjection session terminated by user or system")
                    stopCapture()
                }
            }
            projectionCallback = callback
            projection.registerCallback(callback, null)

            // Setup AudioPlaybackCaptureConfiguration with USAGE_MEDIA, USAGE_GAME, USAGE_UNKNOWN
            val captureConfig = AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()

            // Try standard sample rates (48000 Hz, fallback to 44100 Hz, fallback to 16000 Hz)
            val sampleRates = intArrayOf(48000, 44100, 16000)
            var selectedRecord: AudioRecord? = null
            var selectedRate = 48000
            val channelConfig = AudioFormat.CHANNEL_IN_STEREO
            val encoding = AudioFormat.ENCODING_PCM_16BIT

            for (rate in sampleRates) {
                val minBuf = AudioRecord.getMinBufferSize(rate, channelConfig, encoding)
                if (minBuf > 0) {
                    val bufferSize = (minBuf * 2).coerceAtLeast(4096)
                    try {
                        val record = AudioRecord.Builder()
                            .setAudioPlaybackCaptureConfig(captureConfig)
                            .setAudioFormat(
                                AudioFormat.Builder()
                                    .setEncoding(encoding)
                                    .setSampleRate(rate)
                                    .setChannelMask(channelConfig)
                                    .build()
                            )
                            .setBufferSizeInBytes(bufferSize)
                            .build()

                        if (record.state == AudioRecord.STATE_INITIALIZED) {
                            selectedRecord = record
                            selectedRate = rate
                            Log.i(TAG, "AudioRecord successfully initialized at $rate Hz, buffer: $bufferSize")
                            break
                        } else {
                            record.release()
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed creating AudioRecord for rate $rate: ${e.message}")
                    }
                }
            }

            if (selectedRecord == null || selectedRecord.state != AudioRecord.STATE_INITIALIZED) {
                val msg = "初始化系统内录 AudioRecord 失败：目标视频应用可能禁止了音频内录，或设备音频通道被占用。"
                Log.e(TAG, msg)
                _serviceErrorMessage.value = msg
                NotificationHelper.showErrorNotification(this, "无法采集系统音频", msg)
                stopCapture()
                return
            }

            audioRecord = selectedRecord
            startAudioReadingLoop(selectedRecord, selectedRate, isStereo = true)

        } catch (e: SecurityException) {
            val msg = "系统内录被系统安全策略拦截（SecurityException）：${e.localizedMessage ?: "无详细信息"}"
            Log.e(TAG, msg, e)
            _serviceErrorMessage.value = msg
            NotificationHelper.showErrorNotification(this, "内录安全限制", msg)
            stopCapture()
        } catch (e: Exception) {
            val msg = "初始化系统内录异常（${e.javaClass.simpleName}）：${e.localizedMessage ?: "无详细信息"}"
            Log.e(TAG, msg, e)
            _serviceErrorMessage.value = msg
            NotificationHelper.showErrorNotification(this, "内录启动异常", msg)
            stopCapture()
        }
    }

    private fun startMicrophoneCapture() {
        if (androidx.core.content.ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.RECORD_AUDIO
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            Log.e(TAG, "RECORD_AUDIO permission missing for microphone capture")
            NotificationHelper.showErrorNotification(
                this,
                "Microphone Permission Required",
                "Audio recording permission is required to capture microphone audio."
            )
            stopSelf()
            return
        }

        try {
            val sampleRate = 16000
            val channelConfig = AudioFormat.CHANNEL_IN_MONO
            val encoding = AudioFormat.ENCODING_PCM_16BIT
            val minBuf = AudioRecord.getMinBufferSize(sampleRate, channelConfig, encoding)
            val bufferSize = (minBuf * 2).coerceAtLeast(2048)

            @android.annotation.SuppressLint("MissingPermission")
            val record = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                channelConfig,
                encoding,
                bufferSize
            )

            if (record.state != AudioRecord.STATE_INITIALIZED) {
                NotificationHelper.showErrorNotification(
                    this,
                    "Microphone Error",
                    "Could not initialize microphone audio record."
                )
                stopSelf()
                return
            }

            audioRecord = record
            startAudioReadingLoop(record, sampleRate, isStereo = false)

        } catch (e: Exception) {
            Log.e(TAG, "Microphone capture init failed", e)
            NotificationHelper.showErrorNotification(
                this,
                "Microphone Capture Error",
                "Failed to start microphone: ${e.localizedMessage}"
            )
            stopSelf()
        }
    }

    private fun startAudioReadingLoop(
        record: AudioRecord,
        sampleRate: Int,
        isStereo: Boolean
    ) {
        val speechEngine = getSpeechEngine(this)
        val translatorEngine = getTranslatorEngine(this)
        val settingsRepo = SettingsRepository(this)
        // Translation and history saving run in the process-wide pipeline (see ensurePipeline)
        ensurePipeline(this)

        isCapturing = true
        stopWhenDrained = false
        val generation = ++captureGeneration
        captureJob?.cancel()

        captureJob = serviceScope.launch(Dispatchers.Default) {
            // Apply the saved endpoint settings before the recognizer is built; the settings
            // observer in onCreate() may not have delivered its first value yet.
            try {
                settingsRepo.applyTunedDefaultsOnce()
                val settings = settingsRepo.settingsFlow.first()
                isVoiceIsolationActive = settings.isVoiceIsolationEnabled
                isQuietVoiceBoostActive = settings.isQuietVoiceBoostEnabled
                noiseReductionLevel = NoiseReduction.fromCode(settings.noiseReduction)
                isDebugRecordingActive = settings.isDebugAudioRecordingEnabled
                noiseGateLevel = settings.noiseGateThreshold
                speechEngine.silenceEndpointDelay = settings.silenceEndpointDelay
                speechEngine.maxUtteranceWindow = settings.maxUtteranceWindow
                speechEngine.noSpeechRestartDelay = settings.noSpeechRestartDelay
                speechEngine.minSentenceLength = settings.minSentenceLength
                speechEngine.singleCharacterMode = settings.singleCharacterMode
                speechEngine.joinSentencePieces = settings.isSentenceJoiningEnabled
                speechEngine.filterNoiseText = settings.isNoiseTextFilterEnabled
                speechEngine.isAntiFreezeWatchdogEnabled = settings.isAntiFreezeWatchdogEnabled
                translatorEngine.confidenceThreshold = settings.languageIdConfidence
                translatorEngine.setTranslationEngine(
                    com.example.translate.TranslationEngineType.fromCode(settings.translationEngine)
                )
            } catch (e: Exception) {
                Log.w(TAG, "Could not read settings before engine start: ${e.message}")
            }

            if (pendingDrains.get() > 0) Log.i(TAG, "Start: waiting for the previous capture to finish its last speech")
            while (pendingDrains.get() > 0 && isActive) {
                delay(50)
            }

            // Accuracy-mode models can be locked to the chosen spoken language
            speechEngine.spokenLanguageHint = translatorEngine.sourceLanguage.value.takeUnless { it.isAutoDetect }?.code

            // Await speechEngine.initEngine() completion before calling record.startRecording().
            // initEngine() is single-flight and returns at once if the selected model is already loaded.
            Log.i(TAG, "Initializing Sherpa-ONNX speech engine on background dispatcher before audio capture...")
            val isEngineReady = speechEngine.initEngine()
            if (!isEngineReady) {
                val errorMsg = (speechEngine.engineState.value as? com.example.asr.RecognizerState.Error)?.message
                    ?: "ASR Model not initialized. Please install model in Manage Models."
                Log.e(TAG, errorMsg)
                _serviceErrorMessage.value = errorMsg
                NotificationHelper.showErrorNotification(
                    this@AudioCaptureService,
                    "ASR Model Missing",
                    errorMsg
                )
                try {
                    record.stop()
                    record.release()
                } catch (_: Exception) {}
                audioRecord = null
                isCapturing = false
                mainHandler.post { if (captureGeneration == generation) stopCapture() }
                return@launch
            }
            _serviceErrorMessage.value = null

            // Background noise removal, the first clean-up step (see NoiseReducer). Used and
            // released by the audio thread below; null = audio is used as it is.
            val noiseReducer = createNoiseReducer()

            // Dedicated High-Priority Audio Buffer:
            // Push raw PCM chunks immediately into a buffered Kotlin Channel<FloatArray>(capacity = AUDIO_BUFFER_CAPACITY).
            // The audio read loop runs on a dedicated high-priority thread (THREAD_PRIORITY_URGENT_AUDIO)
            // and never waits on decoding, translation, or locks.
            val audioBufferChannel = kotlinx.coroutines.channels.Channel<FloatArray>(capacity = AUDIO_BUFFER_CAPACITY)
            var droppedAudioChunks = 0L

            // From here on audio is fed to the recognizer; it must not be rebuilt or released
            // until this capture ends (see SpeechRecognizerEngine.initEngine).
            speechEngine.beginCapture()

            // Consumer coroutine: pulls audio buffers and feeds to SpeechRecognizerEngine. After
            // Stop it still feeds what was captured before it (the channel is closed then, so it
            // ends there), unless a new capture has started meanwhile.
            val decodingConsumerJob = audioFeedScope.launch {
                for (chunk in audioBufferChannel) {
                    if (!isActive || captureGeneration != generation) break
                    speechEngine.feedAudioSamples(chunk)
                }
            }

            val audioCaptureThread = kotlin.concurrent.thread(
                name = "AudioCaptureThread",
                priority = Thread.MAX_PRIORITY,
                start = false
            ) {
                try {
                    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)
                } catch (e: Exception) {
                    Log.w(TAG, "Failed setting urgent audio thread priority: ${e.message}")
                }

                val shortBuffer = ShortArray(4096)
                // One resampler per capture: it carries filter state across buffers
                val resampler = StreamingResampler(inRate = sampleRate, outRate = 16000)
                voiceIsolationProcessor.reset()
                // Developer option: save what the speech engine receives (files/debug/asr_input.wav)
                val debugRecorder = if (isDebugRecordingActive) {
                    try {
                        val dir = java.io.File(filesDir, "debug").apply { mkdirs() }
                        com.example.audio.WavRecorder(java.io.File(dir, "asr_input.wav")).also {
                            Log.i(TAG, "Recording recognizer input to ${dir.absolutePath}/asr_input.wav")
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Could not start debug recording: ${e.message}")
                        null
                    }
                } else null
                // Input level statistics, logged every 5 seconds
                var statRawSamples = 0
                var statSentSamples = 0
                var statRawSq = 0.0
                var statSentSq = 0.0
                var statPeak = 0f
                var statClipped = 0
                try {
                    record.startRecording()
                    Log.i(TAG, "Audio capture loop started successfully on dedicated thread with initialized ASR engine")

                    while (isCapturing && isActive) {
                        val readShorts = record.read(shortBuffer, 0, shortBuffer.size)
                        if (readShorts < 0) {
                            // ERROR_DEAD_OBJECT (audio service restarted), ERROR_INVALID_OPERATION, ...:
                            // the recording can't continue, and reading again at once would spin
                            // at audio priority. After Stop this is the normal way out (record released).
                            if (isCapturing && isActive) {
                                Log.e(TAG, "AudioRecord.read failed with error $readShorts; ending capture")
                                NotificationHelper.showErrorNotification(
                                    this@AudioCaptureService,
                                    "Audio Stream Interrupted",
                                    "Audio capture stopped (error $readShorts). Press Start to try again."
                                )
                            }
                            break
                        }
                        if (readShorts > 0) {
                            // Downmix stereo to mono floats, then resample to 16 kHz with anti-aliasing
                            val floatSamples = resampler.process(
                                AudioUtils.toMonoFloats(shortBuffer, readShorts, isStereo)
                            )
                            if (floatSamples.isEmpty()) continue
                            for (raw in floatSamples) {
                                statRawSq += raw * raw
                                if (kotlin.math.abs(raw) > statPeak) statPeak = kotlin.math.abs(raw)
                            }
                            statRawSamples += floatSamples.size

                            // First: remove background noise, so the boost below lifts the voice and
                            // not the noise. It works in 16 ms steps and may hold back a few samples.
                            val cleanedSamples = noiseReducer?.process(floatSamples, noiseReductionLevel) ?: floatSamples

                            // Optional rumble filter, quiet-voice boost and noise gate (see VoiceIsolationProcessor)
                            val processedSamples = if (cleanedSamples.isEmpty()) cleanedSamples else voiceIsolationProcessor.process(
                                input = cleanedSamples,
                                noiseGateThreshold = noiseGateLevel,
                                isFilterEnabled = isVoiceIsolationActive,
                                boostQuietVoices = isQuietVoiceBoostActive
                            )

                            // Non-blocking push. If the recognizer has fallen behind and the buffer is full,
                            // drop the oldest chunk so the newest audio is kept, and count the drop.
                            if (processedSamples.isNotEmpty() && !audioBufferChannel.trySend(processedSamples).isSuccess) {
                                audioBufferChannel.tryReceive()
                                audioBufferChannel.trySend(processedSamples)
                                droppedAudioChunks++
                                if (droppedAudioChunks == 1L || droppedAudioChunks % 50L == 0L) {
                                    Log.w(TAG, "Audio buffer full: dropped $droppedAudioChunks oldest chunk(s) so far; recognizer is falling behind")
                                }
                            }

                            if (processedSamples.isNotEmpty()) debugRecorder?.write(processedSamples)
                            for (sent in processedSamples) {
                                statSentSq += sent * sent
                                if (kotlin.math.abs(sent) >= 0.98f) statClipped++
                            }
                            statSentSamples += processedSamples.size
                            if (statRawSamples >= 16000 * 5) {
                                fun dbfs(sq: Double, count: Int) = if (sq <= 0.0 || count == 0) -120.0 else 10 * kotlin.math.log10(sq / count)
                                // How much quieter the noise remover made the audio, and its cost
                                val noiseStats = noiseReducer?.takeStats()
                                val noiseText = if (noiseStats == null || noiseReductionLevel == NoiseReduction.OFF) "off"
                                    else String.format(java.util.Locale.US, "%s %.1f dB, %.1f ms per s",
                                        noiseReductionLevel.label, noiseStats.reductionDb, noiseStats.msPerSecond)
                                Log.i(TAG, String.format(java.util.Locale.US,
                                    "Input level (5 s): captured %.1f dBFS (peak %.1f), noise removal %s, sent to recognizer %.1f dBFS, clipped %.2f%%, dropped chunks %d",
                                    dbfs(statRawSq, statRawSamples),
                                    if (statPeak > 0f) 20 * kotlin.math.log10(statPeak.toDouble()) else -120.0,
                                    noiseText,
                                    dbfs(statSentSq, statSentSamples),
                                    if (statSentSamples > 0) 100.0 * statClipped / statSentSamples else 0.0,
                                    droppedAudioChunks))
                                statRawSamples = 0; statSentSamples = 0; statRawSq = 0.0; statSentSq = 0.0; statPeak = 0f; statClipped = 0
                            }

                            // Calculate RMS dB for UI visualizer
                            if (processedSamples.isNotEmpty()) {
                                _liveAudioDb.value = AudioUtils.calculateDbLevel(processedSamples)
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error in audio reading loop", e)
                    NotificationHelper.showErrorNotification(
                        this@AudioCaptureService,
                        "Audio Stream Interrupted",
                        "The audio capture stream encountered an error: ${e.localizedMessage}"
                    )
                } finally {
                    try {
                        record.stop()
                        record.release()
                    } catch (_: Exception) {}
                    try { debugRecorder?.close() } catch (_: Exception) {}
                    noiseReducer?.release()
                    // The last speech is flushed once the consumer has fed everything (below)
                    audioBufferChannel.close()
                    _liveAudioDb.value = 0f
                }
            }

            pendingDrains.incrementAndGet()
            audioCaptureThread.start()

            try {
                // Keep the captureJob coroutine active while capturing
                while (isCapturing && isActive && audioCaptureThread.isAlive) {
                    kotlinx.coroutines.delay(200)
                }
                if (isCapturing && isActive) {
                    // The audio thread ended by itself (read error or exception): end this capture
                    // the way Stop does, instead of staying "running" with no audio and a wake lock
                    Log.w(TAG, "Audio thread ended unexpectedly; stopping capture")
                    mainHandler.post {
                        if (captureGeneration == generation && isCapturing) stopCapture()
                    }
                }
            } finally {
                audioCaptureThread.interrupt()
                // End the capture in order, also when Stop cancelled this job: the audio thread
                // closes the channel, the consumer feeds the audio captured before Stop, then the
                // last sentence is flushed, and only then is the engine told the capture ended.
                // (Flushing from the audio thread while the consumer was still feeding let a
                // chunk in after the flush, into the next capture.) The flush can wait for the
                // model, so it runs on an IO thread.
                try {
                    withContext(NonCancellable + Dispatchers.IO) {
                        try {
                            audioCaptureThread.join(AUDIO_THREAD_END_WAIT_MS)
                        } catch (_: InterruptedException) {
                        }
                        // Normally already closed by the audio thread; closing again does nothing
                        audioBufferChannel.close()
                        if (withTimeoutOrNull(DRAIN_WAIT_MS) { decodingConsumerJob.join() } == null) {
                            Log.w(TAG, "Recognizer still busy with audio from before Stop; skipping the rest")
                            decodingConsumerJob.cancelAndJoin()
                        }
                        // Must not throw out of this cleanup
                        try {
                            speechEngine.flushCurrentSegment()
                        } catch (t: Throwable) {
                            Log.e(TAG, "Could not flush the last speech", t)
                        }
                        speechEngine.endCapture()
                        if (droppedAudioChunks > 0) {
                            Log.w(TAG, "Capture ended with $droppedAudioChunks dropped audio chunk(s)")
                        }
                    }
                } finally {
                    pendingDrains.decrementAndGet()
                    mainHandler.post { onDrainFinished() }
                }
            }
        }
    }

    private fun stopServiceWhenDrained() {
        if (pendingDrains.get() > 0) {
            stopWhenDrained = true
            Log.i(TAG, "Stop: finishing the speech captured before Stop, then stopping the service")
            return
        }
        releaseWakeLock()
        stopSelf()
    }

    private fun onDrainFinished() {
        if (stopWhenDrained && pendingDrains.get() == 0 && !isCapturing) {
            stopWhenDrained = false
            releaseWakeLock()
            stopSelf()
        }
    }

    /**
     * Loads the noise remover for this capture, fetching its 0.5 MB model first if needed.
     * Returns null when noise removal is off, or its model is missing or can't be loaded; the
     * audio is then used as it is.
     */
    private suspend fun createNoiseReducer(): NoiseReducer? {
        if (noiseReductionLevel == NoiseReduction.OFF) return null
        val modelManager = getModelManager(this)
        if (!modelManager.isDenoiserAllowed()) {
            Log.w(TAG, "Noise removal is off: it crashed on this phone before")
            return null
        }
        if (!modelManager.isDenoiserInstalled() && !triedDenoiserDownload) {
            triedDenoiserDownload = true
            try {
                withContext(Dispatchers.IO) { modelManager.ensureDenoiserInstalled() }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.w(TAG, "Noise remover download failed; starting without it: ${e.message}")
            }
        }
        if (!modelManager.isDenoiserInstalled()) return null
        return try {
            // A crash while loading turns noise removal off on the next start (see ModelManager)
            modelManager.beginDenoiserLoad()
            try {
                NoiseReducer.loadGtcrn(modelManager.denoiserModelFile())
            } finally {
                modelManager.endDenoiserLoad()
            }.also { Log.i(TAG, "Noise removal on (${noiseReductionLevel.label})") }
        } catch (t: Throwable) {
            Log.e(TAG, "Could not load the noise remover; starting without it", t)
            null
        }
    }

    private fun stopCapture(calledFromDestroy: Boolean = false) {
        isCapturing = false
        captureJob?.cancel()
        captureJob = null

        try {
            audioRecord?.stop()
            audioRecord?.release()
        } catch (_: Exception) {}
        audioRecord = null

        try {
            projectionCallback?.let { mediaProjection?.unregisterCallback(it) }
            mediaProjection?.stop()
        } catch (_: Exception) {}
        mediaProjection = null
        projectionCallback = null

        _liveAudioDb.value = 0f
        _isServiceRunning.value = false

        // The floating window that Start opened closes with every kind of stop: the app's Stop,
        // the notification, the tile, a failed start, or the audio ending by itself. Asked
        // while still a foreground service, so the start is never refused as a background start.
        if (isAutoOverlayEnabled && com.example.overlay.FloatingSubtitleService.isOverlayActive.value) {
            try {
                startService(Intent(this, com.example.overlay.FloatingSubtitleService::class.java).apply {
                    action = com.example.overlay.FloatingSubtitleService.ACTION_STOP_OVERLAY
                })
            } catch (e: Exception) {
                Log.w(TAG, "Could not close the floating window: ${e.message}")
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }

        // BUG 12 FIX: Stop the service so it doesn't linger as an invisible background service.
        // Guard against double-call when invoked from onDestroy() (Android already handles teardown).
        if (calledFromDestroy) {
            releaseWakeLock()
        } else {
            stopServiceWhenDrained()
        }
    }

    override fun onDestroy() {
        stopCapture(calledFromDestroy = true)
        serviceScope.cancel()
        super.onDestroy()
    }
}
