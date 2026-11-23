#version 150
// FAR-MESH (PL-025 7d/§8): rough ground far off, drawn behind everything (see DhGroundMesh). The vertex colour is the light (by
// the slope, worked out on the CPU); the ground's colour comes from the tier's colour texture (Sampler0), finer than the shape.
in vec3 Position;
in vec4 Color;
in vec2 UV0;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
out vec4 vertexColor;
out vec2 texCoord0;
out float vertexDistance;
void main() {
    vec4 view = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * view;
    vertexDistance = length(view.xyz);
    vertexColor = Color;
    texCoord0 = UV0;
}
