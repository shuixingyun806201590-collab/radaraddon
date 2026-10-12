#version 150

uniform sampler2D DiffuseSampler;
uniform vec2 InSize;

in vec2 texCoord;
out vec4 fragColor;

float luma(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

void main() {
    vec3 c = texture(DiffuseSampler, texCoord).rgb;
    float L = luma(c);
    float boost = clamp(L * 1.55 + 0.06, 0.0, 1.0);
    vec2 gp = floor(texCoord * InSize);
    float n = fract(sin(dot(gp, vec2(12.9898, 78.233))) * 43758.5453);
    boost += (n - 0.5) * 0.025;
    boost = clamp(boost, 0.0, 1.0);
    fragColor = vec4(boost * 0.12, boost, boost * 0.16, 1.0);
}
