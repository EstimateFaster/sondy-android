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
import sondy.fasite.bluebridge.engine.NarrationMode
import sondy.fasite.bluebridge.engine.TaskState
import sondy.fasite.bluebridge.network.dto.VoiceDto
import sondy.fasite.bluebridge.player.PlayerUiState

private enum class ChapterPickMode(val label: String) {
    NEXT_BATCH("下一批 5 章"),
    ALL_PENDING("全部未完成"),
    CUSTOM("自选章节"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookDetailScreen(
    item: BookWithChapters?,
    roles: List<RoleBindingEntity>,
    voices: List<VoiceDto> = emptyList(),
    auditionVoiceId: String? = null,
    chapterArtifacts: Map<String, ChapterArtifactEntity> = emptyMap(),
    chapterLiveProgress: Map<String, ChapterLiveProgress> = emptyMap(),
    playerState: PlayerUiState,
    hasMiniPlayer: Boolean,
    onBack: () -> Unit,
    onOpenGenerating: (String) -> Unit,
    onOpenChapterWorkbench: (bookId: String, chapterId: String) -> Unit = { _, _ -> },
    onSmartListen: (bookId: String, chapterId: String?) -> Unit = { _, _ -> },
    onStartChapters: (bookId: String, chapterIds: List<String>) -> Unit = { _, _ -> },
    onPauseTask: (String) -> Unit = {},
    onResumeTask: (String) -> Unit = {},
    onPlayChapter: (String, String?) -> Unit,
    onRetryChapter: (String, String) -> Unit,
    onOpenRoles: (String) -> Unit,
    onUpdateNarrationMode: (String, NarrationMode) -> Unit = { _, _ -> },
    onAssignNarrator: (String, VoiceDto) -> Unit = { _, _ -> },
    onToggleVoiceAudition: (VoiceDto) -> Unit = {},
    onRandomizeCover: (String) -> Unit,
    onImportCoverImage: (Uri) -> Unit,
    onRenameBook: (String, String) -> Unit,
    onExportAudioToUri: (BookExportFormat, Uri) -> Unit,
    onDeleteBook: (String) -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    var showMakeSheet by remember { mutableStateOf(false) }
    var showCoverSheet by remember { mutableStateOf(false) }
    var showVoiceStyleSheet by remember { mutableStateOf(false) }
    var showMoreSheet by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var showRenameSheet by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var chapterMenuTarget by remember { mutableStateOf<ChapterEntity?>(null) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var reverseOrder by remember { mutableStateOf(false) }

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
        val allDone = item.totalCount > 0 && item.doneCount == item.totalCount
        val activeLive = item.chapters.firstNotNullOfOrNull { chapterLiveProgress[it.chapterId] }
        val showErrorStrip = !isRunning &&
            task != null &&
            !task.errorMessage.isNullOrBlank() &&
            taskState != TaskState.COMPLETED &&
            taskState != TaskState.CANCELLED

        val filteredChapters = remember(item.chapters, searchQuery, reverseOrder) {
            val q = searchQuery.trim()
            val base = if (q.isEmpty()) item.chapters else item.chapters.filter {
                it.title.contains(q, ignoreCase = true) || it.orderIndex.toString().contains(q)
            }
            if (reverseOrder) base.reversed() else base
        }
        val currentMode = runCatching { NarrationMode.valueOf(item.book.narrationMode) }
            .getOrDefault(NarrationMode.MULTI_ROLE)

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(
                start = SondyDimens.PagePad,
                end = SondyDimens.PagePad,
                top = 10.dp,
                bottom = if (hasMiniPlayer) 24.dp else 20.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // 1. Tomato-Audio Inspired Clean Editorial Hero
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
                            .width(102.dp)
                            .clickable { showCoverSheet = true },
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(top = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = item.book.title,
                            fontFamily = type.serifFamily,
                            fontSize = 23.sp,
                            lineHeight = 30.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.ink,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${item.totalCount} 章 · ${formatCharCount(item.book.charCount)}",
                            style = type.sub,
                            color = colors.ink3,
                        )
                        // Quick Voice & Narration Style Pill (replaces heavy pre-import config)
                        Surface(
                            onClick = { showVoiceStyleSheet = true },
                            shape = CircleShape,
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.line),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                SondyIcon(SondyIconName.Mic, size = 13.dp, tint = colors.accent)
                                Text(
                                    text = (if (currentMode == NarrationMode.MULTI_ROLE) "多角色" else "单人") +
                                        " · " + item.book.narratorVoiceName.substringBefore(" ·").ifBlank { "默认旁白" },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.ink2,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                SondyIcon(SondyIconName.Chevron, size = 12.dp, tint = colors.ink4)
                            }
                        }
                        val statusLine: Pair<String, Color>? = when {
                            isRunning -> "正在后台准备音频" to colors.accent
                            taskState == TaskState.WAITING_QUOTA -> "等待额度恢复" to colors.ochre
                            taskState == TaskState.PAUSED -> "已暂停 · 已完成 ${item.doneCount} 章" to colors.ink3
                            allDone -> "全书已就绪，随时可听" to colors.ok
                            item.doneCount > 0 -> "已就绪 ${item.doneCount} / ${item.totalCount} 章" to colors.ink2
                            else -> "点下方「立即听书」自动边做边听" to colors.ink3
                        }
                        if (statusLine != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(statusLine.second),
                                )
                                Text(
                                    text = statusLine.first,
                                    style = type.caption.copy(fontWeight = FontWeight.Medium),
                                    color = statusLine.second,
                                )
                            }
                        }
                    }
                }
            }

            // 2. Calm Inline Preparing Strip (only while actively generating)
            if (isRunning && task != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator(
                                    color = colors.accent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (item.doneCount == 0) {
                                            "正在准备第 ${minOf(task.completedChapters + 1, item.totalCount)} 章 · 好了自动播放"
                                        } else {
                                            "后台制作中 · 已完成 ${task.completedChapters}/${task.totalChapters} 章"
                                        },
                                        style = type.sub.copy(fontWeight = FontWeight.Medium),
                                        color = colors.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val liveHint = activeLive?.stageLabel
                                    if (!liveHint.isNullOrBlank()) {
                                        Text(
                                            text = liveHint,
                                            style = type.caption,
                                            color = colors.ink3,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Surface(
                                    onClick = { onPauseTask(task.taskId) },
                                    shape = CircleShape,
                                    color = colors.paper2,
                                ) {
                                    Text(
                                        text = "暂停",
                                        style = type.caption.copy(fontWeight = FontWeight.Medium),
                                        color = colors.ink2,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            }
                            LinearProgressIndicator(
                                progress = { (task.progressFraction ?: 0.08f).coerceIn(0.08f, 1f) },
                                color = colors.accent,
                                trackColor = colors.paper2,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .clip(CircleShape),
                            )
                        }
                    }
                }
            }

            // 3. Understated Interruption Notice (only when stopped with error)
            if (showErrorStrip && task != null) {
                item {
                    val accentBarColor = if (taskState == TaskState.WAITING_QUOTA) colors.ochre else colors.danger
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .fillMaxHeight()
                                    .background(accentBarColor),
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    text = when (taskState) {
                                        TaskState.WAITING_QUOTA -> "内置额度已用完"
                                        TaskState.WAITING_NETWORK -> "网络暂不可用"
                                        else -> "制作已中断"
                                    },
                                    style = type.caption.copy(fontWeight = FontWeight.SemiBold),
                                    color = accentBarColor,
                                )
                                Text(
                                    text = task.errorMessage.orEmpty(),
                                    style = type.caption,
                                    color = colors.ink2,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = "继续",
                                style = type.sub.copy(fontWeight = FontWeight.Medium),
                                color = colors.accent,
                                modifier = Modifier
                                    .clickable { onResumeTask(task.taskId) }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                            )
                        }
                    }
                }
            }

            // 4. Cast / Roles Row (borderless, quiet hairline)
            if (roles.isNotEmpty()) {
                item {
                    Column {
                        HorizontalDivider(color = colors.line)
                        SondyRow(
                            title = "配音角色",
                            icon = SondyIconName.Users,
                            subtitle = roles.take(4).joinToString(" · ") { it.roleName },
                            value = "${roles.size} 位",
                            onClick = { onOpenRoles(item.book.bookId) },
                        )
                        HorizontalDivider(color = colors.line)
                    }
                }
            }

            // 5. Directory Header + Search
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
                            Text("目录", style = type.head, color = colors.ink)
                            Text("${item.totalCount} 章", style = type.caption, color = colors.ink3)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Surface(
                                onClick = { reverseOrder = !reverseOrder },
                                shape = CircleShape,
                                color = colors.surface,
                                border = BorderStroke(1.dp, colors.line),
                            ) {
                                Text(
                                    text = if (reverseOrder) "倒序" else "正序",
                                    fontSize = 11.5.sp,
                                    color = colors.ink2,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                            IconButton(
                                onClick = {
                                    searchOpen = !searchOpen
                                    if (!searchOpen) searchQuery = ""
                                },
                                modifier = Modifier.size(38.dp),
                            ) {
                                SondyIcon(
                                    if (searchOpen) SondyIconName.Close else SondyIconName.Search,
                                    size = 18.dp,
                                    tint = colors.ink3,
                                )
                            }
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

            // 6. Tomato-Audio Direct-Listen Chapter Directory
            items(filteredChapters, key = { it.chapterId }) { ch ->
                val isPlayingThis = playerState.bookId == item.book.bookId && playerState.chapterId == ch.chapterId
                ChapterListRow(
                    chapter = ch,
                    artifact = chapterArtifacts[ch.chapterId],
                    liveProgress = chapterLiveProgress[ch.chapterId],
                    isCurrent = isPlayingThis,
                    isPlaying = isPlayingThis && playerState.isPlaying,
                    onTapRow = {
                        if (ch.state == "DONE") {
                            onPlayChapter(item.book.bookId, ch.chapterId)
                        } else if (ch.state == "FAILED") {
                            if (task != null) onRetryChapter(task.taskId, ch.chapterId)
                            else onSmartListen(item.book.bookId, ch.chapterId)
                        } else {
                            onSmartListen(item.book.bookId, ch.chapterId)
                        }
                    },
                    onOpenMenu = { chapterMenuTarget = ch },
                )
            }
        }

        // Sticky Tomato-Audio Bottom Action Bar
        Surface(
            color = colors.paper,
            shadowElevation = 6.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                HorizontalDivider(color = colors.line)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(
                            start = SondyDimens.PagePad,
                            end = SondyDimens.PagePad,
                            top = 12.dp,
                            bottom = if (hasMiniPlayer) 80.dp else 14.dp,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Left quick action: Export (if ready) or Roles
                    Surface(
                        onClick = {
                            if (item.doneCount > 0) showExportSheet = true else showVoiceStyleSheet = true
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.height(50.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SondyIcon(
                                name = if (item.doneCount > 0) SondyIconName.Download else SondyIconName.Mic,
                                size = 17.dp,
                                tint = colors.ink2,
                            )
                            Text(
                                text = if (item.doneCount > 0) "导出" else "声音",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.ink2,
                            )
                        }
                    }

                    // Primary Lazy-Mode CTA
                    when {
                        item.doneCount > 0 -> {
                            SondyButton(
                                text = if (item.book.lastListenedChapterId != null) "继续收听" else "立即听书",
                                icon = SondyIconName.Play,
                                style = ButtonStyle.ACCENT,
                                height = 50.dp,
                                onClick = { onPlayChapter(item.book.bookId, null) },
                                modifier = Modifier.weight(1f),
                            )
                            if (!allDone && !isRunning) {
                                SondyButton(
                                    text = "续做",
                                    style = ButtonStyle.SOFT,
                                    height = 50.dp,
                                    onClick = {
                                        val nextPending = item.chapters.firstOrNull { it.state != "DONE" && it.state != "EXCLUDED" }
                                        if (nextPending != null) {
                                            onSmartListen(item.book.bookId, nextPending.chapterId)
                                        }
                                    },
                                )
                            }
                        }
                        isRunning && task != null -> {
                            SondyButton(
                                text = "正在准备第 1 章…",
                                style = ButtonStyle.PRIMARY,
                                loading = true,
                                height = 50.dp,
                                onClick = { onOpenGenerating(item.book.bookId) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        else -> {
                            SondyButton(
                                text = "立即听书",
                                icon = SondyIconName.Play,
                                style = ButtonStyle.ACCENT,
                                height = 50.dp,
                                onClick = { onSmartListen(item.book.bookId, null) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        // Chapter Optional Action Sheet (tucks Studio/Workbench neatly away from casual tapping)
        val menuChap = chapterMenuTarget
        if (menuChap != null) {
            ModalBottomSheet(
                onDismissRequest = { chapterMenuTarget = null },
                containerColor = colors.surface2,
                shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 22.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = "第 ${menuChap.orderIndex} 章 · ${menuChap.title}",
                        fontFamily = type.serifFamily,
                        fontSize = 19.sp,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(10.dp))
                    if (menuChap.state == "DONE") {
                        SondyRow(
                            title = "立即播放本章",
                            icon = SondyIconName.Play,
                            onClick = {
                                chapterMenuTarget = null
                                onPlayChapter(item.book.bookId, menuChap.chapterId)
                            },
                        )
                    } else {
                        SondyRow(
                            title = "开始制作并自动播放",
                            icon = SondyIconName.Headphones,
                            onClick = {
                                chapterMenuTarget = null
                                onSmartListen(item.book.bookId, menuChap.chapterId)
                            },
                        )
                    }
                    SondyRow(
                        title = "查看原文与微调配音",
                        icon = SondyIconName.Edit,
                        subtitle = "可选高级功能：查看对白、调整角色或情绪",
                        onClick = {
                            chapterMenuTarget = null
                            onOpenChapterWorkbench(item.book.bookId, menuChap.chapterId)
                        },
                    )
                    if (menuChap.state == "DONE" || menuChap.state == "FAILED") {
                        SondyRow(
                            title = "重新制作本章",
                            icon = SondyIconName.Refresh,
                            onClick = {
                                chapterMenuTarget = null
                                if (task != null) onRetryChapter(task.taskId, menuChap.chapterId)
                                else onStartChapters(item.book.bookId, listOf(menuChap.chapterId))
                            },
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }

        // Quick Voice & Narration Style Sheet (with live voice audition!)
        if (showVoiceStyleSheet) {
            ModalBottomSheet(
                onDismissRequest = { showVoiceStyleSheet = false },
                containerColor = colors.surface2,
                shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp)
                        .navigationBarsPadding()
                        .padding(horizontal = 22.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("演播风格与旁白", fontFamily = type.serifFamily, fontSize = 21.sp, color = colors.ink)
                    Surface(
                        shape = CircleShape,
                        color = colors.paper2,
                        border = BorderStroke(1.dp, colors.line),
                        modifier = Modifier.fillMaxWidth().height(42.dp),
                    ) {
                        Row(modifier = Modifier.fillMaxSize().padding(3.dp)) {
                            listOf(
                                NarrationMode.MULTI_ROLE to "多角色演绎",
                                NarrationMode.SINGLE_NARRATOR to "单人朗读",
                            ).forEach { (m, label) ->
                                val active = currentMode == m
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .clip(CircleShape)
                                        .background(if (active) colors.ink else Color.Transparent)
                                        .clickable { onUpdateNarrationMode(item.book.bookId, m) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (active) colors.paper else colors.ink2,
                                    )
                                }
                            }
                        }
                    }
                    Text("选择旁白音色（点右侧试听）", style = type.caption, color = colors.ink3)
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val narratorVoices = voices.sortedByDescending { it.narratorEligible }
                        items(narratorVoices, key = { it.voiceId }) { voice ->
                            val selected = voice.providerVoiceId == item.book.narratorVoiceId ||
                                voice.voiceId == item.book.narratorVoiceId
                            val playing = auditionVoiceId == voice.voiceId
                            val hasPreview = !voice.previewUrl.isNullOrBlank()
                            Surface(
                                onClick = {
                                    onAssignNarrator(item.book.bookId, voice)
                                    showVoiceStyleSheet = false
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) colors.accentSoft else colors.surface,
                                border = BorderStroke(1.dp, if (selected) colors.accent else colors.line),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(voice.name, style = type.head.copy(fontSize = 14.5.sp), color = colors.ink)
                                        Text(
                                            voice.tags.filterNot { it.contains('_') }.joinToString(" · ").ifBlank { voice.locale },
                                            style = type.caption,
                                            color = colors.ink3,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (hasPreview) {
                                        Surface(
                                            onClick = { onToggleVoiceAudition(voice) },
                                            shape = CircleShape,
                                            color = if (playing) colors.accent else colors.paper2,
                                            modifier = Modifier.size(36.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                if (playing) {
                                                    AudioEqualizerBars(color = colors.accentInk)
                                                } else {
                                                    SondyIcon(SondyIconName.Play, size = 14.dp, tint = colors.ink)
                                                }
                                            }
                                        }
                                    }
                                    if (selected) {
                                        SondyIcon(SondyIconName.Check, size = 17.dp, tint = colors.accent)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Select Chapters Sheet (clean commercial flow — no parse/synth mode complexity)
        if (showMakeSheet) {
            SelectChaptersBottomSheet(
                chapters = item.chapters,
                onDismiss = { showMakeSheet = false },
                onConfirm = { selectedIds ->
                    showMakeSheet = false
                    onStartChapters(item.book.bookId, selectedIds)
                },
            )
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
                    if (!isRunning) {
                        SondyRow(
                            title = "选择章节制作",
                            icon = SondyIconName.Layers,
                            subtitle = "批量制作或重新制作指定章节",
                            onClick = {
                                showMoreSheet = false
                                showMakeSheet = true
                            },
                        )
                    }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectChaptersBottomSheet(
    chapters: List<ChapterEntity>,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val undoneChapters = remember(chapters) { chapters.filter { it.state != "DONE" } }
    val nextBatch = remember(undoneChapters) { undoneChapters.take(5) }
    var pickMode by remember(chapters) {
        mutableStateOf(if (undoneChapters.isEmpty()) ChapterPickMode.CUSTOM else ChapterPickMode.NEXT_BATCH)
    }
    var customSelectedIds by remember(chapters) {
        mutableStateOf(nextBatch.map { it.chapterId }.toSet())
    }

    val resolvedChapters = remember(pickMode, chapters, undoneChapters, nextBatch, customSelectedIds) {
        when (pickMode) {
            ChapterPickMode.NEXT_BATCH -> nextBatch
            ChapterPickMode.ALL_PENDING -> undoneChapters
            ChapterPickMode.CUSTOM -> chapters.filter { it.chapterId in customSelectedIds }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface2,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "选择制作章节",
                fontFamily = type.serifFamily,
                fontSize = 21.sp,
                color = colors.ink,
            )

            // Restrained 3-way segmented pill selector
            Surface(
                shape = CircleShape,
                color = colors.paper2,
                border = BorderStroke(1.dp, colors.line),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp),
            ) {
                Row(modifier = Modifier.fillMaxSize().padding(3.dp)) {
                    ChapterPickMode.entries.forEach { mode ->
                        val selected = pickMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(if (selected) colors.ink else Color.Transparent)
                                .clickable { pickMode = mode },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = mode.label,
                                fontSize = 12.5.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) colors.paper else colors.ink2,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            if (pickMode != ChapterPickMode.CUSTOM) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.line),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (resolvedChapters.isEmpty()) {
                            Text(
                                text = "全部章节均已制作完成",
                                style = type.sub.copy(fontWeight = FontWeight.Medium),
                                color = colors.ink,
                            )
                            Text(
                                text = "如需重新制作，请切换至「自选章节」勾选指定章节。",
                                style = type.caption,
                                color = colors.ink3,
                            )
                        } else {
                            val first = resolvedChapters.first()
                            val last = resolvedChapters.last()
                            val rangeTitle = if (first.chapterId == last.chapterId) {
                                "第 ${first.orderIndex} 章 · ${first.title}"
                            } else {
                                "第 ${first.orderIndex} 章 — 第 ${last.orderIndex} 章"
                            }
                            val charSum = resolvedChapters.sumOf { it.charCount }
                            Text(
                                text = rangeTitle,
                                style = type.sub.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "共 ${resolvedChapters.size} 章 · 约 ${formatCharCount(charSum)}",
                                style = type.caption,
                                color = colors.ink2,
                            )
                            Text(
                                text = "自动完成角色分配与语音合成，已完成的章节不会重复消耗额度。",
                                style = type.caption,
                                color = colors.ink3,
                            )
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "已选 ${customSelectedIds.size} 章",
                            style = type.caption.copy(fontWeight = FontWeight.Medium),
                            color = colors.ink2,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text(
                                text = "选未完成",
                                style = type.caption.copy(fontWeight = FontWeight.Medium),
                                color = colors.accent,
                                modifier = Modifier.clickable {
                                    customSelectedIds = undoneChapters.map { it.chapterId }.toSet()
                                },
                            )
                            Text(
                                text = if (customSelectedIds.size == chapters.size) "清空" else "全选",
                                style = type.caption,
                                color = colors.ink3,
                                modifier = Modifier.clickable {
                                    customSelectedIds = if (customSelectedIds.size == chapters.size) {
                                        emptySet()
                                    } else {
                                        chapters.map { it.chapterId }.toSet()
                                    }
                                },
                            )
                        }
                    }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp),
                    ) {
                        items(chapters, key = { it.chapterId }) { ch ->
                            val checked = ch.chapterId in customSelectedIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        customSelectedIds = if (checked) {
                                            customSelectedIds - ch.chapterId
                                        } else {
                                            customSelectedIds + ch.chapterId
                                        }
                                    }
                                    .padding(vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (checked) colors.ink else Color.Transparent)
                                        .border(1.5.dp, if (checked) colors.ink else colors.line2, RoundedCornerShape(6.dp)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (checked) SondyIcon(SondyIconName.Check, size = 12.dp, tint = colors.paper)
                                }
                                Text(
                                    text = ch.orderIndex.toString().padStart(2, '0'),
                                    style = type.mono,
                                    color = colors.ink4,
                                )
                                Text(
                                    text = ch.title,
                                    style = type.body,
                                    color = colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (ch.state == "DONE") {
                                    Text("已完成", style = type.caption, color = colors.ink4)
                                }
                            }
                            HorizontalDivider(color = colors.line)
                        }
                    }
                }
            }

            SondyButton(
                text = if (resolvedChapters.isEmpty()) "请选择章节" else "开始制作 · ${resolvedChapters.size} 章",
                style = ButtonStyle.PRIMARY,
                enabled = resolvedChapters.isNotEmpty(),
                onClick = { onConfirm(resolvedChapters.map { it.chapterId }) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun ChapterListRow(
    chapter: ChapterEntity,
    artifact: ChapterArtifactEntity?,
    liveProgress: ChapterLiveProgress?,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onTapRow: () -> Unit,
    onOpenMenu: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val isActiveGenerating = liveProgress != null || chapter.state == "GENERATING"

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .clickable(onClick = onTapRow)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = chapter.orderIndex.toString().padStart(2, '0'),
                style = type.mono,
                color = if (isCurrent) colors.accent else colors.ink4,
                modifier = Modifier.width(26.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = chapter.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (isCurrent) colors.accent else colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val (subText, subColor) = when {
                    liveProgress != null -> liveProgress.stageLabel to colors.accent
                    chapter.state == "GENERATING" -> "正在准备音频 · ${chapter.progressPercent}%" to colors.accent
                    chapter.state == "DONE" -> {
                        val dur = formatDurationMs(chapter.durationMs)
                        val label = if (isPlaying) "$dur · 正在播放" else "$dur · 点击收听"
                        label to (if (isCurrent) colors.accent else colors.ink3)
                    }
                    chapter.state == "FAILED" ->
                        (chapter.errorMessage?.take(36) ?: "准备中断，点击重试") to colors.danger
                    else -> "${formatCharCount(chapter.charCount)} · 点击制作并收听" to colors.ink4
                }
                Text(
                    text = subText,
                    style = type.caption,
                    color = subColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            when {
                isActiveGenerating -> {
                    CircularProgressIndicator(
                        color = colors.accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp),
                    )
                }
                chapter.state == "DONE" -> {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(if (isCurrent) colors.accentSoft else colors.paper2),
                        contentAlignment = Alignment.Center,
                    ) {
                        SondyIcon(
                            name = if (isPlaying) SondyIconName.Pause else SondyIconName.Play,
                            size = 13.dp,
                            tint = if (isCurrent) colors.accent else colors.ink2,
                        )
                    }
                }
                chapter.state == "FAILED" -> {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(colors.dangerSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        SondyIcon(SondyIconName.Refresh, size = 13.dp, tint = colors.danger)
                    }
                }
            }

            // Generous 40dp touch target for optional chapter actions (including Workbench)
            IconButton(
                onClick = onOpenMenu,
                modifier = Modifier.size(40.dp),
            ) {
                SondyIcon(
                    name = SondyIconName.More,
                    size = 16.dp,
                    tint = colors.ink4,
                )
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
                        value = tts?.name ?: "千问语音",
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

            val usingCustomModels = (llm?.isBuiltin == false) && (tts?.isBuiltin == false)
            if (!uiState.builtinGenerationEnabled && !usingCustomModels && !BuildConfig.ENABLE_DEBUG_TOOLS) {
                item {
                    Surface(shape = RoundedCornerShape(16.dp), color = colors.paper2) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SondyIcon(SondyIconName.Info, size = 18.dp, tint = colors.ink2)
                            Text(
                                text = "内置音频服务暂未开启，确认后将先保存作品到书库；也可在设置中配置自定义引擎。",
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
