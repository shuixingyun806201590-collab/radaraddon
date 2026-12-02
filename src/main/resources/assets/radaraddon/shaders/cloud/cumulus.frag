#version 330 core
in vec2 uv;
layout(location=0) out vec4 cloud;
layout(location=1) out vec2 metadata;
#include "depth.glsl"
#include "volume.glsl"
uniform vec2 Resolution, SampleOffset;
uniform float Frame;
void main() {
    // One dense trace image represents one of four interleaved history pixels.
    vec2 samplePixel = floor(gl_FragCoord.xy) * 2.0 + SampleOffset;
    vec2 sampleUV = (samplePixel + 0.5) / Resolution;
    float mean, scene;
    cloud = traceCloud(sampleUV, samplePixel, Frame, mean, scene);
    metadata = vec2(mean, scene);
}

