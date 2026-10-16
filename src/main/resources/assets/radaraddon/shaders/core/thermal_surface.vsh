#version 150
in vec3 Position;
in vec4 Color;
in vec2 UV0;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
// View-space plane of the sea surface; (0,0,0,1) = off. Negative side is under water.
uniform vec4 WaterPlane;
out vec4 temperature;
out vec2 texCoord;
out float waterSide;
void main() {
    vec4 view = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * view;
    waterSide = dot(WaterPlane.xyz, view.xyz) + WaterPlane.w;
    temperature = Color;
    texCoord = UV0;
}
