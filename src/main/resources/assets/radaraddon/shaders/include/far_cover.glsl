// FAR-MESH unified depth composite (feat/farmesh-unified-composite): the one decision "is the mesh's fragment to be kept over
// what the scene has here". Used by the depth-prime pass (DhGroundComposite: a full-screen pass writing, per pixel, the
// nearest distance the mesh may be drawn at into the mesh's own depth buffer, in the mesh's own projection) before the
// ground pass, before the water pass, and before the shader-pack path's mesh; everything of ours drawn after it (the mesh,
// the haze band, the far clouds) is then kept by the plain depth test against it. Per pixel only: no square about the
// camera, no "chunk data has come"; an empty scene (depth 1 in both) leaves the pixel at the far plane: the mesh kept.
//
// Depths compared as eye-space distance along the view axis (blocks, positive): the scene's from its depth textures by their
// own planes (vanilla: this frame's projection; Distant Horizons: its near / far).
//
// FarScene: x, y vanilla's near and far planes; z, w Distant Horizons' (z 0: no DH depth this frame).
// FarBias:  x the floor (blocks), y relative to the distance (0.002 = 0.2 %); for a scene fragment on a level top face (off
//           while z is 0) also z the height the mesh must stand over it (blocks, vertical), w relative to the distance.
//           The mesh is kept only where it lies nearer than the scene by more than this.
// FarProj:  x, y the scene projection's [0][0] and [1][1] (eye position from depth, for the top-face test); z, w the mesh
//           projection's near and far (the depth written).
// FarUp:    xyz the world's up in eye space; w the height the mesh must stand over any scene fragment (0 off; the water pass).

float farLinear(float d, float n, float f) {
    // Stable window-depth inverse: avoid subtracting almost equal far-plane terms.
    return n * f / max(f * (1.0 - d) + n * d, 1e-8);
}

// window depth [0, 1] of eye distance z in a perspective projection with planes n, f (the inverse of farLinear)
float farDepthFor(float z, float n, float f) {
    // Algebraically equivalent, with fewer cancellation-prone intermediates.
    return clamp((f / (f - n)) * (1.0 - n / z), 0.0, 1.0);
}

// eye-space distance of the scene at pixel p (integer coordinates of the vanilla depth texture), vanilla and DH both; 1e30
// where neither drew. n: the near plane of the one that won (its depth's step there, farQuant)
// FarEmptyGap: depths within it of 1 taken as nothing drawn (0: exactly 1 only; the shader-pack prime: 1e-5, as its
// composite's own sky test, a pack's copy or DH depth not always cleared to exactly 1)
uniform float FarEmptyGap;

float farSceneZN(sampler2D mc, sampler2D dh, ivec2 p, vec4 scene, out float n) {
    float z = 1e30;
    n = scene.x;
    ivec2 ms = textureSize(mc, 0);
    float vd = texelFetch(mc, clamp(p, ivec2(0), ms - 1), 0).r;
    if (vd < 1.0 - FarEmptyGap) z = farLinear(vd, scene.x, scene.y);
    if (scene.z > 0.0) {
        ivec2 ds = textureSize(dh, 0);
        // Sample the same pixel centre as the normalized-UV pack owner path.
        // Clamp neighbours before mapping, including the top-face edge taps.
        vec2 uv = (vec2(clamp(p, ivec2(0), ms - 1)) + 0.5) / vec2(ms);
        float dd = texelFetch(dh, clamp(ivec2(uv * vec2(ds)), ivec2(0), ds - 1), 0).r;
        if (dd < 1.0 - FarEmptyGap) {
            float zd = farLinear(dd, scene.z, scene.w);
            if (zd < z) {
                z = zd;
                n = scene.z;
            }
        }
    }
    return z;
}

float farSceneZ(sampler2D mc, sampler2D dh, ivec2 p, vec4 scene) {
    float n;
    return farSceneZN(mc, dh, p, scene, n);
}

// two steps of a 24-bit depth at distance z with near plane n (z^2 / (n 2^24) each): the scene's own depth error, added to the
// bias so that a coarse depth far off (a small near plane) never lets the mesh through a wall by its rounding (AIRC 11-25 (2))
float farQuant(float z, float n) {
    return 2.0 * z * z / (max(n, 1e-3) * 16777216.0);
}

// eye position of the scene at pixel p of a viewport of size vp, its distance z
vec3 farEyePos(ivec2 p, vec2 vp, float z, vec4 proj) {
    vec2 ndc = (vec2(p) + 0.5) / vp * 2.0 - 1.0;
    return vec3(ndc.x * z / proj.x, ndc.y * z / proj.y, -z);
}

// the scene's fragment at p is on a level top face (its normal near the world's up). Across a depth step (leaf edge, a ship's
// side, the loaded edge's wall top) the nearer-agreeing neighbour of each axis is taken; where on an axis both neighbours step
// away by more than 2 % the face is not known and taken as a top face (the larger bias: the mesh not drawn over it)
bool farTopFace(sampler2D mc, sampler2D dh, ivec2 p, float z, vec4 scene, vec4 proj, vec3 up) {
    vec2 vp = vec2(textureSize(mc, 0));
    float zl = farSceneZ(mc, dh, p - ivec2(1, 0), scene), zr = farSceneZ(mc, dh, p + ivec2(1, 0), scene);
    float zd = farSceneZ(mc, dh, p - ivec2(0, 1), scene), zu = farSceneZ(mc, dh, p + ivec2(0, 1), scene);
    float lim = 0.02 * z;
    bool xr = abs(zr - z) <= abs(zl - z), yu = abs(zu - z) <= abs(zd - z);
    float zx = xr ? zr : zl, zy = yu ? zu : zd;
    if (abs(zx - z) > lim || abs(zy - z) > lim) return true;
    vec3 c = farEyePos(p, vp, z, proj);
    vec3 dx = farEyePos(p + ivec2(xr ? 1 : -1, 0), vp, zx, proj) - c;
    vec3 dy = farEyePos(p + ivec2(0, yu ? 1 : -1), vp, zy, proj) - c;
    vec3 n = normalize(cross(dx, dy));
    return abs(dot(n, up)) > 0.7;
}

// the nearest eye distance the mesh may be kept at, at p: the scene's less the bias (by the scene's distance: the mesh's own
// differs from it by under the bias, so b(sceneZ) and b(meshZ) differ by under 0.2 % of 0.2 %); 1e30: no scene, all kept
float farLimitZ(sampler2D mc, sampler2D dh, ivec2 p, vec4 scene, vec4 bias, vec4 proj, vec4 up) {
    float sn;
    float sz = farSceneZN(mc, dh, p, scene, sn);
    if (sz >= 1e29) return 1e30;
    float q = farQuant(sz, sn);
    float b = max(bias.x, bias.y * sz) + q;
    // vertical clearance (server session 11-25: the mesh's water face lies 0.05 over the sea, vanilla's water surface some 0.11
    // under it; the mesh's ground coplanar with vanilla's top faces at its samples): between two near level surfaces a height
    // gap h is h / down in eye depth (down: the ray's fall per unit of eye depth), unbounded at grazing angles where a
    // distance bias is not. up.w: for every pixel (the water pass: the mesh's water is a level plane); bias.z: top faces only
    vec3 r = farEyePos(p, vec2(textureSize(mc, 0)), 1.0, proj);
    float down = -dot(r, up.xyz);
    if (up.w > 0.0) b = max(b, (down > 1e-4 ? up.w / down : 1e30) + q);
    if (bias.z > 0.0 && farTopFace(mc, dh, p, sz, scene, proj, up.xyz)) b = max(b, max(down > 1e-4 ? bias.z / down : 1e30, bias.w * sz) + q);
    return sz - b;
}
