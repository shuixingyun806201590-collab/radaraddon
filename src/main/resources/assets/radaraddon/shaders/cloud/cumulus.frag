#version 330 core
in vec2 uv;
layout(location=0) out vec4 cloud;
layout(location=1) out vec2 metadata;
uniform sampler2D SceneDepth, FarDepth, DhDepth;
uniform sampler3D Noise, Shape;
uniform mat4 InverseProjection, InverseView;
uniform vec3 Camera, Sun, CloudLight, SkyLight;
uniform vec2 FarPlanes, DhPlanes, Resolution, SampleOffset;
uniform float Time, Frame, SeaLevel;
uniform int HasFar, HasDh, SunSamples;
const float REACH = 14000.0;
const vec3 WIND = vec3(6.0, 0.0, 1.8);
float axialDepth(vec2 at) {
    float z = texture(SceneDepth, at).r;
    vec4 p = InverseProjection * vec4(at * 2.0 - 1.0, z * 2.0 - 1.0, 1.0);
    float d = z >= 0.9999999 ? 1e7 : -p.z / p.w;
    if (HasFar != 0) {
        float f = texture(FarDepth, at).r;
        if (f > 0.0 && f < 1.0)
            d = min(d, FarPlanes.x * FarPlanes.y / (FarPlanes.y - f * (FarPlanes.y - FarPlanes.x)));
    }
    // Distant Horizons' own terrain (its depth, its planes): it hides the clouds as the near terrain does.
    if (HasDh != 0) {
        float h = texture(DhDepth, at).r;
        if (h > 0.0 && h < 1.0)
            d = min(d, DhPlanes.x * DhPlanes.y / (DhPlanes.y - h * (DhPlanes.y - DhPlanes.x)));
    }
    return max(d, 0.0);
}
vec4 smoothNoise(vec3 p) {
    vec3 cell = p * 32.0 - 0.5, f = fract(cell);
    return textureLod(Noise, (floor(cell) + f * f * (3.0 - 2.0 * f) + 0.5) / 32.0, 0.0);
}
// A continuous world-space weather field. Regions drift with the same wind as the cloud volume.
vec4 weatherAt(vec3 p) {
    vec4 field = smoothNoise(vec3((p.xz + WIND.xz * Time) / 96000.0, 0.17));
    return vec4(field.rg, smoothstep(0.62, 0.80, field.r), field.b);
}
float cloudBody(vec3 q, vec3 scale, float h, float cover, float patch, bool storm, bool detail) {
    // Perlin-Worley retains connected large forms; FBM erodes their edges, not isolated spheres.
    // Channel semantics follow TileableVolumeNoise (see bundled MIT notice).
    float bottom = smoothstep(0.0, 0.10, h);
    float top = 1.0 - smoothstep(storm ? 0.72 : 0.62, 1.0, h);
    float coverage = cover * mix(storm ? 0.15 : 0.08, storm ? 0.32 : 0.34,
                                  smoothstep(0.25, 0.75, patch));
    if (storm) coverage = pow(coverage, mix(1.0, 0.65, smoothstep(0.65, 0.88, h)));
    // Shape's normalized body cannot exceed one. Outside this vertical envelope
    // both shape fetches are provably unable to contribute, including sunlight rays.
    float envelope = bottom * top;
    if (envelope <= 1.0 - coverage) return 0.0;
    q.xz += h * vec2(140.0, 45.0);
    vec4 shape = textureLod(Shape, q / scale, 0.0);
    float cellular = dot(shape.gba, vec3(0.625, 0.25, 0.125));
    float body = (shape.r + 1.0 - cellular) / (2.0 - cellular);
    body *= envelope;
    float d = max(0.0, (body - 1.0 + coverage) / max(coverage, 0.001));
    if (detail && d > 0.0) {
        vec3 small = textureLod(Shape, q / (storm ? 1800.0 : 900.0), 0.0).gba;
        float fine = dot(small, vec3(0.625, 0.25, 0.125));
        // The stored cells are inverted distances: erode between feature points to retain billows.
        float erosion = mix(fine, 1.0 - fine, smoothstep(0.02, 0.18, h)) * 0.45;
        d = max(0.0, (d - erosion) / (1.0 - erosion));
    }
    return d * 3.0;
}
float density(vec3 p, vec4 weather, bool detail) {
    vec3 q = p + WIND * Time;
    float d = 0.0;
    float base = 180.0 + weather.w * 140.0;
    float h = (p.y - base) / 950.0;
    float cover = smoothstep(0.28, 0.62, weather.x);
    float storm = weather.z;
    float sh = (p.y - (120.0 + weather.w * 220.0)) / 2800.0;
    bool ordinary = h > 0.0 && h < 1.0 && cover > 0.001;
    bool thunder = storm > 0.001 && sh > 0.0 && sh < 1.0;
    if (ordinary || thunder) {
        // The two overlapping cloud layers use the same unwarped regional patch.
        // Sample it once per density query, including all five sunlight queries.
        float patch = smoothNoise(vec3(q.xz / 48000.0, 0.41)).r * 0.7
                    + smoothNoise(vec3(q.xz / 20000.0, 0.61)).g * 0.3;
        if (ordinary)
            d = cloudBody(q, vec3(8000.0, 5000.0, 8000.0), h, cover, patch, false, detail);
        if (thunder)
            d = max(d, cloudBody(q, vec3(10000.0, 8000.0, 10000.0), sh, storm, patch, true, detail));
    }
    float fh = (p.y - (SeaLevel - 12.0)) / 112.0;
    if (fh > 0.0 && fh < 1.0) {
        float humid = smoothstep(0.62, 0.82, weather.y) * (1.0 - storm * 0.7);
        float mist = humid * 0.085 * smoothstep(0.0, 0.12, fh) * (1.0 - smoothstep(0.25, 1.0, fh));
        d = max(d, mist);
    }
    return clamp(d, 0.0, 1.0);
}
float phase(float cosine, float g) {
    return (1.0 - g*g) / pow(1.0 + g*g - 2.0*g*cosine, 1.5);
}
void main() {
    // One dense trace image represents one of four interleaved history pixels.
    vec2 samplePixel = floor(gl_FragCoord.xy) * 2.0 + SampleOffset;
    vec2 sampleUV = (samplePixel + 0.5) / Resolution;
    vec4 eye = InverseProjection * vec4(sampleUV * 2.0 - 1.0, 1.0, 1.0);
    vec3 eyeRay = normalize(eye.xyz / eye.w);
    vec3 ray = normalize(mat3(InverseView) * eyeRay);
    // All terrain beyond the integration range is equivalent to sky. Keep metadata in ray
    // distance too, so a thin distant horizon does not reject every upsampling neighbour.
    float scene = min(REACH, axialDepth(sampleUV) / max(-eyeRay.z, 0.0001));
    float limit = scene;
    float vertical = abs(ray.y) < 0.00001 ? (ray.y < 0.0 ? -0.00001 : 0.00001) : ray.y;
    float a = (min(SeaLevel - 12.0, 110.0) - Camera.y) / vertical, b = (3410.0 - Camera.y) / vertical;
    float start = max(0.0, min(a, b)), finish = min(limit, max(a, b));
    vec3 sum = vec3(0.0);
    float trans = 1.0, moment = 0.0, weight = 0.0;
    // A decorrelated spatial hash avoids magnifying IGN's diagonal lattice when
    // one compact trace is reconstructed into several display pixels.
    uint seed = uint(samplePixel.x) * 1973u + uint(samplePixel.y) * 9277u + 89173u;
    seed = (seed ^ (seed >> 16u)) * 2246822519u;
    seed = (seed ^ (seed >> 13u)) * 3266489917u;
    seed ^= seed >> 16u;
    float jitter = fract(float(seed & 0x00ffffffu) / 16777216.0 + Frame * 0.618033989);
    float t = start;
    bool searching = true;
    int emptySteps = 0;
    float scatter = 0.8 * phase(dot(ray, Sun), 0.55) + 0.2 * phase(dot(ray, Sun), -0.20);
    for (int i = 0; i < 192; ++i) {
        if (t >= finish || trans < 0.015) break;
        float fineStep = clamp(6.0 + t * 0.008, 6.0, 48.0);
        float stepSize = min(finish - t, fineStep * (searching ? 4.0 : 1.0));
        float sampleT = t + stepSize * jitter;
        vec3 point = Camera + ray * sampleT;
        vec4 weather = weatherAt(point);
        float d = density(point, weather, true);
        // Discover with coarse steps, then revisit that interval at fine spacing. This keeps
        // the first illuminated edge sharp instead of hiding coarse integration with blur.
        if (searching && d > 0.002) { searching = false; emptySteps = 0; continue; }
        if (d > 0.002) {
            emptySteps = 0;
            // Same five samples and weights, in the same order. A uniform bound
            // keeps the driver from cloning the large density body five times.
            float shadow = 0.0;
            float sunDistance = 16.0, sunStride = 48.0, sunWeight = 32.0;
            for (int s = 0; s < SunSamples; ++s) {
                shadow += density(point + Sun * sunDistance, weather, s < 4) * sunWeight;
                sunDistance += sunStride;
                sunStride *= 2.0;
                sunWeight *= 2.0;
            }
            float sunlight = exp(-shadow * 0.025) * scatter
                           + exp(-shadow * 0.008) * 0.40
                           + exp(-shadow * 0.002) * 0.16;
            float h = clamp((point.y - 260.0) / mix(600.0, 2600.0, weather.z), 0.0, 1.0);
            vec3 ambient = mix(vec3(0.20, 0.24, 0.30), vec3(0.10, 0.13, 0.18), weather.z * 0.8) * mix(0.65, 1.2, h);
            float powder = mix(0.65, 1.2, 1.0 - exp(-d * 20.0));
            vec3 illumination = ambient + vec3(1.0, 0.97, 0.90) * sunlight * powder;
            vec3 light = CloudLight * pow(1.0 - exp(-illumination * 1.5), vec3(1.0 / 2.2));
            float alpha = 1.0 - exp(-d * stepSize * 0.06);
            float contribution = trans * alpha;
            sum += contribution * light;
            moment += contribution * sampleT;
            weight += contribution;
            trans *= 1.0 - alpha;
        } else if (++emptySteps >= 6) searching = true;
        t += stepSize;
    }
    float mean = weight > 0.001 ? moment / weight : max(start, 1.0);
    sum = mix(sum, SkyLight * (1.0 - trans), 1.0 - exp(-mean * 0.00007));
    cloud = vec4(sum, 1.0 - trans);
    metadata = vec2(mean, scene);
    cloud *= 1.0 - smoothstep(REACH * 0.65, REACH, mean);
}
