#version 150
uniform mat4 InvAir;
uniform vec4 AirParams;
uniform vec3 AirFog;
uniform vec3 AirSun;
in vec2 ndc;
out vec4 fragColor;
void main() {
    vec4 q = InvAir * vec4(ndc, 0.0, 1.0);
    vec3 ray = normalize(q.xyz / q.w);
    float above = asin(clamp(ray.y, -1.0, 1.0)) + AirParams.y;
    float h = max(0.0, AirParams.x), day = AirParams.w;
    float thin = smoothstep(8000.0, 50000.0, h);
    float space = smoothstep(35000.0, 80000.0, h);
    float width = mix(0.34, 0.065, thin);
    float x = max(above, 0.0) / width;
    float limb = exp(-x*x);
    vec3 top = mix(vec3(0.13, 0.32, 0.65), vec3(0.009, 0.018, 0.047), thin);
    top *= mix(1.0, 0.28, space);
    vec3 rim = mix(AirFog, min(vec3(1.0), AirFog * vec3(0.84, 1.00, 1.08)), 0.7 * day);
    vec3 c = mix(top, rim, limb);
    c = mix(AirFog, c, smoothstep(0.0, 0.025, above));
    c = mix(AirFog, c, day);
    float sunDot = dot(ray, normalize(AirSun));
    // Protect the square sprite's corners as well as its centre. A continuous
    // angular feather is preferable to a per-vertex alpha opening.
    float sunMask = 1.0 - smoothstep(0.980, 0.9935, sunDot) * day;
    float upper = smoothstep(0.0, mix(0.22,0.09,thin), above);
    float a = AirParams.z * mix(1.0, day, upper) * sunMask;
    fragColor = vec4(clamp(c, 0.0, 1.0), clamp(a, 0.0, 1.0));
}
