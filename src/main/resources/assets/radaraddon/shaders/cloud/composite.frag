#version 330 core
in vec2 uv;
out vec4 result;
uniform sampler2D Cloud, Metadata, SceneDepth, FarDepth, DhDepth;
uniform mat4 InverseProjection;
uniform vec2 FarPlanes, DhPlanes, Resolution;
uniform int HasFar, HasDh;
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
    // Match the marcher's radial distance and finite integration range. A terrain pixel
    // beyond 14 km cannot occlude any of this cloud volume, even beside a sky pixel.
    return min(14000.0, max(d, 0.0) * length(p.xyz) / max(abs(p.z), 0.0001));
}
void main() {
    float scene = axialDepth(uv);
    vec2 cell = uv * Resolution - 0.5, origin = floor(cell + 0.5);
    ivec2 texSize = textureSize(Cloud, 0);
    vec2 delta = origin - cell;
    vec3 dx = delta.x + vec3(-1.0, 0.0, 1.0), dy = delta.y + vec3(-1.0, 0.0, 1.0);
    vec3 wx = exp(-dx * dx * 1.2), wy = exp(-dy * dy * 1.2);
    vec4 sum = vec4(0.0);
    float weights = 0.0;
    for (int y = -1; y <= 1; ++y) for (int x = -1; x <= 1; ++x) {
        // These are texel centres, not an interpolated lookup. Fetch exactly the
        // same nine values without paying for bilinear colour filtering.
        ivec2 at = clamp(ivec2(origin) + ivec2(x, y), ivec2(0), texSize - 1);
        float neighbor = texelFetch(Metadata, at, 0).g;
        float difference = abs(neighbor - scene) / max(1.0, scene * 0.012);
        float spatial = wx[x + 1] * wy[y + 1];
        float w = spatial * exp(-min(difference, 40.0));
        sum += texelFetch(Cloud, at, 0) * w;
        weights += w;
    }
    result = weights > 0.00001 ? sum / weights : vec4(0.0);
}
