package com.example.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.asr.BundledModelState
import com.example.asr.ModelManager
import com.example.translate.SupportedLanguage
import com.example.ui.theme.LumaCardSurface
import com.example.ui.theme.LumaErrorSoft
import com.example.ui.theme.LumaHairline
import com.example.ui.theme.LumaIceMistAccent
import com.example.ui.theme.LumaStatusGreen
import com.example.ui.theme.LumaTextPrimary
import com.example.ui.theme.LumaTextSecondary
import com.google.mlkit.nl.translate.TranslateLanguage

private class DeleteRequest(val title: String, val message: String, val onConfirm: () -> Unit)

@Composable
fun ModelManagementScreen(
    viewModel: AudioTranslatorViewModel,
    modifier: Modifier = Modifier
) {
    val readyModelIds by viewModel.readyModelIds.collectAsStateWithLifecycle()
    val bundledInitState by viewModel.bundledInitState.collectAsStateWithLifecycle()
    val asrBundledError by viewModel.asrBundledError.collectAsStateWithLifecycle()
    val mtBundledError by viewModel.mtBundledError.collectAsStateWithLifecycle()
    val isMtReady by viewModel.isMtReady.collectAsStateWithLifecycle()
    val availableStorageMb by viewModel.availableStorageMb.collectAsStateWithLifecycle()
    val downloadedLanguages by viewModel.downloadedLanguages.collectAsStateWithLifecycle()
    val downloadingPacks by viewModel.downloadingPacks.collectAsStateWithLifecycle()

    val parakeetReady = ModelManager.DEFAULT_ACCURATE_MODEL_ID in readyModelIds
    val opusReady = isMtReady || viewModel.isBuiltInOfflineTranslatorReady()
    val isExtracting = bundledInitState is BundledModelState.Extracting

    val packLanguages = remember(viewModel.targetAvailableLanguages) {
        viewModel.targetAvailableLanguages.filter {
            it.code == TranslateLanguage.ENGLISH || it.code == TranslateLanguage.CHINESE
        }
    }
    var showMlKitPacks by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<DeleteRequest?>(null) }

    pendingDelete?.let { request ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(request.title, color = LumaTextPrimary) },
            text = { Text(request.message, color = LumaTextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    request.onConfirm()
                }) { Text("删除", color = LumaErrorSoft) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消", color = LumaIceMistAccent) }
            }
        )
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize()
                .padding(horizontal = 20.dp)
                .testTag("model_management_screen"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                StorageCard(freeMb = availableStorageMb)
            }

            if (bundledInitState is BundledModelState.Extracting) {
                val extracting = bundledInitState as BundledModelState.Extracting
                item {
                    val shape = RoundedCornerShape(14.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(LumaCardSurface)
                            .border(0.6.dp, LumaHairline, shape)
                            .padding(14.dp)
                    ) {
                        Text(extracting.message, fontSize = 13.sp, color = LumaTextPrimary, fontWeight = FontWeight.Medium)
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { extracting.progress.coerceIn(0f, 1f) },
                            color = LumaIceMistAccent,
                            trackColor = LumaHairline,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                        )
                    }
                }
            }

            item {
                ModelSectionTitle(
                    icon = Icons.Default.Mic,
                    title = "内置高精度英文语音识别",
                    subtitle = "已直接内置于安装包内，首次启动自动释放，免翻墙开箱即用。"
                )
            }

            item {
                BuiltInEngineCard(
                    badge = "EN",
                    title = "Parakeet TDT v2 (English)",
                    subtitle = "NVIDIA 0.6B INT8 量化版 · 500ms 句首防吞词 · 伪流式低延迟刷新",
                    isReady = parakeetReady,
                    isExtracting = isExtracting,
                    errorMessage = asrBundledError ?: (bundledInitState as? BundledModelState.Error)?.message?.takeIf { !parakeetReady },
                    onRetry = { viewModel.retryBundledExtraction() }
                )
            }

            item {
                ModelSectionTitle(
                    icon = Icons.Default.Translate,
                    title = "内置开源离线英译中引擎",
                    subtitle = "负责底行毫秒级实时中文草稿，以及断网/必应超时时的无缝兜底。"
                )
            }

            item {
                BuiltInEngineCard(
                    badge = "MT",
                    title = "OPUS-MT (English → 简体中文)",
                    subtitle = "MarianMT 开源量化模型 · 本地 ONNX 离线推理 · 零 API Key",
                    isReady = opusReady,
                    isExtracting = isExtracting,
                    errorMessage = mtBundledError ?: (bundledInitState as? BundledModelState.Error)?.message?.takeIf { !opusReady },
                    onRetry = { viewModel.retryBundledExtraction() }
                )
            }

            // Collapsed optional ML Kit footer so the screen stays focused on built-in models
            item {
                Spacer(modifier = Modifier.height(6.dp))
                val footerShape = RoundedCornerShape(14.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(footerShape)
                        .background(LumaCardSurface)
                        .border(0.6.dp, LumaHairline, footerShape)
                        .clickable { showMlKitPacks = !showMlKitPacks }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "谷歌离线翻译包（ML Kit，可选扩展）",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = LumaTextSecondary
                        )
                        Text(
                            text = "默认无需下载；仅在手动切换至谷歌离线模式时使用",
                            fontSize = 11.sp,
                            color = LumaTextSecondary.copy(alpha = 0.72f)
                        )
                    }
                    Icon(
                        imageVector = if (showMlKitPacks) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = LumaTextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (showMlKitPacks) {
                items(packLanguages, key = { it.code }) { lang ->
                    MlKitPackCard(
                        language = lang,
                        displayNameZh = if (lang.code == TranslateLanguage.ENGLISH) "英语（English）" else "简体中文（Chinese）",
                        isDownloaded = lang.code in downloadedLanguages,
                        downloadProgress = downloadingPacks[lang.code],
                        onDownload = { viewModel.downloadSingleLanguagePack(lang.code) },
                        onDelete = {
                            pendingDelete = DeleteRequest(
                                title = "删除离线语言包？",
                                message = "删除后仅影响谷歌离线（ML Kit）模式，不影响内置 OPUS-MT 与必应翻译。"
                            ) { viewModel.deleteLanguageModel(lang.code) }
                        }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun StorageCard(freeMb: Long) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(LumaCardSurface)
            .border(0.6.dp, LumaHairline, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("storage_overview_card"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.Storage,
            contentDescription = null,
            tint = LumaIceMistAccent,
            modifier = Modifier.size(17.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = if (freeMb > 0) "本机剩余可用空间：${formatMb(freeMb)}" else "正在检测存储空间…",
            fontSize = 13.sp,
            color = LumaTextPrimary
        )
    }
}

@Composable
private fun ModelSectionTitle(icon: ImageVector, title: String, subtitle: String) {
    Column(modifier = Modifier.padding(top = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(imageVector = icon, contentDescription = null, tint = LumaIceMistAccent, modifier = Modifier.size(17.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = LumaTextPrimary)
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = subtitle,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = LumaTextSecondary,
            modifier = Modifier.padding(start = 25.dp)
        )
    }
}

@Composable
private fun BuiltInEngineCard(
    badge: String,
    title: String,
    subtitle: String,
    isReady: Boolean,
    isExtracting: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(LumaCardSurface)
            .border(0.6.dp, if (isReady) LumaIceMistAccent.copy(alpha = 0.35f) else LumaHairline, shape)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x22EAF0F6)),
                contentAlignment = Alignment.Center
            ) {
                Text(text = badge, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = LumaIceMistAccent)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = LumaTextPrimary)
                Spacer(modifier = Modifier.height(2.dp))
                Text(text = subtitle, fontSize = 11.sp, lineHeight = 16.sp, color = LumaTextSecondary)
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val dotColor = when {
                isReady -> LumaStatusGreen
                errorMessage != null -> LumaErrorSoft
                else -> LumaTextSecondary
            }
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = when {
                    isReady -> "已就绪"
                    isExtracting -> "正在释放模型…"
                    errorMessage != null -> errorMessage
                    else -> "未就绪（请点击重试）"
                },
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = dotColor,
                modifier = Modifier.weight(1f)
            )
            if (!isReady && !isExtracting) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .border(0.6.dp, LumaIceMistAccent.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                        .clickable(onClick = onRetry)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, tint = LumaIceMistAccent, modifier = Modifier.size(13.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("重试", fontSize = 11.sp, color = LumaIceMistAccent, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun MlKitPackCard(
    language: SupportedLanguage,
    displayNameZh: String,
    isDownloaded: Boolean,
    downloadProgress: Int?,
    onDownload: () -> Unit,
    onDelete: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(LumaCardSurface)
            .border(0.6.dp, LumaHairline, shape)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("lang_pack_${language.code}")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = language.flagEmoji, fontSize = 20.sp)
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = displayNameZh,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = LumaTextPrimary,
                modifier = Modifier.weight(1f)
            )
            when {
                downloadProgress != null -> CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = LumaIceMistAccent
                )
                isDownloaded -> {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = LumaStatusGreen, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("已就绪", fontSize = 12.sp, color = LumaStatusGreen, fontWeight = FontWeight.Medium)
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "删除", tint = LumaErrorSoft, modifier = Modifier.size(18.dp))
                    }
                }
                else -> Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .border(0.6.dp, LumaIceMistAccent.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                        .clickable(onClick = onDownload)
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                        .testTag("download_lang_${language.code}")
                ) {
                    Text("下载", fontSize = 12.sp, color = LumaIceMistAccent, fontWeight = FontWeight.Medium)
                }
            }
        }
        if (downloadProgress != null) {
            LinearProgressIndicator(
                progress = { (downloadProgress / 100f).coerceIn(0f, 1f) },
                color = LumaIceMistAccent,
                trackColor = LumaHairline,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
            )
        }
    }
}

private fun formatMb(mb: Long): String =
    if (mb >= 1024) String.format(java.util.Locale.US, "%.1f GB", mb / 1024f) else "$mb MB"
