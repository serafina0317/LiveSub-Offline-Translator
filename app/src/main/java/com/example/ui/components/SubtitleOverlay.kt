package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.overlay.DEFAULT_ROLL_UP_HISTORY
import com.example.overlay.OverlaySettings
import com.example.overlay.OverlaySubtitle
import com.example.overlay.OverlayTheme
import com.example.overlay.SubtitleAlignment
import com.example.overlay.SubtitleDisplayMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * Floating bilingual subtitle window drawn over other apps by [FloatingSubtitleService].
 *
 * Dual-zone architecture:
 * - Upper zone (history): vertically scrollable [LazyColumn] defaulting to the height of 1 finalized
 *   sentence ("previous sentence"), retaining at least the latest 50 sentences. Manual upward scrolling
 *   pauses auto-follow and shows a minimal "回到实时" button.
 * - Lower zone (live): pinned to the bottom, streaming English words in real time with throttled
 *   Chinese draft translations below. Once finalized, the sentence smoothly moves into the upper zone.
 *
 * Minimalist surface:
 * - Header only shows drag handle, status indicator, and a single Settings gear icon.
 * - Double-tap anywhere to hide/show the header controls.
 */
@Composable
fun SubtitleOverlay(
    subtitles: Flow<OverlaySubtitle>,
    partialText: String,
    isListening: Boolean,
    settings: OverlaySettings,
    onSettingsChanged: (OverlaySettings) -> Unit,
    onClose: () -> Unit,
    onMove: (dx: Float, dy: Float) -> Unit,
    onMoveEnd: () -> Unit,
    onResizeWidth: (dx: Float) -> Unit,
    onResizeEnd: () -> Unit,
    onControlsVisibilityChanged: (visible: Boolean, controlsHeightPx: Int) -> Unit,
    onRecognitionModeChanged: (isAccuracyMode: Boolean) -> Unit = {},
    onNoiseReductionChanged: (enabled: Boolean) -> Unit = {},
    onTranslationEngineChanged: (com.example.translate.TranslationEngineType) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val theme = settings.theme
    val isLocked = settings.isLocked

    var controlsVisible by remember { mutableStateOf(true) }
    var showSettings by remember { mutableStateOf(false) }
    var headerHeightPx by remember { mutableIntStateOf(0) }

    val currentOnMove by rememberUpdatedState(onMove)
    val currentOnMoveEnd by rememberUpdatedState(onMoveEnd)
    val currentOnControlsChanged by rememberUpdatedState(onControlsVisibilityChanged)
    val currentOnResizeWidth by rememberUpdatedState(onResizeWidth)
    val currentOnResizeEnd by rememberUpdatedState(onResizeEnd)

    var showHiddenHint by remember { mutableStateOf(false) }
    LaunchedEffect(controlsVisible) {
        showHiddenHint = !controlsVisible
        if (!controlsVisible) {
            delay(DOUBLE_TAP_HINT_AFTER_HIDE_MS)
            showHiddenHint = false
        }
    }
    val hintAlpha by animateFloatAsState(
        targetValue = if (controlsVisible || showHiddenHint) 1f else 0f,
        animationSpec = tween(durationMillis = 600),
        label = "double_tap_hint"
    )

    fun toggleControls() {
        val visible = !controlsVisible
        currentOnControlsChanged(visible, headerHeightPx)
        controlsVisible = visible
        if (!visible) showSettings = false
    }

    val shape = RoundedCornerShape(if (controlsVisible) 16.dp else 12.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(4.dp)
            .clip(shape)
            .background(theme.backgroundColor.copy(alpha = settings.opacity.coerceIn(0.05f, 1f)))
            .then(
                if (controlsVisible) Modifier.border(1.dp, theme.borderColor.copy(alpha = 0.45f), shape)
                else Modifier
            )
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { toggleControls() })
            }
            .testTag("floating_subtitle_window")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (controlsVisible) {
                OverlayHeader(
                    theme = theme,
                    isListening = isListening,
                    isPaused = settings.isPaused,
                    isLocked = isLocked,
                    isSettingsOpen = showSettings,
                    onToggleSettings = { showSettings = !showSettings },
                    modifier = Modifier
                        .onSizeChanged { headerHeightPx = it.height }
                        .pointerInput(isLocked) {
                            if (!isLocked) {
                                detectDragGestures(
                                    onDragEnd = { currentOnMoveEnd() },
                                    onDrag = { change, drag ->
                                        change.consume()
                                        currentOnMove(drag.x, drag.y)
                                    }
                                )
                            }
                        }
                )
            }

            DualZoneSubtitleContent(
                subtitles = subtitles,
                partialText = partialText,
                isListening = isListening,
                settings = settings,
                isLocked = isLocked,
                onMove = { dx, dy -> currentOnMove(dx, dy) },
                onMoveEnd = { currentOnMoveEnd() },
                modifier = Modifier.padding(
                    start = 12.dp,
                    end = 12.dp,
                    top = if (controlsVisible) 4.dp else 8.dp,
                    bottom = 10.dp
                )
            )

            AnimatedVisibility(visible = controlsVisible && showSettings) {
                OverlaySettingsPanel(
                    settings = settings,
                    onSettingsChanged = onSettingsChanged,
                    onRecognitionModeChanged = onRecognitionModeChanged,
                    onNoiseReductionChanged = onNoiseReductionChanged,
                    onTranslationEngineChanged = onTranslationEngineChanged,
                    onClose = onClose
                )
            }
        }

        if (hintAlpha > 0f && !showSettings) {
            Text(
                text = if (controlsVisible) "双击隐藏控制条" else "双击显示控制条",
                fontSize = 9.sp,
                lineHeight = 10.sp,
                color = theme.textColor.copy(alpha = 0.28f * hintAlpha),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 1.dp)
                    .testTag("double_tap_hint")
            )
        }

        // Width resize grip in the bottom-right corner when controls are visible and unlocked
        if (controlsVisible && !isLocked && !showSettings) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(30.dp)
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragEnd = { currentOnResizeEnd() },
                            onDrag = { change, drag ->
                                change.consume()
                                currentOnResizeWidth(drag.x)
                            }
                        )
                    }
                    .testTag("overlay_resize_grip"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.OpenInFull,
                    contentDescription = "调整悬浮窗宽度",
                    tint = theme.textColor.copy(alpha = 0.55f),
                    modifier = Modifier
                        .size(15.dp)
                        .graphicsLayer { rotationZ = 90f }
                )
            }
        }
    }
}

/**
 * Minimal top bar: drag handle + live status + a single Settings gear icon to prevent accidental taps.
 */
@Composable
private fun OverlayHeader(
    theme: OverlayTheme,
    isListening: Boolean,
    isPaused: Boolean,
    isLocked: Boolean,
    isSettingsOpen: Boolean,
    onToggleSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val status = when {
        !isListening -> "未开启"
        isPaused -> "已暂停"
        else -> "实时字幕"
    }
    val statusColor = when {
        !isListening -> theme.textColor.copy(alpha = 0.35f)
        isPaused -> Color(0xFFF59E0B)
        else -> Color(0xFF22C55E)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(theme.headerColor.copy(alpha = 0.45f))
            .padding(start = 8.dp, end = 4.dp, top = 1.dp, bottom = 1.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.DragIndicator,
            contentDescription = null,
            tint = theme.textColor.copy(alpha = if (isLocked) 0.18f else 0.48f),
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(statusColor)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = status,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = theme.textColor.copy(alpha = 0.72f),
            modifier = Modifier.weight(1f)
        )
        IconButton(
            onClick = onToggleSettings,
            modifier = Modifier
                .size(30.dp)
                .testTag("adjust_subtitle_style_button")
        ) {
            Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = "字幕设置",
                tint = if (isSettingsOpen) MaterialTheme.colorScheme.primary else theme.textColor.copy(alpha = 0.75f),
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

/** One finalized bilingual sentence in the upper history zone. */
internal data class BilingualHistoryItem(
    val id: Long,
    val originalText: String,
    val translatedText: String
)

/**
 * Dual-zone bilingual subtitle area:
 * 1. Upper zone: scrollable history (default height fits 1 finalized sentence, keeps >= 50 items)
 *    with anti-steal scroll lock and a minimal "回到实时" button.
 * 2. Lower zone: pinned current speaking sentence with word-by-word English on top and throttled
 *    Chinese draft below.
 */
@Composable
private fun DualZoneSubtitleContent(
    subtitles: Flow<OverlaySubtitle>,
    partialText: String,
    isListening: Boolean,
    settings: OverlaySettings,
    isLocked: Boolean,
    onMove: (dx: Float, dy: Float) -> Unit,
    onMoveEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = settings.theme
    val coroutineScope = rememberCoroutineScope()
    val historyLimit = settings.rollUpHistory.coerceAtLeast(DEFAULT_ROLL_UP_HISTORY)

    // Finalized sentences (oldest first), rendered in reverseLayout so index 0 is the latest "previous sentence"
    var historyItems by remember { mutableStateOf(listOf<BilingualHistoryItem>()) }

    // Live sentence currently being spoken in the lower zone
    var activeDraftUtteranceId by remember { mutableStateOf(0L) }
    var activeDraftOriginal by remember { mutableStateOf("") }
    var activeDraftTranslation by remember { mutableStateOf("") }
    var lastFinalizedUtteranceId by remember { mutableStateOf(0L) }
    var lastFinalizedOriginal by remember { mutableStateOf("") }

    var lastSpeechTimestamp by remember { mutableStateOf(System.currentTimeMillis()) }
    val subtitleAlpha = remember { Animatable(1f) }

    fun markSpeech() {
        lastSpeechTimestamp = System.currentTimeMillis()
        coroutineScope.launch { subtitleAlpha.snapTo(1f) }
    }

    LaunchedEffect(historyLimit) {
        if (historyItems.size > historyLimit) {
            historyItems = historyItems.takeLast(historyLimit)
        }
    }

    val currentHistoryLimit by rememberUpdatedState(historyLimit)
    LaunchedEffect(subtitles) {
        subtitles.collect { subtitle ->
            val orig = displayableText(subtitle.originalText).orEmpty()
            val trans = displayableText(subtitle.translatedText).orEmpty()
            if (orig.isEmpty() && trans.isEmpty()) return@collect

            if (subtitle.isFinal) {
                if (subtitle.utteranceId >= lastFinalizedUtteranceId) {
                    lastFinalizedUtteranceId = subtitle.utteranceId
                    lastFinalizedOriginal = orig
                }
                historyItems = upsertHistoryItem(
                    items = historyItems,
                    id = subtitle.utteranceId,
                    originalText = orig,
                    translatedText = trans,
                    limit = currentHistoryLimit
                )
                // Clear lower-zone draft once its final has moved smoothly into the upper zone
                if (subtitle.utteranceId >= activeDraftUtteranceId) {
                    activeDraftOriginal = ""
                    activeDraftTranslation = ""
                }
                markSpeech()
            } else {
                // Ignore stale drafts from already-finalized utterances
                if (subtitle.utteranceId > 0L && subtitle.utteranceId <= lastFinalizedUtteranceId) {
                    return@collect
                }
                activeDraftUtteranceId = subtitle.utteranceId
                if (orig.isNotEmpty()) activeDraftOriginal = orig
                if (trans.isNotEmpty()) activeDraftTranslation = trans
                markSpeech()
            }
        }
    }

    LaunchedEffect(partialText) {
        val cleaned = partialText.trim()
        if (cleaned.isNotEmpty()) {
            // If the speaker started a brand new sentence that differs from the last finalized one,
            // clear the guard so the new English words appear immediately in the lower zone.
            if (cleaned != lastFinalizedOriginal) {
                lastFinalizedOriginal = ""
            }
            markSpeech()
        }
    }

    LaunchedEffect(settings.lingerTimeSeconds, lastSpeechTimestamp) {
        if (settings.lingerTimeSeconds > 0.05f) {
            delay((settings.lingerTimeSeconds * 1000L).toLong())
            subtitleAlpha.animateTo(0f, animationSpec = tween(durationMillis = 400))
        } else {
            subtitleAlpha.snapTo(1f)
        }
    }

    val textOpacity = settings.textOpacity.coerceIn(0.3f, 1f)
    val shadow = if (settings.isTextOutlineShadowEnabled) {
        Shadow(
            color = Color.Black.copy(alpha = (if (theme == OverlayTheme.FROST_CLEAN) 0.45f else 0.85f) * textOpacity),
            offset = Offset(1.5f, 1.5f),
            blurRadius = settings.textShadowRadius.coerceAtLeast(1f)
        )
    } else {
        Shadow.None
    }

    // Visual hierarchy: English primary (larger, pure high-contrast white, clean SansSerif),
    // Chinese secondary (3sp smaller, muted light gray at ~72% alpha).
    val enFontSizeSp = settings.fontSizeSp.coerceIn(12f, 28f)
    val zhFontSizeSp = (enFontSizeSp - 3f).coerceAtLeast(11f)
    val enLineHeight = (enFontSizeSp * 1.28f).sp
    val zhLineHeight = (zhFontSizeSp * 1.30f).sp

    val isLightTheme = theme == OverlayTheme.FROST_CLEAN
    val enPrimaryColor = if (isLightTheme) Color(0xFF0F172A) else Color(0xFFFFFFFF)
    val zhSecondaryColor = if (isLightTheme) Color(0xFF334155) else Color(0xFFD1D5DB)

    val textAlign = settings.alignment.textAlign()
    val enLiveStyle = TextStyle(
        fontSize = enFontSizeSp.sp,
        lineHeight = enLineHeight,
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        color = enPrimaryColor.copy(alpha = textOpacity),
        shadow = shadow,
        textAlign = textAlign,
        textDirection = TextDirection.Content,
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.None
        )
    )
    val zhLiveStyle = TextStyle(
        fontSize = zhFontSizeSp.sp,
        lineHeight = zhLineHeight,
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        color = zhSecondaryColor.copy(alpha = 0.73f * textOpacity),
        shadow = shadow,
        textAlign = textAlign,
        textDirection = TextDirection.Content,
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.None
        )
    )

    // Upper zone default visible height: comfortably fits 1 complete finalized sentence
    val density = LocalDensity.current
    val upperZoneHeight: Dp = with(density) {
        when (settings.displayMode) {
            SubtitleDisplayMode.BILINGUAL -> (enLineHeight.toDp() * 1.9f) + (zhLineHeight.toDp() * 1.6f) + 10.dp
            SubtitleDisplayMode.ENGLISH_ONLY -> (enLineHeight.toDp() * 2.1f) + 8.dp
            SubtitleDisplayMode.CHINESE_ONLY -> (zhLineHeight.toDp() * 2.1f) + 8.dp
        }
    }
    val lowerZoneMinHeight: Dp = with(density) {
        when (settings.displayMode) {
            SubtitleDisplayMode.BILINGUAL -> enLineHeight.toDp() + zhLineHeight.toDp() + 6.dp
            SubtitleDisplayMode.ENGLISH_ONLY -> enLineHeight.toDp() + 4.dp
            SubtitleDisplayMode.CHINESE_ONLY -> zhLineHeight.toDp() + 4.dp
        }
    }

    val cleanedPartial = partialText.trim()
    val effectiveLiveOriginal = when {
        cleanedPartial.isNotEmpty() && cleanedPartial != lastFinalizedOriginal -> cleanedPartial
        activeDraftOriginal.isNotEmpty() -> activeDraftOriginal
        else -> ""
    }
    val effectiveLiveTranslation = activeDraftTranslation
    val hasAnyContent = historyItems.isNotEmpty() || effectiveLiveOriginal.isNotEmpty() || effectiveLiveTranslation.isNotEmpty()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = subtitleAlpha.value }
    ) {
        if (settings.isPaused) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(lowerZoneMinHeight),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = "字幕已暂停",
                    style = enLiveStyle.copy(color = enPrimaryColor.copy(alpha = 0.55f * textOpacity)),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            return@Column
        }

        if (!hasAnyContent) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(lowerZoneMinHeight),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = if (!isListening) "请在 LiveSub 中点击开始识别" else "正在聆听英语语音…",
                    style = enLiveStyle.copy(
                        fontWeight = FontWeight.Medium,
                        color = enPrimaryColor.copy(alpha = 0.55f * textOpacity)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            return@Column
        }

        // ---- Upper Zone: Scrollable History (defaults to showing the latest 1 finalized sentence) ----
        if (historyItems.isNotEmpty()) {
            HistoryZone(
                items = historyItems,
                displayMode = settings.displayMode,
                boxHeight = upperZoneHeight,
                enStyle = enLiveStyle.copy(
                    color = enPrimaryColor.copy(alpha = 0.86f * textOpacity),
                    fontWeight = FontWeight.Medium
                ),
                zhStyle = zhLiveStyle.copy(
                    color = zhSecondaryColor.copy(alpha = 0.66f * textOpacity)
                ),
                onUserInteract = { markSpeech() },
                modifier = Modifier.testTag("overlay_history_zone")
            )

            HorizontalDivider(
                thickness = 0.75.dp,
                color = theme.borderColor.copy(alpha = 0.30f),
                modifier = Modifier.padding(vertical = 4.dp)
            )
        }

        // ---- Lower Zone: Pinned Live Speaking Sentence ----
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = lowerZoneMinHeight)
                .pointerInput(isLocked) {
                    if (!isLocked) {
                        detectDragGestures(
                            onDragEnd = { onMoveEnd() },
                            onDrag = { change, drag ->
                                change.consume()
                                onMove(drag.x, drag.y)
                            }
                        )
                    }
                }
                .testTag("floating_translated_subtitle_text"),
            verticalArrangement = Arrangement.Bottom
        ) {
            val showEn = settings.displayMode != SubtitleDisplayMode.CHINESE_ONLY
            val showZh = settings.displayMode != SubtitleDisplayMode.ENGLISH_ONLY

            if (effectiveLiveOriginal.isEmpty() && effectiveLiveTranslation.isEmpty()) {
                Text(
                    text = if (isListening) "…" else "",
                    style = enLiveStyle.copy(color = enPrimaryColor.copy(alpha = 0.32f * textOpacity)),
                    maxLines = 1,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                if (showEn && effectiveLiveOriginal.isNotEmpty()) {
                    Text(
                        text = effectiveLiveOriginal,
                        style = enLiveStyle,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (showZh && effectiveLiveTranslation.isNotEmpty()) {
                    Text(
                        text = effectiveLiveTranslation,
                        style = zhLiveStyle,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = if (showEn && effectiveLiveOriginal.isNotEmpty()) 2.dp else 0.dp)
                    )
                }
            }
        }
    }
}

/**
 * Scrollable upper history zone with anti-steal scroll lock:
 * - reverseLayout = true anchors index 0 (the newest finalized sentence) at the bottom.
 * - Any manual drag or scroll away from index 0 pauses auto-following until the user scrolls
 *   back to the bottom or taps the minimal "回到实时" button.
 */
@Composable
private fun HistoryZone(
    items: List<BilingualHistoryItem>,
    displayMode: SubtitleDisplayMode,
    boxHeight: Dp,
    enStyle: TextStyle,
    zhStyle: TextStyle,
    onUserInteract: () -> Unit,
    modifier: Modifier = Modifier
) {
    val newestFirst = remember(items) { items.asReversed() }
    val listState = rememberLazyListState()
    val isDragging by listState.interactionSource.collectIsDraggedAsState()
    var following by remember { mutableStateOf(true) }
    val coroutineScope = rememberCoroutineScope()
    val currentOnUserInteract by rememberUpdatedState(onUserInteract)

    LaunchedEffect(isDragging) {
        if (isDragging) {
            following = false
            currentOnUserInteract()
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow {
            Triple(
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
                listState.isScrollInProgress
            )
        }.collect { (index, offset, scrolling) ->
            if (!scrolling && index == 0 && offset == 0) {
                following = true
            } else if (index > 0 || offset > 12) {
                following = false
            }
        }
    }

    val newestId = newestFirst.firstOrNull()?.id
    LaunchedEffect(newestId, following) {
        if (following && newestId != null) {
            listState.animateScrollToItem(0)
        }
    }

    val showEn = displayMode != SubtitleDisplayMode.CHINESE_ONLY
    val showZh = displayMode != SubtitleDisplayMode.ENGLISH_ONLY

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(boxHeight)
            .clipToBounds()
    ) {
        LazyColumn(
            state = listState,
            reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(boxHeight)
        ) {
            itemsIndexed(newestFirst, key = { _, item -> item.id }) { _, item ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem(
                            fadeInSpec = tween(durationMillis = 200),
                            placementSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            fadeOutSpec = tween(durationMillis = 150)
                        )
                ) {
                    if (showEn && item.originalText.isNotEmpty()) {
                        Text(
                            text = item.originalText,
                            style = enStyle,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (showZh && item.translatedText.isNotEmpty()) {
                        Text(
                            text = item.translatedText,
                            style = zhStyle,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = if (showEn && item.originalText.isNotEmpty()) 1.dp else 0.dp)
                        )
                    }
                }
            }
        }

        // Anti-steal button: shown only while user is browsing older history
        if (!following) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 2.dp, bottom = 2.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.92f))
                    .clickable {
                        following = true
                        coroutineScope.launch { listState.animateScrollToItem(0) }
                    }
                    .padding(horizontal = 7.dp, vertical = 3.dp)
                    .testTag("roll_up_live_button"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "回到实时",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimary
                )
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = "回到实时字幕",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

internal fun upsertHistoryItem(
    items: List<BilingualHistoryItem>,
    id: Long,
    originalText: String,
    translatedText: String,
    limit: Int = DEFAULT_ROLL_UP_HISTORY
): List<BilingualHistoryItem> {
    val cap = limit.coerceAtLeast(1)
    val index = items.indexOfLast { it.id == id }
    if (index >= 0) {
        return items.toMutableList().also {
            it[index] = BilingualHistoryItem(id, originalText, translatedText)
        }
    }
    return (items + BilingualHistoryItem(id, originalText, translatedText)).takeLast(cap)
}

private fun SubtitleAlignment.textAlign(): TextAlign = when (this) {
    SubtitleAlignment.AUTO -> TextAlign.Start
    SubtitleAlignment.LEFT -> TextAlign.Left
    SubtitleAlignment.CENTER -> TextAlign.Center
    SubtitleAlignment.RIGHT -> TextAlign.Right
}

/** Returns the text if it is real subtitle content, or null for placeholders and blanks. */
private fun displayableText(raw: String): String? {
    val lines = raw.trim().split("\n").map { it.trim() }.filter { it.isNotBlank() }
    return lines.joinToString(" ").ifBlank { null }
}

/**
 * Unified settings panel tucked behind the single gear icon:
 * - Display mode radio pills: 双语 (default) / 仅英文 / 仅中文
 * - Appearance sliders: background opacity, text opacity, English font size (Chinese linked)
 * - Recognition & audio toggles: streaming vs accuracy mode, built-in speech denoiser
 * - Window quick actions: lock position, pause/resume, close overlay
 */
@Composable
private fun OverlaySettingsPanel(
    settings: OverlaySettings,
    onSettingsChanged: (OverlaySettings) -> Unit,
    onRecognitionModeChanged: (Boolean) -> Unit,
    onNoiseReductionChanged: (Boolean) -> Unit,
    onTranslationEngineChanged: (com.example.translate.TranslationEngineType) -> Unit,
    onClose: () -> Unit
) {
    val enSize = settings.fontSizeSp.coerceIn(12f, 28f)
    val zhSize = (enSize - 3f).coerceAtLeast(11f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.58f).dp)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.97f))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Display mode radio selection
        PanelRow(label = "显示模式") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SubtitleDisplayMode.entries.forEach { mode ->
                    PillButton(
                        text = mode.label,
                        selected = settings.displayMode == mode,
                        tag = "display_mode_${mode.name.lowercase()}_button"
                    ) {
                        onSettingsChanged(
                            settings.copy(
                                displayMode = mode,
                                showOriginal = mode != SubtitleDisplayMode.CHINESE_ONLY
                            )
                        )
                    }
                }
            }
        }

        // 2. Appearance sliders
        Column {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("背景透明度", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Text("${(settings.opacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            Slider(
                value = settings.opacity.coerceIn(0.05f, 1f),
                onValueChange = { onSettingsChanged(settings.copy(opacity = it)) },
                valueRange = 0.05f..1f,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(30.dp)
                    .testTag("slider_overlay_bg_opacity")
            )
        }

        Column {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("文字透明度", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Text("${(settings.textOpacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            Slider(
                value = settings.textOpacity.coerceIn(0.3f, 1f),
                onValueChange = { onSettingsChanged(settings.copy(textOpacity = it)) },
                valueRange = 0.3f..1f,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(30.dp)
                    .testTag("slider_overlay_text_opacity")
            )
        }

        Column {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("英文字号（中文联动）", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Text("英 ${enSize.toInt()}sp / 中 ${zhSize.toInt()}sp", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            Slider(
                value = enSize,
                onValueChange = { onSettingsChanged(settings.copy(fontSizeSp = it)) },
                valueRange = 12f..28f,
                steps = 15,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(30.dp)
                    .testTag("slider_overlay_font_size")
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        // 3. Recognition, Translation Engine & Audio switches
        PanelRow(label = "听写模式") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PillButton(
                    text = "流式同步",
                    selected = !settings.isAccuracyMode,
                    tag = "recognition_mode_speed_button"
                ) {
                    if (settings.isAccuracyMode) onRecognitionModeChanged(false)
                }
                PillButton(
                    text = "高精短句",
                    selected = settings.isAccuracyMode,
                    tag = "recognition_mode_accuracy_button"
                ) {
                    if (!settings.isAccuracyMode) onRecognitionModeChanged(true)
                }
            }
        }

        PanelRow(label = "翻译引擎") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                com.example.translate.TranslationEngineType.entries.forEach { engine ->
                    PillButton(
                        text = engine.shortLabel,
                        selected = settings.translationEngine == engine,
                        tag = "overlay_engine_${engine.name.lowercase()}_button"
                    ) {
                        if (settings.translationEngine != engine) {
                            onSettingsChanged(settings.copy(translationEngine = engine))
                            onTranslationEngineChanged(engine)
                        }
                    }
                }
            }
        }

        PanelRow(label = "内置人声降噪") {
            Switch(
                checked = settings.isNoiseReductionEnabled,
                onCheckedChange = { enabled ->
                    onSettingsChanged(settings.copy(isNoiseReductionEnabled = enabled))
                    onNoiseReductionChanged(enabled)
                },
                modifier = Modifier.testTag("toggle_overlay_noise_reduction")
            )
        }

        PanelRow(label = "主题配色") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(OverlayTheme.CINEMA_DARK, OverlayTheme.OLED_BLACK, OverlayTheme.FROST_CLEAN, OverlayTheme.NEON_CYBER)
                    .forEach { option ->
                        val selected = settings.theme == option
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(option.backgroundColor)
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Gray.copy(alpha = 0.5f),
                                    shape = CircleShape
                                )
                                .clickable { onSettingsChanged(settings.copy(theme = option)) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("A", color = option.textColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        // 4. Window actions tucked inside the panel to keep the floating surface uncluttered
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PanelActionButton(
                icon = if (settings.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                label = if (settings.isLocked) "已锁位" else "锁定位置",
                active = settings.isLocked,
                tag = "lock_subtitle_button",
                onClick = { onSettingsChanged(settings.copy(isLocked = !settings.isLocked)) },
                modifier = Modifier.weight(1f)
            )
            PanelActionButton(
                icon = if (settings.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                label = if (settings.isPaused) "继续" else "暂停",
                active = settings.isPaused,
                tag = "pause_subtitle_button",
                onClick = { onSettingsChanged(settings.copy(isPaused = !settings.isPaused)) },
                modifier = Modifier.weight(1f)
            )
            PanelActionButton(
                icon = Icons.Default.Close,
                label = "关闭悬浮",
                active = false,
                tag = "close_subtitle_button",
                onClick = onClose,
                modifier = Modifier.weight(1f)
            )
        }

        Text(
            text = "提示：上区可手指上滑回看最近 50 句历史；双击字幕可隐藏顶部栏。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun PanelRow(label: String, content: @Composable () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        content()
    }
}

@Composable
private fun PanelActionButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .heightIn(min = 32.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (active) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun PillButton(text: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .heightIn(min = 28.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceVariant
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// ---- Retained for compatibility with existing RollUpLinesTest ----

/** One sentence in Roll-up style. [id] is the utterance id, so a draft and its final share a line. */
internal data class RollLine(val id: Long, val text: String, val isFinal: Boolean)

/**
 * Applies one translation result to the Roll-up lines (oldest first). A draft or final of the
 * newest utterance replaces it in place; a newer utterance adds a line; a late final for an
 * older line updates that line. A draft never replaces a final.
 */
internal fun updateRollLines(
    lines: List<RollLine>,
    utteranceId: Long,
    text: String,
    isFinal: Boolean,
    limit: Int = DEFAULT_ROLL_UP_HISTORY
): List<RollLine> {
    val index = lines.indexOfLast { it.id == utteranceId }
    if (index >= 0) {
        val existing = lines[index]
        if (existing.isFinal && !isFinal) return lines
        return lines.toMutableList().also { it[index] = RollLine(utteranceId, text, isFinal) }
    }
    val newest = lines.lastOrNull()
    if (newest != null && utteranceId in 1 until newest.id) return lines
    return (lines.filter { it.isFinal } + RollLine(utteranceId, text, isFinal)).takeLast(limit.coerceAtLeast(1))
}

private const val DOUBLE_TAP_HINT_AFTER_HIDE_MS = 3_000L
