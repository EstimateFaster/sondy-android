package sondy.fasite.bluebridge.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import sondy.fasite.bluebridge.BookWithChapters
import sondy.fasite.bluebridge.BuildConfig
import sondy.fasite.bluebridge.DraftImportState
import sondy.fasite.bluebridge.SondyUiState
import sondy.fasite.bluebridge.data.db.ChapterArtifactEntity
import sondy.fasite.bluebridge.data.db.ChapterEntity
import sondy.fasite.bluebridge.data.db.RoleBindingEntity
import sondy.fasite.bluebridge.data.importer.TxtCharsetOption
import sondy.fasite.bluebridge.designsystem.*
import sondy.fasite.bluebridge.engine.BookExportFormat
import sondy.fasite.bluebridge.engine.ChapterLiveProgress
import sondy.fasite.bluebridge.engine.GenerationRunMode
import sondy.fasite.bluebridge.engine.NarrationMode
import sondy.fasite.bluebridge.engine.TaskState
import sondy.fasite.bluebridge.network.dto.VoiceDto
import sondy.fasite.bluebridge.player.PlayerUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookDetailScreen(
    item: BookWithChapters?,
    roles: List<RoleBindingEntity>,
    chapterArtifacts: Map<String, ChapterArtifactEntity> = emptyMap(),
    chapterLiveProgress: Map<String, ChapterLiveProgress> = emptyMap(),
    playerState: PlayerUiState,
    hasMiniPlayer: Boolean,
    onBack: () -> Unit,
    onOpenGenerating: (String) -> Unit,
    onOpenChapterWorkbench: (bookId: String, chapterId: String) -> Unit = { _, _ -> },
    onStartGeneration: (String) -> Unit = {},
    onStartCustomGeneration: (bookId: String, chapterIds: List<String>, mode: GenerationRunMode, forceReparse: Boolean) -> Unit = { _, _, _, _ -> },
    onPauseTask: (String) -> Unit = {},
    onResumeTask: (String) -> Unit = {},
    onPlayChapter: (String, String?) -> Unit,
    onRetryChapter: (String, String) -> Unit,
    onOpenRoles: (String) -> Unit,
    onRandomizeCover: (String) -> Unit,
    onImportCoverImage: (Uri) -> Unit,
    onRenameBook: (String, String) -> Unit,
    onExportAudioToUri: (BookExportFormat, Uri) -> Unit,
    onDeleteBook: (String) -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    var showCoverSheet by remember { mutableStateOf(false) }
    var showMoreSheet by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var showRenameSheet by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onImportCoverImage(uri)
    }
    val exportM4bLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/mp4")) { uri ->
        if (uri != null) onExportAudioToUri(BookExportFormat.M4B, uri)
    }
    val exportMp3Launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/mpeg")) { uri ->
        if (uri != null) onExportAudioToUri(BookExportFormat.MP3, uri)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper),
    ) {
        SondyTopBar(
            title = "作品",
            onBack = onBack,
            trailing = {
                if (item != null) {
                    IconButton(onClick = { showMoreSheet = true }) {
                        SondyIcon(SondyIconName.More, size = 21.dp, tint = colors.ink)
                    }
                }
            },
        )

        if (item == null) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                SondyEmptyState(title = "作品不存在", body = "该作品可能已被删除。") {
                    SondyButton(text = "返回", onClick = onBack, style = ButtonStyle.GHOST)
                }
            }
            return
        }

        val task = item.latestTask
        val taskState = task?.taskState?.let { runCatching { TaskState.valueOf(it) }.getOrNull() }
        val isRunning = taskState == TaskState.RUNNING || taskState == TaskState.QUEUED
        val totalChapters = item.chapters.size.coerceAtLeast(1)

        // Smart default 5-chapter window starting right after last completed chapter (Story Forge style!)
        val defaultStartIndex = remember(item.book.bookId, item.doneCount, totalChapters) {
            val lastDone = item.chapters.lastOrNull { it.state == "DONE" }?.orderIndex ?: 0
            if (lastDone in 1 until totalChapters) lastDone + 1 else 1
        }
        var runMode by remember(item.book.bookId) { mutableStateOf(GenerationRunMode.FULL) }
        var rangeStart by remember(item.book.bookId, defaultStartIndex) { mutableStateOf(defaultStartIndex) }
        var rangeEnd by remember(item.book.bookId, defaultStartIndex, totalChapters) {
            mutableStateOf((defaultStartIndex + 4).coerceAtMost(totalChapters))
        }
        var forceReparse by remember(item.book.bookId) { mutableStateOf(false) }
        var multiSelectMode by remember(item.book.bookId) { mutableStateOf(false) }
        var customSelectedIds by remember(item.book.bookId) { mutableStateOf(emptySet<String>()) }

        val targetSelectionIds = remember(item.chapters, multiSelectMode, customSelectedIds, rangeStart, rangeEnd) {
            if (multiSelectMode) {
                item.chapters.filter { it.chapterId in customSelectedIds }.map { it.chapterId }
            } else {
                val lo = minOf(rangeStart, rangeEnd).coerceIn(1, totalChapters)
                val hi = maxOf(rangeStart, rangeEnd).coerceIn(lo, totalChapters)
                item.chapters.filter { it.orderIndex in lo..hi }.map { it.chapterId }
            }
        }

        val filteredChapters = remember(item.chapters, searchQuery) {
            val q = searchQuery.trim()
            if (q.isEmpty()) item.chapters else item.chapters.filter {
                it.title.contains(q, ignoreCase = true) || it.orderIndex.toString().contains(q)
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(
                start = SondyDimens.PagePad,
                end = SondyDimens.PagePad,
                top = 8.dp,
                bottom = if (hasMiniPlayer) 104.dp else 36.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Hero
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    SondyBookCover(
                        title = item.book.title,
                        author = item.book.author,
                        cover = item.coverSpec,
                        modifier = Modifier
                            .width(104.dp)
                            .clickable { showCoverSheet = true },
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = item.book.title,
                            fontFamily = type.serifFamily,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.ink,
                        )
                        Text(
                            text = "${item.totalCount} 章 · ${formatCharCount(item.book.charCount)}",
                            style = type.sub,
                            color = colors.ink3,
                        )
                        val (badgeText, badgeTone) = when {
                            taskState == TaskState.WAITING_QUOTA -> "等待额度" to BadgeTone.OCHRE
                            taskState == TaskState.RUNNING || taskState == TaskState.QUEUED -> "生成中" to BadgeTone.ACCENT
                            taskState == TaskState.PAUSED -> "已暂停" to BadgeTone.OUTLINE
                            taskState == TaskState.FAILED || item.failedCount > 0 -> "有章节失败" to BadgeTone.DANGER
                            item.totalCount > 0 && item.doneCount == item.totalCount -> "已完成" to BadgeTone.OK
                            item.doneCount > 0 -> "部分完成" to BadgeTone.OUTLINE
                            else -> "未开始" to BadgeTone.OUTLINE
                        }
                        SondyBadge(text = badgeText, tone = badgeTone)
                    }
                }
            }

            // Quick Playback / Export strip when audio exists
            if (item.doneCount > 0) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SondyButton(
                            text = if (item.book.lastListenedChapterId != null) "继续收听" else "开始收听",
                            icon = SondyIconName.Play,
                            style = ButtonStyle.PRIMARY,
                            onClick = { onPlayChapter(item.book.bookId, null) },
                            modifier = Modifier.weight(1f),
                        )
                        SondyButton(
                            text = "导出音频",
                            icon = SondyIconName.Download,
                            style = ButtonStyle.GHOST,
                            onClick = { showExportSheet = true },
                        )
                    }
                }
            }

            // Story Forge-style Transparent Generation Control Card (Selective Chapters + Mode + Live Status)
            item {
                val activeLive = item.chapters.firstNotNullOfOrNull { chapterLiveProgress[it.chapterId] }
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, if (isRunning) colors.accent.copy(alpha = 0.45f) else colors.line),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (isRunning && task != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator(
                                    color = colors.accent,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(20.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = activeLive?.stageLabel ?: "正在后台处理（${task.completedChapters}/${task.totalChapters} 章）",
                                        style = type.head.copy(fontSize = 15.sp),
                                        color = colors.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "点击任意章节可实时查看剧本分配并逐句试听",
                                        style = type.caption,
                                        color = colors.ink3,
                                    )
                                }
                            }
                            LinearProgressIndicator(
                                progress = { (task.progressFraction ?: 0.05f).coerceIn(0.05f, 1f) },
                                color = colors.accent,
                                trackColor = colors.accentSoft,
                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                SondyButton(
                                    text = "进度详情",
                                    icon = SondyIconName.Layers,
                                    style = ButtonStyle.SOFT,
                                    onClick = { onOpenGenerating(item.book.bookId) },
                                    modifier = Modifier.weight(1f),
                                )
                                SondyButton(
                                    text = "暂停",
                                    icon = SondyIconName.Pause,
                                    style = ButtonStyle.GHOST,
                                    onClick = { onPauseTask(task.taskId) },
                                )
                            }
                        } else {
                            // Show real diagnostic error banner if previous task paused/failed with an error
                            if (task != null && !task.errorMessage.isNullOrBlank() && taskState != TaskState.COMPLETED && taskState != TaskState.CANCELLED) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = colors.dangerSoft,
                                    border = BorderStroke(1.dp, colors.danger.copy(alpha = 0.32f)),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = when (taskState) {
                                                    TaskState.WAITING_QUOTA -> "等待额度恢复"
                                                    TaskState.WAITING_NETWORK -> "网络 / 服务暂缓"
                                                    else -> "上次任务已中断"
                                                },
                                                style = type.caption,
                                                color = colors.danger,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            Text(
                                                text = task.errorMessage!!,
                                                style = type.caption,
                                                color = colors.ink,
                                            )
                                        }
                                        TextButton(onClick = { onResumeTask(task.taskId) }) {
                                            Text("继续", color = colors.accent, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }

                            // Mode Selector Pills (解析+生成 / 仅解析剧本 / 仅合成音频)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                GenerationRunMode.entries.forEach { m ->
                                    val selected = runMode == m
                                    Surface(
                                        onClick = { runMode = m },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (selected) colors.accent else colors.paper2,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(vertical = 8.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = m.displayLabel,
                                                fontSize = 12.5.sp,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                color = if (selected) Color.White else colors.ink2,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }

                            // Chapter Selection Mode: Range stepper OR Custom multi-select
                            if (!multiSelectMode) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text("选章范围", style = type.sub, color = colors.ink2)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        ChapterStepperPill(
                                            label = "第 $rangeStart 章",
                                            onDec = { rangeStart = (rangeStart - 1).coerceAtLeast(1) },
                                            onInc = {
                                                rangeStart = (rangeStart + 1).coerceAtMost(totalChapters)
                                                if (rangeEnd < rangeStart) rangeEnd = rangeStart
                                            },
                                        )
                                        Text("至", style = type.caption, color = colors.ink3)
                                        ChapterStepperPill(
                                            label = "第 $rangeEnd 章",
                                            onDec = { rangeEnd = (rangeEnd - 1).coerceAtLeast(rangeStart) },
                                            onInc = { rangeEnd = (rangeEnd + 1).coerceAtMost(totalChapters) },
                                        )
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "自由选章：已在下方勾选 ${customSelectedIds.size} 章",
                                        style = type.sub,
                                        color = colors.accent,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        text = if (customSelectedIds.size == item.chapters.size) "清空" else "全选",
                                        style = type.caption,
                                        color = colors.accent,
                                        modifier = Modifier.clickable {
                                            customSelectedIds = if (customSelectedIds.size == item.chapters.size) {
                                                emptySet()
                                            } else {
                                                item.chapters.map { it.chapterId }.toSet()
                                            }
                                        },
                                    )
                                }
                            }

                            // Quick presets + multi-select toggle + force reparse
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                QuickSelectChip(
                                    label = if (multiSelectMode) "切换按范围选" else "自由勾章",
                                    active = multiSelectMode,
                                    onClick = {
                                        multiSelectMode = !multiSelectMode
                                        if (multiSelectMode && customSelectedIds.isEmpty()) {
                                            val lo = minOf(rangeStart, rangeEnd)
                                            val hi = maxOf(rangeStart, rangeEnd)
                                            customSelectedIds = item.chapters
                                                .filter { it.orderIndex in lo..hi }
                                                .map { it.chapterId }
                                                .toSet()
                                        }
                                    },
                                )
                                QuickSelectChip(
                                    label = "下一批5章",
                                    active = false,
                                    onClick = {
                                        multiSelectMode = false
                                        rangeStart = defaultStartIndex
                                        rangeEnd = (defaultStartIndex + 4).coerceAtMost(totalChapters)
                                    },
                                )
                                QuickSelectChip(
                                    label = "重解析",
                                    active = forceReparse,
                                    onClick = { forceReparse = !forceReparse },
                                )
                            }

                            SondyButton(
                                text = "开始${runMode.displayLabel}（共 ${targetSelectionIds.size} 章）",
                                icon = SondyIconName.Layers,
                                style = ButtonStyle.ACCENT,
                                enabled = targetSelectionIds.isNotEmpty(),
                                onClick = {
                                    onStartCustomGeneration(item.book.bookId, targetSelectionIds, runMode, forceReparse)
                                    multiSelectMode = false
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            // Cast / Roles quick row (only when roles exist)
            if (roles.isNotEmpty()) {
                item {
                    SondyRow(
                        title = "配音角色",
                        icon = SondyIconName.Users,
                        subtitle = roles.take(4).joinToString(" · ") { it.roleName },
                        value = "${roles.size} 个",
                        onClick = { onOpenRoles(item.book.bookId) },
                    )
                }
            }

            // Chapters Header + Search
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("章节", style = type.head, color = colors.ink)
                            Text("${item.totalCount}", style = type.caption, color = colors.ink3)
                        }
                        IconButton(onClick = {
                            searchOpen = !searchOpen
                            if (!searchOpen) searchQuery = ""
                        }) {
                            SondyIcon(
                                if (searchOpen) SondyIconName.Close else SondyIconName.Search,
                                size = 18.dp,
                                tint = colors.ink2,
                            )
                        }
                    }
                    if (searchOpen) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("查找章节", style = type.sub, color = colors.ink4) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            items(filteredChapters, key = { it.chapterId }) { ch ->
                val isPlayingThis = playerState.bookId == item.book.bookId && playerState.chapterId == ch.chapterId
                val artifact = chapterArtifacts[ch.chapterId]
                val live = chapterLiveProgress[ch.chapterId]
                val isChecked = ch.chapterId in customSelectedIds
                ChapterListRow(
                    chapter = ch,
                    artifact = artifact,
                    liveProgress = live,
                    isCurrent = isPlayingThis,
                    isPlaying = isPlayingThis && playerState.isPlaying,
                    multiSelectMode = multiSelectMode,
                    checked = isChecked,
                    busy = isRunning,
                    onOpenWorkbench = {
                        if (multiSelectMode) {
                            customSelectedIds = if (isChecked) customSelectedIds - ch.chapterId else customSelectedIds + ch.chapterId
                        } else {
                            onOpenChapterWorkbench(item.book.bookId, ch.chapterId)
                        }
                    },
                    onQuickRun = {
                        onStartCustomGeneration(item.book.bookId, listOf(ch.chapterId), GenerationRunMode.FULL, false)
                    },
                    onPlay = { onPlayChapter(item.book.bookId, ch.chapterId) },
                    onRetry = {
                        if (task != null) onRetryChapter(task.taskId, ch.chapterId)
                        else onStartCustomGeneration(item.book.bookId, listOf(ch.chapterId), GenerationRunMode.FULL, false)
                    },
                )
            }
        }

        // Cover Sheet
        if (showCoverSheet) {
            ModalBottomSheet(
                onDismissRequest = { showCoverSheet = false },
                containerColor = colors.surface2,
                shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 22.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text("封面", fontFamily = type.serifFamily, fontSize = 21.sp, color = colors.ink)
                    SondyBookCover(
                        title = item.book.title,
                        author = item.book.author,
                        cover = item.coverSpec,
                        modifier = Modifier.width(148.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SondyButton(
                            text = "随机生成",
                            icon = SondyIconName.Refresh,
                            style = ButtonStyle.GHOST,
                            onClick = { onRandomizeCover(item.book.bookId) },
                            modifier = Modifier.weight(1f),
                        )
                        SondyButton(
                            text = "从本地导入",
                            icon = SondyIconName.ImageIcon,
                            style = ButtonStyle.SOFT,
                            onClick = {
                                showCoverSheet = false
                                imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }

        // More Settings Sheet
        if (showMoreSheet) {
            ModalBottomSheet(
                onDismissRequest = { showMoreSheet = false },
                containerColor = colors.surface2,
                shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 22.dp, vertical = 12.dp),
                ) {
                    Text("作品设置", fontFamily = type.serifFamily, fontSize = 21.sp, color = colors.ink)
                    Spacer(Modifier.height(10.dp))
                    SondyRow(title = "编辑书名", icon = SondyIconName.Edit, onClick = {
                        showMoreSheet = false
                        showRenameSheet = true
                    })
                    SondyRow(title = "更换封面", icon = SondyIconName.ImageIcon, onClick = {
                        showMoreSheet = false
                        showCoverSheet = true
                    })
                    SondyRow(
                        title = "导出本地音频",
                        icon = SondyIconName.Download,
                        subtitle = "支持 M4B 有声书（含章节）或 MP3",
                        enabled = item.doneCount > 0,
                        onClick = {
                            showMoreSheet = false
                            showExportSheet = true
                        },
                    )
                    SondyRow(title = "删除作品", icon = SondyIconName.Trash, danger = true, onClick = {
                        showMoreSheet = false
                        showDeleteConfirm = true
                    })
                    Spacer(Modifier.height(12.dp))
                }
            }
        }

        // Export Format Sheet (M4B with chapters / MP3 128k)
        if (showExportSheet) {
            ModalBottomSheet(
                onDismissRequest = { showExportSheet = false },
                containerColor = colors.surface2,
                shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 22.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("导出本地音频", fontFamily = type.serifFamily, fontSize = 21.sp, color = colors.ink)
                    Text(
                        "将已完成的 ${item.doneCount} 章音频导出到设备存储，所有转换均在本地完成。",
                        style = type.caption,
                        color = colors.ink3,
                    )
                    Spacer(Modifier.height(2.dp))
                    SondyRow(
                        title = "M4B 有声书",
                        icon = SondyIconName.Book,
                        subtitle = "含真实章节目录 · AAC 96k · 适合长篇听书",
                        onClick = {
                            showExportSheet = false
                            exportM4bLauncher.launch("${item.book.title}.m4b")
                        },
                    )
                    SondyRow(
                        title = "MP3 音频",
                        icon = SondyIconName.Headphones,
                        subtitle = "128k 通用格式 · 兼容所有播放器",
                        onClick = {
                            showExportSheet = false
                            exportMp3Launcher.launch("${item.book.title}.mp3")
                        },
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }
        }

        // Rename Sheet
        if (showRenameSheet) {
            var draftTitle by remember(item.book.title) { mutableStateOf(item.book.title) }
            ModalBottomSheet(
                onDismissRequest = { showRenameSheet = false },
                containerColor = colors.surface2,
                shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 22.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text("编辑书名", fontFamily = type.serifFamily, fontSize = 21.sp, color = colors.ink)
                    OutlinedTextField(
                        value = draftTitle,
                        onValueChange = { if (it.length <= 30) draftTitle = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        SondyButton(text = "取消", style = ButtonStyle.GHOST, onClick = { showRenameSheet = false }, modifier = Modifier.weight(1f))
                        SondyButton(text = "保存", style = ButtonStyle.ACCENT, onClick = {
                            onRenameBook(item.book.bookId, draftTitle)
                            showRenameSheet = false
                        }, modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        if (showDeleteConfirm) {
            AlertDialog(
                onDismissRequest = { showDeleteConfirm = false },
                containerColor = colors.surface2,
                title = { Text("删除《${item.book.title}》？", fontFamily = type.serifFamily, fontSize = 21.sp, color = colors.ink) },
                text = { Text("将同时删除本机的章节音频与工程文件，无法恢复。", style = type.sub, color = colors.ink2) },
                dismissButton = {
                    TextButton(onClick = { showDeleteConfirm = false }) { Text("取消", color = colors.ink2) }
                },
                confirmButton = {
                    TextButton(onClick = {
                        showDeleteConfirm = false
                        onDeleteBook(item.book.bookId)
                        onBack()
                    }) { Text("删除", color = colors.danger, fontWeight = FontWeight.SemiBold) }
                },
            )
        }
    }
}

@Composable
private fun ChapterStepperPill(
    label: String,
    onDec: () -> Unit,
    onInc: () -> Unit,
) {
    val colors = SondyTheme.colors
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.paper2,
        border = BorderStroke(1.dp, colors.line),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
        ) {
            Box(
                modifier = Modifier.size(26.dp).clip(CircleShape).clickable(onClick = onDec),
                contentAlignment = Alignment.Center,
            ) {
                SondyIcon(SondyIconName.Minus, size = 13.dp, tint = colors.ink2)
            }
            Text(
                text = label,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = colors.ink,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Box(
                modifier = Modifier.size(26.dp).clip(CircleShape).clickable(onClick = onInc),
                contentAlignment = Alignment.Center,
            ) {
                SondyIcon(SondyIconName.Plus, size = 13.dp, tint = colors.ink2)
            }
        }
    }
}

@Composable
private fun QuickSelectChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val colors = SondyTheme.colors
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (active) colors.accentSoft else colors.paper2,
        border = BorderStroke(1.dp, if (active) colors.accent else colors.line),
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = if (active) colors.accent else colors.ink2,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun ChapterListRow(
    chapter: ChapterEntity,
    artifact: ChapterArtifactEntity?,
    liveProgress: ChapterLiveProgress?,
    isCurrent: Boolean,
    isPlaying: Boolean,
    multiSelectMode: Boolean,
    checked: Boolean,
    busy: Boolean,
    onOpenWorkbench: () -> Unit,
    onQuickRun: () -> Unit,
    onPlay: () -> Unit,
    onRetry: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val isParsed = artifact?.parseStatus == "DONE"
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .clickable { onOpenWorkbench() }
                .padding(vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (multiSelectMode) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(if (checked) colors.accent else Color.Transparent)
                        .border(1.5.dp, if (checked) colors.accent else colors.line2, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (checked) SondyIcon(SondyIconName.Check, size = 13.dp, tint = Color.White)
                }
            } else {
                Text(
                    text = chapter.orderIndex.toString().padStart(2, '0'),
                    style = type.mono,
                    color = if (isCurrent) colors.accent else colors.ink4,
                    modifier = Modifier.width(26.dp),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = chapter.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = when {
                        isCurrent -> colors.accent
                        else -> colors.ink
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Script Parse Pill
                    val (parseLabel, parseColor) = when {
                        liveProgress?.isCompiling == true -> "剧本解析中" to colors.accent
                        isParsed -> "剧本已分配" to colors.ok
                        artifact?.parseStatus == "FAILED" -> "解析失败" to colors.danger
                        else -> "原文预览" to colors.ink3
                    }
                    Surface(shape = CircleShape, color = parseColor.copy(alpha = 0.12f)) {
                        Text(
                            text = parseLabel,
                            fontSize = 10.5.sp,
                            color = parseColor,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                    // Audio Status Pill / Live Sentence Progress
                    val (audioLabel, audioColor) = when {
                        liveProgress != null && (liveProgress.isSynthesizing || liveProgress.isMerging) ->
                            liveProgress.stageLabel to colors.accent
                        chapter.state == "DONE" ->
                            (formatDurationMs(chapter.durationMs) + if (isPlaying) " · 播放中" else "") to (if (isCurrent) colors.accent else colors.ink3)
                        chapter.state == "GENERATING" -> "处理中 ${chapter.progressPercent}%" to colors.accent
                        chapter.state == "FAILED" -> "失败" to colors.danger
                        else -> "未合成" to colors.ink4
                    }
                    Text(
                        text = audioLabel,
                        style = type.caption,
                        color = audioColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!chapter.errorMessage.isNullOrBlank()) {
                    Text(
                        text = chapter.errorMessage!!,
                        style = type.caption,
                        color = colors.danger,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!multiSelectMode) {
                when (chapter.state) {
                    "DONE" -> {
                        Surface(
                            onClick = onPlay,
                            shape = CircleShape,
                            color = if (isCurrent) colors.accentSoft else colors.paper2,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                SondyIcon(
                                    name = if (isPlaying) SondyIconName.Pause else SondyIconName.Play,
                                    size = 15.dp,
                                    tint = if (isCurrent) colors.accent else colors.ink,
                                )
                            }
                        }
                    }
                    "FAILED" -> {
                        Surface(
                            onClick = onRetry,
                            shape = CircleShape,
                            color = colors.dangerSoft,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                SondyIcon(SondyIconName.Refresh, size = 15.dp, tint = colors.danger)
                            }
                        }
                    }
                    else -> {
                        Surface(
                            onClick = { if (!busy) onQuickRun() },
                            shape = CircleShape,
                            color = colors.paper2,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                SondyIcon(
                                    SondyIconName.Play,
                                    size = 14.dp,
                                    tint = if (busy) colors.ink4 else colors.ink2,
                                )
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = colors.line)
    }
}

@Composable
fun ImportTxtScreen(
    onBack: () -> Unit,
    onImportUri: (Uri, TxtCharsetOption, onSuccess: () -> Unit, onErr: (String, Boolean) -> Unit) -> Unit,
    onLoadDebugSample: () -> Unit,
    onImportedSuccess: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    var selectedCharset by remember { mutableStateOf(TxtCharsetOption.AUTO) }
    var lastUri by remember { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showCharsetPicker by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            lastUri = uri
            busy = true
            errorMsg = null
            onImportUri(
                uri,
                selectedCharset,
                {
                    busy = false
                    onImportedSuccess()
                },
                { msg, isEncoding ->
                    busy = false
                    errorMsg = msg
                    if (isEncoding) showCharsetPicker = true
                },
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper),
    ) {
        SondyTopBar(title = "", onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = SondyDimens.PagePad),
            verticalArrangement = Arrangement.Center,
        ) {
            Text("导入小说", fontFamily = type.serifFamily, fontSize = 32.sp, fontWeight = FontWeight.Medium, color = colors.ink)
            Spacer(Modifier.height(6.dp))
            Text("选择 TXT 文件，章节只在本机解析。", style = type.sub, color = colors.ink2)
            Spacer(Modifier.height(24.dp))

            Surface(
                onClick = { if (!busy) launcher.launch(arrayOf("text/plain", "*/*")) },
                shape = RoundedCornerShape(22.dp),
                color = colors.surface,
                border = BorderStroke(1.5.dp, colors.line2),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 220.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(60.dp)
                            .clip(CircleShape)
                            .background(colors.accentSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (busy) {
                            CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp, color = colors.accent)
                        } else {
                            SondyIcon(SondyIconName.FileIcon, size = 28.dp, tint = colors.accent)
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = if (busy) "正在解析章节…" else "选择 TXT 文件",
                        fontFamily = type.serifFamily,
                        fontSize = 21.sp,
                        color = colors.ink,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "支持 UTF-8 / UTF-16 / GB18030 · 文件只在本机解析",
                        style = type.caption,
                        color = colors.ink3,
                    )
                }
            }

            if (errorMsg != null) {
                Spacer(Modifier.height(14.dp))
                Surface(shape = RoundedCornerShape(14.dp), color = colors.dangerSoft) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SondyIcon(SondyIconName.Alert, size = 16.dp, tint = colors.danger)
                        Text(errorMsg!!, style = type.caption, color = colors.danger)
                    }
                }
            }

            if (showCharsetPicker) {
                Spacer(Modifier.height(14.dp))
                Text("编码识别失败时可手动切换编码重试：", style = type.caption, color = colors.ink3)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(TxtCharsetOption.UTF_8, TxtCharsetOption.GB18030, TxtCharsetOption.UTF_16LE).forEach { opt ->
                        val active = opt == selectedCharset
                        Surface(
                            onClick = {
                                selectedCharset = opt
                                lastUri?.let { uri ->
                                    busy = true
                                    errorMsg = null
                                    onImportUri(uri, opt, {
                                        busy = false
                                        onImportedSuccess()
                                    }, { m, _ ->
                                        busy = false
                                        errorMsg = m
                                    })
                                }
                            },
                            shape = CircleShape,
                            color = if (active) colors.accentSoft else colors.surface,
                            border = BorderStroke(1.dp, if (active) colors.accent else colors.line),
                        ) {
                            Text(
                                text = opt.displayName,
                                fontSize = 12.sp,
                                color = if (active) colors.accent else colors.ink2,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }

            if (BuildConfig.ENABLE_DEBUG_TOOLS) {
                Spacer(Modifier.height(14.dp))
                SondyButton(
                    text = "载入调试测试样本",
                    onClick = onLoadDebugSample,
                    style = ButtonStyle.GHOST,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateConfirmScreen(
    uiState: SondyUiState,
    onBack: () -> Unit,
    onUpdateTitle: (String) -> Unit,
    onAutoSplit: () -> Unit,
    onUpdateSelection: (Set<Int>) -> Unit,
    onUpdateMode: (NarrationMode) -> Unit,
    onSelectVoice: (VoiceDto) -> Unit,
    onRandomizeCover: () -> Unit,
    onImportCover: (Uri) -> Unit,
    onOpenModels: () -> Unit,
    onConfirmStart: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val draft = uiState.draftImport
    var showRangeSheet by remember { mutableStateOf(false) }
    var showCoverSheet by remember { mutableStateOf(false) }
    var showVoiceSheet by remember { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onImportCover(uri)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper),
    ) {
        SondyTopBar(title = "确认生成", onBack = onBack)

        if (draft == null) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                SondyEmptyState(title = "没有待确认的作品", body = "请先从本机导入一本 TXT 小说。") {
                    SondyButton(text = "返回", onClick = onBack, style = ButtonStyle.GHOST)
                }
            }
            return
        }

        val llm = uiState.modelProfiles.firstOrNull { it.kind == "LLM" && it.selected }
        val tts = uiState.modelProfiles.firstOrNull { it.kind == "TTS" && it.selected }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = SondyDimens.PagePad, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Cover + Editable Title
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SondyBookCover(
                        title = draft.title,
                        cover = draft.cover,
                        modifier = Modifier
                            .width(88.dp)
                            .clickable { showCoverSheet = true },
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = draft.title,
                            onValueChange = onUpdateTitle,
                            singleLine = true,
                            textStyle = type.title.copy(color = colors.ink),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = "${draft.imported.chapters.size} 章 · ${formatCharCount(draft.imported.totalChars)} · ${draft.imported.detectedCharset}",
                            style = type.caption,
                            color = colors.ink3,
                        )
                    }
                }
            }

            if (draft.imported.needsManualSplitHint) {
                item {
                    Surface(shape = RoundedCornerShape(16.dp), color = colors.accentSoft) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                SondyIcon(SondyIconName.Info, size = 16.dp, tint = colors.accent)
                                Text("没有识别到章节标题", style = type.sub, color = colors.accent)
                            }
                            SondyButton(text = "自动分章", style = ButtonStyle.ACCENT, height = 36.dp, onClick = onAutoSplit)
                        }
                    }
                }
            }

            // Settings rows
            item {
                Column {
                    HorizontalDivider(color = colors.line)
                    SondyRow(
                        title = "生成章节",
                        icon = SondyIconName.Layers,
                        value = if (draft.selectedIndices.size == draft.imported.chapters.size) {
                            "全部 ${draft.imported.chapters.size} 章"
                        } else {
                            "${draft.selectedIndices.size} / ${draft.imported.chapters.size} 章"
                        },
                        onClick = { showRangeSheet = true },
                    )

                    Spacer(Modifier.height(14.dp))
                    // Narration Mode Segmented Control
                    Surface(
                        shape = CircleShape,
                        color = colors.paper2,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                    ) {
                        Row(modifier = Modifier.fillMaxSize().padding(3.dp)) {
                            listOf(
                                NarrationMode.MULTI_ROLE to "多角色演绎",
                                NarrationMode.SINGLE_NARRATOR to "单人朗读",
                            ).forEach { (mode, label) ->
                                val selected = draft.narrationMode == mode
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .clip(CircleShape)
                                        .background(if (selected) colors.ink else Color.Transparent)
                                        .clickable { onUpdateMode(mode) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (selected) colors.paper else colors.ink2,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider(color = colors.line)

                    SondyRow(
                        title = if (draft.narrationMode == NarrationMode.MULTI_ROLE) "旁白音色" else "朗读音色",
                        icon = SondyIconName.Mic,
                        value = draft.narratorVoiceName,
                        onClick = { if (uiState.voices.isNotEmpty()) showVoiceSheet = true },
                    )
                }
            }

            // Model Services
            item {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("模型服务", style = type.sub.copy(fontWeight = FontWeight.SemiBold), color = colors.ink2)
                        Text(
                            text = "管理配置",
                            style = type.caption.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.accent,
                            modifier = Modifier.clickable { onOpenModels() }.padding(4.dp),
                        )
                    }
                    HorizontalDivider(color = colors.line)
                    SondyRow(
                        title = "语言模型 (LLM)",
                        icon = SondyIconName.Model,
                        value = llm?.name ?: "DeepSeek",
                        onClick = onOpenModels,
                    )
                    SondyRow(
                        title = "语音合成 (TTS)",
                        icon = SondyIconName.Volume,
                        value = tts?.name ?: "Fish Audio",
                        onClick = onOpenModels,
                    )
                }
            }

            if (uiState.exhaustedQuotaWindows.isNotEmpty() && ((llm?.isBuiltin != false) || (tts?.isBuiltin != false))) {
                item {
                    Surface(shape = RoundedCornerShape(16.dp), color = colors.warnSoft) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SondyIcon(SondyIconName.Timer, size = 18.dp, tint = colors.warn)
                            Column {
                                Text("内置使用额度已用完", style = type.sub.copy(fontWeight = FontWeight.SemiBold), color = colors.warn)
                                Text("恢复后需手动继续，不会自动消耗额度。", style = type.caption, color = colors.warn)
                            }
                        }
                    }
                }
            }

            if (!uiState.builtinGenerationEnabled && !BuildConfig.ENABLE_DEBUG_TOOLS) {
                item {
                    Surface(shape = RoundedCornerShape(16.dp), color = colors.paper2) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SondyIcon(SondyIconName.Info, size = 18.dp, tint = colors.ink2)
                            Text(
                                text = "核心生成引擎当前未开放，确认后将先保存作品与章节到本地书库。",
                                style = type.caption,
                                color = colors.ink2,
                            )
                        }
                    }
                }
            }
        }

        // Sticky bottom CTA
        Surface(color = colors.paper, modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(horizontal = SondyDimens.PagePad, vertical = 14.dp),
            ) {
                SondyButton(
                    text = if (BuildConfig.ENABLE_DEBUG_TOOLS || uiState.builtinGenerationEnabled) "开始生成" else "保存到书库",
                    style = ButtonStyle.ACCENT,
                    enabled = draft.selectedIndices.isNotEmpty(),
                    onClick = onConfirmStart,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (showRangeSheet) {
            var working by remember(draft.selectedIndices) { mutableStateOf(draft.selectedIndices) }
            ModalBottomSheet(
                onDismissRequest = { showRangeSheet = false },
                containerColor = colors.surface2,
                shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp)
                        .navigationBarsPadding()
                        .padding(horizontal = 22.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("生成章节", fontFamily = type.serifFamily, fontSize = 21.sp, color = colors.ink)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                "全选",
                                style = type.caption.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.accent,
                                modifier = Modifier.clickable {
                                    working = draft.imported.chapters.map { it.orderIndex }.toSet()
                                },
                            )
                            Text(
                                "全不选",
                                style = type.caption,
                                color = colors.ink3,
                                modifier = Modifier.clickable { working = emptySet() },
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(draft.imported.chapters, key = { it.orderIndex }) { ch ->
                            val checked = ch.orderIndex in working
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        working = if (checked) working - ch.orderIndex else working + ch.orderIndex
                                    }
                                    .padding(vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (checked) colors.accent else Color.Transparent)
                                        .border(1.5.dp, if (checked) colors.accent else colors.line2, RoundedCornerShape(6.dp)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (checked) SondyIcon(SondyIconName.Check, size = 13.dp, tint = colors.accentInk)
                                }
                                Text(ch.orderIndex.toString().padStart(2, '0'), style = type.mono, color = colors.ink4)
                                Text(ch.title, style = type.body, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Text("${ch.charCount} 字", style = type.caption, color = colors.ink3)
                            }
                            HorizontalDivider(color = colors.line)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    SondyButton(
                        text = if (working.isEmpty()) "请至少选 1 章" else "确认 (${working.size} 章)",
                        style = ButtonStyle.ACCENT,
                        enabled = working.isNotEmpty(),
                        onClick = {
                            onUpdateSelection(working)
                            showRangeSheet = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(14.dp))
                }
            }
        }

        if (showCoverSheet) {
            ModalBottomSheet(
                onDismissRequest = { showCoverSheet = false },
                containerColor = colors.surface2,
                shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text("封面", fontFamily = type.serifFamily, fontSize = 21.sp, color = colors.ink)
                    SondyBookCover(title = draft.title, cover = draft.cover, modifier = Modifier.width(148.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        SondyButton(text = "随机生成", icon = SondyIconName.Refresh, style = ButtonStyle.GHOST, onClick = onRandomizeCover, modifier = Modifier.weight(1f))
                        SondyButton(text = "从本地导入", icon = SondyIconName.ImageIcon, style = ButtonStyle.SOFT, onClick = {
                            showCoverSheet = false
                            imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }, modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        if (showVoiceSheet) {
            ModalBottomSheet(
                onDismissRequest = { showVoiceSheet = false },
                containerColor = colors.surface2,
                shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp).navigationBarsPadding().padding(horizontal = 22.dp, vertical = 12.dp),
                ) {
                    Text("选择旁白音色", fontFamily = type.serifFamily, fontSize = 21.sp, color = colors.ink)
                    Spacer(Modifier.height(12.dp))
                    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(uiState.voices, key = { it.voiceId }) { voice ->
                            val selected = voice.providerVoiceId == draft.narratorVoiceId || voice.voiceId == draft.narratorVoiceId
                            Surface(
                                onClick = {
                                    onSelectVoice(voice)
                                    showVoiceSheet = false
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) colors.accentSoft else colors.surface,
                                border = BorderStroke(1.dp, if (selected) colors.accent else colors.line),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(voice.name, style = type.head.copy(fontSize = 15.sp), color = colors.ink)
                                        Text(voice.tags.joinToString(" · ").ifBlank { voice.locale }, style = type.caption, color = colors.ink3)
                                    }
                                    if (selected) SondyIcon(SondyIconName.Check, size = 18.dp, tint = colors.accent)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
