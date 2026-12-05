package sondy.fasite.bluebridge.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import sondy.fasite.bluebridge.R
import sondy.fasite.bluebridge.data.cover.CoverLayout
import sondy.fasite.bluebridge.data.cover.CoverSpec
import sondy.fasite.bluebridge.network.dto.PlanId
import java.io.File
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/**
 * Exact untouched Sondy wordmark asset (assets/sondy-logo-trim.png, 1473x620).
 * Preserves full strokes with zero clipping; tints cleanly for light/dark & ink surfaces.
 */
@Composable
fun SondyWordmark(
    width: Dp,
    modifier: Modifier = Modifier,
    forceLightInk: Boolean = false,
) {
    val colors = SondyTheme.colors
    val tintColor = if (forceLightInk) Color(0xFFF4F0E7) else colors.ink
    Image(
        painter = painterResource(id = R.drawable.sondy_logo_trim),
        contentDescription = "Sondy",
        contentScale = ContentScale.Fit,
        colorFilter = ColorFilter.tint(tintColor),
        modifier = modifier
            .width(width)
            .aspectRatio(1473f / 620f),
    )
}

/**
 * Procedural Resonance Book Cover (3dp editorial corner radius, 12 palettes × 8 layouts)
 * with local image override.
 */
@Composable
fun SondyBookCover(
    title: String,
    cover: CoverSpec,
    modifier: Modifier = Modifier,
    author: String = "",
    aspectRatio: Float = 3f / 4f,
) {
    val palette = cover.palette
    val bg = Color(palette.bgHex)
    val ink = Color(palette.inkHex)
    val shape = RoundedCornerShape(SondyDimens.RadiusCover)
    val type = SondyTheme.typography
    val safeTitle = title.ifBlank { "未命名" }
    val safeAuthor = author.ifBlank { "SONDY" }.uppercase()

    BoxWithConstraints(
        modifier = modifier
            .aspectRatio(aspectRatio)
            .shadow(elevation = 3.dp, shape = shape, clip = false)
            .clip(shape)
            .background(bg)
            .semantics { contentDescription = "《$safeTitle》封面" },
    ) {
        val w = maxWidth.value.coerceAtLeast(36f)
        val hasImage = !cover.imagePath.isNullOrBlank() && File(cover.imagePath!!).exists()
        if (hasImage) {
            AsyncImage(
                model = File(cover.imagePath!!),
                contentDescription = "《$safeTitle》封面",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            return@BoxWithConstraints
        }

        val padH = (w * 0.11f).dp
        val padV = (w * 0.12f).dp
        val titleSize = (w * 0.125f).coerceIn(8f, 34f).sp
        val authorSize = (w * 0.038f).coerceIn(5.5f, 11f).sp
        val markSize = (w * 0.036f).coerceIn(5.5f, 10f).sp

        when (cover.layout) {
            CoverLayout.FRAME -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding((w * 0.075f).dp)
                        .border(1.dp, ink.copy(alpha = 0.42f)),
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = padH, vertical = padV),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Box(modifier = Modifier.width((w * 0.26f).dp).height(1.dp).background(ink.copy(alpha = 0.5f)))
                    Text(
                        text = safeTitle,
                        color = ink,
                        fontFamily = type.serifFamily,
                        fontSize = (w * 0.118f).coerceIn(8f, 30f).sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = safeAuthor,
                        color = ink.copy(alpha = 0.72f),
                        fontFamily = type.sansFamily,
                        fontSize = authorSize,
                        letterSpacing = 1.4.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            CoverLayout.BAND -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(0.26f)
                            .align(Alignment.Center)
                            .offset(y = (w * 0.04f).dp)
                            .background(ink.copy(alpha = 0.92f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = safeTitle,
                            color = bg,
                            fontFamily = type.serifFamily,
                            fontSize = (w * 0.12f).coerceIn(8f, 30f).sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = padH),
                        )
                    }
                    Text(
                        text = safeAuthor,
                        color = ink.copy(alpha = 0.72f),
                        fontFamily = type.sansFamily,
                        fontSize = authorSize,
                        letterSpacing = 1.4.sp,
                        maxLines = 1,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = padH, vertical = padV),
                    )
                }
            }
            CoverLayout.SEAL -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = padH, vertical = padV),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "SONDY",
                        color = ink.copy(alpha = 0.6f),
                        fontFamily = type.serifFamily,
                        fontSize = markSize,
                        letterSpacing = 1.8.sp,
                    )
                    Box(
                        modifier = Modifier
                            .size((w * 0.34f).dp)
                            .border(1.dp, ink.copy(alpha = 0.85f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = safeTitle.take(1),
                            color = ink,
                            fontFamily = type.serifFamily,
                            fontSize = (w * 0.18f).coerceIn(10f, 44f).sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Text(
                        text = safeTitle,
                        color = ink,
                        fontFamily = type.serifFamily,
                        fontSize = (w * 0.11f).coerceIn(7.5f, 26f).sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            CoverLayout.VERTICAL -> {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = padH, vertical = padV),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(modifier = Modifier.width((w * 0.22f).dp).height(1.dp).background(ink.copy(alpha = 0.5f)))
                        Text(
                            text = safeAuthor,
                            color = ink.copy(alpha = 0.72f),
                            fontFamily = type.sansFamily,
                            fontSize = authorSize,
                            maxLines = 1,
                        )
                        Text(
                            text = "SONDY",
                            color = ink.copy(alpha = 0.55f),
                            fontFamily = type.serifFamily,
                            fontSize = markSize,
                            letterSpacing = 1.5.sp,
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        safeTitle.take(6).forEach { ch ->
                            Text(
                                text = ch.toString(),
                                color = ink,
                                fontFamily = type.serifFamily,
                                fontSize = (w * 0.115f).coerceIn(7f, 26f).sp,
                                fontWeight = FontWeight.SemiBold,
                                lineHeight = (w * 0.135f).coerceIn(8f, 30f).sp,
                            )
                        }
                    }
                }
            }
            CoverLayout.TOP -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = padH, vertical = padV),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy((w * 0.07f).dp)) {
                        Text(
                            text = safeTitle,
                            color = ink,
                            fontFamily = type.serifFamily,
                            fontSize = titleSize,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Box(modifier = Modifier.width((w * 0.28f).dp).height(1.dp).background(ink.copy(alpha = 0.5f)))
                    }
                    Text(
                        text = safeAuthor,
                        color = ink.copy(alpha = 0.72f),
                        fontFamily = type.sansFamily,
                        fontSize = authorSize,
                        letterSpacing = 1.3.sp,
                        maxLines = 1,
                    )
                }
            }
            CoverLayout.BOTTOM -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = padH, vertical = padV),
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Box(modifier = Modifier.width((w * 0.28f).dp).height(1.dp).background(ink.copy(alpha = 0.5f)))
                    Spacer(Modifier.height((w * 0.06f).dp))
                    Text(
                        text = safeTitle,
                        color = ink,
                        fontFamily = type.serifFamily,
                        fontSize = titleSize,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height((w * 0.04f).dp))
                    Text(
                        text = safeAuthor,
                        color = ink.copy(alpha = 0.72f),
                        fontFamily = type.sansFamily,
                        fontSize = authorSize,
                        letterSpacing = 1.3.sp,
                        maxLines = 1,
                    )
                }
            }
            CoverLayout.LEFT -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = padH, vertical = padV),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy((w * 0.07f).dp)) {
                        Box(modifier = Modifier.width((w * 0.26f).dp).height(1.dp).background(ink.copy(alpha = 0.5f)))
                        Text(
                            text = safeTitle,
                            color = ink,
                            fontFamily = type.serifFamily,
                            fontSize = titleSize,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = safeAuthor,
                            color = ink.copy(alpha = 0.72f),
                            fontFamily = type.sansFamily,
                            fontSize = authorSize,
                            maxLines = 1,
                        )
                        Text(
                            text = "SONDY",
                            color = ink.copy(alpha = 0.55f),
                            fontFamily = type.serifFamily,
                            fontSize = markSize,
                            letterSpacing = 1.6.sp,
                        )
                    }
                }
            }
            CoverLayout.CENTER -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = padH, vertical = padV),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = "SONDY",
                        color = ink.copy(alpha = 0.6f),
                        fontFamily = type.serifFamily,
                        fontSize = markSize,
                        letterSpacing = 1.8.sp,
                    )
                    Spacer(Modifier.height((w * 0.07f).dp))
                    Text(
                        text = safeTitle,
                        color = ink,
                        fontFamily = type.serifFamily,
                        fontSize = (w * 0.135f).coerceIn(8f, 34f).sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height((w * 0.07f).dp))
                    Box(modifier = Modifier.width((w * 0.36f).dp).height(1.dp).background(ink.copy(alpha = 0.5f)))
                    Spacer(Modifier.height((w * 0.06f).dp))
                    Text(
                        text = safeAuthor,
                        color = ink.copy(alpha = 0.72f),
                        fontFamily = type.sansFamily,
                        fontSize = authorSize,
                        letterSpacing = 1.4.sp,
                        maxLines = 1,
                    )
                }
            }
        }

        // Tactile printed hardcover spine crease & paper-edge highlight
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.11f)
                .align(Alignment.CenterStart)
                .background(
                    Brush.horizontalGradient(
                        0.0f to Color.Black.copy(alpha = 0.16f),
                        0.28f to Color.White.copy(alpha = 0.14f),
                        0.55f to Color.Black.copy(alpha = 0.06f),
                        1.0f to Color.Transparent,
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(0.75.dp, Color.White.copy(alpha = 0.12f), shape),
        )
    }
}

/**
 * Exact Material 3 Expressive Wavy Progress Bar ported from Prototype ui.js:
 * period = 34dp, amplitude = 3.1dp, edge taper = sin(x/w * PI)^0.55, stroke = 5dp round.
 */
@Composable
fun WavyProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 30.dp,
    onInkPanel: Boolean = true,
    animated: Boolean = true,
) {
    val colors = SondyTheme.colors
    val trackColor = if (onInkPanel) colors.panelLine else colors.track
    val fillColor = if (onInkPanel) colors.panelAccent else colors.accent
    val clamped = progress.coerceIn(0f, 1f)

    val phase = if (animated) {
        val transition = rememberInfiniteTransition(label = "wavy_phase")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "phase",
        ).value
    } else {
        0f
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val mid = h / 2f
        val periodPx = 34.dp.toPx()
        val ampPx = 3.1.dp.toPx()
        val strokePx = 5.dp.toPx()
        val stepPx = 2.dp.toPx().coerceAtLeast(2f)

        val path = Path()
        var x = 0f
        var first = true
        while (x <= w) {
            val env = sin((x / w) * PI).coerceAtLeast(0.0).pow(0.55).toFloat()
            val y = mid + sin((x / periodPx) * 2.0 * PI - phase).toFloat() * ampPx * env
            if (first) {
                path.moveTo(x, y)
                first = false
            } else {
                path.lineTo(x, y)
            }
            x += stepPx
        }
        drawPath(path, color = trackColor, style = Stroke(width = strokePx, cap = StrokeCap.Round))
        if (clamped > 0f) {
            clipRect(left = 0f, top = 0f, right = w * clamped, bottom = h) {
                drawPath(path, color = fillColor, style = Stroke(width = strokePx, cap = StrokeCap.Round))
            }
        }
    }
}

/**
 * Tier-specific collectible Resonance Subscription Ticket.
 * Distinct tactile material & color craftsmanship for Free / Go / Plus / Pro:
 * - Free: Warm Linen Paper (ivory/charcoal folio)
 * - Go: Pine Emerald (deep forest green + brushed sage-mint foil)
 * - Plus: Terracotta Amber (roasted espresso-terracotta + warm copper-gold foil)
 * - Pro: Obsidian Champagne Gold (deep obsidian noir + luminous champagne gold double-seal)
 */
@Composable
fun SubscriptionTicketCard(
    plan: PlanId,
    isActive: Boolean,
    expiryLabel: String,
    priceLabel: String,
    canRenew: Boolean,
    onRenewClick: () -> Unit,
    modifier: Modifier = Modifier,
    actionLabel: String = "续费",
    footnoteText: String = "单月周期",
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val isPaidActive = plan != PlanId.FREE && isActive

    data class TicketPalette(
        val start: Color,
        val mid: Color,
        val end: Color,
        val glow: Color,
        val ink: Color,
        val ink2: Color,
        val accent: Color,
        val line: Color,
        val border: Color,
    )

    val tp = when {
        plan == PlanId.PRO && isPaidActive -> TicketPalette(
            start = Color(0xFF121114),
            mid = Color(0xFF1B1714),
            end = Color(0xFF251F18),
            glow = Color(0xFFE7C888),
            ink = Color(0xFFFAF4E8),
            ink2 = Color(0xFFBFB4A0),
            accent = Color(0xFFE5C687),
            line = Color(0x2EE5C687),
            border = Color(0x4AE5C687),
        )
        plan == PlanId.PLUS && isPaidActive -> TicketPalette(
            start = Color(0xFF271611),
            mid = Color(0xFF361E16),
            end = Color(0xFF47271C),
            glow = Color(0xFFEA9F78),
            ink = Color(0xFFFFF6EF),
            ink2 = Color(0xFFD5B5A1),
            accent = Color(0xFFEB9F78),
            line = Color(0x2EEB9F78),
            border = Color(0x45EB9F78),
        )
        plan == PlanId.GO && isPaidActive -> TicketPalette(
            start = Color(0xFF11261F),
            mid = Color(0xFF173329),
            end = Color(0xFF214538),
            glow = Color(0xFF8FD1B0),
            ink = Color(0xFFF1FAF5),
            ink2 = Color(0xFFADCBB9),
            accent = Color(0xFF8FD1B0),
            line = Color(0x2E8FD1B0),
            border = Color(0x458FD1B0),
        )
        plan == PlanId.FREE -> TicketPalette(
            start = if (colors.isDark) Color(0xFF221E19) else Color(0xFFFBF7F0),
            mid = if (colors.isDark) Color(0xFF1E1A16) else Color(0xFFF6F0E6),
            end = if (colors.isDark) Color(0xFF191612) else Color(0xFFEFE7DA),
            glow = if (colors.isDark) Color(0xFFD9C7AE) else Color(0xFFCBB69A),
            ink = colors.ink,
            ink2 = colors.ink3,
            accent = colors.accent,
            line = colors.line2,
            border = colors.line2,
        )
        else -> TicketPalette(
            start = colors.surface,
            mid = colors.surface,
            end = colors.paper2,
            glow = colors.ink3,
            ink = colors.ink,
            ink2 = colors.ink3,
            accent = colors.ink2,
            line = colors.line2,
            border = colors.line2,
        )
    }

    val fluidPalette = when {
        plan == PlanId.PRO && isPaidActive -> SondyFluidPalettes.TicketPro
        plan == PlanId.PLUS && isPaidActive -> SondyFluidPalettes.TicketPlus
        plan == PlanId.GO && isPaidActive -> SondyFluidPalettes.TicketGo
        plan == PlanId.FREE -> SondyFluidPalettes.ticketFree(colors.isDark)
        else -> SondyFluidPalettes.ticketFree(colors.isDark)
    }

    val cardShape = RoundedCornerShape(SondyDimens.RadiusLg)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (isPaidActive) 12.dp else 3.dp,
                shape = cardShape,
                clip = false,
            )
            .clip(cardShape)
            .background(tp.start)
            .border(1.dp, tp.border, cardShape),
    ) {
        // Organic flowing fluid surface preserving each tier's signature material & color
        ResonanceFluidBackground(
            palette = fluidPalette,
            modifier = Modifier.matchParentSize(),
        )
        // Subtle hairline top specular edge catch
        Canvas(modifier = Modifier.matchParentSize()) {
            drawLine(
                color = tp.glow.copy(alpha = if (isPaidActive) 0.30f else 0.14f),
                start = Offset(24.dp.toPx(), 1f),
                end = Offset(size.width - 24.dp.toPx(), 1f),
                strokeWidth = 1f,
            )
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            // Upper main body
            Column(modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "个人订阅",
                        style = type.caption.copy(letterSpacing = 0.6.sp, fontWeight = FontWeight.Medium),
                        color = tp.ink2,
                        maxLines = 1,
                    )
                    if (plan != PlanId.FREE && !isActive) {
                        SondyBadge(text = "已到期", tone = BadgeTone.DANGER)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = plan.displayName,
                    fontFamily = type.serifFamily,
                    fontSize = 42.sp,
                    lineHeight = 44.sp,
                    fontWeight = FontWeight.Medium,
                    color = tp.ink,
                )
                Spacer(Modifier.height(20.dp))
                HorizontalDivider(color = tp.line, thickness = 1.dp)
                TicketKvRow(
                    label = if (plan == PlanId.FREE) "当前状态" else "到期日",
                    value = expiryLabel,
                    labelColor = tp.ink2,
                    valueColor = tp.ink,
                )
                if (priceLabel.isNotBlank()) {
                    HorizontalDivider(color = tp.line, thickness = 1.dp)
                    TicketKvRow(
                        label = "方案价格",
                        value = priceLabel,
                        labelColor = tp.ink2,
                        valueColor = tp.ink,
                    )
                }
            }

            // Perforation line + left/right 16dp semicircular cutouts
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp),
            ) {
                val y = size.height / 2f
                val r = 8.dp.toPx()
                drawLine(
                    color = tp.line,
                    start = Offset(r, y),
                    end = Offset(size.width - r, y),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
                )
                drawCircle(color = colors.paper, radius = r, center = Offset(0f, y))
                drawCircle(color = colors.paper, radius = r, center = Offset(size.width, y))
                drawArc(
                    color = tp.border,
                    startAngle = -90f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(-r, y - r),
                    size = androidx.compose.ui.geometry.Size(r * 2, r * 2),
                    style = Stroke(width = 1.dp.toPx()),
                )
                drawArc(
                    color = tp.border,
                    startAngle = 90f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(size.width - r, y - r),
                    size = androidx.compose.ui.geometry.Size(r * 2, r * 2),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }

            // Bottom stub
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 22.dp, end = 22.dp, top = 8.dp, bottom = 18.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = footnoteText, style = type.caption, color = tp.ink2)
                if (canRenew) {
                    val btnBg = if (isPaidActive) tp.accent else colors.accent
                    val btnInk = if (isPaidActive) tp.start else colors.accentInk
                    Surface(
                        shape = CircleShape,
                        color = btnBg,
                        modifier = Modifier
                            .height(38.dp)
                            .widthIn(min = 92.dp)
                            .sondyBouncyClick(pressedScale = 0.94f) { onRenewClick() },
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 18.dp)) {
                            Text(
                                text = actionLabel,
                                fontFamily = type.sansFamily,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = btnInk,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TicketKvRow(
    label: String,
    value: String,
    labelColor: Color,
    valueColor: Color,
) {
    val type = SondyTheme.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = type.caption, color = labelColor)
        Text(
            text = value,
            style = type.caption.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Medium),
            color = valueColor,
        )
    }
}

enum class MainTab(val route: String, val label: String, val icon: SondyIconName) {
    HOME("home", "首页", SondyIconName.Home),
    LIBRARY("library", "书库", SondyIconName.Library),
    PROFILE("profile", "我的", SondyIconName.User),
}

/**
 * M3 Expressive Floating 3-Tab Pill Dock + Independent 60dp Squircle Create FAB.
 */
@Composable
fun SondyFloatingDock(
    currentTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    onCreateClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val haptic = LocalHapticFeedback.current
    val selectedIndex = MainTab.entries.indexOf(currentTab).coerceAtLeast(0)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color.Transparent, colors.paper.copy(alpha = 0.94f)),
                ),
            )
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(SondyDimens.DockHeight),
                shape = CircleShape,
                color = colors.surface2.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, colors.line),
                shadowElevation = 8.dp,
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                ) {
                    val slotWidth = maxWidth / MainTab.entries.size
                    val pillOffset by animateDpAsState(
                        targetValue = slotWidth * selectedIndex,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 430f),
                        label = "dockPillOffset",
                    )

                    // Smooth sliding capsule indicator
                    Box(
                        modifier = Modifier
                            .offset(x = pillOffset)
                            .width(slotWidth)
                            .fillMaxHeight()
                            .padding(horizontal = 2.dp)
                            .clip(CircleShape)
                            .background(colors.accentSoft),
                    )

                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MainTab.entries.forEach { tab ->
                            val selected = tab == currentTab
                            val iconScale by animateFloatAsState(
                                targetValue = if (selected) 1.09f else 0.96f,
                                animationSpec = SondyMotion.bouncySpring(),
                                label = "tabIconScale",
                            )
                            val tintColor by animateColorAsState(
                                targetValue = if (selected) colors.accent else colors.ink3,
                                animationSpec = tween(160),
                                label = "tabTint",
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.Tab,
                                    ) {
                                        if (!selected) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        onSelectTab(tab)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    modifier = Modifier.padding(top = 1.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
                                ) {
                                    SondyIcon(
                                        name = tab.icon,
                                        size = 20.dp,
                                        tint = tintColor,
                                        modifier = Modifier.scale(iconScale),
                                    )
                                    Text(
                                        text = tab.label,
                                        style = androidx.compose.ui.text.TextStyle(
                                            fontFamily = type.sansFamily,
                                            fontSize = 11.sp,
                                            lineHeight = 13.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                            color = tintColor,
                                            platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
                                        ),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Detached squircle FAB (60dp, 20dp radius) with bouncy press & subtle twist
            val fabInteraction = remember { MutableInteractionSource() }
            val fabPressed by fabInteraction.collectIsPressedAsState()
            val fabScale by animateFloatAsState(
                targetValue = if (fabPressed) 0.90f else 1f,
                animationSpec = SondyMotion.bouncySpring(),
                label = "fabScale",
            )
            val fabRotation by animateFloatAsState(
                targetValue = if (fabPressed) 14f else 0f,
                animationSpec = SondyMotion.bouncySpring(),
                label = "fabRot",
            )
            Surface(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCreateClick()
                },
                interactionSource = fabInteraction,
                shape = RoundedCornerShape(20.dp),
                color = colors.accent,
                shadowElevation = 9.dp,
                modifier = Modifier
                    .size(SondyDimens.FabSize)
                    .scale(fabScale)
                    .semantics { contentDescription = "导入小说，开始创作" },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    SondyIcon(
                        name = SondyIconName.Plus,
                        size = 23.dp,
                        tint = colors.accentInk,
                        strokeWidth = 1.95f,
                        modifier = Modifier.graphicsLayer { rotationZ = fabRotation },
                    )
                }
            }
        }
    }
}

/**
 * Floating Mini-Player (60dp height, 18dp radius, tactile horizontal rubber-band swipe to skip chapters).
 * Shown ONLY on Library (above dock) and Book Detail (standalone at bottom).
 */
@Composable
fun SondyMiniPlayer(
    bookTitle: String,
    chapterLabel: String,
    cover: CoverSpec,
    isPlaying: Boolean,
    progress: Float,
    onOpenPlayer: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val haptic = LocalHapticFeedback.current
    var dragAccum by remember { mutableFloatStateOf(0f) }
    val visualDragX by animateFloatAsState(
        targetValue = (dragAccum * 0.28f).coerceIn(-44f, 44f),
        animationSpec = SondyMotion.snappySpring(),
        label = "miniDragX",
    )
    val smoothProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(220, easing = SondyMotion.Emphasized),
        label = "miniProgress",
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(SondyDimens.MiniPlayerHeight)
            .graphicsLayer { translationX = visualDragX }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        when {
                            dragAccum < -85f -> {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onNext()
                            }
                            dragAccum > 85f -> {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onPrevious()
                            }
                        }
                        dragAccum = 0f
                    },
                    onDragCancel = { dragAccum = 0f },
                    onHorizontalDrag = { _, dragAmount -> dragAccum += dragAmount },
                )
            }
            .sondyBouncyClick(pressedScale = 0.975f) { onOpenPlayer() },
        shape = RoundedCornerShape(18.dp),
        color = colors.surface2.copy(alpha = 0.97f),
        border = BorderStroke(1.dp, colors.line),
        shadowElevation = 9.dp,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                SondyBookCover(
                    title = bookTitle,
                    cover = cover,
                    modifier = Modifier.width(34.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = bookTitle,
                            fontFamily = type.serifFamily,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isPlaying) {
                            AudioEqualizerBars(color = colors.accent)
                        }
                    }
                    Text(
                        text = chapterLabel,
                        style = type.caption,
                        color = colors.ink3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colors.paper2.copy(alpha = 0.7f))
                        .sondyBouncyClick(pressedScale = 0.88f, role = Role.Button) { onTogglePlay() }
                        .semantics { contentDescription = if (isPlaying) "暂停播放" else "继续播放" },
                    contentAlignment = Alignment.Center,
                ) {
                    SondyIcon(
                        name = if (isPlaying) SondyIconName.Pause else SondyIconName.Play,
                        size = 19.dp,
                        tint = colors.ink,
                    )
                }
            }
            // Bottom 2.5dp accent progress rail
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 2.dp)
                    .height(2.5.dp)
                    .clip(CircleShape)
                    .background(colors.track),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(smoothProgress)
                        .fillMaxHeight()
                        .background(colors.accent),
                )
            }
        }
    }
}

enum class ButtonStyle { PRIMARY, ACCENT, GHOST, SOFT, DANGER }

data class SegmentedTabItem(
    val label: String,
    val icon: SondyIconName? = null,
)

/**
 * Reusable spring-animated sliding pill segmented control (mirrors the floating dock capsule feel).
 * Used for Subscription Plan switching and Settings Appearance switching.
 */
@Composable
fun SondySlidingSegmentedControl(
    items: List<SegmentedTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 46.dp,
    activePillColor: Color = SondyTheme.colors.surface2,
    activeContentColor: Color = SondyTheme.colors.ink,
    inactiveContentColor: Color = SondyTheme.colors.ink3,
) {
    if (items.isEmpty()) return
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val haptic = LocalHapticFeedback.current
    val safeIndex = selectedIndex.coerceIn(0, items.lastIndex)

    Surface(
        shape = CircleShape,
        color = colors.paper2,
        border = BorderStroke(1.dp, colors.line),
        modifier = modifier
            .fillMaxWidth()
            .height(height),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.dp),
        ) {
            val slotWidth = maxWidth / items.size
            val pillOffset by animateDpAsState(
                targetValue = slotWidth * safeIndex,
                animationSpec = spring(dampingRatio = 0.74f, stiffness = 430f),
                label = "segPillOffset",
            )

            // Smooth spring-animated sliding pill
            Surface(
                shape = CircleShape,
                color = activePillColor,
                shadowElevation = 2.dp,
                modifier = Modifier
                    .offset(x = pillOffset)
                    .width(slotWidth)
                    .fillMaxHeight(),
            ) {}

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEachIndexed { idx, item ->
                    val active = idx == safeIndex
                    val contentColor by animateColorAsState(
                        targetValue = if (active) activeContentColor else inactiveContentColor,
                        animationSpec = tween(160),
                        label = "segColor_$idx",
                    )
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab,
                            ) {
                                if (!active) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(idx)
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                    ) {
                        if (item.icon != null) {
                            SondyIcon(item.icon, size = 15.dp, tint = contentColor)
                        }
                        Text(
                            text = item.label,
                            fontFamily = type.sansFamily,
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            color = contentColor,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SondyButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: ButtonStyle = ButtonStyle.PRIMARY,
    icon: SondyIconName? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    height: Dp = 48.dp,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = SondyMotion.bouncySpring(),
        label = "btnScale",
    )

    val (bg, fg, border) = when (style) {
        ButtonStyle.PRIMARY -> Triple(colors.ink, colors.paper, null)
        ButtonStyle.ACCENT -> Triple(colors.accent, colors.accentInk, null)
        ButtonStyle.GHOST -> Triple(Color.Transparent, colors.ink, BorderStroke(1.dp, colors.line2))
        ButtonStyle.SOFT -> Triple(colors.accentSoft, colors.accent, null)
        ButtonStyle.DANGER -> Triple(colors.danger, Color(0xFFFFF8F4), null)
    }

    Surface(
        onClick = {
            if (enabled && !loading) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
        },
        enabled = enabled && !loading,
        interactionSource = interaction,
        shape = CircleShape,
        color = if (enabled) bg else bg.copy(alpha = 0.45f),
        border = border,
        modifier = modifier
            .height(height)
            .scale(scale),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = fg,
                )
            } else if (icon != null) {
                SondyIcon(name = icon, size = 18.dp, tint = fg)
            }
            Text(
                text = text,
                fontFamily = type.sansFamily,
                fontSize = if (height >= 52.dp) 15.5.sp else if (height <= 38.dp) 13.sp else 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) fg else fg.copy(alpha = 0.6f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

enum class BadgeTone { MUTED, ACCENT, OCHRE, DANGER, OK, OUTLINE }

@Composable
fun SondyBadge(
    text: String,
    tone: BadgeTone = BadgeTone.MUTED,
    modifier: Modifier = Modifier,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val (bg, fg, border) = when (tone) {
        BadgeTone.MUTED -> Triple(colors.paper2, colors.ink2, null)
        BadgeTone.ACCENT -> Triple(colors.accentSoft, colors.accent, null)
        BadgeTone.OCHRE -> Triple(colors.ochreSoft, colors.ochre, null)
        BadgeTone.DANGER -> Triple(colors.dangerSoft, colors.danger, null)
        BadgeTone.OK -> Triple(colors.okSoft, colors.ok, null)
        BadgeTone.OUTLINE -> Triple(Color.Transparent, colors.ink2, BorderStroke(1.dp, colors.line2))
    }
    Surface(
        modifier = modifier.wrapContentWidth(),
        shape = CircleShape,
        color = bg,
        border = border,
    ) {
        Text(
            text = text,
            fontFamily = type.sansFamily,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
        )
    }
}

@Composable
fun SondyTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .heightIn(min = 56.dp)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(colors.paper2.copy(alpha = 0.55f))
                    .sondyBouncyClick(pressedScale = 0.88f, role = Role.Button) { onBack() }
                    .semantics { contentDescription = "返回" },
                contentAlignment = Alignment.Center,
            ) {
                SondyIcon(name = SondyIconName.Back, size = 20.dp, tint = colors.ink)
            }
        } else {
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = title,
            fontFamily = type.sansFamily,
            fontSize = 15.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 6.dp),
        )
        Row(verticalAlignment = Alignment.CenterVertically, content = trailing)
    }
}

@Composable
fun SondyRow(
    title: String,
    modifier: Modifier = Modifier,
    icon: SondyIconName? = null,
    subtitle: String? = null,
    subtitleColor: Color? = null,
    value: String? = null,
    danger: Boolean = false,
    showChevron: Boolean = true,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    val titleColor = when {
        !enabled -> colors.ink3
        danger -> colors.danger
        else -> colors.ink
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .then(
                    if (onClick != null && enabled) {
                        Modifier.clickable(role = Role.Button) { onClick() }
                    } else {
                        Modifier
                    },
                )
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (icon != null) {
                SondyIcon(
                    name = icon,
                    size = 18.dp,
                    tint = if (danger) colors.danger else colors.ink2,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontFamily = type.sansFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = titleColor,
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = type.caption,
                        color = subtitleColor ?: colors.ink3,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!value.isNullOrBlank()) {
                Text(
                    text = value,
                    style = type.sub,
                    color = colors.ink3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (showChevron && onClick != null) {
                SondyIcon(name = SondyIconName.Chevron, size = 16.dp, tint = colors.ink4)
            }
        }
        HorizontalDivider(color = colors.line, thickness = 1.dp)
    }
}

@Composable
fun SondyOfflineBanner(
    text: String = "离线 · 已生成的内容仍可收听",
    modifier: Modifier = Modifier,
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = colors.warnSoft,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SondyIcon(name = SondyIconName.WifiOff, size = 15.dp, tint = colors.warn)
            Text(
                text = text,
                fontFamily = type.sansFamily,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = colors.warn,
            )
        }
    }
}

@Composable
fun SondyEmptyState(
    title: String,
    body: String,
    icon: SondyIconName? = null,
    modifier: Modifier = Modifier,
    actions: @Composable ColumnScope.() -> Unit = {},
) {
    val colors = SondyTheme.colors
    val type = SondyTheme.typography
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(colors.paper2),
                contentAlignment = Alignment.Center,
            ) {
                SondyIcon(name = icon, size = 24.dp, tint = colors.ink2)
            }
            Spacer(Modifier.height(16.dp))
        }
        Text(
            text = title,
            fontFamily = type.serifFamily,
            fontSize = 26.sp,
            fontWeight = FontWeight.Medium,
            color = colors.ink,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = body,
            style = type.sub,
            color = colors.ink3,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(22.dp))
        Column(
            modifier = Modifier.widthIn(max = 300.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = actions,
        )
    }
}

@Composable
fun AudioEqualizerBars(
    color: Color = SondyTheme.colors.accent,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "eq")
    val b1 by transition.animateFloat(0.3f, 1f, infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "b1")
    val b2 by transition.animateFloat(1f, 0.3f, infiniteRepeatable(tween(480), RepeatMode.Reverse), label = "b2")
    val b3 by transition.animateFloat(0.45f, 0.95f, infiniteRepeatable(tween(390), RepeatMode.Reverse), label = "b3")
    Row(
        modifier = modifier.size(width = 15.dp, height = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        listOf(b1, b2, b3).forEach { frac ->
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .fillMaxHeight(frac)
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}
