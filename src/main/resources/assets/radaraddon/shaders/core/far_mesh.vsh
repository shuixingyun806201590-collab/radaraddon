#version 150
// FAR-MESH (PL-025 7d/§8): rough ground far off, drawn behind everything (see DhGroundMesh). The vertex colour is the light (by
// the slope, worked out on the CPU); the ground's colour comes from the tier's colour texture (Sampler0), finer than the shape.
in vec3 Position;
in vec4 Color;
in vec2 UV0;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
// PL-025 §8 ⑨: a made-up planet's curve: a vertex sinks by its level distance from the camera squared times FarCurve
// (1 / 2R, scaled by the camera's height: none low down); FarOrigin is where Position is measured from, less the camera
uniform vec3 FarOrigin;
uniform float FarCurve;
out vec4 vertexColor;
out vec2 texCoord0;
out float vertexDistance;
void main() {
    vec3 rel = Position + FarOrigin;
    vec3 p = Position;
    p.y -= (rel.x * rel.x + rel.z * rel.z) * FarCurve;
    vec4 view = ModelViewMat * vec4(p, 1.0);
    gl_Position = ProjMat * view;
    vertexDistance = length(view.xyz);
    vertexColor = Color;
    texCoord0 = UV0;
}
