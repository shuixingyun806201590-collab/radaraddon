"""Use the real FarMesh fragment shader's diagnostic path to test its discard.

All coverage checks run before FarWaterDiag produces cyan (ground) or blue
(water), so these probes avoid depending on atmospheric/artistic parameters.
"""
import numpy as np

VERTEX = """#version 150
uniform vec2 ProbeXZ;
uniform float ProbeWater;
out vec2 relXZ, worldXZ, texCoord0;
out vec4 vertexColor;
out float vertexDistance, curveSagV, fadeV;
out vec3 normalV, upV, viewPos;
out vec2 objectLight;
out float objectWorldY;
out vec3 objectNormal;
void main() {
    vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
    relXZ = ProbeXZ;
    worldXZ = ProbeXZ;
    texCoord0 = vec2(0.5);
    vertexColor = vec4(1.0, 0.0, 1.0, ProbeWater > 0.5 ? 0.25 : 0.75);
    vertexDistance = 1000.0;
    curveSagV = 0.0;
    fadeV = 1.0;
    normalV = vec3(0.0, 1.0, 0.0);
    upV = vec3(0.0, 1.0, 0.0);
    viewPos = vec3(0.0, 0.0, -1000.0);
    objectLight = vec2(0.0, 15.0);
    objectWorldY = 64.0;
    objectNormal = normalV;
}
"""


def render_probe(gl, program, xz, *, water=False, uniforms=None, textures=None):
    defaults = {"Sampler0": np.ones((2, 2, 4), np.float32),
                "Sampler1": np.zeros((2, 2, 4), np.float32),
                "McDepth": np.ones((1, 1), np.float32),
                "DhDepth": np.ones((1, 1), np.float32)}
    settings = {"ProbeXZ": tuple(map(float, xz)), "ProbeWater": float(water),
                "FarPass": 2.0 if water else 1.0, "FarWaterDiag": 6.0,
                "FarNearOrigin": (0., 0., 0.), "FarVanillaSquare": (0., 0., 0., 0.),
                "FarDh": (0., 0., 0., 0.)}
    result = gl.draw(program, 1, 1, {**defaults, **(textures or {})},
                     {**settings, **(uniforms or {})})
    return result[0, 0]
