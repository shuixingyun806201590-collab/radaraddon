uniform sampler2D Sampler1;
uniform vec2 MeshPlanes;
uniform vec2 FxViewport;
// User 12-02: Distant Horizons' own depth and planes (DhPlanes.x 0: none this frame). With the far mesh on, Sampler1 is the
// mesh's depth only (0 where vanilla or DH own the pixel), so far trails, sprites and bodies showed through DH's terrain.
uniform sampler2D DhDepth;
uniform vec2 DhPlanes;
// Particle, sprite and supersampled body outputs use straight alpha. Never
// feed a non-finite source into a blend, even when its opacity would be zero.
vec4 farFxOutput(vec4 rgba) {
    if (any(isnan(rgba)) || any(isinf(rgba))) discard;
    return clamp(rgba, vec4(0.0), vec4(8.0, 8.0, 8.0, 1.0));
}

bool farFxOccluded(float axial) {
    if (isnan(axial) || isinf(axial) || axial <= 0.0) return true;
    if (DhPlanes.x > 0.0 && DhPlanes.y > DhPlanes.x) {
        ivec2 ds = textureSize(DhDepth, 0);
        float dd = texelFetch(DhDepth, clamp(ivec2(gl_FragCoord.xy * vec2(ds) / FxViewport), ivec2(0), ds - 1), 0).r;
        if (dd < 1.0) {
            float n = DhPlanes.x, f = DhPlanes.y;
            float dhAxial = n * f / max(f * (1.0 - dd) + n * dd, 1e-8);
            if (axial > dhAxial + 0.25) return true;
        }
    }
    if (!(MeshPlanes.x > 0.0 && MeshPlanes.y > MeshPlanes.x)) return false;
    ivec2 size = textureSize(Sampler1, 0);
    ivec2 pixel = clamp(ivec2(gl_FragCoord.xy * vec2(size) / FxViewport), ivec2(0), size - 1);
    float terrain = texelFetch(Sampler1, pixel, 0).r;
    // Zero marks vanilla-owned pixels. The hardware test handles their normal scene depth.
    if (terrain <= 0.0 || terrain >= 1.0) return false;
    float near = MeshPlanes.x, far = MeshPlanes.y;
    // Keep a quarter-block tie bias at any range. A depth-buffer epsilon grows quadratically
    // with distance and used to expose small targets just behind distant ridge crests.
    float ridge = near * far / max(far * (1.0 - terrain) + near * terrain, 1e-8);
    return axial > ridge + 0.25;
}
