#version 150
in vec3 Position;
uniform mat4 Project;
void main() {
    // Screen coverage comes from the projected light volume. The actual depth is sampled below.
    gl_Position = Project * vec4(Position, 1.0);
    gl_Position.z = -gl_Position.w;
}
