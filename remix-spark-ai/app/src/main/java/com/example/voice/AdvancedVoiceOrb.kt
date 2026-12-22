package com.example.voice

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class VoiceOrbVisualState {
    CONNECTING,
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
    MUTED,
    ERROR
}

private const val MONOCHROME_CLOUD_ORB_AGSL = """
uniform float2 uResolution;
uniform float uTime;
uniform float uAudioLevel;
uniform float uEnergy;
uniform float uDimmed;

float hash21(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float valueNoise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + float2(1.0, 0.0));
    float c = hash21(i + float2(0.0, 1.0));
    float d = hash21(i + float2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float fbm(float2 p) {
    float v = 0.0;
    float amp = 0.52;
    mat2 rot = mat2(0.80, -0.60, 0.60, 0.80);
    for (int i = 0; i < 4; i++) {
        v += amp * valueNoise(p);
        p = rot * p * 2.04 + float2(1.7, 9.2);
        amp *= 0.5;
    }
    return v;
}

half4 main(float2 fragCoord) {
    float2 uv = (fragCoord - 0.5 * uResolution) / min(uResolution.x, uResolution.y);
    float r = length(uv);
    float edgeMask = 1.0 - smoothstep(0.475, 0.498, r);
    if (edgeMask <= 0.001) {
        return half4(0.0);
    }

    // Spherical surface warp + audio-reactive cloud drift
    float sphereZ = sqrt(max(0.0, 0.25 - r * r * 0.65));
    float2 warpUv = uv * (2.65 - sphereZ * 0.55);
    float speed = 0.22 + uEnergy * 0.65 + uAudioLevel * 0.95;
    float t = uTime * speed;

    float2 q = float2(
        fbm(warpUv + float2(t * 0.35, -t * 0.22)),
        fbm(warpUv + float2(-t * 0.28 + 5.2, t * 0.31 + 1.3))
    );

    float2 rWarp = warpUv + (q - 0.5) * (1.25 + uAudioLevel * 0.95 + uEnergy * 0.35);
    float cloud = fbm(rWarp + float2(t * 0.16, t * 0.12));
    float fineMist = fbm(rWarp * 1.9 - float2(t * 0.25, -t * 0.18));

    // Organic curved horizon band (dark obsidian zenith, glowing white cloud horizon, silver base)
    float horizonTilt = sin(uTime * 0.35) * 0.14 + (q.x - 0.5) * (0.28 + uAudioLevel * 0.18);
    float diagonalY = uv.y * 0.92 + uv.x * (0.24 + horizonTilt) + (cloud - 0.5) * (0.42 + uAudioLevel * 0.22);

    float darkTop = smoothstep(0.08, -0.34, diagonalY);
    float brightBand = exp(-pow((diagonalY - 0.03) * (3.1 - uAudioLevel * 0.65), 2.0));
    float midSilver = smoothstep(-0.08, 0.38, diagonalY);

    float shade = 0.48;
    shade = mix(shade, 0.085, darkTop * (0.86 + 0.14 * fineMist));
    shade = mix(shade, 0.66 + 0.16 * cloud, midSilver * 0.72);
    shade += brightBand * (0.42 + 0.32 * cloud + uAudioLevel * 0.22);
    shade += (fineMist - 0.5) * (0.14 + uEnergy * 0.08 + uAudioLevel * 0.10);

    // Subtle spherical rim depth (clean crisp orb edge)
    float rimShade = smoothstep(0.50, 0.26, r);
    shade = mix(shade * 0.84, shade, rimShade);

    // Apply subtle dimming when orb is muted/connecting/settings overlay is dimmed externally
    shade = mix(shade, shade * 0.72, uDimmed);
    shade = clamp(shade, 0.055, 0.97);

    return half4(half3(shade), half(edgeMask));
}
"""

/**
 * Large circular grayscale cloud/liquid AI orb inspired by ChatGPT Advanced Voice Mode.
 * Uses GPU-accelerated AGSL RuntimeShader on Android 13+ (API 33+) and layered
 * hardware-accelerated Canvas gradient clouds on API 26-32.
 * Always maintains its exact caller-supplied diameter so opening settings never shrinks or jumps it.
 */
@Composable
fun AdvancedVoiceOrb(
    visualState: VoiceOrbVisualState,
    micLevel: Float,
    speakerLevel: Float,
    modifier: Modifier = Modifier,
    size: Dp = 220.dp
) {
    val activeAmplitude = when (visualState) {
        VoiceOrbVisualState.SPEAKING -> speakerLevel.coerceIn(0f, 1f)
        VoiceOrbVisualState.LISTENING -> micLevel.coerceIn(0f, 1f)
        VoiceOrbVisualState.THINKING -> 0.45f
        VoiceOrbVisualState.CONNECTING -> 0.25f
        VoiceOrbVisualState.IDLE -> 0.12f
        VoiceOrbVisualState.MUTED, VoiceOrbVisualState.ERROR -> 0f
    }

    val smoothedAudio by animateFloatAsState(
        targetValue = activeAmplitude,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f),
        label = "orb_audio_smooth"
    )

    val targetEnergy = when (visualState) {
        VoiceOrbVisualState.SPEAKING -> 1.0f
        VoiceOrbVisualState.THINKING -> 0.75f
        VoiceOrbVisualState.LISTENING -> 0.42f
        VoiceOrbVisualState.CONNECTING -> 0.38f
        VoiceOrbVisualState.IDLE -> 0.18f
        VoiceOrbVisualState.MUTED, VoiceOrbVisualState.ERROR -> 0.05f
    }

    val smoothedEnergy by animateFloatAsState(
        targetValue = targetEnergy,
        animationSpec = tween(durationMillis = 360),
        label = "orb_energy_smooth"
    )

    val targetScale = when (visualState) {
        VoiceOrbVisualState.SPEAKING -> 1.0f + smoothedAudio * 0.11f
        VoiceOrbVisualState.LISTENING -> 1.0f + smoothedAudio * 0.07f
        VoiceOrbVisualState.THINKING -> 0.985f
        VoiceOrbVisualState.MUTED -> 0.97f
        VoiceOrbVisualState.ERROR -> 0.95f
        else -> 1.0f
    }

    val orbScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spring(dampingRatio = 0.70f, stiffness = 280f),
        label = "orb_scale"
    )

    val breatheTransition = rememberInfiniteTransition(label = "orb_breathe")
    val breatheScale by breatheTransition.animateFloat(
        initialValue = 0.992f,
        targetValue = 1.012f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_breathe_scale"
    )

    var shaderTime by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    shaderTime += dt
                }
                lastNanos = frameNanos
            }
        }
    }

    val effectiveDimmed = if (visualState == VoiceOrbVisualState.MUTED || visualState == VoiceOrbVisualState.ERROR) 0.45f else 0f

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                val combinedScale = orbScale * (if (visualState == VoiceOrbVisualState.MUTED) 1f else breatheScale)
                scaleX = combinedScale
                scaleY = combinedScale
            }
            .clip(CircleShape)
            .background(Color(0xFF141418))
            .testTag("advanced_voice_orb"),
        contentAlignment = Alignment.Center
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            AgslCloudOrbCanvas(
                timeSec = shaderTime,
                audioLevel = smoothedAudio,
                energy = smoothedEnergy,
                dimmed = effectiveDimmed
            )
        } else {
            LegacyCloudOrbCanvas(
                timeSec = shaderTime,
                audioLevel = smoothedAudio,
                energy = smoothedEnergy,
                dimmed = effectiveDimmed
            )
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun AgslCloudOrbCanvas(
    timeSec: Float,
    audioLevel: Float,
    energy: Float,
    dimmed: Float
) {
    val shader = remember { RuntimeShader(MONOCHROME_CLOUD_ORB_AGSL) }
    Canvas(modifier = Modifier.fillMaxSize()) {
        shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        shader.setFloatUniform("uTime", timeSec)
        shader.setFloatUniform("uAudioLevel", audioLevel)
        shader.setFloatUniform("uEnergy", energy)
        shader.setFloatUniform("uDimmed", dimmed)
        drawRect(brush = ShaderBrush(shader))
    }
}

@Composable
private fun LegacyCloudOrbCanvas(
    timeSec: Float,
    audioLevel: Float,
    energy: Float,
    dimmed: Float
) {
    val speed = 0.65f + energy * 0.9f + audioLevel * 1.4f
    val phase = timeSec * speed
    val shadeScale = 1f - dimmed * 0.28f

    Canvas(modifier = Modifier.fillMaxSize()) {
        drawMonochromeCloudFallback(phase = phase, audioLevel = audioLevel, shadeScale = shadeScale)
    }
}

private fun DrawScope.drawMonochromeCloudFallback(
    phase: Float,
    audioLevel: Float,
    shadeScale: Float
) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val cy = h * 0.5f
    val r = size.minDimension * 0.5f

    // Base deep zenith to silver atmosphere gradient
    drawCircle(
        brush = Brush.linearGradient(
            0.0f to Color(0xFF101013),
            0.44f to Color(0xFF232429),
            0.62f to Color(0xFF9E9FA7),
            1.0f to Color(0xFF83848C),
            start = Offset(cx - r * 0.2f, 0f),
            end = Offset(cx + r * 0.25f, h)
        ),
        radius = r,
        center = Offset(cx, cy)
    )

    // Drifting bright luminous cloud band
    val driftX = cos(phase * 0.85f) * r * (0.24f + audioLevel * 0.16f)
    val driftY = sin(phase * 0.65f) * r * (0.12f + audioLevel * 0.14f)
    drawCircle(
        brush = Brush.radialGradient(
            0.0f to Color(0xFFF6F6F9).copy(alpha = (0.86f * shadeScale).coerceIn(0f, 1f)),
            0.55f to Color(0xFFD0D1D8).copy(alpha = (0.48f * shadeScale).coerceIn(0f, 1f)),
            1.0f to Color.Transparent,
            center = Offset(cx + driftX, cy + r * 0.08f + driftY),
            radius = r * (0.78f + audioLevel * 0.14f)
        ),
        radius = r * (0.78f + audioLevel * 0.14f),
        center = Offset(cx + driftX, cy + r * 0.08f + driftY)
    )

    // Counter-rotating soft charcoal mist shadow
    val shadowX = sin(phase * 0.9f + 1.4f) * r * 0.30f
    val shadowY = cos(phase * 0.7f) * r * 0.18f
    drawCircle(
        brush = Brush.radialGradient(
            0.0f to Color(0xFF0E0E11).copy(alpha = 0.82f),
            0.62f to Color(0xFF1C1D22).copy(alpha = 0.42f),
            1.0f to Color.Transparent,
            center = Offset(cx + shadowX, cy - r * 0.36f + shadowY),
            radius = r * 0.82f
        ),
        radius = r * 0.82f,
        center = Offset(cx + shadowX, cy - r * 0.36f + shadowY)
    )

    // Lower mist bloom
    val mistX = cos(phase * 1.15f + 2.2f) * r * 0.26f
    drawCircle(
        brush = Brush.radialGradient(
            0.0f to Color(0xFFE4E5EB).copy(alpha = (0.58f * shadeScale).coerceIn(0f, 1f)),
            0.6f to Color(0xFFB3B4BC).copy(alpha = (0.28f * shadeScale).coerceIn(0f, 1f)),
            1.0f to Color.Transparent,
            center = Offset(cx + mistX, cy + r * 0.42f),
            radius = r * 0.74f
        ),
        radius = r * 0.74f,
        center = Offset(cx + mistX, cy + r * 0.42f)
    )
}
