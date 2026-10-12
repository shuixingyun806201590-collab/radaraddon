#version 150

uniform sampler2D DiffuseSampler;
uniform vec2 InSize;

in vec2 texCoord;
out vec4 fragColor;

// Analog FPV: grayscale, barrel, scanlines, grain, vignette.
void main() {
    vec2 uv = texCoord * 2.0 - 1.0;
    float r2 = dot(uv, uv);
    vec2 distorted = uv * (1.0 + 0.10 * r2);
    vec2 sampleUv = distorted * 0.5 + 0.5;

    vec3 c;
    if (sampleUv.x < 0.0 || sampleUv.x > 1.0 || sampleUv.y < 0.0 || sampleUv.y > 1.0) {
        c = vec3(0.02);
    } else {
        c = texture(DiffuseSampler, sampleUv).rgb;
    }

    float luma = dot(c, vec3(0.22, 0.71, 0.07));
    luma = pow(clamp(luma, 0.0, 1.0), 0.92);

    vec2 px = floor(sampleUv * InSize);
    float scan = 0.82 + 0.18 * step(0.5, fract(px.y * 0.5));
    luma *= scan;

    float n = fract(sin(dot(px + vec2(gl_FragCoord.w), vec2(12.9898, 78.233))) * 43758.5453);
    luma += (n - 0.5) * 0.045;

    float vig = smoothstep(1.35, 0.35, length(uv));
    luma *= mix(0.18, 1.0, vig);

    fragColor = vec4(vec3(clamp(luma, 0.0, 1.0)), 1.0);
}
