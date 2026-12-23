package com.adshield.app.ui.liquid

/**
 * AGSL programs behind the liquid look (used on Android 13+; older phones get a gradient fallback).
 * Plain strings with no Kotlin interpolation, so the same text can be compiled and previewed with Skia.
 */
internal object LiquidShaders {

    /**
     * Calm liquid backdrop: coloured light and a few large, out-of-focus shapes that drift,
     * merge and part. No hard edges, so the screen stays clean and the glass has something
     * soft to bend.
     */
    const val BACKGROUND = """
uniform float2 resolution;
uniform float time;
uniform float dark;
layout(color) uniform half4 bgTop;
layout(color) uniform half4 bgBottom;
layout(color) uniform half4 dropA;
layout(color) uniform half4 dropB;
layout(color) uniform half4 dropC;
// xy = centre (in screen widths), z = radius. Moved on the CPU so the per-pixel work stays small.
uniform float4 drops[9];

float glowAt(float2 p, float2 c, float k) {
    float2 d = p - c;
    return exp(-dot(d, d) * k);
}

half4 main(float2 coord) {
    float H = resolution.y / resolution.x;
    float2 p = coord / resolution.x;
    float3 col = mix(float3(bgTop.rgb), float3(bgBottom.rgb), clamp(p.y / H, 0.0, 1.0));
    float amt = dark > 0.5 ? 0.40 : 0.55;
    col = mix(col, float3(dropA.rgb), glowAt(p, float2(0.10 + 0.18 * sin(time * 0.13), 0.22), 3.4) * amt);
    col = mix(col, float3(dropB.rgb), glowAt(p, float2(0.96, H * 0.46 + 0.16 * sin(time * 0.11)), 3.0) * amt);
    col = mix(col, float3(dropC.rgb), glowAt(p, float2(0.18 + 0.15 * cos(time * 0.09), H * 0.88), 3.2) * amt);

    float sum = 0.0;
    float2 grad = float2(0.0);
    float3 tint = float3(0.0);
    for (int k = 0; k < 9; k++) {
        float2 d = p - drops[k].xy;
        float dd = dot(d, d) + 0.00002;
        float q = drops[k].z * drops[k].z / dd;
        float f = q * q;
        sum += f;
        grad += -4.0 * f * d / dd;
        float m = drops[k].w;
        float3 c = m < 0.5 ? float3(dropA.rgb) : (m < 1.5 ? float3(dropB.rgb) : float3(dropC.rgb));
        tint += c * f;
    }
    float F = sqrt(sum);
    tint /= max(sum, 0.00001);

    // A very wide edge here, plus a blur pass in the app, keeps the shapes out of focus.
    float cover = smoothstep(0.42, 1.65, F);
    float2 outward = -grad / max(length(grad), 0.00001);
    float lit = dot(outward, float2(-0.55, -0.835));
    float rim = cover * (1.0 - smoothstep(1.0, 3.0, F));
    float3 body = mix(col, tint, dark > 0.5 ? 0.66 : 0.58);
    body += float3(rim * max(lit, 0.0) * (dark > 0.5 ? 0.07 : 0.20));
    body += mix(tint, float3(1.0), 0.5) * rim * max(-lit, 0.0) * (dark > 0.5 ? 0.11 : 0.14);
    col = mix(col, body, cover);
    float halo = smoothstep(0.18, 1.0, F) * (1.0 - cover);
    col += tint * halo * halo * (dark > 0.5 ? 0.20 : 0.05);

    // Tiny dither keeps the smooth gradients free of banding.
    col += (fract(sin(dot(coord, float2(41.3, 289.1))) * 758.5453) - 0.5) / 255.0;
    return half4(half3(clamp(col, 0.0, 1.0)), 1.0);
}
"""

    /** Rounded-rect liquid lens: bends, splits and ripples whatever is behind a glass surface. */
    const val LENS = """
uniform shader content;
uniform float2 size;
uniform float radius;
uniform float bezel;
uniform float refraction;
uniform float time;
uniform float2 touch;
uniform float ripple;
uniform float density;
uniform float dark;
layout(color) uniform half4 tint;
layout(color) uniform half4 glow;

float box(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

half4 main(float2 coord) {
    float2 hs = size * 0.5;
    float2 p = coord - hs;
    float r = min(radius, min(hs.x, hs.y));
    float d = box(p, hs, r);
    float2 n = float2(
        box(p + float2(1.0, 0.0), hs, r) - box(p - float2(1.0, 0.0), hs, r),
        box(p + float2(0.0, 1.0), hs, r) - box(p - float2(0.0, 1.0), hs, r)
    );
    n /= max(length(n), 0.0001);

    float b = max(min(bezel, min(hs.x, hs.y)), 1.0);
    float t = clamp(1.0 + d / b, 0.0, 1.0);
    float2 off = -n * t * t * refraction;
    // Slow watery wobble across the whole pane.
    off += float2(
        sin(coord.y / (15.0 * density) + time * 1.5),
        cos(coord.x / (19.0 * density) + time * 1.2)
    ) * 2.2 * density;

    float ring = 0.0;
    if (ripple < 1.0) {
        float2 v = coord - touch;
        float dist = length(v);
        float x = (dist - ripple * (size.x * 0.9 + size.y * 0.5)) / (13.0 * density);
        ring = exp(-x * x) * (1.0 - ripple);
        off += v / max(dist, 1.0) * ring * 18.0 * density;
    }

    float2 lo = float2(0.5);
    float2 hi = size - float2(0.5);
    half4 base = content.eval(clamp(coord, lo, hi));
    half4 sr = content.eval(clamp(coord + off * 1.18, lo, hi));
    half4 sg = content.eval(clamp(coord + off, lo, hi));
    half4 sb = content.eval(clamp(coord + off * 0.82, lo, hi));
    float3 safe = dark > 0.5 ? float3(0.05, 0.06, 0.14) : float3(0.92, 0.94, 0.99);
    float3 baseRgb = mix(safe, float3(base.rgb) / max(float(base.a), 0.001), clamp(float(base.a), 0.0, 1.0));
    float3 srRgb = float3(sr.rgb) / max(float(sr.a), 0.001);
    float3 sgRgb = float3(sg.rgb) / max(float(sg.a), 0.001);
    float3 sbRgb = float3(sb.rgb) / max(float(sb.a), 0.001);
    float3 col;
    col.r = mix(baseRgb.r, srRgb.r, smoothstep(0.65, 0.99, float(sr.a)));
    col.g = mix(baseRgb.g, sgRgb.g, smoothstep(0.65, 0.99, float(sg.a)));
    col.b = mix(baseRgb.b, sbRgb.b, smoothstep(0.65, 0.99, float(sb.a)));

    float lum = dot(col, float3(0.2126, 0.7152, 0.0722));
    col = mix(float3(lum), col, 1.32);
    col = mix(col, float3(tint.rgb), float(tint.a));

    // Domed 3D body: bright upper half, deeper belly.
    float v01 = clamp(coord.y / size.y, 0.0, 1.0);
    col += float3((1.0 - smoothstep(0.0, 0.52, v01)) * (dark > 0.5 ? 0.055 : 0.13));
    col *= 1.0 - smoothstep(0.55, 1.0, v01) * (dark > 0.5 ? 0.12 : 0.035);

    float2 l = float2(-0.55, -0.835);
    float edge = 1.0 - smoothstep(0.0, 1.9 * density, -d);
    float soft = 1.0 - smoothstep(0.0, 10.0 * density, -d);
    float lit = max(dot(n, l), 0.0);
    float back = max(dot(n, -l), 0.0);
    col += float3(edge * (0.14 + 0.58 * lit * lit) + soft * soft * lit * lit * 0.16);
    col += float3(glow.rgb) * (soft * soft * back * back * 0.55 + edge * back * 0.38) * float(glow.a);
    col += float3(ring * 0.10);

    return half4(half3(clamp(col, 0.0, 1.0)), 1.0);
}
"""

    /** The power button: one smooth, gently breathing drop of liquid glass with a soft halo. */
    const val ORB = """
uniform shader content;
uniform float2 size;
uniform float time;
uniform float live;
uniform float dark;
layout(color) uniform half4 accent;

half4 main(float2 coord) {
    float s = min(size.x, size.y);
    float2 p = (coord - size * 0.5) / s;
    float dist = length(p);
    float a = atan(p.y, p.x + 0.00001);

    float wob = 1.0 + (0.006 + 0.010 * live) * sin(3.0 * a + time * 1.6)
        + 0.007 * live * sin(5.0 * a - time * 2.1);
    float R = 0.320 * wob;
    float F = R / max(dist, 0.0001);
    float cover = smoothstep(0.990, 1.010, F);

    // Everything fades before the square's border so no seam can show.
    float fade = 1.0 - smoothstep(0.40, 0.495, dist);
    float3 col = float3(content.eval(coord).rgb);
    float breathe = 0.90 + 0.10 * sin(time * 1.4);
    float halo = exp(-max(dist - R, 0.0) * 19.0) * (1.0 - cover);
    col += float3(accent.rgb) * halo * fade * (0.12 + 0.36 * live) * breathe;
    float shadow = 1.0 - smoothstep(0.26, 0.45, length(p - float2(0.018, 0.055)));
    col *= 1.0 - shadow * (1.0 - cover) * fade * (dark > 0.5 ? 0.20 : 0.10);

    if (cover > 0.0) {
        float2 nxy = p / R;
        float r2 = min(dot(nxy, nxy), 1.0);
        float h = sqrt(1.0 - r2);
        float3 n = normalize(float3(nxy, h + 0.02));
        float3 l = normalize(float3(-0.52, -0.66, 0.55));

        float2 flow = float2(sin(p.y * 15.0 + time * 1.3), cos(p.x * 13.0 - time * 1.1)) * s * 0.010;
        float bend = r2 * r2;
        float2 rc = coord - nxy * s * (0.050 + 0.170 * bend) + flow;
        float2 lo = float2(0.5);
        float2 hi = size - float2(0.5);
        float3 through;
        through.r = float(content.eval(clamp(rc - nxy * s * 0.022 * bend, lo, hi)).r);
        through.g = float(content.eval(clamp(rc, lo, hi)).g);
        through.b = float(content.eval(clamp(rc + nxy * s * 0.022 * bend, lo, hi)).b);

        float edge = 1.0 - h;
        float3 body = mix(through, float3(accent.rgb), 0.18 + 0.42 * live);
        body *= 1.0 - edge * edge * (dark > 0.5 ? 0.26 : 0.10);
        float caustic = max(dot(nxy, -l.xy), 0.0);
        body += mix(float3(accent.rgb), float3(1.0), 0.55) * caustic * caustic * 0.35;
        body += float3(edge * edge * edge * 0.32);
        col = mix(col, clamp(body, 0.0, 1.0), cover);
    }
    // Transparent towards the border, so neighbouring glows are never cut off.
    float alpha = max(fade, cover);
    return half4(half3(clamp(col, 0.0, 1.0) * alpha), alpha);
}
"""
}
