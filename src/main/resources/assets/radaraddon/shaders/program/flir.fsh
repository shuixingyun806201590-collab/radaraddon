#version 150
uniform sampler2D DiffuseSampler;
uniform sampler2D HeatSampler;
uniform sampler2D HeatDepth;
uniform sampler2D SceneDepth;
uniform vec2 InSize;
// 0 = white-hot, 1 = black-hot. Display polarity only.
uniform float Polarity;
// 0..1 per second, supplied by PostChain.
uniform float Time;
in vec2 texCoord;
out vec4 fragColor;

float luma(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }

float hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

// Strict surface agreement rejects stale/destroyed cached geometry and geometry through walls.
bool visibleHeat(vec2 uv, out float temperature) {
    vec4 heat = texture(HeatSampler, uv);
    float hd = texture(HeatDepth, uv).r;
    float sd = texture(SceneDepth, uv).r;
    float tolerance = max(0.00000012, (1.0 - sd) * 0.008);
    temperature = heat.r;
    return heat.a > 0.5 && sd < 0.9999999 && abs(hd - sd) <= tolerance;
}

void main() {
    vec2 px = 1.0 / InSize;
    float base = luma(texture(DiffuseSampler, texCoord).rgb);
    float sd = texture(SceneDepth, texCoord).r;
    bool sky = sd >= 0.9999999;
    // High-pass of the visible scene keeps terrain and hull texture readable without using colour as heat.
    float mean = 0.25 * (luma(texture(DiffuseSampler, texCoord + vec2(px.x * 2.0, 0.0)).rgb)
            + luma(texture(DiffuseSampler, texCoord - vec2(px.x * 2.0, 0.0)).rgb)
            + luma(texture(DiffuseSampler, texCoord + vec2(0.0, px.y * 2.0)).rgb)
            + luma(texture(DiffuseSampler, texCoord - vec2(0.0, px.y * 2.0)).rgb));
    float detail = clamp(base - mean, -0.25, 0.25);
    // Background: subdued, sky colder than anything on the ground.
    float ambient = sky ? 0.035 : mix(0.09, 0.33, sqrt(clamp(base, 0.0, 1.0))) + detail * 0.35;

    float temperature;
    float signal;
    if (visibleHeat(texCoord, temperature)) {
        // Hot objects keep their own form: modulate temperature by visible shading, never by hue.
        signal = temperature * (0.82 + 0.30 * clamp(base, 0.0, 1.0)) + detail * 0.25;
    } else {
        // Sensor bloom from visible hot neighbours only, so nothing glows through a wall.
        float halo = 0.0;
        for (int i = 0; i < 8; i++) {
            float a = float(i) * 0.785398;
            float neighbour;
            if (visibleHeat(texCoord + vec2(cos(a), sin(a)) * px * 3.0, neighbour)) halo = max(halo, neighbour);
        }
        signal = halo > ambient ? mix(ambient, halo, 0.35) : ambient;
    }
    // Imager grain, refreshed 24 times a second.
    signal += (hash(floor(texCoord * InSize) + floor(Time * 24.0) * vec2(17.0, 59.0)) - 0.5) * 0.03;
    signal = clamp(signal, 0.0, 1.0);
    if (Polarity > 0.5) signal = 1.0 - signal;
    fragColor = vec4(vec3(signal), 1.0);
}
