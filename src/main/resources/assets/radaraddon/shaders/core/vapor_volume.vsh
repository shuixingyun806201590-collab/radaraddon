#version 150
// VAPOR-3D volume mode: the grid's bounding box, positions camera-relative world (blocks).
in vec3 Position;
uniform mat4 VolumeMV;
uniform mat4 ProjMat;
out vec3 worldRel;

void main() {
    worldRel = Position;
    gl_Position = ProjMat * VolumeMV * vec4(Position, 1.0);
}
