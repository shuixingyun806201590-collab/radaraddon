#ifndef RADAR_GROUND_SHADOW_GLSL
#define RADAR_GROUND_SHADOW_GLSL
// Shared by the near atmospheric beams and the final surface attenuation.
uniform sampler2D GroundShadowMap;
uniform int GroundShadowReady;
uniform vec2 GroundShadowLayout, GroundShadowHeights;
uniform vec4 GroundShadowBounds;

vec2 shadowUv(vec2 centered) {
    // Inverse of shadowAxis in ground_shadow.frag. At changes in spacing the
    // bracketing texel centres are 2.875/3.5 and 13.5/15 in units of 256 blocks.
    vec2 w = abs(centered)*32.0;
    vec2 u = 4.0*w - 2.4*max(w-2.875,0.0) - 0.6*max(w-3.5,0.0)
             - max(w-13.5,0.0)/3.0 - max(w-15.0,0.0)/6.0;
    vec2 edge = vec2(0.5/GroundShadowLayout.x);
    return clamp(0.5 + sign(centered)*u/64.0, edge, 1.0-edge);
}

// Conservative attenuation: the native framebuffer has no separate direct,
// ambient or emissive channels, so do not black out objects in deep shadows.
float cloudSurfaceLight(vec3 eyeRay, float scene) {
    if (GroundShadowReady == 0 || !(scene < REACH - 1.0) || Sun.y <= 0.08) return 1.0;
    vec3 point = Camera + normalize(mat3(InverseView) * eyeRay) * scene;
    if (point.y >= GroundShadowHeights.y) return 1.0;
    vec2 centered = (point.xz + GroundShadowBounds.xy) / GroundShadowBounds.z;
    float edge = max(abs(centered.x), abs(centered.y));
    if (edge >= 1.0) return 1.0;
    float amount = smoothstep(0.08, 0.25, Sun.y) * (1.0 - smoothstep(0.80, 1.0, edge));
    amount *= GroundShadowBounds.w;
    if (amount <= 0.0) return 1.0;
    float level = sqrt(clamp((point.y - GroundShadowHeights.x)
            / (GroundShadowHeights.y - GroundShadowHeights.x), 0.0, 1.0)) * (GroundShadowLayout.y - 1.0);
    float first = floor(level), second = min(first + 1.0, GroundShadowLayout.y - 1.0);
    // Clamp inside each layer's texel centers so linear filtering never leaks
    // from the last row of one altitude into the first row of the next.
    vec2 at = shadowUv(centered);
    float a = textureLod(GroundShadowMap, vec2(at.x, (first + at.y) / GroundShadowLayout.y), 0.0).r;
    float b = textureLod(GroundShadowMap, vec2(at.x, (second + at.y) / GroundShadowLayout.y), 0.0).r;
    float direct = clamp(mix(a, b, fract(level)), 0.0, 1.0);
    return 1.0 - 0.30 * amount * (1.0 - direct);
}

// Resolve once after temporal reconstruction. Reuse the same terrain/DH depth
// as the cloud occlusion test, including the water repair and edge rescue paths.
uniform vec4 RainFog;   // target colour and local optical weight
uniform vec4 RainGrade; // near, far, chroma, skylight
vec4 cloudOverLitSurface(vec4 cloud, vec3 eyeRay, float scene, bool nativeNearest) {
    float light = cloudSurfaceLight(eyeRay, scene);
    if (RainFog.a > .0001 && nativeNearest) {
        // RenderFog handles the foreground. At the far end of the fog band,
        // converge cutout pixels to the same colour even if their shader
        // skipped fog. Use exact per-pixel depth, including clear/rescue rays.
        float guardStart = mix(RainGrade.x,RainGrade.y,.56);
        float veil = RainFog.a * smoothstep(guardStart,RainGrade.y,scene);
        cloud = mix(cloud,vec4(RainFog.rgb,1.0),veil);
    } else if (RainFog.a > .0001) {
        float grey = dot(cloud.rgb, vec3(.2126,.7152,.0722));
        cloud.rgb = mix(vec3(grey),cloud.rgb,RainGrade.z)*RainGrade.w;
        // Apply the cold tint to the premultiplied sky. Fade distant LOD into the
        // same fog as blocks. Nearby geometry and emissive light keep their colours.
        float distanceFog = smoothstep(RainGrade.x,RainGrade.y,scene);
        vec3 ray = mat3(InverseView)*eyeRay;
        float zenith = smoothstep(.03,.72,max(ray.y,0.0));
        float veil = RainFog.a * distanceFog * (1.0-.52*zenith);
        // Keep a hint of rolling strata even behind dense rain.
        float detail = clamp((grey-.50*cloud.a)*.22,-.08,.12);
        cloud = mix(cloud,vec4(RainFog.rgb*(1.0+detail),1.0),veil);
    }
    return vec4(cloud.rgb, 1.0 - (1.0 - cloud.a) * light);
}
#endif
