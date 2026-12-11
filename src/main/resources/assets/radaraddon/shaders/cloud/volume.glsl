// Shared by the interleaved trace and exact silhouette rescue; output is premultiplied.
uniform sampler3D Noise, Shape;
uniform mat4 InverseView;
uniform vec3 Camera, Sun, CloudLight, SkyLight;
uniform float SeaLevel, WeatherEvolution;
uniform vec2 WeatherPhase, PatchLargePhase, PatchSmallPhase;
uniform vec2 StormWeatherPhase, StormPatchLargePhase, StormPatchSmallPhase;
uniform vec2 BodyPhase, StormBodyPhase, DetailPhase, StormDetailPhase, StratusPhase, CirrusPhase;
uniform int SunSamples, RainEnabled;
#include "disturbance.glsl"
#include "storm_light.glsl"
const vec3 WIND = vec3(6.0, 0.0, 1.8);
// Match RegionalWeatherField.STORM_HORIZONTAL_SCALE. Y always stays in world blocks.
const float STORM_HORIZONTAL_SCALE = 4.0;
// Match the common weather field so server rules, rain and visible storms agree.
const float STORM_FORMATION_START = 0.74, STORM_FORMATION_FULL = 0.90;

vec4 smoothNoise(vec3 p) {
    vec3 cell = p * 32.0 - 0.5, f = fract(cell);
    return textureLod(Noise, (floor(cell) + f * f * (3.0 - 2.0 * f) + 0.5) / 32.0, 0.0);
}
float regionalRain(vec2 field) {
    return smoothstep(0.49, 0.72, field.x) * smoothstep(0.38, 0.66, field.y);
}
// Return ordinary coverage/humidity, thunder strength and ordinary height variation.
// The extra pair carries thunder height variation and combined rain for this sample.
vec4 weatherAt(vec3 p, out vec2 stormExtras) {
    vec4 field = smoothNoise(vec3(p.xz / 96000.0 + WeatherPhase, 0.17 + WeatherEvolution));
    vec4 front = smoothNoise(vec3(p.xz / (96000.0 * STORM_HORIZONTAL_SCALE) + StormWeatherPhase,
                                  0.17 + WeatherEvolution));
    float storm = smoothstep(STORM_FORMATION_START, STORM_FORMATION_FULL, front.r);
    stormExtras = vec2(front.b, max(regionalRain(field.rg), storm * regionalRain(front.rg)));
    return vec4(field.rg, storm, field.b);
}
// All authored layers are strictly inside this global slab, including rain and low mist.
// Keep this conservative bound in sync when adding another altitude band.
vec2 weatherHeightBounds(){return vec2(min(SeaLevel-12.0,120.0),max(SeaLevel+100.0,3340.0));}
bool weatherAlongSegment(vec3 origin,vec3 ray,float distance){
 vec2 bounds=weatherHeightBounds();float endY=origin.y+ray.y*max(0.0,distance);
 return min(origin.y,endY)<=bounds.y && max(origin.y,endY)>=bounds.x;
}
float normalizedShape(vec4 shape){float cells=dot(shape.gba,vec3(.625,.25,.125));return (shape.r+1.0-cells)/(2.0-cells);}
bool cloudBodyCouldContribute(float h, float cover, bool storm) {
    // Before fetching patch noise, use an upper bound on every possible patch.
    // Ordinary coverage <= .34*cover. For storms c <= .32*cover and 0<e<=1:
    // c^e <= 1-e+e*c on [0,1] (the concave power's tangent at c=1).
    // This bound needs no pow and deliberately remains loose near the anvil.
    float maximumCoverage = cover * (storm ? 0.32 : 0.34);
    if (storm) {
        float exponent = mix(1.0, 0.65, smoothstep(0.65, 0.88, h));
        maximumCoverage = (1.0 - exponent) + exponent * maximumCoverage;
    }
    float envelope = smoothstep(0.0, 0.10, h)
            * (1.0 - smoothstep(storm ? 0.72 : 0.62, 1.0, h));
    // Keep a wide float guard around equality; those samples use the original
    // patch/pow path. A non-finite comparison also conservatively retains it.
    return !(envelope + 0.0001 < 1.0 - maximumCoverage);
}
float cloudBody(vec3 q, vec3 scale, float h, float cover, float patchAmount, bool storm, bool detail) {
    // Perlin-Worley retains connected large forms; FBM erodes their edges, not isolated spheres.
    // Channel semantics follow TileableVolumeNoise (see bundled MIT notice).
    float bottom = smoothstep(0.0, 0.10, h);
    float top = 1.0 - smoothstep(storm ? 0.72 : 0.62, 1.0, h);
    float coverage = cover * mix(storm ? 0.15 : 0.08, storm ? 0.32 : 0.34,
                                  smoothstep(0.25, 0.75, patchAmount));
    if (storm) coverage = pow(coverage, mix(1.0, 0.65, smoothstep(0.65, 0.88, h)));
    // Shape's normalized body cannot exceed one. Outside this vertical envelope
    // both shape fetches are provably unable to contribute, including sunlight rays.
    float envelope = bottom * top;
    if (envelope <= 1.0 - coverage) return 0.0;
    q.xz += h * vec2(140.0, 45.0);
    vec2 bodyPhase = storm ? StormBodyPhase : BodyPhase;
    vec4 shape = textureLod(Shape, q / scale + vec3(bodyPhase.x, 0.0, bodyPhase.y), 0.0);
    float cellular = dot(shape.gba, vec3(0.625, 0.25, 0.125));
    float body = (shape.r + 1.0 - cellular) / (2.0 - cellular);
    body *= envelope;
    float d = max(0.0, (body - 1.0 + coverage) / max(coverage, 0.001));
    if (detail && d > 0.0) {
        vec2 detailPhase = storm ? StormDetailPhase : DetailPhase;
        vec3 small = textureLod(Shape, q / (storm ? 1800.0 : 900.0)
                + vec3(detailPhase.x, 0.0, detailPhase.y), 0.0).gba;
        float fine = dot(small, vec3(0.625, 0.25, 0.125));
        // The stored cells are inverted distances: erode between feature points to retain billows.
        float erosion = mix(fine, 1.0 - fine, smoothstep(0.02, 0.18, h)) * 0.45;
        d = max(0.0, (d - erosion) / (1.0 - erosion));
    }
    return d * 3.0;
}
float cloudPatch(vec2 xz, vec2 largePhase, vec2 smallPhase) {
    return smoothNoise(vec3(xz / 48000.0 + largePhase, 0.41)).r * 0.7
         + smoothNoise(vec3(xz / 20000.0 + smallPhase, 0.61)).g * 0.3;
}
float density(vec3 p, vec4 weather, float stormVariation, bool detail) {
    vec2 bounds=weatherHeightBounds();if(p.y<=bounds.x || p.y>=bounds.y)return 0.0;
    vec3 stormPoint = vec3(p.x / STORM_HORIZONTAL_SCALE, p.y, p.z / STORM_HORIZONTAL_SCALE);
    float d = 0.0;
    float base = 180.0 + weather.w * 140.0;
    float h = (p.y - base) / 950.0;
    float sheet = smoothstep(.52,.82,weather.y)*(1.0-smoothstep(.35,.65,weather.w))*(1.0-weather.z);
    float cover = smoothstep(0.28, 0.62, weather.x)*(1.0-.55*sheet);
    float storm = weather.z;
    float sh = (p.y - (120.0 + stormVariation * 220.0)) / 2800.0;
    bool ordinary = h > 0.0 && h < 1.0 && cover > 0.001;
    bool thunder = storm > 0.001 && sh > 0.0 && sh < 1.0;
    if (ordinary && cloudBodyCouldContribute(h, cover, false)) {
        float patchAmount = cloudPatch(p.xz, PatchLargePhase, PatchSmallPhase);
        d = cloudBody(p, vec3(8000.0, 5000.0, 8000.0), h, cover, patchAmount, false, detail);
    }
    if (thunder && cloudBodyCouldContribute(sh, storm, true)) {
        float patchAmount = cloudPatch(stormPoint.xz, StormPatchLargePhase, StormPatchSmallPhase);
        d = max(d, cloudBody(stormPoint, vec3(10000.0, 8000.0, 10000.0), sh, storm, patchAmount, true, detail));
    }
    // Broad humid layers and high wind-stretched ice filaments occupy separate altitude bands.
    // They add no texture fetches outside those bands, including sunlight queries.
    if(sheet>.001 && p.y>base+90.0 && p.y<base+560.0){
        vec4 layer=textureLod(Shape,p/vec3(24000.0,1800.0,24000.0)+vec3(StratusPhase.x,0,StratusPhase.y),0.0);
        float floorY=base+120.0+layer.r*95.0;
        float sh=(p.y-floorY)/(150.0+weather.y*150.0);
        float envelope=smoothstep(0.0,.18,sh)*(1.0-smoothstep(.55,1.0,sh));
        float body=smoothstep(.82,.95,normalizedShape(layer));
        d=max(d,sheet*body*envelope*.55);
    }
    float ch=(p.y-(2920.0+weather.w*100.0))/320.0;
    if(ch>0.0 && ch<1.0){
        float ice=(1.0-weather.z*.85)*smoothstep(.35,.70,weather.y)*(1.0-smoothstep(.70,.95,weather.x));
        if(ice>.001){
            vec4 strand=textureLod(Shape,p/vec3(28000.0,1600.0,6000.0)+vec3(CirrusPhase.x,0,CirrusPhase.y),0.0);
            float fibers=smoothstep(.91,.97,normalizedShape(strand));
            d=max(d,ice*fibers*smoothstep(0.0,.15,ch)*(1.0-smoothstep(.6,1.0,ch))*.10);
        }
    }
    // Anvil spreads horizontally at the upper storm band; the existing rising body remains below it.
    float ah=(p.y-2250.0)/650.0;
    if(storm>.15 && ah>0.0 && ah<1.0){
        vec4 anvil=textureLod(Shape,stormPoint/vec3(10000.0,9000.0,10000.0)+vec3(StormBodyPhase.x,0,StormBodyPhase.y),0.0);
        float spread=smoothstep(.84,.96,normalizedShape(anvil));
        d=max(d,storm*spread*smoothstep(0.0,.18,ah)*(1.0-smoothstep(.55,1.0,ah))*.65);
    }
    float fh = (p.y - (SeaLevel - 12.0)) / 112.0;
    if (fh > 0.0 && fh < 1.0) {
        float humid = smoothstep(0.62, 0.82, weather.y) * (1.0 - storm * 0.7);
        float mist = humid * 0.085 * smoothstep(0.0, 0.12, fh) * (1.0 - smoothstep(0.25, 1.0, fh));
        d = max(d, mist);
    }
    // Weather impulses multiply existing density by a finite positive factor;
    // they cannot create cloud where every authored layer is exactly empty.
    if (d == 0.0) return 0.0;
    return clamp(d * impulseAt(p).x, 0.0, 1.0);
}
// Rain curtains use cheap single-scattering extinction, not five cloud shadow probes per rain sample.
float rainExtinction(vec3 p,vec4 weather,float rain,float distance){
    if(RainEnabled==0)return 0.0;
    if(distance<=60.0)return 0.0; // Near rain is exclusively the instanced pass; previous smoothstep was exactly zero.
    if(rain<.01 || p.y<SeaLevel-12.0)return 0.0;
    float base=180.0+weather.w*140.0,top=base+600.0+weather.z*1800.0;
    if(p.y>=top)return 0.0;
    float source=min(1.0,impulseAt(vec3(p.x,base+300.0,p.z)).x);
    float below=1.0-smoothstep(base,top,p.y);
    // The near instanced rain owns the first metres; indoors the scene surface ends before this volume starts.
    return rain*mix(.65,1.45,smoothstep(.20,.90,rain))*source*below*smoothstep(60.0,140.0,distance)*mix(.00012,.00035,weather.z);
}
vec3 rainLighting(){return mix(CloudLight*vec3(.38,.44,.52),SkyLight,.45);}
float phase(float cosine, float g) {
    return (1.0 - g*g) / pow(1.0 + g*g - 2.0*g*cosine, 1.5);
}
vec3 cloudLighting(vec3 point, vec4 weather, float stormVariation, float d, float scatter, float distance) {
    // Same five samples and weights, in the same order. A uniform bound
    // keeps the driver from cloning the large density body five times.
    float shadow = 0.0;
    float sunDistance = 16.0, sunStride = 48.0, sunWeight = 32.0;
    for (int s = 0; s < SunSamples; ++s) {
        shadow += density(point + Sun * sunDistance, weather, stormVariation, s < 4) * sunWeight;
        sunDistance += sunStride;
        sunStride *= 2.0;
        sunWeight *= 2.0;
    }
    float sunlight = exp(-shadow * 0.025) * scatter
           + exp(-shadow * 0.008) * 0.40
           + exp(-shadow * 0.002) * 0.16;
    float h = clamp((point.y - 260.0) / mix(600.0, 2600.0, weather.z), 0.0, 1.0);
    vec3 ambient = mix(vec3(0.20, 0.24, 0.30), vec3(0.10, 0.13, 0.18), weather.z * 0.8) * mix(0.65, 1.2, h);
    float powder = mix(0.65, 1.2, 1.0 - exp(-d * 20.0));
    vec3 illumination = ambient + vec3(1.0, 0.97, 0.90) * sunlight * powder;
    vec3 light = CloudLight * pow(1.0 - exp(-illumination * 1.5), vec3(1.0 / 2.2));
    light += vec3(1.0,0.86,0.66) * impulseAt(point).y + stormLighting(point);
    return mix(light, SkyLight, 1.0 - exp(-distance * 0.00007));
}
// The fallback traces this same volume at the actual display pixel. It never guesses
// a foreground cloud from a low-resolution mean distance.
vec4 traceCloudPrepared(vec3 ray, float scene, vec2 samplePixel, float jitterFrame, out float mean) {
    float limit = scene;
    float vertical = abs(ray.y) < 0.00001 ? (ray.y < 0.0 ? -0.00001 : 0.00001) : ray.y;
    float a = (min(SeaLevel - 12.0, 110.0) - Camera.y) / vertical, b = (3410.0 - Camera.y) / vertical;
    float start = max(0.0, min(a, b)), finish = min(limit, max(a, b));
    if (finish <= start) { mean = max(start, 1.0); return vec4(0.0); }
    vec3 sum = vec3(0.0);
    float trans = 1.0, moment = 0.0, weight = 0.0;
    // A decorrelated spatial hash avoids magnifying IGN's diagonal lattice when
    // one compact trace is reconstructed into several display pixels.
    uint seed = uint(samplePixel.x) * 1973u + uint(samplePixel.y) * 9277u + 89173u;
    seed = (seed ^ (seed >> 16u)) * 2246822519u;
    seed = (seed ^ (seed >> 13u)) * 3266489917u;
    seed ^= seed >> 16u;
    float jitter = fract(float(seed & 0x00ffffffu) / 16777216.0 + jitterFrame * 0.618033989);
    float t = start;
    bool searching = true;
    int emptySteps = 0;
    float scatter = 0.8 * phase(dot(ray, Sun), 0.55) + 0.2 * phase(dot(ray, Sun), -0.20);
    for (int i = 0; i < 192; ++i) {
        if (t >= finish || trans < 0.015) break;
        float fineStep = clamp(6.0 + t * 0.008, 6.0, 48.0);
        float stepSize = min(finish - t, fineStep * (searching ? 4.0 : 1.0));
        float sampleT = t + stepSize * jitter;
        vec3 point = Camera + ray * sampleT;
        vec2 stormExtras;
        vec4 weather = weatherAt(point, stormExtras);
        float d = density(point, weather, stormExtras.x, true) * (1.0 - smoothstep(REACH * 0.65, REACH, sampleT));
        // Discover with coarse steps, then revisit that interval at fine spacing. This keeps
        // the first illuminated edge sharp instead of hiding coarse integration with blur.
        if (searching && d > 0.002) { searching = false; emptySteps = 0; continue; }
        float rain=rainExtinction(point,weather,stormExtras.y,sampleT)*(1.0-smoothstep(REACH*.65,REACH,sampleT));
        if (d > 0.002 || rain > 0.000001) {
            float cloudK=d>.002?d*.06:0.0;
            if(cloudK>0.0)emptySteps=0;else if(++emptySteps>=6)searching=true;
            float extinction=cloudK+rain;
            vec3 cloudLight=cloudK>0.0?cloudLighting(point,weather,stormExtras.x,d,scatter,sampleT):vec3(0);
            vec3 light=(cloudK*cloudLight+rain*rainLighting())/extinction;
            float alpha = 1.0 - exp(-extinction * stepSize);
            float contribution = trans * alpha;
            sum += contribution * light;
            moment += contribution * sampleT;
            weight += contribution;
            trans *= 1.0 - alpha;
        } else if (++emptySteps >= 6) searching = true;
        t += stepSize;
    }
    mean = weight > 0.001 ? moment / weight : max(start, 1.0);
    return vec4(sum, 1.0 - trans);
}

vec4 traceCloud(vec2 sampleUV, vec2 samplePixel, float jitterFrame, out float mean, out float scene) {
    vec3 eyeRay = cloudEyeRay(sampleUV);
    vec3 ray = normalize(mat3(InverseView) * eyeRay);
    // All terrain beyond the integration range is equivalent to sky. Keep metadata in ray
    // distance too, so a thin distant horizon does not reject every upsampling neighbour.
    // The compositor already has this distance; its rescue calls the prepared entry
    // directly instead of reading the three depth sources and inverting the ray again.
    scene = cloudSceneDistance(sampleUV, eyeRay);
    return traceCloudPrepared(ray, scene, samplePixel, jitterFrame, mean);
}

