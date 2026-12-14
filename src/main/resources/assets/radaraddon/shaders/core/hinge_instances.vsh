#version 150
#moj_import <light.glsl>
#moj_import <fog.glsl>

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;
// Four instances, twelve articulated bodies, three affine rows per body.
uniform vec4 JointRows[144];
uniform mat4 LocalPose;
uniform mat3 LocalNormal;
uniform ivec2 OutsideLight;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat3 IViewRotMat;
uniform int FogShape;
uniform vec3 Light0_Direction;
uniform vec3 Light1_Direction;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
out float vertexDistance;
out vec4 vertexColor;
out vec4 lightMapColor;
out vec4 overlayColor;
out vec2 texCoord0;
out vec4 normal;

void main() {
    int i = gl_InstanceID * 36 + UV2.x * 3;
    vec4 a = JointRows[i], b = JointRows[i+1], c = JointRows[i+2];
    vec4 v = vec4(Position, 1.0);
    vec3 body = vec3(dot(a,v),dot(b,v),dot(c,v));
    vec3 axis = vec3(dot(a.xyz,Normal),dot(b.xyz,Normal),dot(c.xyz,Normal));
    vec3 point = (LocalPose * vec4(body, 1.0)).xyz;
    vec3 facing = clamp(LocalNormal * axis, -1.0, 1.0);
    mat4 clip = ProjMat * ModelViewMat;
    gl_Position = clip * vec4(point, 1.0);
    texCoord0 = UV0;
    vertexColor = minecraft_mix_light(Light0_Direction, Light1_Direction, facing, Color);
    lightMapColor = texelFetch(Sampler2, OutsideLight / 16, 0);
    overlayColor = texelFetch(Sampler1, UV1, 0);
    vertexDistance = fog_distance(ModelViewMat, IViewRotMat * point, FogShape);
    normal = clip * vec4(facing, 0.0);
}
