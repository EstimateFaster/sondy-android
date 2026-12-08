package sondy.fasite.bluebridge.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import sondy.fasite.bluebridge.BookWithChapters
import sondy.fasite.bluebridge.BuildConfig
import sondy.fasite.bluebridge.SondyUiState
import sondy.fasite.bluebridge.data.cover.CoverGenerator
import sondy.fasite.bluebridge.data.prefs.LibraryViewMode
import sondy.fasite.bluebridge.designsystem.*
import sondy.fasite.bluebridge.engine.GenerationStage
import sondy.fasite.bluebridge.engine.TaskState
import sondy.fasite.bluebridge.network.ServerClock
import sondy.fasite.bluebridge.network.dto.QuotaWindowKind
import sondy.fasite.bluebridge.player.PlayerUiState
import java.util.Calendar

@Composable
fun HomeScreen(
    uiState: SondyUiState,
    playerState: PlayerUiState,
    serverClock: ServerClock,
    onOpenImport: () -> Unit,
    onLoadDebugSample: () -> Unit,
    onOpenQuota: () -> Unit,
    onOpenGenerating: (String) -> Unit,
    onPauseTask: (String) -> Unit,
    onResumeTask: (String) -> Unit,
    onOpenBook: (String) -> Unit,
    onOpenPlayer: (String) -> Unit,
    onTogglePlayer: () -> Unit,
    onOpenLibraryTab: () -> Unit,
    onOpenAnnouncements: () -> Unit,
    onOpenVoices: () -> Unit = {},
    onOpenSubscription: () -> Unit = {},
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val exhausted = uiState.exhaustedQuotaWindows
    val low = uiState.lowQuotaWindows
    val timeGreeting = remember(uiState.user?.githubLogin) {
        val period = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "早上好"
            in 12..13 -> "中午好"
            in 14..17 -> "下午好"
            in 18..22 -> "晚上好"
            else -> "夜深了"
        }
        val name = uiState.user?.githubLogin?.trim().orEmpty()
        if (name.isNotEmpty()) "$period，$name" else period
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .statusBarsPadding(),
        contentPadding = PaddingValues(
            start = SondyDimens.PagePad,
            end = SondyDimens.PagePad,
            top = 12.dp,
            bottom = if (playerState.hasActiveTrack) 172.dp else 116.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        // Top Brand Row + Optional Quota Warning Pill
        item {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f).padding(end = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    SondyWordmark(width = 78.dp)
                    Text(
                        text = timeGreeting,
                        style = type.caption.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        color = colors.ink2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                when {
                    exhausted.isNotEmpty() -> {
                        Surface(
                            onClick = onOpenQuota,
                            shape = CircleShape,
                            color = colors.dangerSoft,
                            modifier = Modifier.height(32.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                SondyIcon(SondyIconName.Timer, size = 14.dp, tint = colors.danger)
                                Text("额度已耗尽", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.danger)
                            }
                        }
                    }
                    low.isNotEmpty() -> {
                        val first = low.first()
                        Surface(
                            onClick = onOpenQuota,
                            shape = CircleShape,
                            color = colors.warnSoft,
                            modifier = Modifier.height(32.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                SondyIcon(SondyIconName.Timer, size = 14.dp, tint = colors.warn)
                                Text(
                                    "${first.parsedKind.displayLabel}余 ${first.remainingIntPercent}%",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.warn,
                                )
                            }
                        }
                    }
                    uiState.announcements.isNotEmpty() -> {
                        Surface(
                            onClick = onOpenAnnouncements,
                            shape = CircleShape,
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.line),
                            modifier = Modifier.height(32.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                SondyIcon(SondyIconName.Bell, size = 14.dp, tint = colors.ink2)
                                Text("公告", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = colors.ink2)
                            }
                        }
                    }
                }
            }
        }

        if (uiState.isAccountBanned) {
            item { SondyOfflineBanner("当前账户已被限制访问，本地作品与音频仍可继续收听与导出") }
        } else if (uiState.isOffline) {
            item { SondyOfflineBanner() }
        }

        val maintNote = uiState.appConfig?.maintenanceNotice.orEmpty()
        if (uiState.appConfig?.maintenance?.global == true || maintNote.isNotBlank()) {
            item {
                SondyOfflineBanner(
                    text = maintNote.ifBlank { "服务正在维护中，本地书库与已生成音频仍可正常收听" },
                )
            }
        }

        // Rich Editorial Empty State when user has zero local books
        if (uiState.books.isEmpty()) {
            item {
                SondyRevealBlock(delayMillis = 30) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // Decorative fanned miniature Resonance hardcover trio
                        val previewLeft = remember { CoverGenerator.pickCover("雨夜书店", 0) }
                        val previewCenter = remember { CoverGenerator.pickCover("雾港来信", 2) }
                        val previewRight = remember { CoverGenerator.pickCover("长明灯", 5) }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(164.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            SondyBookCover(
                                title = "雨夜书店",
                                cover = previewLeft,
                                modifier = Modifier
                                    .width(86.dp)
                                    .graphicsLayer {
                                        translationX = -150f
                                        translationY = 18f
                                        rotationZ = -9f
                                        alpha = 0.88f
                                    },
                            )
                            SondyBookCover(
                                title = "长明灯",
                                cover = previewRight,
                                modifier = Modifier
                                    .width(86.dp)
                                    .graphicsLayer {
                                        translationX = 150f
                                        translationY = 18f
                                        rotationZ = 9f
                                        alpha = 0.88f
                                    },
                            )
                            SondyBookCover(
                                title = "雾港来信",
                                cover = previewCenter,
                                modifier = Modifier.width(98.dp),
                            )
                        }
                        Spacer(Modifier.height(22.dp))
                        Text(
                            text = "开始你的第一部有声书",
                            fontFamily = type.serifFamily,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.ink,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "导入任意本地 TXT 小说，智能分章并配置专属封面与配音角色，所有作品仅保留在本机。",
                            style = type.sub,
                            color = colors.ink3,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.widthIn(max = 310.dp),
                        )
                        Spacer(Modifier.height(24.dp))
                        SondyButton(
                            text = "导入小说 TXT",
                            icon = SondyIconName.Plus,
                            onClick = onOpenImport,
                            style = ButtonStyle.ACCENT,
                            height = 52.dp,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (BuildConfig.ENABLE_DEBUG_TOOLS) {
                            Spacer(Modifier.height(10.dp))
                            SondyButton(
                                text = "载入调试测试样本",
                                onClick = onLoadDebugSample,
                                style = ButtonStyle.GHOST,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Spacer(Modifier.height(22.dp))
                        // Quick-explore 2-column discovery cards
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = colors.surface,
                                border = BorderStroke(1.dp, colors.line),
                                modifier = Modifier
                                    .weight(1f)
                                    .sondyBouncyClick { onOpenVoices() },
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(colors.accentSoft),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        SondyIcon(SondyIconName.Mic, size = 17.dp, tint = colors.accent)
                                    }
                                    Text("精选音色", style = type.head.copy(fontSize = 15.sp), color = colors.ink)
                                    Text(
                                        text = if (uiState.voices.isNotEmpty()) "${uiState.voices.size} 款可试听" else "探索角色声线",
                                        style = type.caption,
                                        color = colors.ink3,
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = colors.surface,
                                border = BorderStroke(1.dp, colors.line),
                                modifier = Modifier
                                    .weight(1f)
                                    .sondyBouncyClick { onOpenSubscription() },
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(colors.paper2),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        SondyIcon(SondyIconName.Star, size = 17.dp, tint = colors.ink2)
                                    }
                                    Text(
                                        text = uiState.subscription?.parsedPlan?.displayName ?: "Free",
                                        style = type.head.copy(fontSize = 15.sp),
                                        color = colors.ink,
                                    )
                                    Text("订阅与三段额度", style = type.caption, color = colors.ink3)
                                }
                            }
                        }
                    }
                }
            }
            return@LazyColumn
        }

        // Section 1: Active Task Ink Cards (supports multi-book parallel generation)
        val activeBooks = uiState.activeTaskBooks
        if (activeBooks.isNotEmpty()) {
            items(activeBooks, key = { "active_${it.book.bookId}" }) { activeBook ->
                if (activeBook.latestTask != null) {
                    HomeTaskInkCard(
                        item = activeBook,
                        isOffline = uiState.isOffline,
                        serverClock = serverClock,
                        onClick = { onOpenBook(activeBook.book.bookId) },
                        onPause = { onPauseTask(activeBook.latestTask.taskId) },
                        onResume = { onResumeTask(activeBook.latestTask.taskId) },
                    )
                }
            }
        }

        // Section 2: Continue / Now Listening (only when playable/listened book exists)
        val listeningBook = uiState.books.firstOrNull { it.book.bookId == playerState.bookId }
            ?: uiState.books.firstOrNull { it.book.lastListenedChapterId != null && it.doneCount > 0 }
        if (listeningBook != null) {
            item {
                val isActiveTrack = playerState.bookId == listeningBook.book.bookId && playerState.hasActiveTrack
                val chap = listeningBook.chapters.firstOrNull {
                    it.chapterId == (if (isActiveTrack) playerState.chapterId else listeningBook.book.lastListenedChapterId)
                } ?: listeningBook.chapters.firstOrNull { it.state == "DONE" }

                if (chap != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = if (isActiveTrack && playerState.isPlaying) "正在收听" else "继续收听",
                            style = type.sub.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.ink2,
                        )
                        val posMs = if (isActiveTrack) playerState.positionMs else listeningBook.book.lastListenedPositionMs
                        val durMs = (if (isActiveTrack) playerState.durationMs else chap.durationMs).coerceAtLeast(1000L)
                        val progress = (posMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)

                        val coverTint = Color(listeningBook.coverSpec.palette.bgHex)
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.line),
                            modifier = Modifier.sondyBouncyClick(pressedScale = 0.975f) {
                                onOpenPlayer(listeningBook.book.bookId)
                            },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        Brush.horizontalGradient(
                                            colors = listOf(
                                                coverTint.copy(alpha = if (colors.isDark) 0.16f else 0.09f),
                                                Color.Transparent,
                                            ),
                                        ),
                                    )
                                    .padding(13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                SondyBookCover(
                                    title = listeningBook.book.title,
                                    cover = listeningBook.coverSpec,
                                    modifier = Modifier.width(56.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = listeningBook.book.title,
                                        fontFamily = type.serifFamily,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = "第 ${chap.orderIndex} 章 · ${chap.title}",
                                        style = type.caption,
                                        color = colors.ink3,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(2.5.dp)
                                                .clip(CircleShape)
                                                .background(colors.track),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(progress)
                                                    .fillMaxHeight()
                                                    .background(colors.accent),
                                            )
                                        }
                                        Text(
                                            text = "${formatDurationMs(posMs)} / ${formatDurationMs(durMs)}",
                                            style = type.mono.copy(fontSize = 11.sp),
                                            color = colors.ink3,
                                        )
                                    }
                                }
                                Surface(
                                    onClick = {
                                        if (isActiveTrack) onTogglePlayer() else onOpenPlayer(listeningBook.book.bookId)
                                    },
                                    shape = CircleShape,
                                    color = colors.ink,
                                    modifier = Modifier.size(42.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        SondyIcon(
                                            name = if (isActiveTrack && playerState.isPlaying) SondyIconName.Pause else SondyIconName.Play,
                                            size = 19.dp,
                                            tint = colors.paper,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Section 3: Bookshelf Horizontal Carousel
        item {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "书架",
                        style = type.sub.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.ink2,
                    )
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(role = Role.Button) { onOpenLibraryTab() }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(text = "全部 ${uiState.books.size}", style = type.caption, color = colors.ink3)
                        SondyIcon(SondyIconName.Chevron, size = 14.dp, tint = colors.ink3)
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(uiState.books, key = { it.book.bookId }) { item ->
                        ShelfBookCard(item = item, onClick = { onOpenBook(item.book.bookId) })
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeTaskInkCard(
    item: BookWithChapters,
    isOffline: Boolean,
    serverClock: ServerClock,
    onClick: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val task = item.latestTask ?: return
    val state = runCatching { TaskState.valueOf(task.taskState) }.getOrDefault(TaskState.PAUSED)
    val stage = task.stage?.let { runCatching { GenerationStage.valueOf(it) }.getOrNull() }
    val progress = task.progressFraction ?: if (task.totalChapters > 0) task.completedChapters.toFloat() / task.totalChapters else 0f
    val pct = (progress * 100f).toInt().coerceIn(0, 100)

    val (dotColor, statusText) = when {
        state == TaskState.FAILED -> Color(0xFFE17C63) to "生成中断"
        state == TaskState.WAITING_QUOTA -> colors.ochre to "等待额度恢复"
        state == TaskState.PAUSED -> colors.ochre to "已暂停"
        state == TaskState.WAITING_NETWORK || isOffline -> colors.ochre to "等待网络"
        else -> colors.panelAccent to "正在生成"
    }

    val stageLine = when (state) {
        TaskState.FAILED -> task.errorMessage ?: "章节生成失败"
        TaskState.WAITING_QUOTA -> "内置额度已用完，恢复后可手动继续"
        TaskState.PAUSED -> "已手动暂停"
        TaskState.WAITING_NETWORK -> "网络恢复后继续"
        else -> "${stage?.displayLabel ?: "准备中"} · 第 ${minOf(task.completedChapters + 1, task.totalChapters)} 章"
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(26.dp),
        color = colors.panelBg,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(dotColor))
                    Text(text = statusText, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = colors.panelInk2)
                }
                Text(
                    text = "第 ${minOf(task.completedChapters + if (state == TaskState.FAILED) 0 else 1, task.totalChapters)} / ${task.totalChapters} 章",
                    style = type.mono.copy(fontSize = 11.5.sp),
                    color = colors.panelInk2,
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = item.book.title,
                fontFamily = type.serifFamily,
                fontSize = 24.sp,
                fontWeight = FontWeight.Medium,
                color = colors.panelInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(text = stageLine, style = type.caption, color = colors.panelInk2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(14.dp))
            WavyProgressBar(
                progress = progress,
                height = 30.dp,
                onInkPanel = true,
                animated = state == TaskState.RUNNING && !isOffline,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "$pct%",
                        style = type.mono.copy(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold),
                        color = colors.panelInk,
                    )
                    val rightHint = when (state) {
                        TaskState.FAILED -> "可重试"
                        TaskState.WAITING_QUOTA -> serverClock.formatResetLabel(task.eligibleAt ?: task.nextRecoveryAt)
                        TaskState.PAUSED -> "可随时继续"
                        else -> "后台准备中"
                    }
                    if (rightHint.isNotBlank()) {
                        Text(text = rightHint, style = type.caption, color = colors.panelInk2)
                    }
                }
                if (state != TaskState.FAILED) {
                    val isRunning = state == TaskState.RUNNING || state == TaskState.QUEUED
                    Surface(
                        onClick = { if (isRunning) onPause() else onResume() },
                        shape = CircleShape,
                        color = colors.panelInk.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, colors.panelLine),
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            SondyIcon(
                                name = if (isRunning) SondyIconName.Pause else SondyIconName.Play,
                                size = 17.dp,
                                tint = colors.panelInk,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShelfBookCard(
    item: BookWithChapters,
    onClick: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val taskState = item.latestTask?.taskState
    val badgeInfo: Pair<String, Color>? = when {
        taskState == TaskState.WAITING_QUOTA.name -> "等待额度" to Color(0xE69A6C28)
        taskState == TaskState.RUNNING.name || taskState == TaskState.QUEUED.name -> "生成中" to Color(0xE03C5A4B)
        item.failedCount > 0 || taskState == TaskState.FAILED.name -> "有失败" to Color(0xE0A4422F)
        else -> null
    }
    Column(
        modifier = Modifier
            .width(132.dp)
            .sondyBouncyClick(pressedScale = 0.955f) { onClick() },
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            SondyBookCover(
                title = item.book.title,
                author = item.book.author,
                cover = item.coverSpec,
                modifier = Modifier.fillMaxWidth(),
            )
            if (badgeInfo != null) {
                Surface(
                    shape = RoundedCornerShape(5.dp),
                    color = badgeInfo.second,
                    modifier = Modifier.align(Alignment.TopStart).padding(7.dp),
                ) {
                    Text(
                        text = badgeInfo.first,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFF6F2E8),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            if (item.totalCount > 0 && item.doneCount in 1 until item.totalCount) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color(0x55000000)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(item.doneCount.toFloat() / item.totalCount)
                            .fillMaxHeight()
                            .background(colors.accent),
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = item.book.title,
            fontFamily = type.serifFamily,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = if (item.doneCount > 0 && item.doneCount < item.totalCount) "${item.doneCount} / ${item.totalCount} 章" else "${item.totalCount} 章",
            style = type.caption,
            color = colors.ink3,
        )
    }
}

enum class LibraryFilter(val label: String) {
    ALL("全部"),
    GENERATING("生成中"),
    COMPLETED("已完成"),
}

@Composable
fun LibraryScreen(
    uiState: SondyUiState,
    hasMiniPlayer: Boolean,
    onToggleViewMode: (LibraryViewMode) -> Unit,
    onOpenImport: () -> Unit,
    onLoadDebugSample: () -> Unit,
    onOpenBook: (String) -> Unit,
    onReorderBooks: (List<String>) -> Unit = {},
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf(LibraryFilter.ALL) }
    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    val librarySource = uiState.libraryBooks
    val canReorder = filter == LibraryFilter.ALL && query.isBlank() && librarySource.size > 1
    var draggingBookId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var orderedBooks by remember { mutableStateOf(librarySource) }
    LaunchedEffect(librarySource, draggingBookId) {
        if (draggingBookId == null) {
            orderedBooks = librarySource
        }
    }

    val filtered = remember(librarySource, orderedBooks, filter, query, canReorder) {
        if (canReorder) {
            orderedBooks
        } else {
            librarySource.filter { item ->
                val matchesFilter = when (filter) {
                    LibraryFilter.ALL -> true
                    LibraryFilter.GENERATING -> item.latestTask?.taskState in setOf(
                        TaskState.QUEUED.name, TaskState.RUNNING.name, TaskState.PAUSED.name,
                        TaskState.WAITING_QUOTA.name, TaskState.WAITING_NETWORK.name, TaskState.FAILED.name,
                    )
                    LibraryFilter.COMPLETED -> item.totalCount > 0 && item.doneCount == item.totalCount
                }
                val q = query.trim()
                val matchesQuery = q.isEmpty() || item.book.title.contains(q, ignoreCase = true) ||
                    item.book.author.contains(q, ignoreCase = true)
                matchesFilter && matchesQuery
            }
        }
    }

    val bottomPad = if (hasMiniPlayer) 180.dp else 116.dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .statusBarsPadding()
            .padding(horizontal = SondyDimens.PagePad),
    ) {
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "书库",
                    fontFamily = type.serifFamily,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.ink,
                )
                Text(
                    text = if (canReorder) "${uiState.books.size} 部 · 长按排序" else "${uiState.books.size} 部",
                    style = type.caption,
                    color = colors.ink3,
                    modifier = Modifier.padding(bottom = 5.dp),
                )
            }
            if (uiState.books.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = {
                        searchOpen = !searchOpen
                        if (!searchOpen) query = ""
                    }) {
                        SondyIcon(
                            name = if (searchOpen) SondyIconName.Close else SondyIconName.Search,
                            size = 19.dp,
                            tint = colors.ink,
                        )
                    }
                    IconButton(onClick = {
                        val next = if (uiState.prefs.libraryViewMode == LibraryViewMode.GRID) LibraryViewMode.LIST else LibraryViewMode.GRID
                        onToggleViewMode(next)
                    }) {
                        SondyIcon(
                            name = if (uiState.prefs.libraryViewMode == LibraryViewMode.GRID) SondyIconName.ListIcon else SondyIconName.Grid,
                            size = 19.dp,
                            tint = colors.ink,
                        )
                    }
                }
            }
        }

        if (uiState.books.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                SondyEmptyState(
                    title = "还没有作品",
                    body = "导入一本 TXT，生成第一部有声书。",
                    icon = SondyIconName.Library,
                ) {
                    SondyButton(text = "导入小说", onClick = onOpenImport, style = ButtonStyle.ACCENT, modifier = Modifier.fillMaxWidth())
                    if (BuildConfig.ENABLE_DEBUG_TOOLS) {
                        SondyButton(text = "载入调试测试样本", onClick = onLoadDebugSample, style = ButtonStyle.GHOST, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
            return
        }

        AnimatedVisibility(visible = searchOpen) {
            Column {
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("搜索书名或作者", style = type.sub, color = colors.ink4) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LibraryFilter.entries.forEach { f ->
                val count = when (f) {
                    LibraryFilter.ALL -> uiState.books.size
                    LibraryFilter.GENERATING -> uiState.books.count {
                        it.latestTask?.taskState in setOf(
                            TaskState.QUEUED.name, TaskState.RUNNING.name, TaskState.PAUSED.name,
                            TaskState.WAITING_QUOTA.name, TaskState.FAILED.name,
                        )
                    }
                    LibraryFilter.COMPLETED -> uiState.books.count { it.totalCount > 0 && it.doneCount == it.totalCount }
                }
                val selected = f == filter
                Surface(
                    onClick = { filter = f },
                    shape = CircleShape,
                    color = if (selected) colors.ink else colors.surface,
                    border = if (selected) null else BorderStroke(1.dp, colors.line),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = f.label,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (selected) colors.paper else colors.ink2,
                        )
                        Text(
                            text = count.toString(),
                            fontSize = 11.sp,
                            color = (if (selected) colors.paper else colors.ink3).copy(alpha = 0.72f),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                SondyEmptyState(
                    title = "没有符合条件的作品",
                    body = "换一个筛选条件或清空搜索词试试。",
                ) {
                    SondyButton(
                        text = "查看全部",
                        onClick = {
                            filter = LibraryFilter.ALL
                            query = ""
                        },
                        style = ButtonStyle.GHOST,
                        height = 40.dp,
                    )
                }
            }
            return
        }

        AnimatedContent(
            targetState = uiState.prefs.libraryViewMode,
            transitionSpec = {
                (fadeIn(tween(190, easing = SondyMotion.Emphasized)) +
                    scaleIn(tween(190, easing = SondyMotion.Emphasized), initialScale = 0.98f))
                    .togetherWith(fadeOut(tween(130)))
            },
            modifier = Modifier.weight(1f),
            label = "libraryViewMode",
        ) { mode ->
            if (mode == LibraryViewMode.GRID) {
                val gridState = rememberLazyGridState()
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(2),
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(canReorder) {
                            if (!canReorder) return@pointerInput
                            detectDragGesturesAfterLongPress(
                                onDragStart = { startPos ->
                                    val hit = gridState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                                        startPos.x >= info.offset.x &&
                                            startPos.x <= info.offset.x + info.size.width &&
                                            startPos.y >= info.offset.y &&
                                            startPos.y <= info.offset.y + info.size.height
                                    }
                                    val hitId = hit?.key as? String
                                    if (hitId != null) {
                                        draggingBookId = hitId
                                        dragOffset = Offset.Zero
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                },
                                onDrag = { change, dragAmount ->
                                    val activeKey = draggingBookId ?: return@detectDragGesturesAfterLongPress
                                    change.consume()
                                    dragOffset += dragAmount
                                    val activeInfo = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == activeKey }
                                        ?: return@detectDragGesturesAfterLongPress
                                    val centerX = activeInfo.offset.x + activeInfo.size.width / 2f + dragOffset.x
                                    val centerY = activeInfo.offset.y + activeInfo.size.height / 2f + dragOffset.y

                                    val targetInfo = gridState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                                        info.key != activeKey &&
                                            centerX >= info.offset.x &&
                                            centerX <= info.offset.x + info.size.width &&
                                            centerY >= info.offset.y &&
                                            centerY <= info.offset.y + info.size.height
                                    }
                                    if (targetInfo != null) {
                                        val fromIdx = orderedBooks.indexOfFirst { it.book.bookId == activeKey }
                                        val toIdx = orderedBooks.indexOfFirst { it.book.bookId == targetInfo.key }
                                        if (fromIdx >= 0 && toIdx >= 0 && fromIdx != toIdx) {
                                            val updated = orderedBooks.toMutableList()
                                            val moved = updated.removeAt(fromIdx)
                                            updated.add(toIdx, moved)
                                            orderedBooks = updated
                                            dragOffset += Offset(
                                                x = (activeInfo.offset.x - targetInfo.offset.x).toFloat(),
                                                y = (activeInfo.offset.y - targetInfo.offset.y).toFloat(),
                                            )
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    }
                                    val viewportH = gridState.layoutInfo.viewportSize.height.toFloat()
                                    if (centerY < 96f) {
                                        scope.launch { gridState.scrollBy(-18f) }
                                    } else if (centerY > viewportH - 150f) {
                                        scope.launch { gridState.scrollBy(18f) }
                                    }
                                },
                                onDragEnd = {
                                    if (draggingBookId != null) {
                                        val finalIds = orderedBooks.map { it.book.bookId }
                                        draggingBookId = null
                                        dragOffset = Offset.Zero
                                        onReorderBooks(finalIds)
                                    }
                                },
                                onDragCancel = {
                                    if (draggingBookId != null) {
                                        val finalIds = orderedBooks.map { it.book.bookId }
                                        draggingBookId = null
                                        dragOffset = Offset.Zero
                                        onReorderBooks(finalIds)
                                    }
                                },
                            )
                        },
                    contentPadding = PaddingValues(bottom = bottomPad),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                ) {
                    items(filtered, key = { it.book.bookId }) { item ->
                        val isDragging = draggingBookId == item.book.bookId
                        val itemMod = if (isDragging) {
                            Modifier
                                .zIndex(2f)
                                .graphicsLayer {
                                    translationX = dragOffset.x
                                    translationY = dragOffset.y
                                    scaleX = 1.04f
                                    scaleY = 1.04f
                                    alpha = 0.94f
                                }
                        } else {
                            Modifier.animateItem()
                        }
                        Column(
                            modifier = itemMod.sondyBouncyClick(pressedScale = 0.96f) {
                                if (draggingBookId == null) onOpenBook(item.book.bookId)
                            },
                        ) {
                            SondyBookCover(
                                title = item.book.title,
                                author = item.book.author,
                                cover = item.coverSpec,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = item.book.title,
                                fontFamily = type.serifFamily,
                                fontSize = 16.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${item.doneCount} / ${item.totalCount} 章",
                                style = type.caption,
                                color = colors.ink3,
                            )
                        }
                    }
                }
            } else {
                val listState = rememberLazyListState()
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(canReorder) {
                            if (!canReorder) return@pointerInput
                            detectDragGesturesAfterLongPress(
                                onDragStart = { startPos ->
                                    val hit = listState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                                        startPos.y >= info.offset && startPos.y <= info.offset + info.size
                                    }
                                    val hitId = hit?.key as? String
                                    if (hitId != null) {
                                        draggingBookId = hitId
                                        dragOffset = Offset.Zero
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                },
                                onDrag = { change, dragAmount ->
                                    val activeKey = draggingBookId ?: return@detectDragGesturesAfterLongPress
                                    change.consume()
                                    dragOffset += Offset(0f, dragAmount.y)
                                    val activeInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == activeKey }
                                        ?: return@detectDragGesturesAfterLongPress
                                    val centerY = activeInfo.offset + activeInfo.size / 2f + dragOffset.y

                                    val targetInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                                        info.key != activeKey &&
                                            centerY >= info.offset &&
                                            centerY <= info.offset + info.size
                                    }
                                    if (targetInfo != null) {
                                        val fromIdx = orderedBooks.indexOfFirst { it.book.bookId == activeKey }
                                        val toIdx = orderedBooks.indexOfFirst { it.book.bookId == targetInfo.key }
                                        if (fromIdx >= 0 && toIdx >= 0 && fromIdx != toIdx) {
                                            val updated = orderedBooks.toMutableList()
                                            val moved = updated.removeAt(fromIdx)
                                            updated.add(toIdx, moved)
                                            orderedBooks = updated
                                            dragOffset += Offset(0f, (activeInfo.offset - targetInfo.offset).toFloat())
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    }
                                    val viewportH = listState.layoutInfo.viewportSize.height.toFloat()
                                    if (centerY < 88f) {
                                        scope.launch { listState.scrollBy(-18f) }
                                    } else if (centerY > viewportH - 140f) {
                                        scope.launch { listState.scrollBy(18f) }
                                    }
                                },
                                onDragEnd = {
                                    if (draggingBookId != null) {
                                        val finalIds = orderedBooks.map { it.book.bookId }
                                        draggingBookId = null
                                        dragOffset = Offset.Zero
                                        onReorderBooks(finalIds)
                                    }
                                },
                                onDragCancel = {
                                    if (draggingBookId != null) {
                                        val finalIds = orderedBooks.map { it.book.bookId }
                                        draggingBookId = null
                                        dragOffset = Offset.Zero
                                        onReorderBooks(finalIds)
                                    }
                                },
                            )
                        },
                    contentPadding = PaddingValues(bottom = bottomPad),
                ) {
                    items(filtered, key = { it.book.bookId }) { item ->
                        val isDragging = draggingBookId == item.book.bookId
                        val itemMod = if (isDragging) {
                            Modifier
                                .zIndex(2f)
                                .graphicsLayer {
                                    translationY = dragOffset.y
                                    scaleX = 1.02f
                                    scaleY = 1.02f
                                    alpha = 0.96f
                                }
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surface2)
                        } else {
                            Modifier.animateItem()
                        }
                        Column(modifier = itemMod) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .sondyBouncyClick(pressedScale = 0.985f) {
                                        if (draggingBookId == null) onOpenBook(item.book.bookId)
                                    }
                                    .padding(vertical = 14.dp, horizontal = if (isDragging) 8.dp else 0.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                SondyBookCover(
                                    title = item.book.title,
                                    cover = item.coverSpec,
                                    modifier = Modifier.width(50.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.book.title,
                                        fontFamily = type.serifFamily,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = "${item.doneCount} / ${item.totalCount} 章 · ${formatCharCount(item.book.charCount)}",
                                        style = type.caption,
                                        color = colors.ink3,
                                    )
                                }
                                SondyIcon(SondyIconName.Chevron, size = 18.dp, tint = colors.ink4)
                            }
                            if (!isDragging) {
                                HorizontalDivider(color = colors.line)
                            }
                        }
                    }
                }
            }
        }
    }
}

fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) {
        "$h:${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}"
    } else {
        "$m:${s.toString().padStart(2, '0')}"
    }
}

fun formatCharCount(n: Int): String =
    if (n >= 10000) "${"%.1f".format(n / 10000.0).removeSuffix(".0")} 万字" else "$n 字"
