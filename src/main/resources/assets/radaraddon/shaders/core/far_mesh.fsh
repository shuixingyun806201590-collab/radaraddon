#version 150
// FAR-MESH: aerial perspective, the colour going over into the sky's towards the end, a little bluer on the way.
uniform vec4 FarFogColor;
uniform vec2 FarFog;
in vec4 vertexColor;
in float vertexDistance;
out vec4 fragColor;
void main() {
    float f = clamp((vertexDistance - FarFog.x) / max(1.0, FarFog.y - FarFog.x), 0.0, 1.0);
    vec3 haze = mix(FarFogColor.rgb, vec3(0.55, 0.68, 0.92), 0.25);
    fragColor = vec4(mix(vertexColor.rgb, haze, f * f * (3.0 - 2.0 * f)), 1.0);
}
