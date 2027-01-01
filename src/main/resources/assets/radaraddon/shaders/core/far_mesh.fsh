#version 150
// FAR-MESH: the colour texture lit by the vertex colour (its alpha: how far into the band toward the next coarser tier); aerial perspective, going over into the sky's colour towards the end,
// a little bluer on the way.
uniform sampler2D Sampler0;
// the water's colour (DhGroundMeshColours: same blocks)
uniform sampler2D Sampler1;
uniform vec4 FarFogColor;
uniform vec2 FarFog;
in vec4 vertexColor;
in vec2 texCoord0;
in float vertexDistance;
in float curveSagV;
in vec3 normalV;
in vec3 upV;
in vec3 viewPos;
// SP-B (Fable 11-24, "lit like the pack"): FarMode 1 = after a shader pack: lit by the sun (SunDir, view space; SunColour) and
// the sky (its colour from the picture times Ambient), fogged into the sky's colour as the picture has it (Sampler2, 1 x 1, DhGroundMeshAfterPack), the water a
// sky reflection and a sun glint; no own slope light, no baked shade. FarMode 0: as before, unchanged.
uniform float FarMode;
// Complete observed chunk surfaces carry actual block/biome RGB and axis faces.
// They replace the estimated heightfield only after their entire GPU transaction is live.
uniform float FarObject;
uniform int FarPreviewMask;
uniform float FarObjectLod;
uniform float FarObjectLighting;
uniform float FarObjectShadowReady;
uniform isampler2D FarObjectShadow;
uniform sampler2D FarObjectLightmap;
in vec2 objectLight;
in float objectWorldY;
in vec3 objectNormal;
// meshArt (user / Fable 11-24, War Thunder's far views): FarArt 1 = aerial perspective from near on, T = exp(-d / FarHaze.x): the
// ground desaturated by (1 - T)^FarHaze.y and gone over into FarHazeColor (the horizon's sky, paler); the sea paler at grazing
// angles; colour edges softer far off. Without a pack only (FarMode 0)
uniform float FarArt;
// meshArtLight (Fable 11-24 item 2): FarLight.x 1 on; the land lit by the frame's own sun / moon (SunDir, view space; SunColour)
// and the sky's light (FarLight.yzw: its colour times its brightness), not the baked light of a sun fixed in the south-east
uniform vec4 FarLight;
// (2) with Distant Horizons (DhGroundMeshDh): FarDh.x 1 in the second pass after the solid blocks; y, z DH's near and far
// planes; w how much farther (relative) DH's fragment must be. Kept only where no vanilla block is (McDepth 1) and DH drew
// something (DhDepth under 1) farther off than this surface: DH's walls under our ground covered
uniform vec4 FarDh;
// (unified composite, feat/farmesh-unified-composite: 0 the old single pass after the sky (and its FarDh cover pass); 1 the
// ground pass after vanilla's cutout layer (the ground and the sea bed, the water's face left out); 2 the water pass after
// vanilla's translucent layer (the water's face alone). What is kept over the scene is decided before, per pixel, by the depth
// prime into our own depth (far_cover.glsl, DhGroundComposite): here only the plain depth test)
uniform float FarPass;
// (candidate 11-25: meshArtAo / meshWaterOptics, both off by default)
uniform float FarAo;
uniform float FarOptics;
uniform sampler2D DhDepth;
uniform sampler2D McDepth;
// (the cover pass, vanilla: x the loaded square's half side (blocks, 0 none), yz its middle against the camera; vanilla's near and far planes)
uniform vec4 FarVanillaSquare;
uniform vec3 FarNearOrigin;
uniform ivec4 FarNear0, FarNear1, FarNear2, FarNear3, FarNear4, FarNear5, FarNear6, FarNear7;
// Actual uploaded DH world-column ownership. Depth cannot represent the air above a levelled hill.
uniform isampler2D FarDhCoverage;
uniform int FarDhCoverageLevels;
uniform float FarDhOwnershipRadius;
uniform vec2 FarDhLag;
uniform ivec2 FarDhCoverageCameraCell;
uniform vec2 FarDhCoverageCameraFraction;
uniform vec2 FarVanillaPlanes;
in vec2 relXZ;
uniform vec2 FarHaze;
// (r10, Fable: haze thick low down: density exp(-y / H) over the sea, FarHazeH = (camera's height over the sea, H); FarHaze.x
// the length at the sea; T the analytic integral along the ray)
uniform vec2 FarHazeH;
uniform float FarHighAir;
// x horizon dip, y high sky weight, z dry weather (no-pack only).
uniform vec3 FarSkyParams;
uniform vec3 FarAirSun;
uniform vec4 OuterCloud;
uniform vec3 OuterCloudLight;
uniform float FarCurve;
uniform float FarCurveFrom;
uniform vec3 FarHazeColor;
// (water look 11-24: the vanilla sky's own colour this frame, up high; 0: not set, the haze stands in)
uniform vec3 FarSkyTop;
// (water at night 11-24: the light map's texel for full sky light this frame, DhGroundWaterLight; the water's texels are noon's, 0.99)
uniform vec3 FarWaterLight;
// (WATER-0 diagnostics, 0 off; DhGroundMesh.waterDiag)
uniform float FarWaterDiag;
uniform mat4 ModelViewMat;
uniform vec3 SunDir;
uniform vec3 SunColour;
uniform vec3 Ambient;
uniform vec3 AmbientFloor;
uniform sampler2D Sampler2;
out vec4 fragColor;
in float fadeV;
uniform float FarDebug;
// meshArt cloud shadows (Fable 11-24 E, cheap): soft patches of 2-4 km over the ground, drifting; FarCloud.w how dark (0 off)
uniform vec4 FarCloud;
// (far clouds 11-25: sun's world x / y and z / y, the cloud base over the sea, the shadows' weight by the sun's height)
uniform vec4 FarCloudSun;
// (V8: this frame's sunrise / sunset glow, 0 none, by the weather)
uniform float FarGlow;
uniform vec4 FarSurface; // surface mode, wrapped absolute camera XZ, sun altitude sine
uniform vec4 FarPolish; // enabled, world sea level, rain, sine of solar altitude
uniform float FarValley;
uniform vec2 FarAtmosphere; // built-in lighting, shadow coverage (0=off, 1=all, 2=beyond volume shadow)
uniform vec4 FarPlan; // dusk fade, two NDC pixel scales and rain
const float FIELD_LUMA = 0.086;
const float FIELD_TINT = 0.024;
const float ROCK_CONTRAST = 0.16;
const float SOFT_START = 2650.0;
const float SOFT_FULL = 10200.0;
const float SOFT_STRENGTH = 0.48;
const float COAST_T = 0.925;
const float COAST_RANGE = 0.28;
const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);
// (1: the land lit by the light map's sky texel as the water is; 0: meshArtLight's own light, already dark at night)
uniform float FarLandLit;
in vec2 worldXZ;
// (WATER-1: the light map's brightness for sky light `level` at noon, DhGroundPalette.skyLight: l / (4 - 3 l), half way to its
// gamma lift, 4% toward 0.75)
float skyLightOf(float level) {
    float l = clamp(level, 0.0, 15.0) / 15.0, f = l / (4.0 - 3.0 * l), lifted = 1.0 - pow(1.0 - f, 4.0);
    return 0.96 * (f + 0.5 * (lifted - f)) + 0.03;
}
float cloudHash(vec2 c) {
    c = mod(c, 64.0);
    return fract(sin(dot(c, vec2(127.1, 311.7))) * 43758.5453);
}
float cloudValue(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(cloudHash(i), cloudHash(i + vec2(1.0, 0.0)), f.x), mix(cloudHash(i + vec2(0.0, 1.0)), cloudHash(i + vec2(1.0, 1.0)), f.x), f.y);
}
// (far clouds 11-25: the cloud layer's own cover, kept the same as far_cloud.fsh's: a shadow lies under its cloud)
float cloudValueQ(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    return mix(mix(cloudHash(i), cloudHash(i + vec2(1.0, 0.0)), f.x), mix(cloudHash(i + vec2(0.0, 1.0)), cloudHash(i + vec2(1.0, 1.0)), f.x), f.y);
}
// High-altitude field repeats at 3072 km, beyond the outer view range.
// The independent offset preserves the original low-altitude pattern.
uniform vec2 CloudMacroOffset;
float cloudPeriodicHash(vec2 cell, float period) {
    uvec2 c = uvec2(mod(cell, period));
    uint v = c.x * 1664525u + c.y * 1013904223u + 2246822519u;
    v ^= v >> 16u;
    v *= 2246822519u;
    v ^= v >> 13u;
    v *= 3266489917u;
    v ^= v >> 16u;
    return float(v & 16777215u) / 16777216.0;
}
float cloudPeriodic(vec2 p, float period) {
    vec2 i = floor(p), f = fract(p);
    f = f*f*f*(f*(f*6.0-15.0)+10.0);
    return mix(mix(cloudPeriodicHash(i,period),cloudPeriodicHash(i+vec2(1,0),period),f.x),
        mix(cloudPeriodicHash(i+vec2(0,1),period),cloudPeriodicHash(i+vec2(1,1),period),f.x),f.y);
}
// World-locked octaves with the same 65536 block period as the CPU origin.
vec3 fields(vec3 base, vec2 p, float weight) {
    float coarse = cloudPeriodic(p / 128.0, 512.0) - 0.5;
    float fine = cloudPeriodic(p / 32.0 + vec2(7.0, 19.0), 2048.0) - 0.5;
    float variation = (coarse + fine * 0.64) * FIELD_LUMA;
    return base * (1.0 + weight * (vec3(variation) + vec3(fine, coarse * 0.3, -fine) * FIELD_TINT));
}

// Keep every octave periodic over the same 65536 blocks as FarSurface.yz.
// A grazing pixel can span more ground than a whole clump of vegetation.
vec3 polishedFields(vec3 base, vec2 p, float weight, vec3 footprint) {
    float span = max(footprint.x, footprint.y);
    float broad = 1.0 - smoothstep(32.0, 96.0, span);
    if (broad <= 0.0) return base;
    float mid = 1.0 - smoothstep(8.0, 24.0, span);
    float fine = 1.0 - smoothstep(2.0, 6.0, span);
    float field = cloudPeriodic(p / 128.0, 512.0) - 0.5;
    float tuft = mid > 0.0 ? cloudPeriodic(p / 32.0 + vec2(7.0, 19.0), 2048.0) - 0.5 : 0.0;
    float tips = fine > 0.0 ? cloudPeriodic(p / 8.0 + vec2(41.0, 13.0), 8192.0) - 0.5 : 0.0;
    float light = 0.132 * field + 0.116 * mid * tuft + 0.108 * fine * tips;
    float warmth = 0.040 * field + 0.052 * mid * tuft;

    // A few warm seed heads only where both field and fine detail agree.
    float bloom = smoothstep(0.10, 0.34, field) * smoothstep(0.30, 0.45, tips)
        * fine * smoothstep(-0.06, 0.28, FarPolish.w);
    vec3 delta = base * (vec3(light) + vec3(1.0, 0.15, -1.0) * warmth);
    return clamp(base + weight * broad * (delta + vec3(0.13, 0.067, -0.024) * bloom), 0.0, 1.0);
}

float cloudCover(vec2 w, float highAir) {
    float oldCover = 0.0;
    if (highAir < 1.0) {
        float n = 0.62 * cloudValueQ(w / 3000.0) + 0.30 * cloudValueQ(w / 1300.0 + vec2(17.0, 5.0)) + 0.08 * cloudValueQ(w / 420.0 + vec2(3.0, 11.0));
        oldCover = FarPolish.x > 0.5 ? smoothstep(0.24, 0.80, n)
            : FarSurface.x > 0.5 ? smoothstep(0.36, 0.68, n) : smoothstep(0.44, 0.60, n);
    }
    if (highAir <= 0.0) return oldCover;
    // 24 km weather systems, 8 km groups, 3 km cloud banks, 1.5 km details.
    vec2 highW = w + CloudMacroOffset;
    float macro = cloudPeriodic(highW / 24000.0 + vec2(9.0,23.0), 128.0);
    float group = cloudPeriodic(highW / 8000.0 + vec2(31.0,7.0), 384.0);
    float bank = cloudPeriodic(highW / 3000.0, 1024.0);
    float detail = cloudPeriodic(highW / 1500.0 + vec2(17.0,5.0), 2048.0);
    float density = 0.42*macro + 0.32*group + 0.19*bank + 0.07*detail;
    float cluster = FarSurface.x > 0.5 ? smoothstep(0.42,0.72,density) * smoothstep(0.26,0.59,macro)
        : smoothstep(0.48,0.66,density) * smoothstep(0.30,0.55,macro);
    return mix(oldCover, cluster, highAir);
}

// Terrain and plan geometry use the same drifting field and solar offset.
float polishedShadow(vec2 relativeXZ, float heightAboveSea) {
    if (FarPolish.x < 0.5 || FarCloud.w <= 0.0 || FarCloudSun.w == 0.0) return 1.0;
    vec2 p = relativeXZ + FarCloud.xy;
    if (FarCloudSun.w < 0.0) {
        float n = 0.65 * cloudValue(p / 3000.0) + 0.35 * cloudValue(p / 1300.0 + vec2(17.0, 5.0));
        return 1.0 - FarCloud.w * smoothstep(0.24, 0.80, n);
    }
    vec2 under = p + FarCloudSun.xy * max(FarCloudSun.z - heightAboveSea, 0.0);
    return 1.0 - FarCloud.w * FarCloudSun.w * cloudCover(under, FarHighAir);
}

// All three functions operate on the light already sampled from the world.
// They do not raise the night floor or replace the light map in rain.
float atmosphereDay() {
    return smoothstep(-0.035, 0.23, FarSurface.w) * FarSkyParams.z * (1.0 - FarHighAir);
}
float atmosphereSun() {
    vec3 n = normalV * inversesqrt(max(dot(normalV, normalV), 1e-8));
    return smoothstep(-0.15, 0.84, dot(n, SunDir));
}
vec3 sunTint(float face) {
    float gold = 1.0 - smoothstep(0.05, 0.75, FarSurface.w);
    return mix(vec3(0.79, 0.87, 1.015), vec3(1.092, 1.05, 0.931)
        + gold * vec3(0.065, 0.002, -0.092), face);
}
// Low-frequency moving light, not a recurring contour of ground elevation.
// The CPU wraps FarCloud.xy at 192000 m. Both octaves match across the wrap.
float skyShade(float day) {
    if (FarAtmosphere.y < 0.5 || FarCloud.w > 0.0 || day < 0.001) return 1.0;
    float edge = max(abs(relXZ.x), abs(relXZ.y));
    float amount = FarAtmosphere.y > 1.5 ? smoothstep(6553.6, 8192.0, edge)
                                         : smoothstep(140.0, 640.0, edge);
    if (amount <= 0.001) return 1.0;
    float n = 0.72 * cloudPeriodic(worldXZ / 1500.0, 128.0)
            + 0.28 * cloudPeriodic(worldXZ / 600.0 + vec2(19.0, 7.0), 320.0);
    return 1.0 - 0.115 * amount * day * smoothstep(0.32, 0.71, n);
}
// Only bare steep faces. Filter strata before their spacing is subpixel.
float rockRelief(float ny, vec3 footprint) {
    float cliff = (1.0 - smoothstep(0.52, 0.83, ny))
        * (1.0 - smoothstep(2.0, 7.0, footprint.z))
        * (1.0 - smoothstep(8.0, 32.0, max(footprint.x, footprint.y)));
    if (cliff < 0.001) return 1.0;
    vec2 p = relXZ + FarSurface.yz;
    float bend = cloudPeriodic(p / 64.0, 1024.0);
    float cracks = cloudPeriodic(p / 8.0, 8192.0);
    float strata = objectWorldY / 12.0 + 1.12 * bend + 0.09 * cracks;
    float seam = abs(fract(strata) - 0.5);
    float cavity = (1.0 - smoothstep(0.015, 0.14, seam)) * (1.0 - smoothstep(0.6, 2.8, footprint.z));
    return 1.0 + cliff * (0.074 * (smoothstep(0.04, 0.34, seam) - 0.6)
            - 0.12 * cavity - 0.065 * (1.0 - smoothstep(0.12, 0.36, cracks)));
}
vec3 directionalHaze(vec3 haze, float day) {
    vec3 ray = viewPos * inversesqrt(max(dot(viewPos, viewPos), 1e-8));
    float forward = max(0.0, dot(ray, SunDir));
    float scatter = forward * forward;
    scatter *= scatter;
    float lum = dot(haze, LUMA);
    vec3 air = mix(vec3(0.855, 0.993, 1.147), vec3(1.25, 1.065, 0.819), scatter);
    return mix(haze, min(vec3(1.0), air * lum), day * (0.36 + 0.41 * scatter));
}

// Match the exposure of the existing fog. Neither rain nor sunset can
// introduce light into a black sky. The high atmosphere owns its colour.
vec3 polishedHaze(vec3 original) {
    if (FarPolish.x < 0.5 || FarHighAir >= 1.0) return original;
    float wet = FarPolish.z;
    float twilight = smoothstep(-0.20, -0.04, FarPolish.w) * (1.0 - smoothstep(0.055, 0.34, FarPolish.w));
    float lum = dot(original, LUMA);
    vec3 cool = vec3(0.87, 1.02, 1.18);
    vec3 rose = vec3(1.22, 0.936, 0.986);
    vec3 tinted = mix(original, cool * (lum / dot(cool, LUMA)), 0.52 * wet);
    tinted = mix(tinted, rose * (lum / dot(rose, LUMA)), 0.56 * twilight * (1.0 - 0.70 * wet));
    return mix(clamp(tinted, 0.0, 1.0), original, FarHighAir);
}

// Integrate the same density profile over the slant to land and its proxies.
float layerTransmission(float slantDistance, float heightAboveSea) {
    float hc = FarHazeH.x, H = FarHazeH.y, hp = max(heightAboveSea, -50.0);
    float k = abs(hp - hc) < 1.0 ? exp(-hc / H) : H * (exp(-hc / H) - exp(-hp / H)) / (hp - hc);
    return exp(-slantDistance * k / FarHaze.x);
}

float polishedTransmission(float horizontal, float heightAboveSea) {
    float dy = heightAboveSea - FarHazeH.x;
    float t = layerTransmission(length(vec2(horizontal, dy)), heightAboveSea);
    if (FarHighAir <= 0.0) return t;
    float slant = max(0.055, FarHazeH.x / max(length(vec2(horizontal, FarHazeH.x)), 1.0));
    return mix(t, max(t, exp(-0.20 / slant)), FarHighAir);
}

float airColumn(float h, float dip, float elev) {
    const float H = 8000.0;
    float cd = cos(clamp(dip, 0.0, 1.4));
    float R = clamp(h * cd / max(1.0 - cd, 0.000001), 100000.0, 6371000.0);
    float y = sin(clamp(max(elev, -dip), -1.5707963, 1.5707963));
    float curvature = sqrt(H / R);
    float local = exp(-h / H) / (abs(y) + curvature);
    float tangent = sqrt(max(0.0, 1.0 - y*y));
    // Stable form of (R+h)*sqrt(1-y*y)-R, avoiding large subtraction.
    float low = max(0.0, h - (R+h)*y*y / (1.0+tangent));
    float chord = max(-y, 0.0) / curvature;
    float inward = 2.0 * exp(-low/H) * (1.0-exp(-chord)) / curvature;
    return local + inward;
}
float atmosphereOpacity(float elev, float dip, float sunY) {
    // At twilight the analytic sky owns the whole sky. At deep night keep
    // vanilla stars/moon overhead; mask the vanilla flat lower sky smoothly.
    float twilight = smoothstep(-0.30,-0.12,sunY + sin(dip)*0.45);
    float lower = 1.0-smoothstep(0.015,0.16,elev);
    return mix(lower,1.0,twilight);
}
vec3 atmosphereColour(float h, float dip, float elev, vec3 fog, vec3 ray, vec3 sun, float dry) {
    float day = smoothstep(0.12,0.50,sun.y);
    float scatter = 1.0-exp(-0.14*airColumn(h,dip,elev));
    float density = exp(-max(h-6000.0,0.0)/6500.0);
    float space = smoothstep(35000.0,80000.0,h);
    vec3 top = vec3(0.006,0.012,0.028)*mix(1.0,0.25,space)+vec3(0.13,0.30,0.58)*density;
    vec3 rim = mix(fog,min(vec3(1.0),fog*vec3(0.76,0.94,1.08)),0.7);
    float joinWidth = mix(0.035,0.007,smoothstep(8000.0,50000.0,h));
    vec3 noon = mix(fog,mix(top,rim,scatter),smoothstep(-joinWidth,0.0,elev+dip));
    // Sun elevation is frame-uniform: skip the twilight lobes at noon.
    // Match the old weather desaturation exactly.
    if (day >= 1.0) {
        float grey = dot(noon,vec3(0.2126,0.7152,0.0722));
        return mix(vec3(grey)*vec3(0.85,0.92,1.0),noon,mix(0.28,1.0,dry));
    }
    // Layered twilight, a bounded display-space approximation rather than a LUT.
    // Tilt the local solar elevation toward the viewed limb, with less
    // displacement overhead. The antisolar limb enters shadow earlier.
    float sunAlt = asin(clamp(sun.y,-1.0,1.0));
    float mu = clamp(dot(ray,sun),-1.0,1.0);
    float hz = length(ray.xz)*length(sun.xz);
    // Azimuth is undefined at either pole. Fade the directional term
    // over a small angular neighbourhood instead of amplifying noise.
    float azimuth = clamp(dot(ray.xz,sun.xz)/max(hz,0.0001),-1.0,1.0)
        * smoothstep(0.0,0.035,hz);
    float above = max(elev+dip,0.0);
    float limb = exp(-above/0.075);
    float localSun = sunAlt+dip*azimuth*limb;
    float nightGate = smoothstep(-0.50,-0.35,sunAlt);
    float lit = smoothstep(-0.25,0.10,localSun)*nightGate;
    float dusk = 1.0-smoothstep(0.03,0.43,sunAlt);
    // Broad Rayleigh-like lobe, narrower aerosol forward lobe, and weak
    // antisolar rose band (an artistic absorption-inspired tint).
    float rayleigh = 0.75*(1.0+mu*mu);
    float forward = pow(0.5+0.5*mu,5.0);
    float aerosol = exp(-above/0.038);
    float aerosolLit = smoothstep(-0.12,0.04,localSun)*nightGate;
    float upperLit = smoothstep(-0.30,-0.04,localSun+0.06)*nightGate;
    float roseHeight = (above-0.055)/0.05;
    float rose = exp(-roseHeight*roseHeight);
    float anti = 0.5-0.5*azimuth;
    float twilightWindow = smoothstep(-0.28,-0.12,sunAlt)*(1.0-smoothstep(-0.04,0.14,sunAlt));
    vec3 dark = vec3(0.004,0.007,0.016)+vec3(0.025,0.051,0.12)*lit;
    vec3 cool = vec3(0.12,0.24,0.43)*upperLit*scatter*rayleigh;
    vec3 warm = vec3(0.81,0.30,0.085)*aerosolLit*dusk*aerosol*(0.08+0.92*forward);
    vec3 roseLight = vec3(0.18,0.075,0.14)*rose*anti*twilightWindow*upperLit*scatter;
    vec3 twilightColour = clamp(dark+cool+warm+roseLight,0.0,1.0);
    vec3 under = mix(vec3(0.009,0.013,0.027),vec3(0.19,0.23,0.30),lit)
        + vec3(0.19,0.065,0.02)*aerosolLit*dusk*forward;
    twilightColour = mix(under,twilightColour,smoothstep(-joinWidth,0.0,elev+dip));
    vec3 c = mix(twilightColour,noon,day);
    // Rain desaturates rather than exposing the original flat sky boundary.
    float grey = dot(c,vec3(0.2126,0.7152,0.0722));
    return mix(vec3(grey)*vec3(0.85,0.92,1.0),c,mix(0.28,1.0,dry));
}

// Analytic, unclassified far surface behind the real terrain. Intersect
// the same shifted parabola as far_mesh.vsh; no world generation or fake
// biome/coastline data. The normalized root avoids large squared distances.
float outerSurfaceWeight(float h, float dip, float elev, float curve, float start) {
    if (curve <= 0.0 || h <= 8000.0 || elev >= -dip) return 0.0;
    float slope = -sin(elev) / max(cos(elev), 0.0001);
    if (slope <= 0.0) return 0.0;
    float invR = 2.0 * curve;
    float local = h * invR;
    float offset = max(start, 0.0) * invR;
    float incidence;
    if (local <= slope * offset) {
        incidence = slope / sqrt(1.0 + slope*slope);
    } else {
        float c = 2.0 * (local - slope * offset);
        float disc = slope*slope - c;
        if (disc < 0.0) return 0.0;
        float root = sqrt(max(0.0, disc));
        float hit = c / max(slope + root, 1e-8);
        incidence = root / (sqrt(1.0+slope*slope)*sqrt(1.0+hit*hit));
    }
    return smoothstep(8000.0, 18000.0, h)
        * smoothstep(0.0, 0.028, -elev-dip)
        * smoothstep(0.0, 0.22, incidence);
}
vec3 outerSurfaceColour(vec3 base, vec3 fog, float h, float dip, float elev, float curve, float start) {
    float w = outerSurfaceWeight(h, dip, elev, curve, start);
    // Deliberately low-information, weather-relative neutral blue-grey.
    // Actual land/water is only supplied by the real mesh and DH.
    return mix(base, fog * vec3(0.52, 0.63, 0.72), w);
}

float outerCloudHit(vec3 ray, float h, float curve, float start) {
    float horizontal = length(ray.xz);
    if (h <= 0.0 || curve <= 0.0 || ray.y >= -0.000001) return -1.0;
    // At nadir the valid surface distance is zero, not a missing hit.
    if(horizontal<=0.000001) return h*horizontal/max(-ray.y,0.000001);
    float slope = -ray.y / horizontal;
    float offset = max(start, 0.0);
    if (h <= slope * offset) return h / slope;
    float invR = 2.0 * curve;
    float c = 2.0 * (h - slope * offset) * invR;
    float disc = slope*slope - c;
    if (disc < 0.0) return -1.0;
    return offset + (c / max(slope + sqrt(max(0.0, disc)), 1e-8)) / invR;
}
uniform vec3 PlanetGeo;
// Visual-only, world-anchored macro continents. Never loaded chunks,
// never collision, no terrain requests. Million-block coordinates keep
// the hash stable near and beyond the vanilla world border.
float planetHash(vec2 cell) {
    uvec2 k=uvec2(mod(cell,128.0));
    uint v=k.x*1664525u+k.y*1013904223u+2246822519u;
    v^=v>>16u; v*=2246822519u; v^=v>>13u;
    v*=3266489917u; v^=v>>16u;
    return float(v&16777215u)/16777216.0;
}
float planetNoise(vec2 p) {
    vec2 i=floor(p),f=fract(p);
    f=f*f*(3.0-2.0*f);
    return mix(mix(planetHash(i),planetHash(i+vec2(1,0)),f.x),
        mix(planetHash(i+vec2(0,1)),planetHash(i+vec2(1,1)),f.x),f.y);
}
float planetIllumination(float sunY) {
    return mix(0.14,1.0,smoothstep(-0.22,0.25,sunY));
}
vec3 planetSurface(vec3 base,vec3 fog,vec3 ray,vec3 sun,float h,float dip,float elev,float curve,float start) {
    if(PlanetGeo.z<=0.0) return outerSurfaceColour(base,fog,h,dip,elev,curve,start);
    if(h<=8000.0||curve<=0.0||elev>=-dip) return base;
    float distance=outerCloudHit(ray,h,curve,start);
    if(!(distance>=0.0)) return base;
    float horizontal=length(ray.xz);
    vec2 p=PlanetGeo.xy+ray.xz/max(horizontal,0.000001)*(distance*0.000001);
    // Local, world-anchored coastal adjustment: move the nearby
    // continent away from the origin without moving distant continents
    // or making terrain follow the camera. No effect on real data.
    p*=mix(0.80,1.0,smoothstep(0.42,0.95,length(p)));
    // Supercontinents remain, but regional land/sea can appear much closer.
    float broad=planetNoise(p*0.625+vec2(17.3,8.1));
    float region=planetNoise(p*4.1667+vec2(5.2,19.6));
    float coast=planetNoise(p*15.3846+vec2(41.1,11.7));
    float detail=planetNoise(p*80.0+vec2(12.6,53.7));
    float field=0.48*broad+0.42*region+0.10*coast;
    float land=smoothstep(0.49,0.53,field);
    float shelf=smoothstep(0.37,0.49,field)*(1.0-land);
    // Match the blue/teal family of the observed far-mesh ocean.
    float waterDetail=smoothstep(0.28,0.73,detail*0.65+coast*0.35);
    vec3 ocean=mix(vec3(0.12,0.20,0.40),vec3(0.15,0.36,0.43),clamp(0.68*shelf+0.45*waterDetail,0.0,1.0));
    float dryland=smoothstep(0.52,0.78,region);
    vec3 ground=mix(vec3(0.17,0.28,0.18),vec3(0.32,0.29,0.20),dryland);
    ground*=mix(0.82,1.15,detail);
    vec3 material=mix(ocean,ground,land)*planetIllumination(sun.y);
    // Slope of the same shifted parabola at the near ray intersection.
    // Grazing rays lose surface contrast continuously into the sky itself,
    // rather than to a separate opaque blue/grey ring.
    float slope=-ray.y/max(horizontal,0.000001);
    float groundSlope=2.0*curve*max(distance-max(start,0.0),0.0);
    float incidence=max(0.0,slope-groundSlope)/(sqrt(1.0+slope*slope)*sqrt(1.0+groundSlope*groundSlope));
    float transmission=exp(-0.045/max(0.005,incidence));
    float w=smoothstep(8000.0,18000.0,h)*smoothstep(0.0,0.012,-elev-dip);
    return mix(base,mix(base,material,transmission),w);
}

vec3 outerCloudColour(vec3 base, vec3 fog, vec3 ray, float curve, float start, vec4 params, vec3 light) {
    // params: world-space drift XZ, camera above cloud, existing cloud reach.
    if (params.w <= 0.0 || params.z <= 8000.0 || curve <= 0.0) return base;
    float distance = outerCloudHit(ray, params.z, curve, start);
    // Analytic coverage only; no new geometry or chunk requests.
    float tangent = sqrt(start*start + params.z/curve);
    float cap = min(tangent, 1000000.0);
    if (distance < 0.76*params.w || distance >= cap) return base;
    // Allow the overlap even when the cloud horizon lies inside mesh reach.
    if (cap <= 0.76*params.w) return base;
    float edge=distance/params.w;
    float w = (1.0-(1.0-smoothstep(0.85,1.0,edge))*(1.0-smoothstep(0.76,0.99,edge)))
        * (1.0-smoothstep(0.78,0.99,distance/max(cap,1.0)))
        * smoothstep(8000.0,18000.0,params.z);
    if (w <= 0.0) return base;
    vec2 where = params.xy + normalize(ray.xz)*distance;
    float cover = cloudCover(where, 1.0);
    // Coarse, distant cloud banks: no extra fine noise or high-contrast
    // white sheet at grazing angles. Fade into the same weather colour.
    float slant = max(0.06, params.z / length(vec2(distance,params.z)));
    float transmittance = exp(-0.12/slant);
    vec3 top = light * mix(0.78,1.07,smoothstep(0.12,0.88,cover));
    return mix(base, mix(fog,top,transmittance), 0.765*cover*w);
}

uniform sampler2D MacroMap;
uniform vec4 MacroMapParams;
uniform float MacroSea;
// Sparse macro geography. The map encodes observed heights and water
// coverage, not block colours.
vec4 macroAt(vec2 direction,float distance) {
    vec2 at=(MacroMapParams.xy+direction*distance)*MacroMapParams.z;
    if(any(lessThanEqual(at,vec2(0.0)))||any(greaterThanEqual(at,vec2(1.0)))) return vec4(0.0);
    return textureLod(MacroMap,at,0.0);
}
float macroHeight(vec4 p) {
    return 166.0*(p.r+167.0*p.g)/max(p.a,0.001)-4096.0;
}
vec3 macroSurface(vec3 base,vec3 fog,vec3 ray,vec3 sun,float h,float dip,float curve,float start) {
    if (MacroMapParams.z<=0.0 || curve<=0.0 || h<=8000.0) return base;
    float elev=asin(clamp(ray.y,-1.0,1.0));
    if (elev>=-dip) return base;
    float distance=outerCloudHit(ray,h,curve,start);
    if (distance<=MacroMapParams.w || distance>=800000.0) return base;
    vec2 direction=ray.xz/max(length(ray.xz),0.000001);
    vec4 macroSample=macroAt(direction,distance);
    if(macroSample.a<=0.05) return base;
    // One bounded height-aware correction. Require the refined point to
    // have coverage and compatible class/height, not invented silhouettes.
    float ground=macroHeight(macroSample)-MacroSea;
    float corrected=outerCloudHit(ray,h-ground,curve,start);
    if(corrected<=MacroMapParams.w || corrected>=800000.0 || abs(corrected-distance)>32000.0) return base;
    vec4 refined=macroAt(direction,corrected);
    if(refined.a<=0.05) return base;
    float water=clamp(macroSample.b/macroSample.a,0.0,1.0);
    float refinedWater=clamp(refined.b/refined.a,0.0,1.0);
    float agreement=(1.0-smoothstep(0.15,0.45,abs(water-refinedWater)))
        *(1.0-smoothstep(128.0,512.0,abs(macroHeight(macroSample)-macroHeight(refined))));
    float fade=smoothstep(MacroMapParams.w,MacroMapParams.w+32000.0,min(distance,corrected))
        *(1.0-smoothstep(720000.0,800000.0,max(distance,corrected)))
        *outerSurfaceWeight(h,dip,elev,curve,start)*agreement;
    float day=planetIllumination(sun.y);
    float relief=smoothstep(200.0,1800.0,ground);
    vec3 land=mix(vec3(0.32,0.40,0.26),vec3(0.49,0.46,0.40),relief);
    vec3 material=mix(land,vec3(0.14,0.33,0.49),refinedWater)*day;
    float trans=exp(-0.22*corrected/max(h,1.0));
    vec3 target=mix(fog*vec3(0.52,0.63,0.72),material,trans);
    return mix(base,target,clamp(min(macroSample.a,refined.a)*fade,0.0,1.0));
}

// Match direct-sky and after-pack invalid-vector fallbacks.
vec3 meshAirSun() {
    float len2 = dot(FarAirSun,FarAirSun);
    return len2 > 1e-12 ? FarAirSun*inversesqrt(len2) : vec3(0.0,-1.0,0.0);
}
// Shared by direct water and the private pack-water render.
float waterHalfSpec(vec3 n, vec3 lightDir, vec3 viewDir) {
    vec3 halfRay = lightDir + viewDir;
    float halfLen2 = dot(halfRay,halfRay);
    return clamp(dot(n,halfRay)*inversesqrt(max(halfLen2,1e-8)),0.0,1.0);
}
vec3 edgeSky(vec3 fog) {
    if (FarSkyParams.y <= 0.0) return fog;
    float h = max(0.0, FarHazeH.x);
    float elev = asin(clamp(dot(normalize(viewPos), normalize(upV)), -1.0, 1.0));
    float dry = FarSkyParams.z;
    vec3 sun = meshAirSun();
    vec3 viewRay = normalize(viewPos);
    vec3 east = normalize(mat3(ModelViewMat)*vec3(1.0,0.0,0.0));
    vec3 south = normalize(mat3(ModelViewMat)*vec3(0.0,0.0,1.0));
    vec3 ray = vec3(dot(viewRay,east),dot(viewRay,normalize(upV)),dot(viewRay,south));
    vec3 c = atmosphereColour(h,FarSkyParams.x,elev,fog,ray,sun,dry);
    vec3 surfaceFog = mix(c,fog,smoothstep(0.12,0.50,sun.y));
    c = planetSurface(c,surfaceFog,ray,sun,h,FarSkyParams.x,elev,FarCurve,FarCurveFrom);
    c = macroSurface(c,surfaceFog,ray,sun,h,FarSkyParams.x,FarCurve,FarCurveFrom);
    c = outerCloudColour(c, surfaceFog, ray, FarCurve, FarCurveFrom, OuterCloud, OuterCloudLight);
    return mix(fog,c,FarSkyParams.y * atmosphereOpacity(elev,FarSkyParams.x,sun.y));
}
// Two independent toroidal height cascades. Absolute cell tags reject wrapped/stale texels;
// unknown samples cannot cast a shadow. Height-only occlusion is deliberately bounded and approximate.
bool objectOccluder(vec2 relative, out float height, out float bias) {
    ivec2 nearCell = FarDhCoverageCameraCell * 8 + ivec2(floor((relative + FarDhCoverageCameraFraction) / 2.0));
    ivec2 nearAt = ((nearCell % 256) + 256) % 256;
    ivec4 nearSample = texelFetch(FarObjectShadow, ivec2(nearAt.x, nearAt.y + 512), 0);
    if (nearSample.w != 0 && all(equal(nearSample.yz, nearCell))) {
        height = float(nearSample.x); bias = 1.25; return true;
    }
    ivec2 farCell = FarDhCoverageCameraCell * 2 + ivec2(floor((relative + FarDhCoverageCameraFraction) / 8.0));
    ivec2 farAt = ((farCell % 512) + 512) % 512;
    ivec4 farSample = texelFetch(FarObjectShadow, farAt, 0);
    height = float(farSample.x); bias = 3.0;
    return farSample.w != 0 && all(equal(farSample.yz, farCell));
}
float objectSunVisibility() {
    if (FarObjectShadowReady < 0.5 || objectLight.y < 0.5) return 1.0;
    vec3 sun = meshAirSun();
    if (sun.y <= 0.015) return 1.0;
    // Fixed 24 taps, at most 592 blocks. Geometry moves neither with weather nor with its stored light level.
    for (int i = 0; i < 24; i++) {
        float d = i < 8 ? float(i + 1) * 2.0 : i < 16 ? 16.0 + float(i - 7) * 8.0 : 80.0 + float(i - 15) * 64.0;
        float height, bias;
        if (objectOccluder(relXZ + sun.xz * d, height, bias) && height > objectWorldY + sun.y * d + bias) return 0.0;
    }
    return 1.0;
}
vec3 objectBlockLight() {
    return vec3(1.0, 0.78, 0.53) * skyLightOf(objectLight.x) * (objectLight.x > 0.5 ? 1.0 : 0.0);
}
vec3 objectWorldLight(float shadow, bool water) {
    ivec2 sampleAt = ivec2(clamp(floor(objectLight + 0.5), 0.0, 15.0));
    vec3 fullLight, blockLight;
    if (FarObjectLighting > 0.5) {
        fullLight = texelFetch(FarObjectLightmap, sampleAt, 0).rgb;
        blockLight = texelFetch(FarObjectLightmap, ivec2(sampleAt.x, 0), 0).rgb;
    } else {
        blockLight = max(vec3(0.03), objectBlockLight());
        fullLight = max(blockLight, FarWaterLight * skyLightOf(objectLight.y));
    }
    // Vanilla's per-axis diffuse factors keep adjacent real/far walls and roof tops in the same tonal family.
    float face = water ? 0.93 : objectNormal.y > 0.5 ? 1.0 : objectNormal.y < -0.5 ? 0.5 : abs(objectNormal.x) > 0.5 ? 0.6 : 0.8;
    float sunlight = smoothstep(0.015, 0.18, meshAirSun().y) * clamp(FarSkyParams.z, 0.0, 1.0);
    float visibility = 1.0 - 0.58 * (1.0 - shadow) * sunlight;
    return mix(blockLight, fullLight, visibility) * face;
}
void main() {
    vec3 polishFootprint = FarPolish.x > 0.5 && FarObject < 0.5 ? fwidth(vec3(relXZ, objectWorldY)) : vec3(0.0);
    if (FarDhCoverageLevels < 0) discard;
    // Mixed parts are submitted in both passes. Reject the other surface
    // before reading any coverage headers or per-level ownership texels.
    bool water = vertexColor.a < 0.5;
    bool upgraded = FarSurface.x > 0.5;
    if (FarPass > 0.5 && (FarPass < 1.5) == water) discard;
    // Leave a chunk at the edge of the loaded square. Flight backfill
    // disables only this estimate, never the exact ownership tests below.
    if (FarPass > 0.5 && FarVanillaSquare.w > 0.5 && FarVanillaSquare.x > 24.0) {
        vec2 q = abs(relXZ - FarVanillaSquare.yz);
        if (max(q.x, q.y) < FarVanillaSquare.x - 16.0) discard;
    }
    bool proxy = FarObject > 2.5;
    bool observed = FarObject > 0.5 && !proxy;
    bool emissive = observed && texCoord0.x > 0.5;
    // Keep the large world origin integer; only the small camera-relative remainder is floating point.
    vec2 ownershipXZ = observed ? relXZ - objectNormal.xz * 0.01 : relXZ;
    ivec2 worldCell = FarDhCoverageCameraCell + ivec2(floor((ownershipXZ + FarDhCoverageCameraFraction) / 16.0));
    if (observed && FarObject > 1.5) {
        int cellIndex = (worldCell.x & 3) * 4 + (worldCell.y & 3);
        if ((FarPreviewMask & (1 << cellIndex)) == 0) discard;
    }
    bool coarseSource = false;
    for (int level = 0; level < FarDhCoverageLevels && level < 27; level++) {
        ivec4 h = texelFetch(FarDhCoverage, ivec2(level, 0), 0);
        ivec2 size = texelFetch(FarDhCoverage, ivec2(level, 1), 0).xy;
        ivec2 delta = worldCell - h.xy;
        if (any(lessThan(delta, ivec2(0)))) continue;
        ivec2 at = delta >> h.z;
        if (all(lessThan(at, size))) {
            ivec4 owners = texelFetch(FarDhCoverage, ivec2(at.x, at.y + h.w), 0);
            if (owners.y != 0) discard;
            // A DH submission is not proof that the top of every column was
            // drawn. In mode 2, depth already protects top faces and nearer
            // geometry. Allow only bare terrain to close the remaining gaps.
            bool packSurface = FarMode > 1.5 && FarObject < 0.5;
            if (!packSurface && owners.x != 0 && FarDhOwnershipRadius > 0.0
                    && dot(relXZ + FarDhLag, relXZ + FarDhLag) < (FarDhOwnershipRadius + 40.0) * (FarDhOwnershipRadius + 40.0)) {
                // The atlas records submitted rectangles, not covered pixels.
                // Test the matching depth texel even beyond the vanilla overlap.
                if (proxy || FarPass < 0.5 || FarDh.y < 0.5) discard;
                ivec2 depthSize = textureSize(DhDepth, 0);
                ivec2 pixel = clamp(ivec2(gl_FragCoord.xy * FarDh.zw * vec2(depthSize)), ivec2(0), depthSize - 1);
                if (texelFetch(DhDepth, pixel, 0).r < 1.0) discard;
            }
            coarseSource = coarseSource || owners.w == 1;
            if (observed && FarObjectLod > 0.5 && (owners.w & 2) != 0) discard;
            if (!observed && (owners.z != 0 || owners.w != 0)) {
                // A blocky observation ends at its true Y. Cutting the smooth
                // approximation at exactly that XZ leaves sky between the two
                // projected edges. Underlap the outer lip only, never an
                // interior chunk boundary, water, proxy or a vanilla/DH owner.
                if (proxy || water || FarPass < 0.5 || FarMode > 0.5) discard;
                vec2 reach = relXZ * (2.0 / max(length(relXZ), 1.0));
                ivec2 outerCell = FarDhCoverageCameraCell +
                        ivec2(floor((ownershipXZ + reach + FarDhCoverageCameraFraction) / 16.0));
                ivec2 outerDelta = outerCell - h.xy;
                if (all(greaterThanEqual(outerDelta, ivec2(0)))) {
                    ivec2 nextAt = outerDelta >> h.z;
                    if (all(equal(nextAt, at))) discard;
                    if (all(lessThan(nextAt, size))) {
                        ivec4 nextOwner = texelFetch(FarDhCoverage, ivec2(nextAt.x, nextAt.y + h.w), 0);
                        if (nextOwner.z != 0 || nextOwner.w != 0) discard;
                    }
                }
            }
            if (observed && FarObjectLod > 0.5 && owners.z != 0) discard;
        }
    }
    if (observed && FarObjectLod > 0.5 && !coarseSource) discard;
    // If the vanilla lookup is unavailable, keep only its finite near region out
    // of the approximation. A failed near lookup must not hide the whole far mesh.
    vec2 nearLocal = ownershipXZ - FarNearOrigin.xy;
    if (FarNearOrigin.z < 0.0 && all(greaterThanEqual(nearLocal, vec2(0.0)))
            && all(lessThan(nearLocal, vec2(-FarNearOrigin.z)))) discard;
    vec2 cell = nearLocal * (1.0 / 16.0);
    if (FarNearOrigin.z > 0.5 && all(greaterThanEqual(cell, vec2(0.0))) && all(lessThan(cell, vec2(32.0)))) {
        ivec2 c = ivec2(cell);
        ivec4 bits = c.y < 16
            ? (c.y < 8 ? (c.y < 4 ? FarNear0 : FarNear1) : (c.y < 12 ? FarNear2 : FarNear3))
            : (c.y < 24 ? (c.y < 20 ? FarNear4 : FarNear5) : (c.y < 28 ? FarNear6 : FarNear7));
        if (((uint(bits[c.y & 3]) >> uint(c.x)) & 1u) != 0u) discard;
    }
    if (FarDh.x > 0.5) {
        // the cover pass: kept only over what lies farther than our surface, where it should not show: vanilla's loaded
        // square's edge walls (only from outside the square: inside it vanilla's own ground is the truth), and DH's sections
        float ours = -viewPos.z;
        float vd = texture(McDepth, gl_FragCoord.xy / vec2(textureSize(McDepth, 0))).r;
        bool cover = false;
        if (vd < 1.0) {
            vec2 q = abs(relXZ - FarVanillaSquare.yz);
            if (FarVanillaSquare.x > 0.0 && max(q.x, q.y) > FarVanillaSquare.x) {
                float vn = FarVanillaPlanes.x, vf = FarVanillaPlanes.y;
                float vDist = vn * vf / max(vf * (1.0 - vd) + vn * vd, 1e-8);
                cover = vDist > ours * (1.0 + FarDh.w);
            }
        } else if (FarDh.y > 0.0) {
            float d = texture(DhDepth, gl_FragCoord.xy / vec2(textureSize(DhDepth, 0))).r;
            if (d < 1.0) {
                float n = FarDh.y, f = FarDh.z;
                cover = n * f / max(f * (1.0 - d) + n * d, 1e-8) > ours * (1.0 + FarDh.w);
            }
        }
        if (!cover) discard;
    }
    if (proxy) {
        // This path has already yielded to the same live, DH, near, roof and object owners as terrain.
        float d = length(relXZ);
        float terminalFade = 1.0 - smoothstep(FarFog.x, max(FarFog.x + 1.0, FarFog.y), vertexDistance);
        float transmission = exp(-d / mix(7700.0, 5200.0, FarPlan.w)) * terminalFade;
        bool detailed = FarPolish.x > 0.5 && FarMode < 0.5;
        float height = objectWorldY - FarPolish.y;
        if (detailed) transmission = polishedTransmission(d, height) * terminalFade;
        if (FarObject > 3.5 && FarObject < 4.5) {
            float r2 = dot(texCoord0, texCoord0);
            float halo = max(0.0, 1.0 - r2);
            float pulse = halo * halo * (0.84 - 0.18 * FarPlan.w);
            float energy = FarPlan.x * pulse * mix(transmission, sqrt(transmission), 0.62);
            if (detailed) energy *= 0.76;
            if (energy <= 0.001) discard;
            fragColor = vec4(vertexColor.rgb * energy, 0.0);
        } else {
            float face = objectNormal.y > 0.5 ? 0.97 : 0.65 + 0.15 * abs(objectNormal.z);
            if (FarObject > 4.5) face = 0.71 + 0.26 * objectNormal.y + 0.075 * objectNormal.x;
            vec3 illumination = FarWaterLight;
            if (FarMode > 0.5) {
                vec3 sky = texture(Sampler2, vec2(0.5)).rgb;
                illumination = max(sky * Ambient, AmbientFloor * dot(sky, LUMA)) + SunColour * max(dot(normalize(normalV), SunDir), 0.0);
            }
            vec3 haze = FarArt > 0.5 ? FarHazeColor : FarFogColor.rgb;
            vec3 albedo = vertexColor.rgb * illumination * face;
            if (detailed) {
                if (FarObject > 4.5 && d < 3500.0) {
                    // A stable leafy rim breaks the repeated hexagon without a foliage texture.
                    float nearWeight = 1.0 - smoothstep(1500.0, 3500.0, d);
                    float leaves = cloudPeriodic((relXZ + FarSurface.yz) / 4.0, 16384.0);
                    float edge = smoothstep(0.25, 0.84, dot(texCoord0, texCoord0));
                    if (edge * (1.0 - leaves) * nearWeight > 0.50) discard;
                    albedo *= 1.0 + (leaves - 0.5) * 0.46 * nearWeight;
                } else if (FarObject < 3.5 && texCoord0.x >= 0.0 && objectNormal.y > 0.5) {
                    // Roof ridges use the existing quad's axis, no extra instances.
                    float eave = max(abs(texCoord0.x - 0.5), abs(texCoord0.y - 0.5));
                    float pitch = smoothstep(0.38, 0.62, texCoord0.x);
                    albedo *= 1.0 + (0.13 - 0.23 * pitch - 0.12 * smoothstep(0.38, 0.50, eave))
                            * (1.0 - smoothstep(1800.0, 3900.0, d));
                }
                haze = polishedHaze(haze);
                if (FarAtmosphere.x > 0.5) {
                    float day = atmosphereDay();
                    if (FarObject > 4.5) {
                        float top = smoothstep(0.24, 0.84, objectNormal.y);
                        float faceSun = atmosphereSun() * (0.42 + 0.58 * top);
                        vec3 leaves = mix(vec3(0.84, 0.94, 0.96), vec3(1.045, 1.092, 0.95), top);
                        albedo *= mix(vec3(1.0), leaves * sunTint(faceSun), day);
                    }
                    albedo *= skyShade(day);
                    haze = directionalHaze(haze, day);
                }
                albedo *= polishedShadow(relXZ, height);
                albedo = mix(albedo, vec3(dot(albedo, LUMA)), pow(1.0 - transmission, FarHaze.y));
            }
            fragColor = vec4(mix(haze, albedo, transmission), 1.0);
        }
        return;
    }

    float band = observed ? 0.0 : water ? vertexColor.a * 2.0 : (vertexColor.a - 0.5) * 2.0;
    // (seamless LOD 3: a tile just come shows the coarser look first, over into its own)
    if (!observed) band = max(band, 1.0 - fadeV);
    // ground or water is the shape's alone (Fable 11-23): the ground its ground colour (the sea bed under water), the water's
    // face its water colour; no colour decides the shore
    vec4 texel = observed ? vec4(vertexColor.rgb, 0.93)
        : water ? texture(Sampler1, texCoord0) : texture(Sampler0, texCoord0);
    // (WATER-0, FM-WATER plan, default off: where does the mesh's water show? /radar_farmesh waterdiag n: 1 the mesh's water face
    // magenta (seen straight, or through vanilla's half clear water: doubled water colour); 2 the mesh's water face left out;
    // 3 the mesh's water face black (what a dark sea bed under vanilla's water would give); 4 the mesh's ground under its water
    // (the sea bed) cyan; 5 that sea bed left out; 6 the owner view's own part: the mesh's water blue, its sea bed cyan (the
    // composite session's overlay, /radar_farmesh composite owner true, colours vanilla's and DH's))
    if (FarWaterDiag > 0.5) {
        if (water) {
            if (FarWaterDiag < 1.5) { fragColor = vec4(1.0, 0.0, 1.0, 1.0); return; }
            if (FarWaterDiag < 2.5) discard;
            if (FarWaterDiag < 3.5) { fragColor = vec4(0.0, 0.0, 0.0, 1.0); return; }
            // (6, owner view with /radar_farmesh composite owner: the mesh's own water as drawn, blue)
            if (FarWaterDiag > 5.5) { fragColor = vec4(0.0, 0.4, 1.0, 1.0); return; }
        } else if (!observed && FarWaterDiag > 3.5 && texture(Sampler1, texCoord0).a < 0.5) {
            // (4 the sea bed cyan; 5 the sea bed left out: the ground where the server called it water, the same texels as 4's)
            // (4, and 6 the owner view: the mesh's sea bed cyan; 5 it left out)
            if (FarWaterDiag < 4.5 || FarWaterDiag > 5.5) { fragColor = vec4(0.0, 1.0, 1.0, 1.0); return; }
            discard;
        }
    }
    // light: red its own (the slope's); green how much the ground's baked hill shade (its texture's alpha) is taken instead
    // (PL-025 §8 ⑦: one kind of light a tier; the near flat tiers their own, the far smooth ones the baked)
    float light = observed ? (water ? 0.93 : 0.72 + 0.23 * max(dot(normalize(normalV), normalize(upV)), 0.0))
        : water ? vertexColor.r : mix(vertexColor.r, texel.a, vertexColor.g);
    // (AO, the stutter/water session's DhGroundMeshBuild 00b69118f: the blue channel the valleys' shade, 1 none, 0.6 at most;
    // a buffer with 0 there (built before) none)
    // (candidate 11-25, AIRC: AO not in this version unless meshArtAo: FarAo 0 none)
    float ao = observed ? (water || emissive || texCoord0.y <= 0.0 ? 1.0 : clamp(texCoord0.y, 0.6, 1.0))
        : water || FarAo < 0.5 || vertexColor.b < 1.0 / 255.0 ? 1.0 : vertexColor.b;
    float objectShadow = observed && !emissive ? objectSunVisibility() : 1.0;
    // (WATER-1, FM-WATER 11-25: the sea bed (ground where the server called it water) lit as vanilla lights a block under
    // water, by sky light 15 - depth over full sky light (its depth in the water texel's alpha, DhGroundMeshColours.depthAlpha,
    // 6 to a block, fractional (smooth, as vanilla's smooth light); nearest so the shore's land 255 is not mixed in; 0 not known,
    // which the client fills from the tile's known depths before: DEPTH_UNKNOWN blocks only as a last fallback). It shows only through
    // vanilla's water where vanilla's own bed is not loaded (the composite's ground pass; WATER-0: else the mesh's own water
    // face showed there, 1.58 times too light); FarWaterLight below as on the water, so night as the water's. Deep: sky light 0,
    // the light map's floor (0.03 of noon's), dark but never black, the same at every depth past 15.)
    float bedLight = 1.0;
    if (!water && !observed) {
        ivec2 waterSize=textureSize(Sampler1,0);
        ivec2 waterPixel=clamp(ivec2(texCoord0*vec2(waterSize)),ivec2(0),waterSize-ivec2(1));
        float wa = texelFetch(Sampler1, waterPixel, 0).a * 255.0;
        if (wa < 127.5) {
            const float DEPTH_UNKNOWN = 3.0;
            float d = wa < 0.5 ? DEPTH_UNKNOWN : wa / 6.0;
            bedLight = skyLightOf(15.0 - d) / skyLightOf(15.0);
        }
    }
    float steep = 0.0, ny = 1.0;
    if (upgraded && !observed && !water) {
        ny = dot(normalize(normalV), normalize(upV));
        steep = 1.0 - smoothstep(0.52, 0.95, ny);
        // Keep the actual depth darkening of the seabed. Ease only baked occlusion.
        float farSlope = smoothstep(950.0, 6500.0, vertexDistance);
        ao = mix(ao, 1.0, 0.38 * steep + 0.27 * farSlope);
    }
    ao *= bedLight;
    vec3 colour = texel.rgb;
    if (band > 0.004) {
        // the band toward the next coarser tier (11-23): over into the average of the 2 x 2 texels a coarser texel covers
        ivec2 size = textureSize(Sampler0, 0);
        ivec2 b = ivec2(floor(texCoord0 * vec2(size) * 0.5)) * 2;
        vec3 avg = water
            ? (texelFetch(Sampler1, (b % size + size) % size, 0).rgb + texelFetch(Sampler1, ((b + ivec2(1, 0)) % size + size) % size, 0).rgb
                + texelFetch(Sampler1, ((b + ivec2(0, 1)) % size + size) % size, 0).rgb + texelFetch(Sampler1, ((b + ivec2(1, 1)) % size + size) % size, 0).rgb) * 0.25
            : (texelFetch(Sampler0, (b % size + size) % size, 0).rgb + texelFetch(Sampler0, ((b + ivec2(1, 0)) % size + size) % size, 0).rgb
                + texelFetch(Sampler0, ((b + ivec2(0, 1)) % size + size) % size, 0).rgb + texelFetch(Sampler0, ((b + ivec2(1, 1)) % size + size) % size, 0).rgb) * 0.25;
        // Even texel pairs sit within the two-texel slot border. Suppress the
        // nearest 2x2 quantisation step on water, without crossing atlas slots.
        colour = mix(colour, avg, upgraded ? band * (water ? 0.12 : 0.45) : band);
    }
    // FarDebug 1 (/radar_farmesh debug 3): ground the server called water, now shown as ground above the sea, in red (bench)
    if (!water && !observed && FarDebug > 0.5 && texture(Sampler1, texCoord0).a < 0.5) colour = vec3(1.0, 0.0, 0.0);
    if (FarMode > 0.5) {
        vec3 sky = texture(Sampler2, vec2(0.5)).rgb;
        vec3 n = normalize(water ? upV : normalV);
        // (the sky's light keeps more of its colour than its grey, and never under AmbientFloor by day: Fable 11-24, sunset
        // was grey-purple, snow brown-grey and grass near black)
        // (Fable 11-24: lit by the picture's own sky: the sky's light its colour times Ambient, never under AmbientFloor times
        // how bright that sky is against noon's (0.7): rain and sunset as dark as the pack's sky, not darker; night dark)
        float skyL = dot(sky, vec3(0.2126, 0.7152, 0.0722));
        vec3 skyLight = max(mix(vec3(skyL), sky, 0.7) * Ambient, AmbientFloor * (skyL / 0.7));
        vec3 illumination=skyLight+SunColour*max(dot(n,SunDir),0.0);
        if (observed) {
            float skyAccess = skyLightOf(objectLight.y);
            illumination = skyLight * skyAccess + SunColour * max(dot(n, SunDir), 0.0) * skyAccess * objectShadow * (objectLight.y > 0.5 ? 1.0 : 0.0) + objectBlockLight();
        }
        float sunY=meshAirSun().y;
        float day=planetIllumination(sunY);
        float tw=FarHighAir*(1.0-smoothstep(0.15,0.25,sunY));
        if(tw>0.0){
            float peak=max(illumination.r,max(illumination.g,illumination.b));
            illumination*=mix(1.0,min(1.0,day/max(peak,0.001)),tw);
        }
        vec3 lit = colour * (emissive ? max(illumination, vec3(1.0)) : illumination) * ao;
        if (water) {
            vec3 v = normalize(-viewPos);
            float fresnel = 0.02 + 0.98 * pow(1.0 - max(dot(v, n), 0.0), 5.0);
            float spec = waterHalfSpec(n,SunDir,v);
            float glint = pow(spec, 400.0)*0.35;
            if (FarHighAir > 0.0) glint = mix(glint, pow(spec, 100.0)*0.12 + pow(spec, 24.0)*0.025, FarHighAir);
            lit = mix(lit, sky, fresnel) + SunColour * glint;
        }
        float fa = clamp((vertexDistance - FarFog.x) / max(1.0, FarFog.y - FarFog.x), 0.0, 1.0);
        // Compositor owns the altitude-aware slant haze; retain only the edge fade.
        if (FarHighAir > 0.0) fa *= 1.0-FarHighAir;
        // FarMode=1 is the private after-pack FBO, not a transparent surface.
        // Alpha is coverage plus material: 0 empty, 0.75 water face, 1 ground.
        // The final compositor still emits opaque alpha. Other paths stay unchanged.
        fragColor = vec4(mix(lit, sky, fa * fa * (3.0 - 2.0 * fa)), water ? 0.75 : 1.0);
        return;
    }
    if (!upgraded && FarArt > 0.5 && FarLight.x > 0.5 && !water && !emissive && !observed) {
        // (near flat tiers: by their own normal; the far smooth ones keep their baked shade's relief, as a share of its flat value)
        vec3 n = normalize(normalV), up = normalize(upV);
        float flatSun = max(dot(up, SunDir), 0.0);
        vec3 lit = FarLight.yzw + SunColour * max(dot(n, SunDir), 0.0);
        vec3 litFlat = FarLight.yzw + SunColour * flatSun;
        vec3 dyn = observed ? lit : mix(lit, litFlat * (texel.a / 0.93), vertexColor.g);
        light = dot(dyn, vec3(0.2126, 0.7152, 0.0722));
        colour *= dyn / max(light, 1e-3);
    }
    // (night 11-24, AIRC: land and water lit as the real chunks are this frame, the light map's texel for full sky light
    // over noon's (FarWaterLight, DhGroundWaterLight; its own fallback the sky's darkness): one value for both, no line at the
    // shore nor at the real chunks)
    vec3 wl = water || FarLandLit > 0.5 ? FarWaterLight / 0.99 : vec3(1.0);
    // (V8, bench sunset 11-24: by the light map alone the ground at dusk was half the approved freeze's. At sunset (FarGlow) back to
    // the freeze's light, by the distance past the loaded square's edge: none at the real chunks (as they are lit), all from 1 km on)
    float edgeW = 1.0;
    if (FarVanillaSquare.x > 0.0) {
        vec2 eq = abs(relXZ - FarVanillaSquare.yz);
        edgeW = smoothstep(0.0, 1024.0, max(eq.x, eq.y) - FarVanillaSquare.x);
    }
    if (upgraded && !observed) {
        // Anchor both modes to the same sky texel as the surface beside us.
        // Do not turn the dark/covered side of a hill into a second night multiplier.
        wl = FarWaterLight / 0.99;
        if (!water) {
            float daylight = smoothstep(-0.10, 0.32, FarSurface.w);
            float direct = daylight * FarSkyParams.z;
            float lum = dot(wl, LUMA);
            float shade = max(light, 0.68);
            light = mix(0.985, shade, 0.28 + direct * 0.72);
            if (FarLight.x > 0.5) {
                vec3 n = normalize(normalV), up = normalize(upV);
                float slopeSun = max(dot(n, SunDir), 0.0) - max(dot(up, SunDir), 0.0);
                light = clamp(light + 0.32 * direct * slopeSun, 0.62, 1.06);
            }
            float twilight = 1.0 - smoothstep(0.02, 0.36, abs(FarSurface.w));
            float wet = 1.0 - FarSkyParams.z;
            wl = mix(wl, vec3(lum) * vec3(0.95, 0.985, 1.05), 0.18 * twilight + 0.20 * wet);
            wl *= 1.0 + 0.105 * (1.0 - daylight) * (1.0 - smoothstep(0.25, 0.65, lum));
            wl *= 1.0 - 0.05 * twilight - 0.035 * wet * daylight;
        }
    } else {
        wl = mix(wl, vec3(1.0), FarGlow * edgeW * (1.0-FarHighAir));
    }
    // One twilight envelope for real terrain and the synthetic planet.
    // Only limit excess illumination; do not brighten already-dark terrain
    // or multiply the same twilight factor twice on dynamically lit land.
    float sunY=meshAirSun().y;
    float day=planetIllumination(sunY);
    float twilightWeight=FarHighAir*(1.0-smoothstep(0.15,0.25,sunY));
    if(twilightWeight>0.0){
        float peak=max(wl.r,max(wl.g,wl.b))*max(light,0.001);
        wl*=mix(1.0,min(1.0,day/max(peak,0.001)),twilightWeight);
    }
    if (observed) { light = 1.0; wl = objectWorldLight(objectShadow, water); }
    if (emissive) { light = 1.0; wl = vec3(1.0); }
    // Feather albedo only. Never dither holes into the sole covering surface.
    if (!water && !observed && !emissive && FarMode < 0.5) {
        float edge = max(FarVanillaSquare.x, FarDhOwnershipRadius);
        float fade = 1.0 - smoothstep(edge, edge + 40.0, length(relXZ + FarDhLag));
        float grass = smoothstep(0.045, 0.17, min(colour.r, colour.g) - colour.b)
                    * smoothstep(-0.02, 0.045, colour.g - colour.r);
        colour *= mix(vec3(1.0), vec3(0.73, 0.82, 0.87), grass * mix(0.55, 1.0, fade));
    }
    vec3 ground = colour * light * ao * wl;
    if (FarArt > 0.5 && FarMode < 0.5) {
        float hc = FarHazeH.x, H = FarHazeH.y, dy = dot(viewPos, normalize(upV));
        // Artistic curvature is a display-space deformation, not real depth
        // in the atmosphere. Below high-air activation, remove the sag from
        // the optical endpoint so the same sea/land does not acquire an
        // abrupt extra fog column just outside DH's flat coverage.
        float physicalHeight = hc + dy;
        float horizontal = length(relXZ);
        // Recover the actual interpolated vertex deformation, rather than
        // recomputing a quadratic inside a coarse triangle.
        float sag = max(curveSagV, 0.0);
        physicalHeight += sag;
        float lowDy = dy + sag * (1.0 - FarHighAir);
        float opticalDistance = sag > 0.0 && FarHighAir < 1.0
            ? length(vec2(horizontal, lowDy)) : vertexDistance;
        float T = layerTransmission(opticalDistance, hc + lowDy);
        // Keep the opaque depth and the same texture reads. Near mist particles
        // hand over at the terrain boundary and peaks project above the veil.
        if (FarValley > 0.001 && !emissive) {
            float rise = 1.0 - smoothstep(9.0, 62.0, physicalHeight);
            float distanceWeight = smoothstep(96.0, 430.0, horizontal) * (1.0 - smoothstep(4000.0, 8200.0, horizontal));
            T *= 1.0 - (water ? 0.24 : 0.40) * FarValley * rise * distanceWeight;
        }
        if (FarHighAir > 0.0) {
            // An actual land surface is not hundreds of km underground
            // just because the display geometry was curved downward.
            float endH = max(physicalHeight, -50.0);
            float delta = hc - endH;
            float opticalK = abs(delta) < 1.0 ? exp(-hc / H)
                : H * (exp(-endH / H) - exp(-hc / H)) / delta;
            float opticalD = length(vec2(horizontal, delta));
            float correctedT = exp(-opticalD * opticalK / FarHaze.x);
            // Match the pack's sea-level slant convention; high islands
            // retain the corrected exponential model where it is clearer.
            float slant = max(0.055, hc / max(length(vec2(horizontal, hc)), 1.0));
            float columnT = exp(-0.20 / slant);
            T = mix(T, max(correctedT, columnT), FarHighAir);
        }
        // (water 11-24, user: no line at the real chunks, which show vanilla's water with no air over it a few hundred blocks
        // off: on water the air comes in smoothly, none there, all of it from 1 - T = 0.4 (some 3.5 km low down) on)
        float airW = smoothstep(0.02, 0.4, 1.0 - T);
        if (water) T = mix(1.0, T, airW);
        bool polishSurface = upgraded && FarPolish.x > 0.5;
        const vec3 SAND = vec3(0.671, 0.620, 0.498);
        // (softer colour edges far off: a few taps about the texel, wider the farther, Fable's d)
        float blur = 1.0 - T;
        if (upgraded) {
            blur *= SOFT_STRENGTH * smoothstep(SOFT_START, SOFT_FULL, horizontal);
            if (!water && !observed) {
                float value = dot(colour, LUMA);
                float pale = smoothstep(0.61, 0.87, value) * (1.0 - smoothstep(0.06, 0.21, abs(colour.b - colour.r)));
                blur *= 1.0 - 0.80 * max(steep, pale);
                float stone = steep * (1.0 - pale);
                // Retain the pigment of terracotta, crystal and red sandstone on cliffs.
                float bleach = FarAtmosphere.x > 0.5 && bedLight >= 0.999 ? 0.16 : 0.46;
                colour = mix(colour, vec3(value) * vec3(0.96, 0.97, 1.01), stone * bleach);
                colour = clamp(colour + (value - 0.58) * ROCK_CONTRAST * max(steep, pale), 0.0, 1.0);
                float vegetation = smoothstep(0.005, 0.085, colour.g - colour.b)
                    * (1.0 - smoothstep(0.02, 0.095, colour.r - colour.g));
                float fieldWeight = vegetation * (1.0 - steep) * smoothstep(500.0, 1150.0, horizontal)
                    * (1.0 - smoothstep(5250.0, 7450.0, horizontal)) * (1.0 - FarHighAir);
                if (polishSurface) {
                    // Exclude submerged land and the sand palette before varying hue.
                    fieldWeight *= step(0.999, bedLight) * smoothstep(0.08, 0.16, distance(colour, SAND));
                    if (fieldWeight > 0.005)
                        colour = polishedFields(colour, relXZ + FarSurface.yz, fieldWeight, polishFootprint);
                    if (FarAtmosphere.x > 0.5 && bedLight >= 0.999) {
                        float day = atmosphereDay();
                        float weight = day * smoothstep(110.0, 590.0, horizontal);
                        float green = vegetation * (1.0 - steep) * smoothstep(0.006, 0.08, colour.g - colour.r);
                        vec3 lit = mix(colour, vec3(dot(colour, LUMA)), -0.13 * green);
                        lit *= sunTint(atmosphereSun()) * (1.0 + green * vec3(0.015, 0.042, 0.0));
                        colour = max(vec3(0.0), mix(colour, lit, weight));
                        ao *= mix(1.0, rockRelief(ny, polishFootprint), weight) * skyShade(day);
                    }
                } else if (fieldWeight > 0.005) colour = fields(colour, relXZ + FarSurface.yz, fieldWeight);
            }
        }
        vec2 px = clamp(1.0 - T, 0.0, 1.0) / vec2(textureSize(Sampler0, 0));
        vec3 soft = observed || blur < 0.001 ? colour : water
            ? (texture(Sampler1, texCoord0 + vec2(px.x, 0.0)).rgb + texture(Sampler1, texCoord0 - vec2(px.x, 0.0)).rgb + texture(Sampler1, texCoord0 + vec2(0.0, px.y)).rgb + texture(Sampler1, texCoord0 - vec2(0.0, px.y)).rgb) * 0.25
            : (texture(Sampler0, texCoord0 + vec2(px.x, 0.0)).rgb + texture(Sampler0, texCoord0 - vec2(px.x, 0.0)).rgb + texture(Sampler0, texCoord0 + vec2(0.0, px.y)).rgb + texture(Sampler0, texCoord0 - vec2(0.0, px.y)).rgb) * 0.25;
        // (round 6, Fable D: the even sand rim about every island read as a map's outline far off: from T 0.6 on the sand goes
        // over into the land about it, the land texels (Sampler1's alpha 1) not sand 2 texels around (a block's border, DhGroundMeshColours.B); near it is kept)
        // rim is the strength of the *replacement* by nearby non-sand land.
        // Keep all eight existing taps inside the 2-texel atlas border.
        float rim = water || observed ? 0.0 : polishSurface
            ? 0.96 * smoothstep(0.0, 0.20, 0.96 - T)
            : upgraded ? 0.83 * smoothstep(0.0, COAST_RANGE, COAST_T - T) : clamp((0.75 - T) / 0.35, 0.0, 1.0);
        float sandy = rim * (1.0 - smoothstep(0.08, 0.16, distance(colour, SAND)));
        if (sandy > 0.01) {
            vec2 q = (upgraded ? 1.48 : 2.0) / vec2(textureSize(Sampler0, 0));
            vec3 sum = vec3(0.0);
            float wsum = 0.0, waterTaps = 0.0;
            for (int i = 0; i < 8; i++) {
                vec2 at = texCoord0 + vec2(cos(float(i) * 0.785398), sin(float(i) * 0.785398)) * q;
                vec3 c = texture(Sampler0, at).rgb;
                float land = step(0.5, texture(Sampler1, at).a);
                float w = smoothstep(0.08, 0.16, distance(c, SAND)) * land;
                waterTaps += 1.0 - land;
                sum += c * w;
                wsum += w;
            }
            // Wide beaches can have no sampled grass to blend in. Mute
            // only their wet fringe and leave inland sand alone.
            if (polishSurface) colour *= 1.0 - 0.12 * sandy * smoothstep(0.0, 3.0, waterTaps);
            if (wsum > 0.05) colour = mix(colour, sum / wsum, sandy);
        }
        vec3 g = mix(colour, soft, blur) * light * ao * wl;
        float gl = dot(g, vec3(0.2126, 0.7152, 0.0722));
        // (round 2: near rich, far pale: a little more colour near, the desaturation only once the air is thick)
        // (water 11-24: not on water: its texel is vanilla's own colour, matched to the real chunks at the border)
        if (!water) {
            float saturation = upgraded ? mix(0.89, 1.025, smoothstep(-0.12, 0.38, FarSurface.w) * FarSkyParams.z) : 1.0 + 0.15 * T;
            g = mix(vec3(gl), g, saturation);
        }
        g = mix(g, vec3(gl), pow(1.0 - T, FarHaze.y));
        vec3 hazeTarget = polishedHaze(FarHazeColor);
        if (polishSurface && FarAtmosphere.x > 0.5 && !emissive)
            hazeTarget = directionalHaze(hazeTarget, atmosphereDay());
        vec3 airSun = vec3(0.0,-1.0,0.0);
        float twilightMix = 0.0;
        if (FarSkyParams.y > 0.0) {
            airSun = meshAirSun();
            twilightMix = FarSkyParams.y*(1.0-smoothstep(0.12,0.50,airSun.y));
        }
        if (twilightMix > 0.001) {
            vec3 vr = normalize(viewPos);
            vec3 worldRay = vec3(dot(vr,normalize(mat3(ModelViewMat)*vec3(1.0,0.0,0.0))),dot(vr,normalize(upV)),dot(vr,normalize(mat3(ModelViewMat)*vec3(0.0,0.0,1.0))));
            float el = asin(clamp(worldRay.y,-1.0,1.0));
            vec3 twilightHaze = atmosphereColour(FarHazeH.x,FarSkyParams.x,el,FarFogColor.rgb,worldRay,airSun,FarSkyParams.z);
            hazeTarget = mix(hazeTarget,twilightHaze,twilightMix);
        }

        if (water && FarOptics < 0.5) {
            // (candidate 11-25, AIRC: the water's optics (ripples, Fresnel sky, glint) not in this version unless meshWaterOptics:
            // the freeze 777191339's water, the user's approved look: the haze toward grazing angles)
            vec3 v = normalize(-viewPos);
            g = mix(g, hazeTarget, pow(1.0 - max(dot(v, normalize(upV)), 0.0), 8.0));
        } else if (water) {
            vec3 v = normalize(-viewPos);
            // (round 4: by the angle alone, as the sky's reflection is: r2's fading it out near left a dark blue strip under the
            // horizon looking level from low, 43% step; looking down the near sea stays its own blue)
            // (water 11-24, user: no border line: vanilla's water has no sky in it, so the sky comes in with the air, none
            // at the real chunks a few hundred blocks off, all of it from some 3 km on: airW)
            // (water look 11-24, AIRC task 3, "as Distant Horizons' water"): ripples of two sizes (some 9 and 45 blocks) tilt the
            // normal, less and less far off (they average out); the sky at the reflected angle (horizon: the fog's colour, up:
            // FarSkyTop, the vanilla sky's own; none set: the haze) by Fresnel; the sun's (or moon's) glint where it is set
            // (always set now). Everything times airW: none at the real chunks (vanilla's water has none of it), all from some 3 km.
            // Brightness only from this frame's fog and sky: never white in rain or at night.
            vec3 up = normalize(upV), east = normalize(mat3(ModelViewMat) * vec3(1.0, 0.0, 0.0)), south = normalize(mat3(ModelViewMat) * vec3(0.0, 0.0, 1.0));
            float rip = 1.0 - smoothstep(300.0, 3000.0, vertexDistance);
            vec2 q1 = worldXZ / 9.0, q2 = worldXZ / 45.0 + vec2(31.0, 7.0);
            float e1 = 0.2;
            vec2 tilt = vec2(0.0);
            if (rip > 0.0) {
                vec2 d1 = vec2(cloudValue(q1 + vec2(e1, 0.0)) - cloudValue(q1 - vec2(e1, 0.0)), cloudValue(q1 + vec2(0.0, e1)) - cloudValue(q1 - vec2(0.0, e1))) / (2.0 * e1);
                vec2 d2 = vec2(cloudValue(q2 + vec2(e1, 0.0)) - cloudValue(q2 - vec2(e1, 0.0)), cloudValue(q2 + vec2(0.0, e1)) - cloudValue(q2 - vec2(0.0, e1))) / (2.0 * e1);
                tilt = (0.05 * d1 + 0.08 * d2) * rip;
            }
            vec3 n = normalize(up - tilt.x * east - tilt.y * south);
            vec3 r = reflect(-v, n);
            vec3 top = dot(FarSkyTop, FarSkyTop) > 0.0 ? FarSkyTop : FarHazeColor;
            // (AIRC 11-24, V8: no fixed cap on the reflection: it is the frame's own vanilla sky in the reflected direction (the
            // horizon's fog colour, the sky's up high), never brighter than that sky, so dark at night and grey in rain; toward
            // a setting sun as bright as the sky is there. The glint apart: by the sun's height (none under the horizon), the
            // weather (FarCloud.z, 0 in rain) and the light now (weak by moonlight))
            vec3 skyR = mix(FarFogColor.rgb, top, smoothstep(0.0, 0.35, dot(r, up)));
            float tw = twilightMix;
            if (tw > 0.001) {
                vec3 rr = vec3(dot(r,east),dot(r,up),dot(r,south));
                skyR = mix(skyR,atmosphereColour(FarHazeH.x,FarSkyParams.x,asin(clamp(rr.y,-1.0,1.0)),FarFogColor.rgb,rr,airSun,FarSkyParams.z),tw);
            }
            float fresnel = 0.02 + 0.98 * pow(1.0 - max(dot(v, n), 0.0), 5.0);
            g = mix(g, skyR, fresnel * airW);
            // (the sky session 01225a490: SunDir / SunColour set every frame now (the moon's, weak and cool, at night))
            {
                float high = smoothstep(-0.02, 0.12, dot(SunDir, up)), lit = dot(FarWaterLight, vec3(0.2126, 0.7152, 0.0722));
                // Opposite light/view directions have no valid halfway
                // vector. Fade the tiny near-degenerate region to zero
                // rather than normalizing zero or inventing a highlight.
                float spec = waterHalfSpec(n,SunDir,v);
                float glint = pow(spec,300.0)*0.4;
                if (FarHighAir > 0.0) glint = mix(glint, pow(spec,100.0)*0.13+pow(spec,24.0)*0.025,FarHighAir);
                g += SunColour * glint * high * FarCloud.z * lit * airW;
            }
        }
        if (polishSurface && !emissive) {
            g *= mix(1.0, polishedShadow(relXZ, physicalHeight), water ? airW : 1.0);
        } else if (!emissive && FarCloud.w > 0.0 && FarCloudSun.w != 0.0) {
            // (AIRC review 11-25: meshClouds off (FarCloudSun.w < 0) the shadows exactly as before (the approved freeze, V8): two
            // octaves of cloudValue, no sun offset. Only with the far clouds on, each shadow under its cloud along the sun)
            if (FarCloudSun.w < 0.0) {
                float n = 0.65 * cloudValue(worldXZ / 3000.0) + 0.35 * cloudValue(worldXZ / 1300.0 + vec2(17.0, 5.0));
                // (water 11-24: on water the shadows come in with the air as the sky does: vanilla's water next to it has none)
                g *= 1.0 - FarCloud.w * (upgraded ? smoothstep(0.36, 0.68, n) : smoothstep(0.44, 0.60, n)) * (water ? airW : 1.0);
            } else {
                // (the cloud overhead along the sun: this point's height over the sea up to the cloud base (FarCloudSun.z), across
                // by the sun's slope (FarCloudSun.xy); FarCloudSun.w the sun high enough (0 low / night))
                float hSea = physicalHeight;
                vec2 under = worldXZ + FarCloudSun.xy * max(FarCloudSun.z - hSea, 0.0);
                g *= 1.0 - FarCloud.w * FarCloudSun.w * cloudCover(under, FarHighAir) * (water ? airW : 1.0);
            }
        }
        // (round 3, Fable: sunlit near ground warm, the far cold: a little warmth that the air takes away)
        // (r14: not on snow: it made the snowfields beige)
        // (user 11-24, rain: the sea a purple grey: not on water (blue less blue, red more), and none in rain (FarCloud.z: 1 dry, 0 wet))
        // (V8: at sunset the sea warm as the freeze had it, by the glow (FarGlow), from the real chunks' border in (edgeW, AIRC: the
        // real water does not warm); otherwise not on water)
        g *= mix(vec3(1.0), upgraded ? vec3(1.012, 1.0, 0.990) : vec3(1.07, 1.0, 0.93), T * (water ? FarGlow * edgeW : FarCloud.z) * (1.0 - smoothstep(0.55, 0.8, dot(colour, vec3(0.2126, 0.7152, 0.0722)))));
        // (r10, Fable: bright things (snow) the most glaring: from T 0.8 on they go into the haze faster)
        float bright = smoothstep(0.55, 0.8, dot(colour, vec3(0.2126, 0.7152, 0.0722)));
        float Tb = T < 0.8 ? T * mix(1.0, T / 0.8, bright) : T;
        if (upgraded && !water) Tb = mix(Tb, T, 0.72 * (1.0 - smoothstep(6000.0, 10500.0, horizontal)));
        g = g * Tb + hazeTarget * (1.0 - Tb);
        float fe = clamp((vertexDistance - FarFog.x) / max(1.0, FarFog.y - FarFog.x), 0.0, 1.0);
        if (FarHighAir > 0.0) fe = mix(fe, smoothstep(0.48, 0.98, length(relXZ) / max(FarFog.y, 1.0)), FarHighAir);
        // (round 2: the edge goes into the fog's own colour, the sky's at the horizon: no step there)
        // Direct-render coverage converges to the same analytic sky. Keep
        // depth and material opaque: enabling blending here breaks the DH
        // cover and dual ground/water passes.
        float coverageFade = 1.0 - fe * fe * (3.0 - 2.0 * fe);
        vec3 terminal = FarFogColor.rgb;
        if (FarSkyParams.y > 0.0 && coverageFade < 0.999) terminal = edgeSky(terminal);
        fragColor = vec4(mix(terminal, g, coverageFade), 1.0);
        return;
    }
    float f = clamp((vertexDistance - FarFog.x) / max(1.0, FarFog.y - FarFog.x), 0.0, 1.0);
    if (FarHighAir > 0.0) {
        // Plain renderer must not turn into a uniformly opaque distance fog
        // merely because optional meshArt was disabled.
        float horizontal = length(relXZ);
        float h = max(FarHazeH.x, 1.0);
        float slant = max(0.055, h / length(vec2(horizontal,h)));
        float column = 1.0 - exp(-0.20 / slant);
        float edge = smoothstep(0.48,0.98,horizontal / max(FarFog.y,1.0));
        float air = 1.0 - (1.0-column)*(1.0-edge);
        float legacy = f*f*(3.0-2.0*f);
        fragColor = vec4(mix(ground,edgeSky(FarFogColor.rgb),mix(legacy,air,FarHighAir)),1.0);
        return;
    }
    float s = f * f * (3.0 - 2.0 * f);
    // (bluer on the way only: at the end exactly the fog's colour, which the sky has at the horizon; a constant blue tint left a
    // pale band with a hard top edge between the disk and the sky high up, Fable 11-23)
    // (user 11-24: a fixed light blue lifted the night horizon: bluer by the fog's own colour, multiplied)
    vec3 haze = FarFogColor.rgb * mix(vec3(1.0), vec3(0.95, 1.0, 1.12), 0.25 * (1.0 - s));
    fragColor = vec4(mix(ground, haze, s), 1.0);
}

