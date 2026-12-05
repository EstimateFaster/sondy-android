package sondy.fasite.bluebridge.ui

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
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
    val haptic = LocalHapticFeedback.current
    var showTerms by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper),
    ) {
        // Top 54% Brand Panel with Apple Music-inspired fluid liquid ripple mesh
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.54f),
            contentAlignment = Alignment.CenterStart,
        ) {
            FluidRippleMeshBackground(modifier = Modifier.fillMaxSize())
            // Subtle bottom-left reading scrim for effortless white wordmark legibility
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
                        text = "《用户服务协议》",
                        style = type.caption.copy(textDecoration = TextDecoration.Underline),
                        color = colors.ink3,
                        modifier = Modifier
                            .clickable { showTerms = true }
                            .padding(vertical = 4.dp, horizontal = 2.dp),
                    )
                    Text(text = " 与 ", style = type.caption, color = colors.ink3)
                    Text(
                        text = "《隐私政策》",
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
            document = SondyLegalDocuments.termsOfService,
            onDismiss = { showTerms = false },
        )
    }

    if (showPrivacy) {
        LegalDocumentSheet(
            document = SondyLegalDocuments.privacyPolicy,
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
    document: LegalDocument,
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
                .heightIn(max = 560.dp)
                .navigationBarsPadding()
                .padding(horizontal = 22.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(text = document.title, fontFamily = type.serifFamily, fontSize = 22.sp, color = colors.ink)
            Text(
                text = "版本 ${document.version} · 生效日期：${document.effectiveDate}",
                style = type.caption,
                color = colors.ink3,
            )
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.accentSoft,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = document.summaryHighlight,
                    style = type.caption.copy(lineHeight = 19.sp),
                    color = colors.ink,
                    modifier = Modifier.padding(12.dp),
                )
            }
            document.sections.forEach { sec ->
                Text(
                    text = "${sec.number}  ${sec.title}",
                    fontFamily = type.serifFamily,
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.ink,
                )
                sec.paragraphs.forEach { p ->
                    Text(text = p, style = type.body.copy(fontSize = 14.sp, lineHeight = 22.sp), color = colors.ink2)
                }
            }
            Spacer(Modifier.height(8.dp))
            SondyButton(text = "我已阅读并了解", onClick = onDismiss, style = ButtonStyle.PRIMARY, modifier = Modifier.fillMaxWidth())
        }
    }
}

/**
 * Apple Music-inspired organic fluid mesh + liquid ripple background for the Login hero.
 * Uses GPU-accelerated AGSL RuntimeShader on Android 13+ (API 33+) and a silky multi-layer
 * drifting radial mesh fallback on Android 12 (API 31-32).
 */
@Composable
fun FluidRippleMeshBackground(
    modifier: Modifier = Modifier,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        FluidRippleAgslCanvas(modifier = modifier)
    } else {
        FluidRippleMeshFallback(modifier = modifier)
    }
}

private const val FLUID_RIPPLE_AGSL = """
    uniform float2 resolution;
    uniform float time;

    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / max(resolution, float2(1.0, 1.0));
        float aspect = resolution.x / max(resolution.y, 1.0);
        float2 p = float2((uv.x - 0.5) * aspect, uv.y - 0.5);

        float t = time * 0.42;

        // Organic liquid domain warp (Apple Music fluid mesh feel)
        float2 q = p;
        q.x += 0.22 * sin(p.y * 2.6 + t * 1.15) + 0.12 * cos(p.x * 3.4 - t * 0.85);
        q.y += 0.22 * cos(p.x * 2.4 - t * 0.95) + 0.12 * sin(p.y * 3.1 + t * 0.75);

        // Two drifting fluid ripple centers creating soft interference swells
        float2 c1 = float2(0.32 * aspect + 0.14 * sin(t * 0.7), -0.14 + 0.12 * cos(t * 0.6));
        float2 c2 = float2(-0.18 * aspect + 0.16 * cos(t * 0.55), 0.26 + 0.10 * sin(t * 0.8));
        float d1 = length(q - c1);
        float d2 = length(q - c2);

        float ripple1 = sin(d1 * 11.5 - t * 2.4) * exp(-d1 * 1.65);
        float ripple2 = sin(d2 * 9.5 - t * 1.9 + 1.4) * exp(-d2 * 1.55);
        float wave = 0.5 + 0.5 * clamp((ripple1 * 0.65 + ripple2 * 0.55), -1.0, 1.0);

        // Smooth orbiting mesh aura blobs
        float b1 = smoothstep(1.15, 0.08, length(q - float2(0.28 * aspect + 0.22 * sin(t * 0.62), -0.18 + 0.16 * cos(t * 0.48))));
        float b2 = smoothstep(1.10, 0.05, length(q - float2(-0.30 * aspect + 0.20 * cos(t * 0.51), 0.28 + 0.18 * sin(t * 0.66))));
        float b3 = smoothstep(0.95, 0.05, length(q - float2(0.05 * aspect + 0.26 * sin(t * 0.44 + 2.1), 0.08 + 0.20 * cos(t * 0.58))));

        // Resonance rich nocturnal palette: Obsidian Ink, Terracotta, Warm Amber, Deep Pine
        float3 colInk = float3(0.075, 0.062, 0.052);
        float3 colTerracotta = float3(0.45, 0.20, 0.12);
        float3 colAmber = float3(0.62, 0.37, 0.21);
        float3 colPine = float3(0.11, 0.24, 0.19);

        float3 col = colInk;
        col = mix(col, colTerracotta, clamp(b1 * 0.78, 0.0, 1.0));
        col = mix(col, colPine, clamp(b2 * 0.72, 0.0, 1.0));
        col = mix(col, colAmber, clamp(b3 * 0.52 * wave, 0.0, 1.0));

        // Subtle luminous liquid caustic highlight along gentle ripple crests
        float caustic = pow(clamp(wave, 0.0, 1.0), 3.2) * (0.20 + 0.28 * b1);
        col += float3(0.92, 0.76, 0.62) * caustic * 0.24;

        // Soft editorial vignette keeping left wordmark crisp
        float vig = smoothstep(1.35, 0.25, length(p * float2(0.85, 1.05)));
        col *= (0.76 + 0.24 * vig);

        return half4(half3(clamp(col, 0.0, 1.0)), 1.0);
    }
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun FluidRippleAgslCanvas(modifier: Modifier = Modifier) {
    val shader = remember {
        runCatching { RuntimeShader(FLUID_RIPPLE_AGSL) }.getOrNull()
    }
    if (shader == null) {
        FluidRippleMeshFallback(modifier = modifier)
        return
    }
    var elapsedSec by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var startNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (startNanos == 0L) startNanos = frameNanos
                elapsedSec = ((frameNanos - startNanos) / 1_000_000_000f) % 3600f
            }
        }
    }
    Canvas(modifier = modifier.background(Color(0xFF13100D))) {
        shader.setFloatUniform("resolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        shader.setFloatUniform("time", elapsedSec)
        drawRect(brush = ShaderBrush(shader))
    }
}

@Composable
private fun FluidRippleMeshFallback(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "fluidMeshFallback")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 16_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "fluidPhase",
    )
    Canvas(modifier = modifier.background(Color(0xFF13100D))) {
        val w = size.width
        val h = size.height
        val maxDim = size.maxDimension

        // Blob 1: Warm Terracotta liquid glow
        val c1 = Offset(
            x = w * (0.78f + 0.12f * sin(phase)),
            y = h * (0.28f + 0.10f * cos(phase * 0.8f)),
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x8899482C), Color(0x336E311C), Color.Transparent),
                center = c1,
                radius = maxDim * 0.78f,
            ),
        )

        // Blob 2: Deep Pine Velvet swell
        val c2 = Offset(
            x = w * (0.22f + 0.14f * cos(phase * 0.7f)),
            y = h * (0.76f + 0.10f * sin(phase * 0.9f)),
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x88245241), Color(0x2A183B2E), Color.Transparent),
                center = c2,
                radius = maxDim * 0.74f,
            ),
        )

        // Blob 3: Soft Amber Silk ripple highlight
        val c3 = Offset(
            x = w * (0.56f + 0.18f * sin(phase * 1.1f + 1.7f)),
            y = h * (0.54f + 0.14f * cos(phase * 0.85f + 0.9f)),
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x66C48453), Color(0x228C542F), Color.Transparent),
                center = c3,
                radius = maxDim * 0.56f,
            ),
        )
    }
}
