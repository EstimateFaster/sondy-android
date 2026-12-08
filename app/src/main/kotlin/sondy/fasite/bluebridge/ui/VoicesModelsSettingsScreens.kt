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
import sondy.fasite.bluebridge.BuildConfig
import sondy.fasite.bluebridge.SondyUiState
import sondy.fasite.bluebridge.data.db.ModelProfileEntity
import sondy.fasite.bluebridge.data.db.RoleBindingEntity
import sondy.fasite.bluebridge.data.prefs.ThemeMode
import sondy.fasite.bluebridge.data.storage.LocalStorageManager
import sondy.fasite.bluebridge.designsystem.*
import sondy.fasite.bluebridge.network.CustomModelKind
import sondy.fasite.bluebridge.network.ModelTestResult
import sondy.fasite.bluebridge.network.ServerClock
import sondy.fasite.bluebridge.network.dto.LatestReleaseResponseDto
import sondy.fasite.bluebridge.network.dto.VoiceDto

@Composable
fun VoicesScreen(
    voices: List<VoiceDto>,
    auditionVoiceId: String?,
    hasMore: Boolean = false,
    loadingMore: Boolean = false,
    onBack: () -> Unit,
    onToggleAudition: (VoiceDto) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit = {},
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val filterLabels = listOf("全部", "旁白", "男声", "女声", "少年", "老年", "反派", "特色")
    var selectedFilter by remember { mutableStateOf("全部") }

    val filtered = remember(voices, selectedFilter) {
        if (selectedFilter == "全部") voices else voices.filter { v ->
            v.tags.any { it.contains(selectedFilter) } ||
                v.name.contains(selectedFilter) ||
                (selectedFilter == "旁白" && v.narratorEligible)
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(colors.paper)) {
        SondyTopBar(
            title = "精选音色",
            onBack = onBack,
            trailing = {
                IconButton(onClick = onRefresh) {
                    SondyIcon(SondyIconName.Refresh, size = 18.dp, tint = colors.ink2)
                }
            },
        )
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

        if (voices.isEmpty()) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                SondyEmptyState(
                    title = "暂无已启用的音色",
                    body = "当前暂无可用音色，请稍后刷新重试。",
                    icon = SondyIconName.Mic,
                ) {
                    SondyButton(text = "刷新目录", style = ButtonStyle.GHOST, onClick = onRefresh)
                }
            }
            return
        }

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text("没有符合条件的音色。", style = type.sub, color = colors.ink3)
            }
            return
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = SondyDimens.PagePad, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(filtered, key = { it.voiceId }) { voice ->
                val playing = auditionVoiceId == voice.voiceId
                val hasPreview = !voice.previewUrl.isNullOrBlank()
                Surface(
                    onClick = { if (hasPreview) onToggleAudition(voice) },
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
                                Text(voice.name, style = type.head.copy(fontSize = 15.sp), color = colors.ink)
                                if (voice.narratorEligible) {
                                    SondyBadge("旁白", BadgeTone.ACCENT)
                                }
                            }
                            Text(
                                text = voice.tags.filterNot { it.contains('_') }.joinToString(" · ").ifBlank { voice.locale },
                                style = type.caption,
                                color = colors.ink3,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Surface(
                            onClick = { onToggleAudition(voice) },
                            enabled = hasPreview,
                            shape = CircleShape,
                            color = if (playing) colors.accent else colors.paper2,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (playing) {
                                    AudioEqualizerBars(color = colors.accentInk)
                                } else {
                                    SondyIcon(
                                        SondyIconName.Play,
                                        size = 16.dp,
                                        tint = if (hasPreview) colors.ink else colors.ink4,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (hasMore) {
                item {
                    SondyButton(
                        text = if (loadingMore) "加载中…" else "加载更多音色",
                        style = ButtonStyle.GHOST,
                        loading = loadingMore,
                        onClick = onLoadMore,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookRolesScreen(
    item: BookWithChapters?,
    roles: List<RoleBindingEntity>,
    voices: List<VoiceDto>,
    auditionVoiceId: String? = null,
    onBack: () -> Unit,
    onAssignNarrator: (VoiceDto) -> Unit,
    onAssignRole: (String, String, VoiceDto) -> Unit,
    onToggleVoiceAudition: (VoiceDto) -> Unit = {},
    onOpenVoicesLibrary: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    var pickerTarget by remember { mutableStateOf<Pair<String?, String>?>(null) } // null bindingId = narrator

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

            // Narrator highlight card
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
                    title = "浏览精选音色库",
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
                        items(voices, key = { it.voiceId }) { voice ->
                            val playing = auditionVoiceId == voice.voiceId
                            val hasPreview = !voice.previewUrl.isNullOrBlank()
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomModelsScreen(
    uiState: SondyUiState,
    onBack: () -> Unit,
    onOpenSubscription: () -> Unit,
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
        SondyTopBar(title = "自定义模型", onBack = onBack)

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = SondyDimens.PagePad, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            if (!uiState.canCustomModels) {
                item {
                    Surface(
                        onClick = onOpenSubscription,
                        shape = RoundedCornerShape(16.dp),
                        color = colors.accentSoft,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            SondyIcon(SondyIconName.Lock, size = 17.dp, tint = colors.accent)
                            Text(
                                text = "Go 及以上有效订阅可使用自定义模型",
                                style = type.sub.copy(fontWeight = FontWeight.Medium),
                                color = colors.accent,
                                modifier = Modifier.weight(1f),
                            )
                            Text("查看订阅", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = colors.accent)
                        }
                    }
                }
            }

            item {
                ModelGroupBlock(
                    title = "语言模型 (LLM)",
                    profiles = llmList,
                    canCustom = uiState.canCustomModels,
                    addLabel = "新增 LLM 配置",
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
                    profiles = ttsList,
                    canCustom = uiState.canCustomModels,
                    addLabel = "新增 TTS 配置",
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
                canTest = uiState.canCustomModels,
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
    profiles: List<ModelProfileEntity>,
    canCustom: Boolean,
    addLabel: String,
    onSelect: (String) -> Unit,
    onEdit: (ModelProfileEntity) -> Unit,
    onAdd: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = type.head.copy(fontSize = 15.5.sp), color = colors.ink)
        HorizontalDivider(color = colors.line)
        profiles.forEach { prof ->
            val locked = !prof.isBuiltin && !canCustom
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 58.dp)
                    .clickable(enabled = !locked) { onSelect(prof.profileId) }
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
                        Text(prof.name, style = type.body.copy(fontWeight = FontWeight.Medium), color = if (locked) colors.ink3 else colors.ink)
                        when {
                            prof.isBuiltin -> SondyBadge("内置", BadgeTone.MUTED)
                            prof.tested -> SondyBadge("已测试", BadgeTone.OK)
                            else -> SondyBadge("未测试", BadgeTone.OUTLINE)
                        }
                    }
                    Text(
                        text = if (prof.isBuiltin) prof.modelName else "${prof.modelName.ifBlank { prof.adapter }} · ${prof.baseUrl}",
                        style = type.caption,
                        color = colors.ink3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!prof.isBuiltin) {
                    IconButton(onClick = { onEdit(prof) }) {
                        SondyIcon(SondyIconName.Edit, size = 18.dp, tint = colors.ink2)
                    }
                }
            }
            HorizontalDivider(color = colors.line)
        }
        Spacer(Modifier.height(4.dp))
        Surface(
            onClick = { if (canCustom) onAdd() },
            enabled = canCustom,
            shape = RoundedCornerShape(14.dp),
            color = Color.Transparent,
            border = BorderStroke(1.dp, colors.line2),
            modifier = Modifier.fillMaxWidth().height(46.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                SondyIcon(if (canCustom) SondyIconName.Plus else SondyIconName.Lock, size = 16.dp, tint = if (canCustom) colors.ink2 else colors.ink3)
                Text(
                    text = if (canCustom) addLabel else "订阅后可用",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (canCustom) colors.ink2 else colors.ink3,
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
    canTest: Boolean,
    onDismiss: () -> Unit,
    onTest: (String?, CustomModelKind, String, String, String, String?, (ModelTestResult) -> Unit) -> Unit,
    onSave: (String, String, String, String, String?, Boolean, String) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var baseUrl by remember { mutableStateOf(existing?.baseUrl.orEmpty()) }
    var modelName by remember { mutableStateOf(existing?.modelName.orEmpty()) }
    var adapter by remember { mutableStateOf(existing?.adapter ?: if (kind == "LLM") "openai" else "qwen") }
    var apiKey by remember { mutableStateOf("") } // Never echoes saved key
    var showKey by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testedOk by remember { mutableStateOf(existing?.tested ?: false) }
    var testMsg by remember { mutableStateOf(existing?.lastTestMessage.orEmpty()) }
    var formError by remember { mutableStateOf<String?>(null) }
    var showTestConfirm by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface2,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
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
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("名称") },
                placeholder = { Text(if (kind == "LLM") "例如：本地 Ollama" else "例如：阿里云百炼千问") },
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
                Text("适配器", style = type.caption, color = colors.ink3)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("qwen" to "千问百炼", "openai" to "OpenAI TTS", "custom" to "自定义接口").forEach { (id, lbl) ->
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
                placeholder = { Text(if (existing?.hasApiKey == true) "已安全保存，留空则不修改" else "sk-…") },
                singleLine = true,
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showKey = !showKey }) {
                        SondyIcon(if (showKey) SondyIconName.EyeOff else SondyIconName.Eye, size = 18.dp, tint = colors.ink2)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            // Bounded Connection Test
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SondyButton(
                    text = if (testing) "测试中" else "连接测试",
                    style = ButtonStyle.GHOST,
                    height = 38.dp,
                    loading = testing,
                    enabled = canTest && !testing,
                    onClick = { showTestConfirm = true },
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
                        when {
                            name.isBlank() -> formError = "请填写名称"
                            !baseUrl.trim().startsWith("https://") && !baseUrl.trim().startsWith("http://localhost") && !baseUrl.trim().startsWith("http://127.0.0.1") ->
                                formError = "远程地址必须使用 https://（仅本机 localhost 允许 http://）"
                            kind == "LLM" && modelName.isBlank() -> formError = "请填写模型名称"
                            else -> onSave(name, baseUrl, modelName, adapter, apiKey.ifBlank { null }, testedOk, testMsg)
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
        }
    }

    if (showTestConfirm) {
        AlertDialog(
            onDismissRequest = { showTestConfirm = false },
            containerColor = colors.surface2,
            title = { Text("确认执行连接测试？", fontFamily = type.serifFamily, fontSize = 20.sp, color = colors.ink) },
            text = { Text("本机将向所填服务商直连发送一条极短探测请求（不发送小说正文，不经过 Sondy 服务器）。若第三方服务商按次计费可能产生极少费用。", style = type.sub, color = colors.ink2) },
            dismissButton = { TextButton(onClick = { showTestConfirm = false }) { Text("取消", color = colors.ink2) } },
            confirmButton = {
                TextButton(onClick = {
                    showTestConfirm = false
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
                }) { Text("开始测试", color = colors.accent, fontWeight = FontWeight.SemiBold) }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: SondyUiState,
    onBack: () -> Unit,
    onSetTheme: (ThemeMode) -> Unit,
    onClearCache: () -> Unit,
    onDeleteAllBooks: () -> Unit,
    onCheckUpdates: ((sondy.fasite.bluebridge.network.AppUpdateInfo?, String?) -> Unit) -> Unit,
    onOpenDownloadUrl: (String) -> Unit,
    onOpenModels: () -> Unit = {},
    onOpenRedeem: () -> Unit,
    onOpenAbout: () -> Unit = {},
    onOpenPrivacy: () -> Unit = {},
    onOpenTerms: () -> Unit = {},
    onLogout: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    var checkingUpdate by remember { mutableStateOf(false) }
    var updateResult by remember { mutableStateOf<Pair<sondy.fasite.bluebridge.network.AppUpdateInfo?, String?>?>(null) }
    var showClearCacheConfirm by remember { mutableStateOf(false) }
    var showDeleteAllConfirm by remember { mutableStateOf(false) }
    var showLogoutConfirm by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().background(colors.paper)) {
        SondyTopBar(title = "设置", onBack = onBack)
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = SondyDimens.PagePad, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            // Theme Segmented Control (spring-animated sliding capsule)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("外观", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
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
                        height = 46.dp,
                        activePillColor = colors.surface2,
                        activeContentColor = colors.ink,
                        inactiveContentColor = colors.ink3,
                    )
                }
            }

            // Storage & Cache
            item {
                Column {
                    Text("存储与缓存", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = colors.line)
                    val stats = uiState.storageStats
                    SondyRow(
                        title = "本机占用",
                        icon = SondyIconName.Layers,
                        value = "${LocalStorageManager.formatBytes(stats.totalBytes)} · ${stats.playableChapterCount} 章音频",
                        showChevron = false,
                    )
                    SondyRow(
                        title = "清理缓存",
                        icon = SondyIconName.Trash,
                        value = if (stats.cacheBytes > 0) LocalStorageManager.formatBytes(stats.cacheBytes) else null,
                        onClick = { showClearCacheConfirm = true },
                    )
                    SondyRow(
                        title = "删除所有作品",
                        icon = SondyIconName.Trash,
                        danger = true,
                        enabled = uiState.books.isNotEmpty(),
                        onClick = { showDeleteAllConfirm = true },
                    )
                }
            }

            // Advanced Engine (Custom Models tucked cleanly here for power users)
            item {
                Column {
                    Text("高级", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = colors.line)
                    SondyRow(
                        title = "自定义模型与语音引擎",
                        icon = SondyIconName.Model,
                        subtitle = "可选：接入自有 API Key",
                        onClick = onOpenModels,
                    )
                }
            }

            // Updates
            item {
                Column {
                    Text("更新", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = colors.line)
                    SondyRow(
                        title = if (checkingUpdate) "正在检查更新…" else "检查更新",
                        icon = SondyIconName.Refresh,
                        onClick = {
                            if (!checkingUpdate) {
                                checkingUpdate = true
                                onCheckUpdates { rel, err ->
                                    checkingUpdate = false
                                    updateResult = rel to err
                                }
                            }
                        },
                    )
                }
            }

            // About
            item {
                Column {
                    Text("关于与协议", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = colors.line)
                    SondyRow(title = "隐私政策", icon = SondyIconName.Shield, onClick = onOpenPrivacy)
                    SondyRow(title = "用户服务协议", icon = SondyIconName.FileIcon, onClick = onOpenTerms)
                    SondyRow(
                        title = "关于 Sondy",
                        icon = SondyIconName.Info,
                        value = "v${BuildConfig.VERSION_NAME}",
                        onClick = onOpenAbout,
                    )
                }
            }

            // Account
            item {
                Column {
                    Text("账户", style = type.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.ink3)
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = colors.line)
                    SondyRow(
                        title = "GitHub 账户",
                        icon = SondyIconName.Github,
                        value = uiState.user?.let { "@${it.githubLogin}" } ?: "—",
                        showChevron = false,
                    )
                    SondyRow(title = "兑换码", icon = SondyIconName.Gift, onClick = onOpenRedeem)
                    SondyRow(title = "退出登录", icon = SondyIconName.User, danger = true, onClick = { showLogoutConfirm = true })
                }
            }
        }
    }

    if (updateResult != null) {
        val (updateInfo, err) = updateResult!!
        val hasNewer = updateInfo != null && updateInfo.hasUpdate
        AlertDialog(
            onDismissRequest = { updateResult = null },
            containerColor = colors.surface2,
            title = {
                Text(
                    text = when {
                        err != null -> "检查更新失败"
                        hasNewer -> "发现新版本 v${updateInfo!!.versionName}"
                        else -> "已是最新版本"
                    },
                    fontFamily = type.serifFamily,
                    fontSize = 21.sp,
                    color = colors.ink,
                )
            },
            text = {
                Text(
                    text = when {
                        err != null -> err
                        hasNewer -> updateInfo!!.releaseNotes.joinToString("\n") { "• $it" }
                            .ifBlank { "新版本已发布，前往下载并安装更新。" }
                        else -> "当前版本 v${BuildConfig.VERSION_NAME} 已是最新。"
                    },
                    style = type.sub,
                    color = colors.ink2,
                )
            },
            dismissButton = if (hasNewer) {
                { TextButton(onClick = { updateResult = null }) { Text("稍后再说", color = colors.ink2) } }
            } else null,
            confirmButton = {
                TextButton(onClick = {
                    val url = updateInfo?.downloadUrl
                    updateResult = null
                    if (hasNewer && !url.isNullOrBlank() && url.startsWith("https://")) {
                        onOpenDownloadUrl(url)
                    }
                }) {
                    Text(if (hasNewer) "立即下载" else "好的", color = colors.accent, fontWeight = FontWeight.SemiBold)
                }
            },
        )
    }

    if (showClearCacheConfirm) {
        AlertDialog(
            onDismissRequest = { showClearCacheConfirm = false },
            containerColor = colors.surface2,
            title = { Text("清理缓存？", fontFamily = type.serifFamily, fontSize = 21.sp, color = colors.ink) },
            text = { Text("仅清理临时缓存文件，不影响本地作品与已生成音频。", style = type.sub, color = colors.ink2) },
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

    if (showLogoutConfirm) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirm = false },
            containerColor = colors.surface2,
            title = { Text("退出登录？", fontFamily = type.serifFamily, fontSize = 21.sp, color = colors.ink) },
            text = { Text("本地作品会保留在这台设备上，不会被删除。", style = type.sub, color = colors.ink2) },
            dismissButton = { TextButton(onClick = { showLogoutConfirm = false }) { Text("取消", color = colors.ink2) } },
            confirmButton = {
                TextButton(onClick = {
                    showLogoutConfirm = false
                    onLogout()
                }) { Text("退出登录", color = colors.danger, fontWeight = FontWeight.SemiBold) }
            },
        )
    }
}

@Composable
fun AnnouncementsScreen(
    uiState: SondyUiState,
    serverClock: ServerClock,
    onBack: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    Column(modifier = Modifier.fillMaxSize().background(colors.paper)) {
        SondyTopBar(title = "公告通知", onBack = onBack)
        if (uiState.announcements.isEmpty()) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                SondyEmptyState(title = "暂无公告", body = "当前没有正在生效的系统公告。")
            }
            return
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = SondyDimens.PagePad, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(uiState.announcements, key = { it.id }) { ann ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.line),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(ann.title, fontFamily = type.serifFamily, fontSize = 19.sp, color = colors.ink)
                        Text(ann.body, style = type.body, color = colors.ink2)
                        Text(serverClock.formatDateCn(ann.startAt), style = type.caption, color = colors.ink3)
                    }
                }
            }
        }
    }
}
