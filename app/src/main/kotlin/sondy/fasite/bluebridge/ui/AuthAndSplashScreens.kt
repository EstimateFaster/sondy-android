package sondy.fasite.bluebridge.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import sondy.fasite.bluebridge.designsystem.*
import sondy.fasite.bluebridge.network.ModelProviderPreset
import sondy.fasite.bluebridge.network.ModelProviderPresets

@Composable
fun SondySplashOverlay(
    visible: Boolean,
) {
    val type = SondyTheme.typography
    val scaleAnim = remember { Animatable(0.94f) }
    LaunchedEffect(Unit) {
        scaleAnim.animateTo(1f, animationSpec = SondyMotion.snappySpring())
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(120)),
        exit = fadeOut(tween(220, easing = SondyMotion.Emphasized)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF17130E)),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 38.dp)
                    .scale(scaleAnim.value),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                SondyWordmark(width = 216.dp, forceLightInk = true)
                Spacer(Modifier.height(28.dp))
                Box(
                    modifier = Modifier
                        .width(24.dp)
                        .height(1.dp)
                        .background(Color(0x66F4F0E7)),
                )
                Spacer(Modifier.height(15.dp))
                Text(
                    text = "把小说，读给你听。",
                    fontFamily = type.serifFamily,
                    fontSize = 14.5.sp,
                    letterSpacing = 2.4.sp,
                    color = Color(0xB8F4F0E7),
                )
            }
        }
    }
}

/**
 * First-launch onboarding experience.
 *
 * Phase 0 (Welcome): Preserves the iconic fluid ink hero panel with handwritten Sondy wordmark
 * and "把小说，读给你听。" above an overlapping warm paper sheet.
 * Phase 1 (Expanded Drawer): Smoothly animates the bottom sheet upward while preserving a compact
 * top brand header strip (~58dp + status bar) showing the Sondy wordmark and flowing background.
 */
@Composable
fun OnboardingScreen(
    onComplete: (
        quickLlmPreset: ModelProviderPreset?,
        quickLlmKey: String?,
        quickTtsPreset: ModelProviderPreset?,
        quickTtsKey: String?,
    ) -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val haptic = LocalHapticFeedback.current

    var expanded by remember { mutableStateOf(false) }
    var stepIndex by remember { mutableIntStateOf(0) } // 0 = overview, 1 = optional quick model setup

    // Optional quick-setup state (user can skip freely)
    var selectedLlmPreset by remember { mutableStateOf(ModelProviderPresets.LLM_PRESETS.first()) }
    var llmApiKey by remember { mutableStateOf("") }
    var showLlmKey by remember { mutableStateOf(false) }
    var selectedTtsPreset by remember { mutableStateOf(ModelProviderPresets.TTS_PRESETS.first()) }
    var ttsApiKey by remember { mutableStateOf("") }
    var showTtsKey by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF14110D)),
    ) {
        val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        // Compact brand strip height (~58dp content, roughly matching the original primary button height)
        val compactBrandHeight = statusBarTop + 62.dp
        val heroBrandHeight = maxHeight * 0.54f

        val topBrandHeight by animateDpAsState(
            targetValue = if (expanded) compactBrandHeight else heroBrandHeight,
            animationSpec = tween(durationMillis = 520, easing = SondyMotion.Emphasized),
            label = "onboardingBrandHeight",
        )
        val wordmarkWidth by animateDpAsState(
            targetValue = if (expanded) 96.dp else 216.dp,
            animationSpec = tween(durationMillis = 480, easing = SondyMotion.Emphasized),
            label = "onboardingWordmarkWidth",
        )
        val taglineAlpha by animateFloatAsState(
            targetValue = if (expanded) 0f else 1f,
            animationSpec = tween(durationMillis = 240, easing = SondyMotion.Emphasized),
            label = "onboardingTaglineAlpha",
        )

        // Full-bleed fluid background behind the top brand strip
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(topBrandHeight + 36.dp),
        ) {
            FluidRippleMeshBackground(modifier = Modifier.fillMaxSize())
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color(0x140E0B08),
                            0.65f to Color(0x280E0B08),
                            1.0f to Color(0x660E0B08),
                        ),
                    ),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(topBrandHeight)
                    .statusBarsPadding()
                    .padding(horizontal = 24.dp),
                contentAlignment = if (expanded) Alignment.CenterStart else Alignment.CenterStart,
            ) {
                Column(
                    verticalArrangement = Arrangement.Center,
                ) {
                    SondyWordmark(width = wordmarkWidth, forceLightInk = true)
                    if (taglineAlpha > 0.01f) {
                        Spacer(Modifier.height(20.dp * taglineAlpha))
                        Text(
                            text = "把小说，读给你听。",
                            fontFamily = type.serifFamily,
                            fontSize = 22.sp,
                            lineHeight = 31.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFFF4F0E7),
                            modifier = Modifier.alpha(taglineAlpha),
                        )
                    }
                }
            }
        }

        // Overlapping Paper Sheet that naturally rises upward when entering onboarding
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .padding(top = (topBrandHeight - 24.dp).coerceAtLeast(statusBarTop + 54.dp)),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = colors.paper,
            shadowElevation = 10.dp,
        ) {
            AnimatedContent(
                targetState = if (!expanded) -1 else stepIndex,
                transitionSpec = {
                    if (targetState > initialState) {
                        (fadeIn(tween(260, easing = SondyMotion.Emphasized)) +
                            slideInHorizontally(tween(300, easing = SondyMotion.Emphasized)) { it / 6 }) togetherWith
                            fadeOut(tween(180))
                    } else {
                        (fadeIn(tween(260, easing = SondyMotion.Emphasized)) +
                            slideInHorizontally(tween(300, easing = SondyMotion.Emphasized)) { -it / 6 }) togetherWith
                            fadeOut(tween(180))
                    }
                },
                label = "onboardingSheetStage",
            ) { stage ->
                when (stage) {
                    -1 -> {
                        // Phase 0: Clean editorial welcome sheet
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .navigationBarsPadding()
                                .padding(horizontal = 24.dp, vertical = 32.dp),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = "欢迎来到 Sondy",
                                fontFamily = type.serifFamily,
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.ink,
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "开源、本地优先的 AI 多角色有声书工坊。无需账号，一切从你的书库开始。",
                                style = type.sub.copy(lineHeight = 22.sp),
                                color = colors.ink2,
                                modifier = Modifier.widthIn(max = 320.dp),
                            )
                            Spacer(Modifier.height(28.dp))

                            val btnBg = if (colors.isDark) Color(0xFFF4F0E7) else Color(0xFF191510)
                            val btnFg = if (colors.isDark) Color(0xFF191510) else Color(0xFFF4F0E7)
                            val btnInteraction = remember { MutableInteractionSource() }
                            val btnPressed by btnInteraction.collectIsPressedAsState()
                            val btnScale by animateFloatAsState(
                                targetValue = if (btnPressed) 0.96f else 1f,
                                animationSpec = SondyMotion.bouncySpring(),
                                label = "startGuideScale",
                            )
                            Surface(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    expanded = true
                                    stepIndex = 0
                                },
                                interactionSource = btnInteraction,
                                shape = CircleShape,
                                color = btnBg,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .scale(btnScale),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                ) {
                                    Text(
                                        text = "开始使用",
                                        fontFamily = type.sansFamily,
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = btnFg,
                                    )
                                    SondyIcon(SondyIconName.Chevron, size = 16.dp, tint = btnFg)
                                }
                            }

                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = "跳过引导，直接进入书库",
                                style = type.caption.copy(fontWeight = FontWeight.Medium),
                                color = colors.ink3,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CircleShape)
                                    .clickable { onComplete(null, null, null, null) }
                                    .padding(vertical = 8.dp),
                            )
                        }
                    }

                    0 -> {
                        // Phase 1, Step 1: Concise 3-pillar overview
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .navigationBarsPadding()
                                .padding(horizontal = 24.dp, vertical = 22.dp),
                        ) {
                            OnboardingStepIndicator(current = 0, total = 2)
                            Spacer(Modifier.height(18.dp))
                            Text(
                                text = "三步开启本地听书",
                                fontFamily = type.serifFamily,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.ink,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "所有小说原文、音频与密钥仅保存在本机。",
                                style = type.sub,
                                color = colors.ink3,
                            )
                            Spacer(Modifier.height(22.dp))

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(18.dp),
                            ) {
                                OnboardingFeatureRow(
                                    icon = SondyIconName.Book,
                                    title = "导入本地 TXT",
                                    body = "自动识别章节结构与编码，书库、进度与导出音频始终留在设备本地。",
                                )
                                HorizontalDivider(color = colors.line)
                                OnboardingFeatureRow(
                                    icon = SondyIconName.Model,
                                    title = "直连自备模型",
                                    body = "自由接入 DeepSeek、阿里云百炼、OpenAI 或本地 Ollama，API 密钥通过硬件级 Keystore 加密存储。",
                                )
                                HorizontalDivider(color = colors.line)
                                OnboardingFeatureRow(
                                    icon = SondyIconName.Mic,
                                    title = "开放音色生态",
                                    body = "内置 54 款精选有声书音色，支持自动选角、自定义编辑，以及 .sondyvoice 音色包导入与分享。",
                                )
                            }

                            Spacer(Modifier.height(16.dp))
                            SondyButton(
                                text = "快速配置模型",
                                style = ButtonStyle.PRIMARY,
                                onClick = { stepIndex = 1 },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "稍后再配置，先进入应用",
                                style = type.caption.copy(fontWeight = FontWeight.Medium),
                                color = colors.ink3,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CircleShape)
                                    .clickable { onComplete(null, null, null, null) }
                                    .padding(vertical = 8.dp),
                            )
                        }
                    }

                    else -> {
                        // Phase 1, Step 2: Optional lightweight quick model setup
                        val hasAnyInput = llmApiKey.isNotBlank() ||
                            !selectedLlmPreset.requiresApiKey ||
                            ttsApiKey.isNotBlank()
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .navigationBarsPadding()
                                .imePadding()
                                .padding(horizontal = 24.dp, vertical = 22.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OnboardingStepIndicator(current = 1, total = 2)
                                Text(
                                    text = "返回上一步",
                                    style = type.caption.copy(fontWeight = FontWeight.Medium),
                                    color = colors.ink3,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { stepIndex = 0 }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                            Spacer(Modifier.height(16.dp))
                            Text(
                                text = "接入模型服务",
                                fontFamily = type.serifFamily,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.ink,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "可现在填写，也可以留空跳过，随时在「工坊 → 模型管理」中完善。",
                                style = type.caption.copy(lineHeight = 18.sp),
                                color = colors.ink3,
                            )
                            Spacer(Modifier.height(18.dp))

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(18.dp),
                            ) {
                                // LLM Quick Setup
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "文本分析模型（LLM · 用于多角色剧本标注）",
                                        style = type.caption.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.ink2,
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        ModelProviderPresets.LLM_PRESETS.forEach { preset ->
                                            val active = selectedLlmPreset.id == preset.id
                                            Surface(
                                                onClick = { selectedLlmPreset = preset },
                                                shape = CircleShape,
                                                color = if (active) colors.ink else colors.surface,
                                                border = if (active) null else BorderStroke(1.dp, colors.line),
                                            ) {
                                                Text(
                                                    text = preset.displayName,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = if (active) colors.paper else colors.ink2,
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                                )
                                            }
                                        }
                                    }
                                    if (selectedLlmPreset.requiresApiKey) {
                                        OutlinedTextField(
                                            value = llmApiKey,
                                            onValueChange = { llmApiKey = it },
                                            label = { Text("${selectedLlmPreset.displayName} API Key（可选）") },
                                            placeholder = { Text("sk-…") },
                                            singleLine = true,
                                            visualTransformation = if (showLlmKey) VisualTransformation.None else PasswordVisualTransformation(),
                                            trailingIcon = {
                                                IconButton(onClick = { showLlmKey = !showLlmKey }) {
                                                    SondyIcon(
                                                        if (showLlmKey) SondyIconName.EyeOff else SondyIconName.Eye,
                                                        size = 18.dp,
                                                        tint = colors.ink3,
                                                    )
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    } else {
                                        Text(
                                            text = "本机地址：${selectedLlmPreset.baseUrl}（模型 ${selectedLlmPreset.defaultModel}，无需密钥）",
                                            style = type.caption,
                                            color = colors.ink3,
                                        )
                                    }
                                }

                                HorizontalDivider(color = colors.line)

                                // TTS Quick Setup
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "语音合成模型（TTS · 用于生成有声书音频）",
                                        style = type.caption.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.ink2,
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        ModelProviderPresets.TTS_PRESETS.forEach { preset ->
                                            val active = selectedTtsPreset.id == preset.id
                                            Surface(
                                                onClick = { selectedTtsPreset = preset },
                                                shape = CircleShape,
                                                color = if (active) colors.ink else colors.surface,
                                                border = if (active) null else BorderStroke(1.dp, colors.line),
                                            ) {
                                                Text(
                                                    text = preset.displayName,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = if (active) colors.paper else colors.ink2,
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                                )
                                            }
                                        }
                                    }
                                    OutlinedTextField(
                                        value = ttsApiKey,
                                        onValueChange = { ttsApiKey = it },
                                        label = { Text("${selectedTtsPreset.displayName} API Key（可选）") },
                                        placeholder = { Text("sk-…") },
                                        singleLine = true,
                                        visualTransformation = if (showTtsKey) VisualTransformation.None else PasswordVisualTransformation(),
                                        trailingIcon = {
                                            IconButton(onClick = { showTtsKey = !showTtsKey }) {
                                                SondyIcon(
                                                    if (showTtsKey) SondyIconName.EyeOff else SondyIconName.Eye,
                                                    size = 18.dp,
                                                    tint = colors.ink3,
                                                )
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }

                            Spacer(Modifier.height(14.dp))
                            SondyButton(
                                text = if (hasAnyInput) "保存并进入 Sondy" else "进入 Sondy",
                                style = ButtonStyle.PRIMARY,
                                onClick = {
                                    onComplete(
                                        if (llmApiKey.isNotBlank() || !selectedLlmPreset.requiresApiKey) selectedLlmPreset else null,
                                        llmApiKey.ifBlank { null },
                                        if (ttsApiKey.isNotBlank()) selectedTtsPreset else null,
                                        ttsApiKey.ifBlank { null },
                                    )
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "暂不配置，直接进入",
                                style = type.caption.copy(fontWeight = FontWeight.Medium),
                                color = colors.ink3,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CircleShape)
                                    .clickable { onComplete(null, null, null, null) }
                                    .padding(vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingStepIndicator(current: Int, total: Int) {
    val colors = SondyTheme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(total) { idx ->
            val active = idx == current
            Box(
                modifier = Modifier
                    .height(4.dp)
                    .width(if (active) 24.dp else 8.dp)
                    .clip(CircleShape)
                    .background(if (active) colors.accent else colors.line2),
            )
        }
    }
}

@Composable
private fun OnboardingFeatureRow(
    icon: SondyIconName,
    title: String,
    body: String,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.accentSoft),
            contentAlignment = Alignment.Center,
        ) {
            SondyIcon(icon, size = 18.dp, tint = colors.accent)
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = type.head.copy(fontSize = 15.5.sp),
                color = colors.ink,
            )
            Text(
                text = body,
                style = type.caption.copy(lineHeight = 19.sp),
                color = colors.ink2,
            )
        }
    }
}

@Composable
fun FluidRippleMeshBackground(
    modifier: Modifier = Modifier,
) {
    ResonanceFluidBackground(
        palette = SondyFluidPalettes.LoginInk,
        modifier = modifier,
    )
}
