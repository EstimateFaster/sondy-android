package sondy.fasite.bluebridge.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import sondy.fasite.bluebridge.BuildConfig
import sondy.fasite.bluebridge.SondyUiState
import sondy.fasite.bluebridge.data.prefs.ThemeMode
import sondy.fasite.bluebridge.data.storage.LocalStorageManager
import sondy.fasite.bluebridge.designsystem.*
import sondy.fasite.bluebridge.engine.NarrationMode

/**
 * Reconstructed Profile / Local Studio Management Hub.
 *
 * Replaces the former account/subscription center with a calm, structured, locally-owned
 * workshop dashboard featuring live workspace summaries and progressive secondary screens.
 */
@Composable
fun ProfileHubScreen(
    uiState: SondyUiState,
    onOpenModels: () -> Unit,
    onOpenVoices: () -> Unit,
    onOpenGenerationSettings: () -> Unit,
    onOpenStorage: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenAbout: () -> Unit,
    onSetTheme: (ThemeMode) -> Unit,
    onOpenExternalUrl: (String) -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val stats = uiState.storageStats
    val llmName = uiState.selectedLlmProfile?.name
    val ttsName = uiState.selectedTtsProfile?.name
    val modelSummary = when {
        uiState.hasReadyLlm && uiState.hasReadyTts -> "${llmName ?: "LLM"} · ${ttsName ?: "TTS"}"
        uiState.hasReadyTts -> "已配语音 · 待配文本模型"
        uiState.hasReadyLlm -> "已配文本 · 待配语音模型"
        else -> "尚未配置 API 密钥"
    }
    val narrationLabel = if (uiState.prefs.defaultNarrationMode == NarrationMode.SINGLE_NARRATOR.name) {
        "单人朗读"
    } else {
        "多角色演绎"
    }
    val speedLabel = "${"%.2f".format(uiState.prefs.playbackSpeed).trimEnd('0').trimEnd('.')}x"

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .statusBarsPadding(),
        contentPadding = PaddingValues(
            start = SondyDimens.PagePad,
            end = SondyDimens.PagePad,
            top = 14.dp,
            bottom = 128.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        // Editorial Page Title
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "工坊",
                    fontFamily = type.serifFamily,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.ink,
                )
                Text(
                    text = "本地有声书创作与偏好管理",
                    style = type.caption,
                    color = colors.ink3,
                )
            }
        }

        // Studio Overview Card (Local stats + live engine readiness pills)
        item {
            SondyRevealBlock(delayMillis = 20) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.line),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            StudioMetricCell(
                                value = "${uiState.books.size}",
                                label = "本机作品",
                                modifier = Modifier.weight(1f),
                            )
                            StudioMetricCell(
                                value = "${stats.playableChapterCount}",
                                label = "已生成章节",
                                modifier = Modifier.weight(1f),
                            )
                            StudioMetricCell(
                                value = LocalStorageManager.formatBytes(stats.totalBytes),
                                label = "本地占用",
                                modifier = Modifier.weight(1f),
                            )
                        }

                        HorizontalDivider(color = colors.line)

                        // Engine Readiness Strip (tappable to jump straight to Model Management)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            EngineStatusChip(
                                label = "LLM",
                                value = if (uiState.hasReadyLlm) (llmName ?: "已就绪") else "待配置",
                                ready = uiState.hasReadyLlm,
                                onClick = onOpenModels,
                                modifier = Modifier.weight(1f),
                            )
                            EngineStatusChip(
                                label = "TTS",
                                value = if (uiState.hasReadyTts) (ttsName ?: "已就绪") else "待配置",
                                ready = uiState.hasReadyTts,
                                onClick = onOpenModels,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        // Group 1: Engine & Voices
        item {
            Column {
                Text("引擎与声音", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                Spacer(Modifier.height(6.dp))
                HorizontalDivider(color = colors.line)
                SondyRow(
                    title = "模型管理",
                    icon = SondyIconName.Model,
                    subtitle = modelSummary,
                    subtitleColor = if (!uiState.hasReadyLlm && !uiState.hasReadyTts) colors.accent else null,
                    onClick = onOpenModels,
                )
                SondyRow(
                    title = "音色与音色包",
                    icon = SondyIconName.Mic,
                    subtitle = "${uiState.activeVoicePack.name} · ${uiState.voices.size} 款",
                    onClick = onOpenVoices,
                )
                SondyRow(
                    title = "生成与播放设置",
                    icon = SondyIconName.Sliders,
                    subtitle = "$narrationLabel · 默认语速 $speedLabel",
                    onClick = onOpenGenerationSettings,
                )
            }
        }

        // Group 2: Appearance & Storage
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("外观与存储", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                val themeItems = remember {
                    listOf(
                        ThemeMode.SYSTEM to SegmentedTabItem("跟随系统", SondyIconName.System),
                        ThemeMode.LIGHT to SegmentedTabItem("浅色", SondyIconName.Sun),
                        ThemeMode.DARK to SegmentedTabItem("深色", SondyIconName.Moon),
                    )
                }
                val selectedThemeIdx = themeItems.indexOfFirst { it.first == uiState.prefs.themeMode }.coerceAtLeast(0)
                SondySlidingSegmentedControl(
                    items = themeItems.map { it.second },
                    selectedIndex = selectedThemeIdx,
                    onSelect = { idx -> onSetTheme(themeItems[idx].first) },
                    height = 44.dp,
                    activePillColor = colors.surface2,
                    activeContentColor = colors.ink,
                    inactiveContentColor = colors.ink3,
                )
                Column {
                    HorizontalDivider(color = colors.line)
                    SondyRow(
                        title = "存储与缓存管理",
                        icon = SondyIconName.Layers,
                        subtitle = if (stats.cacheBytes > 0L) {
                            "可清理缓存 ${LocalStorageManager.formatBytes(stats.cacheBytes)}"
                        } else {
                            "音频 ${LocalStorageManager.formatBytes(stats.audioBytes)}"
                        },
                        value = LocalStorageManager.formatBytes(stats.totalBytes),
                        onClick = onOpenStorage,
                    )
                }
            }
        }

        // Group 3: Help, Community & About
        item {
            Column {
                Text("帮助与开源", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                Spacer(Modifier.height(6.dp))
                HorizontalDivider(color = colors.line)
                SondyRow(
                    title = "使用帮助",
                    icon = SondyIconName.Book,
                    subtitle = "模型配置、音色包规范与常见问题",
                    onClick = onOpenHelp,
                )
                SondyRow(
                    title = "开源社区",
                    icon = SondyIconName.Github,
                    subtitle = "GitHub 仓库与问题反馈",
                    onClick = { onOpenExternalUrl(BuildConfig.GITHUB_REPO_URL) },
                )
                SondyRow(
                    title = "关于 Sondy",
                    icon = SondyIconName.Info,
                    value = "v${BuildConfig.VERSION_NAME}",
                    onClick = onOpenAbout,
                )
            }
        }
    }
}

@Composable
private fun StudioMetricCell(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = value,
            style = type.mono.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = label,
            style = type.caption,
            color = colors.ink3,
        )
    }
}

@Composable
private fun EngineStatusChip(
    label: String,
    value: String,
    ready: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (ready) colors.paper2 else colors.accentSoft,
        border = BorderStroke(1.dp, if (ready) colors.line else colors.accent.copy(alpha = 0.25f)),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (ready) colors.ok else colors.accent),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = type.mono.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
                    color = colors.ink3,
                )
                Text(
                    text = value,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (ready) colors.ink else colors.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Secondary Screen: Generation & Playback Preferences
 */
@Composable
fun GenerationSettingsScreen(
    uiState: SondyUiState,
    onBack: () -> Unit,
    onSetDefaultNarrationMode: (NarrationMode) -> Unit,
    onSetAutoPlayOnReady: (Boolean) -> Unit,
    onSetDefaultPlaybackSpeed: (Float) -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val currentMode = runCatching { NarrationMode.valueOf(uiState.prefs.defaultNarrationMode) }
        .getOrDefault(NarrationMode.MULTI_ROLE)
    val speedOptions = listOf(0.8f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

    Column(modifier = Modifier.fillMaxSize().background(colors.paper)) {
        SondyTopBar(title = "生成与播放设置", onBack = onBack)

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = SondyDimens.PagePad, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            // Default Narration Mode
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("新书默认演播模式", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                    val modeItems = remember {
                        listOf(
                            NarrationMode.MULTI_ROLE to SegmentedTabItem("多角色有声剧"),
                            NarrationMode.SINGLE_NARRATOR to SegmentedTabItem("单人旁白朗读"),
                        )
                    }
                    val selectedIdx = if (currentMode == NarrationMode.MULTI_ROLE) 0 else 1
                    SondySlidingSegmentedControl(
                        items = modeItems.map { it.second },
                        selectedIndex = selectedIdx,
                        onSelect = { idx -> onSetDefaultNarrationMode(modeItems[idx].first) },
                        height = 46.dp,
                        activePillColor = colors.surface2,
                        activeContentColor = colors.ink,
                        inactiveContentColor = colors.ink3,
                    )
                    Text(
                        text = if (currentMode == NarrationMode.MULTI_ROLE) {
                            "多角色模式将调用 LLM 进行对话识别与自动选角，并由 TTS 为不同角色分配专属音色。"
                        } else {
                            "单人模式跳过 LLM 剧本标注，直接使用所选旁白音色合成全章，速度更快、开销更低。"
                        },
                        style = type.caption.copy(lineHeight = 19.sp),
                        color = colors.ink3,
                    )
                }
            }

            // Playback Behavior
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("听书播放", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                    HorizontalDivider(color = colors.line)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("首章就绪后自动播放", style = type.body.copy(fontWeight = FontWeight.Medium), color = colors.ink)
                            Text("点击「立即听书」生成目标章节完成后自动开始播放", style = type.caption, color = colors.ink3)
                        }
                        Switch(
                            checked = uiState.prefs.autoPlayOnReady,
                            onCheckedChange = onSetAutoPlayOnReady,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = colors.paper,
                                checkedTrackColor = colors.accent,
                            ),
                        )
                    }
                    HorizontalDivider(color = colors.line)
                }
            }

            // Default Playback Speed
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("默认播放语速", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        speedOptions.forEach { spd ->
                            val active = kotlin.math.abs(uiState.prefs.playbackSpeed - spd) < 0.02f
                            Surface(
                                onClick = { onSetDefaultPlaybackSpeed(spd) },
                                shape = CircleShape,
                                color = if (active) colors.ink else colors.surface,
                                border = if (active) null else BorderStroke(1.dp, colors.line),
                                modifier = Modifier.weight(1f),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(vertical = 10.dp),
                                ) {
                                    Text(
                                        text = "${spd}x",
                                        style = type.mono.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                                        color = if (active) colors.paper else colors.ink2,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Secondary Screen: Storage & Cache Management
 */
@Composable
fun StorageManagementScreen(
    uiState: SondyUiState,
    onBack: () -> Unit,
    onClearCache: () -> Unit,
    onDeleteAllBooks: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val stats = uiState.storageStats
    var showClearCacheConfirm by remember { mutableStateOf(false) }
    var showDeleteAllConfirm by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().background(colors.paper)) {
        SondyTopBar(title = "存储与缓存", onBack = onBack)

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = SondyDimens.PagePad, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.line),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("本机占用总览", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                        Text(
                            text = LocalStorageManager.formatBytes(stats.totalBytes),
                            fontFamily = type.serifFamily,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.ink,
                        )
                        HorizontalDivider(color = colors.line)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("已生成音频（${stats.playableChapterCount} 章）", style = type.caption, color = colors.ink2)
                            Text(LocalStorageManager.formatBytes(stats.audioBytes), style = type.mono.copy(fontSize = 12.sp), color = colors.ink)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("临时与语音片段缓存", style = type.caption, color = colors.ink2)
                            Text(LocalStorageManager.formatBytes(stats.cacheBytes), style = type.mono.copy(fontSize = 12.sp), color = colors.ink)
                        }
                    }
                }
            }

            item {
                Column {
                    Text("清理操作", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = colors.line)
                    SondyRow(
                        title = "清理临时与片段缓存",
                        icon = SondyIconName.Trash,
                        subtitle = "不影响书库作品、已合成整章音频与模型配置",
                        value = if (stats.cacheBytes > 0L) LocalStorageManager.formatBytes(stats.cacheBytes) else "0 B",
                        onClick = { showClearCacheConfirm = true },
                    )
                    SondyRow(
                        title = "删除全部本地作品",
                        icon = SondyIconName.Trash,
                        subtitle = "移除全部 ${uiState.books.size} 部作品原文与音频文件",
                        danger = true,
                        enabled = uiState.books.isNotEmpty(),
                        onClick = { showDeleteAllConfirm = true },
                    )
                }
            }
        }
    }

    if (showClearCacheConfirm) {
        AlertDialog(
            onDismissRequest = { showClearCacheConfirm = false },
            containerColor = colors.surface2,
            title = { Text("清理缓存？", fontFamily = type.serifFamily, fontSize = 21.sp, color = colors.ink) },
            text = { Text("仅清理临时缓存与单句合成缓存，不影响本地作品与已完成章节音频。", style = type.sub, color = colors.ink2) },
            dismissButton = { TextButton(onClick = { showClearCacheConfirm = false }) { Text("取消", color = colors.ink2) } },
            confirmButton = {
                TextButton(onClick = {
                    showClearCacheConfirm = false
                    onClearCache()
                }) { Text("清理", color = colors.accent, fontWeight = FontWeight.SemiBold) }
            },
        )
    }

    if (showDeleteAllConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteAllConfirm = false },
            containerColor = colors.surface2,
            title = { Text("删除所有作品？", fontFamily = type.serifFamily, fontSize = 21.sp, color = colors.ink) },
            text = { Text("将删除本机全部 ${uiState.books.size} 部作品与已生成音频，无法恢复。", style = type.sub, color = colors.ink2) },
            dismissButton = { TextButton(onClick = { showDeleteAllConfirm = false }) { Text("取消", color = colors.ink2) } },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteAllConfirm = false
                    onDeleteAllBooks()
                }) { Text("删除", color = colors.danger, fontWeight = FontWeight.SemiBold) }
            },
        )
    }
}

/**
 * Secondary Screen: Help & Quick Start Guide
 */
@Composable
fun HelpGuideScreen(
    onBack: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenVoices: () -> Unit,
    onReplayOnboarding: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography

    Column(modifier = Modifier.fillMaxSize().background(colors.paper)) {
        SondyTopBar(title = "使用帮助", onBack = onBack)

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = SondyDimens.PagePad, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item {
                HelpCard(
                    step = "01",
                    title = "如何配置 LLM 与 TTS 模型？",
                    body = "前往「工坊 → 模型管理」，分别添加一个语言模型（用于多角色对白与情感标注）和一个语音模型（用于合成音频）。推荐使用 DeepSeek + 阿里云百炼千问语音，或使用 OpenAI 兼容接口及本地 Ollama。",
                    actionLabel = "前往模型管理",
                    onAction = onOpenModels,
                )
            }
            item {
                HelpCard(
                    step = "02",
                    title = "什么是 Sondy Voice Pack（.sondyvoice）？",
                    body = "音色包是 Sondy 的开放 JSON 音色配置文件。你可以自由切换内置音色包、复制并增删音色，或将自己整理的 .sondyvoice 文件导出分享给他人。导出文件不包含任何 API 密钥或个人书库数据。",
                    actionLabel = "管理音色包",
                    onAction = onOpenVoices,
                )
            }
            item {
                HelpCard(
                    step = "03",
                    title = "导入小说与导出有声书",
                    body = "支持 UTF-8 / UTF-16 / GB18030 等常见 TXT 编码与中英文章节自动切分。生成完成后，可在作品详情页随时收听，或一键导出为带章节标记的 M4B 有声书及 MP3 文件。",
                )
            }
            item {
                Column {
                    Text("更多操作", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = colors.line)
                    SondyRow(
                        title = "重新查看首次使用引导",
                        icon = SondyIconName.Refresh,
                        onClick = onReplayOnboarding,
                    )
                    SondyRow(
                        title = "在线文档与音色包协议",
                        icon = SondyIconName.Github,
                        subtitle = "在 GitHub 查看完整教程与 .sondyvoice 规范",
                        onClick = { onOpenExternalUrl(BuildConfig.GITHUB_REPO_URL) },
                    )
                }
            }
        }
    }
}

@Composable
private fun HelpCard(
    step: String,
    title: String,
    body: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.line),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = step,
                    style = type.mono.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                    color = colors.accent,
                )
                Text(
                    text = title,
                    style = type.head.copy(fontSize = 15.5.sp),
                    color = colors.ink,
                )
            }
            Text(
                text = body,
                style = type.caption.copy(fontSize = 13.sp, lineHeight = 20.sp),
                color = colors.ink2,
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(2.dp))
                SondyButton(
                    text = actionLabel,
                    style = ButtonStyle.GHOST,
                    height = 36.dp,
                    onClick = onAction,
                )
            }
        }
    }
}
