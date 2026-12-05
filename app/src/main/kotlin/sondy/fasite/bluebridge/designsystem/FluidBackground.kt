package sondy.fasite.bluebridge.designsystem

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class FluidPalette(
    val base: Color,
    val blobA: Color,
    val blobB: Color,
    val blobC: Color,
    val caustic: Color,
    val causticStrength: Float = 0.22f,
    val speed: Float = 0.42f,
    val vignetteStrength: Float = 0.22f,
)

object SondyFluidPalettes {
    /** Login Hero & About Editorial Dark Ink fluid ripple */
    val LoginInk = FluidPalette(
        base = Color(0xFF13100D),
        blobA = Color(0xFF73331F),
        blobB = Color(0xFF1C3D30),
        blobC = Color(0xFF9E5E36),
        caustic = Color(0xFFEBC29E),
        causticStrength = 0.24f,
        speed = 0.42f,
        vignetteStrength = 0.24f,
    )

    val AboutInk = FluidPalette(
        base = Color(0xFF17130F),
        blobA = Color(0xFF5D2D1D),
        blobB = Color(0xFF282119),
        blobC = Color(0xFF8C5A37),
        caustic = Color(0xFFE7C5A0),
        causticStrength = 0.18f,
        speed = 0.34f,
        vignetteStrength = 0.18f,
    )

    /** Subscription Ticket — Free (Light Archival Paper / Dark Warm Stone) */
    fun ticketFree(isDark: Boolean): FluidPalette = if (isDark) {
        FluidPalette(
            base = Color(0xFF1E1A16),
            blobA = Color(0xFF2C261F),
            blobB = Color(0xFF231F1A),
            blobC = Color(0xFF383027),
            caustic = Color(0xFFD9C7AE),
            causticStrength = 0.08f,
            speed = 0.26f,
            vignetteStrength = 0.10f,
        )
    } else {
        FluidPalette(
            base = Color(0xFFF6EFE4),
            blobA = Color(0xFFFAF6EE),
            blobB = Color(0xFFEDE3D3),
            blobC = Color(0xFFFDFBF7),
            caustic = Color(0xFFFFFFFF),
            causticStrength = 0.14f,
            speed = 0.26f,
            vignetteStrength = 0.04f,
        )
    }

    /** Subscription Ticket — Go (Pine Emerald Velvet) */
    val TicketGo = FluidPalette(
        base = Color(0xFF11261F),
        blobA = Color(0xFF1E4436),
        blobB = Color(0xFF153328),
        blobC = Color(0xFF2E634E),
        caustic = Color(0xFF9CE0BE),
        causticStrength = 0.16f,
        speed = 0.30f,
        vignetteStrength = 0.14f,
    )

    /** Subscription Ticket — Plus (Terracotta Espresso Copper) */
    val TicketPlus = FluidPalette(
        base = Color(0xFF271611),
        blobA = Color(0xFF4A281B),
        blobB = Color(0xFF341C14),
        blobC = Color(0xFF6B3926),
        caustic = Color(0xFFF2AF88),
        causticStrength = 0.18f,
        speed = 0.30f,
        vignetteStrength = 0.14f,
    )

    /** Subscription Ticket — Pro (Obsidian Satin Champagne Gold) */
    val TicketPro = FluidPalette(
        base = Color(0xFF121114),
        blobA = Color(0xFF2A231B),
        blobB = Color(0xFF1A171C),
        blobC = Color(0xFF433625),
        caustic = Color(0xFFEED297),
        causticStrength = 0.20f,
        speed = 0.28f,
        vignetteStrength = 0.16f,
    )
}

/**
 * Reusable Apple Music-inspired organic fluid mesh + liquid ripple background.
 * Uses GPU-accelerated AGSL RuntimeShader on Android 13+ (API 33+) and a silky multi-blob
 * drifting radial mesh fallback on Android 12 (API 31-32).
 */
@Composable
fun ResonanceFluidBackground(
    palette: FluidPalette,
    modifier: Modifier = Modifier,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        FluidRippleAgslLayer(palette = palette, modifier = modifier)
    } else {
        FluidRippleMeshLayer(palette = palette, modifier = modifier)
    }
}

private const val RESONANCE_FLUID_AGSL = """
    uniform float2 resolution;
    uniform float time;
    uniform float3 colBase;
    uniform float3 colA;
    uniform float3 colB;
    uniform float3 colC;
    uniform float3 colCaustic;
    uniform float causticStrength;
    uniform float vignetteStrength;

    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / max(resolution, float2(1.0, 1.0));
        float aspect = resolution.x / max(resolution.y, 1.0);
        float2 p = float2((uv.x - 0.5) * aspect, uv.y - 0.5);

        float t = time;

        // Organic liquid domain warp (Apple Music fluid mesh texture)
        float2 q = p;
        q.x += 0.21 * sin(p.y * 2.5 + t * 1.12) + 0.11 * cos(p.x * 3.3 - t * 0.82);
        q.y += 0.21 * cos(p.x * 2.3 - t * 0.92) + 0.11 * sin(p.y * 3.0 + t * 0.74);

        // Two drifting fluid ripple sources producing soft interference swells
        float2 c1 = float2(0.32 * aspect + 0.14 * sin(t * 0.70), -0.14 + 0.12 * cos(t * 0.60));
        float2 c2 = float2(-0.18 * aspect + 0.16 * cos(t * 0.55), 0.26 + 0.10 * sin(t * 0.80));
        float d1 = length(q - c1);
        float d2 = length(q - c2);

        float ripple1 = sin(d1 * 10.5 - t * 2.2) * exp(-d1 * 1.65);
        float ripple2 = sin(d2 * 8.8 - t * 1.75 + 1.4) * exp(-d2 * 1.55);
        float wave = 0.5 + 0.5 * clamp((ripple1 * 0.62 + ripple2 * 0.52), -1.0, 1.0);

        // Smooth orbiting mesh aura blobs
        float b1 = smoothstep(1.18, 0.06, length(q - float2(0.28 * aspect + 0.22 * sin(t * 0.62), -0.18 + 0.16 * cos(t * 0.48))));
        float b2 = smoothstep(1.12, 0.05, length(q - float2(-0.30 * aspect + 0.20 * cos(t * 0.51), 0.28 + 0.18 * sin(t * 0.66))));
        float b3 = smoothstep(0.98, 0.05, length(q - float2(0.06 * aspect + 0.26 * sin(t * 0.44 + 2.1), 0.06 + 0.20 * cos(t * 0.58))));

        float3 col = colBase;
        col = mix(col, colA, clamp(b1 * 0.78, 0.0, 1.0));
        col = mix(col, colB, clamp(b2 * 0.70, 0.0, 1.0));
        col = mix(col, colC, clamp(b3 * 0.54 * wave, 0.0, 1.0));

        float caustic = pow(clamp(wave, 0.0, 1.0), 3.0) * (0.22 + 0.30 * b1);
        col += colCaustic * caustic * causticStrength;

        float vig = smoothstep(1.38, 0.25, length(p * float2(0.85, 1.05)));
        col *= (1.0 - vignetteStrength + vignetteStrength * vig);

        return half4(half3(clamp(col, 0.0, 1.0)), 1.0);
    }
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun FluidRippleAgslLayer(
    palette: FluidPalette,
    modifier: Modifier = Modifier,
) {
    val shader = remember {
        runCatching { RuntimeShader(RESONANCE_FLUID_AGSL) }.getOrNull()
    }
    if (shader == null) {
        FluidRippleMeshLayer(palette = palette, modifier = modifier)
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
    Canvas(modifier = modifier.background(palette.base)) {
        shader.setFloatUniform("resolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        shader.setFloatUniform("time", elapsedSec * palette.speed)
        shader.setFloatUniform("colBase", palette.base.red, palette.base.green, palette.base.blue)
        shader.setFloatUniform("colA", palette.blobA.red, palette.blobA.green, palette.blobA.blue)
        shader.setFloatUniform("colB", palette.blobB.red, palette.blobB.green, palette.blobB.blue)
        shader.setFloatUniform("colC", palette.blobC.red, palette.blobC.green, palette.blobC.blue)
        shader.setFloatUniform("colCaustic", palette.caustic.red, palette.caustic.green, palette.caustic.blue)
        shader.setFloatUniform("causticStrength", palette.causticStrength)
        shader.setFloatUniform("vignetteStrength", palette.vignetteStrength)
        drawRect(brush = ShaderBrush(shader))
    }
}

@Composable
private fun FluidRippleMeshLayer(
    palette: FluidPalette,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "resonanceFluidFallback")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 16_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "fluidFallbackPhase",
    )
    Canvas(modifier = modifier.background(palette.base)) {
        val w = size.width
        val h = size.height
        val maxDim = size.maxDimension.coerceAtLeast(1f)

        val c1 = Offset(w * (0.78f + 0.12f * sin(phase)), h * (0.28f + 0.10f * cos(phase * 0.8f)))
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(palette.blobA.copy(alpha = 0.68f), palette.blobA.copy(alpha = 0.18f), Color.Transparent),
                center = c1,
                radius = maxDim * 0.80f,
            ),
        )
        val c2 = Offset(w * (0.22f + 0.14f * cos(phase * 0.7f)), h * (0.76f + 0.10f * sin(phase * 0.9f)))
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(palette.blobB.copy(alpha = 0.62f), palette.blobB.copy(alpha = 0.16f), Color.Transparent),
                center = c2,
                radius = maxDim * 0.74f,
            ),
        )
        val c3 = Offset(w * (0.56f + 0.18f * sin(phase * 1.1f + 1.7f)), h * (0.52f + 0.14f * cos(phase * 0.85f + 0.9f)))
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(palette.caustic.copy(alpha = (palette.causticStrength * 1.4f).coerceAtMost(0.45f)), Color.Transparent),
                center = c3,
                radius = maxDim * 0.56f,
            ),
        )
    }
}
