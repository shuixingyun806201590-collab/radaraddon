#version 150
uniform sampler2D DiffuseSampler;
uniform sampler2D HeatSampler;
uniform sampler2D HeatDepth;
uniform sampler2D SceneDepth;
uniform vec2 InSize;
in vec2 texCoord;
out vec4 fragColor;
float luma(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }
void main() {
    float base = luma(texture(DiffuseSampler, texCoord).rgb);
    // A subdued, readable environment. RGB hues never identify temperature.
    float ambient = mix(0.07, 0.34, sqrt(clamp(base, 0.0, 1.0)));
    vec4 heat = texture(HeatSampler, texCoord);
    float hd = texture(HeatDepth, texCoord).r;
    float sd = texture(SceneDepth, texCoord).r;
    // Strict surface agreement rejects stale/destroyed cached geometry and geometry through walls.
    float tolerance = max(0.00000012, (1.0 - sd) * 0.008);
    bool surface = heat.a > 0.5 && sd < 0.9999999 && abs(hd - sd) <= tolerance;
    float signal = surface ? heat.r : ambient;
    fragColor = vec4(vec3(clamp(signal, 0.0, 1.0)), 1.0);
}
