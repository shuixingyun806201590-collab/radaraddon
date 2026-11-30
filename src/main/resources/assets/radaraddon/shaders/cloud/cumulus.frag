#version 330 core
in vec2 uv;
layout(location=0) out vec4 cloud;
layout(location=1) out vec2 metadata;
uniform sampler2D SceneDepth, FarDepth, History, HistoryMeta;
uniform sampler3D Noise;
uniform mat4 InverseProjection, InverseView, PreviousViewProjection;
uniform vec3 Camera, CameraDelta, Sun, CloudLight;
uniform vec2 FarPlanes, Resolution;
uniform float Time, WindDelta, HistoryWeight, Frame;
uniform int HasFar;
const float BASE = 260.0, HEIGHT = 360.0, REACH = 14000.0;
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
float density(vec3 p, bool detail) {
    float h = (p.y - BASE) / HEIGHT;
    if (h <= 0.0 || h >= 1.0) return 0.0;
    vec3 q = p + vec3(Time * 0.8, 0.0, Time * 0.23);
    float weather = textureLod(Noise, vec3(q.xz / 64000.0, 0.17), 0.0).r;
    float cover = smoothstep(0.28, 0.65, weather);
    float body = textureLod(Noise, q / vec3(9600.0, 4800.0, 9600.0), 0.0).r;
    float billow = textureLod(Noise, q / 1920.0, 0.0).g;
    float profile = smoothstep(0.0, 0.12, h) * (1.0 - smoothstep(0.38, 1.0, h));
    float d = (body * 0.77 + billow * 0.23 - (0.64 - cover * 0.22) - (1.0 - profile) * 0.36) * 3.2;
    if (detail && d > 0.0)
        d -= textureLod(Noise, q / 480.0, 0.0).b * 0.12 * (1.0 - clamp(d * 2.0, 0.0, 1.0));
    return clamp(d, 0.0, 1.0);
}
void main() {
    vec4 eye = InverseProjection * vec4(uv * 2.0 - 1.0, 1.0, 1.0);
    vec3 eyeRay = normalize(eye.xyz / eye.w);
    vec3 ray = normalize(mat3(InverseView) * eyeRay);
    float scene = axialDepth(uv);
    float limit = min(REACH, scene / max(-eyeRay.z, 0.0001));
    float vertical = abs(ray.y) < 0.00001 ? (ray.y < 0.0 ? -0.00001 : 0.00001) : ray.y;
    float a = (BASE - Camera.y) / vertical, b = (BASE + HEIGHT - Camera.y) / vertical;
    float start = max(0.0, min(a, b)), finish = min(limit, max(a, b));
    vec3 sum = vec3(0.0);
    float trans = 1.0, moment = 0.0, weight = 0.0;
    float jitter = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)) + Frame * 0.00617));
    float stepSize = clamp((finish - start) / 64.0, 7.0, 160.0);
    float t = start + stepSize * jitter;
    float silver = pow(max(dot(ray, Sun), 0.0), 16.0) * 1.6;
    for (int i = 0; i < 88; ++i) {
        if (t >= finish || trans < 0.015) break;
        vec3 point = Camera + ray * t;
        float d = density(point, true);
        if (d > 0.002) {
            float shadow = density(point + Sun * 28.0, false) * 28.0
                         + density(point + Sun * 85.0, false) * 57.0
                         + density(point + Sun * 190.0, false) * 105.0;
            float sunlight = exp(-shadow * 0.025);
            float h = clamp((point.y - BASE) / HEIGHT, 0.0, 1.0);
            vec3 ambient = mix(vec3(0.28, 0.34, 0.44), vec3(0.65, 0.72, 0.82), h);
            vec3 light = CloudLight * (ambient + sunlight * (0.55 + silver));
            float alpha = 1.0 - exp(-d * stepSize * 0.032);
            float contribution = trans * alpha;
            sum += contribution * light;
            moment += contribution * t;
            weight += contribution;
            trans *= 1.0 - alpha;
        }
        t += stepSize;
    }
    float mean = weight > 0.001 ? moment / weight : max(start, 1.0);
    cloud = vec4(sum, 1.0 - trans);
    metadata = vec2(mean, scene);
    if (HistoryWeight > 0.0 && weight > 0.01) {
        vec3 previousPoint = ray * mean + CameraDelta + vec3(WindDelta * 0.8, 0.0, WindDelta * 0.23);
        vec4 oldClip = PreviousViewProjection * vec4(previousPoint, 1.0);
        vec2 oldUV = oldClip.xy / oldClip.w * 0.5 + 0.5;
        if (oldClip.w > 0.0 && all(greaterThan(oldUV, vec2(0.0))) && all(lessThan(oldUV, vec2(1.0)))) {
            vec2 oldMeta = texture(HistoryMeta, oldUV).rg;
            if (scene > REACH && oldMeta.y > REACH && abs(oldMeta.x - length(previousPoint)) < max(35.0, mean * 0.06)) {
                vec4 old = clamp(texture(History, oldUV), cloud - vec4(0.09), cloud + vec4(0.09));
                cloud = mix(cloud, old, HistoryWeight);
            }
        }
    }
    cloud *= 1.0 - smoothstep(REACH * 0.65, REACH, mean);
}
