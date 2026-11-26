#version 150
in vec3 Position;
in vec4 Color;
out vec2 ndc;
void main() {
    ndc = Position.xy;
    gl_Position = vec4(ndc, 0.0, 1.0);
}
