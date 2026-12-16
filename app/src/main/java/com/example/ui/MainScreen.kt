package com.example.ui

import android.content.Context
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.asr.BundledModelState
import com.example.asr.ModelManager
import com.example.asr.SpeechValidator
import com.example.data.TranscriptEntity
import com.example.ui.components.AudioVisualizer
import com.example.ui.theme.LumaBgBottom
import com.example.ui.theme.LumaBgTop
import com.example.ui.theme.LumaCardSurface
import com.example.ui.theme.LumaErrorContainer
import com.example.ui.theme.LumaErrorSoft
import com.example.ui.theme.LumaFrostedSurface
import com.example.ui.theme.LumaHairline
import com.example.ui.theme.LumaIceMistAccent
import com.example.ui.theme.LumaInkDark
import com.example.ui.theme.LumaRadialGlow
import com.example.ui.theme.LumaStatusGreen
import com.example.ui.theme.LumaTextPrimary
import com.example.ui.theme.LumaTextSecondary
import kotlinx.coroutines.flow.StateFlow

private const val TAB_TRANSLATE = 0
private const val TAB_SETTINGS = 1
private const val TAB_MODELS = 2

@Composable
fun MainScreen(
    viewModel: AudioTranslatorViewModel,
    onRequestCapturePermission: (isMic: Boolean) -> Unit,
    onRequestOverlayPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
    val history by viewModel.transcriptHistory.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableIntStateOf(TAB_TRANSLATE) }

    LaunchedEffect(Unit) {
        viewModel.initializeSpeechRecognizer()
    }

    val bgBrush = remember {
        Brush.verticalGradient(colors = listOf(LumaBgTop, LumaBgBottom))
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .background(bgBrush)
            .drawBehind {
                // Subtle luminous mist-blue radial glow in the upper right
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(LumaRadialGlow, Color.Transparent),
                        center = Offset(size.width * 0.85f, size.height * 0.12f),
                        radius = size.maxDimension * 0.55f
                    ),
                    radius = size.maxDimension * 0.55f,
                    center = Offset(size.width * 0.85f, size.height * 0.12f)
                )
            },
        containerColor = Color.Transparent,
        topBar = {
            LumaTopHeader(selectedTab = selectedTab)
        },
        bottomBar = {
            LumaBottomBar(selectedTab = selectedTab, onSelect = { selectedTab = it })
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ErrorBanner(
                message = errorMessage,
                onDismiss = { viewModel.dismissError() },
                modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()
            )

            when (selectedTab) {
                TAB_TRANSLATE -> TranslateTab(
                    viewModel = viewModel,
                    history = history,
                    onRequestCapturePermission = onRequestCapturePermission,
                    onRequestOverlayPermission = onRequestOverlayPermission
                )
                TAB_SETTINGS -> SettingsScreen(viewModel = viewModel, onOpenModels = { selectedTab = TAB_MODELS })
                else -> ModelManagementScreen(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun LumaTopHeader(selectedTab: Int) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 24.dp, vertical = 18.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "L U M A S U B",
                fontSize = 18.sp,
                letterSpacing = 5.sp,
                fontWeight = FontWeight.Light,
                color = LumaTextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = when (selectedTab) {
                    TAB_TRANSLATE -> "实时双语字幕"
                    TAB_SETTINGS -> "设置与外观定制"
                    else -> "内置离线模型"
                },
                fontSize = 12.sp,
                letterSpacing = 1.5.sp,
                color = LumaTextSecondary
            )
        }
    }
}

@Composable
private fun LumaBottomBar(selectedTab: Int, onSelect: (Int) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(LumaFrostedSurface)
            .navigationBarsPadding()
            .testTag("main_navigation_bar"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HorizontalDivider(thickness = 0.6.dp, color = LumaHairline)
        Row(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LumaNavItem(
                selected = selectedTab == TAB_TRANSLATE,
                icon = Icons.Default.Translate,
                label = "字幕",
                tag = "tab_translate",
                onClick = { onSelect(TAB_TRANSLATE) }
            )
            LumaNavItem(
                selected = selectedTab == TAB_SETTINGS,
                icon = Icons.Outlined.Settings,
                label = "设置",
                tag = "tab_settings",
                onClick = { onSelect(TAB_SETTINGS) }
            )
            LumaNavItem(
                selected = selectedTab == TAB_MODELS,
                icon = Icons.Default.Download,
                label = "模型",
                tag = "tab_manage_models",
                onClick = { onSelect(TAB_MODELS) }
            )
        }
    }
}

@Composable
private fun LumaNavItem(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit
) {
    val tint = if (selected) LumaIceMistAccent else LumaTextSecondary.copy(alpha = 0.55f)
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 6.dp)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(19.dp))
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = tint
        )
    }
}

@Composable
private fun ErrorBanner(message: String?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    androidx.compose.animation.AnimatedVisibility(visible = message != null) {
        Row(
            modifier = modifier
                .padding(horizontal = 20.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(LumaErrorContainer)
                .border(0.6.dp, LumaErrorSoft.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp)
                .testTag("error_banner"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = LumaErrorSoft, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = message.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFFAD2CF),
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Close, contentDescription = "关闭", tint = LumaErrorSoft, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun TranslateTab(
    viewModel: AudioTranslatorViewModel,
    history: List<TranscriptEntity>,
    onRequestCapturePermission: (isMic: Boolean) -> Unit,
    onRequestOverlayPermission: () -> Unit
) {
    val isCapturing by viewModel.isCapturing.collectAsStateWithLifecycle()
    val translatedSpeech by viewModel.liveDraftTranslation.collectAsStateWithLifecycle()
    val partialSpeech by viewModel.livePartialSpeech.collectAsStateWithLifecycle()
    val isMicMode by viewModel.isMicMode.collectAsStateWithLifecycle()
    val isOverlayActive by viewModel.isFloatingOverlayActive.collectAsStateWithLifecycle()
    val readyModelIds by viewModel.readyModelIds.collectAsStateWithLifecycle()
    val bundledInitState by viewModel.bundledInitState.collectAsStateWithLifecycle()

    val isParakeetReady = ModelManager.DEFAULT_ACCURATE_MODEL_ID in readyModelIds
    val isExtracting = bundledInitState is BundledModelState.Extracting
    val canStart = isParakeetReady && !isExtracting

    // Centered editorial column capped at 520.dp — clean on phones AND landscape tablets
    Column(
        modifier = Modifier
            .widthIn(max = 520.dp)
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Center borderless breathing space (NO opaque gray box, NO stacked redundant banners)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            if (isCapturing) {
                BorderlessLiveFeed(
                    history = history,
                    partialSpeech = partialSpeech,
                    translatedSpeech = translatedSpeech
                )
            } else {
                CenterStatusDisplay(
                    bundledInitState = bundledInitState,
                    isParakeetReady = isParakeetReady,
                    onRetry = { viewModel.retryBundledExtraction() }
                )
            }
        }

        // Compact thin-bordered audio source capsules (height 44.dp, max width 300.dp)
        AudioSourceCapsules(
            isMicMode = isMicMode,
            enabled = !isCapturing,
            onSelect = { viewModel.toggleMicMode(it) }
        )

        Spacer(modifier = Modifier.height(18.dp))

        // Refined moonlight-white CTA capsule (240..280.dp) + subtle overlay button
        LumaCaptureControls(
            isCapturing = isCapturing,
            isMicMode = isMicMode,
            isOverlayActive = isOverlayActive,
            startEnabled = canStart,
            audioLevel = viewModel.audioLevelDb,
            onStart = { onRequestCapturePermission(isMicMode) },
            onStop = { viewModel.stopCapture() },
            onToggleOverlay = {
                if (isOverlayActive) viewModel.stopFloatingOverlay() else onRequestOverlayPermission()
            }
        )

        Spacer(modifier = Modifier.height(26.dp))
    }
}

/** Single unified status indicator in the center breathing space — zero contradictory messages. */
@Composable
private fun CenterStatusDisplay(
    bundledInitState: BundledModelState,
    isParakeetReady: Boolean,
    onRetry: () -> Unit
) {
    Column(
        modifier = Modifier
            .widthIn(max = 340.dp)
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when (bundledInitState) {
            is BundledModelState.Extracting -> {
                Text(
                    text = bundledInitState.message,
                    fontSize = 13.sp,
                    color = LumaTextPrimary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { bundledInitState.progress.coerceIn(0f, 1f) },
                    color = LumaIceMistAccent,
                    trackColor = LumaHairline,
                    modifier = Modifier
                        .widthIn(max = 220.dp)
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                )
            }

            is BundledModelState.Error -> {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(LumaErrorSoft)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = bundledInitState.message,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = LumaErrorSoft,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(LumaCardSurface)
                        .border(0.6.dp, LumaHairline, RoundedCornerShape(18.dp))
                        .clickable(onClick = onRetry)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, tint = LumaIceMistAccent, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("重试释放", fontSize = 12.sp, color = LumaIceMistAccent, fontWeight = FontWeight.Medium)
                }
            }

            else -> {
                if (isParakeetReady) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(LumaStatusGreen)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "已就绪",
                            fontSize = 15.sp,
                            letterSpacing = 1.5.sp,
                            fontWeight = FontWeight.Normal,
                            color = LumaTextPrimary
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Parakeet TDT v2 · 双击悬浮字幕可调整外观",
                        fontSize = 12.sp,
                        color = LumaTextSecondary,
                        textAlign = TextAlign.Center
                    )
                } else {
                    Text(
                        text = "正在检查内置模型…",
                        fontSize = 13.sp,
                        color = LumaTextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun BorderlessLiveFeed(
    history: List<TranscriptEntity>,
    partialSpeech: String,
    translatedSpeech: String
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val feed = remember(history) { history.take(100).asReversed() }
    val showLive = SpeechValidator.isGenuineSpeech(partialSpeech)

    LaunchedEffect(feed.size, partialSpeech, translatedSpeech, showLive) {
        val lastIndex = feed.size - 1 + (if (showLive) 1 else 0)
        if (lastIndex >= 0) listState.animateScrollToItem(lastIndex)
    }

    if (feed.isEmpty() && !showLive) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            ListeningDotIndicator()
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "正在聆听英语语音…",
                fontSize = 15.sp,
                letterSpacing = 1.sp,
                color = LumaTextPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "切回视频应用即可观看无框悬浮双语字幕",
                fontSize = 12.sp,
                color = LumaTextSecondary
            )
        }
    } else {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 8.dp)
                .testTag("live_history_feed"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(items = feed, key = { it.id }) { item ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                            cm?.setPrimaryClip(android.content.ClipData.newPlainText("LumaSub", item.originalText))
                            android.widget.Toast.makeText(context, "已复制英文", android.widget.Toast.LENGTH_SHORT).show()
                        }
                        .padding(vertical = 4.dp)
                ) {
                    Text(
                        text = item.originalText,
                        fontSize = 15.sp,
                        fontFamily = FontFamily.SansSerif,
                        fontWeight = FontWeight.Medium,
                        color = LumaTextPrimary,
                        style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
                    )
                    if (item.translatedText.isNotBlank()) {
                        Text(
                            text = item.translatedText,
                            fontSize = 13.sp,
                            color = LumaTextSecondary,
                            modifier = Modifier.padding(top = 3.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    HorizontalDivider(thickness = 0.5.dp, color = LumaHairline)
                }
            }
            if (showLive) {
                item {
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(
                            text = partialSpeech,
                            fontSize = 15.sp,
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.SemiBold,
                            color = LumaIceMistAccent
                        )
                        val trans = translatedSpeech.takeIf { SpeechValidator.isGenuineSpeech(it) }.orEmpty()
                        if (trans.isNotBlank()) {
                            Text(
                                text = trans,
                                fontSize = 13.sp,
                                color = LumaTextSecondary,
                                modifier = Modifier.padding(top = 3.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ListeningDotIndicator() {
    val transition = rememberInfiniteTransition(label = "listening")
    val dotAlpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
        label = "listening_dot"
    )
    Box(
        modifier = Modifier
            .size(9.dp)
            .alpha(dotAlpha)
            .clip(CircleShape)
            .background(LumaIceMistAccent)
    )
}

@Composable
private fun AudioSourceCapsules(isMicMode: Boolean, enabled: Boolean, onSelect: (Boolean) -> Unit) {
    val containerShape = RoundedCornerShape(22.dp)
    Row(
        modifier = Modifier
            .widthIn(max = 300.dp)
            .fillMaxWidth()
            .height(44.dp)
            .clip(containerShape)
            .background(LumaCardSurface)
            .border(0.6.dp, LumaHairline, containerShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SourceCapsuleItem(
            selected = !isMicMode,
            enabled = enabled,
            icon = Icons.AutoMirrored.Filled.VolumeUp,
            label = "手机内录",
            tag = "chip_internal_audio",
            onClick = { onSelect(false) },
            modifier = Modifier.weight(1f)
        )
        SourceCapsuleItem(
            selected = isMicMode,
            enabled = enabled,
            icon = Icons.Default.Mic,
            label = "麦克风",
            tag = "chip_microphone",
            onClick = { onSelect(true) },
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun SourceCapsuleItem(
    selected: Boolean,
    enabled: Boolean,
    icon: ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(19.dp)
    Row(
        modifier = modifier
            .height(38.dp)
            .clip(shape)
            .background(if (selected) Color(0x26EAF0F6) else Color.Transparent)
            .then(
                if (selected) Modifier.border(0.6.dp, LumaIceMistAccent.copy(alpha = 0.55f), shape)
                else Modifier
            )
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(tag),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) LumaIceMistAccent else LumaTextSecondary,
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) LumaTextPrimary else LumaTextSecondary
        )
    }
}

@Composable
private fun LumaCaptureControls(
    isCapturing: Boolean,
    isMicMode: Boolean,
    isOverlayActive: Boolean,
    startEnabled: Boolean,
    audioLevel: StateFlow<Float>,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onToggleOverlay: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (isCapturing) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                Text(
                    text = if (isMicMode) "麦克风" else "系统内录",
                    fontSize = 11.sp,
                    color = LumaTextSecondary,
                    modifier = Modifier.width(56.dp)
                )
                AudioVisualizer(isCapturing = true, audioDbFlow = audioLevel, modifier = Modifier.weight(1f))
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            val mainShape = RoundedCornerShape(26.dp)
            Box(
                modifier = Modifier
                    .widthIn(min = 240.dp, max = 272.dp)
                    .height(52.dp)
                    .clip(mainShape)
                    .background(
                        when {
                            isCapturing -> LumaErrorContainer
                            startEnabled -> LumaIceMistAccent
                            else -> LumaCardSurface
                        }
                    )
                    .border(
                        width = 0.6.dp,
                        color = when {
                            isCapturing -> LumaErrorSoft.copy(alpha = 0.55f)
                            startEnabled -> LumaIceMistAccent
                            else -> LumaHairline
                        },
                        shape = mainShape
                    )
                    .clickable(enabled = isCapturing || startEnabled) {
                        if (isCapturing) onStop() else onStart()
                    }
                    .testTag(if (isCapturing) "stop_capture_button" else "start_capture_button"),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (isCapturing) Icons.Default.Stop else Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = when {
                            isCapturing -> Color(0xFFFAD2CF)
                            startEnabled -> LumaInkDark
                            else -> LumaTextSecondary
                        },
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when {
                            isCapturing -> "停止字幕"
                            startEnabled -> "开始字幕"
                            else -> "准备中…"
                        },
                        fontSize = 15.sp,
                        letterSpacing = 1.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = when {
                            isCapturing -> Color(0xFFFAD2CF)
                            startEnabled -> LumaInkDark
                            else -> LumaTextSecondary
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (isOverlayActive) Color(0x28EAF0F6) else LumaCardSurface)
                    .border(
                        width = 0.6.dp,
                        color = if (isOverlayActive) LumaIceMistAccent.copy(alpha = 0.6f) else LumaHairline,
                        shape = CircleShape
                    )
                    .clickable(onClick = onToggleOverlay)
                    .testTag("toggle_floating_overlay_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Subtitles,
                    contentDescription = if (isOverlayActive) "关闭悬浮窗" else "打开悬浮窗",
                    tint = if (isOverlayActive) LumaIceMistAccent else LumaTextSecondary,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}
