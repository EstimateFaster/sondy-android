package sondy.fasite.bluebridge.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import sondy.fasite.bluebridge.BookWithChapters
import sondy.fasite.bluebridge.data.db.RoleBindingEntity
import sondy.fasite.bluebridge.designsystem.*
import sondy.fasite.bluebridge.engine.ChapterLiveProgress
import sondy.fasite.bluebridge.engine.GenerationStage
import sondy.fasite.bluebridge.engine.TaskState
import sondy.fasite.bluebridge.network.ServerClock
import sondy.fasite.bluebridge.player.PlayerUiState

@Composable
fun GeneratingTaskScreen(
    item: BookWithChapters?,
    roles: List<RoleBindingEntity>,
    chapterLiveProgress: Map<String, ChapterLiveProgress> = emptyMap(),
    isOffline: Boolean,
    serverClock: ServerClock,
    onBack: () -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onRetryChapter: (String, String) -> Unit,
    onCancel: (String) -> Unit,
    onPlayChapter: (String, String?) -> Unit,
    onOpenBook: (String) -> Unit,
    onOpenChapterWorkbench: (bookId: String, chapterId: String) -> Unit = { _, _ -> },
    onOpenRoles: (String) -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    var showStopConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper),
    ) {
        val task = item?.latestTask
        val state = task?.taskState?.let { runCatching { TaskState.valueOf(it) }.getOrNull() }
        SondyTopBar(
            title = "生成任务",
            onBack = onBack,
            trailing = {
                if (task != null && state != null && !state.isTerminal()) {
                    TextButton(onClick = { showStopConfirm = true }) {
                        Text("停止", color = colors.danger, fontWeight = FontWeight.Medium)
                    }
                }
            },
        )

        if (item == null || task == null || state == null) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                SondyEmptyState(
                    title = "当前没有进行中的任务",
                    body = "在本地导入小说并配置生成任务后，进度会显示在这里。",
                ) {
                    SondyButton(text = "返回", style = ButtonStyle.GHOST, onClick = onBack)
                }
            }
            return
        }

        val stage = task.stage?.let { runCatching { GenerationStage.valueOf(it) }.getOrNull() } ?: GenerationStage.ANALYZE_TEXT
        val progress = task.progressFraction ?: if (task.totalChapters > 0) task.completedChapters.toFloat() / task.totalChapters else 0f
        val targetPct = (progress * 100f).toInt().coerceIn(0, 100)
        val pct by animateIntAsState(
            targetValue = targetPct,
            animationSpec = tween(260, easing = SondyMotion.Emphasized),
            label = "genPct",
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = SondyDimens.PagePad, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (isOffline && state != TaskState.COMPLETED) {
                item { SondyOfflineBanner("当前离线，已完成的章节仍可收听") }
            }

            // Sculptural Ink Hero Card
            item {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = colors.panelBg,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        // Top Book Strip
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SondyBookCover(
                                title = item.book.title,
                                cover = item.coverSpec,
                                modifier = Modifier.width(40.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.book.title,
                                    fontFamily = type.serifFamily,
                                    fontSize = 19.sp,
                                    color = colors.panelInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${task.totalChapters} 章 · ${task.llmProfileName} / ${task.ttsProfileName}" +
                                        if (task.engineType == "MOCK") " · MOCK" else "",
                                    style = type.caption,
                                    color = colors.panelInk2,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            val pillText = when (state) {
                                TaskState.RUNNING, TaskState.QUEUED -> if (isOffline) "等待网络" else "生成中"
                                TaskState.PAUSED -> "已暂停"
                                TaskState.WAITING_QUOTA -> "等待额度"
                                TaskState.WAITING_NETWORK -> "等待网络"
                                TaskState.WAITING_ENTITLEMENT -> "订阅受限"
                                TaskState.FAILED -> "生成中断"
                                TaskState.COMPLETED -> "已完成"
                                TaskState.CANCELLED -> "已停止"
                            }
                            Surface(
                                shape = CircleShape,
                                color = colors.panelInk.copy(alpha = 0.12f),
                            ) {
                                Text(
                                    text = pillText,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = when (state) {
                                        TaskState.WAITING_QUOTA -> colors.ochre
                                        TaskState.FAILED -> Color(0xFFE17C63)
                                        else -> colors.panelAccent
                                    },
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }

                        // Center State Body
                        when (state) {
                            TaskState.WAITING_QUOTA -> {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(38.dp)
                                                .clip(CircleShape)
                                                .background(colors.ochre.copy(alpha = 0.18f)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            SondyIcon(SondyIconName.Timer, size = 18.dp, tint = colors.ochre)
                                        }
                                        Column {
                                            Text(
                                                text = "内置使用额度已用完",
                                                fontFamily = type.serifFamily,
                                                fontSize = 21.sp,
                                                color = colors.panelInk,
                                            )
                                            Text(
                                                text = "预计恢复：${serverClock.formatResetLabel(task.eligibleAt ?: task.nextRecoveryAt)}",
                                                style = type.caption,
                                                color = colors.panelInk2,
                                            )
                                        }
                                    }
                                    Text(
                                        text = "已完成 ${task.completedChapters} 章不会重新生成，仍可收听与导出。额度恢复后请手动点击「继续生成」。",
                                        style = type.caption,
                                        color = colors.panelInk2,
                                    )
                                    WavyProgressBar(progress = progress, height = 30.dp, onInkPanel = true, animated = false)
                                }
                            }
                            TaskState.COMPLETED -> {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(
                                        modifier = Modifier.size(46.dp).clip(CircleShape).background(colors.panelAccent.copy(alpha = 0.18f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        SondyIcon(SondyIconName.Check, size = 24.dp, tint = colors.panelAccent)
                                    }
                                    Text("全部 ${task.totalChapters} 章已完成", fontFamily = type.serifFamily, fontSize = 22.sp, color = colors.panelInk)
                                    Text("现在可以收听或导出本地音频文件", style = type.caption, color = colors.panelInk2)
                                    WavyProgressBar(progress = 1f, height = 28.dp, onInkPanel = true, animated = false)
                                }
                            }
                            else -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Bottom,
                                ) {
                                    Row(verticalAlignment = Alignment.Bottom) {
                                        Text(
                                            text = "$pct",
                                            fontFamily = type.serifFamily,
                                            fontSize = 52.sp,
                                            lineHeight = 52.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = colors.panelInk,
                                        )
                                        Text(
                                            text = "%",
                                            fontFamily = type.serifFamily,
                                            fontSize = 20.sp,
                                            color = colors.panelInk2,
                                            modifier = Modifier.padding(bottom = 8.dp, start = 2.dp),
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End, modifier = Modifier.weight(1f, fill = false)) {
                                        val activeLive = task.currentChapterId?.let { chapterLiveProgress[it] }
                                            ?: item.chapters.firstNotNullOfOrNull { chapterLiveProgress[it.chapterId] }
                                        Text(
                                            text = "${task.completedChapters} / ${task.totalChapters} 章",
                                            style = type.mono.copy(fontWeight = FontWeight.Medium),
                                            color = colors.panelInk,
                                        )
                                        Text(
                                            text = when (state) {
                                                TaskState.FAILED -> task.errorMessage ?: "单章处理失败"
                                                TaskState.WAITING_NETWORK -> task.errorMessage ?: "等待网络恢复"
                                                TaskState.WAITING_ENTITLEMENT -> task.errorMessage ?: "当前方案受限"
                                                TaskState.PAUSED -> task.errorMessage ?: "已暂停"
                                                TaskState.CANCELLED -> "已保留已完成章节"
                                                else -> activeLive?.stageLabel ?: stage.displayLabel
                                            },
                                            style = type.caption,
                                            color = if (!task.errorMessage.isNullOrBlank() && state != TaskState.RUNNING) Color(0xFFFFB4A2) else colors.panelInk2,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.End,
                                        )
                                    }
                                }
                                if (!task.errorMessage.isNullOrBlank() && state != TaskState.RUNNING && state != TaskState.COMPLETED && state != TaskState.CANCELLED) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color(0x33E17C63),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            text = "原因：${task.errorMessage}",
                                            style = type.caption,
                                            color = Color(0xFFFFCFC4),
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        )
                                    }
                                }
                                WavyProgressBar(
                                    progress = progress,
                                    height = 30.dp,
                                    onInkPanel = true,
                                    animated = state == TaskState.RUNNING && !isOffline,
                                )
                            }
                        }

                        // Footer Actions
                        HorizontalDivider(color = colors.panelLine)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            when (state) {
                                TaskState.RUNNING, TaskState.QUEUED -> {
                                    if (item.doneCount > 0) {
                                        PanelActionButton(
                                            text = "边生成边听",
                                            icon = SondyIconName.Play,
                                            filled = true,
                                            onClick = { onPlayChapter(item.book.bookId, null) },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    PanelActionButton(
                                        text = "暂停",
                                        icon = SondyIconName.Pause,
                                        filled = false,
                                        onClick = { onPause(task.taskId) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                TaskState.PAUSED, TaskState.WAITING_QUOTA, TaskState.WAITING_NETWORK, TaskState.WAITING_ENTITLEMENT -> {
                                    PanelActionButton(
                                        text = "继续生成",
                                        icon = SondyIconName.Play,
                                        filled = true,
                                        onClick = { onResume(task.taskId) },
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (item.doneCount > 0) {
                                        PanelActionButton(
                                            text = "收听",
                                            icon = SondyIconName.Headphones,
                                            filled = false,
                                            onClick = { onPlayChapter(item.book.bookId, null) },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                                TaskState.FAILED -> {
                                    val failedChap = item.chapters.firstOrNull { it.state == "FAILED" }
                                    PanelActionButton(
                                        text = "重试失败章节",
                                        icon = SondyIconName.Refresh,
                                        filled = true,
                                        onClick = { failedChap?.let { onRetryChapter(task.taskId, it.chapterId) } },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                TaskState.COMPLETED -> {
                                    PanelActionButton(
                                        text = "播放全部",
                                        icon = SondyIconName.Play,
                                        filled = true,
                                        onClick = { onPlayChapter(item.book.bookId, null) },
                                        modifier = Modifier.weight(1f),
                                    )
                                    PanelActionButton(
                                        text = "作品详情",
                                        icon = SondyIconName.Book,
                                        filled = false,
                                        onClick = { onOpenBook(item.book.bookId) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                else -> {
                                    PanelActionButton(
                                        text = "作品详情",
                                        icon = SondyIconName.Book,
                                        filled = false,
                                        onClick = { onOpenBook(item.book.bookId) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4-Stage Connected Stepper
            if (state != TaskState.COMPLETED) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GenerationStage.entries.forEach { st ->
                            val isDone = st.stepIndex < stage.stepIndex
                            val isActive = st == stage
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                isDone -> colors.accent
                                                isActive && state == TaskState.FAILED -> colors.danger
                                                isActive -> colors.accentSoft
                                                else -> Color.Transparent
                                            },
                                        )
                                        .border(
                                            1.5.dp,
                                            when {
                                                isDone || isActive -> colors.accent
                                                else -> colors.line2
                                            },
                                            CircleShape,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (isDone) {
                                        SondyIcon(SondyIconName.Check, size = 11.dp, tint = colors.accentInk)
                                    } else if (isActive) {
                                        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(colors.accent))
                                    }
                                }
                                Text(
                                    text = st.displayLabel,
                                    style = type.caption.copy(fontSize = 11.5.sp),
                                    color = if (isDone || isActive) colors.ink else colors.ink3,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }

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

            // Chapter progress list
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("章节进度", style = type.head, color = colors.ink)
                    Text("${item.doneCount} / ${item.totalCount}", style = type.mono, color = colors.ink3)
                }
            }

            items(item.chapters.filter { it.state != "EXCLUDED" }, key = { it.chapterId }) { ch ->
                val live = chapterLiveProgress[ch.chapterId]
                val isGeneratingThis = live != null || ch.state == "GENERATING"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 62.dp)
                        .clickable { onOpenChapterWorkbench(item.book.bookId, ch.chapterId) }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = ch.orderIndex.toString().padStart(2, '0'),
                        style = type.mono,
                        color = colors.ink4,
                        modifier = Modifier.width(26.dp),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = ch.title,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = when {
                                live != null -> live.stageLabel
                                ch.state == "DONE" -> formatDurationMs(ch.durationMs)
                                ch.state == "GENERATING" -> "正在制作 · ${ch.progressPercent}%"
                                ch.state == "FAILED" -> ch.errorMessage?.take(48) ?: "制作中断"
                                else -> "等待制作"
                            },
                            style = type.caption,
                            color = when {
                                ch.state == "FAILED" -> colors.danger
                                isGeneratingThis -> colors.accent
                                else -> colors.ink3
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    when {
                        isGeneratingThis -> {
                            CircularProgressIndicator(
                                color = colors.accent,
                                strokeWidth = 2.dp,
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .size(16.dp),
                            )
                        }
                        ch.state == "DONE" -> {
                            Surface(
                                onClick = { onPlayChapter(item.book.bookId, ch.chapterId) },
                                shape = CircleShape,
                                color = colors.paper2,
                                modifier = Modifier.size(34.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    SondyIcon(SondyIconName.Play, size = 14.dp, tint = colors.ink)
                                }
                            }
                        }
                        ch.state == "FAILED" -> {
                            Surface(
                                onClick = { onRetryChapter(task.taskId, ch.chapterId) },
                                shape = CircleShape,
                                color = colors.dangerSoft,
                                modifier = Modifier.size(34.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    SondyIcon(SondyIconName.Refresh, size = 14.dp, tint = colors.danger)
                                }
                            }
                        }
                        else -> {
                            SondyIcon(SondyIconName.Chevron, size = 15.dp, tint = colors.ink4)
                        }
                    }
                }
                HorizontalDivider(color = colors.line)
            }

            item {
                Text(
                    text = "离开页面不会中断任务状态保存。",
                    style = type.caption,
                    color = colors.ink3,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                )
            }
        }

        if (showStopConfirm) {
            AlertDialog(
                onDismissRequest = { showStopConfirm = false },
                containerColor = colors.surface2,
                title = { Text("停止生成？", fontFamily = type.serifFamily, fontSize = 21.sp, color = colors.ink) },
                text = { Text("已完成的 ${task.completedChapters} 章会保留，不会重新生成。", style = type.sub, color = colors.ink2) },
                dismissButton = { TextButton(onClick = { showStopConfirm = false }) { Text("取消", color = colors.ink2) } },
                confirmButton = {
                    TextButton(onClick = {
                        showStopConfirm = false
                        onCancel(task.taskId)
                    }) { Text("停止", color = colors.danger, fontWeight = FontWeight.SemiBold) }
                },
            )
        }
    }
}

@Composable
private fun PanelActionButton(
    text: String,
    icon: SondyIconName,
    filled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SondyTheme.colors
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (filled) colors.panelAccent else Color.Transparent,
        border = if (filled) null else BorderStroke(1.dp, colors.panelLine),
        modifier = modifier.height(40.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        ) {
            val fg = if (filled) colors.panelBg else colors.panelInk
            SondyIcon(icon, size = 15.dp, tint = fg)
            Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullPlayerScreen(
    playerState: PlayerUiState,
    onDismiss: () -> Unit,
    onOpenBook: (String) -> Unit,
    onTogglePlay: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSelectSleepTimer: (Int?) -> Unit,
    onSelectQueueChapter: (String) -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showSleepSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }

    val ambientColor = playerState.cover?.let { Color(it.palette.bgHex) } ?: colors.accent
    val coverScale by animateFloatAsState(
        targetValue = if (playerState.isPlaying) 1f else 0.91f,
        animationSpec = SondyMotion.bouncySpring(),
        label = "coverScale",
    )
    val playBtnRadius by animateDpAsState(
        targetValue = if (playerState.isPlaying) 22.dp else 34.dp,
        animationSpec = SondyMotion.bouncySpring(),
        label = "playBtnRadius",
    )
    val breatheTransition = rememberInfiniteTransition(label = "playerGlow")
    val glowPulse by breatheTransition.animateFloat(
        initialValue = 0.18f,
        targetValue = 0.30f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "glowPulse",
    )
    val activeGlowAlpha = if (playerState.isPlaying) glowPulse else 0.16f

    // Interactive pull-down-to-dismiss gesture (半预测下滑收起播放器)
    val dragOffsetY = remember { Animatable(0f) }
    val dragProgress = (dragOffsetY.value / 360f).coerceIn(0f, 1f)
    val dragScale = 1f - (0.08f * dragProgress)
    val dragCorner = (30f * dragProgress).dp

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationY = dragOffsetY.value
                scaleX = dragScale
                scaleY = dragScale
            }
            .then(
                if (dragProgress > 0.01f) {
                    Modifier
                        .shadow(16.dp, RoundedCornerShape(dragCorner), clip = false)
                        .clip(RoundedCornerShape(dragCorner))
                } else {
                    Modifier
                },
            )
            .background(colors.paper)
            .background(
                Brush.verticalGradient(
                    0f to ambientColor.copy(alpha = activeGlowAlpha),
                    0.38f to ambientColor.copy(alpha = activeGlowAlpha * 0.32f),
                    0.66f to Color.Transparent,
                ),
            )
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onVerticalDrag = { _, dragAmount ->
                        val next = (dragOffsetY.value + dragAmount).coerceAtLeast(0f)
                        scope.launch { dragOffsetY.snapTo(next) }
                    },
                    onDragEnd = {
                        if (dragOffsetY.value > 140f) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDismiss()
                        } else {
                            scope.launch {
                                dragOffsetY.animateTo(0f, animationSpec = SondyMotion.bouncySpring())
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            dragOffsetY.animateTo(0f, animationSpec = SondyMotion.bouncySpring())
                        }
                    },
                )
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 10.dp),
        ) {
            // Drag handle + Top Bar
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(colors.line2),
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(onClick = onDismiss) {
                    SondyIcon(SondyIconName.ChevronDown, size = 22.dp, tint = colors.ink)
                }
                Text(
                    text = if (playerState.isPlaying) "正在播放" else "已暂停",
                    style = type.caption,
                    color = colors.ink3,
                )
                if (playerState.bookId != null) {
                    IconButton(onClick = { onOpenBook(playerState.bookId) }) {
                        SondyIcon(SondyIconName.Book, size = 20.dp, tint = colors.ink)
                    }
                } else {
                    Spacer(Modifier.size(48.dp))
                }
            }

            if (!playerState.hasActiveTrack || playerState.cover == null) {
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    SondyEmptyState(
                        title = "还没有在听的作品",
                        body = "从书库打开有可播放音频的作品即可开始收听。",
                        icon = SondyIconName.Headphones,
                    ) {
                        SondyButton(text = "返回", style = ButtonStyle.GHOST, onClick = onDismiss)
                    }
                }
                return@Column
            }

            // Centered Cover Stage
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                SondyBookCover(
                    title = playerState.bookTitle,
                    cover = playerState.cover,
                    modifier = Modifier
                        .widthIn(max = 228.dp)
                        .fillMaxWidth(0.58f)
                        .scale(coverScale),
                )
            }

            // Book & Chapter Metadata
            Text(
                text = "《${playerState.bookTitle}》",
                style = type.sub,
                color = colors.ink3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "第 ${playerState.chapterIndex} 章 · ${playerState.chapterTitle}",
                fontFamily = type.serifFamily,
                fontSize = 24.sp,
                fontWeight = FontWeight.Medium,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(18.dp))

            // Interactive Scrubber
            var scrubbing by remember { mutableStateOf(false) }
            var scrubPos by remember { mutableFloatStateOf(playerState.progress) }
            val shownPos = if (scrubbing) scrubPos else playerState.progress

            Slider(
                value = shownPos,
                onValueChange = {
                    scrubbing = true
                    scrubPos = it
                },
                onValueChangeFinished = {
                    scrubbing = false
                    onSeekTo((scrubPos * playerState.durationMs).toLong())
                },
                colors = SliderDefaults.colors(
                    thumbColor = colors.accent,
                    activeTrackColor = colors.accent,
                    inactiveTrackColor = colors.track,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = formatDurationMs((shownPos * playerState.durationMs).toLong()),
                    style = type.mono,
                    color = colors.ink3,
                )
                Text(
                    text = formatDurationMs(playerState.durationMs),
                    style = type.mono,
                    color = colors.ink3,
                )
            }
            Spacer(Modifier.height(14.dp))

            // Primary Transport Row (M3 Expressive morphing play button + crisp haptics)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onPrevChapter()
                    },
                    modifier = Modifier.size(46.dp),
                ) {
                    SondyIcon(SondyIconName.Prev, size = 22.dp, tint = colors.ink)
                }
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSeekBy(-15_000L)
                    },
                    modifier = Modifier.size(46.dp),
                ) {
                    SondyIcon(SondyIconName.Rewind, size = 24.dp, tint = colors.ink2)
                }
                val playBg = if (colors.isDark) colors.accent else colors.ink
                val playFg = if (colors.isDark) colors.accentInk else colors.paper
                Surface(
                    shape = RoundedCornerShape(playBtnRadius),
                    color = playBg,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .size(68.dp)
                        .sondyBouncyClick(pressedScale = 0.90f) { onTogglePlay() },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        SondyIcon(
                            name = if (playerState.isPlaying) SondyIconName.Pause else SondyIconName.Play,
                            size = 28.dp,
                            tint = playFg,
                        )
                    }
                }
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSeekBy(30_000L)
                    },
                    modifier = Modifier.size(46.dp),
                ) {
                    SondyIcon(SondyIconName.Forward, size = 24.dp, tint = colors.ink2)
                }
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onNextChapter()
                    },
                    modifier = Modifier.size(46.dp),
                ) {
                    SondyIcon(SondyIconName.Next, size = 22.dp, tint = colors.ink)
                }
            }

            Spacer(Modifier.height(18.dp))

            // Secondary Pills (Speed, Sleep Timer, Chapter Queue)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            ) {
                PlayerSecondaryPill(
                    icon = SondyIconName.Speed,
                    label = "${playerState.speed}×",
                    active = playerState.speed != 1.0f,
                    onClick = { showSpeedSheet = true },
                )
                val sleepSec = playerState.sleepTimerRemainingSec
                PlayerSecondaryPill(
                    icon = SondyIconName.Timer,
                    label = if (sleepSec != null) "${(sleepSec + 59) / 60} 分钟" else "睡眠定时",
                    active = sleepSec != null,
                    onClick = { showSleepSheet = true },
                )
                PlayerSecondaryPill(
                    icon = SondyIconName.Queue,
                    label = "章节",
                    active = false,
                    onClick = { showQueueSheet = true },
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (showSpeedSheet) {
        val speeds = listOf(0.8f, 1.0f, 1.2f, 1.5f, 2.0f)
        ModalBottomSheet(
            onDismissRequest = { showSpeedSheet = false },
            containerColor = colors.surface2,
            shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 22.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("播放速度", fontFamily = type.serifFamily, fontSize = 21.sp, color = colors.ink)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    speeds.forEach { sp ->
                        val active = playerState.speed == sp
                        Surface(
                            onClick = {
                                onSelectSpeed(sp)
                                showSpeedSheet = false
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = if (active) colors.accentSoft else colors.surface,
                            border = BorderStroke(1.dp, if (active) colors.accent else colors.line),
                            modifier = Modifier.weight(1f).height(46.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "${sp}×",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (active) colors.accent else colors.ink,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    if (showSleepSheet) {
        val options = listOf<Pair<Int?, String>>(null to "关闭", 15 to "15 分钟", 30 to "30 分钟", 45 to "45 分钟", 60 to "60 分钟")
        ModalBottomSheet(
            onDismissRequest = { showSleepSheet = false },
            containerColor = colors.surface2,
            shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 22.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("睡眠定时", fontFamily = type.serifFamily, fontSize = 21.sp, color = colors.ink)
                Text("倒计时结束后将自动暂停播放。", style = type.caption, color = colors.ink3)
                options.chunked(3).forEach { row ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { (mins, label) ->
                            val isActive = (mins == null && playerState.sleepTimerRemainingSec == null) ||
                                (mins != null && playerState.sleepTimerRemainingSec != null &&
                                    ((playerState.sleepTimerRemainingSec + 59) / 60) in (mins - 1)..mins)
                            Surface(
                                onClick = {
                                    onSelectSleepTimer(mins)
                                    showSleepSheet = false
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = if (isActive) colors.accentSoft else colors.surface,
                                border = BorderStroke(1.dp, if (isActive) colors.accent else colors.line),
                                modifier = Modifier.weight(1f).height(46.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = if (isActive) colors.accent else colors.ink)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    if (showQueueSheet) {
        ModalBottomSheet(
            onDismissRequest = { showQueueSheet = false },
            containerColor = colors.surface2,
            shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 500.dp)
                    .navigationBarsPadding()
                    .padding(horizontal = 22.dp, vertical = 12.dp),
            ) {
                Text("章节队列", fontFamily = type.serifFamily, fontSize = 21.sp, color = colors.ink)
                Text("《${playerState.bookTitle}》 · ${playerState.queue.size} 章可播放", style = type.caption, color = colors.ink3)
                Spacer(Modifier.height(12.dp))
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(playerState.queue, key = { it.chapterId }) { ch ->
                        val active = ch.chapterId == playerState.chapterId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectQueueChapter(ch.chapterId)
                                    showQueueSheet = false
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(ch.orderIndex.toString().padStart(2, '0'), style = type.mono, color = if (active) colors.accent else colors.ink4)
                            Text(
                                text = ch.title,
                                style = type.body,
                                color = if (active) colors.accent else colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (active && playerState.isPlaying) {
                                AudioEqualizerBars()
                            } else {
                                Text(formatDurationMs(ch.durationMs), style = type.mono, color = colors.ink3)
                            }
                        }
                        HorizontalDivider(color = colors.line)
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerSecondaryPill(
    icon: SondyIconName,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val colors = SondyTheme.colors
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (active) colors.accentSoft else colors.surface,
        border = BorderStroke(1.dp, if (active) colors.accent else colors.line),
        modifier = Modifier.height(40.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val fg = if (active) colors.accent else colors.ink2
            SondyIcon(icon, size = 16.dp, tint = fg)
            Text(label, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = fg)
        }
    }
}
