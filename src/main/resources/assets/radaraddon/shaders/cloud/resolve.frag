#version 330 core
in vec2 uv;
layout(location=0) out vec4 cloud;
layout(location=1) out vec4 metadata;
#include "depth.glsl"
uniform sampler2D Fresh, FreshMeta, History, HistoryMeta;
uniform mat4 InverseView, PreviousViewProjection;
uniform mat4 PreviousInverseViewProjection, CurrentViewProjection;
uniform vec2 Resolution, SampleOffset;
uniform vec3 CameraDelta;
uniform float WindDelta;
uniform int HistoryValid;
const vec3 WIND = vec3(6.0, 0.0, 1.8);

void main() {
    vec3 eyeRay = cloudEyeRay(uv);
    vec3 ray = normalize(mat3(InverseView) * eyeRay);
    float scene = cloudSceneDistance(uv, eyeRay);
    ivec2 pixel = ivec2(gl_FragCoord.xy), extent = textureSize(Fresh, 0);
    vec2 cell = (vec2(pixel) - SampleOffset) * 0.5;
    ivec2 origin = ivec2(floor(cell + 0.5));
    vec4 fresh = vec4(0.0), lo = vec4(1.0), hi = vec4(0.0);
    float total = 0.0, moment = 0.0, opacity = 0.0;
    // A small fresh footprint provides a coherent fallback after a cut/stall.
    // It is only a fallback: valid history and selected current traces retain detail.
    // Reject samples behind a different foreground surface, especially the player's aircraft.
    for (int y = -1; y <= 1; ++y) for (int x = -1; x <= 1; ++x) {
        ivec2 at = clamp(origin + ivec2(x, y), ivec2(0), extent - 1);
        vec2 depth = texelFetch(FreshMeta, at, 0).rg;
        vec4 value = texelFetch(Fresh, at, 0);
        float separation = abs(depth.y - scene) / max(1.0, scene * 0.012);
        vec2 delta = vec2(origin + ivec2(x, y)) - cell;
        float spatial = exp(-dot(delta, delta) * 2.0);
        float w = spatial * exp(-min(separation, 40.0));
        fresh += value * w; total += w;
        float mass = w * value.a;
        moment += depth.x * mass; opacity += mass;
        if (separation < 4.0) { lo = min(lo, value); hi = max(hi, value); }
    }
    float mean = opacity > 0.00001 ? moment / opacity : scene;
    fresh = total > 0.00001 ? fresh / total : vec4(0.0);
    bool selected = all(equal(pixel & ivec2(1), ivec2(SampleOffset)));
    lo = min(lo, fresh); hi = max(hi, fresh);
    cloud = fresh;
    // No matching trace is an unresolved pixel, not a measured clear-sky ray.
    // The display compositor must retrace it instead of accepting a fog-shaped hole.
    metadata = vec4(mean, scene, 0.0, total > 0.00001 ? 1.0 : 0.0);
    if (HistoryValid == 0 || metadata.w < 0.5 || hi.a < 0.002) return;

    // World-space wind has the opposite sign to the density coordinates' drift.
    // Convert this frame's cloud point to the previous camera's relative space.
    vec3 previousPoint = ray * mean + CameraDelta + WIND * WindDelta;
    vec4 clip = PreviousViewProjection * vec4(previousPoint, 1.0);
    if (clip.w <= 0.0) return;
    vec2 oldUV = clip.xy / clip.w * 0.5 + 0.5;
    vec2 margin = 0.5 / Resolution;
    if (any(lessThan(oldUV, margin)) || any(greaterThan(oldUV, 1.0 - margin))) return;
    vec4 oldMeta = texture(HistoryMeta, oldUV);
    float expected = length(previousPoint);
    if (oldMeta.w < 0.5 || oldMeta.z >= 4.0
            || abs(oldMeta.x - expected) > max(35.0, mean * 0.08)
            || oldMeta.y < expected + 2.0 || scene < mean + 2.0) return;

    // Verify the old ray-depth really lands at this pixel; stale motion estimates must
    // not drag a cloud across the screen during fast translation or a camera turn.
    vec4 oldFar = PreviousInverseViewProjection * vec4(oldUV * 2.0 - 1.0, 1.0, 1.0);
    vec3 oldPoint = normalize(oldFar.xyz / oldFar.w) * oldMeta.x;
    vec3 currentPoint = oldPoint - CameraDelta - WIND * WindDelta;
    vec4 currentClip = CurrentViewProjection * vec4(currentPoint, 1.0);
    if (currentClip.w <= 0.0) return;
    vec2 currentUV = currentClip.xy / currentClip.w * 0.5 + 0.5;
    if (length((currentUV - uv) * Resolution) > 1.5) return;
    float currentMean = dot(currentPoint, ray);
    if (currentMean <= 0.0 || currentMean >= scene - 2.0) return;
    vec4 old = clamp(texture(History, oldUV), max(vec4(0.0), lo - 0.025), min(vec4(1.0), hi + 0.025));
    float retain = selected ? 0.75 : 1.0;
    vec4 measured = selected ? texelFetch(Fresh, pixel / 2, 0) : fresh;
    float measuredMean = selected ? texelFetch(FreshMeta, pixel / 2, 0).r : mean;
    cloud = mix(measured, old, retain);
    metadata.x = mix(measuredMean, currentMean, retain);
    metadata.z = selected ? 0.0 : oldMeta.z + 1.0;
}

