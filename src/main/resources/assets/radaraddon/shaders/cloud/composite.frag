#version 330 core
in vec2 uv;
out vec4 result;
uniform sampler2D Cloud, Metadata, SceneDepth, FarDepth;
uniform mat4 InverseProjection;
uniform vec2 FarPlanes, Resolution;
uniform int HasFar;
float axialDepth(vec2 at) {
    float z = texture(SceneDepth, at).r;
    vec4 p = InverseProjection * vec4(at * 2.0 - 1.0, z * 2.0 - 1.0, 1.0);
    float d = z >= 0.9999999 ? 1e7 : -p.z / p.w;
    if (HasFar != 0) {
        float f = texture(FarDepth, at).r;
        if (f > 0.0 && f < 1.0)
            d = min(d, FarPlanes.x * FarPlanes.y / (FarPlanes.y - f * (FarPlanes.y - FarPlanes.x)));
    }
    // Match the marcher's radial distance and finite integration range. A terrain pixel
    // beyond 14 km cannot occlude any of this cloud volume, even beside a sky pixel.
    return min(14000.0, max(d, 0.0) * length(p.xyz) / max(abs(p.z), 0.0001));
}
void main() {
    float scene = axialDepth(uv);
    vec2 cell = uv * Resolution - 0.5, origin = floor(cell + 0.5);
    vec4 sum = vec4(0.0);
    float weights = 0.0;
    for (int y = -1; y <= 1; ++y) for (int x = -1; x <= 1; ++x) {
        vec2 at = (origin + vec2(x, y) + 0.5) / Resolution;
        float neighbor = texture(Metadata, at).g;
        float difference = abs(neighbor - scene) / max(1.0, scene * 0.012);
        vec2 distance = origin + vec2(x, y) - cell;
        float spatial = exp(-dot(distance, distance) * 1.2);
        float w = spatial * exp(-min(difference, 40.0));
        sum += texture(Cloud, at) * w;
        weights += w;
    }
    result = weights > 0.00001 ? sum / weights : vec4(0.0);
}
