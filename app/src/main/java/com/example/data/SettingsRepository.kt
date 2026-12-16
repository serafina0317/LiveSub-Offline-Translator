package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "live_sub_settings")

/**
 * Defaults are tuned so quiet, soft or husky voices are still recognized and translated:
 * rumble filter on, quiet-voice boost on, noise gate off.
 */
data class AppSettings(
    // ---- Developer: audio ----
    val isVoiceIsolationEnabled: Boolean = true, // 80 Hz rumble filter
    val isQuietVoiceBoostEnabled: Boolean = true, // automatic gain for soft voices
    val noiseGateThreshold: Float = 0f, // 0 = off. Range 0.000 to 0.050

    // ---- Developer: recognition and translation ----
    val silenceEndpointDelay: Float = 1.10f, // seconds: Fast 0.65s / Standard 1.10s (default) / Slow 1.50s
    val maxUtteranceWindow: Float = 8.0f,    // seconds, 5 to 25 (soft-split safeguard)
    val noSpeechRestartDelay: Float = 1.2f, // seconds, 0.5 to 3.0: no words -> fresh stream
    val minSentenceLength: Float = 0.0f,    // seconds, 0 to 3: shortest sentence a pause may end
    val singleCharacterMode: Int = 0, // 0 join to next sentence, 1 drop, 2 keep as its own line
    val isSentenceJoiningEnabled: Boolean = true, // hold pieces until the sentence ends, then translate it whole
    val isNoiseTextFilterEnabled: Boolean = true, // drop text that looks like music or noise
    val languageIdConfidence: Float = 0.5f, // 0.30 to 0.90
    val isAntiFreezeWatchdogEnabled: Boolean = true,
    val isDebugAudioRecordingEnabled: Boolean = false, // saves recognizer input to files/debug

    // ---- User: recognition ----
    // NoiseReduction code: 0 off (default for video/game audio), 1 normal, 2 strong
    val noiseReduction: Int = com.example.audio.NoiseReduction.OFF.code,
    // Free translation engine code: 0 Smart Auto (Bing + OPUS-MT offline fallback)
    val translationEngine: Int = com.example.translate.TranslationEngineType.SMART_AUTO.code,
    // When true, bottom live line shows English only until finalized into upper zone
    val bottomLineEnglishOnly: Boolean = false,

    // ---- User: subtitles ----
    val subtitleLingerTimeSeconds: Float = 0.0f, // 0 = keep on screen
    val overlayOpacity: Float = 0.0f, // 0.00 to 0.90 (default 0% = pure borderless transparent)
    val textOpacity: Float = 1.0f, // 0.50 to 1.00
    val fontSizeSp: Float = 19.0f, // 12 to 30
    val englishColorArgb: Long = com.example.overlay.DEFAULT_ENGLISH_COLOR_ARGB,
    val chineseColorArgb: Long = com.example.overlay.DEFAULT_CHINESE_COLOR_ARGB,
    val backgroundColorArgb: Long = com.example.overlay.DEFAULT_BACKGROUND_COLOR_ARGB,
    val showBorder: Boolean = false,
    val borderColorArgb: Long = com.example.overlay.DEFAULT_BORDER_COLOR_ARGB,
    val maxDisplayLines: Int = 2, // 1 to MAX_OVERLAY_LINES
    // Roll-up style: past subtitles kept in memory (400 ephemeral sentences)
    val rollUpHistory: Int = com.example.overlay.DEFAULT_ROLL_UP_HISTORY,
    val displayMode: Int = com.example.overlay.SubtitleDisplayMode.BILINGUAL.code,
    val showOriginalSpeech: Boolean = true,
    val subtitleStyle: Int = 1,
    val subtitleAlignment: Int = com.example.overlay.SubtitleAlignment.CENTER.code,
    val overlayTheme: String = "",
    val isAutoOverlayEnabled: Boolean = true,
    val overlayWidthDp: Int = 0,
    // Independent Portrait & Landscape floating window geometry (-1 = unset)
    val portraitX: Int = -1,
    val portraitY: Int = -1,
    val portraitWidthDp: Int = 0,
    val landscapeX: Int = -1,
    val landscapeY: Int = -1,
    val landscapeWidthDp: Int = 0,

    // ---- Developer: subtitle rendering ----
    val isTextOutlineShadowEnabled: Boolean = true,
    val isTextStrokeEnabled: Boolean = false,
    val doubleTapLockEnabled: Boolean = false,
    val textShadowRadius: Float = 4.0f
)

class SettingsRepository(context: Context) {

    // Hold the application context so a repository created from a Service or Activity never keeps it alive
    private val appContext: Context = context.applicationContext ?: context

    companion object {
        private const val SETTINGS_VERSION = 3
    }

    private object PreferencesKeys {
        val KEY_VOICE_ISOLATION = booleanPreferencesKey("pref_voice_isolation")
        val KEY_NOISE_GATE = floatPreferencesKey("pref_noise_gate")
        val KEY_QUIET_BOOST = booleanPreferencesKey("pref_quiet_voice_boost")
        val KEY_NOISE_REDUCTION = intPreferencesKey("pref_noise_reduction")
        val KEY_TRANSLATION_ENGINE = intPreferencesKey("pref_translation_engine")
        val KEY_BOTTOM_LINE_EN_ONLY = booleanPreferencesKey("pref_bottom_line_en_only")
        val KEY_NO_SPEECH_RESTART = floatPreferencesKey("pref_no_speech_restart")
        val KEY_MIN_SENTENCE = floatPreferencesKey("pref_min_sentence_length")
        val KEY_SINGLE_CHAR_MODE = intPreferencesKey("pref_single_char_mode")
        val KEY_SENTENCE_JOINING = booleanPreferencesKey("pref_sentence_joining")
        val KEY_NOISE_TEXT_FILTER = booleanPreferencesKey("pref_noise_text_filter")
        val KEY_DEBUG_RECORD = booleanPreferencesKey("pref_debug_record_audio")
        val KEY_SETTINGS_VERSION = intPreferencesKey("pref_settings_version")
        val KEY_ENDPOINT_DELAY = floatPreferencesKey("pref_endpoint_delay")
        val KEY_MAX_UTTERANCE = floatPreferencesKey("pref_max_utterance")
        val KEY_LANG_CONFIDENCE = floatPreferencesKey("pref_lang_confidence")
        val KEY_ANTI_FREEZE = booleanPreferencesKey("pref_anti_freeze")
        val KEY_LINGER_TIME = floatPreferencesKey("pref_linger_time")
        val KEY_OPACITY = floatPreferencesKey("pref_opacity")
        val KEY_TEXT_OPACITY = floatPreferencesKey("pref_text_opacity")
        val KEY_FONT_SIZE = floatPreferencesKey("pref_font_size")
        val KEY_ENGLISH_COLOR = longPreferencesKey("pref_english_color_argb")
        val KEY_CHINESE_COLOR = longPreferencesKey("pref_chinese_color_argb")
        val KEY_BG_COLOR = longPreferencesKey("pref_bg_color_argb")
        val KEY_SHOW_BORDER = booleanPreferencesKey("pref_show_border")
        val KEY_BORDER_COLOR = longPreferencesKey("pref_border_color_argb")
        val KEY_MAX_LINES = intPreferencesKey("pref_max_lines")
        val KEY_DISPLAY_MODE = intPreferencesKey("pref_display_mode")
        val KEY_SHOW_ORIGINAL = booleanPreferencesKey("pref_show_original")
        // Older on/off setting (movie vs live); only read to carry a saved choice over
        val KEY_MOVIE_STYLE = booleanPreferencesKey("pref_movie_subtitle_style")
        val KEY_SUBTITLE_STYLE = intPreferencesKey("pref_subtitle_style")
        val KEY_AUTO_OVERLAY = booleanPreferencesKey("pref_auto_overlay")
        val KEY_OVERLAY_WIDTH = intPreferencesKey("pref_overlay_width_dp")
        val KEY_PORTRAIT_X = intPreferencesKey("pref_portrait_x")
        val KEY_PORTRAIT_Y = intPreferencesKey("pref_portrait_y")
        val KEY_PORTRAIT_W = intPreferencesKey("pref_portrait_w_dp")
        val KEY_LANDSCAPE_X = intPreferencesKey("pref_landscape_x")
        val KEY_LANDSCAPE_Y = intPreferencesKey("pref_landscape_y")
        val KEY_LANDSCAPE_W = intPreferencesKey("pref_landscape_w_dp")
        val KEY_ROLL_UP_HISTORY = intPreferencesKey("pref_roll_up_history")
        val KEY_TEXT_OUTLINE_SHADOW = booleanPreferencesKey("pref_text_outline_shadow")
        val KEY_TEXT_STROKE = booleanPreferencesKey("pref_text_stroke")
        val KEY_DOUBLE_TAP_LOCK = booleanPreferencesKey("pref_double_tap_lock")
        val KEY_TEXT_SHADOW_RADIUS = floatPreferencesKey("pref_text_shadow_radius")
        val KEY_SUBTITLE_ALIGNMENT = intPreferencesKey("pref_subtitle_alignment")
        val KEY_OVERLAY_THEME = stringPreferencesKey("pref_overlay_theme")
    }

    val settingsFlow: Flow<AppSettings> = appContext.dataStore.data.map { preferences ->
        val d = AppSettings()
        AppSettings(
            isVoiceIsolationEnabled = preferences[PreferencesKeys.KEY_VOICE_ISOLATION] ?: d.isVoiceIsolationEnabled,
            isQuietVoiceBoostEnabled = preferences[PreferencesKeys.KEY_QUIET_BOOST] ?: d.isQuietVoiceBoostEnabled,
            noiseGateThreshold = preferences[PreferencesKeys.KEY_NOISE_GATE] ?: d.noiseGateThreshold,
            silenceEndpointDelay = preferences[PreferencesKeys.KEY_ENDPOINT_DELAY] ?: d.silenceEndpointDelay,
            maxUtteranceWindow = preferences[PreferencesKeys.KEY_MAX_UTTERANCE] ?: d.maxUtteranceWindow,
            noSpeechRestartDelay = preferences[PreferencesKeys.KEY_NO_SPEECH_RESTART] ?: d.noSpeechRestartDelay,
            minSentenceLength = preferences[PreferencesKeys.KEY_MIN_SENTENCE] ?: d.minSentenceLength,
            singleCharacterMode = preferences[PreferencesKeys.KEY_SINGLE_CHAR_MODE] ?: d.singleCharacterMode,
            isSentenceJoiningEnabled = preferences[PreferencesKeys.KEY_SENTENCE_JOINING] ?: d.isSentenceJoiningEnabled,
            isNoiseTextFilterEnabled = preferences[PreferencesKeys.KEY_NOISE_TEXT_FILTER] ?: d.isNoiseTextFilterEnabled,
            languageIdConfidence = preferences[PreferencesKeys.KEY_LANG_CONFIDENCE] ?: d.languageIdConfidence,
            isAntiFreezeWatchdogEnabled = preferences[PreferencesKeys.KEY_ANTI_FREEZE] ?: d.isAntiFreezeWatchdogEnabled,
            isDebugAudioRecordingEnabled = preferences[PreferencesKeys.KEY_DEBUG_RECORD] ?: d.isDebugAudioRecordingEnabled,
            noiseReduction = preferences[PreferencesKeys.KEY_NOISE_REDUCTION] ?: d.noiseReduction,
            translationEngine = preferences[PreferencesKeys.KEY_TRANSLATION_ENGINE] ?: d.translationEngine,
            bottomLineEnglishOnly = preferences[PreferencesKeys.KEY_BOTTOM_LINE_EN_ONLY] ?: d.bottomLineEnglishOnly,
            subtitleLingerTimeSeconds = preferences[PreferencesKeys.KEY_LINGER_TIME] ?: d.subtitleLingerTimeSeconds,
            overlayOpacity = (preferences[PreferencesKeys.KEY_OPACITY] ?: d.overlayOpacity).coerceIn(0.0f, 0.9f),
            textOpacity = (preferences[PreferencesKeys.KEY_TEXT_OPACITY] ?: d.textOpacity).coerceIn(0.5f, 1.0f),
            fontSizeSp = preferences[PreferencesKeys.KEY_FONT_SIZE] ?: d.fontSizeSp,
            englishColorArgb = preferences[PreferencesKeys.KEY_ENGLISH_COLOR] ?: d.englishColorArgb,
            chineseColorArgb = preferences[PreferencesKeys.KEY_CHINESE_COLOR] ?: d.chineseColorArgb,
            backgroundColorArgb = preferences[PreferencesKeys.KEY_BG_COLOR] ?: d.backgroundColorArgb,
            showBorder = preferences[PreferencesKeys.KEY_SHOW_BORDER] ?: d.showBorder,
            borderColorArgb = preferences[PreferencesKeys.KEY_BORDER_COLOR] ?: d.borderColorArgb,
            maxDisplayLines = (preferences[PreferencesKeys.KEY_MAX_LINES] ?: d.maxDisplayLines)
                .coerceIn(1, com.example.overlay.MAX_OVERLAY_LINES),
            rollUpHistory = (preferences[PreferencesKeys.KEY_ROLL_UP_HISTORY] ?: d.rollUpHistory)
                .coerceIn(com.example.overlay.ROLL_UP_HISTORY_CHOICES.first(), com.example.overlay.ROLL_UP_HISTORY_CHOICES.last()),
            displayMode = preferences[PreferencesKeys.KEY_DISPLAY_MODE]
                ?: preferences[PreferencesKeys.KEY_SHOW_ORIGINAL]?.let { showOrig ->
                    if (showOrig) com.example.overlay.SubtitleDisplayMode.BILINGUAL.code
                    else com.example.overlay.SubtitleDisplayMode.CHINESE_ONLY.code
                }
                ?: d.displayMode,
            showOriginalSpeech = preferences[PreferencesKeys.KEY_SHOW_ORIGINAL] ?: d.showOriginalSpeech,
            subtitleStyle = preferences[PreferencesKeys.KEY_SUBTITLE_STYLE]
                ?: preferences[PreferencesKeys.KEY_MOVIE_STYLE]?.let { movie -> if (movie) 0 else 2 }
                ?: d.subtitleStyle,
            subtitleAlignment = preferences[PreferencesKeys.KEY_SUBTITLE_ALIGNMENT] ?: d.subtitleAlignment,
            overlayTheme = preferences[PreferencesKeys.KEY_OVERLAY_THEME] ?: d.overlayTheme,
            isAutoOverlayEnabled = preferences[PreferencesKeys.KEY_AUTO_OVERLAY] ?: d.isAutoOverlayEnabled,
            overlayWidthDp = preferences[PreferencesKeys.KEY_OVERLAY_WIDTH] ?: d.overlayWidthDp,
            portraitX = preferences[PreferencesKeys.KEY_PORTRAIT_X] ?: d.portraitX,
            portraitY = preferences[PreferencesKeys.KEY_PORTRAIT_Y] ?: d.portraitY,
            portraitWidthDp = preferences[PreferencesKeys.KEY_PORTRAIT_W] ?: d.portraitWidthDp,
            landscapeX = preferences[PreferencesKeys.KEY_LANDSCAPE_X] ?: d.landscapeX,
            landscapeY = preferences[PreferencesKeys.KEY_LANDSCAPE_Y] ?: d.landscapeY,
            landscapeWidthDp = preferences[PreferencesKeys.KEY_LANDSCAPE_W] ?: d.landscapeWidthDp,
            isTextOutlineShadowEnabled = preferences[PreferencesKeys.KEY_TEXT_OUTLINE_SHADOW] ?: d.isTextOutlineShadowEnabled,
            isTextStrokeEnabled = preferences[PreferencesKeys.KEY_TEXT_STROKE] ?: d.isTextStrokeEnabled,
            doubleTapLockEnabled = preferences[PreferencesKeys.KEY_DOUBLE_TAP_LOCK] ?: d.doubleTapLockEnabled,
            textShadowRadius = preferences[PreferencesKeys.KEY_TEXT_SHADOW_RADIUS] ?: d.textShadowRadius
        )
    }

    suspend fun updateVoiceIsolation(enabled: Boolean) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_VOICE_ISOLATION] = enabled }
    }

    suspend fun updateQuietVoiceBoost(enabled: Boolean) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_QUIET_BOOST] = enabled }
    }

    suspend fun updateNoiseReduction(code: Int) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_NOISE_REDUCTION] = code }
    }

    suspend fun updateTranslationEngine(code: Int) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_TRANSLATION_ENGINE] = code }
    }

    suspend fun updateBottomLineEnglishOnly(enabled: Boolean) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_BOTTOM_LINE_EN_ONLY] = enabled }
    }

    suspend fun updateDebugAudioRecording(enabled: Boolean) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_DEBUG_RECORD] = enabled }
    }

    suspend fun updateNoSpeechRestartDelay(seconds: Float) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_NO_SPEECH_RESTART] = seconds }
    }

    suspend fun updateMinSentenceLength(seconds: Float) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_MIN_SENTENCE] = seconds }
    }

    suspend fun updateSingleCharacterMode(mode: Int) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_SINGLE_CHAR_MODE] = mode }
    }

    suspend fun updateSentenceJoining(enabled: Boolean) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_SENTENCE_JOINING] = enabled }
    }

    suspend fun updateNoiseTextFilter(enabled: Boolean) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_NOISE_TEXT_FILTER] = enabled }
    }

    suspend fun updateNoiseGateThreshold(threshold: Float) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_NOISE_GATE] = threshold }
    }

    suspend fun updateSilenceEndpointDelay(delay: Float) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_ENDPOINT_DELAY] = delay }
    }

    suspend fun updateMaxUtteranceWindow(window: Float) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_MAX_UTTERANCE] = window }
    }

    suspend fun updateLanguageIdConfidence(confidence: Float) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_LANG_CONFIDENCE] = confidence }
    }

    suspend fun updateAntiFreezeWatchdog(enabled: Boolean) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_ANTI_FREEZE] = enabled }
    }

    suspend fun updateSubtitleLingerTime(seconds: Float) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_LINGER_TIME] = seconds }
    }

    suspend fun updateOverlayOpacity(opacity: Float) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_OPACITY] = opacity }
    }

    suspend fun updateTextOpacity(opacity: Float) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_TEXT_OPACITY] = opacity.coerceIn(0.3f, 1.0f) }
    }

    suspend fun updateDisplayMode(modeCode: Int) {
        appContext.dataStore.edit {
            it[PreferencesKeys.KEY_DISPLAY_MODE] = modeCode
            it[PreferencesKeys.KEY_SHOW_ORIGINAL] = modeCode != com.example.overlay.SubtitleDisplayMode.CHINESE_ONLY.code
        }
    }

    suspend fun updateFontSize(sizeSp: Float) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_FONT_SIZE] = sizeSp }
    }

    suspend fun updateMaxDisplayLines(lines: Int) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_MAX_LINES] = lines }
    }

    suspend fun updateShowOriginalSpeech(show: Boolean) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_SHOW_ORIGINAL] = show }
    }

    suspend fun updateTextOutlineShadow(enabled: Boolean) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_TEXT_OUTLINE_SHADOW] = enabled }
    }

    suspend fun updateTextStroke(enabled: Boolean) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_TEXT_STROKE] = enabled }
    }

    suspend fun updateDoubleTapLock(enabled: Boolean) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_DOUBLE_TAP_LOCK] = enabled }
    }

    suspend fun updateTextShadowRadius(radius: Float) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_TEXT_SHADOW_RADIUS] = radius }
    }

    suspend fun updateSubtitleStyle(styleCode: Int) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_SUBTITLE_STYLE] = styleCode }
    }

    suspend fun updateSubtitleAlignment(alignmentCode: Int) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_SUBTITLE_ALIGNMENT] = alignmentCode }
    }

    /**
     * Saves everything the floating window's own settings panel can change, in one write. One
     * write means one settingsFlow emission, so no half-saved state flows back into the window.
     */
    suspend fun updateOverlaySettings(
        fontSizeSp: Float,
        opacity: Float,
        maxLines: Int,
        showOriginal: Boolean,
        lingerSeconds: Float,
        textShadow: Boolean,
        textShadowRadius: Float,
        styleCode: Int,
        rollUpHistory: Int,
        alignmentCode: Int,
        themeName: String,
        textOpacity: Float = 1.0f,
        displayModeCode: Int = if (showOriginal) {
            com.example.overlay.SubtitleDisplayMode.BILINGUAL.code
        } else {
            com.example.overlay.SubtitleDisplayMode.CHINESE_ONLY.code
        },
        englishColorArgb: Long = com.example.overlay.DEFAULT_ENGLISH_COLOR_ARGB,
        chineseColorArgb: Long = com.example.overlay.DEFAULT_CHINESE_COLOR_ARGB,
        backgroundColorArgb: Long = com.example.overlay.DEFAULT_BACKGROUND_COLOR_ARGB,
        showBorder: Boolean = false,
        borderColorArgb: Long = com.example.overlay.DEFAULT_BORDER_COLOR_ARGB
    ) {
        appContext.dataStore.edit {
            it[PreferencesKeys.KEY_OVERLAY_THEME] = themeName
            it[PreferencesKeys.KEY_FONT_SIZE] = fontSizeSp
            it[PreferencesKeys.KEY_OPACITY] = opacity.coerceIn(0.0f, 0.9f)
            it[PreferencesKeys.KEY_TEXT_OPACITY] = textOpacity.coerceIn(0.5f, 1.0f)
            it[PreferencesKeys.KEY_ENGLISH_COLOR] = englishColorArgb
            it[PreferencesKeys.KEY_CHINESE_COLOR] = chineseColorArgb
            it[PreferencesKeys.KEY_BG_COLOR] = backgroundColorArgb
            it[PreferencesKeys.KEY_SHOW_BORDER] = showBorder
            it[PreferencesKeys.KEY_BORDER_COLOR] = borderColorArgb
            it[PreferencesKeys.KEY_MAX_LINES] = maxLines
            it[PreferencesKeys.KEY_DISPLAY_MODE] = displayModeCode
            it[PreferencesKeys.KEY_SHOW_ORIGINAL] = showOriginal
            it[PreferencesKeys.KEY_LINGER_TIME] = lingerSeconds
            it[PreferencesKeys.KEY_TEXT_OUTLINE_SHADOW] = textShadow
            it[PreferencesKeys.KEY_TEXT_SHADOW_RADIUS] = textShadowRadius
            it[PreferencesKeys.KEY_SUBTITLE_STYLE] = styleCode
            it[PreferencesKeys.KEY_ROLL_UP_HISTORY] = rollUpHistory
            it[PreferencesKeys.KEY_SUBTITLE_ALIGNMENT] = alignmentCode
        }
    }

    suspend fun updateOverlayBounds(isLandscape: Boolean, x: Int, y: Int, widthDp: Int) {
        appContext.dataStore.edit {
            if (isLandscape) {
                it[PreferencesKeys.KEY_LANDSCAPE_X] = x
                it[PreferencesKeys.KEY_LANDSCAPE_Y] = y
                if (widthDp > 0) it[PreferencesKeys.KEY_LANDSCAPE_W] = widthDp
            } else {
                it[PreferencesKeys.KEY_PORTRAIT_X] = x
                it[PreferencesKeys.KEY_PORTRAIT_Y] = y
                if (widthDp > 0) it[PreferencesKeys.KEY_PORTRAIT_W] = widthDp
            }
        }
    }

    suspend fun updateEnglishColor(argb: Long) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_ENGLISH_COLOR] = argb }
    }

    suspend fun updateChineseColor(argb: Long) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_CHINESE_COLOR] = argb }
    }

    suspend fun updateBackgroundColor(argb: Long) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_BG_COLOR] = argb }
    }

    suspend fun updateShowBorder(show: Boolean) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_SHOW_BORDER] = show }
    }

    suspend fun updateBorderColor(argb: Long) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_BORDER_COLOR] = argb }
    }

    suspend fun updateRollUpHistory(count: Int) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_ROLL_UP_HISTORY] = count }
    }

    suspend fun updateAutoOverlay(enabled: Boolean) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_AUTO_OVERLAY] = enabled }
    }

    suspend fun updateOverlayWidth(widthDp: Int) {
        appContext.dataStore.edit { it[PreferencesKeys.KEY_OVERLAY_WIDTH] = widthDp }
    }

    /**
     * Older versions saved audio settings that cut quiet speech (a noise gate and a 3.5 kHz
     * filter). Resets the developer settings once so existing installs get the tuned defaults.
     */
    suspend fun applyTunedDefaultsOnce() {
        val alreadyApplied = appContext.dataStore.data.first()[PreferencesKeys.KEY_SETTINGS_VERSION] ?: 0
        if (alreadyApplied >= SETTINGS_VERSION) return
        resetDeveloperDefaults()
        appContext.dataStore.edit { it[PreferencesKeys.KEY_SETTINGS_VERSION] = SETTINGS_VERSION }
    }

    /** Resets the user-facing settings. Developer settings are left as they are. */
    suspend fun resetUserDefaults() {
        appContext.dataStore.edit { preferences ->
            listOf(
                PreferencesKeys.KEY_NOISE_REDUCTION,
                PreferencesKeys.KEY_TRANSLATION_ENGINE,
                PreferencesKeys.KEY_BOTTOM_LINE_EN_ONLY,
                PreferencesKeys.KEY_LINGER_TIME,
                PreferencesKeys.KEY_OPACITY,
                PreferencesKeys.KEY_TEXT_OPACITY,
                PreferencesKeys.KEY_FONT_SIZE,
                PreferencesKeys.KEY_ENGLISH_COLOR,
                PreferencesKeys.KEY_CHINESE_COLOR,
                PreferencesKeys.KEY_BG_COLOR,
                PreferencesKeys.KEY_SHOW_BORDER,
                PreferencesKeys.KEY_BORDER_COLOR,
                PreferencesKeys.KEY_MAX_LINES,
                PreferencesKeys.KEY_DISPLAY_MODE,
                PreferencesKeys.KEY_SHOW_ORIGINAL,
                PreferencesKeys.KEY_MOVIE_STYLE,
                PreferencesKeys.KEY_SUBTITLE_STYLE,
                PreferencesKeys.KEY_AUTO_OVERLAY,
                PreferencesKeys.KEY_OVERLAY_WIDTH,
                PreferencesKeys.KEY_ROLL_UP_HISTORY,
                PreferencesKeys.KEY_SUBTITLE_ALIGNMENT,
                PreferencesKeys.KEY_OVERLAY_THEME
            ).forEach { preferences.remove(it) }
        }
    }

    /** Resets the developer settings (audio, recognition, text rendering) to the tuned defaults. */
    suspend fun resetDeveloperDefaults() {
        appContext.dataStore.edit { preferences ->
            listOf(
                PreferencesKeys.KEY_VOICE_ISOLATION,
                PreferencesKeys.KEY_QUIET_BOOST,
                PreferencesKeys.KEY_NOISE_GATE,
                PreferencesKeys.KEY_ENDPOINT_DELAY,
                PreferencesKeys.KEY_MAX_UTTERANCE,
                PreferencesKeys.KEY_NO_SPEECH_RESTART,
                PreferencesKeys.KEY_MIN_SENTENCE,
                PreferencesKeys.KEY_SINGLE_CHAR_MODE,
                PreferencesKeys.KEY_SENTENCE_JOINING,
                PreferencesKeys.KEY_NOISE_TEXT_FILTER,
                PreferencesKeys.KEY_LANG_CONFIDENCE,
                PreferencesKeys.KEY_ANTI_FREEZE,
                PreferencesKeys.KEY_DEBUG_RECORD,
                PreferencesKeys.KEY_TEXT_OUTLINE_SHADOW,
                PreferencesKeys.KEY_TEXT_SHADOW_RADIUS
            ).forEach { preferences.remove(it) }
        }
    }
}
