#version 150
uniform sampler2D Sampler0;
uniform mat4 Unproject;
uniform vec4 Pulse;
in vec2 uv;
out vec4 fragColor;
void main() {
    float z = texture(Sampler0, uv).r;
    if (z >= 1.0) discard;
    vec4 p = Unproject * vec4(vec3(uv, z) * 2.0 - 1.0, 1.0);
    float f = max(0.0, 1.0 - length(p.xyz / p.w - Pulse.xyz) / 15.0);
    if (f <= 0.0) discard;
    fragColor = vec4(vec3(0.48, 0.29, 0.115) * (f * f * Pulse.w), 0.0);
}
