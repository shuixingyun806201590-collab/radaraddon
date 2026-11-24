#version 150
// VAPOR-3D volume mode: ray-march the condensation density grid (atlas of y slices) from where the view ray enters the grid
// to where it leaves it or meets the scene (depth copy), Beer-Lambert absorption, one shadow sample toward the sun.
uniform sampler2D Sampler0;   // atlas: alpha = density, slice y at tile (y mod tiles.x, y / tiles.x), each nx by nz
uniform sampler2D Sampler1;   // copy of the scene depth
uniform mat4 ProjMat;
uniform mat4 VolumeMV;
uniform vec2 ScreenSize;
uniform mat3 ToGrid;          // camera-relative world -> grid index space (linear part)
uniform vec3 GridOrigin;      // camera-relative world position of grid point (0, 0, 0)
uniform vec3 GridSize;        // nx, ny, nz
uniform vec2 AtlasTiles;
uniform float Opacity;
uniform float Light;
uniform vec3 SunGrid;         // unit direction to the sun in grid index space
uniform float Seconds;        // animation clock
uniform float Detail;         // 0..1: how much the flowing noise erodes the cloud (hybrid mode)
in vec3 worldRel;
out vec4 fragColor;

float slice(vec2 xz, float s) {
    float tx = mod(s, AtlasTiles.x), ty = floor(s / AtlasTiles.x);
    vec2 uv = (vec2(tx * GridSize.x, ty * GridSize.z) + clamp(xz, vec2(0.0), GridSize.xz - 1.0) + 0.5)
            / vec2(AtlasTiles.x * GridSize.x, AtlasTiles.y * GridSize.z);
    return texture(Sampler0, uv).a;
}

// value noise in grid index space; the cloud's detail flows aft (-x) with the air and churns slowly
float hash(vec3 p) { p = fract(p * 0.3183099 + vec3(0.1, 0.2, 0.3)); p *= 17.0; return fract(p.x * p.y * p.z * (p.x + p.y + p.z)); }
float vnoise(vec3 p) {
    vec3 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(hash(i), hash(i + vec3(1, 0, 0)), f.x), mix(hash(i + vec3(0, 1, 0)), hash(i + vec3(1, 1, 0)), f.x), f.y),
               mix(mix(hash(i + vec3(0, 0, 1)), hash(i + vec3(1, 0, 1)), f.x), mix(hash(i + vec3(0, 1, 1)), hash(i + vec3(1, 1, 1)), f.x), f.y), f.z);
}
float fbm(vec3 p) { return 0.55 * vnoise(p) + 0.3 * vnoise(p * 2.1 + 7.3) + 0.15 * vnoise(p * 4.3 + 3.1); }

float density(vec3 g) {
    if (any(lessThan(g, vec3(0.0))) || any(greaterThan(g, GridSize - 1.0))) return 0.0;
    float y0 = floor(g.y), y1 = min(y0 + 1.0, GridSize.y - 1.0);
    return mix(slice(g.xz, y0), slice(g.xz, y1), g.y - y0);
}

void main() {
    vec3 dir = normalize(worldRel);
    vec3 o = ToGrid * (-GridOrigin), d = ToGrid * dir;
    vec3 inv = 1.0 / (abs(d) + vec3(1e-6)) * sign(d + vec3(1e-9));
    vec3 t0 = (vec3(0.0) - o) * inv, t1 = (GridSize - 1.0 - o) * inv;
    vec3 tmin = min(t0, t1), tmax = max(t0, t1);
    float tn = max(max(tmin.x, tmin.y), max(tmin.z, 0.0));
    float tf = min(min(tmax.x, tmax.y), tmax.z);
    float depth = texture(Sampler1, gl_FragCoord.xy / ScreenSize).r;
    float zScene = -ProjMat[3][2] / ((depth * 2.0 - 1.0) + ProjMat[2][2]);
    float dz = (VolumeMV * vec4(dir, 0.0)).z;
    if (dz < -1e-5) tf = min(tf, zScene / dz);
    if (tf <= tn) discard;
    const int STEPS = 56;
    float dt = (tf - tn) / float(STEPS);
    float sigma = 2.4 * Opacity, T = 1.0;
    vec3 col = vec3(0.0);
    for (int i = 0; i < STEPS; i++) {
        float t = tn + (float(i) + 0.5) * dt;
        vec3 g = o + d * t;
        float rho = density(g);
        if (rho <= 0.002) continue;
        if (Detail > 0.0) {
            // erosion: thin cloud breaks into wisps, the dense core stays; streaks stretched along the flow
            vec3 q = vec3(g.x * 0.35 + Seconds * 6.0, g.y * 0.9, g.z * 0.9 + Seconds * 0.4);
            float n = fbm(q);
            rho *= mix(1.0, smoothstep(0.15, 0.85, n * 0.9 + rho * 0.8), Detail);
            if (rho <= 0.002) continue;
        }
        float a = 1.0 - exp(-sigma * rho * dt);
        // light: how much cloud lies between this point and the sun (two grid steps away)
        float shadow = density(g + SunGrid * 2.0) * 0.5 + density(g + SunGrid * 4.0) * 0.5;
        float lit = Light * mix(1.0, 0.72, clamp(shadow, 0.0, 1.0));
        col += T * a * vec3(0.97, 0.98, 1.0) * lit;
        T *= 1.0 - a;
        if (T < 0.02) break;
    }
    float alpha = 1.0 - T;
    if (alpha < 0.004) discard;
    fragColor = vec4(col / alpha, alpha);
}
