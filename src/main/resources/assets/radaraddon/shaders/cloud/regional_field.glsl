// Match RegionalWeatherField.STORM_HORIZONTAL_SCALE. Y always stays in world blocks.
const float STORM_HORIZONTAL_SCALE = 4.0;
// Match the common weather field so server rules, rain and visible storms agree.
const float STORM_FORMATION_START = 0.74, STORM_FORMATION_FULL = 0.90;

vec4 smoothNoise(vec3 p) {
    vec3 cell = p * 32.0 - 0.5, f = fract(cell);
    return textureLod(Noise, (floor(cell) + f * f * (3.0 - 2.0 * f) + 0.5) / 32.0, 0.0);
}
float regionalRain(vec2 field) {
    return smoothstep(0.49, 0.72, field.x) * smoothstep(0.38, 0.66, field.y);
}
// Return ordinary coverage/humidity, thunder strength and ordinary height variation.
// The extra pair carries thunder height variation and combined rain for this sample.
vec4 weatherAt(vec3 p, out vec2 stormExtras) {
    vec4 field = smoothNoise(vec3(p.xz / 96000.0 + WeatherPhase, 0.17 + WeatherEvolution));
    vec4 front = smoothNoise(vec3(p.xz / (96000.0 * STORM_HORIZONTAL_SCALE) + StormWeatherPhase,
                                  0.17 + WeatherEvolution));
    float storm = smoothstep(STORM_FORMATION_START, STORM_FORMATION_FULL, front.r);
    stormExtras = vec2(front.b, max(regionalRain(field.rg), storm * regionalRain(front.rg)));
    return vec4(field.rg, storm, field.b);
}
