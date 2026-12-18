package com.example.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.asr.BundledModelState
import com.example.asr.ModelManager
import com.example.asr.RecognitionMode
import com.example.audio.NoiseReduction
import com.example.data.AppSettings
import com.example.data.SubtitleItem
import com.example.overlay.SubtitleDisplayMode
import com.example.translate.TranslationEngineType
import com.example.ui.theme.LumaErrorContainer
import com.example.ui.theme.LumaErrorSoft
import com.example.ui.theme.LumaStatusGreen
import com.example.ui.theme.StormAmberGold
import com.example.ui.theme.StormBorderSubtle
import com.example.ui.theme.StormCardGlass
import com.example.ui.theme.StormIceCyan
import com.example.ui.theme.StormObsidianGlass
import com.example.ui.theme.StormPanelGlass
import com.example.ui.theme.StormRailGlass
import com.example.ui.theme.StormSilverWhite
import com.example.ui.theme.StormTopHighlight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAB_SUBTITLES = 0
private const val TAB_APPEARANCE = 1
private const val TAB_RECOGNITION = 2
private const val TAB_MODELS = 3

@Composable
fun MainScreen(
    viewModel: AudioTranslatorViewModel,
    onRequestCapturePermission: (isMic: Boolean) -> Unit,
    onRequestOverlayPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isCapturing by viewModel.isCapturing.collectAsStateWithLifecycle()
    val isMicMode by viewModel.isMicMode.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
    val bundledState by viewModel.bundledInitState.collectAsStateWithLifecycle()
    val readyModelIds by viewModel.readyModelIds.collectAsStateWithLifecycle()
    val subtitleItems by viewModel.subtitleItems.collectAsStateWithLifecycle()
    val appSettings by viewModel.appSettings.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(TAB_SUBTITLES) }

    val isParakeetReady = ModelManager.DEFAULT_ACCURATE_MODEL_ID in readyModelIds
    val canStartCapture = isParakeetReady && bundledState !is BundledModelState.Extracting

    LaunchedEffect(Unit) {
        viewModel.initializeSpeechRecognizer()
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWideLayout = maxWidth >= 600.dp

        // 1. Full-screen high-altitude thunderstorm cloud backdrop
        Image(
            painter = painterResource(id = R.drawable.bg_storm_clouds),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        // Subtle edge-only vignette (keeps center lightning, storm clouds, and cloud sea completely clear)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to Color(0x55060D15),
                        0.28f to Color.Transparent,
                        0.68f to Color.Transparent,
                        1.0f to Color(0x66060D15)
                    )
                )
        )

        if (isWideLayout) {
            // ===== LANDSCAPE TABLET LAYOUT (Center clouds completely unobstructed) =====

            // Top-left brand mark
            StormBrandHeader(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(start = 24.dp, top = 18.dp)
            )

            // Error banner (top-center, only appears when an actual error occurs)
            if (errorMessage != null) {
                StormErrorBanner(
                    message = errorMessage ?: "",
                    onDismiss = { viewModel.dismissError() },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 18.dp)
                        .width(340.dp)
                )
            }

            // Left ultra-slim floating navigation rail
            FloatingStormNavRail(
                selectedTab = selectedTab,
                onSelect = { selectedTab = it },
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 18.dp)
            )

            // Right 4-in-1 frosted obsidian glass control panel
            FrostedControlPanel(
                selectedTab = selectedTab,
                viewModel = viewModel,
                appSettings = appSettings,
                subtitleItems = subtitleItems,
                isCapturing = isCapturing,
                isMicMode = isMicMode,
                onRequestCapturePermission = onRequestCapturePermission,
                onRequestOverlayPermission = onRequestOverlayPermission,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(end = 18.dp, top = 16.dp, bottom = 16.dp)
                    .width(366.dp)
                    .fillMaxHeight()
            )

            // Bottom-center compact obsidian jewel Start/Stop button
            ObsidianStartStopButton(
                isCapturing = isCapturing,
                enabled = isCapturing || canStartCapture,
                onClick = {
                    if (isCapturing) {
                        viewModel.stopCapture()
                    } else {
                        onRequestCapturePermission(isMicMode)
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 22.dp)
            )
        } else {
            // ===== PORTRAIT PHONE LAYOUT =====
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StormBrandHeader()

                if (errorMessage != null) {
                    StormErrorBanner(
                        message = errorMessage ?: "",
                        onDismiss = { viewModel.dismissError() },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                HorizontalStormNavBar(
                    selectedTab = selectedTab,
                    onSelect = { selectedTab = it }
                )

                FrostedControlPanel(
                    selectedTab = selectedTab,
                    viewModel = viewModel,
                    appSettings = appSettings,
                    subtitleItems = subtitleItems,
                    isCapturing = isCapturing,
                    isMicMode = isMicMode,
                    onRequestCapturePermission = onRequestCapturePermission,
                    onRequestOverlayPermission = onRequestOverlayPermission,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp, bottom = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    ObsidianStartStopButton(
                        isCapturing = isCapturing,
                        enabled = isCapturing || canStartCapture,
                        onClick = {
                            if (isCapturing) {
                                viewModel.stopCapture()
                            } else {
                                onRequestCapturePermission(isMicMode)
                            }
                        }
                    )
                }
            }
        }
    }
}

/**
 * Top-left brand: vertical translucent luminous hairline + modern geometric mixed-case
 * "LumaSub" (cool silver-white to ice-cyan gradient, light/semi-bold weight contrast)
 * + thin "实时双语字幕".
 */
@Composable
private fun StormBrandHeader(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Vertical luminous hairline
        Box(
            modifier = Modifier
                .width(2.dp)
                .height(36.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            StormSilverWhite.copy(alpha = 0.90f),
                            StormIceCyan.copy(alpha = 0.72f),
                            Color.Transparent
                        )
                    )
                )
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            val brandBrush = remember {
                Brush.linearGradient(
                    colors = listOf(StormSilverWhite, Color(0xFFD7F2FF), StormIceCyan)
                )
            }
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Light)) {
                        append("Luma")
                    }
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                        append("Sub")
                    }
                },
                style = TextStyle(
                    brush = brandBrush,
                    fontSize = 24.sp,
                    letterSpacing = 0.8.sp,
                    fontFamily = FontFamily.SansSerif
                )
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "实时双语字幕",
                fontSize = 11.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = 2.6.sp,
                color = StormSilverWhite.copy(alpha = 0.72f)
            )
        }
    }
}

/**
 * Compact jewel-proportioned obsidian frosted glass Start/Stop button (168dp x 48dp, 14dp radius).
 * Deep ocean-ink translucent base (~55% alpha), razor-thin top-edge bright silver-white
 * refractive highlight gradient, soft drop shadow, breathing ice-cyan dot (idle) / amber-gold dot (active).
 */
@Composable
private fun ObsidianStartStopButton(
    isCapturing: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(14.dp)
    val infiniteTransition = rememberInfiniteTransition(label = "jewel_dot_breath")
    val glowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.30f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isCapturing) 1100 else 1900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot_glow"
    )
    val dotColor = if (isCapturing) StormAmberGold else StormIceCyan

    Box(
        modifier = modifier
            .width(168.dp)
            .height(48.dp)
            .shadow(
                elevation = 14.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.65f),
                spotColor = Color.Black.copy(alpha = 0.70f)
            )
            .clip(shape)
            .background(StormObsidianGlass)
            .border(width = 0.6.dp, color = Color(0x28D6EEFF), shape = shape)
            .drawWithContent {
                drawContent()
                // Razor-thin top-edge bright silver-white refractive highlight gradient
                drawLine(
                    brush = Brush.horizontalGradient(
                        0.0f to Color.Transparent,
                        0.20f to Color(0xAAEEF7FF),
                        0.50f to Color(0xE6FFFFFF),
                        0.80f to Color(0xAAEEF7FF),
                        1.0f to Color.Transparent
                    ),
                    start = Offset(12.dp.toPx(), 0.5.dp.toPx()),
                    end = Offset(size.width - 12.dp.toPx(), 0.5.dp.toPx()),
                    strokeWidth = 1.dp.toPx()
                )
            }
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            // Breathing luminous dot with soft halo
            Box(
                modifier = Modifier.size(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .background(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    dotColor.copy(alpha = glowAlpha * 0.55f),
                                    Color.Transparent
                                )
                            ),
                            shape = CircleShape
                        )
                )
                Box(
                    modifier = Modifier
                        .size(6.5.dp)
                        .clip(CircleShape)
                        .background(dotColor.copy(alpha = if (enabled) 1f else 0.4f))
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = if (isCapturing) "停止字幕" else "开始字幕",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 1.2.sp,
                color = if (enabled) StormSilverWhite else StormSilverWhite.copy(alpha = 0.45f)
            )
        }
    }
}

/** Left ultra-slim floating navigation rail (landscape tablet). */
@Composable
private fun FloatingStormNavRail(
    selectedTab: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(18.dp)
    val tabs = listOf(
        Triple(TAB_SUBTITLES, "字幕", Icons.Filled.Subtitles),
        Triple(TAB_APPEARANCE, "外观", Icons.Outlined.Tune),
        Triple(TAB_RECOGNITION, "设置", Icons.Outlined.Settings),
        Triple(TAB_MODELS, "模型", Icons.Outlined.Memory)
    )

    Column(
        modifier = modifier
            .width(60.dp)
            .clip(shape)
            .background(StormRailGlass)
            .border(width = 0.6.dp, color = StormBorderSubtle, shape = shape)
            .drawWithContent {
                drawContent()
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, StormTopHighlight, Color.Transparent)
                    ),
                    start = Offset(8.dp.toPx(), 0.5.dp.toPx()),
                    end = Offset(size.width - 8.dp.toPx(), 0.5.dp.toPx()),
                    strokeWidth = 0.9.dp.toPx()
                )
            }
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        tabs.forEach { (index, label, icon) ->
            val selected = selectedTab == index
            RailTabItem(
                label = label,
                icon = icon,
                selected = selected,
                onClick = { onSelect(index) }
            )
        }
    }
}

@Composable
private fun RailTabItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    val itemShape = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(itemShape)
            .background(if (selected) Color(0x287CE8FF) else Color.Transparent)
            .border(
                width = if (selected) 0.6.dp else 0.dp,
                color = if (selected) StormIceCyan.copy(alpha = 0.45f) else Color.Transparent,
                shape = itemShape
            )
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) StormIceCyan else StormSilverWhite.copy(alpha = 0.60f),
            modifier = Modifier.size(19.dp)
        )
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) StormSilverWhite else StormSilverWhite.copy(alpha = 0.55f),
            maxLines = 1
        )
    }
}

/** Compact horizontal nav bar for portrait phone screens. */
@Composable
private fun HorizontalStormNavBar(
    selectedTab: Int,
    onSelect: (Int) -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    val tabs = listOf(
        Triple(TAB_SUBTITLES, "字幕", Icons.Filled.Subtitles),
        Triple(TAB_APPEARANCE, "外观", Icons.Outlined.Tune),
        Triple(TAB_RECOGNITION, "设置", Icons.Outlined.Settings),
        Triple(TAB_MODELS, "模型", Icons.Outlined.Memory)
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(StormRailGlass)
            .border(0.6.dp, StormBorderSubtle, shape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        tabs.forEach { (index, label, icon) ->
            val selected = selectedTab == index
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) Color(0x287CE8FF) else Color.Transparent)
                    .clickable { onSelect(index) }
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (selected) StormIceCyan else StormSilverWhite.copy(alpha = 0.60f),
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = label,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                    color = if (selected) StormSilverWhite else StormSilverWhite.copy(alpha = 0.65f)
                )
            }
        }
    }
}

/** Right 4-in-1 frosted obsidian glass control panel. */
@Composable
private fun FrostedControlPanel(
    selectedTab: Int,
    viewModel: AudioTranslatorViewModel,
    appSettings: AppSettings,
    subtitleItems: List<SubtitleItem>,
    isCapturing: Boolean,
    isMicMode: Boolean,
    onRequestCapturePermission: (isMic: Boolean) -> Unit,
    onRequestOverlayPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(StormPanelGlass)
            .border(width = 0.6.dp, color = StormBorderSubtle, shape = shape)
            .drawWithContent {
                drawContent()
                drawLine(
                    brush = Brush.horizontalGradient(
                        0.0f to Color.Transparent,
                        0.25f to StormTopHighlight,
                        0.75f to StormTopHighlight,
                        1.0f to Color.Transparent
                    ),
                    start = Offset(16.dp.toPx(), 0.5.dp.toPx()),
                    end = Offset(size.width - 16.dp.toPx(), 0.5.dp.toPx()),
                    strokeWidth = 0.9.dp.toPx()
                )
            }
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        when (selectedTab) {
            TAB_SUBTITLES -> SubtitlesTimelineTab(
                subtitleItems = subtitleItems,
                isCapturing = isCapturing,
                onClear = { viewModel.clearSubtitles() }
            )
            TAB_APPEARANCE -> AppearanceControlTab(
                viewModel = viewModel,
                appSettings = appSettings
            )
            TAB_RECOGNITION -> RecognitionAndTranslationTab(
                viewModel = viewModel,
                appSettings = appSettings,
                isCapturing = isCapturing,
                isMicMode = isMicMode,
                onRequestCapturePermission = onRequestCapturePermission,
                onRequestOverlayPermission = onRequestOverlayPermission
            )
            TAB_MODELS -> OfflineModelsTab(
                viewModel = viewModel
            )
        }
    }
}

// =================================================================================================
// TAB 1: 实时字幕与记录
// =================================================================================================

@Composable
private fun SubtitlesTimelineTab(
    subtitleItems: List<SubtitleItem>,
    isCapturing: Boolean,
    onClear: () -> Unit
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()

    LaunchedEffect(subtitleItems.size, subtitleItems.lastOrNull()?.enText, subtitleItems.lastOrNull()?.zhText) {
        if (subtitleItems.isNotEmpty()) {
            listState.animateScrollToItem(subtitleItems.lastIndex)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header + light status capsule
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "实时字幕与记录",
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = StormSilverWhite
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x18FFFFFF))
                    .border(0.5.dp, StormBorderSubtle, RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (isCapturing) StormAmberGold else StormIceCyan)
                )
                Text(
                    text = if (isCapturing) "识别中" else "待机中",
                    fontSize = 11.sp,
                    color = StormSilverWhite.copy(alpha = 0.85f)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = StormBorderSubtle, thickness = 0.5.dp)

        // Timeline body
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(vertical = 8.dp)
        ) {
            if (subtitleItems.isEmpty()) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (isCapturing) "正在聆听英语语音…" else "暂无字幕记录",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = StormSilverWhite.copy(alpha = 0.82f)
                    )
                    Text(
                        text = if (isCapturing) {
                            "识别到的双语字幕将按时间轴实时显示"
                        } else {
                            "点击底部「开始字幕」即可开启实时双语识别"
                        },
                        fontSize = 12.sp,
                        color = StormSilverWhite.copy(alpha = 0.50f)
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(items = subtitleItems, key = { it.id }) { item ->
                        TimelineSubtitleCard(
                            item = item,
                            onCopy = {
                                copyTextToClipboard(context, item.enText, "已复制英文")
                            }
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = StormBorderSubtle, thickness = 0.5.dp)
        Spacer(modifier = Modifier.height(10.dp))

        // Bottom actions: 复制全部 & 清空记录
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PanelActionButton(
                label = "复制全部",
                icon = Icons.Filled.ContentCopy,
                enabled = subtitleItems.isNotEmpty(),
                onClick = {
                    val allText = subtitleItems.joinToString("\n\n") { item ->
                        if (item.zhText.isNotBlank()) "${item.enText}\n${item.zhText}" else item.enText
                    }
                    copyTextToClipboard(context, allText, "已复制全部双语记录")
                },
                modifier = Modifier.weight(1f)
            )
            PanelActionButton(
                label = "清空记录",
                icon = Icons.Outlined.DeleteOutline,
                enabled = subtitleItems.isNotEmpty(),
                onClick = onClear,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun TimelineSubtitleCard(
    item: SubtitleItem,
    onCopy: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    val bgColor = if (item.isFinal) StormCardGlass else Color(0x267CE8FF)
    val borderColor = if (item.isFinal) StormBorderSubtle else StormIceCyan.copy(alpha = 0.40f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bgColor)
            .border(0.5.dp, borderColor, shape)
            .clickable(onClick = onCopy)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Line 1 strictly locked to English
        Text(
            text = item.enText,
            fontSize = 13.5.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium,
            color = StormSilverWhite
        )
        // Line 2 strictly locked to Chinese
        if (item.zhText.isNotBlank()) {
            Text(
                text = item.zhText,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                color = Color(0xB8CFE3F5)
            )
        } else if (!item.isFinal) {
            Text(
                text = "翻译中…",
                fontSize = 11.sp,
                color = StormIceCyan.copy(alpha = 0.65f)
            )
        }
    }
}

@Composable
private fun PanelActionButton(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .height(36.dp)
            .clip(shape)
            .background(if (enabled) Color(0x1CFFFFFF) else Color(0x0DFFFFFF))
            .border(0.5.dp, StormBorderSubtle, shape)
            .clickable(enabled = enabled, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (enabled) StormSilverWhite.copy(alpha = 0.88f) else StormSilverWhite.copy(alpha = 0.35f),
            modifier = Modifier.size(14.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            fontSize = 12.sp,
            color = if (enabled) StormSilverWhite.copy(alpha = 0.90f) else StormSilverWhite.copy(alpha = 0.35f)
        )
    }
}

// =================================================================================================
// TAB 2: 悬浮窗外观与交互
// =================================================================================================

@Composable
private fun AppearanceControlTab(
    viewModel: AudioTranslatorViewModel,
    appSettings: AppSettings
) {
    val scope = rememberCoroutineScope()
    val isOverlayLocked by viewModel.isOverlayLocked.collectAsStateWithLifecycle()
    val displayMode = SubtitleDisplayMode.fromCode(appSettings.displayMode)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "悬浮窗外观与交互",
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = StormSilverWhite
        )
        HorizontalDivider(color = StormBorderSubtle, thickness = 0.5.dp)

        // 显示模式（双语对照 / 仅译文 / 仅原文）
        PanelSectionLabel("显示模式")
        StormSegmentedRow(
            options = listOf(
                SubtitleDisplayMode.BILINGUAL to "双语对照",
                SubtitleDisplayMode.CHINESE_ONLY to "仅译文",
                SubtitleDisplayMode.ENGLISH_ONLY to "仅原文"
            ),
            selected = displayMode,
            onSelect = { mode ->
                scope.launch { viewModel.settingsRepository.updateDisplayMode(mode.code) }
            }
        )

        // 字幕字号
        StormSliderBlock(
            title = "字幕字号",
            valueLabel = "${appSettings.fontSizeSp.toInt()} sp",
            value = appSettings.fontSizeSp,
            valueRange = 12f..30f,
            onValueChange = { size ->
                scope.launch { viewModel.settingsRepository.updateFontSize(size) }
            }
        )

        // 背景透明度
        StormSliderBlock(
            title = "背景透明度",
            valueLabel = "${(appSettings.overlayOpacity * 100).toInt()}%",
            value = appSettings.overlayOpacity,
            valueRange = 0f..0.90f,
            onValueChange = { alpha ->
                scope.launch { viewModel.settingsRepository.updateOverlayOpacity(alpha) }
            }
        )

        HorizontalDivider(color = StormBorderSubtle, thickness = 0.5.dp)

        // 文字阴影
        StormSwitchRow(
            title = "文字阴影",
            checked = appSettings.isTextOutlineShadowEnabled,
            onCheckedChange = { enabled ->
                scope.launch { viewModel.settingsRepository.updateTextOutlineShadow(enabled) }
            }
        )

        // 文字描边
        StormSwitchRow(
            title = "文字描边",
            checked = appSettings.isTextStrokeEnabled,
            onCheckedChange = { enabled ->
                scope.launch { viewModel.settingsRepository.updateTextStroke(enabled) }
            }
        )

        // 显示细边框
        StormSwitchRow(
            title = "显示细边框",
            checked = appSettings.showBorder,
            onCheckedChange = { enabled ->
                scope.launch { viewModel.settingsRepository.updateShowBorder(enabled) }
            }
        )

        HorizontalDivider(color = StormBorderSubtle, thickness = 0.5.dp)

        // 开始字幕时自动弹出悬浮窗
        StormSwitchRow(
            title = "开始字幕时自动弹出悬浮窗",
            checked = appSettings.isAutoOverlayEnabled,
            onCheckedChange = { enabled ->
                scope.launch { viewModel.settingsRepository.updateAutoOverlay(enabled) }
            }
        )

        // 双击锁定防误触
        StormSwitchRow(
            title = "双击锁定防误触",
            subtitle = "双击悬浮字幕即可一键锁定穿透，可从通知栏解锁",
            checked = appSettings.doubleTapLockEnabled,
            onCheckedChange = { enabled ->
                scope.launch { viewModel.settingsRepository.updateDoubleTapLock(enabled) }
            }
        )

        // 穿透点击模式
        StormSwitchRow(
            title = "穿透点击模式",
            subtitle = "开启后悬浮窗不拦截触控，点击直接透传到下方视频",
            checked = isOverlayLocked,
            onCheckedChange = { locked ->
                viewModel.setOverlayClickThroughLocked(locked)
            }
        )

        Spacer(modifier = Modifier.height(6.dp))
    }
}

// =================================================================================================
// TAB 3: 识别与翻译设置
// =================================================================================================

@Composable
private fun RecognitionAndTranslationTab(
    viewModel: AudioTranslatorViewModel,
    appSettings: AppSettings,
    isCapturing: Boolean,
    isMicMode: Boolean,
    onRequestCapturePermission: (isMic: Boolean) -> Unit,
    onRequestOverlayPermission: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasOverlay by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var hasNotification by remember { mutableStateOf(checkNotificationPermission(context)) }
    var hasRecordAudio by remember { mutableStateOf(checkRecordAudioPermission(context)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasOverlay = Settings.canDrawOverlays(context)
                hasNotification = checkNotificationPermission(context)
                hasRecordAudio = checkRecordAudioPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val currentPausePace = when {
        appSettings.silenceEndpointDelay <= 0.80f -> 0
        appSettings.silenceEndpointDelay >= 1.35f -> 2
        else -> 1
    }
    val currentEngine = TranslationEngineType.fromCode(appSettings.translationEngine)
    val selectedEngineTab = when (currentEngine) {
        TranslationEngineType.OPUS_MT_OFFLINE, TranslationEngineType.ML_KIT_OFFLINE ->
            TranslationEngineType.OPUS_MT_OFFLINE
        TranslationEngineType.BING_CN_ONLY, TranslationEngineType.GOOGLE_ONLINE ->
            TranslationEngineType.BING_CN_ONLY
        else -> TranslationEngineType.SMART_AUTO
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "识别与翻译设置",
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = StormSilverWhite
        )
        HorizontalDivider(color = StormBorderSubtle, thickness = 0.5.dp)

        // 顶部权限状态（点击可跳转授权）
        PanelSectionLabel("运行权限")
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(StormCardGlass)
                .border(0.5.dp, StormBorderSubtle, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            PermissionStatusRow(
                title = "悬浮窗权限",
                granted = hasOverlay,
                onClick = { onRequestOverlayPermission() }
            )
            HorizontalDivider(color = StormBorderSubtle, thickness = 0.5.dp)
            PermissionStatusRow(
                title = "通知栏权限",
                granted = hasNotification,
                onClick = { openNotificationSettings(context) }
            )
            HorizontalDivider(color = StormBorderSubtle, thickness = 0.5.dp)
            PermissionStatusRow(
                title = "录音权限",
                granted = hasRecordAudio,
                onClick = { openAppDetailsSettings(context) }
            )
        }

        // 声音来源（手机内录 / 麦克风）— 运行中也支持直接无缝切换！
        PanelSectionLabel("声音来源")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0x18FFFFFF))
                .border(0.5.dp, StormBorderSubtle, RoundedCornerShape(10.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SourceOptionButton(
                label = "手机内录",
                icon = Icons.AutoMirrored.Filled.VolumeUp,
                selected = !isMicMode,
                onClick = {
                    if (isCapturing && isMicMode) {
                        // Seamless switch: stop mic stream and immediately request MediaProjection
                        viewModel.toggleMicMode(false)
                        viewModel.stopCaptureForSwitch()
                        onRequestCapturePermission(false)
                    } else {
                        viewModel.toggleMicMode(false)
                    }
                },
                modifier = Modifier.weight(1f)
            )
            SourceOptionButton(
                label = "麦克风",
                icon = Icons.Filled.Mic,
                selected = isMicMode,
                onClick = {
                    if (isCapturing && !isMicMode) {
                        viewModel.toggleMicMode(true)
                        viewModel.stopCaptureForSwitch()
                        onRequestCapturePermission(true)
                    } else {
                        viewModel.toggleMicMode(true)
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }

        // 断句节奏（紧凑 / 标准 / 舒缓）
        PanelSectionLabel("断句节奏")
        StormSegmentedRow(
            options = listOf(0 to "紧凑", 1 to "标准", 2 to "舒缓"),
            selected = currentPausePace,
            onSelect = { pace ->
                val delaySec = when (pace) {
                    0 -> 0.65f
                    2 -> 1.50f
                    else -> 1.10f
                }
                scope.launch { viewModel.settingsRepository.updateSilenceEndpointDelay(delaySec) }
            }
        )

        // 环境降噪过滤开关
        StormSwitchRow(
            title = "环境降噪过滤",
            subtitle = "手机内录建议关闭，以免误滤轻读辅音",
            checked = appSettings.noiseReduction != NoiseReduction.OFF.code,
            onCheckedChange = { enabled ->
                val code = if (enabled) NoiseReduction.NORMAL.code else NoiseReduction.OFF.code
                scope.launch { viewModel.settingsRepository.updateNoiseReduction(code) }
            }
        )

        HorizontalDivider(color = StormBorderSubtle, thickness = 0.5.dp)

        // 翻译模式（智能优先 / 本地离线 / 在线翻译）
        PanelSectionLabel("翻译模式")
        StormSegmentedRow(
            options = listOf(
                TranslationEngineType.SMART_AUTO to "智能优先",
                TranslationEngineType.OPUS_MT_OFFLINE to "本地离线",
                TranslationEngineType.BING_CN_ONLY to "在线翻译"
            ),
            selected = selectedEngineTab,
            onSelect = { engine ->
                viewModel.setTranslationEngine(engine)
            }
        )

        // 整句完成后再显示译文开关
        StormSwitchRow(
            title = "整句完成后再显示译文",
            subtitle = "开启后底行仅显示英文，句末停顿后统一输出中文",
            checked = appSettings.bottomLineEnglishOnly,
            onCheckedChange = { enabled ->
                scope.launch { viewModel.settingsRepository.updateBottomLineEnglishOnly(enabled) }
            }
        )

        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
private fun PermissionStatusRow(
    title: String,
    granted: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (granted) LumaStatusGreen else StormAmberGold)
            )
            Text(
                text = title,
                fontSize = 13.sp,
                color = StormSilverWhite.copy(alpha = 0.90f)
            )
        }
        Text(
            text = if (granted) "已开启" else "去授权 ›",
            fontSize = 12.sp,
            color = if (granted) LumaStatusGreen else StormIceCyan
        )
    }
}

@Composable
private fun SourceOptionButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = modifier
            .height(36.dp)
            .clip(shape)
            .background(if (selected) Color(0x307CE8FF) else Color.Transparent)
            .border(
                width = if (selected) 0.6.dp else 0.dp,
                color = if (selected) StormIceCyan.copy(alpha = 0.55f) else Color.Transparent,
                shape = shape
            )
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) StormIceCyan else StormSilverWhite.copy(alpha = 0.60f),
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) StormSilverWhite else StormSilverWhite.copy(alpha = 0.65f)
        )
    }
}

// =================================================================================================
// TAB 4: 离线模型管理
// =================================================================================================

@Composable
private fun OfflineModelsTab(viewModel: AudioTranslatorViewModel) {
    val bundledState by viewModel.bundledInitState.collectAsStateWithLifecycle()
    val readyModelIds by viewModel.readyModelIds.collectAsStateWithLifecycle()
    val isMtReady by viewModel.isMtReady.collectAsStateWithLifecycle()
    val asrBundledError by viewModel.asrBundledError.collectAsStateWithLifecycle()
    val mtBundledError by viewModel.mtBundledError.collectAsStateWithLifecycle()
    val recognitionMode by viewModel.recognitionMode.collectAsStateWithLifecycle()
    val availableStorageMb by viewModel.availableStorageMb.collectAsStateWithLifecycle()

    var parakeetSizeMb by remember { mutableStateOf(0L) }
    var opusMtSizeMb by remember { mutableStateOf(0L) }

    LaunchedEffect(readyModelIds, isMtReady, bundledState) {
        withContext(Dispatchers.IO) {
            parakeetSizeMb = viewModel.getModelFolderSizeMb("parakeet_v2_en")
            opusMtSizeMb = viewModel.getModelFolderSizeMb("_mt_en_zh")
        }
    }

    val isParakeetReady = ModelManager.DEFAULT_ACCURATE_MODEL_ID in readyModelIds
    val totalModelsMb = parakeetSizeMb + opusMtSizeMb

    // Precision profile selector (maps to RecognitionMode while keeping Parakeet TDT v2 active)
    var selectedProfile by remember(recognitionMode) {
        mutableIntStateOf(if (recognitionMode == RecognitionMode.ACCURACY) 0 else 1)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "离线模型管理",
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = StormSilverWhite
        )
        HorizontalDivider(color = StormBorderSubtle, thickness = 0.5.dp)

        // 顶部模型精度档位方案切换
        PanelSectionLabel("识别精度档位")
        StormSegmentedRow(
            options = listOf(0 to "高精度内置", 1 to "低延迟流式"),
            selected = selectedProfile,
            onSelect = { profile ->
                selectedProfile = profile
                val targetMode = if (profile == 0) RecognitionMode.ACCURACY else RecognitionMode.SPEED
                viewModel.setRecognitionMode(targetMode)
            }
        )
        Text(
            text = if (selectedProfile == 0) {
                "当前使用内置 Parakeet TDT v2 完整语境高精度识别"
            } else {
                "优先实时流式逐词输出（需确保对应流式模型已就绪）"
            },
            fontSize = 11.5.sp,
            color = StormSilverWhite.copy(alpha = 0.55f)
        )

        // 释放进度条（仅在首次解压期间展示）
        if (bundledState is BundledModelState.Extracting) {
            val extracting = bundledState as BundledModelState.Extracting
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x207CE8FF))
                    .border(0.5.dp, StormIceCyan.copy(alpha = 0.40f), RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val pct = (extracting.progress * 100).toInt().coerceIn(0, 100)
                Text(
                    text = "正在释放内置模型 $pct% (${extracting.copiedMb} / ${extracting.totalMb} MB)",
                    fontSize = 12.sp,
                    color = StormSilverWhite
                )
                LinearProgressIndicator(
                    progress = { extracting.progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = StormIceCyan,
                    trackColor = Color(0x28FFFFFF)
                )
            }
        }

        // 1. Parakeet TDT v2（本地英文语音识别）
        BuiltInModelStatusCard(
            name = "Parakeet TDT v2",
            role = "本地英文语音识别",
            isReady = isParakeetReady,
            isExtracting = bundledState is BundledModelState.Extracting && !isParakeetReady,
            errorText = asrBundledError,
            diskSizeText = if (parakeetSizeMb > 0L) "$parakeetSizeMb MB" else "约 640 MB",
            onRetry = { viewModel.retryBundledExtraction() }
        )

        // 2. OPUS-MT EN-ZH（本地英汉双语翻译）
        BuiltInModelStatusCard(
            name = "OPUS-MT EN-ZH",
            role = "本地英汉双语翻译",
            isReady = isMtReady,
            isExtracting = bundledState is BundledModelState.Extracting && !isMtReady,
            errorText = mtBundledError,
            diskSizeText = if (opusMtSizeMb > 0L) "$opusMtSizeMb MB" else "约 120 MB",
            onRetry = { viewModel.retryBundledExtraction() }
        )

        // 存储占用汇总
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(StormCardGlass)
                .border(0.5.dp, StormBorderSubtle, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "本地模型总占用",
                fontSize = 12.sp,
                color = StormSilverWhite.copy(alpha = 0.65f)
            )
            Text(
                text = "${totalModelsMb} MB · 可用 ${formatStorage(availableStorageMb)}",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = StormSilverWhite.copy(alpha = 0.88f)
            )
        }

        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
private fun BuiltInModelStatusCard(
    name: String,
    role: String,
    isReady: Boolean,
    isExtracting: Boolean,
    errorText: String?,
    diskSizeText: String,
    onRetry: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    val statusColor = when {
        errorText != null -> LumaErrorSoft
        isReady -> LumaStatusGreen
        else -> StormIceCyan
    }
    val statusLabel = when {
        errorText != null -> "加载异常"
        isReady -> "已就绪"
        isExtracting -> "释放中"
        else -> "等待初始化"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(StormCardGlass)
            .border(0.5.dp, StormBorderSubtle, shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = StormSilverWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = role,
                    fontSize = 11.5.sp,
                    color = StormSilverWhite.copy(alpha = 0.58f)
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.5.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )
                Text(
                    text = statusLabel,
                    fontSize = 12.sp,
                    color = statusColor
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "本地存储占用：$diskSizeText",
                fontSize = 11.5.sp,
                color = StormSilverWhite.copy(alpha = 0.65f)
            )
            if (errorText != null) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0x28FFFFFF))
                        .clickable(onClick = onRetry)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "重试",
                        tint = StormIceCyan,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(text = "重试", fontSize = 11.sp, color = StormIceCyan)
                }
            }
        }

        if (errorText != null) {
            Text(
                text = errorText,
                fontSize = 11.sp,
                color = LumaErrorSoft
            )
        }
    }
}

// =================================================================================================
// SHARED FROSTED GLASS CONTROLS & HELPERS
// =================================================================================================

@Composable
private fun PanelSectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.6.sp,
        color = StormSilverWhite.copy(alpha = 0.68f)
    )
}

@Composable
private fun <T> StormSegmentedRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit
) {
    val containerShape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(containerShape)
            .background(Color(0x18FFFFFF))
            .border(0.5.dp, StormBorderSubtle, containerShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            val itemShape = RoundedCornerShape(8.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(itemShape)
                    .background(if (isSelected) Color(0x307CE8FF) else Color.Transparent)
                    .border(
                        width = if (isSelected) 0.6.dp else 0.dp,
                        color = if (isSelected) StormIceCyan.copy(alpha = 0.55f) else Color.Transparent,
                        shape = itemShape
                    )
                    .clickable { onSelect(value) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    fontSize = 12.sp,
                    fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                    color = if (isSelected) StormSilverWhite else StormSilverWhite.copy(alpha = 0.65f),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun StormSliderBlock(
    title: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                fontSize = 13.sp,
                color = StormSilverWhite.copy(alpha = 0.88f)
            )
            Text(
                text = valueLabel,
                fontSize = 12.sp,
                color = StormIceCyan
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = StormSilverWhite,
                activeTrackColor = StormIceCyan,
                inactiveTrackColor = Color(0x28FFFFFF)
            )
        )
    }
}

@Composable
private fun StormSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = title,
                fontSize = 13.sp,
                color = StormSilverWhite.copy(alpha = 0.90f)
            )
            if (subtitle != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    color = StormSilverWhite.copy(alpha = 0.50f)
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = StormSilverWhite,
                checkedTrackColor = StormIceCyan.copy(alpha = 0.65f),
                uncheckedThumbColor = StormSilverWhite.copy(alpha = 0.72f),
                uncheckedTrackColor = Color(0x24FFFFFF),
                uncheckedBorderColor = StormBorderSubtle
            )
        )
    }
}

@Composable
private fun StormErrorBanner(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(LumaErrorContainer)
            .border(0.6.dp, LumaErrorSoft.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Filled.ErrorOutline,
            contentDescription = null,
            tint = LumaErrorSoft,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = message,
            fontSize = 12.sp,
            color = StormSilverWhite,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "关闭",
                tint = StormSilverWhite.copy(alpha = 0.75f),
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

private fun copyTextToClipboard(context: Context, text: String, toastMsg: String) {
    if (text.isBlank()) return
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText("LumaSub", text))
    Toast.makeText(context, toastMsg, Toast.LENGTH_SHORT).show()
}

private fun checkNotificationPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}

private fun checkRecordAudioPermission(context: Context): Boolean {
    return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED
}

private fun openNotificationSettings(context: Context) {
    try {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        openAppDetailsSettings(context)
    }
}

private fun openAppDetailsSettings(context: Context) {
    try {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        // Ignore if system settings cannot be launched
    }
}

private fun formatStorage(mb: Long): String {
    return if (mb >= 1024L) {
        String.format("%.1f GB", mb / 1024.0)
    } else {
        "$mb MB"
    }
}
