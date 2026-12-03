#version 330 core
in vec2 uv;
out vec4 result;
#include "depth.glsl"
#include "volume.glsl"
uniform sampler2D Cloud, Metadata;
uniform sampler2D Classification;
uniform int HasClassification;
uniform vec2 Resolution;

vec4 homogeneousCloud(vec2 origin, vec3 wx, vec3 wy, ivec2 extent) {
    // The depth factor is common to all nine valid taps and cancels out of
    // normalization. Pair adjacent Gaussian taps on each axis: four bilinear
    // lookups still cover the original 3x3 footprint, including clamped borders.
    vec2 paired = vec2(wx.x + wx.y, wy.x + wy.y);
    vec2 inner = vec2(-1.0) + vec2(wx.y, wy.y) / paired;
    vec2 scale = 1.0 / vec2(extent);
    vec2 base = origin + 0.5;
    vec4 sum = textureLod(Cloud, (base + inner) * scale, 0.0) * (paired.x * paired.y);
    sum += textureLod(Cloud, (base + vec2(1.0, inner.y)) * scale, 0.0) * (wx.z * paired.y);
    sum += textureLod(Cloud, (base + vec2(inner.x, 1.0)) * scale, 0.0) * (paired.x * wy.z);
    sum += textureLod(Cloud, (base + vec2(1.0)) * scale, 0.0) * (wx.z * wy.z);
    return sum / ((paired.x + wx.z) * (paired.y + wy.z));
}

void main() {
    vec3 eyeRay = cloudEyeRay(uv);
    float scene = cloudSceneDistance(uv, eyeRay);
    float sceneTolerance = max(1.0, scene * 0.012);
    vec2 cell = uv * Resolution - 0.5, origin = floor(cell + 0.5);
    ivec2 texSize = textureSize(Cloud, 0);
    vec2 delta = origin - cell;
    vec3 dx = delta.x + vec3(-1.0, 0.0, 1.0), dy = delta.y + vec3(-1.0, 0.0, 1.0);
    vec3 wx = exp(-dx * dx * 1.2), wy = exp(-dy * dy * 1.2);

    // The current frame's internal-resolution pass certified this exact 3x3
    // footprint. Reuse one compact RG32F value for its display pixels instead
    // of each display pixel rereading nine full RGBA32F metadata values.
    // A missing summary uses the complete general filter, never assumed sky.
    vec2 summary = vec2(0.0);
    if (HasClassification != 0)
        summary = texelFetch(Classification, clamp(ivec2(origin), ivec2(0), texSize - 1), 0).rg;

    vec4 sum = vec4(0.0);
    float weights = 0.0;
    if (summary.y == 1.0 || summary.y == 2.0) {
        float difference = abs(summary.x - scene) / sceneTolerance;
        float depthWeight = exp(-min(difference, 40.0));
        // Preserve the existing weight cutoff, including its accumulation order.
        // Equal neighbours behind a thin silhouette must still take the rescue.
        for (int y = -1; y <= 1; ++y) for (int x = -1; x <= 1; ++x)
            weights += (wx[x + 1] * wy[y + 1]) * depthWeight;
        if (weights > 0.00001) {
            result = summary.y == 2.0 ? vec4(0.0) : homogeneousCloud(origin, wx, wy, texSize);
            return;
        }
    } else {
        for (int y = -1; y <= 1; ++y) for (int x = -1; x <= 1; ++x) {
            ivec2 at = clamp(ivec2(origin) + ivec2(x, y), ivec2(0), texSize - 1);
            vec2 meta = texelFetch(Metadata, at, 0).yw;
            if (meta.y < 0.5) continue;
            float difference = abs(meta.x - scene) / sceneTolerance;
            float spatial = wx[x + 1] * wy[y + 1];
            float w = spatial * exp(-min(difference, 40.0));
            // Clear neighbours still contribute their complete normalization
            // weight. Omitting it would thicken and brighten the cloud boundary.
            if (meta.y != 2.0) {
                sum += texelFetch(Cloud, at, 0) * w;
            }
            weights += w;
        }
        if (weights > 0.00001) {
            result = sum / weights;
            return;
        }
    }

    // A thin foreground silhouette may have no low-resolution representative.
    // Reintegrate only that ray, clipped by its real full-resolution surface.
    // Reuse the already classified depth; fixed jitter avoids phase flicker.
    float mean;
    vec3 ray = normalize(mat3(InverseView) * eyeRay);
    result = traceCloudPrepared(ray, scene, floor(gl_FragCoord.xy), 0.0, mean);
}


