#version 150
// FAR-MESH (PL-025 7d/§8): rough ground far off, drawn behind everything (see DhGroundMesh). The vertex colour is the light (by
// the slope, worked out on the CPU); the ground's colour comes from the tier's colour texture (Sampler0), finer than the shape.
in vec3 Position;
in vec4 Color;
in vec2 UV0;
// (SP-B: the surface's normal, world axes; read only after a shader pack, FarMode 1)
in vec3 Normal;
// seamless LOD 3 (Fable 11-24): UV2.x the coarser surface less this vertex's height (quarter blocks), UV2.y when its tile first
// went live (tenths of a second, wrapped at 32000; 32767: in this buffer first, FarFade.y; -1 never); FarFade = (now, this buffer's
// time, seconds of the fade: 0 none)
in ivec4 UV2;
uniform vec3 FarFade;
uniform float FarRing;
uniform float FarPass;
uniform float FarObject;
uniform vec4 FarPlan;
uniform vec4 FarPolish;
uniform vec2 FarFog;
out float fadeV;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
// PL-025 §8 ⑨: a made-up planet's curve: a vertex sinks by its level distance from the camera squared times FarCurve
// (1 / 2R, scaled by the camera's height: none low down); FarOrigin is where Position is measured from, less the camera
uniform vec3 FarOrigin;
uniform float FarCurve;
// (unified composite, AIRC 11-25 (1): the curve starts this far out (blocks, level distance): within it the mesh is flat like
// vanilla's and DH's geometry it is compared with; 0: from the camera, as before)
uniform float FarCurveFrom;
// meshArt cloud shadows (Fable 11-24 E): the camera's place plus the clouds' drift, wrapped (x, z), see far_mesh.fsh
uniform vec4 FarCloud;
out vec2 worldXZ;
// (the place against the camera, x and z: the cover pass's loaded square)
out vec2 relXZ;
out vec4 vertexColor;
out vec2 texCoord0;
out float vertexDistance;
out float curveSagV;
out vec3 normalV;
out vec3 upV;
out vec3 viewPos;
out vec2 objectLight;
out float objectWorldY;
out vec3 objectNormal;
// Six tapered sides followed by a cap. Repeating the first rim vertex twice
// joins both strips without a visible diagonal. One 16-byte instance per clump.
const vec2 rim[6] = vec2[6](vec2(1,0),vec2(0.5,0.866025),vec2(-0.5,0.866025),
    vec2(-1,0),vec2(-0.5,-0.866025),vec2(0.5,-0.866025));
const int cap[6] = int[6](0,1,5,2,4,3);
uniform float FarValley;
uniform vec2 FarHazeH;
out float valleyV;
uniform float FarMode;
uniform vec3 FarWaterLight;
uniform float FarArt;
uniform vec3 FarHazeColor;
uniform vec4 FarFogColor;
uniform vec2 FarHaze;
uniform float FarHighAir;
uniform vec2 FarAtmosphere;
uniform vec4 FarSurface;
uniform vec3 FarSkyParams;
uniform vec3 SunDir;
uniform vec4 FarCloudSun;
const vec3 LUMA = vec3(0.2126,0.7152,0.0722);
float atmosphereDay() {
    return smoothstep(-0.035, 0.23, FarSurface.w) * FarSkyParams.z * (1.0 - FarHighAir);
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

// Bridge strips are lit at their true 3D endpoints. The shadow field, wrap period and
// wind offset match the terrain fragment shader. No texture reads or extra draw pass.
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
void main() {
    vec3 localPos = Position;
    vec3 localNormal = Normal;
    vec4 localColor = Color;
    vec2 localUV = UV0;
    ivec2 localLight = UV2.xy;
    // Normal mesh attributes provide only two components, so their default W is 1.
    // Plan faces use four integer words per instance and the existing packed-object VAO.
    // Modes 3, 4 and 5 never share a draw with captured blocks or conventional vertices.
    bool plan = FarObject > 2.5, lamp = FarObject > 3.5 && FarObject < 4.5, crown = FarObject > 4.5;
    if (plan) {
        vec2 a = vec2((UV2.x << 16) >> 16, UV2.x >> 16);
        vec2 b = vec2((UV2.y << 16) >> 16, UV2.y >> 16);
        vec2 heights = vec2((UV2.z << 16) >> 16, UV2.z >> 16) * 0.25;
        uint code = uint(UV2.w);
        int kind = int(code >> 24u);
        localColor = vec4((code >> 16u) & 255u, (code >> 8u) & 255u, code & 255u, 255u) / 255.0;
        localLight = ivec2(240, -1);
        vec2 corner = vec2(gl_VertexID & 1, (gl_VertexID >> 1) & 1);
        localNormal = vec3(0.0, 1.0, 0.0);
        localUV = vec2(0.0, 1.0);
        vec2 at = mix(a, b, corner);
        float dist = length(0.5 * (a + b) + FarOrigin.xz);
        // Fill the old fixed-radius gap when DH ends early. Only unowned columns
        // survive the fragment masks. Keep lamps and the skyline well back.
        bool detailed = FarPolish.x > 0.5;
        float visibility = smoothstep(760.0, 950.0, dist);
        if (detailed && !lamp) {
            if (!crown && kind > 1) visibility = smoothstep(128.0, 240.0, dist);
            else visibility = smoothstep(360.0, 780.0, dist);
        }
        if (!lamp && !crown && kind >= 202) {
            // V9 spans share the first plan draw. Loaded columns and object observations
            // take ownership in the fragment stage, including partial span handovers.
            localUV.x = -2.0;
            visibility = 1.0 - smoothstep(3600.0,4200.0,dist);
            vec3 axis = vec3(b.x-a.x, heights.y-heights.x, b.y-a.y);
            vec3 origin = vec3(a.x,heights.x,a.y) + vec3(0.5,0.0,0.5);
            vec3 offset;
            if (kind <= 224) {
                offset = normalize(vec3(-axis.z,0.0,axis.x)) * float(kind-201);
            } else {
                vec3 side = cross(axis,origin + FarOrigin);
                float norm = dot(side,side);
                if (norm < 1e-6) side = vec3(1.0,0.0,0.0);
                offset = normalize(side) * (float(kind-224)*0.25);
                localNormal = vec3(0.0,0.0,1.0);
            }
            vec3 point = origin + axis*corner.x + offset*(corner.y-0.5)*visibility;
            at = point.xz;
            heights.y = point.y;
            dist = max(0.0,dist - 0.5*length(axis.xz));
        } else if (lamp) {
            at = a;
            float end = kind == 0 ? 7000.0 : 14200.0;
            visibility *= (1.0 - smoothstep(end * 0.80, end, dist));
            localUV = corner * 2.0 - 1.0;
            localColor.rgb *= visibility;
        } else {
            visibility *= (1.0 - smoothstep(6020.0, 7000.0, dist));
            if (crown) {
                int id = gl_VertexID;
                int k = id < 14 ? (id >> 1) % 6 : cap[clamp(id - 14, 0, 5)];
                bool upper = id >= 14 || (id & 1) != 0;
                vec2 dir = rim[k];
                if ((kind & 1) != 0) dir = mat2(0.866025,0.5,-0.5,0.866025) * dir;
                float bias = ((kind & 2) != 0 ? -1.0 : 1.0) * dir.x;
                float notch = float((k + kind) & 1);
                float radius = upper ? (0.58 + 0.09 * bias + 0.05 * float(kind) - 0.16 * notch) : 1.0;
                at = (a + b) * 0.5 + dir * (b - a) * (0.5 * radius * visibility);
                float rise = upper ? (0.94 + 0.06 * bias - 0.20 * notch) * visibility : 0.0;
                localUV = dir * radius;
                heights.y = mix(heights.x, heights.y, rise);
                localNormal = normalize(vec3(dir.x, upper ? 1.6 : 0.24, dir.y));
                localColor.rgb *= upper ? 1.18 - 0.21 * notch : 0.83;
            } else if (kind <= 1) {
                if (kind == 0) localUV = corner;
                heights.y = mix(heights.x, heights.y, visibility);
                if (kind == 1) {
                    at = mix(a, b, corner.x);
                    heights.y = mix(heights.x, heights.y, corner.y);
                    localNormal = normalize(vec3(a.y-b.y, 0.0, b.x-a.x));
                }
            } else {
                localUV.x = -1.0;
                vec2 lateral = normalize(vec2(a.y-b.y, b.x-a.x));
                at = mix(a, b, corner.x) + lateral * (corner.y - 0.5) * float(kind - 1) * visibility;
                // Short end caps cover the small wedge between successive chords on bends.
                if (detailed && kind <= 11)
                    at += vec2(lateral.y, -lateral.x) * (corner.x - 0.5) * min(2.5, float(kind-1)*0.44) * visibility;
                heights.y = mix(heights.x, heights.y, corner.x);
            }
        }
        localPos = vec3(at.x, heights.y, at.y);
        if (visibility <= 0.001 || dist > FarFog.y) {
            gl_Position = vec4(2.0, 0.0, 0.0, 1.0);
            return;
        }
    } else if (UV2.w >= 256) {
        uvec4 d = uvec4(UV2);
        int a = int(d.x >> 28u);
        // Triangle strip 1,2,0,3 preserves the original diagonal and winding.
        int corner = gl_VertexID == 0 ? 1 : (gl_VertexID == 1 ? 2 : (gl_VertexID == 2 ? 0 : 3));
        if ((a == 1 || a == 3 || a == 4) && (corner & 1) != 0) corner = 4 - corner;
        bool hiU = corner == 1 || corner == 2, hiV = corner >= 2;
        float u = float((d.x >> (hiU ? 7u : 0u)) & 127u);
        float q = float((d.x >> (hiV ? 21u : 14u)) & 127u);
        float y = float(hiV ? UV2.y >> 16 : (UV2.y << 16) >> 16);
        localPos = a < 2 ? vec3(q, y, u) : vec3(u, y, q);
        if ((UV2.w & 512) != 0) localPos.xz *= 4.0;
        localNormal = vec3(0.0);
        localNormal[a >> 1] = (a & 1) == 0 ? -1.0 : 1.0;
        int k = int((d.z >> 24u) & 15u);
        localColor = vec4((d.z >> 16u) & 255u, (d.z >> 8u) & 255u, d.z & 255u, k == 4 ? 64u : 255u) / 255.0;
        localUV = vec2(k == 5 ? 1.0 : 0.0, float(d.z >> 28u) / 15.0);
        localLight = ivec2(UV2.w & 255, -1);
    }
    objectLight = vec2(float(localLight.x & 15), float((localLight.x >> 4) & 15));
    objectWorldY = localPos.y;
    objectNormal = localNormal;
    vec3 rel = localPos + FarOrigin;
    vec3 p = localPos;
    fadeV = 1.0;
    // (localLight.y -1: never faded, the horizon disk)
    if (FarFade.z > 0.0 && localLight.y != -1) {
        float since = localLight.y == 32767 ? FarFade.y : float(localLight.y);
        float age = mod(FarFade.x - since + 32000.0, 32000.0) / 10.0;
        fadeV = clamp(age / FarFade.z, 0.0, 1.0);
        fadeV = fadeV * fadeV * (3.0 - 2.0 * fadeV);
        // The high range is reserved for the coarse displacement of a generated
        // terrain vertex. Observations retain their original, purely timed morph.
        bool generated = localLight.x >= 8192;
        float offset = float(localLight.x - (generated ? 16384 : 0)) * 0.25;
        if (generated && FarRing > 0.0) {
            float outer = smoothstep(0.80,1.0,max(abs(rel.x),abs(rel.z))/FarRing);
            // Only interior vertices carry displacement. Never lower a ridge by >1 m.
            float target = clamp(offset,-1.0,1.0);
            p.y += mix(target * outer, offset, 1.0 - fadeV);
            fadeV = min(fadeV, 1.0 - outer);
        } else p.y += (1.0 - fadeV) * offset;
    }
    float past = max(length(rel.xz) - FarCurveFrom, 0.0);
    curveSagV = (FarCurveFrom > 0.0 ? past * past : rel.x * rel.x + rel.z * rel.z) * FarCurve;
    p.y -= curveSagV;
    vec4 view = ModelViewMat * vec4(p, 1.0);
    // Keep the terrain a few centimetres behind coplanar geometry. Bias in
    // view units, not constant NDC units (which explode near the far plane).
    vec4 projected = view;
    if (FarObject < 0.5 && Color.a >= 0.5 && view.z < -1.0) {
        projected.xyz *= 1.0 + clamp(-view.z * 0.00008, 0.025, 0.18) / -view.z;
    }
    gl_Position = ProjMat * projected;
    if (lamp) {
        float radius = mix(1.6, 1.02, smoothstep(1200.0, 9500.0, length(rel.xz))) + 0.28 * FarPlan.w;
        gl_Position.xy += localUV * FarPlan.yz * gl_Position.w * radius;
    }
    vertexDistance = length(view.xyz);
    normalV = mat3(ModelViewMat) * localNormal;
    upV = mat3(ModelViewMat) * vec3(0.0, 1.0, 0.0);
    viewPos = view.xyz;
    worldXZ = rel.xz + FarCloud.xy;
    relXZ = rel.xz;
    vertexColor = localColor;
    texCoord0 = localUV;
    // A road strip uses UV.x=-1. Only bridges use -2. Colour smooth lighting at the
    // endpoints, keeping the fragment ownership and opaque depth tests intact.
    if (plan && localUV.x < -1.5 && FarMode < 0.5) {
        float d = length(rel.xz);
        float terminalFade = 1.0 - smoothstep(FarFog.x, max(FarFog.x + 1.0, FarFog.y), vertexDistance);
        float transmission = exp(-d / mix(7700.0, 5200.0, FarPlan.w)) * terminalFade;
        vec3 haze = FarArt > 0.5 ? FarHazeColor : FarFogColor.rgb;
        float face = objectNormal.y > 0.5 ? 0.97 : 0.65 + 0.15 * abs(objectNormal.z);
        vec3 albedo = localColor.rgb * FarWaterLight * face;
        if (FarPolish.x > 0.5) {
            transmission = polishedTransmission(d, objectWorldY-FarPolish.y)*terminalFade;
            haze = polishedHaze(haze);
            if (FarAtmosphere.x > 0.5) {
                float day = atmosphereDay();
                albedo *= skyShade(day);
                haze = directionalHaze(haze, day);
            }
            albedo *= polishedShadow(relXZ, objectWorldY - FarPolish.y);
            albedo = mix(albedo, vec3(dot(albedo,LUMA)), pow(1.0-transmission,FarHaze.y));
        }
        vertexColor.rgb = mix(haze,albedo,transmission);
    }
    bool water = localColor.a < 0.5;
    // MeshBuild emits triangles of a single material. Clip the other pass early.
    if (FarPass > 0.5 && ((FarPass < 1.5) == water)) {
        gl_Position = vec4(2.0, 0.0, 0.0, 1.0);
        return;
    }
    valleyV = 0.0;
    // Terrain never consumes the block light channel. Carry its low-frequency sky
    // shade there, leaving the actual lightmap of observed blocks entirely untouched.
    if (FarObject < 0.5 && !water && FarAtmosphere.x > 0.5 && FarSurface.x > 0.5 && FarPolish.x > 0.5)
        objectLight.x = skyShade(atmosphereDay());
    if (FarValley > 0.001) {
        float horizontal = length(rel.xz);
        float height = FarHazeH.x + dot(view.xyz, normalize(upV)) + max(curveSagV,0.0);
        float rise = 1.0 - smoothstep(9.0, 62.0, height);
        float edge = smoothstep(96.0,430.0,horizontal) * (1.0-smoothstep(4000.0,8200.0,horizontal));
        valleyV = (water ? 0.24 : 0.40)*FarValley*rise*edge;
    }

}
