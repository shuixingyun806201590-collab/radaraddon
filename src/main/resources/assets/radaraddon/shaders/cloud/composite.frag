#version 330 core
in vec2 uv;
out vec4 result;
#include "depth.glsl"
#include "volume.glsl"
#include "ground_shadow.glsl"
uniform sampler2D Cloud, Metadata;
uniform sampler2D WaterCoverage;
uniform int RepairWaterOnly;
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
    if (RepairWaterOnly != 0 && texelFetch(WaterCoverage, ivec2(gl_FragCoord.xy), 0).r < 0.5) discard;
    vec3 eyeRay = cloudEyeRay(uv);
    float scene = cloudSceneDistance(uv, eyeRay);
    float sceneTolerance = max(1.0, scene * 0.012);
    vec2 cell = uv * Resolution - 0.5, origin = floor(cell + 0.5);
    ivec2 texSize = textureSize(Cloud, 0);
    // All four bilinear contributors are measured sky or validated sky
    // reconstructions. Depth boundaries still take the conservative gather.
    if(scene>=REACH-.5){
        ivec2 b=ivec2(floor(cell)),last=texSize-1;
        vec2 a=texelFetch(Metadata,clamp(b,ivec2(0),last),0).yw;
        vec2 c=texelFetch(Metadata,clamp(b+ivec2(1,0),ivec2(0),last),0).yw;
        vec2 d=texelFetch(Metadata,clamp(b+ivec2(0,1),ivec2(0),last),0).yw;
        vec2 e=texelFetch(Metadata,clamp(b+ivec2(1),ivec2(0),last),0).yw;
        vec2 nearest=min(min(a,c),min(d,e));
        if(nearest.x>=REACH-.5 && nearest.y>.5){
            result=cloudOverLitSurface(nearest.y>1.5?vec4(0.):textureLod(Cloud,uv,0.),eyeRay,scene);
            return;
        }
    }
    // Cache the same footprint once. Exact depth equality is a conservative
    // certificate; depth edges and unresolved pixels retain the original filter.
    // Validity 2 is emitted only for a proven vec4(0) measurement/reconstruction.
    // Legacy validity 1 is deliberately not treated as a clear ray.
    vec2 taps[9];
    bool homogeneous = true, allClear = true;
    float commonScene = 0.0;
    for (int y = -1; y <= 1; ++y) for (int x = -1; x <= 1; ++x) {
        int index = (y + 1) * 3 + x + 1;
        ivec2 at = clamp(ivec2(origin) + ivec2(x, y), ivec2(0), texSize - 1);
        vec2 meta = texelFetch(Metadata, at, 0).yw;
        taps[index] = meta;
        if (index == 0) commonScene = meta.x;
        homogeneous = homogeneous && meta.y >= 0.5 && meta.x == commonScene;
        allClear = allClear && meta.y == 2.0;
    }

    // All samples are certified zero. The centre has spatial weight >=
    // exp(-0.6), so an accepted centre alone clears the normalization cutoff.
    // A foreground silhouette with no match still takes the depth rescue.
    if (allClear && abs(taps[4].x-scene) / sceneTolerance < 4.0) {
        result = cloudOverLitSurface(vec4(0.0), eyeRay, scene);
        return;
    }
    vec2 delta = origin - cell;
    vec3 dx = delta.x + vec3(-1.0, 0.0, 1.0), dy = delta.y + vec3(-1.0, 0.0, 1.0);
    vec3 wx = exp(-dx * dx * 1.2), wy = exp(-dy * dy * 1.2);

    vec4 sum = vec4(0.0);
    float weights = 0.0;
    if (homogeneous) {
        float difference = abs(commonScene - scene) / sceneTolerance;
        float depthWeight = exp(-min(difference, 40.0));
        // Preserve the existing weight cutoff, including its accumulation order.
        // Equal neighbours behind a thin silhouette must still take the rescue.
        for (int y = -1; y <= 1; ++y) for (int x = -1; x <= 1; ++x)
            weights += (wx[x + 1] * wy[y + 1]) * depthWeight;
        if (difference < 4.0 && weights > 0.00001) {
            result = cloudOverLitSurface(allClear ? vec4(0.0) : homogeneousCloud(origin, wx, wy, texSize), eyeRay, scene);
            return;
        }
    } else {
        for (int y = -1; y <= 1; ++y) for (int x = -1; x <= 1; ++x) {
            vec2 meta = taps[(y + 1) * 3 + x + 1];
            if (meta.y < 0.5) continue;
            float difference = abs(meta.x - scene) / sceneTolerance;
            if (difference >= 4.0) continue;
            float spatial = wx[x + 1] * wy[y + 1];
            float w = spatial * exp(-min(difference, 40.0));
            // Clear neighbours still contribute their complete normalization
            // weight. Omitting it would thicken and brighten the cloud boundary.
            if (meta.y != 2.0) {
                ivec2 at = clamp(ivec2(origin) + ivec2(x, y), ivec2(0), texSize - 1);
                sum += texelFetch(Cloud, at, 0) * w;
            }
            weights += w;
        }
        if (weights > 0.00001) {
            result = cloudOverLitSurface(sum / weights, eyeRay, scene);
            return;
        }
    }

    // A thin foreground silhouette may have no low-resolution representative.
    // Reintegrate only that ray, clipped by its real full-resolution surface.
    // Reuse the already classified depth; fixed jitter avoids phase flicker.
    float mean;
    vec3 ray = normalize(mat3(InverseView) * eyeRay);
    result = cloudOverLitSurface(traceCloudPrepared(ray, scene, floor(gl_FragCoord.xy), 0.0, mean), eyeRay, scene);
}


