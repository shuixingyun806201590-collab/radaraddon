// Two bounded, world-aligned grids. No surface data implies no terrain effect.
// The four values are premultiplied top Y, wet fraction, lift and confidence.
uniform vec4 TerrainGrid[128];
uniform vec4 TerrainShift;
uniform vec2 TerrainCycle; // enabled, dawn weight

vec4 terrainPatch(vec2 cell, int first) {
    if (any(lessThan(cell, vec2(0.0))) || any(greaterThanEqual(cell, vec2(7.0))))
        return vec4(0.0);
    ivec2 ij = ivec2(cell);
    int i = first + ij.y * 8 + ij.x;
    vec2 f = fract(cell);
    f = f * f * (3.0 - 2.0 * f);
    // If a camera moves within a paused/single tick, fade before the last
    // supported texel rather than ending a bank at the old window border.
    vec2 edge = min(cell, 7.0 - cell);
    return mix(mix(TerrainGrid[i], TerrainGrid[i + 1], f.x),
               mix(TerrainGrid[i + 8], TerrainGrid[i + 9], f.x), f.y)
         * smoothstep(0.0, 0.25, min(edge.x, edge.y));
}

vec4 terrainSite(vec3 p) {
    float dist = max(abs(p.x), abs(p.z));
    if (TerrainCycle.x < 0.5 || dist >= 1152.0)
        return vec4(0.0);
    vec4 site = vec4(0.0);
    // Weight by distance from the eye, not from the snapped lattice centre.
    // A one-cell recenter leaves the common part of the two windows unchanged.
    if (dist < 120.0)
        site = terrainPatch(TerrainShift.xy + p.xz / 40.0, 0) * (1.0 - smoothstep(72.0, 120.0, dist));
    if (site.w < 1.0)
        site += terrainPatch(TerrainShift.zw + p.xz / 384.0, 64)
             * ((1.0 - site.w) * (1.0 - smoothstep(740.0, 1152.0, dist)));
    return site;
}

float terrainWeather(vec3 p, vec4 weather, bool detail, float wetMist, vec4 site) {
    if (site.w < 0.001 || weather.y < 0.22) return 0.0;
    vec3 ground = site.xyz / site.w;
    float above = p.y - ground.x;
    if (above < -14.0 || above > 315.0) return 0.0;

    float wet = ground.y, coast = wet * (1.0 - wet) * 4.0;
    float ridge = smoothstep(48.0, 176.0, ground.x - SeaLevel);
    float windward = smoothstep(0.0, 0.9, ground.z);
    float basin = smoothstep(0.1, 0.8, -ground.z);
    float marine = wet * (1.0 - smoothstep(5.0, 32.0, abs(ground.x - SeaLevel)));
    float dawn = TerrainCycle.y;
    float humid = smoothstep(0.22, 0.84, weather.y);
    float lift = ridge * (0.38 + 0.62 * windward) * (1.0 - 0.70 * basin);
    float pools = max(wet, basin);
    float steam = coast * (1.0 - ridge) * (1.0 - dawn) * smoothstep(0.22, 0.83, Sun.y);
    if (max(max(lift, pools), steam) < 0.015) return 0.0;

    // Advection moves the streamers, not the terrain. DetailPhase and BodyPhase
    // are periodic and already rebased by the renderer in double precision.
    vec2 wind = p.xz + layerOffset(p.y);
    vec2 wave = smoothNoise(vec3(wind / 8000.0 + BodyPhase, 0.31 + above / 6200.0)).rg;
    float roll = wave.x;
    if (detail) {
        float eddy = smoothNoise(vec3(wind / 900.0 + DetailPhase, 0.63 + above / 970.0)).r;
        roll = mix(roll, eddy, 0.30);
    }

    // Cold, shallow pools collect in sheltered valleys. Over open water the
    // bank survives sunrise a little longer and can spill into shore cells.
    float depth = 14.0 + 31.0 * dawn + 35.0 * marine + 16.0 * basin;
    float bank = smoothstep(-3.0, 6.0, above) *
        (1.0 - smoothstep(0.22, 1.0, above / (depth * (0.62 + 0.74 * roll))));
    float mist = wetMist * pools * bank * (0.010 + dawn * 0.065 + marine * 0.030)
               * (0.38 + 0.82 * roll);

    // A cap rides over the crest with a torn lee edge. Sun-warmed islands and
    // coasts produce separate local puffs higher above the water.
    float relative = above - 52.0 * (wave.y - 0.5);
    float cap = lift * smoothstep(-14.0, 0.0, above) * smoothstep(-14.0, 33.0, relative)
              * (1.0 - smoothstep(41.0, 142.0 + windward * 83.0, relative));
    float puff = steam * smoothstep(68.0, 150.0, relative)
               * (1.0 - smoothstep(157.0, 280.0, relative));
    float textureMask = smoothstep(0.26, 0.74, roll + 0.18 * (humid - 0.5));
    float cloud = max(cap * (0.17 + 0.15 * windward), puff * 0.19) * textureMask;
    return max(mist, cloud) * humid * site.w * (1.0 - smoothstep(600.0, 650.0, p.y));
}
