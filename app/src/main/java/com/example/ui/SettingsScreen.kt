package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audio.NoiseReduction
import com.example.data.AppSettings
import com.example.overlay.SubtitleDisplayMode
import com.example.translate.TranslationEngineType
import com.google.mlkit.nl.translate.TranslateLanguage
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun SettingsScreen(
    viewModel: AudioTranslatorViewModel,
    onOpenModels: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var showDeveloper by rememberSaveable { mutableStateOf(false) }
    if (showDeveloper) {
        BackHandler { showDeveloper = false }
        DeveloperSettings(viewModel = viewModel, onBack = { showDeveloper = false }, modifier = modifier)
    } else {
        UserSettings(viewModel = viewModel, onOpenDeveloper = { showDeveloper = true }, onOpenModels = onOpenModels, modifier = modifier)
    }
}

@Composable
private fun UserSettings(
    viewModel: AudioTranslatorViewModel,
    onOpenDeveloper: () -> Unit,
    onOpenModels: (() -> Unit)?,
    modifier: Modifier
) {
    val settings by viewModel.appSettings.collectAsStateWithLifecycle()
    val repo = viewModel.settingsRepository
    val scope = rememberCoroutineScope()
    val downloadedLanguages by viewModel.downloadedLanguages.collectAsStateWithLifecycle()
    val downloadingPacks by viewModel.downloadingPacks.collectAsStateWithLifecycle()
    val engineType by viewModel.translationEngineType.collectAsStateWithLifecycle()

    val mlKitZhReady = TranslateLanguage.ENGLISH in downloadedLanguages && TranslateLanguage.CHINESE in downloadedLanguages
    val isDownloadingMlKit = TranslateLanguage.ENGLISH in downloadingPacks || TranslateLanguage.CHINESE in downloadingPacks

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("settings_screen_container"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Speech Recognition & Denoiser
        SettingsGroup(icon = Icons.Default.RecordVoiceOver, title = "听写与降噪") {
            val mode by viewModel.recognitionMode.collectAsStateWithLifecycle()
            val model by viewModel.selectedAsrModel.collectAsStateWithLifecycle()
            val ready by viewModel.readyModelIds.collectAsStateWithLifecycle()
            LatencyPreference(
                mode = mode,
                modelName = model.name,
                isModelInstalled = model.id in ready,
                onSelect = { viewModel.setRecognitionMode(it) },
                onOpenModels = onOpenModels
            )

            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            ChoiceSetting(
                title = "内置人声降噪（GTCRN）",
                subtitle = "识别前实时过滤视频背景音乐与环境杂音，默认开启「标准」档位。" +
                    if (viewModel.modelManager.isDenoiserAllowed()) "" else "\n当前机型因兼容问题已自动关闭降噪。",
                options = listOf(
                    NoiseReduction.OFF.code to "关闭",
                    NoiseReduction.NORMAL.code to "标准（默认）",
                    NoiseReduction.STRONG.code to "强力"
                ),
                selected = NoiseReduction.fromCode(settings.noiseReduction).code,
                tagPrefix = "chip_noise_reduction_"
            ) { scope.launch { repo.updateNoiseReduction(it) } }
        }

        // 2. Free Multi-Engine Translation (Zero API Key)
        SettingsGroup(icon = Icons.Default.Translate, title = "翻译引擎（全部免费免 Key）") {
            ChoiceSetting(
                title = "英译中翻译来源",
                subtitle = "国内用户推荐默认「国内必应翻译」免翻墙直连；断网时若已下载离线包将自动静默降级至谷歌离线翻译。",
                options = TranslationEngineType.entries.map { it.code to it.label },
                selected = engineType.code,
                tagPrefix = "chip_translation_engine_"
            ) { code ->
                viewModel.setTranslationEngine(TranslationEngineType.fromCode(code))
            }

            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (mlKitZhReady) Icons.Default.CheckCircle else Icons.Default.CloudDownload,
                        contentDescription = null,
                        tint = if (mlKitZhReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "谷歌离线翻译中文包（ML Kit）",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = when {
                                isDownloadingMlKit -> "正在下载英中离线语言包…"
                                mlKitZhReady -> "已就绪（支持 100% 断网离线翻译与兜底）"
                                else -> "未下载（不影响默认必应翻译正常使用）"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (isDownloadingMlKit) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else if (!mlKitZhReady) {
                        OutlinedButton(
                            onClick = { viewModel.downloadChineseOfflinePacks() },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("download_mlkit_zh_pack_button")
                        ) {
                            Text("一键下载")
                        }
                    }
                }
            }
        }

        // 3. Subtitle Appearance
        SettingsGroup(icon = Icons.Default.Subtitles, title = "字幕外观与悬浮窗") {
            ChoiceSetting(
                title = "显示模式",
                subtitle = "双语模式默认英文大字在上方（主角），中文小字浅灰在下方辅助。",
                options = SubtitleDisplayMode.entries.map { it.code to it.label },
                selected = SubtitleDisplayMode.fromCode(settings.displayMode).code,
                tagPrefix = "chip_display_mode_"
            ) { scope.launch { repo.updateDisplayMode(it) } }

            val enSize = settings.fontSizeSp.coerceIn(12f, 28f)
            val zhSize = (enSize - 3f).coerceAtLeast(11f)
            SliderSetting(
                title = "英文字号大小（中文联动）",
                value = enSize,
                valueText = "英 ${enSize.toInt()}sp / 中 ${zhSize.toInt()}sp",
                range = 12f..28f,
                steps = 15,
                tag = "slider_font_size"
            ) { scope.launch { repo.updateFontSize(it) } }

            SliderSetting(
                title = "背景透明度",
                value = settings.overlayOpacity,
                valueText = "${(settings.overlayOpacity * 100).toInt()}%",
                range = 0.05f..1f,
                tag = "slider_overlay_opacity"
            ) { scope.launch { repo.updateOverlayOpacity(it) } }

            SliderSetting(
                title = "文字透明度",
                value = settings.textOpacity,
                valueText = "${(settings.textOpacity * 100).toInt()}%",
                range = 0.3f..1f,
                tag = "slider_text_opacity"
            ) { scope.launch { repo.updateTextOpacity(it) } }

            SwitchSetting(
                title = "开始识别时自动弹出悬浮窗",
                subtitle = "点击「开始字幕」后自动显示双语悬浮窗，方便切到视频 App 观看",
                checked = settings.isAutoOverlayEnabled,
                tag = "toggle_auto_overlay"
            ) { scope.launch { repo.updateAutoOverlay(it) } }
        }

        ResetButton(text = "恢复默认外观与翻译设置", tag = "reset_settings_button") {
            scope.launch { repo.resetUserDefaults() }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenDeveloper)
                .testTag("open_developer_settings")
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Build, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("高级音频与断句调优", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "断句停顿时长、软切分阈值与文字描边参数（默认值已针对英语视频调优）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun DeveloperSettings(
    viewModel: AudioTranslatorViewModel,
    onBack: () -> Unit,
    modifier: Modifier
) {
    val settings by viewModel.appSettings.collectAsStateWithLifecycle()
    val repo = viewModel.settingsRepository
    val scope = rememberCoroutineScope()
    val defaults = AppSettings()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag("developer_settings_container"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("developer_settings_back")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
            }
            Column {
                Text("高级调优设置", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "修改将在下次点击「开始字幕」时生效",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        SettingsGroup(icon = Icons.Default.GraphicEq, title = "音频预处理") {
            SwitchSetting(
                title = "轻声人声增益",
                subtitle = "自动提升视频中较小的人声音量（最高 +18 dB），默认开启",
                checked = settings.isQuietVoiceBoostEnabled,
                tag = "toggle_quiet_boost"
            ) { scope.launch { repo.updateQuietVoiceBoost(it) } }

            SwitchSetting(
                title = "过滤低频轰鸣（80Hz）",
                subtitle = "滤除低频底噪与电流声，不影响正常英语人声，默认开启",
                checked = settings.isVoiceIsolationEnabled,
                tag = "toggle_voice_isolation"
            ) { scope.launch { repo.updateVoiceIsolation(it) } }

            SliderSetting(
                title = "静音门限",
                subtitle = "句间静音抑制阈值，过高可能切掉轻声词尾，默认关闭",
                value = settings.noiseGateThreshold,
                valueText = if (settings.noiseGateThreshold <= 0.0005f) "关闭" else "${(settings.noiseGateThreshold * 1000).toInt()}",
                range = 0f..0.05f,
                tag = "slider_noise_gate"
            ) { scope.launch { repo.updateNoiseGateThreshold(if (it < 0.001f) 0f else it) } }
        }

        SettingsGroup(icon = Icons.Default.RecordVoiceOver, title = "流式断句与防卡死") {
            SliderSetting(
                title = "停顿断句时长",
                subtitle = "说话人停顿超过该时长即定稿推入上区，默认 ${format1(defaults.silenceEndpointDelay)} 秒",
                value = settings.silenceEndpointDelay,
                valueText = "${format1(settings.silenceEndpointDelay)} 秒",
                range = 0.3f..2.5f,
                steps = 21,
                tag = "slider_endpoint_delay"
            ) { scope.launch { repo.updateSilenceEndpointDelay(it) } }

            SliderSetting(
                title = "单句最长时长（防憋字）",
                subtitle = "连续不换气说话超过该时长自动软切分，默认 ${format1(defaults.maxUtteranceWindow)} 秒",
                value = settings.maxUtteranceWindow,
                valueText = "${format1(settings.maxUtteranceWindow)} 秒",
                range = 5f..25f,
                steps = 19,
                tag = "slider_max_utterance"
            ) { scope.launch { repo.updateMaxUtteranceWindow(it) } }

            SwitchSetting(
                title = "整句语义拼接",
                subtitle = "短停顿拆开的半句尽量合并为完整句子再定稿翻译，默认开启",
                checked = settings.isSentenceJoiningEnabled,
                tag = "toggle_sentence_joining"
            ) { scope.launch { repo.updateSentenceJoining(it) } }

            SwitchSetting(
                title = "过滤音乐与乱码文本",
                subtitle = "自动拦截纯音乐、掌声或误识别产生的异常字符，默认开启",
                checked = settings.isNoiseTextFilterEnabled,
                tag = "toggle_noise_text_filter"
            ) { scope.launch { repo.updateNoiseTextFilter(it) } }

            SwitchSetting(
                title = "流式防卡死看门狗",
                subtitle = "持续有声音但 8 秒无识别输出时自动重置识别流，默认开启",
                checked = settings.isAntiFreezeWatchdogEnabled,
                tag = "toggle_anti_freeze"
            ) { scope.launch { repo.updateAntiFreezeWatchdog(it) } }
        }

        SettingsGroup(icon = Icons.Default.TextFields, title = "文字描边阴影") {
            SwitchSetting(
                title = "字幕文字阴影",
                subtitle = "在亮色视频画面上提升字幕可读性，默认开启",
                checked = settings.isTextOutlineShadowEnabled,
                tag = "toggle_text_shadow"
            ) { scope.launch { repo.updateTextOutlineShadow(it) } }

            SliderSetting(
                title = "阴影柔和度",
                value = settings.textShadowRadius,
                valueText = format1(settings.textShadowRadius),
                range = 0f..10f,
                steps = 9,
                tag = "slider_shadow_radius"
            ) { scope.launch { repo.updateTextShadowRadius(it) } }
        }

        ResetButton(text = "恢复高级默认参数", tag = "reset_developer_settings_button") {
            scope.launch { repo.resetDeveloperDefaults() }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

private fun format1(value: Float) = String.format(Locale.US, "%.1f", value)

@Composable
private fun SettingsGroup(
    icon: ImageVector,
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun SettingTitle(title: String, valueText: String?, subtitle: String?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        if (valueText != null) {
            Text(valueText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
    if (subtitle != null) {
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SliderSetting(
    title: String,
    value: Float,
    valueText: String,
    range: ClosedFloatingPointRange<Float>,
    tag: String,
    subtitle: String? = null,
    steps: Int = 0,
    onChange: (Float) -> Unit
) {
    Column(modifier = Modifier.padding(vertical = 6.dp)) {
        SettingTitle(title, valueText, subtitle)
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(tag)
        )
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun <T> ChoiceSetting(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    tagPrefix: String,
    subtitle: String? = null,
    onSelect: (T) -> Unit
) {
    Column(modifier = Modifier.padding(vertical = 6.dp)) {
        SettingTitle(title, null, subtitle)
        Spacer(modifier = Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            options.forEach { (value, label) ->
                FilterChip(
                    selected = value == selected,
                    onClick = { onSelect(value) },
                    label = { Text(label, maxLines = 1) },
                    modifier = Modifier.testTag("$tagPrefix$value")
                )
            }
        }
    }
}

@Composable
private fun SwitchSetting(
    title: String,
    subtitle: String?,
    checked: Boolean,
    tag: String,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            SettingTitle(title, null, subtitle)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.testTag(tag))
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
}

@Composable
private fun ResetButton(text: String, tag: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag(tag)
    ) {
        Icon(Icons.Default.Restore, contentDescription = null)
        Spacer(modifier = Modifier.width(8.dp))
        Text(text)
    }
}
