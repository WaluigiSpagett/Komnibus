package app.komnibus.engine.reader

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Native Android 13+ (API 33+) AGSL GPU page-curl shader.
 * Renders a smooth cylindrical paper fold with realistic directional shadow, specular highlight,
 * and muted back-page bleed as the user turns a comic page.
 */
private const val PAGE_CURL_AGSL = """
    uniform shader pageContent;
    uniform float2 resolution;
    uniform float progress;     // 0.0 = flat, 1.0 = fully turned
    uniform float curlFromRight; // 1.0 = right-to-left (LTR next), 0.0 = left-to-right (RTL next)

    half4 main(float2 fragCoord) {
        float2 size = max(resolution, float2(1.0, 1.0));
        float2 uv = fragCoord / size;
        float p = clamp(progress, 0.0, 1.0);
        if (p <= 0.001) {
            return pageContent.eval(fragCoord);
        }

        float x = (curlFromRight > 0.5) ? uv.x : (1.0 - uv.x);
        float foldX = 1.0 - p * 1.18;
        float radius = mix(0.06, 0.14, sin(p * 3.14159265));

        // Region already revealed beneath the curled page: transparent so the next page shows through
        if (x > foldX + radius) {
            return half4(0.0, 0.0, 0.0, 0.0);
        }

        // Cylindrical curl zone
        if (x > foldX) {
            float d = (x - foldX) / radius; // [0, 1]
            float angle = asin(clamp(d, 0.0, 1.0));
            float arcOffset = radius * angle;
            float backX = foldX + arcOffset;
            float sampleX = (curlFromRight > 0.5) ? backX : (1.0 - backX);

            half4 sampled = pageContent.eval(float2(clamp(sampleX, 0.0, 1.0) * size.x, fragCoord.y));
            // Subtle warm paper back-side tint + specular cylinder highlight
            float sheen = 0.84 + 0.16 * cos(angle);
            float highlight = pow(max(0.0, 1.0 - abs(d - 0.35) * 3.2), 2.0) * 0.18;
            half3 paper = mix(sampled.rgb * half3(0.92, 0.91, 0.89), half3(0.96, 0.95, 0.93), 0.25);
            return half4(clamp(paper * sheen + highlight, 0.0, 1.0), sampled.a);
        }

        // Flat region of current page with soft cast shadow approaching the fold crease
        half4 base = pageContent.eval(fragCoord);
        float distToFold = foldX - x;
        float shadowBand = clamp(1.0 - distToFold / (radius * 1.6), 0.0, 1.0);
        float shadow = 1.0 - (shadowBand * shadowBand * 0.32 * sin(p * 3.14159265));
        return half4(base.rgb * shadow, base.a);
    }
"""

fun Modifier.pageCurlEffect(
    progress: Float,
    curlFromRight: Boolean = true,
): Modifier = composed {
    val shader = remember { RuntimeShader(PAGE_CURL_AGSL) }
    graphicsLayer {
        if (progress > 0.001f && size.width > 0f && size.height > 0f) {
            shader.setFloatUniform("resolution", size.width, size.height)
            shader.setFloatUniform("progress", progress.coerceIn(0f, 1f))
            shader.setFloatUniform("curlFromRight", if (curlFromRight) 1f else 0f)
            renderEffect = RenderEffect
                .createRuntimeShaderEffect(shader, "pageContent")
                .asComposeRenderEffect()
        } else {
            renderEffect = null
        }
    }
}
