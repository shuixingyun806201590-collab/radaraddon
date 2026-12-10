#version 330 core
in vec2 uv;
out float sunlight;
#include "depth.glsl"
#include "volume.glsl"
uniform vec2 ShadowOrigin, ShadowLayout;
uniform float ShadowExtent;
uniform int ShadowLayer, ShadowSamples;

void main() {
    vec2 cell = vec2(gl_FragCoord.x, gl_FragCoord.y - float(ShadowLayer) * ShadowLayout.x);
    vec2 xz = ShadowOrigin + (cell / ShadowLayout.x * 2.0 - 1.0) * ShadowExtent;
    vec2 heights = weatherHeightBounds();
    float start = mix(heights.x, heights.y, float(ShadowLayer) / (ShadowLayout.y - 1.0));
    float stepY = (heights.y - start) / float(ShadowSamples);
    float sunY = max(Sun.y, 0.08);
    float optical = 0.0;
    for (int i = 0; i < ShadowSamples; ++i) {
        float rise = (float(i) + 0.5) * stepY;
        vec3 point = vec3(xz + Sun.xz * (rise / sunY), start + rise).xzy;
        vec2 extras;
        vec4 weather = weatherAt(point, extras);
        optical += density(point, weather, extras.x, false) * (stepY / sunY);
    }
    sunlight = exp(-optical * 0.025);
}
