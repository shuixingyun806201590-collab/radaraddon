#version 150
#define Sampler1 MeshDepth
#moj_import <radaraddon:far_fx_depth.glsl>
in vec4 tint;
in float axial;
out vec4 fragColor;
void main(){
    if(axial>3000.0 || farFxOccluded(axial))discard;
    fragColor=tint;
}
