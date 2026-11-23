#version 150
// FAR-MESH (PL-025 7d): rough ground far off, drawn behind everything (see DhGroundMesh). Colour already lit on the CPU;
// fog by the distance from the camera in view space.
in vec3 Position;
in vec4 Color;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
out vec4 vertexColor;
out float vertexDistance;
void main() {
    vec4 view = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * view;
    vertexDistance = length(view.xyz);
    vertexColor = Color;
}
