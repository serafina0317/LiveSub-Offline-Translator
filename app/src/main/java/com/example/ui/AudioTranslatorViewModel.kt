package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.util.Log
import com.example.asr.AsrModelConfig
import com.example.asr.ModelDownloadState
import com.example.asr.ModelManager
import com.example.asr.SpeechRecognizerEngine
import com.example.asr.SpeechValidator
import com.example.data.AppDatabase
import com.example.data.SubtitleItem
import com.example.data.SubtitleStore
import com.example.data.TranscriptEntity
import java.io.File
import com.example.overlay.FloatingSubtitleService
import com.example.service.AudioCaptureService
import com.example.translate.LocalTranslatorEngine
import com.example.translate.SubtitleOrderGate
import com.example.translate.SupportedLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AudioTranslatorViewModel(application: Application) : AndroidViewModel(application) {

    private val context: Context get() = getApplication()
    val modelManager: ModelManager = AudioCaptureService.getModelManager(context)
    val voskModelStore: com.example.asr.VoskModelStore = AudioCaptureService.getVoskModelStore(context)
    val speechEngine: SpeechRecognizerEngine = AudioCaptureService.getSpeechEngine(context)
    val translatorEngine: LocalTranslatorEngine = AudioCaptureService.getTranslatorEngine(context)
    private val transcriptDao = AppDatabase.getInstance(context).transcriptDao()
    val settingsRepository = com.example.data.SettingsRepository(context)

    // Persistent App Settings Flow
    val appSettings: StateFlow<com.example.data.AppSettings> = settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.example.data.AppSettings())

    // Service capture state
    val isCapturing: StateFlow<Boolean> = AudioCaptureService.isServiceRunning
    val audioLevelDb: StateFlow<Float> = AudioCaptureService.liveAudioDb

    // ASR & bundled model state
    val asrDownloadState: StateFlow<ModelDownloadState> = modelManager.downloadState
    val bundledInitState: StateFlow<com.example.asr.BundledModelState> = modelManager.bundledInitState
    val asrBundledError: StateFlow<String?> = modelManager.asrBundledError
    val mtBundledError: StateFlow<String?> = modelManager.mtBundledError
    val isMtReady: StateFlow<Boolean> = modelManager.isMtReady
    val selectedAsrModel: StateFlow<AsrModelConfig> = modelManager.selectedModel

    fun retryBundledExtraction() {
        modelManager.retryBundledExtraction()
    }
    val activeAsrDownloadId: StateFlow<String?> = modelManager.activeDownloadId
    val availableAsrModels: List<AsrModelConfig> = modelManager.availableModels
    // The model each latency uses, and the model of the latest download attempt
    val chosenAsrModelIds: StateFlow<Map<com.example.asr.RecognitionMode, String>> = modelManager.chosenModelIds
    val lastAsrDownloadId: StateFlow<String?> = modelManager.lastDownloadId

    // False once the startup scan has run and the selected model is not on disk.
    // Starts true so the "no model installed" hint does not flash before the scan finishes.
    val isSelectedAsrModelInstalled: StateFlow<Boolean> = combine(
        modelManager.hasScannedModels,
        modelManager.readyModelIds,
        modelManager.selectedModel,
        voskModelStore.selectedId
    ) { scanned, ready, selected, voskId -> voskId != null || !scanned || selected.id in ready }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val selectedSpeechModelName: StateFlow<String> = combine(
        modelManager.selectedModel,
        voskModelStore.models,
        voskModelStore.selectedId
    ) { sherpa, voskModels, voskId ->
        voskModels.firstOrNull { it.id == voskId }?.name ?: sherpa.name
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), modelManager.selectedModel.value.name)

    fun initializeSpeechRecognizer() {
        viewModelScope.launch(Dispatchers.IO) {
            // Wait until bundled model extraction & startup scan complete so we never show
            // a false "ASR model not installed" error while extracting assets on first launch.
            if (!modelManager.hasScannedModels.value) return@launch
            speechEngine.spokenLanguageHint = sourceLanguage.value.takeUnless { it.isAutoDetect }?.code
            if (voskModelStore.selected() == null && !modelManager.isSelectedModelReady()) {
                Log.w("AudioTranslatorViewModel", "Cannot initialize speech recognizer: selected model ${modelManager.selectedModel.value.id} is not installed")
                return@launch
            }
            if (speechEngine.initEngine()) {
                if (_errorMessage.value?.contains("ASR") == true || _errorMessage.value?.contains("模型") == true) {
                    _errorMessage.value = null
                }
            }
        }
    }

    // Translation engine state
    val sourceLanguage: StateFlow<SupportedLanguage> = translatorEngine.sourceLanguage
    val targetLanguage: StateFlow<SupportedLanguage> = translatorEngine.targetLanguage
    val translationEngineType: StateFlow<com.example.translate.TranslationEngineType> = translatorEngine.translationEngineType
    val availableLanguages: List<SupportedLanguage> = translatorEngine.availableLanguages
    val targetAvailableLanguages: List<SupportedLanguage> = translatorEngine.targetAvailableLanguages
    val downloadedLanguages: StateFlow<Set<String>> = translatorEngine.downloadedLanguages
    val downloadingPacks: StateFlow<Map<String, Int>> = translatorEngine.downloadingPacks
    val lastDetectedLanguage: StateFlow<String?> = translatorEngine.lastDetectedLanguage

    fun setTranslationEngine(type: com.example.translate.TranslationEngineType) {
        translatorEngine.setTranslationEngine(type)
        viewModelScope.launch {
            settingsRepository.updateTranslationEngine(type.code)
        }
    }

    fun downloadChineseOfflinePacks() {
        translatorEngine.downloadChineseOfflinePacks()
    }

    fun isBuiltInOfflineTranslatorReady(): Boolean =
        translatorEngine.isBuiltInOfflineTranslatorReady()

    // Offloaded storage and readiness state flows (prevent Choreographer frame drops)
    val availableStorageMb: StateFlow<Long> = modelManager.availableStorageMb
    val readyModelIds: StateFlow<Set<String>> = modelManager.readyModelIds

    fun getAvailableStorageMb(): Long = modelManager.getAvailableStorageMb()

    fun downloadSingleLanguagePack(langCode: String) {
        val availableMb = getAvailableStorageMb()
        if (availableMb < 50L) {
            val error = "Insufficient storage: At least 50MB of free space is required to download this language pack (Available: ${availableMb}MB)."
            showError(error)
            return
        }
        translatorEngine.startLanguagePackDownload(langCode)
    }

    fun deleteLanguageModel(langCode: String) {
        viewModelScope.launch {
            translatorEngine.deleteLanguageModel(langCode)
        }
    }

    // Translation of the sentence still being spoken (empty once that sentence is final)
    private val _liveDraftTranslation = MutableStateFlow("")
    val liveDraftTranslation: StateFlow<String> = _liveDraftTranslation.asStateFlow()

    val livePartialSpeech: StateFlow<String> = speechEngine.partialTextFlow

    // The chosen phrase model can't keep up on this phone (shown as a warning while capturing)
    val isSpeechModelTooSlow: StateFlow<Boolean> = speechEngine.isFallingBehind

    // Floating overlay window state
    val isFloatingOverlayActive: StateFlow<Boolean> = com.example.overlay.FloatingSubtitleService.isOverlayActive
    val isOverlayLocked: StateFlow<Boolean> = FloatingSubtitleService.currentSettings
        .map { it.isClickThroughLocked }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    // Single source of truth for both main timeline and floating overlay
    val subtitleItems: StateFlow<List<SubtitleItem>> = SubtitleStore.items

    fun clearSubtitles() {
        SubtitleStore.clear()
        _sessionHistory.value = emptyList()
        _liveDraftTranslation.value = ""
    }

    fun setOverlayClickThroughLocked(locked: Boolean) {
        val current = FloatingSubtitleService.currentSettings.value
        FloatingSubtitleService.updateSettings(current.copy(isClickThroughLocked = locked))
        if (FloatingSubtitleService.isOverlayActive.value) {
            val intent = Intent(context, FloatingSubtitleService::class.java).apply {
                action = if (locked) {
                    FloatingSubtitleService.ACTION_LOCK_OVERLAY
                } else {
                    FloatingSubtitleService.ACTION_UNLOCK_OVERLAY
                }
            }
            context.startService(intent)
        }
    }

    fun getModelFolderSizeMb(subdir: String): Long {
        val dir = File(context.filesDir, "models/$subdir")
        if (!dir.exists()) return 0L
        var bytes = 0L
        dir.walkTopDown().forEach { file ->
            if (file.isFile) bytes += file.length()
        }
        return bytes / (1024L * 1024L)
    }

    // Capture mode toggle (Internal Media vs Microphone)
    private val _isMicMode = MutableStateFlow(false)
    val isMicMode: StateFlow<Boolean> = _isMicMode.asStateFlow()

    // In-app error banner
    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    // "Language pack not downloaded (Japanese → English)" from the latest result, shown as a
    // banner while a pack is still missing. Subtitles never show it (it is not a translation).
    private val _packMissingMessage = MutableStateFlow<String?>(null)
    val translationPackWarning: StateFlow<String?> = combine(_packMissingMessage, translatorEngine.isModelMissing) { message, missing ->
        message.takeIf { missing }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    // Rejects translation results that are older than what is shown, or a partial arriving
    // after the final of the same utterance.
    private val subtitleOrderGate = SubtitleOrderGate()

    // Ephemeral in-memory live session history (up to 400 lines, never persisted to disk, cleared on Stop)
    private val _sessionHistory = MutableStateFlow<List<TranscriptEntity>>(emptyList())
    val transcriptHistory: StateFlow<List<TranscriptEntity>> = _sessionHistory.asStateFlow()
    private var nextSessionItemId = 1L

    init {
        viewModelScope.launch { settingsRepository.applyTunedDefaultsOnce() }

        // Automatically initialize the speech engine once bundled offline models finish extracting & scanning
        viewModelScope.launch {
            modelManager.hasScannedModels.collect { scanned ->
                if (scanned) {
                    initializeSpeechRecognizer()
                }
            }
        }

        // Recognized speech is shown from speechEngine.partialTextFlow and translated by the
        // capture service's process-wide pipeline (AudioCaptureService.ensurePipeline).

        // Collect completed translations for live UI display. Only real translations are shown
        // as translated text; status results ("Detecting language…", "Translation unavailable",
        // a missing pack) never are. A missing pack is reported in a banner instead.
        viewModelScope.launch {
            translatorEngine.translationFlow.collect { result ->
                if (!SpeechValidator.isGenuineSpeech(result.originalText) || !subtitleOrderGate.accept(result)) return@collect
                if (result.status.isTranslation) {
                    _packMissingMessage.value = null
                    _liveDraftTranslation.value = if (result.isFinal) "" else result.translatedText
                    if (result.isFinal) {
                        val entry = TranscriptEntity(
                            id = nextSessionItemId++,
                            originalText = result.originalText,
                            translatedText = result.translatedText,
                            sourceLanguage = result.sourceLangCode,
                            targetLanguage = result.targetLangCode,
                            timestamp = result.timestamp
                        )
                        _sessionHistory.value = (listOf(entry) + _sessionHistory.value).take(400)
                    }
                } else {
                    if (result.status == com.example.translate.TranslationStatus.PACK_MISSING) {
                        _packMissingMessage.value = result.translatedText
                    }
                    _liveDraftTranslation.value = ""
                }
            }
        }

        // Collect speech recognizer engine states to show in-app error banners (e.g. uninitialized ASR model)
        viewModelScope.launch {
            speechEngine.engineState.collect { state ->
                when (state) {
                    is com.example.asr.RecognizerState.Error -> {
                        _errorMessage.value = state.message
                    }
                    else -> {
                        if (_errorMessage.value?.contains("ASR") == true) {
                            _errorMessage.value = null
                        }
                    }
                }
            }
        }

        // Collect service-level error messages to show in-app error banners
        viewModelScope.launch {
            com.example.service.AudioCaptureService.serviceErrorMessage.collect { error ->
                if (error != null) {
                    _errorMessage.value = error
                }
            }
        }

        // Keep local engines and floating overlay settings synchronized with persisted AppSettings
        viewModelScope.launch {
            settingsRepository.settingsFlow.collect { settings ->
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

                val currentFloating = FloatingSubtitleService.currentSettings.value
                val updatedFloating = currentFloating.copy(
                    fontSizeSp = settings.fontSizeSp,
                    opacity = settings.overlayOpacity,
                    textOpacity = settings.textOpacity,
                    englishColorArgb = settings.englishColorArgb,
                    chineseColorArgb = settings.chineseColorArgb,
                    backgroundColorArgb = settings.backgroundColorArgb,
                    showBorder = settings.showBorder,
                    borderColorArgb = settings.borderColorArgb,
                    displayMode = com.example.overlay.SubtitleDisplayMode.fromCode(settings.displayMode),
                    maxSubtitleLines = settings.maxDisplayLines,
                    maxLines = settings.maxDisplayLines,
                    showOriginal = settings.showOriginalSpeech,
                    lingerTimeSeconds = settings.subtitleLingerTimeSeconds,
                    isTextOutlineShadowEnabled = settings.isTextOutlineShadowEnabled,
                    isTextStrokeEnabled = settings.isTextStrokeEnabled,
                    doubleTapLockEnabled = settings.doubleTapLockEnabled,
                    textShadowRadius = settings.textShadowRadius,
                    style = com.example.overlay.SubtitleStyle.fromCode(settings.subtitleStyle),
                    widthDp = settings.overlayWidthDp,
                    isNoiseReductionEnabled = settings.noiseReduction != com.example.audio.NoiseReduction.OFF.code,
                    bottomLineEnglishOnly = settings.bottomLineEnglishOnly,
                    translationEngine = com.example.translate.TranslationEngineType.fromCode(settings.translationEngine),
                    rollUpHistory = settings.rollUpHistory,
                    alignment = com.example.overlay.SubtitleAlignment.fromCode(settings.subtitleAlignment)
                )
                FloatingSubtitleService.updateSettings(updatedFloating)
            }
        }
    }

    fun toggleMicMode(enabled: Boolean) {
        _isMicMode.value = enabled
    }

    fun stopCaptureForSwitch() {
        val intent = Intent(context, AudioCaptureService::class.java).apply {
            action = AudioCaptureService.ACTION_STOP_CAPTURE
        }
        context.startService(intent)
    }

    fun startInternalCapture(resultCode: Int, data: Intent) {
        _isMicMode.value = false
        val intent = Intent(context, AudioCaptureService::class.java).apply {
            action = AudioCaptureService.ACTION_START_INTERNAL_CAPTURE
            putExtra(AudioCaptureService.EXTRA_RESULT_CODE, resultCode)
            putExtra(AudioCaptureService.EXTRA_RESULT_DATA, data)
            putExtra(AudioCaptureService.EXTRA_MEDIA_PROJECTION_DATA, data)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun startMicCapture() {
        _isMicMode.value = true
        val intent = Intent(context, AudioCaptureService::class.java).apply {
            action = AudioCaptureService.ACTION_START_MIC_CAPTURE
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun stopCapture() {
        val intent = Intent(context, AudioCaptureService::class.java).apply {
            action = AudioCaptureService.ACTION_STOP_CAPTURE
        }
        context.startService(intent)
        // Ephemeral history: wipe in-memory session subtitles immediately on stop
        SubtitleStore.clear()
        _sessionHistory.value = emptyList()
        _liveDraftTranslation.value = ""
        if (appSettings.value.isAutoOverlayEnabled && isFloatingOverlayActive.value) {
            stopFloatingOverlay()
        }
    }

    fun downloadAsrModel(model: AsrModelConfig) {
        val availableMb = modelManager.getAvailableStorageMb()
        if (availableMb < 150L) {
            val error = "Insufficient storage: At least 150MB of free space is required to download offline models (Available: ${availableMb}MB)."
            showError(error)
            return
        }
        viewModelScope.launch {
            modelManager.downloadModelInBackground(model).join()
            // Load it now if it is the selected model
            initializeSpeechRecognizer()
        }
    }

    fun deleteAsrModel(model: AsrModelConfig) {
        viewModelScope.launch {
            modelManager.deleteModel(model)
            withContext(Dispatchers.IO) { speechEngine.onModelDeleted(model.id) }
            // deleteModel may have switched the selection to another installed model
            initializeSpeechRecognizer()
        }
    }

    // Speed (streaming, word by word) or Accuracy (whole phrases). Each remembers its own model.
    val recognitionMode: StateFlow<com.example.asr.RecognitionMode> = modelManager.mode

    fun setRecognitionMode(mode: com.example.asr.RecognitionMode) {
        voskModelStore.select(null)
        modelManager.setMode(mode)
        // Load that mode's model now if installed (no-op during capture; applies on next start)
        initializeSpeechRecognizer()
    }

    fun selectAsrModel(model: AsrModelConfig) {
        voskModelStore.select(null)
        modelManager.selectModel(model)
        // Load the new selection now if it is installed (no-op during capture; it then
        // takes effect on the next start).
        initializeSpeechRecognizer()
    }


    fun importVoskModel(uri: android.net.Uri, fileName: String?) {
        viewModelScope.launch {
            val imported = voskModelStore.importZip(uri, fileName)
            if (imported) initializeSpeechRecognizer()
        }
    }

    fun selectVoskModel(modelId: String?) {
        voskModelStore.select(modelId)
        initializeSpeechRecognizer()
    }

    fun deleteVoskModel(modelId: String) {
        viewModelScope.launch {
            voskModelStore.delete(modelId)
            if (voskModelStore.selectedId.value == null) initializeSpeechRecognizer()
        }
    }

    fun setSourceLanguage(lang: SupportedLanguage) {
        _packMissingMessage.value = null
        translatorEngine.setSourceLanguage(lang)
        // Re-lock Accuracy-mode models to the new spoken language (rebuilt only if it changed)
        initializeSpeechRecognizer()
    }

    fun setTargetLanguage(lang: SupportedLanguage) {
        _packMissingMessage.value = null
        translatorEngine.setTargetLanguage(lang)
    }

    fun swapLanguages() {
        _packMissingMessage.value = null
        translatorEngine.swapLanguages()
        // The spoken language changed: re-lock phrase models to it, as setSourceLanguage does
        initializeSpeechRecognizer()
    }

    fun clearHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            transcriptDao.clearAll()
        }
    }

    fun deleteHistoryItem(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            transcriptDao.deleteById(id)
        }
    }

    fun restoreHistoryItem(item: com.example.data.TranscriptEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            transcriptDao.insert(item)
        }
    }

    fun startFloatingOverlay() {
        val intent = Intent(context, com.example.overlay.FloatingSubtitleService::class.java).apply {
            action = com.example.overlay.FloatingSubtitleService.ACTION_START_OVERLAY
        }
        context.startService(intent)
    }

    fun stopFloatingOverlay() {
        val intent = Intent(context, com.example.overlay.FloatingSubtitleService::class.java).apply {
            action = com.example.overlay.FloatingSubtitleService.ACTION_STOP_OVERLAY
        }
        context.startService(intent)
    }

    fun dismissError() {
        _errorMessage.value = null
    }

    fun showError(message: String) {
        _errorMessage.value = message
    }
}
