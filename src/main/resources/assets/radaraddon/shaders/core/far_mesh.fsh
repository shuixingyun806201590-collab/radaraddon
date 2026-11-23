#version 150
// FAR-MESH: the colour texture lit by the vertex colour (its alpha: how far into the band toward the next coarser tier); aerial perspective, going over into the sky's colour towards the end,
// a little bluer on the way.
uniform sampler2D Sampler0;
uniform vec4 FarFogColor;
uniform vec2 FarFog;
in vec4 vertexColor;
in vec2 texCoord0;
in float vertexDistance;
out vec4 fragColor;
uniform float FarDebug;
void main() {
    // vertex alpha: 0.5 and up ground (band weight over the rest), under 0.5 the water's flat face (user 11-23: a tilted sea)
    bool water = vertexColor.a < 0.5;
    float band = water ? vertexColor.a * 2.0 : (vertexColor.a - 0.5) * 2.0;
    vec4 texel = texture(Sampler0, texCoord0);
    vec3 colour = texel.rgb;
    if (band > 0.004) {
        // the band toward the next coarser tier (11-23): over into the average of the 2 x 2 texels a coarser texel covers
        ivec2 size = textureSize(Sampler0, 0);
        ivec2 b = ivec2(floor(texCoord0 * vec2(size) * 0.5)) * 2;
        vec3 avg = (texelFetch(Sampler0, (b % size + size) % size, 0).rgb + texelFetch(Sampler0, ((b + ivec2(1, 0)) % size + size) % size, 0).rgb
            + texelFetch(Sampler0, ((b + ivec2(0, 1)) % size + size) % size, 0).rgb + texelFetch(Sampler0, ((b + ivec2(1, 1)) % size + size) % size, 0).rgb) * 0.25;
        colour = mix(colour, avg, band);
    }
    // texel alpha: land 1, water 0. Ground where the texture says water (above the sea between samples): shore sand; water
    // where it says land (under the sea between samples): shallow water. FarDebug 1: that ground red instead (bench count)
    if (!water && texel.a < 0.5) colour = FarDebug > 0.5 ? vec3(1.0, 0.0, 0.0) : vec3(0.86, 0.83, 0.63);
    if (water && texel.a >= 0.5) colour = vec3(0.24, 0.42, 0.70);
    vec3 ground = colour * vertexColor.rgb;
    float f = clamp((vertexDistance - FarFog.x) / max(1.0, FarFog.y - FarFog.x), 0.0, 1.0);
    float s = f * f * (3.0 - 2.0 * f);
    // (bluer on the way only: at the end exactly the fog's colour, which the sky has at the horizon; a constant blue tint left a
    // pale band with a hard top edge between the disk and the sky high up, Fable 11-23)
    vec3 haze = mix(FarFogColor.rgb, vec3(0.55, 0.68, 0.92), 0.25 * (1.0 - s));
    fragColor = vec4(mix(ground, haze, s), 1.0);
}
