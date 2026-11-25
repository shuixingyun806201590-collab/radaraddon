#version 150
// FAR-MESH far clouds (meshClouds): a ring at the cloud base, Position camera-relative (bent on the CPU like the mesh); the cover
// worked out per pixel in far_cloud.fsh from the same pattern as the ground's cloud shadows (far_mesh.fsh), so cloud and shadow agree
in vec3 Position;
in vec4 Color;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec4 FarCloud;
out vec2 worldXZ;
out float distXZ;
out float fadeA;
void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    worldXZ = Position.xz + FarCloud.xy;
    distXZ = length(Position.xz);
    fadeA = Color.a;
}
