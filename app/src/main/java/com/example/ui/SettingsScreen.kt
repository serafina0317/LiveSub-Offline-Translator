package com.example.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audio.NoiseReduction
import com.example.overlay.SpeechPacing
import com.example.overlay.SubtitleDisplayMode
import com.example.translate.TranslationEngineType
import com.example.ui.theme.LumaBgTop
import com.example.ui.theme.LumaCardSurface
import com.example.ui.theme.LumaErrorSoft
import com.example.ui.theme.LumaHairline
import com.example.ui.theme.LumaIceMistAccent
import com.example.ui.theme.LumaStatusGreen
import com.example.ui.theme.LumaTextPrimary
import com.example.ui.theme.LumaTextSecondary
import com.google.mlkit.nl.translate.TranslateLanguage
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    viewModel: AudioTranslatorViewModel,
    onOpenModels: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val settings by viewModel.appSettings.collectAsStateWithLifecycle()
    val repo = viewModel.settingsRepository
    val scope = rememberCoroutineScope()
    val downloadedLanguages by viewModel.downloadedLanguages.collectAsStateWithLifecycle()
    val downloadingPacks by viewModel.downloadingPacks.collectAsStateWithLifecycle()
    val engineType by viewModel.translationEngineType.collectAsStateWithLifecycle()
    val mode by viewModel.recognitionMode.collectAsStateWithLifecycle()
    val model by viewModel.selectedAsrModel.collectAsStateWithLifecycle()
    val ready by viewModel.readyModelIds.collectAsStateWithLifecycle()

    // Trigger permission re-check whenever user returns from system settings
    var permRefreshTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) permRefreshTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val hasOverlayPerm = remember(permRefreshTick) { Settings.canDrawOverlays(context) }
    val hasNotifPerm = remember(permRefreshTick) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }
    val isIgnoringBattery = remember(permRefreshTick) {
        val pm = context.getSystemService(PowerManager::class.java)
        pm?.isIgnoringBatteryOptimizations(context.packageName) ?: true
    }

    val mlKitZhReady = TranslateLanguage.ENGLISH in downloadedLanguages && TranslateLanguage.CHINESE in downloadedLanguages
    val isDownloadingMlKit = TranslateLanguage.ENGLISH in downloadingPacks || TranslateLanguage.CHINESE in downloadingPacks
    val opusReady by viewModel.isMtReady.collectAsStateWithLifecycle()
    val currentPacing = SpeechPacing.fromSilence(settings.silenceEndpointDelay)

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .testTag("settings_screen_container"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
        // 1. Speech Recognition & Pacing
        FrostedSettingsCard(title = "听写与语速断句") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (model.id in ready) LumaStatusGreen else LumaTextSecondary)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("内置引擎：Parakeet TDT v2 (English)", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = LumaTextPrimary)
                    Text(
                        text = if (model.id in ready) "已就绪 · 500ms 句首防吞词 + 伪流式低延迟刷新" else "正在初始化内置模型…",
                        fontSize = 11.sp,
                        color = LumaTextSecondary
                    )
                }
            }

            SettingHairline()

            FrostedChoiceGroup(
                title = "语速断句停顿",
                subtitle = "防电影戏剧停顿误切句，下次开始字幕生效",
                options = SpeechPacing.entries.map { it.code to it.label },
                selected = currentPacing.code,
                tagPrefix = "chip_speech_pacing_"
            ) { code ->
                val chosen = SpeechPacing.entries.first { it.code == code }
                scope.launch { repo.updateSilenceEndpointDelay(chosen.silenceSec) }
            }

            SettingHairline()

            FrostedChoiceGroup(
                title = "内置人声降噪（GTCRN）",
                subtitle = "观影/游戏内录默认关闭以防吞轻读辅音；嘈杂环境麦克风收音时可开启",
                options = listOf(
                    NoiseReduction.OFF.code to "关闭（默认）",
                    NoiseReduction.NORMAL.code to "标准",
                    NoiseReduction.STRONG.code to "强力"
                ),
                selected = NoiseReduction.fromCode(settings.noiseReduction).code,
                tagPrefix = "chip_noise_reduction_"
            ) { scope.launch { repo.updateNoiseReduction(it) } }
        }

        // 2. Free Multi-Engine Translation (Zero API Key)
        FrostedSettingsCard(title = "翻译引擎（100% 免费免 Key）") {
            FrostedSwitchRow(
                title = "底行仅显示英文（说完再出中文）",
                subtitle = "默认关闭（底行即时用内置离线引擎刷新浅灰中文草稿，定稿后自动用必应锁定高质量译文）",
                checked = settings.bottomLineEnglishOnly,
                tag = "toggle_bottom_line_en_only"
            ) { scope.launch { repo.updateBottomLineEnglishOnly(it) } }

            SettingHairline()

            FrostedChoiceGroup(
                title = "英译中策略",
                subtitle = if (opusReady) {
                    "已内置开源离线翻译模型（OPUS-MT）；智能自动优先走国内必应，断网或超时自动无缝切换离线引擎。"
                } else {
                    "智能自动优先使用国内必应免费翻译，异常时自动静默兜底。"
                },
                options = TranslationEngineType.entries.map { it.code to it.label },
                selected = engineType.code,
                tagPrefix = "chip_translation_engine_"
            ) { code ->
                viewModel.setTranslationEngine(TranslationEngineType.fromCode(code))
            }

            SettingHairline()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (mlKitZhReady) Icons.Default.CheckCircle else Icons.Default.CloudDownload,
                    contentDescription = null,
                    tint = if (mlKitZhReady) LumaStatusGreen else LumaTextSecondary,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("谷歌离线翻译包（ML Kit，可选）", fontSize = 13.sp, color = LumaTextPrimary)
                    Text(
                        text = when {
                            isDownloadingMlKit -> "正在下载英中离线语言包…"
                            mlKitZhReady -> "已就绪"
                            else -> "未下载（不影响智能自动与内置离线引擎）"
                        },
                        fontSize = 11.sp,
                        color = LumaTextSecondary
                    )
                }
                if (isDownloadingMlKit) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = LumaIceMistAccent)
                } else if (!mlKitZhReady) {
                    Text(
                        text = "下载",
                        fontSize = 12.sp,
                        color = LumaIceMistAccent,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .border(0.5.dp, LumaIceMistAccent.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                            .clickable { viewModel.downloadChineseOfflinePacks() }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                            .testTag("download_mlkit_zh_pack_button")
                    )
                }
            }
        }

        // 3. Appearance Defaults
        FrostedSettingsCard(title = "悬浮字幕外观（双击悬浮字幕可实时调色）") {
            FrostedChoiceGroup(
                title = "显示模式",
                subtitle = null,
                options = SubtitleDisplayMode.entries.map { it.code to it.label },
                selected = SubtitleDisplayMode.fromCode(settings.displayMode).code,
                tagPrefix = "chip_display_mode_"
            ) { scope.launch { repo.updateDisplayMode(it) } }

            SettingHairline()

            val enSize = settings.fontSizeSp.coerceIn(12f, 30f)
            val zhSize = (enSize - 3.5f).coerceAtLeast(11f)
            FrostedSlider(
                title = "英文字号（中文联动）",
                valueText = "英 ${enSize.toInt()}sp / 中 ${zhSize.toInt()}sp",
                value = enSize,
                range = 12f..30f,
                steps = 17,
                tag = "slider_font_size"
            ) { scope.launch { repo.updateFontSize(it) } }

            FrostedSlider(
                title = "背景透明度",
                valueText = if (settings.overlayOpacity <= 0.005f) "0%（纯透明无框）" else "${(settings.overlayOpacity * 100).toInt()}%",
                value = settings.overlayOpacity.coerceIn(0f, 0.9f),
                range = 0f..0.9f,
                tag = "slider_overlay_opacity"
            ) { scope.launch { repo.updateOverlayOpacity(it) } }

            FrostedSlider(
                title = "文字透明度",
                valueText = "${(settings.textOpacity * 100).toInt()}%",
                value = settings.textOpacity.coerceIn(0.5f, 1f),
                range = 0.5f..1f,
                tag = "slider_text_opacity"
            ) { scope.launch { repo.updateTextOpacity(it) } }

            SettingHairline()

            FrostedSwitchRow(
                title = "文字阴影描边",
                subtitle = "无框纯透明模式下保持清晰可读（默认开启）",
                checked = settings.isTextOutlineShadowEnabled,
                tag = "toggle_text_shadow"
            ) { scope.launch { repo.updateTextOutlineShadow(it) } }

            FrostedSwitchRow(
                title = "显示细边框",
                subtitle = "开启后显示 0.8dp 精致细框（默认关闭）",
                checked = settings.showBorder,
                tag = "toggle_show_border"
            ) { scope.launch { repo.updateShowBorder(it) } }

            FrostedSwitchRow(
                title = "开始字幕时自动弹出悬浮窗",
                subtitle = "横竖屏将分别独立记忆悬浮窗位置与宽度",
                checked = settings.isAutoOverlayEnabled,
                tag = "toggle_auto_overlay"
            ) { scope.launch { repo.updateAutoOverlay(it) } }
        }

        // 4. Anti-Kill & Permission Self-Check Card (Module 6)
        FrostedSettingsCard(title = "权限与防闪退自检") {
            PermissionCheckRow(
                title = "悬浮窗权限",
                subtitle = "允许字幕无框悬浮在视频画面上方",
                granted = hasOverlayPerm,
                onClick = {
                    try {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                        )
                    } catch (_: Exception) {
                        try { context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)) } catch (_: Exception) {}
                    }
                }
            )
            SettingHairline()
            PermissionCheckRow(
                title = "通知权限",
                subtitle = "保障 Android 14+ 系统内录前台服务与锁屏解锁按钮",
                granted = hasNotifPerm,
                onClick = {
                    try {
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        }
                        context.startActivity(intent)
                    } catch (_: Exception) {
                        try {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                            )
                        } catch (_: Exception) {}
                    }
                }
            )
            SettingHairline()
            PermissionCheckRow(
                title = "忽略电池优化（防后台被杀）",
                subtitle = "避免国产系统（ColorOS / 澎湃等）切后台后自动杀掉字幕服务",
                granted = isIgnoringBattery,
                onClick = {
                    try {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:${context.packageName}")
                            )
                        )
                    } catch (_: Exception) {
                        try {
                            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                        } catch (_: Exception) {}
                    }
                }
            )
        }

        OutlinedButton(
            onClick = { scope.launch { repo.resetUserDefaults() } },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .testTag("reset_settings_button")
        ) {
            Icon(Icons.Default.Restore, contentDescription = null, tint = LumaTextSecondary, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("恢复 LumaSub 默认设置", color = LumaTextSecondary, fontSize = 13.sp)
        }

        Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun FrostedSettingsCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(LumaCardSurface)
            .border(0.6.dp, LumaHairline, shape)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Text(
            text = title,
            fontSize = 12.sp,
            letterSpacing = 1.sp,
            fontWeight = FontWeight.Medium,
            color = LumaIceMistAccent
        )
        Spacer(modifier = Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun SettingHairline() {
    HorizontalDivider(
        thickness = 0.5.dp,
        color = LumaHairline,
        modifier = Modifier.padding(vertical = 8.dp)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> FrostedChoiceGroup(
    title: String,
    subtitle: String?,
    options: List<Pair<T, String>>,
    selected: T,
    tagPrefix: String,
    onSelect: (T) -> Unit
) {
    Column {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = LumaTextPrimary)
        if (subtitle != null) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(subtitle, fontSize = 11.sp, lineHeight = 16.sp, color = LumaTextSecondary)
        }
        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (value, label) ->
                val isSelected = value == selected
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isSelected) LumaIceMistAccent else Color(0xFF1A2635))
                        .border(0.5.dp, if (isSelected) LumaIceMistAccent else LumaHairline, RoundedCornerShape(14.dp))
                        .clickable { onSelect(value) }
                        .padding(horizontal = 11.dp, vertical = 6.dp)
                        .testTag("$tagPrefix$value")
                ) {
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                        color = if (isSelected) LumaBgTop else LumaTextPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun FrostedSlider(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    tag: String,
    steps: Int = 0,
    onChange: (Float) -> Unit
) {
    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, fontSize = 13.sp, color = LumaTextPrimary)
            Text(valueText, fontSize = 12.sp, color = LumaIceMistAccent, fontWeight = FontWeight.Medium)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = LumaIceMistAccent,
                activeTrackColor = LumaIceMistAccent,
                inactiveTrackColor = LumaHairline
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
                .testTag(tag)
        )
    }
}

@Composable
private fun FrostedSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    tag: String,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, color = LumaTextPrimary)
            Text(subtitle, fontSize = 11.sp, color = LumaTextSecondary)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = LumaBgTop,
                checkedTrackColor = LumaIceMistAccent,
                uncheckedThumbColor = LumaTextSecondary,
                uncheckedTrackColor = Color(0xFF1F2D3E),
                uncheckedBorderColor = LumaHairline
            ),
            modifier = Modifier.testTag(tag)
        )
    }
}

@Composable
private fun PermissionCheckRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = !granted, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (granted) LumaStatusGreen else LumaErrorSoft)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, color = LumaTextPrimary)
            Text(subtitle, fontSize = 11.sp, color = LumaTextSecondary)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = if (granted) "已开启" else "去开启",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = if (granted) LumaStatusGreen else LumaIceMistAccent
        )
    }
}
