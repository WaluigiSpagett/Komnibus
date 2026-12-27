package app.komnibus.engine.reader

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Native Android 13+ (API 33+) AGSL Contrast-Adaptive Sharpening (CAS-inspired) shader
 * tuned for comic line-art, screentones, and speech-bubble lettering.
 *
 * Sharpens soft bilinear blur on zoomed panels in real time at 60fps with zero download
 * while suppressing white ringing/halos around high-contrast black ink lines.
 */
private const val CRISP_INK_AGSL = """
    uniform shader pageContent;
    uniform float strength; // 0.0 = off, 1.0 = max adaptive sharpening

    float luma(half3 c) {
        return dot(float3(c), float3(0.299, 0.587, 0.114));
    }

    half4 main(float2 fragCoord) {
        half4 center = pageContent.eval(fragCoord);
        if (strength <= 0.001) {
            return center;
        }

        // Sample 4 cardinal neighbors + 4 diagonals at 1px offset
        half3 n = pageContent.eval(fragCoord + float2( 0.0, -1.0)).rgb;
        half3 s = pageContent.eval(fragCoord + float2( 0.0,  1.0)).rgb;
        half3 w = pageContent.eval(fragCoord + float2(-1.0,  0.0)).rgb;
        half3 e = pageContent.eval(fragCoord + float2( 1.0,  0.0)).rgb;

        half3 nw = pageContent.eval(fragCoord + float2(-1.0, -1.0)).rgb;
        half3 ne = pageContent.eval(fragCoord + float2( 1.0, -1.0)).rgb;
        half3 sw = pageContent.eval(fragCoord + float2(-1.0,  1.0)).rgb;
        half3 se = pageContent.eval(fragCoord + float2( 1.0,  1.0)).rgb;

        half3 mn = min(center.rgb, min(min(n, s), min(w, e)));
        half3 mx = max(center.rgb, max(max(n, s), max(w, e)));
        mn = 0.5 * (mn + min(mn, min(min(nw, ne), min(sw, se))));
        mx = 0.5 * (mx + max(mx, max(max(nw, ne), max(sw, se))));

        // Adaptive negative lobe weight: stronger on soft blurred regions, gentle on sharp ink edges
        half3 amp = clamp(min(mn, 1.0 - mx) / max(mx, half3(1e-4)), 0.0, 1.0);
        amp = sqrt(amp);
        float peak = -1.0 / mix(8.0, 5.0, clamp(strength, 0.0, 1.0));
        half3 weight = amp * half(peak);

        half3 sharpened = (center.rgb + (n + s + w + e) * weight) / (1.0 + 4.0 * weight);
        // Clamp softly inside local neighborhood bounds to prevent ringing halos around ink lines
        half3 clamped = clamp(sharpened, mn * 0.96, mx * 1.04);
        return half4(clamp(mix(center.rgb, clamped, half(strength)), 0.0, 1.0), center.a);
    }
"""

fun Modifier.crispInkEffect(
    enabled: Boolean,
    strength: Float = 0.68f,
): Modifier = composed {
    val shader = remember { RuntimeShader(CRISP_INK_AGSL) }
    graphicsLayer {
        if (enabled && size.width > 0f && size.height > 0f) {
            shader.setFloatUniform("strength", strength.coerceIn(0f, 1f))
            renderEffect = RenderEffect
                .createRuntimeShaderEffect(shader, "pageContent")
                .asComposeRenderEffect()
        } else {
            renderEffect = null
        }
    }
}
