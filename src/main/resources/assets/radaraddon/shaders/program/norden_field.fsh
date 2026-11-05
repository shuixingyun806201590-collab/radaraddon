#version 150
// NB-1 Norden bombsight, field look (user 11-02 picked A): the world through a real sight on an afternoon sortie.
// Slightly warm, lower saturation, gentle contrast, fine grain at ~24 frames, and a light pixelation (user 11-02: "像素化一点"):
// the picture is sampled in square cells of one GUI pixel at the auto GUI scale (screen height / 270). World image only; the GUI
// is drawn after.
uniform sampler2D DiffuseSampler;
uniform vec2 InSize;
// PostChain time, 0..1 over its cycle.
uniform float Time;
in vec2 texCoord;
out vec4 fragColor;

float luma(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }

float hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

void main() {
    float cell = max(1.0, floor(InSize.y / 270.0));
    vec2 cellPx = floor(texCoord * InSize / cell);
    vec3 c = texture(DiffuseSampler, (cellPx + 0.5) * cell / InSize).rgb;
    float L = luma(c);
    c = mix(vec3(L), c, 0.82);                                          // saturation 0.82
    vec3 sepia = vec3(dot(c, vec3(0.393, 0.769, 0.189)), dot(c, vec3(0.349, 0.686, 0.168)), dot(c, vec3(0.272, 0.534, 0.131)));
    c = mix(c, sepia, 0.28);                                            // warm cast
    c = (c - 0.5) * 1.06 + 0.51;                                        // gentle contrast
    c = mix(c, vec3(1.0, 0.84, 0.59), 0.06);                            // afternoon light
    float frame = floor(Time * 480.0);
    c += (hash(cellPx + frame * 17.0) - 0.5) * 0.035;                // grain, one value per cell
    fragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
