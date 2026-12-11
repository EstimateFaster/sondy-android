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
import sondy.fasite.bluebridge.engine.WorkbenchSegmentItem

private enum class SegmentFilter(val label: String) {
    ALL("全部"),
    DIALOGUE("对白"),
    NARRATION("旁白"),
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
    onGenerateChapter: () -> Unit,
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper),
    ) {
        SondyTopBar(
            title = workbench?.let { "第 ${it.chapterIndex} 章" } ?: "章节",
            onBack = onBack,
            trailing = {
                if (workbench != null && workbench.characters.isNotEmpty()) {
                    TextButton(onClick = onOpenRoles) {
                        Text("角色", color = colors.ink2, fontWeight = FontWeight.Medium)
                    }
                }
            },
        )

        if (loading && workbench == null) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    color = colors.accent,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(26.dp),
                )
            }
            return
        }

        if (workbench == null) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                SondyEmptyState(title = "章节未找到", body = "请返回作品页重新选择章节。") {
                    SondyButton(text = "返回", style = ButtonStyle.GHOST, onClick = onBack)
                }
            }
            return
        }

        val isParsed = workbench.parseStatus == "DONE" && workbench.segments.isNotEmpty()
        val paragraphs = remember(workbench.rawText) {
            workbench.rawText
                .split('\n')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
        }
        val filteredSegments = remember(workbench.segments, activeFilter) {
            val nonBlank = workbench.segments.filter { it.text.isNotBlank() }
            when (activeFilter) {
                SegmentFilter.ALL -> nonBlank
                SegmentFilter.DIALOGUE -> nonBlank.filter { it.kind == "dialogue" }
                SegmentFilter.NARRATION -> nonBlank.filter { it.kind == "narration" }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(
                start = SondyDimens.PagePad,
                end = SondyDimens.PagePad,
                top = 10.dp,
                bottom = if (hasMiniPlayer) 108.dp else 44.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 1. Borderless Editorial Chapter Header
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = workbench.chapterTitle,
                        fontFamily = type.serifFamily,
                        fontSize = 23.sp,
                        lineHeight = 31.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.ink,
                    )

                    val metaLine = if (!isParsed) {
                        "${formatCharCount(workbench.rawText.length)} · 原文"
                    } else {
                        val audioState = when {
                            liveProgress != null -> liveProgress.stageLabel
                            workbench.chapterAudioPath != null && !workbench.hasStaleAudio -> "音频已就绪"
                            workbench.hasStaleAudio -> "台词已调整"
                            workbench.synthesizedSegments > 0 -> "已录制 ${workbench.synthesizedSegments}/${workbench.totalSegments} 句"
                            else -> "待制作音频"
                        }
                        "${workbench.totalSegments} 句 · $audioState"
                    }
                    Text(
                        text = metaLine,
                        style = type.sub,
                        color = if (liveProgress != null) colors.accent else colors.ink3,
                    )

                    if (liveProgress != null) {
                        LinearProgressIndicator(
                            progress = { (liveProgress.percent / 100f).coerceIn(0.06f, 1f) },
                            color = colors.accent,
                            trackColor = colors.paper2,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(CircleShape),
                        )
                    } else {
                        // Single unified commercial action row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            when {
                                workbench.chapterAudioPath != null && !workbench.hasStaleAudio -> {
                                    SondyButton(
                                        text = "播放本章",
                                        icon = SondyIconName.Play,
                                        style = ButtonStyle.PRIMARY,
                                        onClick = onPlayWholeChapter,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                workbench.hasStaleAudio -> {
                                    SondyButton(
                                        text = "更新本章音频",
                                        style = ButtonStyle.PRIMARY,
                                        enabled = !isTaskBusyForBook,
                                        onClick = onGenerateChapter,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (workbench.chapterAudioPath != null) {
                                        SondyButton(
                                            text = "播放旧版",
                                            style = ButtonStyle.SOFT,
                                            onClick = onPlayWholeChapter,
                                        )
                                    }
                                }
                                else -> {
                                    SondyButton(
                                        text = "制作本章",
                                        icon = SondyIconName.Headphones,
                                        style = ButtonStyle.PRIMARY,
                                        enabled = !isTaskBusyForBook,
                                        onClick = onGenerateChapter,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (isParsed && workbench.synthesizedSegments > 0) {
                                        SondyButton(
                                            text = "连播片段",
                                            icon = SondyIconName.Play,
                                            style = ButtonStyle.SOFT,
                                            onClick = onPlayAllCachedSegments,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(2.dp))
                    HorizontalDivider(color = colors.line)
                }
            }

            // 2. Understated Error Notice (only when interrupted)
            if (!workbench.chapterError.isNullOrBlank()) {
                item {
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
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .fillMaxHeight()
                                    .background(colors.danger),
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    text = "制作中断",
                                    style = type.caption.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.danger,
                                )
                                Text(
                                    text = workbench.chapterError,
                                    style = type.caption,
                                    color = colors.ink2,
                                )
                            }
                        }
                    }
                }
            }

            // 3A. Unparsed State: Serene Print-Book Original Text Preview (Sanitized)
            if (!isParsed) {
                if (paragraphs.isEmpty()) {
                    item {
                        Text(
                            text = "本章暂无正文内容",
                            style = type.sub,
                            color = colors.ink3,
                            modifier = Modifier.padding(vertical = 24.dp),
                        )
                    }
                } else {
                    items(paragraphs.size) { index ->
                        Text(
                            text = paragraphs[index],
                            fontSize = 16.sp,
                            lineHeight = 29.sp,
                            letterSpacing = 0.2.sp,
                            color = colors.ink2,
                        )
                    }
                }
            } else {
                // 3B. Parsed State: Restrained Editorial Script Reader
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SegmentFilter.entries.forEach { f ->
                                val selected = activeFilter == f
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .clickable { activeFilter = f }
                                        .padding(vertical = 4.dp),
                                ) {
                                    Text(
                                        text = f.label,
                                        fontSize = 13.5.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (selected) colors.ink else colors.ink3,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Box(
                                        modifier = Modifier
                                            .width(16.dp)
                                            .height(2.dp)
                                            .clip(CircleShape)
                                            .background(if (selected) colors.ink else Color.Transparent),
                                    )
                                }
                            }
                        }
                        Text(
                            text = "轻触句子试听",
                            style = type.caption,
                            color = colors.ink4,
                        )
                    }
                }

                items(filteredSegments, key = { it.segmentId }) { seg ->
                    val segPlayKey = "seg::${workbench.chapterId}::${seg.segmentId}"
                    val isPlayingThis = auditionVoiceId == segPlayKey
                    val isAuditionLoading = auditioningSegmentId == seg.segmentId
                    EditorialScriptRow(
                        seg = seg,
                        isPlaying = isPlayingThis,
                        isLoadingAudio = isAuditionLoading,
                        busy = isTaskBusyForBook,
                        onPlayOrAudition = { onAuditionSegment(seg.segmentId, false) },
                        onEdit = { editingSegment = seg },
                    )
                }
            }
        }
    }

    // Sleek Segment Edit Bottom Sheet (Speaker / Emotion / Text / Re-record)
    val targetEdit = editingSegment
    if (targetEdit != null && workbench != null) {
        SegmentEditBottomSheet(
            segment = targetEdit,
            workbench = workbench,
            busy = isTaskBusyForBook,
            onDismiss = { editingSegment = null },
            onSave = { spk, emo, txt ->
                onSaveSegmentEdit(targetEdit.segmentId, spk, emo, txt)
                editingSegment = null
            },
            onCreateCharacter = { name, cat, emo ->
                onAddCharacterAndAssign(targetEdit.segmentId, name, cat, emo)
                editingSegment = null
            },
            onRegenSegment = {
                editingSegment = null
                onAuditionSegment(targetEdit.segmentId, true)
            },
        )
    }
}

@Composable
private fun EditorialScriptRow(
    seg: WorkbenchSegmentItem,
    isPlaying: Boolean,
    isLoadingAudio: Boolean,
    busy: Boolean,
    onPlayOrAudition: () -> Unit,
    onEdit: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val isDialogue = seg.kind == "dialogue"
    val showEmotionTag = !seg.emotion.equals("neutral", ignoreCase = true)
    val barColor = when {
        isPlaying || isLoadingAudio -> colors.accent
        isDialogue -> colors.accent.copy(alpha = 0.42f)
        else -> Color.Transparent
    }

    Column {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (isPlaying || isLoadingAudio) colors.accentSoft.copy(alpha = 0.7f) else Color.Transparent)
                .clickable(enabled = !isLoadingAudio, onClick = onPlayOrAudition),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .padding(vertical = 12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(2.5.dp)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(barColor),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 12.dp, end = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    // Quiet metadata row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = seg.speakerName,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDialogue) colors.accent else colors.ink3,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (seg.voiceLabel.isNotBlank()) {
                            Text(
                                text = "· ${seg.voiceLabel}",
                                style = type.caption,
                                color = colors.ink4,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                        if (showEmotionTag) {
                            Surface(
                                shape = CircleShape,
                                color = colors.accentSoft,
                            ) {
                                Text(
                                    text = emotionLabelCn(seg.emotion),
                                    fontSize = 10.5.sp,
                                    color = colors.accent,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        when {
                            isLoadingAudio -> {
                                CircularProgressIndicator(
                                    color = colors.accent,
                                    strokeWidth = 1.8.dp,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                            isPlaying -> {
                                SondyIcon(SondyIconName.Pause, size = 13.dp, tint = colors.accent)
                            }
                            seg.hasAudio -> {
                                SondyIcon(SondyIconName.Volume, size = 13.dp, tint = colors.ink4)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .clickable(enabled = !busy, onClick = onEdit),
                            contentAlignment = Alignment.Center,
                        ) {
                            SondyIcon(
                                SondyIconName.More,
                                size = 15.dp,
                                tint = if (busy) colors.ink4.copy(alpha = 0.4f) else colors.ink4,
                            )
                        }
                    }

                    // Editorial sentence body
                    Text(
                        text = seg.text,
                        fontSize = 15.5.sp,
                        lineHeight = 26.sp,
                        color = colors.ink,
                    )
                }
            }
        }
        HorizontalDivider(color = colors.line)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SegmentEditBottomSheet(
    segment: WorkbenchSegmentItem,
    workbench: ChapterWorkbenchData,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (speakerId: String, emotion: String, newText: String?) -> Unit,
    onCreateCharacter: (name: String, voiceCategory: String, emotion: String) -> Unit,
    onRegenSegment: () -> Unit,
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
                .padding(horizontal = 22.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "调整台词",
                    fontFamily = type.serifFamily,
                    fontSize = 21.sp,
                    color = colors.ink,
                )
                Text(
                    text = "#${segment.seqIndex + 1}",
                    style = type.mono,
                    color = colors.ink4,
                )
            }

            // Speaker chips
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("说话人", style = type.caption, color = colors.ink3, fontWeight = FontWeight.Medium)
                    Text(
                        text = if (addingNewChar) "选择已有角色" else "+ 新建角色",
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
                            color = if (narrSelected) colors.ink else colors.surface,
                            border = BorderStroke(1.dp, if (narrSelected) colors.ink else colors.line),
                        ) {
                            Text(
                                text = "旁白",
                                fontSize = 13.sp,
                                color = if (narrSelected) colors.paper else colors.ink,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            )
                        }
                        workbench.characters.forEach { ch ->
                            val isSel = selectedSpeakerId == ch.stableId
                            Surface(
                                onClick = { selectedSpeakerId = ch.stableId },
                                shape = CircleShape,
                                color = if (isSel) colors.ink else colors.surface,
                                border = BorderStroke(1.dp, if (isSel) colors.ink else colors.line),
                            ) {
                                Text(
                                    text = ch.canonicalName,
                                    fontSize = 13.sp,
                                    color = if (isSel) colors.paper else colors.ink,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = newCharName,
                        onValueChange = { newCharName = it.take(20) },
                        label = { Text("角色名称") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text("默认音色类型", style = type.caption, color = colors.ink3)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        VoicePool.activeSpecs().filter { it.category != VoicePool.NARRATOR_CATEGORY }.take(24).forEach { spec ->
                            val isSel = newCharCategory == spec.category
                            Surface(
                                onClick = { newCharCategory = spec.category },
                                shape = CircleShape,
                                color = if (isSel) colors.ink else colors.surface,
                                border = BorderStroke(1.dp, if (isSel) colors.ink else colors.line),
                            ) {
                                Text(
                                    text = spec.label.substringBefore("·").trim(),
                                    fontSize = 12.sp,
                                    color = if (isSel) colors.paper else colors.ink2,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Emotion chips
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("语气情绪", style = type.caption, color = colors.ink3, fontWeight = FontWeight.Medium)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Emotion.entries.forEach { emo ->
                        val isSel = selectedEmotion.equals(emo.wireName, ignoreCase = true)
                        Surface(
                            onClick = { selectedEmotion = emo.wireName },
                            shape = CircleShape,
                            color = if (isSel) colors.ink else colors.surface,
                            border = BorderStroke(1.dp, if (isSel) colors.ink else colors.line),
                        ) {
                            Text(
                                text = emotionLabelCn(emo.wireName),
                                fontSize = 12.5.sp,
                                color = if (isSel) colors.paper else colors.ink2,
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

            // Quiet single-line re-record option when audio already exists
            if (segment.hasAudio && !addingNewChar) {
                Column {
                    HorizontalDivider(color = colors.line)
                    SondyRow(
                        title = "重新录制此句",
                        icon = SondyIconName.Refresh,
                        subtitle = "重新生成此句试听音频",
                        enabled = !busy,
                        onClick = onRegenSegment,
                    )
                    HorizontalDivider(color = colors.line)
                }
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
                    text = if (addingNewChar) "新建并保存" else "保存",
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
