uniform sampler2D Sampler1;
uniform vec2 MeshPlanes;
uniform vec2 FxViewport;
bool farFxOccluded(float axial) {
    ivec2 size = textureSize(Sampler1, 0);
    ivec2 pixel = clamp(ivec2(gl_FragCoord.xy * vec2(size) / FxViewport), ivec2(0), size - 1);
    float terrain = texelFetch(Sampler1, pixel, 0).r;
    // Zero marks vanilla-owned pixels. The hardware test handles their normal scene depth.
    if (terrain <= 0.0 || terrain >= 1.0) return false;
    float near = MeshPlanes.x, far = MeshPlanes.y;
    float depth = (1.0 - near / max(axial, near)) * (far / (far - near));
    return depth > terrain + 2.0 / 16777215.0;
}
