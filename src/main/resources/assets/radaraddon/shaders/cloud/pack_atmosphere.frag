#version 330 core
#include "pack_ray.glsl"
#include "wet_ground.glsl"
in vec2 uv;
out vec4 color;
uniform sampler2D Volume;
uniform int RainEnabled;
uniform float CurtainPhase;
uniform vec2 Layers; // cloud enabled, existing outer-layer weight

// Post-tonemap aerial veil. Leave stars visible and let the existing
// near-orbit atmosphere take over as it becomes opaque.
vec4 upperAir(vec3 ray, float day, float rain) {
    float height = smoothstep(1200.0, 7000.0, Climate.x);
    if (height <= 0.0 || ray.y <= -.035) return vec4(0.0);
    float rim = exp(-max(ray.y, 0.0) * 5.0);
    vec3 air = mix(vec3(.048,.075,.14), vec3(.17,.36,.63), day);
    air += mix(vec3(.07,.075,.085), vec3(.40,.33,.24), day) * rim;
    if (day < .95 && ray.y > .0) {
        // Faint, world-oriented northern curtain; avoid camera-space noise.
        float t = ray.x * 8.0 + ray.z * 2.0 + CurtainPhase;
        float offset = ray.y - .24 - .092 * sin(t) - .022 * sin(3.0*t);
        float band = exp(-abs(offset) * 14.0) * smoothstep(.1,.8,-ray.z);
        air += vec3(.035,.38,.32) * (1.0-day) * (1.0-rain) * band;
    }
    return vec4(air, .24 * height * smoothstep(-.035,.095,ray.y) * (1.0-Layers.y));
}

// Resolve only samples with compatible surface distances. A steep depth
// discontinuity must not let cloud colour cross from sky onto a nearby face.
vec3 filteredCloud(vec2 at, float reach) {
    ivec2 size = textureSize(Volume,0);
    vec2 position = at*vec2(size) - .5;
    ivec2 origin = ivec2(floor(position));
    vec2 f = fract(position);
    float sum = .0;
    vec3 light = vec3(0.0);
    for (int i=0; i<4; ++i) {
        ivec2 offset = ivec2(i&1,i>>1);
        vec4 sampleValue = texelFetch(Volume,clamp(origin+offset,ivec2(0),size-1),0);
        vec2 bilinear = mix(1.0-f,f,vec2(offset));
        float d = abs(sampleValue.w-reach);
        float weight = bilinear.x*bilinear.y*(1.0-smoothstep(.025,.14,d/max(4.0,reach)));
        light += weight*sampleValue.xyz;
        sum += weight;
    }
    return light/max(sum,.001);
}

void main() {
    vec3 ray;
    float reach;
    bool validRay = packRay(uv,ray,reach);
    float topWeight = 0.0;
    if (WetEye.w > .001)
        topWeight = wetTopWeight(validRay ? ray*reach : vec3(0.0));
    if (!validRay) discard;
    float day = smoothstep(-.19,.25,Climate.y);
    float rain = clamp(Climate.z,0.0,1.0);
    // A binary depth-clear flag would trace the rectangular limit of a far
    // terrain tier against the limb. Fade by path length, including sky.
    vec4 sky = upperAir(ray,day,rain);
    sky.a *= smoothstep(2500.0,12500.0,reach);
    vec3 cloud = vec3(0.0);
    if (Layers.x > .5) {
        vec2 segment = slab(Climate.w,Climate.w+2590.0,ray.y,reach);
        // The cloud and downdraft have distinct near fades in the trace.
        vec2 rainBand = slab(CameraHeight-Climate.x-12.0,435.0,ray.y,min(3800.0,reach));
        if ((segment.y>segment.x && reach>64.0)
            || (RainEnabled!=0 && rainBand.y>max(24.0,rainBand.x)))
            cloud = filteredCloud(uv,reach)*(1.0-Layers.y);
    }
    float skyAlpha = sky.a*(1.0-cloud.z);
    vec3 light = mix(vec3(.105,.13,.18), vec3(.87,.91,.97), day);
    vec3 result = sky.rgb*skyAlpha + cloud.x*light + cloud.y*vec3(.72,.82,1.0);
    float opacity = skyAlpha + cloud.z;
    if (WetEye.w > .001 && reach < 32.0) {
        float nativeRange = packLimit(Scene, uv, Planes.xy, false)
                * length(vec3((uv*2.0-1.0)*InvScale, 1.0));
        vec4 wet = wetGroundLayer(ray,reach,nativeRange <= reach+.01,topWeight,day,rain);
        result += (1.0-opacity)*wet.rgb;
        opacity += (1.0-opacity)*wet.a;
    }
    color = packColour(result/max(.001,opacity),opacity);
}
