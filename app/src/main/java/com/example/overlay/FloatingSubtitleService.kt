package com.example.overlay

import android.app.AppOpsManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.os.Process
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.asr.SpeechValidator
import com.example.data.AppSettings
import com.example.data.SettingsRepository
import com.example.data.SubtitleStore
import com.example.service.AudioCaptureService
import com.example.service.NotificationHelper
import com.example.translate.SubtitleOrderGate
import com.example.ui.components.FrostedOverlaySettingsModal
import com.example.ui.components.SubtitleOverlay
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

class OverlayLifecycleOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    fun onCreate() {
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun onDestroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
    }
}

class FloatingSubtitleService : Service() {

    private var windowManager: WindowManager? = null
    private var overlayRootView: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    // Independent centered WindowManager view for the floating settings modal (never shifts subtitle bar!)
    private var settingsOverlayView: View? = null
    private var overlayLifecycleOwner: OverlayLifecycleOwner? = null

    private val serviceScope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private var translationCollectJob: Job? = null
    private var partialCollectJob: Job? = null
    private var settingsCollectJob: Job? = null
    private var modeCollectJob: Job? = null

    private val subtitleOrderGate = SubtitleOrderGate()
    private val subtitleEvents = Channel<OverlaySubtitle>(capacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    private val _floatingPartialText = MutableStateFlow("")
    val floatingPartialText: StateFlow<String> = _floatingPartialText.asStateFlow()

    // Independent Portrait & Landscape geometry memory
    private var latestAppSettings: AppSettings = AppSettings()
    private var hasAppliedInitialBounds = false

    companion object {
        const val ACTION_START_OVERLAY = "com.example.action.START_OVERLAY"
        const val ACTION_STOP_OVERLAY = "com.example.action.STOP_OVERLAY"
        const val ACTION_LOCK_OVERLAY = "com.example.action.LOCK_OVERLAY"
        const val ACTION_UNLOCK_OVERLAY = "com.example.action.UNLOCK_OVERLAY"

        private const val MIN_WINDOW_WIDTH_DP = 200

        private val _isOverlayActive = MutableStateFlow(false)
        val isOverlayActive: StateFlow<Boolean> = _isOverlayActive.asStateFlow()

        private val _currentSettings = MutableStateFlow(OverlaySettings())
        val currentSettings: StateFlow<OverlaySettings> = _currentSettings.asStateFlow()

        fun updateSettings(newSettings: OverlaySettings) {
            _currentSettings.value = newSettings
        }

        private val settingsSaveScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        private var settingsSaveJob: Job? = null
        private const val SETTINGS_SAVE_DELAY_MS = 250L
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        overlayLifecycleOwner = OverlayLifecycleOwner().also { it.onCreate() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_OVERLAY -> {
                if (!hasOverlayPermission()) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                showOverlay()
            }
            ACTION_LOCK_OVERLAY -> {
                setClickThroughLocked(true)
            }
            ACTION_UNLOCK_OVERLAY -> {
                setClickThroughLocked(false)
            }
            else -> {
                removeOverlay()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun hasOverlayPermission(): Boolean {
        if (Settings.canDrawOverlays(this)) return true
        val appOps = getSystemService(AppOpsManager::class.java) ?: return false
        return appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
            Process.myUid(),
            packageName
        ) == AppOpsManager.MODE_ALLOWED
    }

    private fun isLandscape(): Boolean =
        resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applySavedBoundsForCurrentOrientation()
    }

    /** Applies the saved (x, y, width) for the current orientation, safely clamped on screen. */
    private fun applySavedBoundsForCurrentOrientation() {
        val params = layoutParams ?: return
        val wm = windowManager ?: return
        val view = overlayRootView ?: return
        val s = latestAppSettings
        val landscape = isLandscape()
        val savedW = if (landscape) s.landscapeWidthDp else s.portraitWidthDp
        val savedX = if (landscape) s.landscapeX else s.portraitX
        val savedY = if (landscape) s.landscapeY else s.portraitY

        val metrics = resources.displayMetrics
        val targetWidth = if (savedW > 0) clampWidth(dpToPx(savedW)) else defaultWindowWidth()
        params.width = targetWidth

        val viewH = if (view.height > 0) view.height else dpToPx(130)
        val minX = dpToPx(6)
        val maxX = (metrics.widthPixels - targetWidth - dpToPx(6)).coerceAtLeast(minX)
        val minY = dpToPx(24)
        val maxY = (metrics.heightPixels - viewH - dpToPx(36)).coerceAtLeast(minY)

        params.x = if (savedX >= 0) savedX.coerceIn(minX, maxX) else ((metrics.widthPixels - targetWidth) / 2).coerceIn(minX, maxX)
        // Default initial Y in the upper-middle of the screen so it NEVER covers bottom Start/Stop controls
        val defaultY = (metrics.heightPixels * 0.24f).toInt()
        params.y = if (savedY >= 0) savedY.coerceIn(minY, maxY) else defaultY.coerceIn(minY, maxY)

        try {
            wm.updateViewLayout(view, params)
        } catch (_: Exception) {}
    }

    /** Toggles FLAG_NOT_TOUCHABLE for true click-through lock and updates notification action. */
    private fun setClickThroughLocked(locked: Boolean) {
        val params = layoutParams
        val wm = windowManager
        val view = overlayRootView
        _currentSettings.value = _currentSettings.value.copy(isLocked = locked)
        if (params != null && wm != null && view != null) {
            params.flags = if (locked) {
                params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            } else {
                params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            }
            try {
                wm.updateViewLayout(view, params)
            } catch (_: Exception) {}
        }
        if (AudioCaptureService.isServiceRunning.value) {
            NotificationHelper.updateCaptureNotification(this, isOverlayLocked = locked)
        }
    }

    private fun showOverlay() {
        if (overlayRootView != null) return
        _currentSettings.value = _currentSettings.value.copy(isPaused = false, isLocked = false)
        hasAppliedInitialBounds = false

        val wm = windowManager ?: return
        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val metrics = resources.displayMetrics
        val initialWidth = defaultWindowWidth()
        val params = WindowManager.LayoutParams(
            initialWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = ((metrics.widthPixels - initialWidth) / 2).coerceAtLeast(dpToPx(6))
            y = (metrics.heightPixels * 0.24f).toInt().coerceAtLeast(dpToPx(48))
        }
        layoutParams = params

        val lifecycleOwner = overlayLifecycleOwner ?: return
        val composeView = ComposeView(this).apply {
            filterTouchesWhenObscured = true
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        }

        composeView.setViewTreeLifecycleOwner(lifecycleOwner)
        composeView.setViewTreeViewModelStoreOwner(lifecycleOwner)
        composeView.setViewTreeSavedStateRegistryOwner(lifecycleOwner)

        composeView.setContent {
            MyApplicationTheme {
                val items by SubtitleStore.items.collectAsStateWithLifecycle()
                val settings by currentSettings.collectAsStateWithLifecycle()
                val isListening by AudioCaptureService.isServiceRunning.collectAsStateWithLifecycle()

                SubtitleOverlay(
                    items = items,
                    isListening = isListening,
                    settings = settings,
                    onSettingsChanged = { newSettings -> persistOverlaySettings(newSettings) },
                    onOpenSettingsModal = { showSettingsModal() },
                    onToggleClickThroughLock = { locked -> setClickThroughLocked(locked) },
                    onClose = { stopCaptureAndClose() },
                    onMove = { dx, dy -> moveWindowBy(dx.toInt(), dy.toInt()) },
                    onMoveEnd = {
                        snapWindowToEdges()
                        saveCurrentOrientationBounds()
                    },
                    onResizeWidth = { dx -> resizeWindowBy(dx.toInt()) },
                    onResizeEnd = {
                        isResizing = false
                        saveCurrentOrientationBounds()
                    },
                    onControlsVisibilityChanged = { visible, controlsHeightPx ->
                        moveWindowBy(0, if (visible) -controlsHeightPx else controlsHeightPx)
                    }
                )
            }
        }

        overlayRootView = composeView
        composeView.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop) moveWindowBy(0, 0)
        }

        try {
            wm.addView(composeView, params)
            _isOverlayActive.value = true
            startObservingTranscripts()
        } catch (e: Exception) {
            e.printStackTrace()
            stopSelf()
        }
    }

    private fun persistOverlaySettings(newSettings: OverlaySettings) {
        updateSettings(newSettings)
        settingsSaveJob?.cancel()
        settingsSaveJob = settingsSaveScope.launch {
            delay(SETTINGS_SAVE_DELAY_MS)
            try {
                SettingsRepository(applicationContext).updateOverlaySettings(
                    fontSizeSp = newSettings.fontSizeSp,
                    opacity = newSettings.opacity,
                    maxLines = newSettings.maxSubtitleLines,
                    showOriginal = newSettings.showOriginal,
                    lingerSeconds = newSettings.lingerTimeSeconds,
                    textShadow = newSettings.isTextOutlineShadowEnabled,
                    textShadowRadius = newSettings.textShadowRadius,
                    styleCode = newSettings.style.code,
                    rollUpHistory = newSettings.rollUpHistory,
                    alignmentCode = newSettings.alignment.code,
                    themeName = newSettings.theme.name,
                    textOpacity = newSettings.textOpacity,
                    displayModeCode = newSettings.displayMode.code,
                    englishColorArgb = newSettings.englishColorArgb,
                    chineseColorArgb = newSettings.chineseColorArgb,
                    backgroundColorArgb = newSettings.backgroundColorArgb,
                    showBorder = newSettings.showBorder,
                    borderColorArgb = newSettings.borderColorArgb
                )
            } catch (_: Exception) {}
        }
    }

    private fun stopCaptureAndClose() {
        dismissSettingsModal()
        val stopCaptureIntent = Intent(this@FloatingSubtitleService, AudioCaptureService::class.java).apply {
            action = AudioCaptureService.ACTION_STOP_CAPTURE
        }
        startService(stopCaptureIntent)
        removeOverlay()
        stopSelf()
    }

    /**
     * Opens the frosted settings modal in a completely independent centered WindowManager window,
     * leaving the subtitle bar's position, size, and saved Portrait/Landscape bounds untouched.
     */
    private fun showSettingsModal() {
        if (settingsOverlayView != null) {
            dismissSettingsModal()
            return
        }
        val wm = windowManager ?: return
        val lifecycleOwner = overlayLifecycleOwner ?: return

        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val metrics = resources.displayMetrics
        val modalWidth = (metrics.widthPixels * 0.90f).toInt().coerceAtMost(dpToPx(420))
        val modalParams = WindowManager.LayoutParams(
            modalWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        val modalView = ComposeView(this).apply {
            filterTouchesWhenObscured = true
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
        }
        modalView.setViewTreeLifecycleOwner(lifecycleOwner)
        modalView.setViewTreeViewModelStoreOwner(lifecycleOwner)
        modalView.setViewTreeSavedStateRegistryOwner(lifecycleOwner)

        modalView.setContent {
            MyApplicationTheme {
                val settings by currentSettings.collectAsStateWithLifecycle()
                FrostedOverlaySettingsModal(
                    settings = settings,
                    onSettingsChanged = { persistOverlaySettings(it) },
                    onBottomLineEnglishOnlyChanged = { enabled ->
                        updateSettings(settings.copy(bottomLineEnglishOnly = enabled))
                        settingsSaveScope.launch {
                            try {
                                SettingsRepository(applicationContext).updateBottomLineEnglishOnly(enabled)
                            } catch (_: Exception) {}
                        }
                    },
                    onNoiseReductionChanged = { enabled ->
                        val code = if (enabled) {
                            com.example.audio.NoiseReduction.NORMAL.code
                        } else {
                            com.example.audio.NoiseReduction.OFF.code
                        }
                        settingsSaveScope.launch {
                            try {
                                SettingsRepository(applicationContext).updateNoiseReduction(code)
                            } catch (_: Exception) {}
                        }
                    },
                    onTranslationEngineChanged = { engineType ->
                        AudioCaptureService.getTranslatorEngine(applicationContext).setTranslationEngine(engineType)
                        settingsSaveScope.launch {
                            try {
                                SettingsRepository(applicationContext).updateTranslationEngine(engineType.code)
                            } catch (_: Exception) {}
                        }
                    },
                    onLockClickThrough = {
                        dismissSettingsModal()
                        setClickThroughLocked(true)
                    },
                    onDismiss = { dismissSettingsModal() },
                    onClose = { stopCaptureAndClose() }
                )
            }
        }

        settingsOverlayView = modalView
        try {
            wm.addView(modalView, modalParams)
        } catch (e: Exception) {
            e.printStackTrace()
            settingsOverlayView = null
        }
    }

    private fun dismissSettingsModal() {
        try {
            settingsOverlayView?.let { view ->
                windowManager?.removeView(view)
            }
        } catch (_: Exception) {
        } finally {
            settingsOverlayView = null
        }
    }

    private fun startObservingTranscripts() {
        val translator = AudioCaptureService.getTranslatorEngine(this)
        val speech = AudioCaptureService.getSpeechEngine(this)

        settingsCollectJob?.cancel()
        settingsCollectJob = serviceScope.launch {
            try {
                SettingsRepository(this@FloatingSubtitleService).settingsFlow.collect { appSettings ->
                    latestAppSettings = appSettings
                    _currentSettings.value = _currentSettings.value.copy(
                        fontSizeSp = appSettings.fontSizeSp,
                        opacity = appSettings.overlayOpacity,
                        textOpacity = appSettings.textOpacity,
                        englishColorArgb = appSettings.englishColorArgb,
                        chineseColorArgb = appSettings.chineseColorArgb,
                        backgroundColorArgb = appSettings.backgroundColorArgb,
                        showBorder = appSettings.showBorder,
                        borderColorArgb = appSettings.borderColorArgb,
                        displayMode = SubtitleDisplayMode.fromCode(appSettings.displayMode),
                        maxSubtitleLines = appSettings.maxDisplayLines,
                        maxLines = appSettings.maxDisplayLines,
                        showOriginal = appSettings.showOriginalSpeech,
                        lingerTimeSeconds = appSettings.subtitleLingerTimeSeconds,
                        isTextOutlineShadowEnabled = appSettings.isTextOutlineShadowEnabled,
                        isTextStrokeEnabled = appSettings.isTextStrokeEnabled,
                        doubleTapLockEnabled = appSettings.doubleTapLockEnabled,
                        textShadowRadius = appSettings.textShadowRadius,
                        style = SubtitleStyle.fromCode(appSettings.subtitleStyle),
                        widthDp = appSettings.overlayWidthDp,
                        isNoiseReductionEnabled = appSettings.noiseReduction != com.example.audio.NoiseReduction.OFF.code,
                        bottomLineEnglishOnly = appSettings.bottomLineEnglishOnly,
                        translationEngine = com.example.translate.TranslationEngineType.fromCode(appSettings.translationEngine),
                        rollUpHistory = appSettings.rollUpHistory,
                        alignment = SubtitleAlignment.fromCode(appSettings.subtitleAlignment),
                        theme = OverlayTheme.entries.firstOrNull { it.name == appSettings.overlayTheme } ?: OverlayTheme.CINEMA_DARK
                    )
                    if (!hasAppliedInitialBounds && !isResizing) {
                        hasAppliedInitialBounds = true
                        applySavedBoundsForCurrentOrientation()
                    }
                }
            } catch (_: Exception) {}
        }

        modeCollectJob?.cancel()
        modeCollectJob = serviceScope.launch {
            AudioCaptureService.getModelManager(this@FloatingSubtitleService).mode.collect { mode ->
                _currentSettings.value = _currentSettings.value.copy(isAccuracyMode = mode == com.example.asr.RecognitionMode.ACCURACY)
            }
        }

        translationCollectJob?.cancel()
        translationCollectJob = serviceScope.launch(Dispatchers.Main.immediate) {
            translator.translationFlow.collect { result ->
                if (!_currentSettings.value.isPaused &&
                    result.status.isTranslation &&
                    SpeechValidator.isGenuineSpeech(result.originalText) &&
                    subtitleOrderGate.accept(result)
                ) {
                    val safeTranslation = if (SpeechValidator.isGenuineSpeech(result.translatedText)) result.translatedText else ""
                    subtitleEvents.trySend(OverlaySubtitle(result.originalText, safeTranslation, result.isFinal, result.utteranceId))
                }
            }
        }

        partialCollectJob?.cancel()
        partialCollectJob = serviceScope.launch(Dispatchers.Main.immediate) {
            speech.partialTextFlow.collect { partial ->
                if (!_currentSettings.value.isPaused) {
                    _floatingPartialText.value = if (SpeechValidator.isGenuineSpeech(partial)) partial else ""
                }
            }
        }
    }

    private fun removeOverlay() {
        dismissSettingsModal()
        try {
            overlayRootView?.let { view ->
                windowManager?.removeView(view)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            overlayRootView = null
            _floatingPartialText.value = ""
            _isOverlayActive.value = false
            if (_currentSettings.value.isLocked) {
                _currentSettings.value = _currentSettings.value.copy(isLocked = false)
                if (AudioCaptureService.isServiceRunning.value) {
                    NotificationHelper.updateCaptureNotification(this, isOverlayLocked = false)
                }
            }
        }
    }

    private var isResizing = false

    private fun defaultWindowWidth(): Int {
        val ratio = if (isLandscape()) 0.72f else 0.92f
        val maxDp = if (isLandscape()) 620 else 440
        return (resources.displayMetrics.widthPixels * ratio).toInt().coerceAtMost(dpToPx(maxDp))
    }

    private fun clampWidth(widthPx: Int): Int {
        val maxW = resources.displayMetrics.widthPixels - dpToPx(8)
        return widthPx.coerceIn(dpToPx(MIN_WINDOW_WIDTH_DP).coerceAtMost(maxW), maxW)
    }

    private fun moveWindowBy(dx: Int, dy: Int) {
        val p = layoutParams ?: return
        val w = windowManager ?: return
        val root = overlayRootView ?: return
        val metrics = resources.displayMetrics
        val viewW = root.width.takeIf { it > 0 } ?: p.width
        val viewH = root.height.takeIf { it > 0 } ?: dpToPx(120)
        val minX = dpToPx(4)
        val maxX = (metrics.widthPixels - viewW - dpToPx(4)).coerceAtLeast(minX)
        val minY = dpToPx(24)
        val maxY = (metrics.heightPixels - viewH - dpToPx(24)).coerceAtLeast(minY)
        p.x = (p.x + dx).coerceIn(minX, maxX)
        p.y = (p.y + dy).coerceIn(minY, maxY)
        try {
            w.updateViewLayout(root, p)
        } catch (_: Exception) {}
    }

    private fun snapWindowToEdges() {
        val p = layoutParams ?: return
        val w = windowManager ?: return
        val root = overlayRootView ?: return
        val viewW = root.width.takeIf { it > 0 } ?: p.width
        val minX = dpToPx(4)
        val maxX = (resources.displayMetrics.widthPixels - viewW - dpToPx(4)).coerceAtLeast(minX)
        val snapMargin = dpToPx(20)
        p.x = when {
            p.x < minX + snapMargin -> minX
            p.x > maxX - snapMargin -> maxX
            else -> p.x
        }
        try {
            w.updateViewLayout(root, p)
        } catch (_: Exception) {}
    }

    private fun resizeWindowBy(dx: Int) {
        val p = layoutParams ?: return
        isResizing = true
        val screenW = resources.displayMetrics.widthPixels
        val maxForPosition = screenW - p.x - dpToPx(4)
        setWindowWidth((p.width + dx).coerceAtMost(maxForPosition))
    }

    private fun setWindowWidth(widthPx: Int) {
        val p = layoutParams ?: return
        val w = windowManager ?: return
        val root = overlayRootView ?: return
        val newWidth = clampWidth(widthPx)
        if (newWidth == p.width) return
        p.width = newWidth
        val maxX = (resources.displayMetrics.widthPixels - newWidth - dpToPx(4)).coerceAtLeast(dpToPx(4))
        if (p.x > maxX) p.x = maxX
        try {
            w.updateViewLayout(root, p)
        } catch (_: Exception) {}
    }

    private fun saveCurrentOrientationBounds() {
        val p = layoutParams ?: return
        val widthDp = (p.width / resources.displayMetrics.density).toInt()
        val landscape = isLandscape()
        val x = p.x
        val y = p.y
        settingsSaveScope.launch {
            try {
                SettingsRepository(applicationContext).updateOverlayBounds(landscape, x, y, widthDp)
            } catch (_: Exception) {}
        }
    }

    private fun dpToPx(dp: Int): Int = (dp * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        translationCollectJob?.cancel()
        partialCollectJob?.cancel()
        settingsCollectJob?.cancel()
        modeCollectJob?.cancel()
        serviceScope.cancel()
        removeOverlay()
        overlayLifecycleOwner?.onDestroy()
        overlayLifecycleOwner = null
        super.onDestroy()
    }
}
