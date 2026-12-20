#version 330 core
in vec2 uv;
layout(location=0) out vec4 cloud;
layout(location=1) out vec4 metadata;
#include "depth.glsl"
#include "volume.glsl"
uniform vec2 Resolution, SampleOffset;
uniform float Frame;
uniform int Lattice;
void main() {
    // One dense trace image represents one phase of the interleaved history.
    vec2 samplePixel = floor(gl_FragCoord.xy);
    samplePixel = samplePixel * float(Lattice) + SampleOffset;
    vec2 sampleUV = (samplePixel + 0.5) / Resolution;
    float mean, scene;
    cloud = traceCloud(sampleUV, samplePixel, Frame, mean, scene);
    // The compact RG target only supplies distance and scene depth to resolve.
    metadata = vec4(mean, scene, 0., 0.);
}


