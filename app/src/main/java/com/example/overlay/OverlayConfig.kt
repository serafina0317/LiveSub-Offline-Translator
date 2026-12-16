package com.example.overlay

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

enum class OverlayTheme(
    val title: String,
    val backgroundColor: Color,
    val textColor: Color,
    val originalTextColor: Color,
    val headerColor: Color,
    val borderColor: Color
) {
    CINEMA_DARK(
        title = "深雾夜蓝",
        backgroundColor = Color(0xFF141E2B),
        textColor = Color(0xFFF5F7FA),
        originalTextColor = Color(0xFFDCE4EE),
        headerColor = Color(0xE6141E2B),
        borderColor = Color(0x55FFFFFF)
    ),
    OLED_BLACK(
        title = "炭黑",
        backgroundColor = Color(0xFF0A0D12),
        textColor = Color(0xFFFFFFFF),
        originalTextColor = Color(0xFFDCE4EE),
        headerColor = Color(0xE60A0D12),
        borderColor = Color(0x55FFFFFF)
    ),
    FROST_CLEAN(
        title = "暖深灰",
        backgroundColor = Color(0xFF1F1E1C),
        textColor = Color(0xFFFAF6EC),
        originalTextColor = Color(0xFFE2DDD2),
        headerColor = Color(0xE61F1E1C),
        borderColor = Color(0x70D8C8A8)
    ),
    NEON_CYBER(
        title = "墨绿灰",
        backgroundColor = Color(0xFF132220),
        textColor = Color(0xFFCFE2D6),
        originalTextColor = Color(0xFFDCE4EE),
        headerColor = Color(0xE6132220),
        borderColor = Color(0x70D6E6F5)
    ),
    @Deprecated("Deprecated in favor of CINEMA_DARK", ReplaceWith("CINEMA_DARK"))
    AMBER_GOLD(
        title = "深雾夜蓝",
        backgroundColor = Color(0xFF141E2B),
        textColor = Color(0xFFF5F7FA),
        originalTextColor = Color(0xFFDCE4EE),
        headerColor = Color(0xE6141E2B),
        borderColor = Color(0x55FFFFFF)
    )
}

enum class SubtitleStyle(val code: Int) {
    MOVIE(0), ROLL_UP(1), LIVE(2);

    companion object {
        fun fromCode(code: Int): SubtitleStyle = entries.firstOrNull { it.code == code } ?: ROLL_UP
    }
}

enum class SubtitleAlignment(val code: Int, val label: String) {
    AUTO(0, "自动"), LEFT(1, "左对齐"), CENTER(2, "居中"), RIGHT(3, "右对齐");

    companion object {
        fun fromCode(code: Int): SubtitleAlignment = entries.firstOrNull { it.code == code } ?: AUTO
    }
}

enum class SubtitleDisplayMode(val code: Int, val label: String) {
    BILINGUAL(0, "双语对照"),
    ENGLISH_ONLY(1, "仅原文"),
    CHINESE_ONLY(2, "仅译文");

    companion object {
        fun fromCode(code: Int): SubtitleDisplayMode = entries.firstOrNull { it.code == code } ?: BILINGUAL
    }
}

/** Three-level speech pacing presets controlling sentence-end silence threshold. */
enum class SpeechPacing(val code: Int, val label: String, val silenceSec: Float) {
    FAST(0, "紧凑", 0.65f),
    STANDARD(1, "标准", 1.10f),
    SLOW_MOVIE(2, "舒缓", 1.50f);

    companion object {
        fun fromSilence(sec: Float): SpeechPacing = when {
            sec <= 0.85f -> FAST
            sec >= 1.30f -> SLOW_MOVIE
            else -> STANDARD
        }
    }
}

/** Named ARGB color preset for subtitle customization. */
@Immutable
data class ColorPreset(val name: String, val argb: Long)

val ENGLISH_COLOR_PRESETS = listOf(
    ColorPreset("纯白", 0xFFF5F7FAL),
    ColorPreset("象牙白", 0xFFFAF6ECL),
    ColorPreset("电影暖黄", 0xFFF6DC8BL),
    ColorPreset("冰雾蓝", 0xFFD6E6F5L),
    ColorPreset("淡灰绿", 0xFFCFE2D6L)
)

val CHINESE_COLOR_PRESETS = listOf(
    ColorPreset("雾浅灰", 0xFFDCE4EEL),
    ColorPreset("暖米灰", 0xFFE2DDD2L),
    ColorPreset("柔和白", 0xFFF0F4F8L)
)

val BACKGROUND_COLOR_PRESETS = listOf(
    ColorPreset("炭黑", 0xFF0A0D12L),
    ColorPreset("深雾蓝", 0xFF141E2BL),
    ColorPreset("暖深灰", 0xFF1F1E1CL),
    ColorPreset("墨绿灰", 0xFF132220L)
)

val BORDER_COLOR_PRESETS = listOf(
    ColorPreset("微光白", 0x55FFFFFFL),
    ColorPreset("冰雾蓝", 0x70D6E6F5L),
    ColorPreset("暖金灰", 0x70D8C8A8L),
    ColorPreset("暗炭灰", 0x7064748BL)
)

const val DEFAULT_ENGLISH_COLOR_ARGB = 0xFFF5F7FAL
const val DEFAULT_CHINESE_COLOR_ARGB = 0xFFDCE4EEL
const val DEFAULT_BACKGROUND_COLOR_ARGB = 0xFF141E2BL
const val DEFAULT_BORDER_COLOR_ARGB = 0x55FFFFFFL

data class OverlaySubtitle(
    val originalText: String,
    val translatedText: String,
    val isFinal: Boolean,
    val utteranceId: Long
)

const val MAX_OVERLAY_LINES = 8

/** Choices for how many past subtitles Roll-up keeps in RAM. Default 400 ephemeral sentences. */
val ROLL_UP_HISTORY_CHOICES = listOf(50, 100, 200, 400)
const val DEFAULT_ROLL_UP_HISTORY = 400

@Immutable
data class OverlaySettings(
    val theme: OverlayTheme = OverlayTheme.CINEMA_DARK,
    val fontSizeSp: Float = 19f,
    // Default 0f = completely transparent borderless cinema subtitle look
    val opacity: Float = 0.0f,
    val textOpacity: Float = 1.0f,
    val englishColorArgb: Long = DEFAULT_ENGLISH_COLOR_ARGB,
    val chineseColorArgb: Long = DEFAULT_CHINESE_COLOR_ARGB,
    val backgroundColorArgb: Long = DEFAULT_BACKGROUND_COLOR_ARGB,
    val showBorder: Boolean = false,
    val borderColorArgb: Long = DEFAULT_BORDER_COLOR_ARGB,
    val displayMode: SubtitleDisplayMode = SubtitleDisplayMode.BILINGUAL,
    val showOriginal: Boolean = true,
    val isPaused: Boolean = false,
    val isLocked: Boolean = false,
    val maxSubtitleLines: Int = 2,
    val maxLines: Int = maxSubtitleLines,
    val lingerTimeSeconds: Float = 0f,
    val isTextOutlineShadowEnabled: Boolean = true,
    val isTextStrokeEnabled: Boolean = false,
    val doubleTapLockEnabled: Boolean = false,
    val textShadowRadius: Float = 4.0f,
    val style: SubtitleStyle = SubtitleStyle.ROLL_UP,
    val widthDp: Int = 0,
    val isAccuracyMode: Boolean = true,
    val isNoiseReductionEnabled: Boolean = false,
    // When true, bottom live zone shows pure English only; Chinese appears once finalized into upper zone
    val bottomLineEnglishOnly: Boolean = false,
    val translationEngine: com.example.translate.TranslationEngineType = com.example.translate.TranslationEngineType.SMART_AUTO,
    val rollUpHistory: Int = DEFAULT_ROLL_UP_HISTORY,
    val alignment: SubtitleAlignment = SubtitleAlignment.CENTER
)
