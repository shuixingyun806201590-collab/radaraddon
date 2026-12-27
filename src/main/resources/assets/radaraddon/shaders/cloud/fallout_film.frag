#version 330 core
in vec2 uv;
out vec4 result;
uniform sampler2D Scene;
uniform float Intensity;
uniform float LocalRain;
uniform int FilmTick;
uniform vec2 Pixel; // final display pixel in normalized coordinates

// Integer noise on the source pixel grid stays discrete. Never interpolate
// the exposure flecks with neighbours or accumulate them in cloud history.
uint mixBits(uint seed) {
    seed ^= seed >> 16u;
    seed *= 0x7feb352du;
    seed ^= seed >> 15u;
    seed *= 0x846ca68bu;
    return seed ^ (seed >> 16u);
}

void main() {
    ivec2 p = ivec2(gl_FragCoord.xy);
    vec4 source = texelFetch(Scene, p, 0);
    vec2 q = uv * 2.0 - 1.0;
    float edge = max(abs(q.x), abs(q.y));
    vec3 rgb = source.rgb;
    // The centre 70% uses the untouched texel. The two colour samples
    // are separated by at most 0.92 output pixels even under upscaling.
    if (edge > .70) {
        vec2 offset = normalize(q) * Pixel * (.46 * smoothstep(.70, 1.0, edge));
        rgb.r = textureLod(Scene, uv + offset, 0.0).r;
        rgb.b = textureLod(Scene, uv - offset, 0.0).b;
    }

    float y = dot(rgb, vec3(.2126, .7152, .0722));
    vec3 film = mix(vec3(y), rgb, .63);
    // Mild S curve, with neutral endpoints for deep shadows and white flashes.
    float tone = 4.0 * y * (1.0 - y);
    vec3 split = mix(vec3(-.005, .004, -.001), vec3(.021, .012, -.023),
                     smoothstep(.36, .86, y));
    film += tone * (split + .062 * (y - .43));
    // Black rain damps diffuse, pale highlights against dark surroundings.
    // Leave the sky, bright flashes and saturated colours alone. Use the
    // existing world snapshot, before the hand and UI are composited.
    if (LocalRain > .2 && y > .36 && y < .92) {
        float chroma = max(rgb.r,max(rgb.g,rgb.b))-min(rgb.r,min(rgb.g,rgb.b));
        float pale = 1.-smoothstep(.085,.23,chroma);
        vec2 dy = vec2(0.,.024);
        vec3 surroundings = .5*(textureLod(Scene,uv-dy,0.).rgb+textureLod(Scene,uv+dy,0.).rgb);
        float contrast = y-dot(surroundings,vec3(.2126,.7152,.0722));
        float diffuse = smoothstep(.36,.54,y)*(1.-smoothstep(.72,.92,y));
        film *= 1.-.32*smoothstep(.2,.85,LocalRain)*diffuse*pale*smoothstep(.09,.30,contrast);
    }
    float vignette = smoothstep(.20, 1.94, dot(q,q));
    film *= 1.0 - .164 * vignette;

    uint n = mixBits(uint(p.x)*1973u + uint(p.y)*9277u + uint(FilmTick)*26699u);
    float grain = (float(n & 65535u) - float(n >> 16u)) / 65535.0;
    film += grain * (.006 + .009 * tone);
    if (Intensity >= .45) {
        float chance = mix(.000002, .000024, smoothstep(.45, 1.0, Intensity));
        float flash = float(mixBits(n ^ 0x952b829du)) * (1.0 / 4294967296.0);
        if (flash < chance) film = mix(film, vec3(1.0), .54 + .21*grain);
    }
    result = vec4(mix(source.rgb, clamp(film, 0.0, 1.0), Intensity), source.a);
}
