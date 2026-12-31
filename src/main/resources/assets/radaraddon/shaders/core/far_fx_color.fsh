#version 150
#moj_import <radaraddon:field_fog.glsl>
#moj_import <radaraddon:far_fx_depth.glsl>
in vec4 tint;
in float axial;
uniform float AlphaCutoff;
out vec4 fragColor;
void main() {
    if (farFxOccluded(axial)) discard;
    fragColor = farFxOutput(fieldFog(tint, false));
    if (fragColor.a <= AlphaCutoff) discard;
}
