#version 150
uniform sampler2D DiffuseSampler;
uniform sampler2D HeatSampler;
uniform sampler2D HeatDepth;
uniform sampler2D SceneDepth;
// Distant Horizons LOD depth when available; otherwise the same texture as SceneDepth.
uniform sampler2D DhDepth;
uniform vec2 InSize;
// 0 = white-hot, 1 = black-hot. Display polarity only.
uniform float Polarity;
// 0..1 per second, supplied by PostChain.
uniform float Time;
// SCOPE-M1 (card 3.6): the M1 sight's look. Defaults keep the pod picture bit-identical: Tint 1,1,1 (x 1.0 exact), Scan 0 and
// Cell 0 (both behind an if: never a division by Cell).
uniform vec3 Tint;
uniform float Scan;
uniform float Cell;
in vec2 texCoord;
// The sampling point: texCoord, or (Cell > 0) the centre of its Cell-pixel block for the low-resolution look.
vec2 uv;
out vec4 fragColor;

float luma(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }
float lumaAt(vec2 uv) { return luma(texture(DiffuseSampler, uv).rgb); }

float hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

// Strict surface agreement rejects stale/destroyed cached geometry and geometry through walls.
// The heat pass has its own cleared depth and no polygon offset, so the same surface gives the same depth at any
// range; the tolerance is relative to distance (1-sd ~ near/z) with two depth steps as floor.
bool surfaceAgrees(vec2 uv, out vec4 heat) {
    heat = texture(HeatSampler, uv);
    float hd = texture(HeatDepth, uv).r;
    float sd = texture(SceneDepth, uv).r;
    float tolerance = max(0.00000012, (1.0 - sd) * 0.008);
    return sd < 0.9999999 && abs(hd - sd) <= tolerance;
}
bool visibleHeat(vec2 uv, out float temperature) {
    vec4 heat;
    bool agrees = surfaceAgrees(uv, heat);
    temperature = heat.r;
    return heat.a > 0.5 && agrees;
}
// Hull under the sea where only Distant Horizons water was drawn: show it as water, like the LOD sea around it.
bool underWater(vec2 uv) {
    vec4 heat;
    bool agrees = surfaceAgrees(uv, heat);
    return heat.a > 0.25 && heat.a < 0.5 && agrees;
}

// Brightest visible hot neighbour on a ring; nothing glows through a wall.
float ring(vec2 px, float radius) {
    float best = 0.0;
    for (int i = 0; i < 8; i++) {
        float a = float(i) * 0.785398 + radius * 0.37;
        float t;
        if (visibleHeat(uv + vec2(cos(a), sin(a)) * px * radius, t)) best = max(best, t);
    }
    return best;
}

void main() {
    uv = texCoord;
    if (Cell > 0.0) {
        vec2 q = Cell / InSize;
        uv = (floor(texCoord / q) + 0.5) * q;
    }
    vec2 px = 1.0 / InSize;
    float base = clamp(lumaAt(uv), 0.0, 1.0);
    float sd = texture(SceneDepth, uv).r;
    // Far-plane vanilla depth is sky only where Distant Horizons drew no LOD terrain either.
    bool lod = sd >= 0.9999999 && texture(DhDepth, uv).r < 0.9999999 || underWater(uv);
    bool sky = sd >= 0.9999999 && !lod;

    // Two-scale unsharp mask: imagers look crisp, with hard edges on hulls, blocks and shorelines.
    float nearMean = 0.25 * (lumaAt(uv + vec2(px.x * 2.0, 0.0)) + lumaAt(uv - vec2(px.x * 2.0, 0.0))
            + lumaAt(uv + vec2(0.0, px.y * 2.0)) + lumaAt(uv - vec2(0.0, px.y * 2.0)));
    float wideMean = 0.25 * (lumaAt(uv + px * vec2(6.0, 6.0)) + lumaAt(uv + px * vec2(-6.0, 6.0))
            + lumaAt(uv + px * vec2(6.0, -6.0)) + lumaAt(uv + px * vec2(-6.0, -6.0)));
    float detail = clamp((base - nearMean) * 0.7 + (base - wideMean) * 0.35, -0.3, 0.3);

    float signal;
    if (sky) {
        // Coldest thing in the picture, a touch warmer towards the horizon (texCoord.y = 0 at the bottom).
        signal = mix(0.08, 0.025, clamp(uv.y * 1.4, 0.0, 1.0));
    } else {
        // Background: wide but calm grey range so terrain reads; distance washes towards haze.
        float ground = 0.11 + 0.30 * smoothstep(0.02, 0.85, base) + detail * 0.55;
        float haze = lod ? 1.0 : smoothstep(0.9990, 0.99998, sd);
        signal = mix(ground, 0.17 + detail * 0.15, haze * 0.65);
    }

    float temperature;
    if (visibleHeat(uv, temperature)) {
        // Hot objects keep their own form: modulate temperature by visible shading and edges, never by hue.
        signal = temperature * (0.78 + 0.34 * base) + detail * 0.35;
    } else {
        // Sensor bloom: a tight ring for any heat, a wider soft ring only for really hot sources.
        float nearHot = ring(px, 3.0);
        float farHot = ring(px, 7.0);
        float glow = max(nearHot * 0.45, max(farHot - 0.55, 0.0) * 0.9);
        signal = max(signal, mix(signal, max(nearHot, farHot), clamp(glow, 0.0, 0.6)));
    }

    // Gentle S-curve for the punchy look of a real pod picture.
    signal = clamp(signal, 0.0, 1.0);
    signal = mix(signal, signal * signal * (3.0 - 2.0 * signal), 0.35);

    // Detector noise: 24 Hz temporal grain plus a faint fixed column pattern.
    vec2 cell = floor(uv * InSize);
    signal += (hash(cell + floor(Time * 24.0) * vec2(17.0, 59.0)) - 0.5) * 0.024;
    signal += (hash(vec2(cell.x, 7.0)) - 0.5) * 0.010;
    signal = clamp(signal, 0.0, 1.0);

    // Black-hot keeps the background a mid-light grey so white symbology stays readable.
    if (Polarity > 0.5) signal = 0.08 + 0.74 * (1.0 - signal);

    // Optics fall-off at the corners.
    vec2 d = texCoord - 0.5;
    signal *= 1.0 - 0.22 * dot(d, d) * 2.0;
    // SCOPE-M1: scan lines (every other pair of rows) and the tint
    if (Scan > 0.0 && mod(floor(gl_FragCoord.y * 0.5), 2.0) < 1.0) signal *= 1.0 - Scan;
    fragColor = vec4(signal * Tint, 1.0);
}
