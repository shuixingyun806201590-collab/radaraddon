#version 150
#moj_import <radaraddon:far_fx_depth.glsl>
#moj_import <radaraddon:cloud_prefix.glsl>
uniform sampler2D Sampler0;
in vec2 uv;
in vec4 tint;
in float axial;
uniform float AlphaCutoff;
// The private draw target already tests opaque scene depth, before glass and water.
uniform int OpaqueSceneTest;
out vec4 fragColor;
void main() {
    if (farFxOccluded(axial) || (OpaqueSceneTest == 0 && cloudSceneOccluded(axial,FxViewport))) discard;
    fragColor = tint * texture(Sampler0, uv);
    if (fragColor.a <= AlphaCutoff) discard;
    fragColor = farFxOutput(vec4(cloudTransparentColor(fragColor.rgb,axial,FxViewport), fragColor.a));
}
