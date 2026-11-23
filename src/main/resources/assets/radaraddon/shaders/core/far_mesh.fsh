#version 150
// FAR-MESH: the colour texture lit by the vertex colour; aerial perspective, going over into the sky's colour towards the end,
// a little bluer on the way.
uniform sampler2D Sampler0;
uniform vec4 FarFogColor;
uniform vec2 FarFog;
in vec4 vertexColor;
in vec2 texCoord0;
in float vertexDistance;
out vec4 fragColor;
void main() {
    vec3 ground = texture(Sampler0, texCoord0).rgb * vertexColor.rgb;
    float f = clamp((vertexDistance - FarFog.x) / max(1.0, FarFog.y - FarFog.x), 0.0, 1.0);
    vec3 haze = mix(FarFogColor.rgb, vec3(0.55, 0.68, 0.92), 0.25);
    fragColor = vec4(mix(ground, haze, f * f * (3.0 - 2.0 * f)), 1.0);
}
