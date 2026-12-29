#version 330 core
in vec2 uv;
layout(location=0) out vec4 cloud;
layout(location=1) out vec4 metadata;
#include "depth.glsl"
#include "volume.glsl"
uniform vec2 Resolution, SampleOffset;
uniform float Frame;
uniform int FullResolution;
uniform int WaterRepair;
uniform sampler2D BaseCloud, BaseMeta, WaterMask;
uniform int EyePass;
uniform float EyeSeconds;
void main() {
    if (EyePass != 0) {
        vec2 previous = vec2(0.0);
        if (EyePass == 1) previous = texelFetch(EyeState,ivec2(0),0).rg;
        cloud = vec4(cameraMedium(previous,EyeSeconds),0.,1.);
        metadata = vec4(0.);
        return;
    }
    // One dense trace image represents one of four interleaved history pixels.
    vec2 samplePixel = floor(gl_FragCoord.xy);
    if (FullResolution == 0) samplePixel = samplePixel * 2.0 + SampleOffset;
    vec2 sampleUV = (samplePixel + 0.5) / Resolution;
    float mean, scene;
    vec3 eyeRay = cloudEyeRay(sampleUV);
    vec2 pixelSeed = samplePixel;
    if (WaterRepair != 0) {
        // Water arrives after the normal volume pass. Avoid tracing the same
        // missing ray for every high-resolution pixel of an open sea. Reuse
        // the original sample whenever it still passes the compositor test.
        ivec2 pixel = ivec2(samplePixel);
        vec4 old = texelFetch(BaseMeta, pixel, 0);
        if (cloudDepthSample(WaterMask, sampleUV) < .5) {
            metadata = old;
            cloud = texelFetch(BaseCloud, pixel, 0);
            return;
        }
        scene = cloudSceneDistance(sampleUV, eyeRay);
        if (old.w >= .5 && abs(old.y - scene) < 4.0 * max(1.0, scene * .012)) {
            metadata = old;
            cloud = texelFetch(BaseCloud, pixel, 0);
            return;
        }
        pixelSeed = floor(sampleUV * vec2(textureSize(WaterMask, 0)));
    } else {
        scene = cloudSceneDistance(sampleUV, eyeRay);
    }
    vec3 ray = normalize(mat3(InverseView) * eyeRay);
    cloud = traceCloudPrepared(ray, scene, pixelSeed, Frame, mean);
    if (any(isnan(cloud)) || any(isinf(cloud)) || !(mean >= 0.) || isinf(mean)) {
        cloud = vec4(0.); mean = scene;
    }
    // Compact targets retain RG; a complete recovery writes valid history directly.
    // Validity 2 certifies an exactly zero premultiplied sample, including its RGB.
    // Validity 1 stays the legacy possibly-cloudy sample; 0 remains unresolved.
    // Do not threshold faint fog/rain into clear or change the measured distance.
    metadata = vec4(mean, scene, 0.0, all(equal(cloud, vec4(0.0))) ? 2.0 : 1.0);
}


