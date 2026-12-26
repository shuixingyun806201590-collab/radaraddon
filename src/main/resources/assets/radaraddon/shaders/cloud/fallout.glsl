// XZ is rebased by the same camera as the ray, the sun cone and the shadow atlas.
// Thickness is measured in blocks. A ground disc only anchors a volume, never a sky quad.
uniform int FalloutCount;
uniform vec4 FalloutCells[32]; // relative XZ, radius, campaign decay
uniform vec4 FalloutBounds;

float falloutWeight(vec3 p) {
    float h = p.y - SeaLevel;
    if (FalloutCount == 0 || h <= 76.0 || h >= 716.0
            || any(lessThan(p.xz, FalloutBounds.xy)) || any(greaterThan(p.xz, FalloutBounds.zw))) return 0.0;
    // Low, rounded underside, rising into much deeper towers. Distant observers see
    // the same bank as a camera inside it, independent of the observer's dose.
    float y = (h - 245.0) / (h < 245.0 ? 169.0 : 471.0);
    float weight = 0.0;
    for (int i=0; i<FalloutCount; ++i) {
        vec4 cell = FalloutCells[i];
        vec3 delta = vec3((p.xz-cell.xy)/cell.z, y);
        weight = max(weight, cell.w * (1.0-smoothstep(.10, 1.0, dot(delta, delta))));
    }
    return weight;
}

float falloutDensity(vec3 p, float weight, bool detail) {
    // Integer spatial harmonics and integral vertical turns per weather cycle
    // keep drifting lobes continuous when the camera or weather phase wraps.
    vec2 q = p.xz + layerOffset(p.y) + vec2(.14,.056)*(p.y-SeaLevel-240.0);
    vec2 uv = fract((q / 8000.0 + BodyPhase) * 4.0);
    vec4 cell = textureLod(Shape, vec3(uv.x, p.y / 1680.0 - WeatherEvolution * 9.0, uv.y), 0.0);
    float billow = normalizedShape(cell);
    if (detail) {
        vec2 curl = fract(q / 900.0 + DetailPhase) + .053 * cell.gb;
        vec4 small = textureLod(Shape, vec3(curl.x, p.y / 760.0 - WeatherEvolution * 21.0, curl.y), 0.0);
        float dist = length(p-Camera);
        billow += .24*(formCells(small)-.70)*(1.0-smoothstep(5700.0,8200.0,dist));
        // Reserve the finest erosion for nearby lit samples. The sun cone
        // and the shadow atlas still use a single macro-volume lookup.
        if (dist < 3400.0 && billow > .78) {
            vec4 fray = textureLod(Shape,vec3(curl.x*4.0, p.y/245.0-WeatherEvolution*39.0,curl.y*4.0),0.0);
            billow += .118*(formCells(fray)-.70)*(1.0-smoothstep(2600.0,3400.0,dist));
        }
    }
    float excess = billow - mix(.969,.830,weight);
    return smoothstep(.0,.53,weight) * min(.7, max(0.0,excess) * 5.0);
}

// Share optical mass across the primary trace, silhouette rescue, transparent
// prefix, sun probes and terrain shadow. Never put a separate veil over the sky.
float disturbedCloud(vec3 p, float ambient, bool detail) {
    float weight = falloutWeight(p);
    float ash = weight > .001 ? falloutDensity(p,weight,detail) : 0.0;
    if (ImpulseCount == 0) return max(ambient,ash);
    vec2 column;
    float pressure = impulseAt(p,column).x;
    return clamp(max(ambient*pressure,ash) * (1.0-column.x) + column.y, 0.0, 1.0);
}
