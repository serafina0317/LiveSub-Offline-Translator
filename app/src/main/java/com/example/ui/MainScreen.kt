package com.example.ui

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.asr.BundledModelState
import com.example.asr.SpeechValidator
import com.example.data.TranscriptEntity
import com.example.ui.components.AudioVisualizer
import com.example.ui.components.HistoryBottomSheet
import kotlinx.coroutines.flow.StateFlow

private const val TAB_TRANSLATE = 0
private const val TAB_MODELS = 1
private const val TAB_SETTINGS = 2

@OptIn(ExperimentalMaterial3Api::class)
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
    var showHistorySheet by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.initializeSpeechRecognizer()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("英语双语字幕", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            text = when (selectedTab) {
                                TAB_TRANSLATE -> "英语视频实时听写 · 英中双语字幕"
                                TAB_MODELS -> "离线英文语音模型与翻译包管理"
                                else -> "听写模式、翻译引擎与字幕外观"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    if (selectedTab == TAB_TRANSLATE) {
                        IconButton(onClick = { showHistorySheet = true }, modifier = Modifier.testTag("history_button")) {
                            Icon(Icons.Default.History, contentDescription = "历史记录")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        bottomBar = {
            NavigationBar(modifier = Modifier.testTag("main_navigation_bar")) {
                NavTab(selectedTab == TAB_TRANSLATE, Icons.Default.Translate, "字幕", "tab_translate") { selectedTab = TAB_TRANSLATE }
                NavTab(selectedTab == TAB_MODELS, Icons.Default.Download, "模型", "tab_manage_models") { selectedTab = TAB_MODELS }
                NavTab(selectedTab == TAB_SETTINGS, Icons.Outlined.Settings, "设置", "tab_settings") { selectedTab = TAB_SETTINGS }
            }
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
                TAB_MODELS -> ModelManagementScreen(viewModel = viewModel)
                else -> SettingsScreen(viewModel = viewModel, onOpenModels = { selectedTab = TAB_MODELS })
            }
        }
    }

    if (showHistorySheet) {
        HistoryBottomSheet(
            transcripts = history,
            onDismiss = { showHistorySheet = false },
            onClearAll = { viewModel.clearHistory() },
            onDeleteItem = { item -> viewModel.deleteHistoryItem(item.id) },
            onRestoreItem = { item -> viewModel.restoreHistoryItem(item) }
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.NavTab(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit
) {
    NavigationBarItem(
        selected = selected,
        onClick = onClick,
        icon = { Icon(icon, contentDescription = null) },
        label = { Text(label, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal) },
        modifier = Modifier.testTag(tag)
    )
}

@Composable
private fun ErrorBanner(message: String?, onDismiss: () -> Unit) {
    AnimatedVisibility(visible = message != null) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .testTag("error_banner")
        ) {
            Row(modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = message.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "关闭提示", tint = MaterialTheme.colorScheme.onErrorContainer)
                }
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
    val settings by viewModel.appSettings.collectAsStateWithLifecycle()
    val latencyMode by viewModel.recognitionMode.collectAsStateWithLifecycle()
    val translationEngine by viewModel.translationEngineType.collectAsStateWithLifecycle()
    val modelTooSlow by viewModel.isSpeechModelTooSlow.collectAsStateWithLifecycle()
    val speechModelName by viewModel.selectedSpeechModelName.collectAsStateWithLifecycle()

    val isExtractingBundled = bundledInitState is BundledModelState.Extracting

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        // First-launch silent extraction progress bar for bundled offline models
        if (bundledInitState is BundledModelState.Extracting) {
            val extracting = bundledInitState as BundledModelState.Extracting
            BundledInitCard(progress = extracting.progress, message = extracting.message)
            Spacer(modifier = Modifier.height(10.dp))
        } else if (bundledInitState is BundledModelState.Error) {
            val err = bundledInitState as BundledModelState.Error
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = err.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(12.dp)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
        } else if (!isModelInstalled) {
            SetupCard(onOpenModels = onOpenModels)
            Spacer(modifier = Modifier.height(10.dp))
        }

        if (isCapturing && modelTooSlow) {
            SlowModelCard(modelName = speechModelName, onOpenSettings = onOpenSettings)
            Spacer(modifier = Modifier.height(10.dp))
        }

        // Minimalist status summary: bundled English model readiness + current translation engine
        ReadyStatusCard(
            isReady = isModelInstalled && !isExtractingBundled,
            modeLabel = latencyLabel(latencyMode),
            engineLabel = translationEngine.label,
            onClick = onOpenSettings
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Core element 1: Audio source toggle (Phone internal audio / Microphone)
        AudioSourceSelector(
            isMicMode = isMicMode,
            enabled = !isCapturing,
            onSelect = { viewModel.toggleMicMode(it) }
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Live bilingual subtitle preview feed
        LiveFeedCard(
            history = history,
            isCapturing = isCapturing,
            partialSpeech = partialSpeech,
            translatedSpeech = translatedSpeech,
            modifier = Modifier.weight(1f)
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Core element 3: Prominent Start Subtitles button + Floating overlay toggle
        CaptureControls(
            isCapturing = isCapturing,
            isMicMode = isMicMode,
            isOverlayActive = isOverlayActive,
            opensOverlayOnStart = settings.isAutoOverlayEnabled,
            startEnabled = !isExtractingBundled,
            audioLevel = viewModel.audioLevelDb,
            onStart = { onRequestCapturePermission(isMicMode) },
            onStop = { viewModel.stopCapture() },
            onToggleOverlay = {
                if (isOverlayActive) viewModel.stopFloatingOverlay() else onRequestOverlayPermission()
            }
        )

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun BundledInitCard(progress: Float, message: String) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("bundled_init_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = "首次启动初始化（免下载）",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
        }
    }
}

@Composable
private fun ReadyStatusCard(
    isReady: Boolean,
    modeLabel: String,
    engineLabel: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("speech_model_line")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isReady) Icons.Default.CheckCircle else Icons.Default.GraphicEq,
                contentDescription = null,
                tint = if (isReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isReady) "内置英文离线模型已就绪 · $modeLabel" else "英文语音模型准备中…",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "英 → 简中 · 翻译引擎：$engineLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "切换",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun SlowModelCard(modelName: String, onOpenSettings: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("speech_model_too_slow_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "当前识别模型（$modelName）处理偏慢",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text = "建议在设置中切换为「流式同步优先」以获得更低延迟。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            TextButton(onClick = onOpenSettings) { Text("去设置") }
        }
    }
}

@Composable
private fun SetupCard(onOpenModels: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("asr_model_missing_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Download, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "英文语音模型未就绪",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    "请前往「模型」页检查或下载离线英文语音识别模型。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            TextButton(onClick = onOpenModels) { Text("模型页") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AudioSourceSelector(isMicMode: Boolean, enabled: Boolean, onSelect: (isMic: Boolean) -> Unit) {
    Column {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = !isMicMode,
                onClick = { onSelect(false) },
                enabled = enabled,
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                icon = { Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp)) },
                label = { Text("手机内录") },
                modifier = Modifier.testTag("chip_internal_audio")
            )
            SegmentedButton(
                selected = isMicMode,
                onClick = { onSelect(true) },
                enabled = enabled,
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                icon = { Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(18.dp)) },
                label = { Text("麦克风") },
                modifier = Modifier.testTag("chip_microphone")
            )
        }
        Text(
            text = if (isMicMode) "采集周围环境人声或外放英语视频声音" else "直接采集手机/平板内部播放的视频声音（无环境杂音）",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, top = 4.dp)
        )
    }
}

@Composable
private fun LiveFeedCard(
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

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("live_transcript_history_container"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)) {
                Text("实时字幕记录", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (isCapturing) ListeningPill()
            }

            if (feed.isEmpty() && !showLiveCard) {
                EmptyFeed(isCapturing = isCapturing)
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().testTag("live_history_feed"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(items = feed, key = { it.id }) { item ->
                        FeedItem(
                            original = item.originalText,
                            translation = item.translatedText,
                            meta = remember(item.timestamp) {
                                java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
                                    .format(java.util.Date(item.timestamp))
                            },
                            isLive = false,
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                val clipText = if (item.translatedText.isNotBlank()) "${item.originalText}\n${item.translatedText}" else item.originalText
                                clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("双语字幕", clipText))
                                android.widget.Toast.makeText(context, "已复制字幕", android.widget.Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.testTag("transcript_history_item_${item.id}")
                        )
                    }
                    if (showLiveCard) {
                        item {
                            FeedItem(
                                original = partialSpeech,
                                translation = translatedSpeech.takeIf { SpeechValidator.isGenuineSpeech(it) }.orEmpty(),
                                meta = "正在说…",
                                isLive = true,
                                onClick = null,
                                modifier = Modifier.testTag("live_streaming_transcript_card")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeedItem(
    original: String,
    translation: String,
    meta: String,
    isLive: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isLive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick) else Modifier)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            // English primary on top, Chinese secondary below
            if (original.isNotBlank()) {
                Text(
                    text = original,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontFamily = FontFamily.SansSerif,
                        textDirection = TextDirection.Content
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = if (isLive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (translation.isNotBlank()) {
                Text(
                    text = translation,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                    color = if (isLive) {
                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 3.dp)
                )
            }
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall,
                color = if (isLive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
private fun EmptyFeed(isCapturing: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .testTag("empty_state_container"),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(60.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isCapturing) Icons.Default.GraphicEq else Icons.Default.Subtitles,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = if (isCapturing) "正在聆听英语语音…" else "准备就绪",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (isCapturing) "请播放英文视频或开始讲话，字幕将实时显示在悬浮窗中。"
                else "点击下方「开始字幕」，即可切回视频 App 观看实时英中双语悬浮字幕。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun ListeningPill() {
    val transition = rememberInfiniteTransition(label = "listening")
    val dotAlpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "listening_dot"
    )
    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primaryContainer) {
        Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .alpha(dotAlpha)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                "识别中",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
private fun CaptureControls(
    isCapturing: Boolean,
    isMicMode: Boolean,
    isOverlayActive: Boolean,
    opensOverlayOnStart: Boolean,
    startEnabled: Boolean,
    audioLevel: StateFlow<Float>,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onToggleOverlay: () -> Unit
) {
    Column {
        if (isCapturing) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                Text(
                    text = if (isMicMode) "麦克风输入" else "系统内录",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(84.dp)
                )
                AudioVisualizer(isCapturing = true, audioDbFlow = audioLevel, modifier = Modifier.weight(1f))
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isCapturing) {
                Button(
                    onClick = onStop,
                    shape = RoundedCornerShape(28.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .testTag("stop_capture_button")
                ) {
                    Icon(Icons.Default.Stop, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("停止字幕", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            } else {
                Button(
                    onClick = onStart,
                    enabled = startEnabled,
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .testTag("start_capture_button")
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (startEnabled) "开始字幕" else "模型初始化中…",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            FilledTonalIconToggleButton(
                checked = isOverlayActive,
                onCheckedChange = { onToggleOverlay() },
                modifier = Modifier
                    .size(56.dp)
                    .testTag("toggle_floating_overlay_button")
            ) {
                Icon(
                    Icons.Default.Subtitles,
                    contentDescription = if (isOverlayActive) "隐藏悬浮字幕" else "显示悬浮字幕"
                )
            }
        }

        if (!isCapturing) {
            Text(
                text = if (opensOverlayOnStart) "开始后将自动弹出悬浮字幕窗口，覆盖在视频上方"
                else "点击右侧字幕按钮可手动开启悬浮窗",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            )
        }
    }
}
