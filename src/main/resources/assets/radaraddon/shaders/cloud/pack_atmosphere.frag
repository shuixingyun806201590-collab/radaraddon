#version 330 core
#include "pack_depth.glsl"
#include "storm_light.glsl"

in vec2 uv;
out vec4 color;
uniform mat4 InvClip;
uniform vec2 InvScale;
uniform vec4 Wind, DetailWind;
uniform float CurtainPhase;
uniform vec4 Climate; // above sea level, solar elevation sine, rain, base height
uniform vec2 Layers;  // clouds enabled, existing outer-layer weight

// Same quintic, periodic 3/1.3/.42 km cover as far_cloud.fsh. A shorter
// harmonic breaks up nearby edges while retaining the original broad shape.
float cloudHash(vec2 cell) {
    return fract(sin(dot(mod(cell, 64.0), vec2(127.1, 311.7))) * 43758.5453);
}
float cloudValueQ(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f*f*f*(f*(f*6.0-15.0)+10.0);
    return mix(mix(cloudHash(i), cloudHash(i+vec2(1,0)), f.x),
               mix(cloudHash(i+vec2(0,1)), cloudHash(i+vec2(1,1)), f.x), f.y);
}

// Post-tonemap aerial veil. Leave stars visible and let the existing
// near-orbit atmosphere take over as it becomes opaque.
vec4 upperAir(vec3 ray, float day, float rain) {
    float height = smoothstep(1200.0, 7000.0, Climate.x);
    if (height <= 0.0 || ray.y <= -.1) return vec4(0.0);
    float rim = exp(-max(ray.y, 0.0) * 5.0);
    vec3 air = mix(vec3(.048,.075,.14), vec3(.17,.36,.63), day);
    air += mix(vec3(.07,.075,.085), vec3(.40,.33,.24), day) * rim;
    if (day < .95 && ray.y > .0) {
        // Faint, world-oriented northern curtain; avoid camera-space noise.
        float t = ray.x * 8.0 + ray.z * 2.0 + CurtainPhase;
        float offset = ray.y - .24 - .092 * sin(t) - .022 * sin(3.0*t);
        float band = exp(-abs(offset) * 14.0) * smoothstep(.1,.8,-ray.z);
        air += vec3(.035,.38,.32) * (1.0-day) * (1.0-rain) * band;
    }
    return vec4(air, .24 * height * smoothstep(-.1,.04,ray.y) * (1.0-Layers.y));
}

void main() {
    vec2 ndc = 2.0 * uv - 1.0;
    float axial = packDepth(uv);
    if (axial <= 0.0) discard;
    float limit = axial * length(vec3(ndc * InvScale, 1.0));
    vec4 q = InvClip * vec4(ndc, 0.0, 1.0);
    if (!(dot(q.xyz,q.xyz) > 1e-10)) discard;
    vec3 ray = normalize(q.xyz) * sign(q.w);
    float day = smoothstep(-.19,.25,Climate.y);
    float rain = clamp(Climate.z, 0.0, 1.0);
    vec4 sky = axial >= 1e8 ? upperAir(ray, day, rain) : vec4(0.0);
    vec3 result = sky.rgb * sky.a;
    float opacity = sky.a;
    if (Layers.x > .5 && abs(ray.y) > .003) {
        // Two soft, separated levels, back to front. Rays stop at the nearest
        // actual surface even while flying above DH or private mesh terrain.
        for (int i = 0; i < 2; ++i) {
            bool top = (i == 0) == (ray.y > 0.0);
            float h = Climate.w + (top ? mix(710.0, 460.0, rain) : 85.0);
            float t = (h - CameraHeight) / ray.y;
            if (!(t > 0.0 && t < min(limit, 96000.0))) continue;
            float fade = smoothstep(0.0, 145.0, t) * smoothstep(0.0, 80.0, limit - t);
            fade *= smoothstep(.003, .065, abs(ray.y)) * (1.0 - Layers.y);
            if (fade < .001) continue;
            vec3 point = vec3(t*ray.x, h, t*ray.z);
            vec2 p = point.xz + (top ? vec2(1370.0,-920.0) : vec2(0.0));
            // Rotate alternate octaves with an integer basis so wind wrapping
            // stays seamless and the lattice is not visible from above.
            const mat2 diagonal = mat2(1.0,1.0,-1.0,1.0);
            float body = cloudValueQ(diagonal * (Wind.zw + p / 1300.0) + vec2(17,5));
            float detail = cloudValueQ(DetailWind.xy + p / 420.0 + vec2(3,11));
            float fringe = cloudValueQ(diagonal * (DetailWind.zw + p / 187.5));
            float n = .56 * cloudValueQ(Wind.xy + p / 3000.0 + .18 * vec2(detail,body))
                    + .29 * body + .15 * detail;
            n += .14 * (fringe - .5) * (1.0-smoothstep(6000.0,16000.0,t));
            float cover = smoothstep(.45, .69, n + .22*rain);
            cover = mix(cover, .58 + .42*cover, rain*rain);
            vec3 flash = StormCount > 0 ? stormLighting(point) : vec3(0.0);
            float over = step(h, CameraHeight);
            float mass = mix(1.04, .76, cover) + .19*over + .10*(detail-.5) + .07*(body-.5);
            vec3 light = mix(vec3(.105,.13,.18), vec3(.87,.91,.97), day);
            light *= mass * (1.0 - rain * mix(.47,.21,over));
            float distanceFade = exp(-t / (18000.0 + 3.0 * max(Climate.x, 0.0)));
            float alpha = (top ? .42 : .64) * cover + min(.32, flash.b);
            alpha *= distanceFade * fade * (1.0+.12*rain);
            result = mix(result, light + 1.5*flash, alpha);
            opacity += alpha * (1.0-opacity);
        }
    }
    color = packColour(result / max(opacity,.001), opacity);
}
