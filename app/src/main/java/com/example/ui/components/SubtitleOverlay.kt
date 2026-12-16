package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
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
import com.example.overlay.BACKGROUND_COLOR_PRESETS
import com.example.overlay.BORDER_COLOR_PRESETS
import com.example.overlay.CHINESE_COLOR_PRESETS
import com.example.overlay.ColorPreset
import com.example.overlay.DEFAULT_ROLL_UP_HISTORY
import com.example.overlay.ENGLISH_COLOR_PRESETS
import com.example.overlay.OverlaySettings
import com.example.overlay.OverlaySubtitle
import com.example.overlay.SubtitleAlignment
import com.example.overlay.SubtitleDisplayMode
import com.example.translate.TranslationEngineType
import com.example.ui.theme.LumaBgTop
import com.example.ui.theme.LumaFrostedSurface
import com.example.ui.theme.LumaHairline
import com.example.ui.theme.LumaIceMistAccent
import com.example.ui.theme.LumaStatusGreen
import com.example.ui.theme.LumaTextPrimary
import com.example.ui.theme.LumaTextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * LumaSub V3 Floating Subtitle Window:
 * - Default pure transparent borderless cinema subtitle look (background opacity 0%, no border, soft dark shadow).
 * - Controls are hidden by default; double-tap reveals a minimal 0.8dp guide frame, drag/resize grip, and single gear icon.
 * - Independent centered frosted mist-blue settings modal with a live bilingual preview bar.
 * - Upper zone holds up to 400 ephemeral in-memory sentences (auto-clears on stop/close) with fixed auto-scroll and long-press copy.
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
    onOpenSettingsModal: () -> Unit = {},
    onToggleClickThroughLock: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isLocked = settings.isLocked

    // Default clean cinema view: controls hidden until user double-taps
    var controlsVisible by remember { mutableStateOf(false) }
    var headerHeightPx by remember { mutableIntStateOf(0) }
    var copyToastText by remember { mutableStateOf<String?>(null) }

    val currentOnMove by rememberUpdatedState(onMove)
    val currentOnMoveEnd by rememberUpdatedState(onMoveEnd)
    val currentOnControlsChanged by rememberUpdatedState(onControlsVisibilityChanged)
    val currentOnResizeWidth by rememberUpdatedState(onResizeWidth)
    val currentOnResizeEnd by rememberUpdatedState(onResizeEnd)

    // Auto-hide the control guide frame after 6s of inactivity
    LaunchedEffect(controlsVisible) {
        if (controlsVisible) {
            delay(CONTROLS_AUTO_HIDE_MS)
            currentOnControlsChanged(false, headerHeightPx)
            controlsVisible = false
        }
    }

    LaunchedEffect(copyToastText) {
        if (copyToastText != null) {
            delay(1_500L)
            copyToastText = null
        }
    }

    fun toggleControls() {
        if (isLocked) return
        val visible = !controlsVisible
        currentOnControlsChanged(visible, headerHeightPx)
        controlsVisible = visible
    }

    fun copyEnglishText(english: String) {
        val trimmed = english.trim()
        if (trimmed.isEmpty()) return
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("LumaSub English", trimmed))
        copyToastText = "已复制英文"
    }

    val shape = RoundedCornerShape(14.dp)
    val bgAlpha = settings.opacity.coerceIn(0.0f, 0.9f)
    val bgColor = if (bgAlpha <= 0.005f) Color.Transparent else Color(settings.backgroundColorArgb).copy(alpha = bgAlpha)
    val borderModifier = when {
        controlsVisible -> Modifier.border(0.8.dp, LumaIceMistAccent.copy(alpha = 0.50f), shape)
        settings.showBorder -> Modifier.border(0.8.dp, Color(settings.borderColorArgb), shape)
        else -> Modifier
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(4.dp)
            .testTag("floating_subtitle_window")
    ) {
        // Subtitle display container (tightly hugs bilingual text, completely transparent by default)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(bgColor)
                .then(borderModifier)
                .pointerInput(isLocked) {
                    if (!isLocked) {
                        detectTapGestures(onDoubleTap = { toggleControls() })
                    }
                }
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (controlsVisible && !isLocked) {
                    MinimalControlStrip(
                        isListening = isListening,
                        isPaused = settings.isPaused,
                        onOpenSettings = {
                            controlsVisible = false
                            currentOnControlsChanged(false, headerHeightPx)
                            onOpenSettingsModal()
                        },
                        onClose = onClose,
                        modifier = Modifier
                            .onSizeChanged { headerHeightPx = it.height }
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragEnd = { currentOnMoveEnd() },
                                    onDrag = { change, drag ->
                                        change.consume()
                                        currentOnMove(drag.x, drag.y)
                                    }
                                )
                            }
                    )
                }

                DualZoneSubtitleContent(
                    subtitles = subtitles,
                    partialText = partialText,
                    isListening = isListening,
                    settings = settings,
                    isLocked = isLocked,
                    onDoubleTap = { toggleControls() },
                    onLongPressEnglish = { copyEnglishText(it) },
                    onMove = { dx, dy -> currentOnMove(dx, dy) },
                    onMoveEnd = { currentOnMoveEnd() },
                    modifier = Modifier.padding(
                        horizontal = 10.dp,
                        vertical = if (controlsVisible) 4.dp else 6.dp
                    )
                )
            }

            // Minimal width resize grip only visible when user double-tapped to reveal controls
            if (controlsVisible && !isLocked) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(28.dp)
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
                        tint = LumaIceMistAccent.copy(alpha = 0.7f),
                        modifier = Modifier
                            .size(14.dp)
                            .graphicsLayer { rotationZ = 90f }
                    )
                }
            }

            // Minimal copy toast pill (explicit top-level AnimatedVisibility)
            androidx.compose.animation.AnimatedVisibility(
                visible = copyToastText != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(LumaFrostedSurface)
                        .border(0.5.dp, LumaHairline, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = copyToastText.orEmpty(),
                        fontSize = 11.sp,
                        color = LumaIceMistAccent,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun MinimalControlStrip(
    isListening: Boolean,
    isPaused: Boolean,
    onOpenSettings: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val statusColor = when {
        !isListening -> LumaTextSecondary.copy(alpha = 0.45f)
        isPaused -> Color(0xFFF6DC8B)
        else -> LumaStatusGreen
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xD91B2836))
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.DragIndicator,
            contentDescription = null,
            tint = LumaIceMistAccent.copy(alpha = 0.65f),
            modifier = Modifier.size(14.dp)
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
            text = if (isPaused) "LumaSub · 已暂停" else "LumaSub · 拖动定位",
            fontSize = 10.sp,
            color = LumaTextSecondary,
            modifier = Modifier.weight(1f)
        )
        IconButton(
            onClick = onOpenSettings,
            modifier = Modifier
                .size(28.dp)
                .testTag("adjust_subtitle_style_button")
        ) {
            Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = "字幕设置",
                tint = LumaTextPrimary.copy(alpha = 0.9f),
                modifier = Modifier.size(16.dp)
            )
        }
        IconButton(
            onClick = onClose,
            modifier = Modifier
                .size(28.dp)
                .testTag("close_subtitle_strip_button")
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "关闭字幕",
                tint = LumaTextPrimary.copy(alpha = 0.9f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

internal data class BilingualHistoryItem(
    val id: Long,
    val originalText: String,
    val translatedText: String
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DualZoneSubtitleContent(
    subtitles: Flow<OverlaySubtitle>,
    partialText: String,
    isListening: Boolean,
    settings: OverlaySettings,
    isLocked: Boolean,
    onDoubleTap: () -> Unit,
    onLongPressEnglish: (String) -> Unit,
    onMove: (dx: Float, dy: Float) -> Unit,
    onMoveEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Up to 400 ephemeral in-memory sentences (never written to disk; cleared when capture stops)
    val historyLimit = settings.rollUpHistory.coerceAtLeast(DEFAULT_ROLL_UP_HISTORY)
    var historyItems by remember { mutableStateOf(listOf<BilingualHistoryItem>()) }

    var activeDraftUtteranceId by remember { mutableStateOf(0L) }
    var activeDraftOriginal by remember { mutableStateOf("") }
    var activeDraftTranslation by remember { mutableStateOf("") }
    var lastFinalizedUtteranceId by remember { mutableStateOf(0L) }
    var lastFinalizedOriginal by remember { mutableStateOf("") }
    var prevLivePartial by remember { mutableStateOf("") }
    var localPendingIdCounter by remember { mutableStateOf(-1L) }

    // Ephemeral clear: when user stops capture, wipe in-memory history cleanly
    var wasListening by remember { mutableStateOf(isListening) }
    LaunchedEffect(isListening) {
        if (wasListening && !isListening) {
            historyItems = emptyList()
            activeDraftOriginal = ""
            activeDraftTranslation = ""
            lastFinalizedOriginal = ""
        }
        wasListening = isListening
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
                if (subtitle.utteranceId >= activeDraftUtteranceId) {
                    activeDraftOriginal = ""
                    activeDraftTranslation = ""
                }
            } else {
                if (subtitle.utteranceId > 0L && subtitle.utteranceId <= lastFinalizedUtteranceId) {
                    return@collect
                }
                activeDraftUtteranceId = subtitle.utteranceId
                if (orig.isNotEmpty()) activeDraftOriginal = orig
                if (trans.isNotEmpty()) activeDraftTranslation = trans
            }
        }
    }

    LaunchedEffect(partialText) {
        val cleaned = partialText.trim()
        // Atomic UI-level commit safety net: if bottom-line English clears or switches to a brand-new
        // sentence before the async online final translation returns, immediately archive the previous
        // bottom-line sentence into historyItems so it NEVER vanishes from screen.
        val prev = prevLivePartial
        if (prev.isNotEmpty() && prev != cleaned) {
            val isSameGrowingSentence = cleaned.isNotEmpty() &&
                (cleaned.startsWith(prev.take(minOf(12, prev.length)), ignoreCase = true) ||
                    prev.startsWith(cleaned.take(minOf(12, cleaned.length)), ignoreCase = true))
            val alreadyInHistory = historyItems.lastOrNull()?.let {
                normalizeHistoryText(it.originalText) == normalizeHistoryText(prev)
            } == true
            if (!isSameGrowingSentence && !alreadyInHistory && normalizeHistoryText(prev) != normalizeHistoryText(lastFinalizedOriginal)) {
                val pendingId = if (activeDraftUtteranceId > 0L) activeDraftUtteranceId else localPendingIdCounter--
                historyItems = upsertHistoryItem(
                    items = historyItems,
                    id = pendingId,
                    originalText = prev,
                    translatedText = activeDraftTranslation,
                    limit = currentHistoryLimit
                )
            }
        }
        prevLivePartial = cleaned
        if (cleaned.isNotEmpty() && cleaned != lastFinalizedOriginal) {
            lastFinalizedOriginal = ""
        }
    }

    val textOpacity = settings.textOpacity.coerceIn(0.5f, 1f)
    val shadow = if (settings.isTextOutlineShadowEnabled) {
        Shadow(
            color = Color.Black.copy(alpha = 0.92f * textOpacity),
            offset = Offset(1.5f, 1.5f),
            blurRadius = settings.textShadowRadius.coerceAtLeast(3.5f)
        )
    } else {
        Shadow.None
    }

    val enFontSizeSp = settings.fontSizeSp.coerceIn(12f, 30f)
    val zhFontSizeSp = (enFontSizeSp - 3.5f).coerceAtLeast(11f)
    val enLineHeight = (enFontSizeSp * 1.26f).sp
    val zhLineHeight = (zhFontSizeSp * 1.28f).sp

    val enColor = Color(settings.englishColorArgb)
    val zhColor = Color(settings.chineseColorArgb)
    val textAlign = settings.alignment.textAlign()

    val enLiveStyle = TextStyle(
        fontSize = enFontSizeSp.sp,
        lineHeight = enLineHeight,
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        color = enColor.copy(alpha = textOpacity),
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
        color = zhColor.copy(alpha = 0.76f * textOpacity),
        shadow = shadow,
        textAlign = textAlign,
        textDirection = TextDirection.Content,
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.None
        )
    )

    // Generous upper-zone height with vertical padding so the latest finalized sentence (EN + ZH)
    // is ALWAYS 100% visible without clipping the top half of English letters.
    val density = LocalDensity.current
    val upperZoneHeight: Dp = with(density) {
        when (settings.displayMode) {
            SubtitleDisplayMode.BILINGUAL -> (enLineHeight.toDp() * 2.25f) + (zhLineHeight.toDp() * 2.0f) + 16.dp
            SubtitleDisplayMode.ENGLISH_ONLY -> (enLineHeight.toDp() * 2.35f) + 12.dp
            SubtitleDisplayMode.CHINESE_ONLY -> (zhLineHeight.toDp() * 2.35f) + 12.dp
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

    Column(modifier = modifier.fillMaxWidth()) {
        if (settings.isPaused) {
            Text(
                text = "字幕已暂停 · 双击唤出设置",
                style = enLiveStyle.copy(fontSize = 14.sp, color = enColor.copy(alpha = 0.65f * textOpacity)),
                modifier = Modifier.fillMaxWidth()
            )
            return@Column
        }

        if (!hasAnyContent) {
            Text(
                text = if (isListening) "正在聆听英语语音…（双击调整）" else "请在 LumaSub 中点击开始字幕",
                style = enLiveStyle.copy(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = enColor.copy(alpha = 0.6f * textOpacity)
                ),
                modifier = Modifier.fillMaxWidth()
            )
            return@Column
        }

        // ---- Upper Zone: Scrollable Ephemeral History (400 sentences in RAM, defaults to showing 1 previous sentence) ----
        if (historyItems.isNotEmpty()) {
            HistoryZone(
                items = historyItems,
                displayMode = settings.displayMode,
                boxHeight = upperZoneHeight,
                enStyle = enLiveStyle.copy(
                    color = enColor.copy(alpha = 0.85f * textOpacity),
                    fontWeight = FontWeight.Medium
                ),
                zhStyle = zhLiveStyle.copy(
                    color = zhColor.copy(alpha = 0.66f * textOpacity)
                ),
                onDoubleTap = onDoubleTap,
                onLongPressEnglish = onLongPressEnglish,
                modifier = Modifier.testTag("overlay_history_zone")
            )
        }

        // ---- Lower Zone: Pinned Live Speaking Sentence (tightly hugs content when active) ----
        val showLive = effectiveLiveOriginal.isNotEmpty() || effectiveLiveTranslation.isNotEmpty()
        if (showLive) {
            if (historyItems.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (!isLocked) {
                            Modifier
                                .combinedClickable(
                                    onClick = {},
                                    onDoubleClick = onDoubleTap,
                                    onLongClick = { onLongPressEnglish(effectiveLiveOriginal) }
                                )
                                .pointerInput(Unit) {
                                    detectDragGestures(
                                        onDragEnd = { onMoveEnd() },
                                        onDrag = { change, drag ->
                                            change.consume()
                                            onMove(drag.x, drag.y)
                                        }
                                    )
                                }
                        } else {
                            Modifier
                        }
                    )
                    .testTag("floating_translated_subtitle_text")
            ) {
                val showEn = settings.displayMode != SubtitleDisplayMode.CHINESE_ONLY
                val showZh = settings.displayMode != SubtitleDisplayMode.ENGLISH_ONLY && !settings.bottomLineEnglishOnly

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
 * Fixed V3 Auto-Scroll HistoryZone:
 * - ONLY enters manual browse mode (`isUserScrollingHistory = true`) when the user's finger
 *   actually drags the list (`isDragging == true`) away from index 0.
 * - Appending new subtitles NEVER sets `isUserScrollingHistory = true`, so it always stays
 *   smoothly locked onto the newest finalized sentence until the user intentionally scrolls up.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HistoryZone(
    items: List<BilingualHistoryItem>,
    displayMode: SubtitleDisplayMode,
    boxHeight: Dp,
    enStyle: TextStyle,
    zhStyle: TextStyle,
    onDoubleTap: () -> Unit,
    onLongPressEnglish: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val newestFirst = remember(items) { items.asReversed() }
    val listState = rememberLazyListState()
    val isDragging by listState.interactionSource.collectIsDraggedAsState()
    var isUserScrollingHistory by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    // Strictly track ONLY genuine user upward drag gestures via NestedScrollConnection.
    // New finalized sentences appended to the list NEVER set isUserScrollingHistory = true.
    val userScrollDetector = remember(listState) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) {
                    // In reverseLayout = true, dragging finger DOWN (available.y > 0) scrolls UP into older history
                    if (available.y > 4f) {
                        isUserScrollingHistory = true
                    } else if (available.y < -4f && listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset <= 12) {
                        isUserScrollingHistory = false
                    }
                }
                return Offset.Zero
            }
        }
    }

    // Also auto-resume following if user drags all the way back to the newest sentence
    LaunchedEffect(isDragging) {
        if (!isDragging && isUserScrollingHistory &&
            listState.firstVisibleItemIndex == 0 &&
            listState.firstVisibleItemScrollOffset <= 12
        ) {
            isUserScrollingHistory = false
        }
    }

    // Always unconditionally scroll to newest sentence when user is NOT browsing history
    val newestId = newestFirst.firstOrNull()?.id
    LaunchedEffect(newestId, newestFirst.size, isUserScrollingHistory) {
        if (!isUserScrollingHistory && newestId != null) {
            listState.scrollToItem(0, 0)
        }
    }

    val showEn = displayMode != SubtitleDisplayMode.CHINESE_ONLY
    val showZh = displayMode != SubtitleDisplayMode.ENGLISH_ONLY

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(boxHeight)
            .clipToBounds()
            .nestedScroll(userScrollDetector)
    ) {
        LazyColumn(
            state = listState,
            reverseLayout = true,
            contentPadding = PaddingValues(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(boxHeight)
        ) {
            itemsIndexed(newestFirst, key = { _, item -> item.id }) { _, item ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            onClick = {},
                            onDoubleClick = onDoubleTap,
                            onLongClick = { onLongPressEnglish(item.originalText) }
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

        if (isUserScrollingHistory) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 2.dp, bottom = 2.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(LumaFrostedSurface)
                    .border(0.5.dp, LumaIceMistAccent.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                    .clickable {
                        isUserScrollingHistory = false
                        coroutineScope.launch { listState.animateScrollToItem(0) }
                    }
                    .padding(horizontal = 8.dp, vertical = 3.dp)
                    .testTag("roll_up_live_button"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "回到实时",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = LumaIceMistAccent
                )
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = "回到实时字幕",
                    tint = LumaIceMistAccent,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

internal fun normalizeHistoryText(text: String): String =
    text.lowercase(java.util.Locale.US).replace(Regex("[^a-z0-9\\s]"), "").replace(Regex("\\s+"), " ").trim()

internal fun upsertHistoryItem(
    items: List<BilingualHistoryItem>,
    id: Long,
    originalText: String,
    translatedText: String,
    limit: Int = DEFAULT_ROLL_UP_HISTORY
): List<BilingualHistoryItem> {
    val cap = limit.coerceAtLeast(1)
    val indexById = items.indexOfLast { it.id == id }
    if (indexById >= 0) {
        return items.toMutableList().also {
            val prev = it[indexById]
            it[indexById] = BilingualHistoryItem(
                id = id,
                originalText = originalText.ifBlank { prev.originalText },
                translatedText = translatedText.ifBlank { prev.translatedText }
            )
        }
    }
    // If an optimistic atomic commit archived this sentence a moment earlier with a temporary ID,
    // upgrade it in-place when the locked final translation arrives instead of creating a duplicate!
    val normNew = normalizeHistoryText(originalText)
    if (normNew.isNotEmpty()) {
        val tailStart = (items.size - 3).coerceAtLeast(0)
        for (i in items.lastIndex downTo tailStart) {
            if (normalizeHistoryText(items[i].originalText) == normNew) {
                return items.toMutableList().also {
                    val prev = it[i]
                    it[i] = BilingualHistoryItem(
                        id = if (id > 0L) id else prev.id,
                        originalText = originalText,
                        translatedText = translatedText.ifBlank { prev.translatedText }
                    )
                }
            }
        }
    }
    return (items + BilingualHistoryItem(id, originalText, translatedText)).takeLast(cap)
}

private fun SubtitleAlignment.textAlign(): TextAlign = when (this) {
    SubtitleAlignment.AUTO -> TextAlign.Center
    SubtitleAlignment.LEFT -> TextAlign.Left
    SubtitleAlignment.CENTER -> TextAlign.Center
    SubtitleAlignment.RIGHT -> TextAlign.Right
}

private fun displayableText(raw: String): String? {
    val lines = raw.trim().split("\n").map { it.trim() }.filter { it.isNotBlank() }
    return lines.joinToString(" ").ifBlank { null }
}

/**
 * Independent centered mist-blue frosted glass settings modal with live bilingual preview bar
 * and 0.5dp hairline dividers. Every change persists automatically via DataStore.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FrostedOverlaySettingsModal(
    settings: OverlaySettings,
    onSettingsChanged: (OverlaySettings) -> Unit,
    onBottomLineEnglishOnlyChanged: (Boolean) -> Unit = {},
    onNoiseReductionChanged: (Boolean) -> Unit = {},
    onTranslationEngineChanged: (TranslationEngineType) -> Unit = {},
    onLockClickThrough: () -> Unit = {},
    onDismiss: () -> Unit = {},
    onClose: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val enSize = settings.fontSizeSp.coerceIn(12f, 30f)
    val zhSize = (enSize - 3.5f).coerceAtLeast(11f)
    val textOpacity = settings.textOpacity.coerceIn(0.5f, 1f)
    val bgAlpha = settings.opacity.coerceIn(0.0f, 0.9f)
    val modalShape = RoundedCornerShape(18.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.64f).dp)
            .clip(modalShape)
            .background(Color(0xEB141E2B))
            .border(0.5.dp, LumaHairline, modalShape)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Modal header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "L U M A S U B  ·  外观与设置",
                fontSize = 12.sp,
                letterSpacing = 1.5.sp,
                fontWeight = FontWeight.Medium,
                color = LumaIceMistAccent,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss, modifier = Modifier.size(26.dp)) {
                Icon(Icons.Default.Close, contentDescription = "收起设置", tint = LumaTextSecondary, modifier = Modifier.size(16.dp))
            }
        }

        // Live Bilingual Preview Strip
        val previewShape = RoundedCornerShape(10.dp)
        val previewShadow = if (settings.isTextOutlineShadowEnabled) {
            Shadow(Color.Black.copy(alpha = 0.9f * textOpacity), Offset(1.5f, 1.5f), 4.5f)
        } else {
            Shadow.None
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(previewShape)
                .background(Color(0xFF0A1018))
                .padding(8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (bgAlpha <= 0.005f) Color.Transparent else Color(settings.backgroundColorArgb).copy(alpha = bgAlpha))
                    .then(
                        if (settings.showBorder) Modifier.border(0.8.dp, Color(settings.borderColorArgb), RoundedCornerShape(8.dp))
                        else Modifier
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (settings.displayMode != SubtitleDisplayMode.CHINESE_ONLY) {
                    Text(
                        text = "Sometimes you just have to take a leap of faith.",
                        fontSize = enSize.sp,
                        lineHeight = (enSize * 1.24f).sp,
                        fontFamily = FontFamily.SansSerif,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(settings.englishColorArgb).copy(alpha = textOpacity),
                        style = TextStyle(shadow = previewShadow, textAlign = TextAlign.Center),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (settings.displayMode != SubtitleDisplayMode.ENGLISH_ONLY) {
                    Text(
                        text = "有时候，你只需要勇敢迈出信念的一步。",
                        fontSize = zhSize.sp,
                        lineHeight = (zhSize * 1.26f).sp,
                        color = Color(settings.chineseColorArgb).copy(alpha = 0.76f * textOpacity),
                        style = TextStyle(shadow = previewShadow, textAlign = TextAlign.Center),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp)
                    )
                }
            }
        }

        HairlineDivider()

        // Display mode
        ModalRow(label = "显示模式") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SubtitleDisplayMode.entries.forEach { mode ->
                    LumaPill(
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

        HairlineDivider()

        // English & Chinese colors
        ModalRow(label = "英文颜色") {
            ColorSwatchRow(
                presets = ENGLISH_COLOR_PRESETS,
                selectedArgb = settings.englishColorArgb,
                onSelect = { onSettingsChanged(settings.copy(englishColorArgb = it)) }
            )
        }
        ModalRow(label = "中文颜色") {
            ColorSwatchRow(
                presets = CHINESE_COLOR_PRESETS,
                selectedArgb = settings.chineseColorArgb,
                onSelect = { onSettingsChanged(settings.copy(chineseColorArgb = it)) }
            )
        }

        // Font size & text opacity
        LumaSliderRow(
            label = "英文字号（中文联动）",
            valueText = "英 ${enSize.toInt()}sp / 中 ${zhSize.toInt()}sp",
            value = enSize,
            range = 12f..30f,
            steps = 17,
            tag = "slider_overlay_font_size",
            onValueChange = { onSettingsChanged(settings.copy(fontSizeSp = it)) }
        )

        LumaSliderRow(
            label = "文字透明度",
            valueText = "${(textOpacity * 100).toInt()}%",
            value = textOpacity,
            range = 0.5f..1f,
            tag = "slider_overlay_text_opacity",
            onValueChange = { onSettingsChanged(settings.copy(textOpacity = it)) }
        )

        ModalRow(label = "文字阴影描边") {
            LumaSwitch(
                checked = settings.isTextOutlineShadowEnabled,
                onCheckedChange = { onSettingsChanged(settings.copy(isTextOutlineShadowEnabled = it)) }
            )
        }

        HairlineDivider()

        // Background color & opacity (0%–90%, default 0% transparent)
        ModalRow(label = "底框颜色") {
            ColorSwatchRow(
                presets = BACKGROUND_COLOR_PRESETS,
                selectedArgb = settings.backgroundColorArgb,
                onSelect = { onSettingsChanged(settings.copy(backgroundColorArgb = it)) }
            )
        }

        LumaSliderRow(
            label = "背景透明度",
            valueText = if (bgAlpha <= 0.005f) "0%（纯透明）" else "${(bgAlpha * 100).toInt()}%",
            value = bgAlpha,
            range = 0.0f..0.9f,
            tag = "slider_overlay_bg_opacity",
            onValueChange = { onSettingsChanged(settings.copy(opacity = it)) }
        )

        ModalRow(label = "显示细边框") {
            LumaSwitch(
                checked = settings.showBorder,
                onCheckedChange = { onSettingsChanged(settings.copy(showBorder = it)) }
            )
        }

        if (settings.showBorder) {
            ModalRow(label = "边框颜色") {
                ColorSwatchRow(
                    presets = BORDER_COLOR_PRESETS,
                    selectedArgb = settings.borderColorArgb,
                    onSelect = { onSettingsChanged(settings.copy(borderColorArgb = it)) }
                )
            }
        }

        HairlineDivider()

        // Dual-stage translation & denoiser controls
        ModalRow(label = "整句完成后再显示译文") {
            LumaSwitch(
                checked = settings.bottomLineEnglishOnly,
                onCheckedChange = { enabled ->
                    onSettingsChanged(settings.copy(bottomLineEnglishOnly = enabled))
                    onBottomLineEnglishOnlyChanged(enabled)
                }
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("翻译模式", fontSize = 12.sp, color = LumaTextSecondary, fontWeight = FontWeight.Medium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TranslationEngineType.entries.forEach { engine ->
                    LumaPill(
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

        ModalRow(label = "环境降噪") {
            LumaSwitch(
                checked = settings.isNoiseReductionEnabled,
                onCheckedChange = { enabled ->
                    onSettingsChanged(settings.copy(isNoiseReductionEnabled = enabled))
                    onNoiseReductionChanged(enabled)
                }
            )
        }

        HairlineDivider()

        // Action row: Click-through Lock / Pause / Close
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ModalActionButton(
                icon = Icons.Default.Lock,
                label = "锁定穿透",
                accent = true,
                tag = "lock_subtitle_button",
                onClick = onLockClickThrough,
                modifier = Modifier.weight(1.2f)
            )
            ModalActionButton(
                icon = if (settings.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                label = if (settings.isPaused) "继续" else "暂停",
                accent = false,
                tag = "pause_subtitle_button",
                onClick = { onSettingsChanged(settings.copy(isPaused = !settings.isPaused)) },
                modifier = Modifier.weight(1f)
            )
            ModalActionButton(
                icon = Icons.Default.Close,
                label = "关闭",
                accent = false,
                tag = "close_subtitle_button",
                onClick = onClose,
                modifier = Modifier.weight(0.9f)
            )
        }

        Text(
            text = "锁定后字幕完全防误触穿透，下拉通知栏点击「解锁悬浮窗」即可恢复；长按任意句可复制英文。",
            fontSize = 10.sp,
            lineHeight = 14.sp,
            color = LumaTextSecondary
        )
    }
}

@Composable
private fun HairlineDivider() {
    HorizontalDivider(thickness = 0.5.dp, color = LumaHairline)
}

@Composable
private fun ModalRow(label: String, content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = LumaTextSecondary,
            modifier = Modifier.weight(1f)
        )
        content()
    }
}

@Composable
private fun ColorSwatchRow(
    presets: List<ColorPreset>,
    selectedArgb: Long,
    onSelect: (Long) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        presets.forEach { preset ->
            val selected = preset.argb == selectedArgb
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color(preset.argb))
                    .border(
                        width = if (selected) 2.dp else 0.8.dp,
                        color = if (selected) LumaIceMistAccent else LumaHairline,
                        shape = CircleShape
                    )
                    .clickable { onSelect(preset.argb) }
            )
        }
    }
}

@Composable
private fun LumaSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    tag: String,
    steps: Int = 0,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontSize = 12.sp, color = LumaTextSecondary, fontWeight = FontWeight.Medium)
            Text(valueText, fontSize = 12.sp, color = LumaIceMistAccent, fontWeight = FontWeight.Medium)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = LumaIceMistAccent,
                activeTrackColor = LumaIceMistAccent,
                inactiveTrackColor = LumaHairline
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .testTag(tag)
        )
    }
}

@Composable
private fun LumaSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = LumaBgTop,
            checkedTrackColor = LumaIceMistAccent,
            uncheckedThumbColor = LumaTextSecondary,
            uncheckedTrackColor = Color(0xFF1F2D3E),
            uncheckedBorderColor = LumaHairline
        )
    )
}

@Composable
private fun LumaPill(text: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) LumaIceMistAccent else Color(0xFF1C2938))
            .border(0.5.dp, if (selected) LumaIceMistAccent else LumaHairline, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = if (selected) LumaBgTop else LumaTextPrimary
        )
    }
}

@Composable
private fun ModalActionButton(
    icon: ImageVector,
    label: String,
    accent: Boolean,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (accent) LumaIceMistAccent else Color(0xFF1C2938))
            .border(0.5.dp, if (accent) LumaIceMistAccent else LumaHairline, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (accent) LumaBgTop else LumaTextPrimary,
            modifier = Modifier.size(13.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = if (accent) LumaBgTop else LumaTextPrimary,
            maxLines = 1
        )
    }
}

// ---- Retained for compatibility with existing RollUpLinesTest ----

internal data class RollLine(val id: Long, val text: String, val isFinal: Boolean)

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

private const val CONTROLS_AUTO_HIDE_MS = 6_000L
