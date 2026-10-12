#version 150

uniform sampler2D DiffuseSampler;
uniform vec2 InSize;

in vec2 texCoord;
out vec4 fragColor;

// White-hot FLIR as a fullscreen post-process (DCS/Arma/Predator style):
// luminance + local contrast. No extra hull geometry.
float luma(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

void main() {
    vec3 c = texture(DiffuseSampler, texCoord).rgb;
    float L = luma(c);

    vec2 px = 1.0 / max(InSize, vec2(1.0));
    vec2 r = px * 1.7;
    float blur = L;
    blur += luma(texture(DiffuseSampler, texCoord + vec2(-r.x, 0.0)).rgb);
    blur += luma(texture(DiffuseSampler, texCoord + vec2( r.x, 0.0)).rgb);
    blur += luma(texture(DiffuseSampler, texCoord + vec2(0.0, -r.y)).rgb);
    blur += luma(texture(DiffuseSampler, texCoord + vec2(0.0,  r.y)).rgb);
    blur += luma(texture(DiffuseSampler, texCoord + vec2(-r.x, -r.y)).rgb);
    blur += luma(texture(DiffuseSampler, texCoord + vec2( r.x, -r.y)).rgb);
    blur += luma(texture(DiffuseSampler, texCoord + vec2(-r.x,  r.y)).rgb);
    blur += luma(texture(DiffuseSampler, texCoord + vec2( r.x,  r.y)).rgb);
    blur *= 0.111111;

    float local = clamp(L + (L - blur) * 2.35, 0.0, 1.0);
    float s = local * local * (3.0 - 2.0 * local);
    float mapped = mix(0.20, 0.90, s);

    float magenta = min(c.r, c.b) - c.g;
    bool hot = (magenta > 0.40) && (c.g < 0.40) && (min(c.r, c.b) > 0.50);
    bool fireHot = (c.r > 0.62) && (c.r > c.b + 0.35) && (c.g > 0.18) && (c.g < c.r - 0.04);
    bool soulHot = (c.b > 0.62) && (c.r < 0.28) && (c.g < 0.42) && (c.b > c.g + 0.22);
    bool waterish = (c.b > c.r + 0.03) && (c.b > 0.22) && (magenta < 0.22) && !soulHot;

    float outL = hot ? mix(0.85, 1.0, L)
               : (fireHot || soulHot) ? mix(0.75, 1.0, L)
               : (waterish ? mapped * 0.16 : mapped);

    vec2 gp = floor(texCoord * InSize);
    float n = fract(sin(dot(gp, vec2(12.9898, 78.233))) * 43758.5453);
    outL += (n - 0.5) * 0.010;

    fragColor = vec4(vec3(clamp(outL, 0.0, 1.0)), 1.0);
}
