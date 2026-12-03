#version 330 core
layout(location=0) out vec2 classification;
uniform sampler2D Metadata;

void main() {
    ivec2 extent = textureSize(Metadata, 0);
    ivec2 origin = ivec2(gl_FragCoord.xy);
    float commonScene = 0.0;
    bool homogeneous = true, allClear = true;
    // Certify the exact footprint used by the display filter, once at cloud
    // resolution. Invalid data and differing depths never receive a fast flag.
    // Preserve float32 depth: a rounded depth could certify the wrong silhouette.
    for (int y = -1; y <= 1; ++y) for (int x = -1; x <= 1; ++x) {
        ivec2 at = clamp(origin + ivec2(x, y), ivec2(0), extent - 1);
        vec2 meta = texelFetch(Metadata, at, 0).yw;
        if (x == -1 && y == -1) commonScene = meta.x;
        homogeneous = homogeneous && meta.y >= 0.5 && meta.x == commonScene;
        allClear = allClear && meta.y == 2.0;
    }
    // 0: inspect the original footprint; 1: all valid/same depth; 2: also zero RGBA.
    classification = vec2(commonScene, homogeneous ? (allClear ? 2.0 : 1.0) : 0.0);
}
