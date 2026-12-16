package com.example.ui

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material3.TextButton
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
            .background(bgBrush),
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
                .padding(innerPadding)
        ) {
            ErrorBanner(message = errorMessage, onDismiss = { viewModel.dismissError() })

            when (selectedTab) {
                TAB_TRANSLATE -> TranslateTab(
                    viewModel = viewModel,
                    history = history,
                    onRequestCapturePermission = onRequestCapturePermission,
                    onRequestOverlayPermission = onRequestOverlayPermission,
                    onOpenModels = { selectedTab = TAB_MODELS },
                    onOpenSettings = { selectedTab = TAB_SETTINGS }
                )
                TAB_SETTINGS -> SettingsScreen(viewModel = viewModel, onOpenModels = { selectedTab = TAB_MODELS })
                else -> ModelManagementScreen(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun LumaTopHeader(selectedTab: Int) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 24.dp, vertical = 18.dp)
    ) {
        Text(
            text = "L U M A S U B",
            fontSize = 19.sp,
            letterSpacing = 4.sp,
            fontWeight = FontWeight.Light,
            color = LumaTextPrimary
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = when (selectedTab) {
                TAB_TRANSLATE -> "光感实时双语字幕"
                TAB_SETTINGS -> "听写节奏、翻译引擎与外观定制"
                else -> "离线语音与翻译模型"
            },
            fontSize = 12.sp,
            letterSpacing = 1.sp,
            color = LumaTextSecondary
        )
    }
}

@Composable
private fun LumaBottomBar(selectedTab: Int, onSelect: (Int) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(LumaFrostedSurface)
            .navigationBarsPadding()
            .testTag("main_navigation_bar")
    ) {
        HorizontalDivider(thickness = 0.5.dp, color = LumaHairline)
        Row(
            modifier = Modifier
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
    val tint = if (selected) LumaIceMistAccent else LumaTextSecondary.copy(alpha = 0.6f)
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 6.dp)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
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
private fun ErrorBanner(message: String?, onDismiss: () -> Unit) {
    AnimatedVisibility(visible = message != null) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(LumaErrorContainer)
                .border(0.5.dp, LumaErrorSoft.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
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
    onRequestOverlayPermission: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val isCapturing by viewModel.isCapturing.collectAsStateWithLifecycle()
    val translatedSpeech by viewModel.liveDraftTranslation.collectAsStateWithLifecycle()
    val partialSpeech by viewModel.livePartialSpeech.collectAsStateWithLifecycle()
    val isMicMode by viewModel.isMicMode.collectAsStateWithLifecycle()
    val isOverlayActive by viewModel.isFloatingOverlayActive.collectAsStateWithLifecycle()
    val isModelInstalled by viewModel.isSelectedAsrModelInstalled.collectAsStateWithLifecycle()
    val bundledInitState by viewModel.bundledInitState.collectAsStateWithLifecycle()
    val latencyMode by viewModel.recognitionMode.collectAsStateWithLifecycle()
    val translationEngine by viewModel.translationEngineType.collectAsStateWithLifecycle()

    val isExtractingBundled = bundledInitState is BundledModelState.Extracting

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp)
    ) {
        // First-launch silent extraction progress
        if (bundledInitState is BundledModelState.Extracting) {
            val extracting = bundledInitState as BundledModelState.Extracting
            BundledInitCard(progress = extracting.progress, message = extracting.message)
            Spacer(modifier = Modifier.height(14.dp))
        } else if (bundledInitState is BundledModelState.Error) {
            val err = bundledInitState as BundledModelState.Error
            Text(
                text = err.message,
                style = MaterialTheme.typography.bodySmall,
                color = LumaErrorSoft,
                modifier = Modifier.padding(bottom = 12.dp)
            )
        } else if (!isModelInstalled) {
            SetupCard(onOpenModels = onOpenModels)
            Spacer(modifier = Modifier.height(14.dp))
        }

        // Minimalist Audio Source Pill Selector (手机内录 / 麦克风)
        AudioSourceCapsules(
            isMicMode = isMicMode,
            enabled = !isCapturing,
            onSelect = { viewModel.toggleMicMode(it) }
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Subtle frosted status line
        FrostedStatusStrip(
            isReady = isModelInstalled && !isExtractingBundled,
            modeLabel = latencyLabel(latencyMode),
            engineLabel = translationEngine.shortLabel,
            onClick = onOpenSettings
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Live preview / serene magazine whitespace
        LivePreviewArea(
            history = history,
            isCapturing = isCapturing,
            partialSpeech = partialSpeech,
            translatedSpeech = translatedSpeech,
            modifier = Modifier.weight(1f)
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Restrained primary CTA button + overlay toggle
        LumaCaptureControls(
            isCapturing = isCapturing,
            isMicMode = isMicMode,
            isOverlayActive = isOverlayActive,
            startEnabled = !isExtractingBundled,
            audioLevel = viewModel.audioLevelDb,
            onStart = { onRequestCapturePermission(isMicMode) },
            onStop = { viewModel.stopCapture() },
            onToggleOverlay = {
                if (isOverlayActive) viewModel.stopFloatingOverlay() else onRequestOverlayPermission()
            }
        )

        Spacer(modifier = Modifier.height(18.dp))
    }
}

@Composable
private fun BundledInitCard(progress: Float, message: String) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(LumaCardSurface)
            .border(0.5.dp, LumaHairline, shape)
            .padding(14.dp)
            .testTag("bundled_init_card")
    ) {
        Text("首次启动 · 初始化内置离线模型", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = LumaTextPrimary)
        Spacer(modifier = Modifier.height(4.dp))
        Text(message, fontSize = 11.sp, color = LumaTextSecondary)
        Spacer(modifier = Modifier.height(10.dp))
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            color = LumaIceMistAccent,
            trackColor = LumaHairline,
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
        )
    }
}

@Composable
private fun SetupCard(onOpenModels: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(LumaCardSurface)
            .border(0.5.dp, LumaHairline, shape)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("asr_model_missing_card"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("英文语音模型未就绪，请前往模型页检查", fontSize = 12.sp, color = LumaTextPrimary, modifier = Modifier.weight(1f))
        TextButton(onClick = onOpenModels) { Text("模型页", color = LumaIceMistAccent) }
    }
}

@Composable
private fun AudioSourceCapsules(isMicMode: Boolean, enabled: Boolean, onSelect: (Boolean) -> Unit) {
    val containerShape = RoundedCornerShape(24.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(containerShape)
            .background(LumaCardSurface)
            .border(0.5.dp, LumaHairline, containerShape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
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
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(if (selected) LumaIceMistAccent.copy(alpha = 0.16f) else Color.Transparent)
            .then(
                if (selected) Modifier.border(0.6.dp, LumaIceMistAccent.copy(alpha = 0.55f), shape)
                else Modifier
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 10.dp)
            .testTag(tag),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) LumaIceMistAccent else LumaTextSecondary,
            modifier = Modifier.size(16.dp)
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
private fun FrostedStatusStrip(
    isReady: Boolean,
    modeLabel: String,
    engineLabel: String,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(LumaCardSurface)
            .border(0.5.dp, LumaHairline, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp)
            .testTag("speech_model_line"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (isReady) LumaStatusGreen else LumaTextSecondary.copy(alpha = 0.4f))
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = if (isReady) "$modeLabel  ·  翻译：$engineLabel" else "内置离线模型准备中…",
            fontSize = 12.sp,
            color = LumaTextPrimary,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "调整",
            fontSize = 12.sp,
            color = LumaIceMistAccent
        )
    }
}

@Composable
private fun LivePreviewArea(
    history: List<TranscriptEntity>,
    isCapturing: Boolean,
    partialSpeech: String,
    translatedSpeech: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val feed = remember(history) { history.take(100).asReversed() }
    val showLiveCard = isCapturing && SpeechValidator.isGenuineSpeech(partialSpeech)

    LaunchedEffect(feed.size, partialSpeech, translatedSpeech, showLiveCard) {
        val lastIndex = feed.size - 1 + (if (showLiveCard) 1 else 0)
        if (lastIndex >= 0) listState.animateScrollToItem(lastIndex)
    }

    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(LumaCardSurface.copy(alpha = 0.55f))
            .border(0.5.dp, LumaHairline, shape)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag("live_transcript_history_container")
    ) {
        if (feed.isEmpty() && !showLiveCard) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 16.dp)
                    .testTag("empty_state_container"),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (isCapturing) {
                    ListeningDotIndicator()
                    Spacer(modifier = Modifier.height(14.dp))
                }
                Text(
                    text = if (isCapturing) "正在聆听英语视频…" else "无框悬浮 · 阅后即焚",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal,
                    letterSpacing = 1.sp,
                    color = LumaTextPrimary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = if (isCapturing) {
                        "切回视频 App 即可观看无框纯透明双语字幕\n双击悬浮字幕可唤出外观设置与锁定穿透"
                    } else {
                        "默认无框纯透明悬浮，不遮挡视频画面\n上滑可回看最近 400 句，停止即自动清空"
                    },
                    fontSize = 12.sp,
                    lineHeight = 19.sp,
                    color = LumaTextSecondary,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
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
                            .testTag("transcript_history_item_${item.id}")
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
                if (showLiveCard) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .testTag("live_streaming_transcript_card")
                        ) {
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
            .size(10.dp)
            .alpha(dotAlpha)
            .clip(CircleShape)
            .background(LumaIceMistAccent)
    )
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
    Column {
        if (isCapturing) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 10.dp)) {
                Text(
                    text = if (isMicMode) "麦克风" else "系统内录",
                    fontSize = 11.sp,
                    color = LumaTextSecondary,
                    modifier = Modifier.width(64.dp)
                )
                AudioVisualizer(isCapturing = true, audioDbFlow = audioLevel, modifier = Modifier.weight(1f))
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            val mainShape = RoundedCornerShape(26.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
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
                        color = if (isCapturing) LumaErrorSoft.copy(alpha = 0.6f) else LumaIceMistAccent.copy(alpha = 0.7f),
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
                        tint = if (isCapturing) Color(0xFFFAD2CF) else LumaBgTop,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when {
                            isCapturing -> "停止字幕"
                            startEnabled -> "开始字幕"
                            else -> "初始化中…"
                        },
                        fontSize = 15.sp,
                        letterSpacing = 1.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (isCapturing) Color(0xFFFAD2CF) else LumaBgTop
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            val subShape = CircleShape
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(subShape)
                    .background(if (isOverlayActive) LumaIceMistAccent.copy(alpha = 0.18f) else LumaCardSurface)
                    .border(
                        width = 0.6.dp,
                        color = if (isOverlayActive) LumaIceMistAccent.copy(alpha = 0.65f) else LumaHairline,
                        shape = subShape
                    )
                    .clickable(onClick = onToggleOverlay)
                    .testTag("toggle_floating_overlay_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Subtitles,
                    contentDescription = if (isOverlayActive) "关闭悬浮窗" else "打开悬浮窗",
                    tint = if (isOverlayActive) LumaIceMistAccent else LumaTextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
