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
in ivec2 UV2;
uniform vec3 FarFade;
out float fadeV;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
// PL-025 §8 ⑨: a made-up planet's curve: a vertex sinks by its level distance from the camera squared times FarCurve
// (1 / 2R, scaled by the camera's height: none low down); FarOrigin is where Position is measured from, less the camera
uniform vec3 FarOrigin;
uniform vec4 FarVanillaSquare;
flat out int crownV;
out float crownLiftV;
out float crownBaseV;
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
out vec3 normalV;
out vec3 upV;
out vec3 viewPos;
void main() {
    vec3 rel = Position + FarOrigin;
    vec3 p = Position;
    crownV = UV2.x > 10000 ? 1 : 0;
    int delta = crownV == 1 ? UV2.x - 20000 : UV2.x;
    fadeV = 1.0;
    // (UV2.y -1: never faded, the horizon disk)
    if (FarFade.z > 0.0 && UV2.y != -1) {
        float since = UV2.y == 32767 ? FarFade.y : float(UV2.y);
        float age = mod(FarFade.x - since + 32000.0, 32000.0) / 10.0;
        fadeV = clamp(age / FarFade.z, 0.0, 1.0);
        fadeV = fadeV * fadeV * (3.0 - 2.0 * fadeV);
        p.y += (1.0 - fadeV) * float(delta) / 4.0;
    }
    crownBaseV = p.y + FarOrigin.y;
    crownLiftV = 0.0;
    if (crownV == 1) {
        vec2 eq = abs(rel.xz - FarVanillaSquare.yz);
        float outside = max(eq.x,eq.y) - FarVanillaSquare.x;
        float nearFade = FarVanillaSquare.x > 0.0 ? smoothstep(16.0,128.0,outside) : 0.0;
        crownLiftV = mix(Color.b,Color.g,fadeV)*63.75*nearFade;
        p.y += crownLiftV;
    }
    float past = max(length(rel.xz) - FarCurveFrom, 0.0);
    p.y -= (FarCurveFrom > 0.0 ? past * past : rel.x * rel.x + rel.z * rel.z) * FarCurve;
    vec4 view = ModelViewMat * vec4(p, 1.0);
    gl_Position = ProjMat * view;
    vertexDistance = length(view.xyz);
    normalV = mat3(ModelViewMat) * Normal;
    upV = mat3(ModelViewMat) * vec3(0.0, 1.0, 0.0);
    viewPos = view.xyz;
    worldXZ = rel.xz + FarCloud.xy;
    relXZ = rel.xz;
    vertexColor = Color;
    texCoord0 = UV0;
}
