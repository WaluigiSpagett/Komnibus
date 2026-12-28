#include <metal_stdlib>
#include <SwiftUI/SwiftUI_Metal.h>
using namespace metal;

/// Contrast-Adaptive Sharpening (CAS-style) Metal shader for crisp comic ink & lettering.
[[ stitchable ]] half4 crispInk(
    float2 position,
    SwiftUI::Layer layer,
    float amount
) {
    half4 c = layer.sample(position);
    half4 n = layer.sample(position + float2(0.0, -1.0));
    half4 s = layer.sample(position + float2(0.0,  1.0));
    half4 w = layer.sample(position + float2(-1.0, 0.0));
    half4 e = layer.sample(position + float2( 1.0, 0.0));

    half3 minRGB = min(c.rgb, min(min(n.rgb, s.rgb), min(w.rgb, e.rgb)));
    half3 maxRGB = max(c.rgb, max(max(n.rgb, s.rgb), max(w.rgb, e.rgb)));

    half3 blur = (n.rgb + s.rgb + w.rgb + e.rgb) * half(0.25);
    half3 detail = c.rgb - blur;

    // Suppress haloing on high-contrast ink edges while sharpening mid-contrast linework.
    half3 contrast = maxRGB - minRGB;
    half3 weight = clamp(half(1.0) - contrast * half(0.7), half(0.2), half(1.0));
    half3 sharpened = clamp(c.rgb + detail * half(amount) * weight, half(0.0), half(1.0));
    return half4(sharpened, c.a);
}
