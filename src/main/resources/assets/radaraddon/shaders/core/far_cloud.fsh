#version 150
// FAR-MESH far clouds (AIRC 11-25, 0.1.6.9: soft edges, aligned with their shadows). The cover per pixel from smooth value noise:
// no texels (r8's straight-edged sheets: a 96-block texel's bilinear lines), the same pattern and threshold as far_mesh.fsh's
// cloud shadows (cloudCover there), so a shadow lies under its cloud. Lit by vanilla's own cloud colour this frame (night dark,
// rain grey: no white band at night), into the haze the farther.
uniform vec4 FarCloud;
// (vanilla's cloud colour now, Level.getCloudColor; the haze's colour; x its length (blocks))
uniform vec3 CloudLight;
uniform vec3 CloudHaze;
uniform vec2 CloudHazeL;
// (bench: 1 the pattern's place as colour (fract of worldXZ / 3000, red / green), the cover blue, opaque)
uniform float CloudDebug;
uniform vec4 CloudAir;
in vec2 worldXZ;
in float distXZ;
in float fadeA;
out vec4 fragColor;
float cloudHash(vec2 c) {
    c = mod(c, 64.0);
    return fract(sin(dot(c, vec2(127.1, 311.7))) * 43758.5453);
}
float cloudValueQ(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    return mix(mix(cloudHash(i), cloudHash(i + vec2(1.0, 0.0)), f.x), mix(cloudHash(i + vec2(0.0, 1.0)), cloudHash(i + vec2(1.0, 1.0)), f.x), f.y);
}
// (kept the same as far_mesh.fsh's cloudCover: change both)
float cloudCover(vec2 w, float highAir) {
    float n = 0.62 * cloudValueQ(w / 3000.0) + 0.30 * cloudValueQ(w / 1300.0 + vec2(17.0, 5.0)) + 0.08 * cloudValueQ(w / 420.0 + vec2(3.0, 11.0));
    float oldCover = smoothstep(0.44, 0.60, n);
    if (highAir <= 0.0) return oldCover;
    // Synoptic patches separate clear regions from dense cloud clusters.
    float macro = cloudValueQ(w / 14000.0 + vec2(9.0, 23.0));
    float group = cloudValueQ(w / 5200.0 + vec2(31.0, 7.0));
    float density = 0.43 * macro + 0.35 * group + 0.22 * n;
    float cluster = smoothstep(0.40, 0.64, density) * smoothstep(0.28, 0.52, macro);
    return mix(oldCover, cluster, highAir);
}
void main() {
    float c = cloudCover(worldXZ, CloudAir.x);
    if (CloudDebug > 0.5) {
        fragColor = vec4(fract(worldXZ / 3000.0), c, 1.0);
        return;
    }
    float a = c * 0.9 * fadeA;
    if (a < 0.004) discard;
    // (thicker in the middle a little darker underneath, the rims lighter)
    vec3 col = CloudLight * mix(1.0, 0.86, smoothstep(0.5, 1.0, c));
    float t = exp(-distXZ / max(1.0, CloudHazeL.x));
    if (CloudAir.x > 0.0 && CloudAir.y > 1.0) {
        float edge = 1.0 - smoothstep(0.76, 0.99, distXZ / CloudAir.z);
        float slant = max(0.06, CloudAir.y / length(vec2(distXZ,CloudAir.y)));
        float columnT = exp(-0.12 / slant);
        vec3 top = CloudLight * mix(0.78, 1.07, smoothstep(0.12,0.88,c));
        col = mix(col, top, CloudAir.x * CloudAir.w);
        t = mix(t, columnT, CloudAir.x);
        a *= mix(1.0,edge,CloudAir.x);
        if (a < 0.004) discard;
    }
    fragColor = vec4(mix(CloudHaze, col, t), a);
}
