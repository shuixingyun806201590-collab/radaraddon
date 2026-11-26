#version 150
uniform mat4 InvAir;
uniform vec4 AirParams;
uniform vec3 AirFog;
uniform vec3 AirSun;
uniform vec2 AirPlanet; // curvature coefficient, flat-region start (blocks)
in vec2 ndc;
out vec4 fragColor;

// Low-cost curved exponential atmosphere. Match the artistic horizon dip,
// rather than assuming the rendered planet uses the real Earth's radius.
float airColumn(float h, float dip, float elev) {
    const float H = 8000.0;
    float cd = cos(clamp(dip, 0.0, 1.4));
    float R = clamp(h * cd / max(1.0 - cd, 0.000001), 100000.0, 6371000.0);
    float y = sin(clamp(max(elev, -dip), -1.5707963, 1.5707963));
    float curvature = sqrt(H / R);
    float local = exp(-h / H) / (abs(y) + curvature);
    float tangent = sqrt(max(0.0, 1.0 - y*y));
    // Stable form of (R+h)*sqrt(1-y*y)-R, avoiding large subtraction.
    float low = max(0.0, h - (R+h)*y*y / (1.0+tangent));
    float chord = max(-y, 0.0) / curvature;
    float inward = 2.0 * exp(-low/H) * (1.0-exp(-chord)) / curvature;
    return local + inward;
}

vec3 atmosphereColour(float h, float dip, float elev, vec3 fog, float day) {
    float scatter = 1.0 - exp(-0.14 * airColumn(h, dip, elev));
    // Zenith brightness follows the thinning local column; do not keep
    // an almost ground-level blue sky all the way to 20-30 km.
    float density = exp(-max(h - 6000.0, 0.0) / 6500.0);
    float space = smoothstep(35000.0, 80000.0, h);
    vec3 top = vec3(0.006, 0.012, 0.028) * mix(1.0, 0.25, space)
             + vec3(0.13, 0.30, 0.58) * density;
    vec3 rim = mix(fog, min(vec3(1.0), fog * vec3(0.76, 0.94, 1.08)), 0.7 * day);
    vec3 c = mix(top, rim, scatter);
    // Blend only on the underside of the tangent. Above it, apparent
    // atmospheric width is governed by the optical column, not a blue ring.
    float joinWidth = mix(0.035, 0.007, smoothstep(8000.0, 50000.0, h));
    c = mix(fog, c, smoothstep(-joinWidth, 0.0, elev + dip));
    return mix(fog, c, day);
}

// Analytic, unclassified far surface behind the real terrain. Intersect
// the same shifted parabola as far_mesh.vsh; no world generation or fake
// biome/coastline data. The normalized root avoids large squared distances.
float outerSurfaceWeight(float h, float dip, float elev, float curve, float start) {
    if (curve <= 0.0 || h <= 8000.0 || elev >= -dip) return 0.0;
    float slope = -sin(elev) / max(cos(elev), 0.0001);
    if (slope <= 0.0) return 0.0;
    float invR = 2.0 * curve;
    float local = h * invR;
    float offset = max(start, 0.0) * invR;
    float incidence;
    if (local <= slope * offset) {
        incidence = slope / sqrt(1.0 + slope*slope);
    } else {
        float c = 2.0 * (local - slope * offset);
        float disc = slope*slope - c;
        if (disc < 0.0) return 0.0;
        float root = sqrt(max(0.0, disc));
        float hit = c / max(slope + root, 1e-8);
        incidence = root / (sqrt(1.0+slope*slope)*sqrt(1.0+hit*hit));
    }
    return smoothstep(8000.0, 18000.0, h)
        * smoothstep(0.0, 0.028, -elev-dip)
        * smoothstep(0.0, 0.22, incidence);
}
vec3 outerSurfaceColour(vec3 base, vec3 fog, float h, float dip, float elev, float curve, float start) {
    float w = outerSurfaceWeight(h, dip, elev, curve, start);
    // Deliberately low-information, weather-relative neutral blue-grey.
    // Actual land/water is only supplied by the real mesh and DH.
    return mix(base, fog * vec3(0.52, 0.63, 0.72), w);
}

vec3 solarLayer(vec3 ray, vec3 sun, float h, float above) {
    float d = dot(ray, sun);
    // The vanilla sun is a square in the celestial plane. Reconstruct it
    // independently of the sky opacity, not by revealing an underlying hole.
    vec3 side = normalize(vec3(-sun.y, sun.x, 0.0));
    vec3 up = cross(sun, side);
    vec2 uv = vec2(dot(ray, side), dot(ray, up)) / max(d, 0.001);
    float edge = max(abs(uv.x), abs(uv.y));
    float aa = clamp(fwidth(edge), 0.0004, 0.012);
    float core = 1.0 - smoothstep(0.054-aa, 0.054+aa, edge);
    float a = max(0.0, 1.0-d);
    float thin = smoothstep(8000.0, 50000.0, h);
    float narrow = exp(-a/mix(0.0016, 0.0009, thin));
    float wide = exp(-a/mix(0.0075, 0.0030, thin));
    float halo = mix(1.0, 0.32, thin);
    float visible = smoothstep(-0.012, 0.018, above);
    return vec3(step(0.0001, d) * visible * (core + (1.0-core)*halo*(0.40*narrow+0.11*wide)));
}

void main() {
    vec4 q = InvAir * vec4(ndc, 0.0, 1.0);
    float len2 = dot(q.xyz, q.xyz);
    if (!(len2 > 1e-12)) discard;
    vec3 ray = q.xyz * inversesqrt(len2) * (q.w < 0.0 ? -1.0 : 1.0);
    float elev = asin(clamp(ray.y, -1.0, 1.0));
    float above = elev + AirParams.y;
    float h = max(0.0, AirParams.x), day = AirParams.w;
    vec3 c = atmosphereColour(h, AirParams.y, elev, AirFog, day);
    c = outerSurfaceColour(c, AirFog, h, AirParams.y, elev, AirPlanet.x, AirPlanet.y);
    vec3 sun = normalize(AirSun);
    // Blend a neutral solar layer on top of the complete atmosphere. The
    // alpha never depends on the sun direction, so no blue circular opening.
    vec3 solar = solarLayer(ray, sun, h, above);
    c = mix(c, vec3(1.0), clamp(solar.r*smoothstep(0.75, 0.98, day), 0.0, 1.0));
    // Fill only the geometric underside at twilight/night; preserve the
    // vanilla sunrise, moon and stars above it. No directional solar hole.
    float underside = 1.0 - smoothstep(-0.035, 0.025, above);
    float a = AirParams.z * mix(day, 1.0, underside);
    fragColor = vec4(clamp(c, 0.0, 1.0), clamp(a, 0.0, 1.0));
}
