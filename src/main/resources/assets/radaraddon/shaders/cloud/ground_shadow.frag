#version 330 core
in vec2 uv;
out float sunlight;
#include "depth.glsl"
#include "volume.glsl"
uniform vec2 ShadowOrigin, ShadowLayout;
uniform float ShadowExtent;
uniform int ShadowLayer, ShadowSamples;

// Piecewise linear axes, keeping all 64x64 samples and the full 16 km footprint.
// Each half-axis has 12 x 64, 11 x 256 and 9 x 512 blocks. The inverse filter
// interpolates between the actual sample centres, including across each join.
vec2 shadowAxis(vec2 uv) {
    vec2 c = abs(uv) * 32.0;
    vec2 blocks = 0.25*c + 0.75*max(c-12.0,0.0) + max(c-23.0,0.0);
    return sign(uv) * blocks / 32.0;
}

void main() {
    vec2 cell = vec2(gl_FragCoord.x, gl_FragCoord.y - float(ShadowLayer) * ShadowLayout.x);
    vec2 xz = ShadowOrigin + shadowAxis(cell / ShadowLayout.x * 2.0 - 1.0) * ShadowExtent;
    vec2 heights = weatherHeightBounds();
    // Concentrate more receivers at sea, roof and ridge heights.
    float level = float(ShadowLayer) / (ShadowLayout.y - 1.0);
    float start = mix(heights.x, heights.y, level*level);
    float stepY = (heights.y - start) / float(ShadowSamples);
    float sunY = max(Sun.y, 0.08);
    float optical = 0.0;
    for (int i = 0; i < ShadowSamples; ++i) {
        if (optical > 300.0) break; // Remaining transmission is below 0.00056.
        float rise = (float(i) + 0.5) * stepY;
        vec3 point = vec3(xz + Sun.xz * (rise / sunY), start + rise).xzy;
        vec2 extras;
        vec4 weather = weatherAt(point, extras);
        optical += cloudMedium(point, weather, extras, false) * (stepY / sunY);
    }
    sunlight = exp(-optical * 0.025);
}
