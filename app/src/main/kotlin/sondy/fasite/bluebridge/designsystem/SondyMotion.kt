package sondy.fasite.bluebridge.designsystem

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Sondy Resonance Motion System (M3 Expressive + Prototype 0.10.0 spring curves).
 *
 * Replaces sluggish default 700ms fades with crisp, tactile 190–280ms parallax
 * transitions, interactive Predictive Back (半预测返回), and spring press physics.
 */
object SondyMotion {
    /** Prototype `--ease: cubic-bezier(.2, 0, 0, 1)` — fast launch, crisp settle */
    val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** Prototype `--spring: cubic-bezier(.2, .9, .15, 1)` — lively editorial snap */
    val ExpressiveSnap = CubicBezierEasing(0.2f, 0.9f, 0.15f, 1f)

    const val TAB_MS = 180
    const val PUSH_MS = 250
    const val POP_MS = 220
    const val MODAL_IN_MS = 290
    const val MODAL_OUT_MS = 230

    fun <T> snappySpring() = spring<T>(
        dampingRatio = 0.74f,
        stiffness = 460f,
    )

    fun <T> bouncySpring() = spring<T>(
        dampingRatio = 0.62f,
        stiffness = 520f,
    )

    fun pushEnter(): EnterTransition =
        slideInHorizontally(
            animationSpec = tween(PUSH_MS, easing = Emphasized),
            initialOffsetX = { fullWidth -> (fullWidth * 0.22f).toInt() },
        ) + fadeIn(
            animationSpec = tween(170, easing = Emphasized),
        ) + scaleIn(
            animationSpec = tween(PUSH_MS, easing = Emphasized),
            initialScale = 0.97f,
        )

    fun pushExit(): ExitTransition =
        slideOutHorizontally(
            animationSpec = tween(PUSH_MS, easing = Emphasized),
            targetOffsetX = { fullWidth -> -(fullWidth * 0.08f).toInt() },
        ) + scaleOut(
            animationSpec = tween(PUSH_MS, easing = Emphasized),
            targetScale = 0.96f,
        ) + fadeOut(
            animationSpec = tween(180, easing = Emphasized),
            targetAlpha = 0.82f,
        )

    fun popEnter(): EnterTransition =
        slideInHorizontally(
            animationSpec = tween(POP_MS, easing = Emphasized),
            initialOffsetX = { fullWidth -> -(fullWidth * 0.10f).toInt() },
        ) + scaleIn(
            animationSpec = tween(POP_MS, easing = Emphasized),
            initialScale = 0.95f,
        ) + fadeIn(
            animationSpec = tween(170, easing = Emphasized),
            initialAlpha = 0.75f,
        )

    fun popExit(): ExitTransition =
        slideOutHorizontally(
            animationSpec = tween(POP_MS, easing = Emphasized),
            targetOffsetX = { fullWidth -> (fullWidth * 0.28f).toInt() },
        ) + scaleOut(
            animationSpec = tween(POP_MS, easing = Emphasized),
            targetScale = 0.93f,
        ) + fadeOut(
            animationSpec = tween(160, easing = Emphasized),
        )

    /**
     * Directional Shared-Axis X tab transition over a solid paper backdrop —
     * zero black flash, smooth spatial orientation between Home / Library / Profile.
     */
    fun tabSlideEnter(direction: Int): EnterTransition {
        val sign = if (direction >= 0) 1 else -1
        return slideInHorizontally(
            animationSpec = tween(220, easing = Emphasized),
            initialOffsetX = { w -> (w * 0.09f * sign).toInt() },
        ) + fadeIn(
            animationSpec = tween(190, easing = Emphasized),
            initialAlpha = 0.25f,
        )
    }

    fun tabSlideExit(direction: Int): ExitTransition {
        val sign = if (direction >= 0) -1 else 1
        return slideOutHorizontally(
            animationSpec = tween(200, easing = Emphasized),
            targetOffsetX = { w -> (w * 0.06f * sign).toInt() },
        ) + fadeOut(
            animationSpec = tween(160, easing = Emphasized),
            targetAlpha = 0.0f,
        )
    }

    fun tabEnter(): EnterTransition = tabSlideEnter(1)

    fun tabExit(): ExitTransition = tabSlideExit(1)

    fun modalEnter(): EnterTransition =
        slideInVertically(
            animationSpec = tween(MODAL_IN_MS, easing = Emphasized),
            initialOffsetY = { fullHeight -> (fullHeight * 0.92f).toInt() },
        ) + fadeIn(tween(180, easing = Emphasized))

    fun modalExit(): ExitTransition =
        slideOutVertically(
            animationSpec = tween(MODAL_OUT_MS, easing = Emphasized),
            targetOffsetY = { fullHeight -> (fullHeight * 0.92f).toInt() },
        ) + fadeOut(tween(170, easing = Emphasized))

    fun dockEnter(): EnterTransition =
        slideInVertically(
            animationSpec = spring(dampingRatio = 0.78f, stiffness = 480f),
            initialOffsetY = { it / 2 },
        ) + fadeIn(tween(170, easing = Emphasized))

    fun dockExit(): ExitTransition =
        slideOutVertically(
            animationSpec = tween(160, easing = Emphasized),
            targetOffsetY = { it / 2 },
        ) + fadeOut(tween(130, easing = Emphasized))
}

/**
 * Interactive Predictive Back wrapper (Android 14+ 半预测返回) with tactile
 * scale-down, directional drift, corner rounding, and spring cancellation recovery.
 */
@Composable
fun SondyPredictiveBackContainer(
    enabled: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val progressAnim = remember { Animatable(0f) }
    var swipeEdge by remember { mutableIntStateOf(0) } // 0 = left, 1 = right
    var touchOffsetY by remember { mutableFloatStateOf(0f) }

    PredictiveBackHandler(enabled = enabled) { backEvents ->
        var initialTouchY: Float? = null
        try {
            backEvents.collect { event ->
                swipeEdge = event.swipeEdge
                if (initialTouchY == null) initialTouchY = event.touchY
                touchOffsetY = ((event.touchY - (initialTouchY ?: event.touchY)) * 0.14f)
                    .coerceIn(-42f, 42f)
                progressAnim.snapTo(event.progress.coerceIn(0f, 1f))
            }
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onBack()
        } catch (_: CancellationException) {
            scope.launch {
                touchOffsetY = 0f
                progressAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                )
            }
        }
    }

    val p = progressAnim.value
    val scale = 1f - (0.11f * p)
    val cornerDp = (28f * p).dp
    val maxShiftPx = with(density) { 38.dp.toPx() }
    // Swipe from left edge drifts slightly right; swipe from right edge drifts slightly left
    val dir = if (swipeEdge == 0) 1f else -1f
    val shiftX = dir * maxShiftPx * p
    val shiftY = touchOffsetY * p
    val elevationDp = if (p > 0.01f) (18f * p).dp else 0.dp

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = shiftX
                translationY = shiftY
                alpha = 1f - (0.08f * p)
            }
            .then(
                if (p > 0.005f) {
                    Modifier
                        .shadow(elevation = elevationDp, shape = RoundedCornerShape(cornerDp), clip = false)
                        .clip(RoundedCornerShape(cornerDp))
                } else {
                    Modifier
                },
            ),
    ) {
        content()
    }
}

/**
 * Crisp spring press-scale + optional light haptic feedback for interactive cards and pills.
 */
fun Modifier.sondyBouncyClick(
    enabled: Boolean = true,
    pressedScale: Float = 0.965f,
    haptic: Boolean = true,
    role: Role? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hapticFeedback = LocalHapticFeedback.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = SondyMotion.bouncySpring(),
        label = "bouncyPress",
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            role = role,
        ) {
            if (haptic) hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }
}

/**
 * Fast, rhythmic entrance reveal for editorial screen sections (never blocks taps).
 */
@Composable
fun SondyRevealBlock(
    delayMillis: Int = 0,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val progress = remember { Animatable(0f) }
    val density = LocalDensity.current
    LaunchedEffect(Unit) {
        if (delayMillis > 0) delay(delayMillis.toLong())
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 240, easing = SondyMotion.ExpressiveSnap),
        )
    }
    val offsetPx = with(density) { 12.dp.toPx() }
    Box(
        modifier = modifier.graphicsLayer {
            val v = progress.value
            alpha = v
            translationY = (1f - v) * offsetPx
        },
    ) {
        content()
    }
}

fun IntOffset.Companion.zero() = IntOffset(0, 0)
