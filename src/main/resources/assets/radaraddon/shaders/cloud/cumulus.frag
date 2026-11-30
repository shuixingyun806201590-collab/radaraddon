#version 330 core
in vec2 uv;
layout(location=0) out vec4 cloud;
layout(location=1) out vec2 metadata;
uniform sampler2D SceneDepth, FarDepth, History, HistoryMeta;
uniform sampler3D Noise;
uniform mat4 InverseProjection, InverseView, PreviousViewProjection;
uniform vec3 Camera, CameraDelta, Sun, CloudLight;
uniform vec2 FarPlanes, Resolution;
uniform float Time, WindDelta, HistoryWeight, Frame, SeaLevel;
uniform int HasFar;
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
    return max(d, 0.0);
}
vec4 smoothNoise(vec3 p) {
    vec3 cell = p * 32.0 - 0.5, f = fract(cell);
    return textureLod(Noise, (floor(cell) + f * f * (3.0 - 2.0 * f) + 0.5) / 32.0, 0.0);
}
// A continuous world-space weather field. Regions drift with the same wind as the cloud volume.
vec3 weatherAt(vec3 p) {
    vec4 field = smoothNoise(vec3((p.xz + WIND.xz * Time) / 96000.0, 0.17));
    return vec3(field.rg, smoothstep(0.62, 0.80, field.r));
}
float density(vec3 p, vec3 weather, bool detail) {
    vec3 q = p + WIND * Time;
    float d = 0.0;
    float h = (p.y - 260.0) / 600.0;
    float cover = smoothstep(0.28, 0.62, weather.x);
    if (h > 0.0 && h < 1.0 && cover > 0.001) {
        float body = smoothNoise(q / vec3(12000.0, 18000.0, 12000.0)).r;
        float billow = detail ? smoothNoise(q / 2600.0).g : 0.5;
        float bottom = smoothstep(0.0, 0.08, h);
        d = max(0.0, (body * 0.70 + billow * 0.30 - (0.60 - cover * 0.16)
                - h * h * 0.38 - (1.0 - bottom) * 0.35) * 4.5) * cover;
    }
    float storm = weather.z;
    float sh = (p.y - 110.0) / (900.0 + storm * 2400.0);
    if (storm > 0.001 && sh > 0.0 && sh < 1.0) {
        float body = smoothNoise(q / vec3(17000.0, 30000.0, 17000.0)).r;
        float billow = detail ? smoothNoise(q / 5500.0).g : 0.5;
        float wall = (storm * 0.68 + body * 0.60 + billow * 0.18 - 0.59 - sh * sh * 0.43) * 4.0;
        d = max(d, max(0.0, wall) * smoothstep(0.0, 0.025, sh) * (1.0 - smoothstep(0.82, 1.0, sh)));
    }
    if (detail && d > 0.0)
        d -= smoothNoise(q / 480.0).b * 0.10 * (1.0 - clamp(d * 2.0, 0.0, 1.0));
    float fh = (p.y - (SeaLevel - 12.0)) / 112.0;
    if (fh > 0.0 && fh < 1.0) {
        float humid = smoothstep(0.62, 0.82, weather.y) * (1.0 - storm * 0.7);
        float mist = humid * 0.085 * smoothstep(0.0, 0.12, fh) * (1.0 - smoothstep(0.25, 1.0, fh));
        d = max(d, mist);
    }
    return clamp(d, 0.0, 1.0);
}
void main() {
    vec4 eye = InverseProjection * vec4(uv * 2.0 - 1.0, 1.0, 1.0);
    vec3 eyeRay = normalize(eye.xyz / eye.w);
    vec3 ray = normalize(mat3(InverseView) * eyeRay);
    float scene = axialDepth(uv);
    float limit = min(REACH, scene / max(-eyeRay.z, 0.0001));
    float vertical = abs(ray.y) < 0.00001 ? (ray.y < 0.0 ? -0.00001 : 0.00001) : ray.y;
    float a = (min(SeaLevel - 12.0, 110.0) - Camera.y) / vertical, b = (3410.0 - Camera.y) / vertical;
    float start = max(0.0, min(a, b)), finish = min(limit, max(a, b));
    vec3 sum = vec3(0.0);
    float trans = 1.0, moment = 0.0, weight = 0.0;
    float jitter = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)) + Frame * 0.00617));
    float t = start;
    float silver = pow(max(dot(ray, Sun), 0.0), 16.0) * 1.6;
    for (int i = 0; i < 144; ++i) {
        if (t >= finish || trans < 0.015) break;
        float stepSize = min(finish - t, clamp(12.0 + t * 0.035, 12.0, 240.0));
        float sampleT = t + stepSize * jitter;
        vec3 point = Camera + ray * sampleT;
        vec3 weather = weatherAt(point);
        float d = density(point, weather, true);
        if (d > 0.002) {
            float shadow = density(point + Sun * 28.0, weather, false) * 28.0
                         + density(point + Sun * 85.0, weather, false) * 57.0
                         + density(point + Sun * 190.0, weather, false) * 105.0;
            float sunlight = exp(-shadow * 0.025);
            float h = clamp((point.y - 260.0) / mix(600.0, 2600.0, weather.z), 0.0, 1.0);
            vec3 ambient = mix(vec3(0.28, 0.34, 0.44), vec3(0.65, 0.72, 0.82), h);
            vec3 light = CloudLight * (ambient * mix(1.0, 0.58, weather.z) + sunlight * (0.40 + silver * 0.35));
            float alpha = 1.0 - exp(-d * stepSize * 0.032);
            float contribution = trans * alpha;
            sum += contribution * light;
            moment += contribution * sampleT;
            weight += contribution;
            trans *= 1.0 - alpha;
        }
        t += stepSize;
    }
    float mean = weight > 0.001 ? moment / weight : max(start, 1.0);
    cloud = vec4(sum, 1.0 - trans);
    metadata = vec2(mean, scene);
    if (HistoryWeight > 0.0 && weight > 0.01) {
        vec3 previousPoint = ray * mean + CameraDelta + WIND * WindDelta;
        vec4 oldClip = PreviousViewProjection * vec4(previousPoint, 1.0);
        vec2 oldUV = oldClip.xy / oldClip.w * 0.5 + 0.5;
        if (oldClip.w > 0.0 && all(greaterThan(oldUV, vec2(0.0))) && all(lessThan(oldUV, vec2(1.0)))) {
            vec2 oldMeta = texture(HistoryMeta, oldUV).rg;
            if (scene > mean + 100.0 && oldMeta.y > length(previousPoint) + 100.0 && abs(oldMeta.x - length(previousPoint)) < max(35.0, mean * 0.06)) {
                vec4 old = clamp(texture(History, oldUV), cloud - vec4(0.09), cloud + vec4(0.09));
                cloud = mix(cloud, old, HistoryWeight);
            }
        }
    }
    cloud *= 1.0 - smoothstep(REACH * 0.65, REACH, mean);
}
