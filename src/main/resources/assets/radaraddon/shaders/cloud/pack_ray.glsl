#include "pack_depth.glsl"
uniform mat4 InvClip;
uniform vec2 InvScale;
uniform vec4 Climate; // above sea, solar elevation sine, rain, base Y

// Use exactly the same ray and metric depth for the trace and the silhouette test.
// The forward extent is radial. Looking along a cloud deck is a valid ray.
bool packRay(vec2 at, out vec3 ray, out float reach) {
    vec2 ndc = 2.0*at - 1.0;
    vec4 q = InvClip * vec4(ndc, 0.0, 1.0);
    float axial = packDepth(at);
    if (!(axial > 0.0 && dot(q.xyz,q.xyz) > 1e-10 && abs(q.w) > 1e-10)) return false;
    ray = normalize(q.xyz) * sign(q.w);
    reach = min(axial * length(vec3(ndc * InvScale, 1.0)), 60000.0);
    return true;
}

vec2 slab(float base, float top, float dy, float reach) {
    if (abs(dy) < 1e-7) return CameraHeight >= base && CameraHeight <= top ? vec2(0,reach) : vec2(0);
    vec2 interval = (vec2(base, top) - CameraHeight) / dy;
    return vec2(max(0.0, min(interval.x,interval.y)), min(reach, max(interval.x,interval.y)));
}

float deckTop(float rain) {
    return Climate.w + 980.0 + 620.0 * rain;
}
