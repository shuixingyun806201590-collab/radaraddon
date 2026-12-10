// Surface-only cloud attenuation. This is a conservative diffuse approximation:
// the native framebuffer does not expose separate direct/ambient/emissive channels.
uniform sampler2D GroundShadowMap;
uniform int GroundShadowReady;
uniform vec2 GroundShadowLayout, GroundShadowHeights;
uniform vec4 GroundShadowBounds;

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
    float level = clamp((point.y - GroundShadowHeights.x)
            / (GroundShadowHeights.y - GroundShadowHeights.x), 0.0, 1.0) * (GroundShadowLayout.y - 1.0);
    float first = floor(level), second = min(first + 1.0, GroundShadowLayout.y - 1.0);
    // Clamp inside each layer's texel centers so linear filtering never leaks
    // from the last row of one altitude into the first row of the next.
    vec2 at = clamp(centered * 0.5 + 0.5, vec2(0.5 / GroundShadowLayout.x),
                    vec2(1.0 - 0.5 / GroundShadowLayout.x));
    float a = textureLod(GroundShadowMap, vec2(at.x, (first + at.y) / GroundShadowLayout.y), 0.0).r;
    float b = textureLod(GroundShadowMap, vec2(at.x, (second + at.y) / GroundShadowLayout.y), 0.0).r;
    float direct = clamp(mix(a, b, fract(level)), 0.0, 1.0);
    return 1.0 - 0.30 * amount * (1.0 - direct);
}

vec4 cloudOverLitSurface(vec4 cloud, vec3 eyeRay, float scene) {
    float light = cloudSurfaceLight(eyeRay, scene);
    // ONE / ONE_MINUS_SRC_ALPHA: only the background transmission changes.
    // The actual cloud scattering colour is preserved, including clear-ray metadata.
    return vec4(cloud.rgb, 1.0 - (1.0 - cloud.a) * light);
}
