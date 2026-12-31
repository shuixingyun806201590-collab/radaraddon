#version 150
#moj_import <radaraddon:field_fog.glsl>
#moj_import <radaraddon:far_fx_depth.glsl>
uniform sampler2D Sampler0;
in vec2 uv;
in vec4 tint;
in float axial;
uniform float AlphaCutoff;
out vec4 fragColor;
void main() {
    if (farFxOccluded(axial)) discard;
    fragColor = farFxOutput(fieldFog(tint * texture(Sampler0, uv), false));
    if (fragColor.a <= AlphaCutoff) discard;
}
