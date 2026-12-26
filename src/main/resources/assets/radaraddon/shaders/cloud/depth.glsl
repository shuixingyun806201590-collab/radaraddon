// Every cloud pass must classify the same terrain sample in the same distance space.
// Borrowed DH textures may use linear filtering; interpolating encoded depth across a
// silhouette invents a surface. Fetch a single texel without changing the owner's state.
uniform sampler2D SceneDepth, FarDepth, DhDepth;
uniform mat4 InverseProjection;
uniform vec2 FarPlanes, DhPlanes;
uniform int HasFar, HasDh;
// Far volumes are still clipped against all three opaque depth buffers.
// Both scene distances and history metadata are FP32.
const float REACH = 64000.0;
const float CLOUD_DETAIL_END = 10500.0;
const float CLOUD_NO_SURFACE = 1e7;

float cloudDepthSample(sampler2D source, vec2 at) {
    ivec2 size = textureSize(source, 0);
    ivec2 pixel = clamp(ivec2(at * vec2(size)), ivec2(0), size - 1);
    return texelFetch(source, pixel, 0).r;
}

float cloudPlaneDepth(float encoded, vec2 planes) {
    // Zero is the mesh prime's exclusion marker; one is a cleared/sky pixel.
    // Both have their real occluder represented separately by SceneDepth / DhDepth.
    if (!(encoded > 0.0 && encoded < 1.0 && planes.x > 0.0 && planes.y > planes.x))
        return CLOUD_NO_SURFACE;
    // Avoid subtracting two nearly equal far-plane-sized values at the horizon.
    float denominator = planes.y * (1.0 - encoded) + planes.x * encoded;
    return planes.x * planes.y / denominator;
}

vec3 cloudEyeRay(vec2 at) {
    // The middle of the frustum gives the same perspective ray without dividing by
    // the almost-zero homogeneous w of a very distant far plane.
    vec4 eye = InverseProjection * vec4(at * 2.0 - 1.0, 0.0, 1.0);
    return normalize(eye.xyz / eye.w);
}

float cloudSceneDistance(vec2 at, vec3 eyeRay, out bool nativeNearest) {
    float encoded = cloudDepthSample(SceneDepth, at);
    float axial = CLOUD_NO_SURFACE;
    if (encoded >= 0.0 && encoded < 0.9999999) {
        vec4 point = InverseProjection * vec4(at * 2.0 - 1.0, encoded * 2.0 - 1.0, 1.0);
        float candidate = -point.z / point.w;
        if (candidate >= 0.0 && !isinf(candidate) && !isnan(candidate)) axial = candidate;
    }
    float original = axial;
    if (HasFar != 0) axial = min(axial, cloudPlaneDepth(cloudDepthSample(FarDepth, at), FarPlanes));
    if (HasDh != 0) axial = min(axial, cloudPlaneDepth(cloudDepthSample(DhDepth, at), DhPlanes));
    // Native opaque terrain already received Forge fog. Reuse this depth decision
    // for the rain veil without another sampler read or another render target.
    nativeNearest = original < CLOUD_NO_SURFACE && original <= axial;
    // Beyond the integration range, terrain and sky have identical cloud visibility.
    return min(REACH, max(axial, 0.0) / max(-eyeRay.z, 0.0001));
}

float cloudSceneDistance(vec2 at, vec3 eyeRay) {
    bool nativeNearest;
    return cloudSceneDistance(at, eyeRay, nativeNearest);
}
