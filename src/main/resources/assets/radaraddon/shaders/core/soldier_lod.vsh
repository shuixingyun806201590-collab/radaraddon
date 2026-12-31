#version 150
#moj_import <light.glsl>
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;
uniform mat4 LocalPose;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform sampler2D Sampler2;
uniform ivec2 OutsideLight;
uniform int DrawMode;
uniform vec3 Light0_Direction;
uniform vec3 Light1_Direction;
out vec4 tint;
out float axial;
out vec2 texCoord;
void main() {
    // Mode 2 batches pre-transformed silhouettes and flashes with per-vertex light.
    bool batch = DrawMode == 2;
    vec4 point = batch ? vec4(Position, 1.0) : LocalPose * vec4(Position, 1.0);
    vec4 clip = ProjMat * ModelViewMat * point;
    axial = clip.w;
    clip.z = min(clip.z, 0.99999952 * clip.w);
    gl_Position = clip;
    texCoord = UV0;
    if (DrawMode == 1 || (batch && UV1.x != 0)) {
        tint = Color;
    } else {
        vec4 light = texelFetch(Sampler2, (batch ? UV2 : OutsideLight) / 16, 0);
        vec3 normal = clamp(mat3(LocalPose) * Normal, -1.0, 1.0);
        tint = light * (batch ? Color : minecraft_mix_light(Light0_Direction, Light1_Direction, normal, Color));
    }
}
