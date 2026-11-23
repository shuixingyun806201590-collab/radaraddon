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
    float s = f * f * (3.0 - 2.0 * f);
    // (bluer on the way only: at the end exactly the fog's colour, which the sky has at the horizon; a constant blue tint left a
    // pale band with a hard top edge between the disk and the sky high up, Fable 11-23)
    vec3 haze = mix(FarFogColor.rgb, vec3(0.55, 0.68, 0.92), 0.25 * (1.0 - s));
    fragColor = vec4(mix(ground, haze, s), 1.0);
}
