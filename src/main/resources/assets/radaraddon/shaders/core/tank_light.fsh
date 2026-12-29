#version 150
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform mat4 Unproject;
uniform mat4 LightsA;
uniform mat4 LightsB;
uniform int Count;
uniform vec2 Bounds;
out vec4 fragColor;

void main() {
    // Only the exit face of this convex volume can contribute, including from inside.
    if (gl_FrontFacing) discard;
    float depth = texelFetch(Sampler0, ivec2(gl_FragCoord.xy), 0).r;
    if (!(depth > 0.0 && depth < 1.0)) discard;
    vec2 uv = gl_FragCoord.xy / vec2(textureSize(Sampler0, 0));
    vec4 h = Unproject * vec4(vec3(uv, depth) * 2.0 - 1.0, 1.0);
    if (!(h.w > 0.0)) discard;
    vec3 surface = h.xyz / h.w;

    float alpha = 0.0;
    float width = float(textureSize(Sampler1, 0).x);
    for (int i = 0; i < Count; ++i) {
        vec4 light = i < 4 ? LightsA[i] : LightsB[i - 4];
        vec3 delta = light.xyz - surface;
        if (delta.y <= 0.0 || delta.y >= Bounds.y) continue;
        float r = length(delta.xz) / Bounds.x;
        if (!(r < 1.0)) continue;
        float s = (0.5 + r * (width - 1.0)) / width;
        float radial = textureLod(Sampler1, vec2(s, 0.5), 0.0).r;
        float vertical = smoothstep(0.0, 0.16, delta.y)
                       * (1.0 - smoothstep(Bounds.y * 0.8, Bounds.y, delta.y));
        alpha = max(alpha, radial * vertical * light.w);
    }
    // Roundoff in inverse depth can put an exact boundary sample a few ulps inside.
    if (!(alpha > 1e-8)) discard;
    alpha = min(alpha, 0.28);
    vec3 warmth = mix(vec3(1.0, 0.75, 0.51), vec3(1.0, 0.92, 0.74), alpha / 0.28);
    fragColor = vec4(warmth, alpha);
}
