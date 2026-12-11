package sondy.fasite.bluebridge.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import sondy.fasite.bluebridge.BookWithChapters
import sondy.fasite.bluebridge.SondyUiState
import sondy.fasite.bluebridge.coreengine.SondyVoicePack
import sondy.fasite.bluebridge.coreengine.VoicePackEntry
import sondy.fasite.bluebridge.coreengine.VoicePerformanceParams
import sondy.fasite.bluebridge.data.db.ModelProfileEntity
import sondy.fasite.bluebridge.data.db.RoleBindingEntity
import sondy.fasite.bluebridge.designsystem.*
import sondy.fasite.bluebridge.network.CustomModelKind
import sondy.fasite.bluebridge.network.ModelProviderPreset
import sondy.fasite.bluebridge.network.ModelProviderPresets
import sondy.fasite.bluebridge.network.ModelTestResult

/**
 * Level 1 Voice Catalog Screen.
 * Shows the currently active Voice Pack with clean filtering & 1-tap audition;
 * pack creation, editing, import, export & sharing live neatly in Level 2 (VoicePacksScreen).
 */
@Composable
fun VoicesScreen(
    activePack: SondyVoicePack,
    allPackCount: Int,
    selectedTtsAdapter: String?,
    auditionVoiceId: String?,
    auditioningCustomVoiceId: String?,
    onBack: () -> Unit,
    onToggleAudition: (VoicePackEntry) -> Unit,
    onOpenVoicePacks: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val filterLabels = listOf("全部", "旁白", "男声", "女声", "少年", "老年", "反派", "特色")
    var selectedFilter by remember { mutableStateOf("全部") }

    val voices = activePack.voices
    val filtered = remember(voices, selectedFilter) {
        if (selectedFilter == "全部") {
            voices
        } else {
            voices.filter { v ->
                v.tags.any { it.contains(selectedFilter) } ||
                    v.name.contains(selectedFilter) ||
                    (selectedFilter == "旁白" && v.narratorEligible) ||
                    (selectedFilter == "男声" && v.gender == "male") ||
                    (selectedFilter == "女声" && v.gender == "female") ||
                    (selectedFilter == "老年" && v.ageGroup == "老年")
            }
        }
    }
    val providerMismatch = !selectedTtsAdapter.isNullOrBlank() && !activePack.matchesAdapter(selectedTtsAdapter)

    Column(modifier = Modifier.fillMaxSize().background(colors.paper)) {
        SondyTopBar(
            title = "音色库",
            onBack = onBack,
            trailing = {
                TextButton(onClick = onOpenVoicePacks) {
                    Text(
                        text = "音色包 ($allPackCount)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.accent,
                    )
                }
            },
        )

        // Compact Active Voice Pack Strip
        Surface(
            onClick = onOpenVoicePacks,
            shape = RoundedCornerShape(16.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.line),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SondyDimens.PagePad, vertical = 4.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = activePack.name,
                            style = type.head.copy(fontSize = 14.5.sp),
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        SondyBadge(
                            text = providerDisplayLabel(activePack.provider),
                            tone = BadgeTone.MUTED,
                        )
                    }
                    Text(
                        text = "${activePack.voices.size} 款音色 · 点击切换、导入或编辑音色包",
                        style = type.caption,
                        color = colors.ink3,
                    )
                }
                SondyIcon(SondyIconName.Chevron, size = 16.dp, tint = colors.ink4)
            }
        }

        if (providerMismatch) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colors.warnSoft,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SondyDimens.PagePad, vertical = 4.dp),
            ) {
                Text(
                    text = "当前音色包适配「${providerDisplayLabel(activePack.provider)}」，与所选 TTS 引擎可能不匹配，可在「音色包」中切换。",
                    style = type.caption,
                    color = colors.warn,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }

        // Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = SondyDimens.PagePad, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            filterLabels.forEach { label ->
                val active = label == selectedFilter
                Surface(
                    onClick = { selectedFilter = label },
                    shape = CircleShape,
                    color = if (active) colors.ink else colors.surface,
                    border = if (active) null else BorderStroke(1.dp, colors.line),
                ) {
                    Text(
                        text = label,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (active) colors.paper else colors.ink2,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text("当前筛选条件下暂无音色。", style = type.sub, color = colors.ink3)
            }
            return
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = SondyDimens.PagePad, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(filtered, key = { "${activePack.id}_${it.id}" }) { voice ->
                val playing = auditionVoiceId == voice.id
                val synthesizing = auditioningCustomVoiceId == voice.id
                Surface(
                    onClick = { onToggleAudition(voice) },
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, if (playing) colors.accent else colors.line),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (playing) colors.accent else colors.paper2),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = voice.name.take(1),
                                fontFamily = type.serifFamily,
                                fontSize = 18.sp,
                                color = if (playing) colors.accentInk else colors.ink,
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = voice.name,
                                    style = type.head.copy(fontSize = 15.sp),
                                    color = colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (voice.narratorEligible) {
                                    SondyBadge("旁白", BadgeTone.ACCENT)
                                }
                            }
                            Text(
                                text = voice.tags.filterNot { it.contains('_') }.joinToString(" · ")
                                    .ifBlank { "${voice.ageGroup} · ${voice.providerVoiceId}" },
                                style = type.caption,
                                color = colors.ink3,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Surface(
                            onClick = { onToggleAudition(voice) },
                            shape = CircleShape,
                            color = if (playing) colors.accent else colors.paper2,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                when {
                                    synthesizing -> CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = colors.accent,
                                    )
                                    playing -> AudioEqualizerBars(color = colors.accentInk)
                                    else -> SondyIcon(SondyIconName.Play, size = 16.dp, tint = colors.ink)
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
 * Level 2 Voice Pack Manager Screen.
 * Supports switching active pack, importing `.sondyvoice`, creating new packs,
 * duplicating built-in packs for customization, exporting/sharing, and entering pack details.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoicePacksScreen(
    packs: List<SondyVoicePack>,
    activePackId: String,
    isBuiltinPack: (String) -> Boolean,
    onBack: () -> Unit,
    onSelectPack: (String) -> Unit,
    onOpenPackDetail: (String) -> Unit,
    onCreatePack: (String, String, String, String, List<String>) -> Unit,
    onDuplicatePack: (String, String) -> Unit,
    onDeletePack: (String) -> Unit,
    onImportVoicePack: () -> Unit,
    onExportVoicePack: (SondyVoicePack) -> Unit,
    onShareVoicePack: (SondyVoicePack) -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    var showCreateSheet by remember { mutableStateOf(false) }
    var deleteConfirmPack by remember { mutableStateOf<SondyVoicePack?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(colors.paper)) {
        SondyTopBar(
            title = "音色包管理",
            onBack = onBack,
            trailing = {
                IconButton(onClick = { showCreateSheet = true }) {
                    SondyIcon(SondyIconName.Plus, size = 20.dp, tint = colors.ink)
                }
            },
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = SondyDimens.PagePad, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Quick Import & Create Action Row
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SondyButton(
                        text = "导入 .sondyvoice",
                        style = ButtonStyle.PRIMARY,
                        height = 44.dp,
                        onClick = onImportVoicePack,
                        modifier = Modifier.weight(1f),
                    )
                    SondyButton(
                        text = "新建音色包",
                        style = ButtonStyle.GHOST,
                        height = 44.dp,
                        onClick = { showCreateSheet = true },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            items(packs, key = { it.id }) { pack ->
                val isActive = pack.id == activePackId
                val builtin = isBuiltinPack(pack.id)
                Surface(
                    onClick = { onOpenPackDetail(pack.id) },
                    shape = RoundedCornerShape(18.dp),
                    color = colors.surface,
                    border = BorderStroke(if (isActive) 1.5.dp else 1.dp, if (isActive) colors.accent else colors.line),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = pack.name,
                                style = type.head.copy(fontSize = 16.sp),
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (isActive) {
                                SondyBadge("使用中", BadgeTone.ACCENT)
                            }
                            if (builtin) {
                                SondyBadge("内置", BadgeTone.MUTED)
                            }
                        }

                        if (pack.description.isNotBlank()) {
                            Text(
                                text = pack.description,
                                style = type.caption.copy(lineHeight = 18.sp),
                                color = colors.ink2,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Text(
                            text = "${providerDisplayLabel(pack.provider)} · ${pack.voices.size} 款音色 · v${pack.version} · ${pack.author}",
                            style = type.mono.copy(fontSize = 11.5.sp),
                            color = colors.ink3,
                        )

                        HorizontalDivider(color = colors.line)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (!isActive) {
                                SondyButton(
                                    text = "启用",
                                    style = ButtonStyle.ACCENT,
                                    height = 34.dp,
                                    onClick = { onSelectPack(pack.id) },
                                )
                            }
                            SondyButton(
                                text = if (builtin) "查看" else "管理音色",
                                style = ButtonStyle.GHOST,
                                height = 34.dp,
                                onClick = { onOpenPackDetail(pack.id) },
                            )
                            if (builtin) {
                                SondyButton(
                                    text = "复制定制",
                                    style = ButtonStyle.GHOST,
                                    height = 34.dp,
                                    onClick = { onDuplicatePack(pack.id, "${pack.name} · 自定义") },
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = { onShareVoicePack(pack) }, modifier = Modifier.size(34.dp)) {
                                SondyIcon(SondyIconName.Share, size = 16.dp, tint = colors.ink2)
                            }
                            IconButton(onClick = { onExportVoicePack(pack) }, modifier = Modifier.size(34.dp)) {
                                SondyIcon(SondyIconName.Download, size = 16.dp, tint = colors.ink2)
                            }
                            if (!builtin) {
                                IconButton(onClick = { deleteConfirmPack = pack }, modifier = Modifier.size(34.dp)) {
                                    SondyIcon(SondyIconName.Trash, size = 16.dp, tint = colors.danger)
                                }
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = "导出的 .sondyvoice 文件采用开放 JSON 规范，仅包含音色配置与演播参数，绝不包含 API 密钥或个人书库信息，可放心分享给社区。",
                    style = type.caption.copy(lineHeight = 19.sp),
                    color = colors.ink3,
                    modifier = Modifier.padding(top = 4.dp, bottom = 24.dp),
                )
            }
        }
    }

    if (showCreateSheet) {
        VoicePackMetaSheet(
            title = "新建音色包",
            initialPack = null,
            onDismiss = { showCreateSheet = false },
            onSave = { name, author, desc, provider, models ->
                onCreatePack(name, author, desc, provider, models)
                showCreateSheet = false
            },
        )
    }

    deleteConfirmPack?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteConfirmPack = null },
            containerColor = colors.surface2,
            title = { Text("删除音色包？", fontFamily = type.serifFamily, fontSize = 20.sp, color = colors.ink) },
            text = { Text("将删除自定义音色包「${target.name}」，不影响已生成的音频。", style = type.sub, color = colors.ink2) },
            dismissButton = { TextButton(onClick = { deleteConfirmPack = null }) { Text("取消", color = colors.ink2) } },
            confirmButton = {
                TextButton(onClick = {
                    onDeletePack(target.id)
                    deleteConfirmPack = null
                }) { Text("删除", color = colors.danger, fontWeight = FontWeight.SemiBold) }
            },
        )
    }
}

/**
 * Level 3 Voice Pack Detail & Voice Editor Screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoicePackDetailScreen(
    pack: SondyVoicePack?,
    isBuiltin: Boolean,
    auditionVoiceId: String?,
    auditioningCustomVoiceId: String?,
    onBack: () -> Unit,
    onToggleAudition: (VoicePackEntry) -> Unit,
    onUpdateMeta: (String, String, String, String, List<String>) -> Unit,
    onSaveVoice: (String?, VoicePackEntry) -> Unit,
    onDeleteVoice: (String) -> Unit,
    onDuplicatePack: () -> Unit,
    onSharePack: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    var editingMeta by remember { mutableStateOf(false) }
    var editingVoice by remember { mutableStateOf<Pair<Boolean, VoicePackEntry?>?>(null) } // Pair(isNew, entry)

    Column(modifier = Modifier.fillMaxSize().background(colors.paper)) {
        SondyTopBar(
            title = pack?.name ?: "音色包详情",
            onBack = onBack,
            trailing = {
                if (pack != null) {
                    Row {
                        IconButton(onClick = onSharePack) {
                            SondyIcon(SondyIconName.Share, size = 18.dp, tint = colors.ink2)
                        }
                        if (!isBuiltin) {
                            IconButton(onClick = { editingMeta = true }) {
                                SondyIcon(SondyIconName.Edit, size = 18.dp, tint = colors.ink2)
                            }
                        }
                    }
                }
            },
        )

        if (pack == null) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text("未找到该音色包", style = type.sub, color = colors.ink3)
            }
            return
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = SondyDimens.PagePad, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.line),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "适配引擎：${providerDisplayLabel(pack.provider)} · 版本 v${pack.version} · 作者 ${pack.author}",
                            style = type.mono.copy(fontSize = 11.5.sp),
                            color = colors.ink3,
                        )
                        if (pack.compatibleModels.isNotEmpty()) {
                            Text(
                                text = "兼容模型：${pack.compatibleModels.joinToString(", ")}",
                                style = type.caption,
                                color = colors.ink2,
                            )
                        }
                        if (pack.description.isNotBlank()) {
                            Text(text = pack.description, style = type.caption, color = colors.ink2)
                        }
                        if (isBuiltin) {
                            Spacer(Modifier.height(4.dp))
                            SondyButton(
                                text = "复制为自定义音色包以编辑",
                                style = ButtonStyle.GHOST,
                                height = 36.dp,
                                onClick = onDuplicatePack,
                            )
                        } else {
                            Spacer(Modifier.height(4.dp))
                            SondyButton(
                                text = "新增音色",
                                style = ButtonStyle.ACCENT,
                                height = 38.dp,
                                onClick = { editingVoice = true to null },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            items(pack.voices, key = { it.id }) { voice ->
                val playing = auditionVoiceId == voice.id
                val synthesizing = auditioningCustomVoiceId == voice.id
                Surface(
                    onClick = { if (!isBuiltin) editingVoice = false to voice else onToggleAudition(voice) },
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, if (playing) colors.accent else colors.line),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(voice.name, style = type.head.copy(fontSize = 14.5.sp), color = colors.ink)
                                if (voice.narratorEligible) SondyBadge("旁白", BadgeTone.ACCENT)
                            }
                            Text(
                                text = "${voice.providerVoiceId} · ${voice.ageGroup} · ${voice.gender}",
                                style = type.mono.copy(fontSize = 11.sp),
                                color = colors.ink3,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Surface(
                            onClick = { onToggleAudition(voice) },
                            shape = CircleShape,
                            color = if (playing) colors.accent else colors.paper2,
                            modifier = Modifier.size(36.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                when {
                                    synthesizing -> CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                        color = colors.accent,
                                    )
                                    playing -> AudioEqualizerBars(color = colors.accentInk)
                                    else -> SondyIcon(SondyIconName.Play, size = 14.dp, tint = colors.ink)
                                }
                            }
                        }
                        if (!isBuiltin) {
                            IconButton(
                                onClick = { editingVoice = false to voice },
                                modifier = Modifier.size(34.dp),
                            ) {
                                SondyIcon(SondyIconName.Edit, size = 16.dp, tint = colors.ink2)
                            }
                        }
                    }
                }
            }
        }
    }

    if (editingMeta && pack != null) {
        VoicePackMetaSheet(
            title = "编辑音色包信息",
            initialPack = pack,
            onDismiss = { editingMeta = false },
            onSave = { name, author, desc, provider, models ->
                onUpdateMeta(name, author, desc, provider, models)
                editingMeta = false
            },
        )
    }

    editingVoice?.let { (isNew, target) ->
        VoiceEntryEditorSheet(
            existing = if (isNew) null else target,
            onDismiss = { editingVoice = null },
            onSave = { entry ->
                onSaveVoice(if (isNew) null else target?.id, entry)
                editingVoice = null
            },
            onDelete = if (!isNew && target != null) {
                {
                    onDeleteVoice(target.id)
                    editingVoice = null
                }
            } else null,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VoicePackMetaSheet(
    title: String,
    initialPack: SondyVoicePack?,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, List<String>) -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    var name by remember { mutableStateOf(initialPack?.name.orEmpty()) }
    var author by remember { mutableStateOf(initialPack?.author ?: "本地创作者") }
    var desc by remember { mutableStateOf(initialPack?.description.orEmpty()) }
    var provider by remember { mutableStateOf(initialPack?.provider ?: "qwen") }
    var modelsText by remember { mutableStateOf(initialPack?.compatibleModels?.joinToString(", ").orEmpty()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface2,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 22.dp, vertical = 12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, fontFamily = type.serifFamily, fontSize = 21.sp, color = colors.ink)
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("音色包名称") },
                placeholder = { Text("例如：我的仙侠精选音色包") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = author,
                onValueChange = { author = it },
                label = { Text("作者") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text("目标 TTS 供应商", style = type.caption, color = colors.ink3)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("qwen" to "千问百炼", "openai" to "OpenAI", "fish" to "Fish Audio", "custom" to "通用").forEach { (id, lbl) ->
                    val active = provider == id
                    Surface(
                        onClick = { provider = id },
                        shape = CircleShape,
                        color = if (active) colors.accentSoft else colors.surface,
                        border = BorderStroke(1.dp, if (active) colors.accent else colors.line),
                    ) {
                        Text(lbl, fontSize = 12.sp, color = if (active) colors.accent else colors.ink2, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                    }
                }
            }
            OutlinedTextField(
                value = modelsText,
                onValueChange = { modelsText = it },
                label = { Text("兼容模型（逗号分隔，可选）") },
                placeholder = { Text("例如：qwen-audio-3.0-tts-flash") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = desc,
                onValueChange = { desc = it },
                label = { Text("简介（可选）") },
                maxLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                SondyButton(text = "取消", style = ButtonStyle.GHOST, onClick = onDismiss, modifier = Modifier.weight(1f))
                SondyButton(
                    text = "保存",
                    style = ButtonStyle.ACCENT,
                    enabled = name.isNotBlank(),
                    onClick = {
                        val models = modelsText.split(",", "，").map { it.trim() }.filter { it.isNotBlank() }
                        onSave(name, author, desc, provider, models)
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VoiceEntryEditorSheet(
    existing: VoicePackEntry?,
    onDismiss: () -> Unit,
    onSave: (VoicePackEntry) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var providerVoiceId by remember { mutableStateOf(existing?.providerVoiceId.orEmpty()) }
    var category by remember { mutableStateOf(existing?.category.orEmpty()) }
    var gender by remember { mutableStateOf(existing?.gender ?: "female") }
    var ageGroup by remember { mutableStateOf(existing?.ageGroup ?: "青年") }
    var tier by remember { mutableStateOf(existing?.tier ?: "supporting") }
    var description by remember { mutableStateOf(existing?.description.orEmpty()) }
    var tagsText by remember { mutableStateOf(existing?.tags?.joinToString(", ").orEmpty()) }
    var previewUrl by remember { mutableStateOf(existing?.previewUrl.orEmpty()) }
    var narratorEligible by remember { mutableStateOf(existing?.narratorEligible ?: false) }
    var autoCastEligible by remember { mutableStateOf(existing?.autoCastEligible ?: true) }
    var speedText by remember { mutableStateOf(existing?.params?.speed?.toString().orEmpty()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface2,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 22.dp, vertical = 12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (existing == null) "新增音色" else "编辑音色",
                fontFamily = type.serifFamily,
                fontSize = 21.sp,
                color = colors.ink,
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("音色显示名称") },
                placeholder = { Text("例如：青岚 · 温柔女主") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = providerVoiceId,
                onValueChange = { providerVoiceId = it },
                label = { Text("供应商音色 ID（providerVoiceId）") },
                placeholder = { Text("例如：longanfengyue / nova") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("声音气质与角色描述（用于自动选角）") },
                placeholder = { Text("例如：青年·温柔坚韧·古风/现代女主") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("male" to "男声", "female" to "女声", "neutral" to "中性").forEach { (id, lbl) ->
                    val active = gender == id
                    Surface(
                        onClick = { gender = id },
                        shape = CircleShape,
                        color = if (active) colors.accentSoft else colors.surface,
                        border = BorderStroke(1.dp, if (active) colors.accent else colors.line),
                    ) {
                        Text(lbl, fontSize = 12.sp, color = if (active) colors.accent else colors.ink2, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                    }
                }
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("儿童", "少年", "青年", "中年", "老年").forEach { age ->
                    val active = ageGroup == age
                    Surface(
                        onClick = { ageGroup = age },
                        shape = CircleShape,
                        color = if (active) colors.ink else colors.surface,
                        border = if (active) null else BorderStroke(1.dp, colors.line),
                    ) {
                        Text(age, fontSize = 12.sp, color = if (active) colors.paper else colors.ink2, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                    }
                }
            }
            OutlinedTextField(
                value = tagsText,
                onValueChange = { tagsText = it },
                label = { Text("标签（逗号分隔，可选）") },
                placeholder = { Text("女声, 女主, 温柔") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = previewUrl,
                onValueChange = { previewUrl = it },
                label = { Text("试听音频链接（https://，可选）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("分类键（可选）") },
                    placeholder = { Text("female_lead_gentle") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = speedText,
                    onValueChange = { speedText = it },
                    label = { Text("语速（可选）") },
                    placeholder = { Text("1.0") },
                    singleLine = true,
                    modifier = Modifier.width(110.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("可作为旁白音色", style = type.sub, color = colors.ink)
                Switch(checked = narratorEligible, onCheckedChange = { narratorEligible = it })
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("参与自动选角", style = type.sub, color = colors.ink)
                Switch(checked = autoCastEligible, onCheckedChange = { autoCastEligible = it })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                if (onDelete != null) {
                    SondyButton(text = "删除", style = ButtonStyle.DANGER, onClick = onDelete)
                }
                SondyButton(text = "取消", style = ButtonStyle.GHOST, onClick = onDismiss, modifier = Modifier.weight(1f))
                SondyButton(
                    text = "保存",
                    style = ButtonStyle.ACCENT,
                    enabled = providerVoiceId.isNotBlank() && name.isNotBlank(),
                    onClick = {
                        val tags = tagsText.split(",", "，").map { it.trim() }.filter { it.isNotBlank() }
                        val parsedSpeed = speedText.trim().toFloatOrNull()?.coerceIn(0.5f, 2.0f)
                        onSave(
                            VoicePackEntry(
                                id = existing?.id.orEmpty(),
                                providerVoiceId = providerVoiceId.trim(),
                                name = name.trim(),
                                category = category.trim().ifBlank { existing?.category.orEmpty() },
                                gender = gender,
                                ageGroup = ageGroup,
                                tier = tier,
                                description = description.trim(),
                                tags = tags,
                                narratorEligible = narratorEligible,
                                autoCastEligible = autoCastEligible,
                                previewUrl = previewUrl.trim().takeIf { it.startsWith("https://", ignoreCase = true) },
                                params = VoicePerformanceParams(speed = parsedSpeed),
                            ),
                        )
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

private fun providerDisplayLabel(provider: String): String = when (SondyVoicePack.normalizeProvider(provider)) {
    "qwen" -> "千问百炼"
    "openai" -> "OpenAI TTS"
    "fish" -> "Fish Audio"
    else -> "通用 TTS"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookRolesScreen(
    item: BookWithChapters?,
    roles: List<RoleBindingEntity>,
    voices: List<VoicePackEntry>,
    auditionVoiceId: String? = null,
    onBack: () -> Unit,
    onAssignNarrator: (VoicePackEntry) -> Unit,
    onAssignRole: (String, String, VoicePackEntry) -> Unit,
    onToggleVoiceAudition: (VoicePackEntry) -> Unit = {},
    onOpenVoicesLibrary: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    var pickerTarget by remember { mutableStateOf<Pair<String?, String>?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(colors.paper)) {
        SondyTopBar(title = "角色与音色", onBack = onBack)
        if (item == null) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                SondyEmptyState(title = "还没有可调整的作品", body = "请先从书库打开一本作品。")
            }
            return
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = SondyDimens.PagePad, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(item.book.title, fontFamily = type.serifFamily, fontSize = 28.sp, color = colors.ink)
                    Text("${roles.size} 个已识别角色 · 更换仅影响未生成章节", style = type.caption, color = colors.ink3)
                }
            }

            item {
                Surface(
                    onClick = { if (voices.isNotEmpty()) pickerTarget = null to "旁白" },
                    shape = RoundedCornerShape(16.dp),
                    color = colors.accentSoft,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier.size(36.dp).clip(CircleShape).background(colors.surface2),
                            contentAlignment = Alignment.Center,
                        ) {
                            SondyIcon(SondyIconName.Mic, size = 18.dp, tint = colors.accent)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("旁白", fontFamily = type.serifFamily, fontSize = 16.5.sp, color = colors.ink)
                            Text(item.book.narratorVoiceName.ifBlank { "自动选择" }, style = type.caption, color = colors.ink2)
                        }
                        SondyIcon(SondyIconName.Chevron, size = 16.dp, tint = colors.ink3)
                    }
                }
            }

            if (roles.isEmpty()) {
                item {
                    SondyEmptyState(
                        title = "还没有识别到角色",
                        body = "开始生成并完成剧本分析后，角色与配音绑定会显示在这里。",
                    )
                }
            } else {
                items(roles, key = { it.bindingId }) { role ->
                    SondyRow(
                        title = role.roleName,
                        subtitle = role.voiceName + if (role.voiceMeta.isNotBlank()) " · ${role.voiceMeta}" else "",
                        value = role.lineCount?.let { "$it 句" },
                        onClick = { if (voices.isNotEmpty()) pickerTarget = role.bindingId to role.roleName },
                    )
                }
            }

            item {
                SondyRow(
                    title = "浏览与管理音色库",
                    icon = SondyIconName.Mic,
                    onClick = onOpenVoicesLibrary,
                )
            }
        }

        val target = pickerTarget
        if (target != null) {
            ModalBottomSheet(
                onDismissRequest = { pickerTarget = null },
                containerColor = colors.surface2,
                shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp).navigationBarsPadding().padding(horizontal = 22.dp, vertical = 12.dp),
                ) {
                    Text("为「${target.second}」选音色", fontFamily = type.serifFamily, fontSize = 21.sp, color = colors.ink)
                    Text("仅用于尚未生成的章节，不会重生成已有音频。", style = type.caption, color = colors.ink3)
                    Spacer(Modifier.height(12.dp))
                    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(voices, key = { it.id }) { voice ->
                            val playing = auditionVoiceId == voice.id
                            Surface(
                                onClick = {
                                    if (target.first == null) onAssignNarrator(voice) else onAssignRole(target.first!!, target.second, voice)
                                    pickerTarget = null
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = colors.surface,
                                border = BorderStroke(1.dp, if (playing) colors.accent else colors.line),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(voice.name, style = type.head.copy(fontSize = 15.sp), color = colors.ink)
                                        Text(
                                            voice.tags.filterNot { it.contains('_') }.joinToString(" · ")
                                                .ifBlank { voice.providerVoiceId },
                                            style = type.caption,
                                            color = colors.ink3,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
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
                                    SondyIcon(SondyIconName.Chevron, size = 16.dp, tint = colors.ink4)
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
 * Open-Source Model Management Screen.
 * Completely free with zero subscription restrictions. Independent LLM & TTS configurations,
 * 1-tap provider presets, hardware-backed Android Keystore encryption, and direct connection tests.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelsScreen(
    uiState: SondyUiState,
    onBack: () -> Unit,
    onSelectProfile: (String, String) -> Unit,
    onTestConnection: (String?, CustomModelKind, String, String, String, String?, (ModelTestResult) -> Unit) -> Unit,
    onSaveProfile: (String?, String, String, String, String, String, String?, Boolean, String, () -> Unit) -> Unit,
    onDeleteProfile: (String, String) -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    var editingKind by remember { mutableStateOf<String?>(null) }
    var editingProfile by remember { mutableStateOf<ModelProfileEntity?>(null) }

    val llmList = uiState.modelProfiles.filter { it.kind == "LLM" }
    val ttsList = uiState.modelProfiles.filter { it.kind == "TTS" }

    Column(modifier = Modifier.fillMaxSize().background(colors.paper)) {
        SondyTopBar(title = "模型管理", onBack = onBack)

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = SondyDimens.PagePad, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            item {
                Text(
                    text = "LLM 与 TTS 相互独立。所有 API 密钥均通过 Android Keystore 在本机硬件加密保存，生成时直连对应服务商。",
                    style = type.caption.copy(lineHeight = 19.sp),
                    color = colors.ink3,
                )
            }

            item {
                ModelGroupBlock(
                    title = "语言模型 (LLM)",
                    subtitle = "用于多角色对白识别、情绪标注与自动选角",
                    profiles = llmList,
                    addLabel = "添加 LLM 配置",
                    onSelect = { onSelectProfile("LLM", it) },
                    onEdit = {
                        editingKind = "LLM"
                        editingProfile = it
                    },
                    onAdd = {
                        editingKind = "LLM"
                        editingProfile = null
                    },
                )
            }

            item {
                ModelGroupBlock(
                    title = "语音合成 (TTS)",
                    subtitle = "用于将剧本合成为多角色有声书音频",
                    profiles = ttsList,
                    addLabel = "添加 TTS 配置",
                    onSelect = { onSelectProfile("TTS", it) },
                    onEdit = {
                        editingKind = "TTS"
                        editingProfile = it
                    },
                    onAdd = {
                        editingKind = "TTS"
                        editingProfile = null
                    },
                )
            }
        }

        if (editingKind != null) {
            ModelProfileEditorSheet(
                kind = editingKind!!,
                existing = editingProfile,
                onDismiss = {
                    editingKind = null
                    editingProfile = null
                },
                onTest = onTestConnection,
                onSave = { name, url, model, adapter, key, tested, msg ->
                    onSaveProfile(editingProfile?.profileId, editingKind!!, name, url, model, adapter, key, tested, msg) {
                        editingKind = null
                        editingProfile = null
                    }
                },
                onDelete = editingProfile?.let { prof ->
                    {
                        onDeleteProfile(prof.profileId, prof.kind)
                        editingKind = null
                        editingProfile = null
                    }
                },
            )
        }
    }
}

@Composable
private fun ModelGroupBlock(
    title: String,
    subtitle: String,
    profiles: List<ModelProfileEntity>,
    addLabel: String,
    onSelect: (String) -> Unit,
    onEdit: (ModelProfileEntity) -> Unit,
    onAdd: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = type.head.copy(fontSize = 15.5.sp), color = colors.ink)
            Text(subtitle, style = type.caption, color = colors.ink3)
        }
        HorizontalDivider(color = colors.line)
        if (profiles.isEmpty()) {
            Text(
                text = "尚未添加配置，点击下方按钮从预置服务商快速添加。",
                style = type.caption,
                color = colors.ink3,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        } else {
            profiles.forEach { prof ->
                val isLocal = prof.baseUrl.contains("localhost", ignoreCase = true) || prof.baseUrl.contains("127.0.0.1")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 58.dp)
                        .clickable { onSelect(prof.profileId) }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .border(1.5.dp, if (prof.selected) colors.accent else colors.line3, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (prof.selected) {
                            Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(colors.accent))
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(prof.name, style = type.body.copy(fontWeight = FontWeight.Medium), color = colors.ink)
                            when {
                                !prof.hasApiKey && !isLocal -> SondyBadge("待填密钥", BadgeTone.DANGER)
                                prof.tested -> SondyBadge("已测试", BadgeTone.OK)
                                else -> SondyBadge("已配置", BadgeTone.MUTED)
                            }
                        }
                        Text(
                            text = "${prof.modelName.ifBlank { prof.adapter }} · ${prof.baseUrl}",
                            style = type.caption,
                            color = colors.ink3,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = { onEdit(prof) }) {
                        SondyIcon(SondyIconName.Edit, size = 18.dp, tint = colors.ink2)
                    }
                }
                HorizontalDivider(color = colors.line)
            }
        }
        Spacer(Modifier.height(4.dp))
        Surface(
            onClick = onAdd,
            shape = RoundedCornerShape(14.dp),
            color = Color.Transparent,
            border = BorderStroke(1.dp, colors.line2),
            modifier = Modifier.fillMaxWidth().height(46.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                SondyIcon(SondyIconName.Plus, size = 16.dp, tint = colors.ink2)
                Text(
                    text = addLabel,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.ink2,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelProfileEditorSheet(
    kind: String,
    existing: ModelProfileEntity?,
    onDismiss: () -> Unit,
    onTest: (String?, CustomModelKind, String, String, String, String?, (ModelTestResult) -> Unit) -> Unit,
    onSave: (String, String, String, String, String?, Boolean, String) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val presets = if (kind == "LLM") ModelProviderPresets.LLM_PRESETS else ModelProviderPresets.TTS_PRESETS

    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var baseUrl by remember { mutableStateOf(existing?.baseUrl.orEmpty()) }
    var modelName by remember { mutableStateOf(existing?.modelName.orEmpty()) }
    var adapter by remember { mutableStateOf(existing?.adapter ?: if (kind == "LLM") "openai" else "qwen") }
    var apiKey by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testedOk by remember { mutableStateOf(existing?.tested ?: false) }
    var testMsg by remember { mutableStateOf(existing?.lastTestMessage.orEmpty()) }
    var formError by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface2,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 22.dp, vertical = 12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "${if (existing == null) "新增" else "编辑"} $kind 配置",
                fontFamily = type.serifFamily,
                fontSize = 21.sp,
                color = colors.ink,
            )

            // 1-tap Preset Templates
            if (existing == null) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("预置服务商快速填充", style = type.caption, color = colors.ink3)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        presets.forEach { preset ->
                            Surface(
                                onClick = {
                                    name = preset.displayName
                                    baseUrl = preset.baseUrl
                                    modelName = preset.defaultModel
                                    adapter = preset.adapter
                                    formError = null
                                },
                                shape = CircleShape,
                                color = colors.surface,
                                border = BorderStroke(1.dp, colors.line2),
                            ) {
                                Text(
                                    text = preset.displayName,
                                    fontSize = 12.sp,
                                    color = colors.ink,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("配置名称") },
                placeholder = { Text(if (kind == "LLM") "例如：DeepSeek" else "例如：阿里云百炼千问") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                label = { Text("API 地址") },
                placeholder = { Text("https://api.example.com/v1") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (kind == "LLM") {
                OutlinedTextField(
                    value = modelName,
                    onValueChange = { modelName = it },
                    label = { Text("模型名称") },
                    placeholder = { Text("例如：deepseek-chat") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Text("协议适配器", style = type.caption, color = colors.ink3)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("qwen" to "千问百炼", "openai" to "OpenAI TTS", "fish" to "Fish Audio", "custom" to "自定义接口").forEach { (id, lbl) ->
                        val active = adapter == id
                        Surface(
                            onClick = { adapter = id },
                            shape = CircleShape,
                            color = if (active) colors.accentSoft else colors.surface,
                            border = BorderStroke(1.dp, if (active) colors.accent else colors.line),
                        ) {
                            Text(lbl, fontSize = 12.sp, color = if (active) colors.accent else colors.ink2, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp))
                        }
                    }
                }
                OutlinedTextField(
                    value = modelName,
                    onValueChange = { modelName = it },
                    label = { Text("模型名称") },
                    placeholder = { Text(if (adapter == "qwen") "例如：qwen-audio-3.0-tts-flash" else "例如：tts-1") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text("API 密钥（仅加密保存在本机）") },
                placeholder = { Text(if (existing?.hasApiKey == true) "已安全保存，留空则不修改" else "sk-…（本机 Ollama 可留空）") },
                singleLine = true,
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showKey = !showKey }) {
                        SondyIcon(if (showKey) SondyIconName.EyeOff else SondyIconName.Eye, size = 18.dp, tint = colors.ink2)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            // Direct Connection Test
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SondyButton(
                    text = if (testing) "测试中" else "连接测试",
                    style = ButtonStyle.GHOST,
                    height = 38.dp,
                    loading = testing,
                    enabled = !testing && baseUrl.isNotBlank(),
                    onClick = {
                        testing = true
                        testMsg = ""
                        onTest(
                            existing?.profileId,
                            if (kind == "LLM") CustomModelKind.LLM else CustomModelKind.TTS,
                            baseUrl,
                            modelName,
                            adapter,
                            apiKey.ifBlank { null },
                        ) { res ->
                            testing = false
                            testedOk = res.success
                            testMsg = res.message
                        }
                    },
                )
                if (testMsg.isNotBlank()) {
                    Text(testMsg, style = type.caption, color = if (testedOk) colors.ok else colors.danger, modifier = Modifier.weight(1f))
                }
            }

            if (formError != null) {
                Text(formError!!, style = type.caption, color = colors.danger)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                if (onDelete != null) {
                    SondyButton(text = "删除", style = ButtonStyle.DANGER, onClick = onDelete)
                }
                SondyButton(text = "取消", style = ButtonStyle.GHOST, onClick = onDismiss, modifier = Modifier.weight(1f))
                SondyButton(
                    text = "保存",
                    style = ButtonStyle.ACCENT,
                    onClick = {
                        val trimmedUrl = baseUrl.trim()
                        when {
                            name.isBlank() -> formError = "请填写配置名称"
                            !trimmedUrl.startsWith("https://") &&
                                !trimmedUrl.startsWith("http://localhost") &&
                                !trimmedUrl.startsWith("http://127.0.0.1") ->
                                formError = "远程地址必须使用 https://（仅本机 localhost 允许 http://）"
                            kind == "LLM" && modelName.isBlank() -> formError = "请填写模型名称"
                            else -> onSave(name, trimmedUrl, modelName, adapter, apiKey.ifBlank { null }, testedOk, testMsg)
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}
