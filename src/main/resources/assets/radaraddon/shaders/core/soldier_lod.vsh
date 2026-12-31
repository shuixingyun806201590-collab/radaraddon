#version 150
#moj_import <fog.glsl>
uniform mat3 IViewRotMat;
uniform int FogShape;
out float fieldDistance;
#moj_import <light.glsl>
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;
uniform mat4 FieldPose[32];
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform sampler2D Sampler2;
uniform int DrawMode;
uniform vec3 Light0_Direction;
uniform vec3 Light1_Direction;
out vec4 tint;
out float axial;
out vec2 texCoord;
void main() {
    bool batch = DrawMode >= 2;
    mat4 local = FieldPose[gl_InstanceID];
    ivec2 lightCoords = ivec2(local[0].w,local[1].w);
    vec4 point = vec4((local * vec4(Position,1.0)).xyz,1.0);
    vec4 clip = ProjMat * ModelViewMat * point;
    fieldDistance = fog_distance(ModelViewMat, IViewRotMat * point.xyz, FogShape);
    axial = clip.w;
    clip.z = min(clip.z, 0.99999952 * clip.w);
    gl_Position = clip;
    texCoord = UV0;
    if (DrawMode == 3) {
        tint = vec4(1.0);
    } else if (DrawMode == 1 || (batch && UV1.x != 0)) {
        tint = Color;
    } else {
        vec4 light = texelFetch(Sampler2, lightCoords / 16, 0);
        vec3 normal = clamp(mat3(local) * Normal, -1.0, 1.0);
        tint = light * (batch ? Color : minecraft_mix_light(Light0_Direction, Light1_Direction, normal, Color));
    }
}
