// FAR-MESH unified depth composite (feat/farmesh-unified-composite): the one decision "is the mesh's fragment to be kept over
// what the scene has here", shared by the plain passes (far_mesh, FarPass 1 ground / 2 water) and the shader-pack composite
// (DhGroundMeshAfterPack, the same source put in front of its program). Per pixel only: no square about the camera, no
// "chunk data has come"; an empty scene (depth 1 in both) always keeps the mesh.
//
// Depths compared as eye-space distance along the view axis (blocks, positive): the mesh's from its own view position, the
// scene's from its depth textures by their own planes (vanilla: this frame's projection; Distant Horizons: its near / far).
//
// FarScene: x, y vanilla's near and far planes; z, w Distant Horizons' (z 0: no DH depth this frame).
// FarBias:  x the floor (blocks), y relative to the distance (0.002 = 0.2 %); z, w the same for a scene fragment on a level top
//           face (top-face bias, off while z is 0). The mesh is kept only where it lies nearer than the scene by more than this.
// FarProj:  x, y the projection's [0][0] and [1][1] (eye position from depth for the top-face test); z, w unused.
// FarUp:    the world's up in eye space (xyz); w unused.

float farLinear(float d, float n, float f) {
    return 2.0 * n * f / ((f + n) - (2.0 * d - 1.0) * (f - n));
}

// eye-space distance of the scene at pixel p (integer coordinates), vanilla and DH both; 1e30 where neither drew
float farSceneZ(sampler2D mc, sampler2D dh, ivec2 p, vec4 scene) {
    float z = 1e30;
    float vd = texelFetch(mc, clamp(p, ivec2(0), textureSize(mc, 0) - 1), 0).r;
    if (vd < 1.0) z = farLinear(vd, scene.x, scene.y);
    if (scene.z > 0.0) {
        ivec2 ds = textureSize(dh, 0);
        float dd = texelFetch(dh, clamp(p * ds / textureSize(mc, 0), ivec2(0), ds - 1), 0).r;
        if (dd < 1.0) z = min(z, farLinear(dd, scene.z, scene.w));
    }
    return z;
}

// eye position of the scene at pixel p of a viewport of size vp, its distance z
vec3 farEyePos(ivec2 p, vec2 vp, float z, vec4 proj) {
    vec2 ndc = (vec2(p) + 0.5) / vp * 2.0 - 1.0;
    return vec3(ndc.x * z / proj.x, ndc.y * z / proj.y, -z);
}

// the scene's fragment at p is on a level top face (its normal near the world's up). Across a depth step (leaf edge, a ship's
// side, the loaded edge's wall top) the nearer-agreeing neighbour of each axis is taken; where both neighbours of an axis step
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

// keep the mesh's fragment at distance meshZ over the scene at p
bool farKeep(sampler2D mc, sampler2D dh, ivec2 p, float meshZ, vec4 scene, vec4 bias, vec4 proj, vec3 up) {
    float sz = farSceneZ(mc, dh, p, scene);
    if (sz >= 1e29) return true;
    float b = max(bias.x, bias.y * meshZ);
    if (meshZ + b >= sz) return false;
    if (bias.z > 0.0 && farTopFace(mc, dh, p, sz, scene, proj, up)) b = max(bias.z, bias.w * meshZ);
    return meshZ + b < sz;
}
