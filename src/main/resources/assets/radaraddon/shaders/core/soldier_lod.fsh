#version 150
#moj_import <radaraddon:field_fog.glsl>
#moj_import <radaraddon:far_fx_depth.glsl>
in vec4 tint;
in float axial;
in vec2 texCoord;
uniform sampler2D Sampler0;
uniform int DrawMode;
uniform float AlphaCutoff;
out vec4 fragColor;
void main() {
    if (farFxOccluded(axial)) discard;
    vec4 color = tint;
    if (DrawMode < 2) {
        vec4 skin = texture(Sampler0, texCoord);
        if (skin.a < 0.1) discard;
        color = DrawMode == 1 ? vec4(1.0) : skin * tint;
    }
    fragColor = farFxOutput((DrawMode == 1 || DrawMode == 3) ? color : fieldFog(color, true));
    if (fragColor.a <= AlphaCutoff) discard;
}
