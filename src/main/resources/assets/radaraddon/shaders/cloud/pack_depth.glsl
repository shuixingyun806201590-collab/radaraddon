// The pack final image is never sampled. All three depth samplers point at
// read-only textures separate from the draw target, with their own projections.
uniform sampler2D Scene, Distant, Terrain;
uniform ivec2 DepthSources;
uniform vec4 Planes; // native near/far, DH near/far
uniform vec2 TerrainPlanes;
uniform float CameraHeight;

float packLimit(sampler2D depthMap, vec2 p, vec2 clipPlanes, bool privateMesh) {
    ivec2 size = textureSize(depthMap, 0);
    if (any(lessThanEqual(size, ivec2(0)))) return 0.0;
    float d = texelFetch(depthMap, clamp(ivec2(p * vec2(size)), ivec2(0), size - 1), 0).r;
    if (!(d >= 0.0 && d <= 1.0)) return 0.0;
    // DhGroundComposite.prime writes zero to yield this pixel to MC or DH.
    // Only their own depth determines occlusion there. Zero on MC/DH is near.
    if (d == 1.0 || (privateMesh && d == 0.0)) return 1e8;
    // A valid depth but missing projection is an occluder, never an empty sky.
    if (!(clipPlanes.x > 0.0 && clipPlanes.y > clipPlanes.x)) return 0.0;
    float limit = clipPlanes.x * clipPlanes.y / mix(clipPlanes.y, clipPlanes.x, d);
    return isnan(limit) || isinf(limit) ? 0.0 : limit;
}

float packDepth(vec2 p) {
    float limit = packLimit(Scene, p, Planes.xy, false);
    if (DepthSources.x != 0) limit = min(limit, packLimit(Distant, p, Planes.zw, false));
    if (DepthSources.y != 0) limit = min(limit, packLimit(Terrain, p, TerrainPlanes, true));
    return limit;
}

// Both overlays use straight alpha, only on draw buffer zero. Preserve the
// destination alpha. Keep non-finite data out of any following bloom/resolve.
vec4 packColour(vec3 rgb, float alpha) {
    vec4 value = vec4(rgb, alpha);
    if (alpha < .001 || any(isnan(value)) || any(isinf(value))) discard;
    return clamp(value, vec4(0.0), vec4(6.0, 6.0, 6.0, 1.0));
}
