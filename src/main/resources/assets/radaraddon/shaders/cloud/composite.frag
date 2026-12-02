#version 330 core
in vec2 uv;
out vec4 result;
#include "depth.glsl"
#include "volume.glsl"
uniform sampler2D Cloud, Metadata;
uniform vec2 Resolution;
void main() {
    float scene = cloudSceneDistance(uv, cloudEyeRay(uv));
    vec2 cell = uv * Resolution - 0.5, origin = floor(cell + 0.5);
    ivec2 texSize = textureSize(Cloud, 0);
    vec2 delta = origin - cell;
    vec3 dx = delta.x + vec3(-1.0, 0.0, 1.0), dy = delta.y + vec3(-1.0, 0.0, 1.0);
    vec3 wx = exp(-dx * dx * 1.2), wy = exp(-dy * dy * 1.2);
    vec4 sum = vec4(0.0);
    float weights = 0.0;
    for (int y = -1; y <= 1; ++y) for (int x = -1; x <= 1; ++x) {
        // These are texel centres, not an interpolated lookup. Fetch exactly the
        // same nine values without paying for bilinear colour filtering.
        ivec2 at = clamp(ivec2(origin) + ivec2(x, y), ivec2(0), texSize - 1);
        vec4 meta = texelFetch(Metadata, at, 0);
        if (meta.w < 0.5) continue;
        float neighbor = meta.g;
        float difference = abs(neighbor - scene) / max(1.0, scene * 0.012);
        float spatial = wx[x + 1] * wy[y + 1];
        float w = spatial * exp(-min(difference, 40.0));
        sum += texelFetch(Cloud, at, 0) * w;
        weights += w;
    }
    if (weights > 0.00001) {
        result = sum / weights;
    } else {
        // A thin foreground silhouette may have no low-resolution representative.
        // Reintegrate only that ray, clipped by its real full-resolution surface.
        // A fixed jitter avoids replacing a missing sample with four-phase flicker.
        float mean, clippedScene;
        result = traceCloud(uv, floor(gl_FragCoord.xy), 0.0, mean, clippedScene);
    }
}

