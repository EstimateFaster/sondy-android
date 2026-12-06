package sondy.fasite.bluebridge.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import sondy.fasite.bluebridge.coreengine.Emotion
import sondy.fasite.bluebridge.coreengine.VoicePool
import sondy.fasite.bluebridge.designsystem.*
import sondy.fasite.bluebridge.engine.ChapterLiveProgress
import sondy.fasite.bluebridge.engine.ChapterWorkbenchData
import sondy.fasite.bluebridge.engine.GenerationRunMode
import sondy.fasite.bluebridge.engine.WorkbenchSegmentItem

private enum class SegmentFilter(val label: String) {
    ALL("全部"),
    DIALOGUE("对白"),
    NARRATION("旁白"),
    SYNTHESIZED("已合成"),
}

private fun emotionLabelCn(wire: String): String = when (wire.lowercase()) {
    "neutral" -> "平静"
    "happy" -> "愉悦"
    "sad" -> "悲伤"
    "angry" -> "愤怒"
    "anxious", "fearful" -> "焦虑"
    "excited" -> "激动"
    "surprised" -> "惊讶"
    "soft_tone", "soft tone" -> "轻柔"
    "serious" -> "严肃"
    "calm" -> "沉稳"
    "whispering", "whisper" -> "低语"
    else -> wire
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChapterWorkbenchScreen(
    workbench: ChapterWorkbenchData?,
    loading: Boolean,
    liveProgress: ChapterLiveProgress?,
    auditionVoiceId: String?,
    auditioningSegmentId: String?,
    isTaskBusyForBook: Boolean,
    hasMiniPlayer: Boolean,
    onBack: () -> Unit,
    onParseChapter: (force: Boolean) -> Unit,
    onRenderChapter: () -> Unit,
    onFullGenerateChapter: () -> Unit,
    onPlayWholeChapter: () -> Unit,
    onPlayAllCachedSegments: () -> Unit,
    onAuditionSegment: (segmentId: String, forceRegen: Boolean) -> Unit,
    onSaveSegmentEdit: (segmentId: String, speakerId: String, emotion: String, newText: String?) -> Unit,
    onAddCharacterAndAssign: (segmentId: String, name: String, voiceCategory: String, emotion: String) -> Unit,
    onOpenRoles: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    var activeFilter by remember { mutableStateOf(SegmentFilter.ALL) }
    var editingSegment by remember { mutableStateOf<WorkbenchSegmentItem?>(null) }
    var showReparseConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper),
    ) {
        SondyTopBar(
            title = workbench?.let { "第 ${it.chapterIndex} 章剧本" } ?: "章节工作台",
            onBack = onBack,
            trailing = {
                if (workbench != null) {
                    TextButton(onClick = onOpenRoles) {
                        Text("角色音色", color = colors.accent, fontWeight = FontWeight.Medium)
                    }
                }
            },
        )

        if (loading && workbench == null) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(color = colors.accent, strokeWidth = 2.5.dp, modifier = Modifier.size(30.dp))
                    Text("正在加载章节工作台…", style = type.sub, color = colors.ink3)
                }
            }
            return
        }

        if (workbench == null) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                SondyEmptyState(title = "章节未找到", body = "请返回书籍详情重新选择章节。") {
                    SondyButton(text = "返回", style = ButtonStyle.GHOST, onClick = onBack)
                }
            }
            return
        }

        val isParsed = workbench.parseStatus == "DONE" && workbench.segments.isNotEmpty()
        val filteredSegments = remember(workbench.segments, activeFilter) {
            when (activeFilter) {
                SegmentFilter.ALL -> workbench.segments
                SegmentFilter.DIALOGUE -> workbench.segments.filter { it.kind == "dialogue" }
                SegmentFilter.NARRATION -> workbench.segments.filter { it.kind == "narration" }
                SegmentFilter.SYNTHESIZED -> workbench.segments.filter { it.hasAudio }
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Header & Dual Status Card
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.line),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = workbench.chapterTitle,
                            fontFamily = type.serifFamily,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.ink,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                        ) {
                            val (pText, pTone) = when {
                                liveProgress?.isCompiling == true -> "剧本解析中" to BadgeTone.ACCENT
                                isParsed -> "剧本已分配 · ${workbench.totalSegments} 句" to BadgeTone.OK
                                workbench.parseStatus == "FAILED" -> "剧本解析失败" to BadgeTone.DANGER
                                else -> "剧本未分配" to BadgeTone.OUTLINE
                            }
                            SondyBadge(text = pText, tone = pTone)

                            val (aText, aTone) = when {
                                liveProgress?.isSynthesizing == true || liveProgress?.isMerging == true ->
                                    (liveProgress.stageLabel) to BadgeTone.ACCENT
                                workbench.chapterAudioPath != null && !workbench.hasStaleAudio ->
                                    "成品已就绪" to BadgeTone.OK
                                workbench.hasStaleAudio ->
                                    "剧本已改动 · 待重拼" to BadgeTone.OCHRE
                                workbench.synthesizedSegments > 0 ->
                                    "已合成 ${workbench.synthesizedSegments}/${workbench.totalSegments} 句" to BadgeTone.ACCENT
                                workbench.audioStatus == "FAILED" || workbench.chapterState == "FAILED" ->
                                    "音频失败" to BadgeTone.DANGER
                                else -> "未合成音频" to BadgeTone.OUTLINE
                            }
                            SondyBadge(text = aText, tone = aTone)
                        }

                        if (liveProgress != null) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = liveProgress.stageLabel,
                                    style = type.caption,
                                    color = colors.accent,
                                    fontWeight = FontWeight.Medium,
                                )
                                LinearProgressIndicator(
                                    progress = { (liveProgress.percent / 100f).coerceIn(0.05f, 1f) },
                                    color = colors.accent,
                                    trackColor = colors.accentSoft,
                                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                                )
                            }
                        }

                        // Action Buttons Row
                        if (!isParsed) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                SondyButton(
                                    text = "仅解析本章剧本",
                                    icon = SondyIconName.ListIcon,
                                    style = ButtonStyle.PRIMARY,
                                    enabled = !isTaskBusyForBook,
                                    onClick = { onParseChapter(false) },
                                    modifier = Modifier.weight(1f),
                                )
                                SondyButton(
                                    text = "解析并生成",
                                    icon = SondyIconName.Layers,
                                    style = ButtonStyle.ACCENT,
                                    enabled = !isTaskBusyForBook,
                                    onClick = onFullGenerateChapter,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (workbench.chapterAudioPath != null && !workbench.hasStaleAudio) {
                                        SondyButton(
                                            text = "播放本章成品",
                                            icon = SondyIconName.Headphones,
                                            style = ButtonStyle.PRIMARY,
                                            onClick = onPlayWholeChapter,
                                            modifier = Modifier.weight(1f),
                                        )
                                    } else {
                                        SondyButton(
                                            text = if (workbench.hasStaleAudio) "重新合成音频" else "生成本章音频",
                                            icon = SondyIconName.Volume,
                                            style = ButtonStyle.ACCENT,
                                            enabled = !isTaskBusyForBook,
                                            onClick = onRenderChapter,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    if (workbench.synthesizedSegments > 0) {
                                        SondyButton(
                                            text = "连播已合成",
                                            icon = SondyIconName.Play,
                                            style = ButtonStyle.SOFT,
                                            onClick = onPlayAllCachedSegments,
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (workbench.chapterAudioPath != null && workbench.hasStaleAudio) {
                                        SondyButton(
                                            text = "播放旧成品",
                                            icon = SondyIconName.Headphones,
                                            style = ButtonStyle.GHOST,
                                            onClick = onPlayWholeChapter,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    SondyButton(
                                        text = "重新解析剧本",
                                        icon = SondyIconName.Refresh,
                                        style = ButtonStyle.GHOST,
                                        enabled = !isTaskBusyForBook,
                                        onClick = { showReparseConfirm = true },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. Real Diagnostic Error Banner (never silent)
            if (!workbench.chapterError.isNullOrBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.dangerSoft,
                        border = BorderStroke(1.dp, colors.danger.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "最近一次处理中断原因",
                                style = type.caption,
                                color = colors.danger,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = workbench.chapterError,
                                style = type.sub,
                                color = colors.ink,
                            )
                        }
                    }
                }
            }

            // 3A. Unparsed State: Original Chapter Text Preview (原文预览)
            if (!isParsed) {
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
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("原文预览", style = type.head, color = colors.ink)
                                Text(
                                    text = "${workbench.rawText.length} 字 · 尚未分配台词",
                                    style = type.caption,
                                    color = colors.ink3,
                                )
                            }
                            HorizontalDivider(color = colors.line)
                            Text(
                                text = workbench.rawText.ifBlank { "（本章暂无文本内容）" },
                                fontSize = 15.sp,
                                lineHeight = 27.sp,
                                color = colors.ink2,
                            )
                        }
                    }
                }
            } else {
                // 3B. Parsed State: Filter Chips + Transparent Script Segments with Per-Sentence Audition!
                item {
                    val dialogueCount = workbench.segments.count { it.kind == "dialogue" }
                    val narrCount = workbench.segments.size - dialogueCount
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SegmentFilter.entries.forEach { f ->
                            val count = when (f) {
                                SegmentFilter.ALL -> workbench.segments.size
                                SegmentFilter.DIALOGUE -> dialogueCount
                                SegmentFilter.NARRATION -> narrCount
                                SegmentFilter.SYNTHESIZED -> workbench.synthesizedSegments
                            }
                            val selected = activeFilter == f
                            Surface(
                                onClick = { activeFilter = f },
                                shape = CircleShape,
                                color = if (selected) colors.accent else colors.surface,
                                border = BorderStroke(1.dp, if (selected) colors.accent else colors.line),
                            ) {
                                Text(
                                    text = "${f.label} $count",
                                    fontSize = 12.5.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) Color.White else colors.ink2,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }

                items(filteredSegments, key = { it.segmentId }) { seg ->
                    val segPlayKey = "seg::${workbench.chapterId}::${seg.segmentId}"
                    val isPlayingThis = auditionVoiceId == segPlayKey
                    val isAuditionLoading = auditioningSegmentId == seg.segmentId
                    ScriptSegmentCard(
                        seg = seg,
                        isPlaying = isPlayingThis,
                        isLoadingAudio = isAuditionLoading,
                        busy = isTaskBusyForBook,
                        onPlayOrAudition = { onAuditionSegment(seg.segmentId, false) },
                        onRegenSegment = { onAuditionSegment(seg.segmentId, true) },
                        onEdit = { editingSegment = seg },
                    )
                }
            }
        }
    }

    // Inline Segment Assignment Editor Sheet (Speaker / Emotion / Text / New Character)
    val targetEdit = editingSegment
    if (targetEdit != null && workbench != null) {
        SegmentEditBottomSheet(
            segment = targetEdit,
            workbench = workbench,
            onDismiss = { editingSegment = null },
            onSave = { spk, emo, txt ->
                onSaveSegmentEdit(targetEdit.segmentId, spk, emo, txt)
                editingSegment = null
            },
            onCreateCharacter = { name, cat, emo ->
                onAddCharacterAndAssign(targetEdit.segmentId, name, cat, emo)
                editingSegment = null
            },
        )
    }

    if (showReparseConfirm) {
        AlertDialog(
            onDismissRequest = { showReparseConfirm = false },
            containerColor = colors.surface2,
            title = { Text("重新解析本章剧本？", fontFamily = type.serifFamily, fontSize = 20.sp, color = colors.ink) },
            text = {
                Text(
                    "将重新调用文本分析模型识别本章角色与台词，当前本章的手工分配会被覆盖。已缓存的同文本语音片段会自动复用。",
                    style = type.sub,
                    color = colors.ink2,
                )
            },
            dismissButton = {
                TextButton(onClick = { showReparseConfirm = false }) { Text("取消", color = colors.ink3) }
            },
            confirmButton = {
                TextButton(onClick = {
                    showReparseConfirm = false
                    onParseChapter(true)
                }) {
                    Text("确认重解析", color = colors.danger, fontWeight = FontWeight.SemiBold)
                }
            },
        )
    }
}

@Composable
private fun ScriptSegmentCard(
    seg: WorkbenchSegmentItem,
    isPlaying: Boolean,
    isLoadingAudio: Boolean,
    busy: Boolean,
    onPlayOrAudition: () -> Unit,
    onRegenSegment: () -> Unit,
    onEdit: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val isDialogue = seg.kind == "dialogue"
    val stripeColor = when {
        isPlaying -> colors.accent
        isDialogue -> colors.accent.copy(alpha = 0.72f)
        else -> colors.line2
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isPlaying) colors.accentSoft else colors.surface,
        border = BorderStroke(1.dp, if (isPlaying) colors.accent.copy(alpha = 0.55f) else colors.line),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(stripeColor),
            )
            Column(
                modifier = Modifier.weight(1f).padding(horizontal = 13.dp, vertical = 11.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Header: Speaker + Voice + Emotion + Sequence
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(if (isDialogue) colors.accentSoft else colors.surface2),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = seg.speakerName.take(1),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDialogue) colors.accent else colors.ink3,
                        )
                    }
                    Text(
                        text = seg.speakerName,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Surface(
                        shape = CircleShape,
                        color = if (seg.emotion == "neutral") colors.surface2 else colors.accentSoft,
                    ) {
                        Text(
                            text = emotionLabelCn(seg.emotion),
                            fontSize = 11.sp,
                            color = if (seg.emotion == "neutral") colors.ink3 else colors.accent,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                    Text(
                        text = seg.voiceLabel,
                        style = type.caption,
                        color = colors.ink3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "#${seg.seqIndex + 1}",
                        style = type.mono.copy(fontSize = 11.sp),
                        color = colors.ink4,
                    )
                }

                // Sentence text
                Text(
                    text = seg.text,
                    fontSize = 14.5.sp,
                    lineHeight = 23.sp,
                    color = colors.ink,
                )

                // Footer actions: Audition/Play, Edit Assignment, Regen single sentence
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        onClick = { if (!isLoadingAudio) onPlayOrAudition() },
                        shape = CircleShape,
                        color = when {
                            isPlaying -> colors.accent
                            seg.hasAudio -> colors.accentSoft
                            else -> colors.surface2
                        },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            if (isLoadingAudio) {
                                CircularProgressIndicator(
                                    color = colors.accent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(12.dp),
                                )
                                Text("合成中…", fontSize = 12.sp, color = colors.accent)
                            } else {
                                SondyIcon(
                                    name = if (isPlaying) SondyIconName.Pause else SondyIconName.Play,
                                    size = 12.dp,
                                    tint = if (isPlaying) Color.White else if (seg.hasAudio) colors.accent else colors.ink2,
                                )
                                Text(
                                    text = when {
                                        isPlaying -> "暂停"
                                        seg.hasAudio -> "试听"
                                        else -> "合成试听"
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isPlaying) Color.White else if (seg.hasAudio) colors.accent else colors.ink2,
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = { if (!busy) onEdit() },
                        shape = CircleShape,
                        color = colors.surface2,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            SondyIcon(SondyIconName.Edit, size = 12.dp, tint = colors.ink2)
                            Text("分配", fontSize = 12.sp, color = colors.ink2)
                        }
                    }

                    if (seg.hasAudio) {
                        Surface(
                            onClick = { if (!busy && !isLoadingAudio) onRegenSegment() },
                            shape = CircleShape,
                            color = colors.surface2,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                SondyIcon(SondyIconName.Refresh, size = 12.dp, tint = colors.ink3)
                                Text("重合成", fontSize = 11.5.sp, color = colors.ink3)
                            }
                        }
                    }

                    Spacer(Modifier.weight(1f))
                    if (seg.hasAudio) {
                        Text("已缓存", fontSize = 11.sp, color = colors.ok)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SegmentEditBottomSheet(
    segment: WorkbenchSegmentItem,
    workbench: ChapterWorkbenchData,
    onDismiss: () -> Unit,
    onSave: (speakerId: String, emotion: String, newText: String?) -> Unit,
    onCreateCharacter: (name: String, voiceCategory: String, emotion: String) -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    var selectedSpeakerId by remember(segment.segmentId) { mutableStateOf(segment.speakerId) }
    var selectedEmotion by remember(segment.segmentId) { mutableStateOf(segment.emotion) }
    var editedText by remember(segment.segmentId) { mutableStateOf(segment.text) }
    var addingNewChar by remember { mutableStateOf(false) }
    var newCharName by remember { mutableStateOf("") }
    var newCharCategory by remember { mutableStateOf("female_lead_gentle") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface2,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "台词分配 · 第 #${segment.seqIndex + 1} 句",
                fontFamily = type.serifFamily,
                fontSize = 20.sp,
                color = colors.ink,
            )

            // Speaker selection chips
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("说话人", style = type.caption, color = colors.ink3, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = if (addingNewChar) "返回已有角色" else "+ 新建角色",
                        style = type.caption,
                        color = colors.accent,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.clickable { addingNewChar = !addingNewChar },
                    )
                }

                if (!addingNewChar) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val narrSelected = selectedSpeakerId == "narr"
                        Surface(
                            onClick = { selectedSpeakerId = "narr" },
                            shape = CircleShape,
                            color = if (narrSelected) colors.accent else colors.surface,
                            border = BorderStroke(1.dp, if (narrSelected) colors.accent else colors.line),
                        ) {
                            Text(
                                text = "旁白",
                                fontSize = 13.sp,
                                color = if (narrSelected) Color.White else colors.ink,
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                            )
                        }
                        workbench.characters.forEach { ch ->
                            val isSel = selectedSpeakerId == ch.stableId
                            Surface(
                                onClick = { selectedSpeakerId = ch.stableId },
                                shape = CircleShape,
                                color = if (isSel) colors.accent else colors.surface,
                                border = BorderStroke(1.dp, if (isSel) colors.accent else colors.line),
                            ) {
                                Text(
                                    text = ch.canonicalName,
                                    fontSize = 13.sp,
                                    color = if (isSel) Color.White else colors.ink,
                                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = newCharName,
                        onValueChange = { newCharName = it.take(20) },
                        label = { Text("新角色名称") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text("选择角色默认音色类型", style = type.caption, color = colors.ink3)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        VoicePool.CHARACTER_CATEGORIES.take(18).forEach { spec ->
                            val isSel = newCharCategory == spec.category
                            Surface(
                                onClick = { newCharCategory = spec.category },
                                shape = CircleShape,
                                color = if (isSel) colors.accent else colors.surface,
                                border = BorderStroke(1.dp, if (isSel) colors.accent else colors.line),
                            ) {
                                Text(
                                    text = spec.label.substringBefore("·").trim(),
                                    fontSize = 12.sp,
                                    color = if (isSel) Color.White else colors.ink2,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Emotion selection chips
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("语气情绪", style = type.caption, color = colors.ink3, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Emotion.entries.forEach { emo ->
                        val isSel = selectedEmotion.equals(emo.wireName, ignoreCase = true)
                        Surface(
                            onClick = { selectedEmotion = emo.wireName },
                            shape = CircleShape,
                            color = if (isSel) colors.accent else colors.surface,
                            border = BorderStroke(1.dp, if (isSel) colors.accent else colors.line),
                        ) {
                            Text(
                                text = emotionLabelCn(emo.wireName),
                                fontSize = 12.5.sp,
                                color = if (isSel) Color.White else colors.ink2,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }

            // Editable render text
            AnimatedVisibility(visible = !addingNewChar) {
                OutlinedTextField(
                    value = editedText,
                    onValueChange = { editedText = it },
                    label = { Text("朗读文本") },
                    minLines = 2,
                    maxLines = 5,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SondyButton(
                    text = "取消",
                    style = ButtonStyle.GHOST,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                SondyButton(
                    text = if (addingNewChar) "新建并分配" else "保存分配",
                    icon = SondyIconName.Check,
                    style = ButtonStyle.PRIMARY,
                    enabled = if (addingNewChar) newCharName.trim().isNotEmpty() else editedText.trim().isNotEmpty(),
                    onClick = {
                        if (addingNewChar) {
                            onCreateCharacter(newCharName.trim(), newCharCategory, selectedEmotion)
                        } else {
                            onSave(selectedSpeakerId, selectedEmotion, editedText.trim())
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}
