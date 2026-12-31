#version 150
#moj_import <fog.glsl>
uniform mat3 IViewRotMat;
uniform int FogShape;
out float fieldDistance;
in vec3 Position;
in vec4 Color;
in vec2 UV0;
out vec2 uv;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
out vec4 tint;
out float axial;
void main() {
    vec4 clip = ProjMat * ModelViewMat * vec4(Position, 1.0);
    fieldDistance = fog_distance(ModelViewMat, IViewRotMat * Position, FogShape);
    axial = clip.w;
    // Preserve the true perspective interpolation and clamp only the far clip coordinate.
    clip.z = min(clip.z, 0.999996 * clip.w);
    gl_Position = clip;
    tint = Color;
    uv = UV0;
}
