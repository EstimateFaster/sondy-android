package sondy.fasite.bluebridge.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import sondy.fasite.bluebridge.BuildConfig
import sondy.fasite.bluebridge.designsystem.*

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WelcomeAuthScreen(
    authBusy: Boolean,
    awaitingBrowserOAuth: Boolean = false,
    authError: String?,
    onStartGitHubLogin: () -> Unit,
    onCancelWaiting: () -> Unit = {},
    onDismissError: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val heroBg = if (colors.isDark) Color(0xFF0F0D0A) else Color(0xFF191510)
    val haptic = LocalHapticFeedback.current
    var showTerms by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }
    val rippleTransition = rememberInfiniteTransition(label = "authAcoustic")
    val ripplePhase by rippleTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ripplePhase",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper),
    ) {
        // Top 54% Brand Ink Panel with subtle living acoustic ripples
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.54f)
                .background(heroBg),
            contentAlignment = Alignment.CenterStart,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val origin = Offset(size.width * 0.86f, size.height * 0.34f)
                val maxR = size.maxDimension * 0.72f
                repeat(3) { idx ->
                    val p = (ripplePhase + idx / 3f) % 1f
                    val radius = maxR * (0.16f + 0.84f * p)
                    val alpha = (1f - p) * 0.14f
                    drawCircle(
                        color = Color(0xFFD98B6A).copy(alpha = alpha),
                        radius = radius,
                        center = origin,
                        style = Stroke(width = 1.2.dp.toPx()),
                    )
                }
            }
            SondyRevealBlock(
                delayMillis = 40,
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 24.dp),
            ) {
                Column(verticalArrangement = Arrangement.Center) {
                    SondyWordmark(width = 216.dp, forceLightInk = true)
                    Spacer(Modifier.height(22.dp))
                    Text(
                        text = "把小说，读给你听。",
                        fontFamily = type.serifFamily,
                        fontSize = 22.sp,
                        lineHeight = 31.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFFF4F0E7),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "多角色有声剧 · 本地优先私密书库",
                        style = type.caption,
                        color = Color(0x99F4F0E7),
                    )
                    if (BuildConfig.ENABLE_DEBUG_TOOLS) {
                        Spacer(Modifier.height(14.dp))
                        Surface(
                            shape = CircleShape,
                            color = Color(0x26F4F0E7),
                        ) {
                            Text(
                                text = "DEBUG · ${BuildConfig.APP_LINK_HOST}",
                                style = type.mono.copy(fontSize = 11.sp),
                                color = Color(0xD9F4F0E7),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }

        // Overlapping Paper Login Sheet
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.46f)
                .offset(y = (-24).dp),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = colors.paper,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .padding(horizontal = 22.dp, vertical = 30.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = "登录",
                    fontFamily = type.serifFamily,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.ink,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "使用 GitHub 账号登录。作品与音频仍只保存在本机。",
                    style = type.sub,
                    color = colors.ink2,
                    modifier = Modifier.widthIn(max = 310.dp),
                )
                Spacer(Modifier.height(24.dp))

                val ghBg = if (colors.isDark) Color(0xFFF4F0E7) else Color(0xFF191510)
                val ghFg = if (colors.isDark) Color(0xFF191510) else Color(0xFFF4F0E7)
                val ghInteraction = remember { MutableInteractionSource() }
                val ghPressed by ghInteraction.collectIsPressedAsState()
                val ghScale by animateFloatAsState(
                    targetValue = if (ghPressed && !authBusy) 0.96f else 1f,
                    animationSpec = SondyMotion.bouncySpring(),
                    label = "ghScale",
                )
                Surface(
                    onClick = {
                        if (!authBusy) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onStartGitHubLogin()
                        }
                    },
                    enabled = !authBusy,
                    interactionSource = ghInteraction,
                    shape = CircleShape,
                    color = ghBg,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .scale(ghScale),
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    ) {
                        if (authBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = ghFg,
                            )
                        } else {
                            SondyIcon(name = SondyIconName.Github, size = 19.dp, tint = ghFg)
                        }
                        Text(
                            text = if (authBusy) "正在跳转授权…" else "使用 GitHub 登录",
                            fontFamily = type.sansFamily,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ghFg,
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    text = if (awaitingBrowserOAuth) {
                        "等待浏览器授权返回… 如已关闭浏览器可点击上方重新发起"
                    } else {
                        "首次使用需在浏览器中完成 GitHub 授权"
                    },
                    style = type.caption,
                    color = colors.ink3,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (awaitingBrowserOAuth) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "取消等待",
                        style = type.caption.copy(textDecoration = TextDecoration.Underline),
                        color = colors.accent,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onCancelWaiting() }
                            .padding(vertical = 4.dp),
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "《服务条款》",
                        style = type.caption.copy(textDecoration = TextDecoration.Underline),
                        color = colors.ink3,
                        modifier = Modifier
                            .clickable { showTerms = true }
                            .padding(vertical = 4.dp, horizontal = 2.dp),
                    )
                    Text(text = " 与 ", style = type.caption, color = colors.ink3)
                    Text(
                        text = "《隐私说明》",
                        style = type.caption.copy(textDecoration = TextDecoration.Underline),
                        color = colors.ink3,
                        modifier = Modifier
                            .clickable { showPrivacy = true }
                            .padding(vertical = 4.dp, horizontal = 2.dp),
                    )
                }
            }
        }
    }

    if (authError != null) {
        AlertDialog(
            onDismissRequest = onDismissError,
            containerColor = colors.surface2,
            title = {
                Text("登录未完成", fontFamily = type.serifFamily, fontSize = 21.sp, color = colors.ink)
            },
            text = {
                Text(authError, style = type.sub, color = colors.ink2)
            },
            dismissButton = {
                TextButton(onClick = onDismissError) {
                    Text("取消", color = colors.ink2)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onDismissError()
                    onStartGitHubLogin()
                }) {
                    Text("重试", color = colors.accent, fontWeight = FontWeight.SemiBold)
                }
            },
        )
    }

    if (showTerms) {
        LegalDocumentSheet(
            title = "服务条款",
            paragraphs = listOf(
                "Sondy 是一款本地优先的有声书生成工具。你导入的 TXT 小说、生成的剧本、音频与工程文件仅保存在本机。",
                "账户、订阅权益与使用额度等必要业务数据由 Sondy 服务端处理，不包含作品内容。",
                "使用内置模型生成时，待处理的文本会发送至对应的模型服务，请勿视为完全离线。",
                "订阅包含对应档位的使用额度，额度不是现金、代币或可提现余额。",
                "订阅到期后，你仍然可以收听和导出已经生成的本地音频。",
            ),
            onDismiss = { showTerms = false },
        )
    }

    if (showPrivacy) {
        LegalDocumentSheet(
            title = "隐私说明",
            paragraphs = listOf(
                "GitHub 登录仅用于识别账户，不读取仓库、Issue 或私有数据。",
                "作品与音频只写入本机存储；卸载应用或清除数据会一并删除，且没有云端备份。",
                "账户、订阅与使用额度数据由 Sondy 服务端保存，不包含作品内容。",
                "自定义模型的 API 密钥保存在本机 Android Keystore 加密存储中，不会上传至 Sondy。",
            ),
            onDismiss = { showPrivacy = false },
        )
    }
}

@Composable
fun AuthWelcomeSuccessOverlay(
    userName: String,
    onDone: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val badgeScale = remember { Animatable(0.55f) }
    LaunchedEffect(userName) {
        badgeScale.animateTo(1f, animationSpec = SondyMotion.bouncySpring())
        delay(620L)
        onDone()
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            SondyWordmark(width = 160.dp)
            Spacer(Modifier.height(22.dp))
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .graphicsLayer {
                        scaleX = badgeScale.value
                        scaleY = badgeScale.value
                    }
                    .clip(CircleShape)
                    .background(colors.accentSoft)
                    .border(1.dp, colors.line2, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                SondyIcon(name = SondyIconName.Check, size = 26.dp, tint = colors.accent, strokeWidth = 2f)
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = "欢迎回来，$userName",
                fontFamily = type.serifFamily,
                fontSize = 23.sp,
                color = colors.ink,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LegalDocumentSheet(
    title: String,
    paragraphs: List<String>,
    onDismiss: () -> Unit,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface2,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(text = title, fontFamily = type.serifFamily, fontSize = 22.sp, color = colors.ink)
            paragraphs.forEach { p ->
                Text(text = p, style = type.body, color = colors.ink2)
            }
            Spacer(Modifier.height(8.dp))
            SondyButton(text = "知道了", onClick = onDismiss, style = ButtonStyle.PRIMARY, modifier = Modifier.fillMaxWidth())
        }
    }
}
