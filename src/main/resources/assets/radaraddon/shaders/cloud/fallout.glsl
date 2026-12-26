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
    vec2 q = p.xz + layerOffset(p.y);
    vec2 uv = (q / 8000.0 + BodyPhase) * 4.0;
    vec4 cell = textureLod(Shape, vec3(uv.x, p.y / 1680.0 - WeatherEvolution * 9.0, uv.y), 0.0);
    float eddy = .70;
    if (detail) {
        vec2 curl = q / 900.0 + DetailPhase + .08 * cell.gb;
        vec4 small = textureLod(Shape, vec3(curl.x, p.y / 760.0 - WeatherEvolution * 21.0, curl.y), 0.0);
        eddy = mix(eddy, formCells(small), 1.0-smoothstep(5700.0,8200.0,length(p-Camera)));
    }
    float billow = normalizedShape(cell) + .21*(eddy-.70);
    float body = smoothstep(.785,.943,billow-.072*(1.0-weight));
    return weight * (.042*weight + .31*body);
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
