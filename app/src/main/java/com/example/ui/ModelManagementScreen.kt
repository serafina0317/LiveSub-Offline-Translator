package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.asr.AsrModelConfig
import com.example.asr.ModelDownloadState
import com.example.asr.RecognitionMode
import com.example.translate.SupportedLanguage
import com.google.mlkit.nl.translate.TranslateLanguage

private class DeleteRequest(val title: String, val message: String, val onConfirm: () -> Unit)

@Composable
fun ModelManagementScreen(
    viewModel: AudioTranslatorViewModel,
    modifier: Modifier = Modifier
) {
    val downloadState by viewModel.asrDownloadState.collectAsStateWithLifecycle()
    val activeDownloadId by viewModel.activeAsrDownloadId.collectAsStateWithLifecycle()
    val selectedAsrModel by viewModel.selectedAsrModel.collectAsStateWithLifecycle()
    val readyModelIds by viewModel.readyModelIds.collectAsStateWithLifecycle()
    val mode by viewModel.recognitionMode.collectAsStateWithLifecycle()
    val chosenModelIds by viewModel.chosenAsrModelIds.collectAsStateWithLifecycle()
    val lastDownloadId by viewModel.lastAsrDownloadId.collectAsStateWithLifecycle()
    val availableStorageMb by viewModel.availableStorageMb.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val isCapturing by viewModel.isCapturing.collectAsStateWithLifecycle()

    // Focus on English ASR models (bundled Kroko streaming + Moonshine accuracy + optional Parakeet English)
    val englishAsrModels = remember(viewModel.availableAsrModels) {
        viewModel.availableAsrModels.filter { it.languageCode == "en" }
    }
    // Focus on English + Chinese ML Kit offline translation packs
    val packLanguages = remember(viewModel.targetAvailableLanguages) {
        viewModel.targetAvailableLanguages.filter {
            it.code == TranslateLanguage.ENGLISH || it.code == TranslateLanguage.CHINESE
        }
    }
    val downloadedLanguages by viewModel.downloadedLanguages.collectAsStateWithLifecycle()
    val downloadingPacks by viewModel.downloadingPacks.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<DeleteRequest?>(null) }

    pendingDelete?.let { request ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(request.title) },
            text = { Text(request.message) },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    request.onConfirm()
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("取消") } }
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("model_management_screen"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(4.dp))
            StorageSummary(freeMb = availableStorageMb)
        }

        item {
            SectionHeader(
                icon = Icons.Default.Mic,
                title = "离线英文语音识别模型",
                subtitle = "安装包已内置流式英文模型（Kroko）与高精英文短句模型（Moonshine），首次启动自动释放，免翻墙开箱即用。"
            )
        }

        listOf(
            RecognitionMode.SPEED to "流式同步优先（边说边逐词显示）",
            RecognitionMode.ACCURACY to "高精短句优先（整句识别、标点更准）"
        ).forEach { (groupMode, groupTitle) ->
            item(key = "group_${groupMode.name}") {
                Column(modifier = Modifier.padding(top = 6.dp, start = 4.dp)) {
                    Text(
                        text = groupTitle + if (groupMode == mode) "  ·  当前模式" else "",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = if (groupMode == mode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(englishAsrModels.filter { it.mode == groupMode }, key = { it.id }) { model ->
                val isDownloadingThis = activeDownloadId == model.id
                val isInstalled = model.id in readyModelIds
                val isChosenForItsLatency = chosenModelIds[model.mode] == model.id
                val errorModelId = lastDownloadId ?: selectedAsrModel.id
                SpeechModelCard(
                    model = model,
                    isInUse = isInstalled && model.mode == mode && model.id == selectedAsrModel.id,
                    pickedForOtherLatency = if (isInstalled && isChosenForItsLatency && model.mode != mode) latencyLabel(model.mode) else null,
                    switchesLatencyTo = if (model.mode != mode) latencyLabel(model.mode) else null,
                    isInstalled = isInstalled,
                    downloadState = if (isDownloadingThis) downloadState else null,
                    errorMessage = (downloadState as? ModelDownloadState.Error)?.errorMsg
                        ?.takeIf { model.id == errorModelId && !isDownloadingThis },
                    isDownloadingThis = isDownloadingThis,
                    anotherDownloadRunning = activeDownloadId != null && !isDownloadingThis,
                    onSelect = {
                        viewModel.selectAsrModel(model)
                        android.widget.Toast.makeText(
                            context,
                            if (isCapturing) "已选择 ${model.name}，下次点击「开始字幕」时生效"
                            else "已切换为 ${model.name}",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    },
                    onDownload = { viewModel.downloadAsrModel(model) },
                    onDelete = {
                        pendingDelete = DeleteRequest(
                            title = "删除 ${model.name}？",
                            message = "删除后将释放本机存储空间；如需再次使用可重新下载或重装释放。"
                        ) { viewModel.deleteAsrModel(model) }
                    }
                )
            }
        }

        item {
            SectionHeader(
                icon = Icons.Default.Translate,
                title = "谷歌离线翻译包（ML Kit，可选）",
                subtitle = "每个约 30 MB。默认使用「国内必应翻译」免翻墙直连；下载英中离线包后可在无网络环境下自动静默兜底。"
            )
        }

        items(packLanguages, key = { it.code }) { lang ->
            LanguagePackRow(
                language = lang,
                displayNameZh = if (lang.code == TranslateLanguage.ENGLISH) "英语（English）" else "简体中文（Chinese）",
                isDownloaded = lang.code in downloadedLanguages,
                downloadProgress = downloadingPacks[lang.code],
                onDownload = { viewModel.downloadSingleLanguagePack(lang.code) },
                onDelete = {
                    pendingDelete = DeleteRequest(
                        title = "删除离线语言包？",
                        message = "删除后谷歌离线翻译模式将暂不可用，不影响国内必应翻译。"
                    ) { viewModel.deleteLanguageModel(lang.code) }
                }
            )
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@Composable
fun LatencyPreference(
    mode: RecognitionMode,
    modelName: String,
    isModelInstalled: Boolean,
    onSelect: (RecognitionMode) -> Unit,
    onOpenModels: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text("听写模式", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            listOf(
                RecognitionMode.SPEED to "流式同步优先",
                RecognitionMode.ACCURACY to "高精短句优先"
            ).forEach { (option, label) ->
                FilterChip(
                    selected = mode == option,
                    onClick = { onSelect(option) },
                    label = { Text(label) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("latency_${option.name.lowercase()}")
                )
            }
        }
        Text(
            text = if (mode == RecognitionMode.SPEED) {
                "边说边逐词实时出字，停顿推入上区时自动理顺标点大小写并完成最终中文翻译。"
            } else {
                "按短句整段识别（延迟约 1 秒），准确率与标点大小写更出色。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
            Icon(
                imageVector = if (isModelInstalled) Icons.Default.CheckCircle else Icons.Default.CloudDownload,
                contentDescription = null,
                tint = if (isModelInstalled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (isModelInstalled) "当前模型：$modelName（已就绪）" else "当前模型：$modelName（未就绪）",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f)
            )
            if (!isModelInstalled && onOpenModels != null) {
                TextButton(onClick = onOpenModels) { Text("去管理") }
            }
        }
    }
}

@Composable
private fun StorageSummary(freeMb: Long) {
    val low = freeMb in 1 until 500
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("storage_overview_card")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Storage,
                contentDescription = null,
                tint = if (low) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = if (freeMb > 0) "本机剩余可用空间：${formatMb(freeMb)}" else "正在检测存储空间…",
                style = MaterialTheme.typography.bodyMedium,
                color = if (low) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun SectionHeader(icon: ImageVector, title: String, subtitle: String) {
    Column(modifier = Modifier.padding(top = 12.dp, bottom = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp, start = 28.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpeechModelCard(
    model: AsrModelConfig,
    isInUse: Boolean,
    pickedForOtherLatency: String?,
    switchesLatencyTo: String?,
    isInstalled: Boolean,
    downloadState: ModelDownloadState?,
    errorMessage: String?,
    isDownloadingThis: Boolean,
    anotherDownloadRunning: Boolean,
    onSelect: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit
) {
    val isBundled = model.id == "kroko_en" || model.id == "moonshine_en"
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("asr_card_${model.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isInUse) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = if (isInUse) 1.5.dp else 1.dp,
            color = if (isInUse) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LanguageBadge(text = "EN")
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = model.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (isInUse) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Pill(text = "使用中", container = MaterialTheme.colorScheme.primary, content = MaterialTheme.colorScheme.onPrimary)
                        } else if (pickedForOtherLatency != null) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Pill(
                                text = pickedForOtherLatency,
                                container = MaterialTheme.colorScheme.secondaryContainer,
                                content = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                    Text(
                        text = if (isBundled) "内置离线模型 · 英语专精" else "可选扩展模型 · 英语专精",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 8.dp)
            ) {
                if (isBundled) InfoChip("安装包内置")
                InfoChip("体积约 ${formatMb(model.totalSizeBytes / (1024L * 1024L))}")
                InfoChip("内存约 ${model.memoryMb} MB")
                if (model.hasPunctuation) InfoChip("自带标点大小写")
            }

            when {
                isDownloadingThis && downloadState is ModelDownloadState.Downloading -> {
                    ProgressBlock(
                        progress = downloadState.progress,
                        left = "正在下载 ${downloadState.bytesDownloaded / (1024 * 1024)} / ${downloadState.totalBytes / (1024 * 1024)} MB",
                        right = "${(downloadState.progress * 100).toInt()}%"
                    )
                }
                isDownloadingThis && downloadState is ModelDownloadState.Extracting -> {
                    ProgressBlock(
                        progress = downloadState.progress,
                        left = "正在解压模型文件…",
                        right = "${(downloadState.progress * 100).toInt()}%"
                    )
                }
                isInstalled -> Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isInUse) "已就绪 · 当前正在使用" else "已就绪",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.testTag("delete_asr_${model.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "删除模型",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    if (!isInUse) {
                        OutlinedButton(
                            onClick = onSelect,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("select_asr_${model.id}")
                        ) {
                            Text(
                                if (switchesLatencyTo != null) "切换为此模型（同时切至$switchesLatencyTo）"
                                else "使用此模型"
                            )
                        }
                    }
                }
                else -> {
                    Button(
                        onClick = onDownload,
                        enabled = !anotherDownloadRunning,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                            .testTag("download_asr_${model.id}"),
                        contentPadding = ButtonDefaults.ButtonWithIconContentPadding
                    ) {
                        Icon(
                            imageVector = Icons.Default.CloudDownload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (anotherDownloadRunning) "其他模型正在下载中" else "下载模型")
                    }
                }
            }

            if (errorMessage != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }
    }
}

@Composable
private fun LanguagePackRow(
    language: SupportedLanguage,
    displayNameZh: String,
    isDownloaded: Boolean,
    downloadProgress: Int?,
    onDownload: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("lang_pack_${language.code}")
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = language.flagEmoji, fontSize = 22.sp)
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = displayNameZh,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                when {
                    downloadProgress != null -> CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp
                    )
                    isDownloaded -> {
                        Text(
                            text = "已就绪",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.testTag("delete_lang_${language.code}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "删除语言包",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    else -> OutlinedButton(
                        onClick = onDownload,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("download_lang_${language.code}")
                    ) { Text("下载") }
                }
            }
            if (downloadProgress != null) {
                LinearProgressIndicator(
                    progress = { (downloadProgress / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 2.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                )
            }
        }
    }
}

@Composable
private fun LanguageBadge(text: String) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun Pill(text: String, container: Color, content: Color) {
    Surface(shape = RoundedCornerShape(50), color = container) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = content,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun InfoChip(text: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun ProgressBlock(progress: Float?, left: String, right: String) {
    Column(modifier = Modifier.padding(top = 10.dp)) {
        if (progress != null) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
        } else {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(left, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(right, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }
    }
}

private fun formatMb(mb: Long): String =
    if (mb >= 1024) String.format(java.util.Locale.US, "%.1f GB", mb / 1024f) else "$mb MB"
