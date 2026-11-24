#version 150
// FAR-MESH (PL-025 7d/§8): rough ground far off, drawn behind everything (see DhGroundMesh). The vertex colour is the light (by
// the slope, worked out on the CPU); the ground's colour comes from the tier's colour texture (Sampler0), finer than the shape.
in vec3 Position;
in vec4 Color;
in vec2 UV0;
// (SP-B: the surface's normal, world axes; read only after a shader pack, FarMode 1)
in vec3 Normal;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
// PL-025 §8 ⑨: a made-up planet's curve: a vertex sinks by its level distance from the camera squared times FarCurve
// (1 / 2R, scaled by the camera's height: none low down); FarOrigin is where Position is measured from, less the camera
uniform vec3 FarOrigin;
uniform float FarCurve;
// meshArt cloud shadows (Fable 11-24 E): the camera's place plus the clouds' drift, wrapped (x, z), see far_mesh.fsh
uniform vec4 FarCloud;
out vec2 worldXZ;
out vec4 vertexColor;
out vec2 texCoord0;
out float vertexDistance;
out vec3 normalV;
out vec3 upV;
out vec3 viewPos;
void main() {
    vec3 rel = Position + FarOrigin;
    vec3 p = Position;
    p.y -= (rel.x * rel.x + rel.z * rel.z) * FarCurve;
    vec4 view = ModelViewMat * vec4(p, 1.0);
    gl_Position = ProjMat * view;
    vertexDistance = length(view.xyz);
    normalV = mat3(ModelViewMat) * Normal;
    upV = mat3(ModelViewMat) * vec3(0.0, 1.0, 0.0);
    viewPos = view.xyz;
    worldXZ = rel.xz + FarCloud.xy;
    vertexColor = Color;
    texCoord0 = UV0;
}
