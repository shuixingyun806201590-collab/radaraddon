// Shared by the interleaved trace and exact silhouette rescue; output is premultiplied.
uniform sampler3D Noise, Shape;
uniform mat4 InverseView;
uniform vec3 Camera, Sun, CloudLight, SkyLight;
uniform float SeaLevel, WeatherEvolution;
uniform vec2 RainSlant;
uniform vec2 WeatherPhase, PatchLargePhase, PatchSmallPhase;
uniform vec2 StormWeatherPhase, StormPatchLargePhase, StormPatchSmallPhase;
uniform vec2 BodyPhase, StormBodyPhase, DetailPhase, StormDetailPhase, StratusPhase, CirrusPhase;
uniform int SunSamples, RainEnabled;
#include "disturbance.glsl"
#include "storm_light.glsl"
#include "cloud_wind.glsl"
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
#include "cloud_forms.glsl"
#include "fallout.glsl"
#include "terrain_weather.glsl"
#include "rain_front.glsl"

// The low plume is part of the ordered ray, clipped by the same water,
// terrain and building depths as other weather. Never gate it on camera dose.
float falloutDust(vec3 p, float radial, vec4 site, float variation) {
    if (radial <= 0.0 || p.y >= 650.0) return 0.0;
    // Premultiplied terrain Y fades continuously to sea level outside the grids.
    float ground = SeaLevel + max(0.0, site.x - SeaLevel * site.w);
    float above = p.y - ground;
    // Follow the same broad base variation as the natural condensation deck.
    float ceiling = max(ground + 200.0, 340.0 + 145.0*variation);
    if (p.y >= ceiling) return 0.0;
    vec2 drift = p.xz + layerOffset(p.y);
    vec3 uvw = vec3(drift / 8000.0 + BodyPhase, (p.y-SeaLevel)/3100.0);
    vec2 swell = smoothNoise(uvw).rg;
    float eddy = smoothNoise(uvw*3.0 + vec3(.23,.42,.17)).b;
    float curl = .65 * (swell.r-.5) + .35 * (eddy-.5);
    // Break up the skirt within its smooth support. No height or radial step.
    float skirt = radial * (1.0 + (1.0-radial)*1.40*curl);
    float top = 130.0 + 30.0 * clamp(.65*radial + .35*swell.g + curl,0.0,1.0);
    float depth = smoothstep(SeaLevel-10.0,SeaLevel,p.y)
                * (1.0-smoothstep(8.0,top,above));
    // x2.5 at the core. Keep modulation subtle there so a patch of noise
    // cannot unexpectedly erase a nearby target. Let the margins fray.
    float low = .220 * skirt * depth * (1.0 + mix(.62,.18,radial)*curl);
    if (above <= 26.0) return low;
    // Sparse wind-sheared ash curtains occupy the gap to the low deck.
    // Stretch weather noise vertically, keeping wrapped XZ phases integral.
    vec2 fall = uvw.xy*4.0 + (above/8000.0)*vec2(.76,.28);
    float strand = smoothNoise(vec3(fall,uvw.z*.34+.33)).g;
    float plume = smoothstep(.20,.81,.62*strand + .38*swell.g);
    float band = smoothstep(26.0,115.0,above) * (1.0-smoothstep(ground+125.0,ceiling,p.y));
    return low + skirt*band*(.0038 + .0115*plume);
}

// Exact integral of smoothstep(4,6,distance). Only the viewing rays have
// a near clear region. The atlas still integrates the complete dust column.
float falloutPath(float t) {
    float u = clamp((t-4.0)*.5,0.0,1.0);
    return max(0.0,t-6.0) + u*u*u*(2.0-u);
}
float viewDensity(float d, float dustFraction, float t, float ds) {
    if (t >= 6.0 || dustFraction <= 0.0) return d;
    float fraction = (falloutPath(t+ds) - falloutPath(t))/max(ds,.00001);
    return d * mix(1.0,clamp(fraction,0.0,1.0),dustFraction);
}

// Pass the dust fraction and broad deck weight to lighting, so neither the
// sun cone nor the scattering calculation has to rediscover the material.
float cloudMedium(vec3 p, vec4 w, vec2 extras, bool detail, out vec2 ash) {
    ash = vec2(0.0);
    vec2 bounds=weatherHeightBounds();
    if (p.y<=bounds.x || p.y>=bounds.y) return 0.0;
    vec2 cover = falloutCover(p);
    float d = falloutSky(p,w,extras.x,cover.y,detail);
    if (p.y<1030.0) d=max(d,frontalCloud(p,w,extras.y,detail));
    vec4 site = vec4(0.0);
    if (p.y<650.0 && (w.y>=.22 || cover.x>0.0)) site=terrainSite(p);
    // A storm already has a rain curtain and a distance veil. Reduce only
    // the overlapping low mist, leaving dry valley banks and ridge caps intact.
    float wetMist = 1.0 - .55*smoothstep(.32,.88,extras.y);
    if (p.y<650.0) d=max(d,terrainWeather(p,w,detail,wetMist,site));
    float h = (p.y - (SeaLevel - 12.0))/112.0;
    if (h>0.0 && h<1.0) {
        float humidity=smoothstep(.62,.82,w.y)*(1.0-.7*w.z);
        d=max(d,humidity*.021*wetMist*smoothstep(0.0,.12,h)*(1.0-smoothstep(.25,1.0,h)));
    }
    float dust = falloutDust(p,cover.x,site,w.w);
    ash = vec2(dust/max(.0001,d+dust),cover.y);
    return disturbedCloud(p,d,dust);
}

float cloudMedium(vec3 p, vec4 w, vec2 extras, bool detail) {
    vec2 unused;
    return cloudMedium(p,w,extras,detail,unused);
}

float density(vec3 p,vec4 weather,float stormVariation,bool detail) {
    float rain = regionalRain(weather.xy);
    if (p.y<1030.0 && weather.z>rain) {
        vec4 front=smoothNoise(vec3(p.xz/(96000.0*STORM_HORIZONTAL_SCALE)+StormWeatherPhase,
                                   0.17+WeatherEvolution));
        rain=max(rain,weather.z*regionalRain(front.xy));
    }
    return cloudMedium(p,weather,vec2(stormVariation,rain),detail);
}
// Rain curtains use cheap single-scattering extinction, not five cloud shadow probes per rain sample.
float rainExtinction(vec3 p,vec4 weather,float rain,float distance){
    if(RainEnabled==0)return 0.0;
    if(distance<=24.0)return 0.0; // Fine drops fade at 20..32, mist starts under their tail.
    if(rain<.01 || p.y<SeaLevel-12.0)return 0.0;
    float base=180.0+weather.w*140.0,top=base+600.0+weather.z*1800.0;
    if(p.y>=top)return 0.0;
    float source=min(1.0,impulseAt(vec3(p.x,base+300.0,p.z)).x);
    float below=1.0-smoothstep(base,top,p.y);
    // The near instanced rain owns the first metres; indoors the scene surface ends before this volume starts.
    // Slanted streaks inherit the same large-scale source at the base.
    // Modulate extinction only: dry columns never start raining.
    float curtain=1.0;
    if (distance<12000.0 && rain>.12) {
        vec2 tilted=p.xz - RainSlant*(p.y-base);
        vec2 uv=(tilted/900.0+DetailPhase)*vec2(2.0,1.0);
        float veil=smoothNoise(vec3(uv,0.48)).g;
        curtain=mix(.58,1.42,veil);
        curtain=mix(curtain,1.0,smoothstep(4500.0,12000.0,distance));
    }
    return rain*curtain*mix(.65,1.45,smoothstep(.20,.90,rain))*source*below*smoothstep(24.0,136.0,distance)*mix(.00012,.00035,weather.z);
}
#include "cloud_light.glsl"
#include "cloud_distance.glsl"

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
    // No hidden second sky pass. One ordered ray, one moment, one actual depth
    // limit across vanilla, DH and the terrain mesh, even at the far transition.
    float shaftStart=t;
    vec3 shadowCache=vec3(-1.0);
    for (int i = 0; i < 192; ++i) {
        if (t >= min(finish, CLOUD_DETAIL_END) || trans < 0.015) break;
        float fineStep = clamp(6.0 + t * 0.008, 6.0, 48.0);
        // Shallow fog and drizzle have a slow extinction gradient. Keep the
        // first metres and every cloud boundary at full sampling density.
        if (!searching && t<shadowCache.x && shadowCache.y>0.0 && shadowCache.y<.08)
            fineStep+=smoothstep(28.0,135.0,t)*9.0;
        float stepSize = min(min(finish,CLOUD_DETAIL_END) - t, fineStep * (searching ? 4.0 : 1.0));
        float sampleT = t + stepSize * jitter;
        vec3 point = Camera + ray * sampleT;
        vec2 stormExtras;
        vec4 weather = weatherAt(point, stormExtras);
        vec2 ash;
        float d = cloudMedium(point,weather,stormExtras,sampleT < 8200.0,ash);
        d = viewDensity(d,ash.x,t,stepSize);
        // Discover with coarse steps, then revisit that interval at fine spacing. This keeps
        // the first illuminated edge sharp instead of hiding coarse integration with blur.
        if (searching && d > 0.002) { searching = false; emptySteps = 0; continue; }
        if (d <= 0.002) shadowCache.x = -1.0; // Never reuse lighting across a clear gap.
        float rain=rainExtinction(point,weather,stormExtras.y,sampleT);
        float beam=addBeam(point,ray,sampleT,weather,d,t+stepSize,shaftStart,sum,trans);
        moment+=beam*sampleT;
        weight+=beam;
        if (d > 0.002 || rain > 0.000001) {
            float cloudK=d>.002?d*.06:0.0;
            if(cloudK>0.0)emptySteps=0;else if(++emptySteps>=6)searching=true;
            float extinction=cloudK+rain;
            vec3 cloudLight=cloudK>0.0?litCloud(point,weather,stormExtras.x,d,scatter,sampleT,ash,shadowCache):vec3(0);
            vec3 light=(cloudK*cloudLight+rain*rainAtRange(sampleT))/extinction;
            float alpha = 1.0 - exp(-extinction * stepSize);
            float contribution = trans * alpha;
            sum += contribution * light;
            moment += contribution * sampleT;
            weight += contribution;
            trans *= 1.0 - alpha;
        } else if (++emptySteps >= 6) searching = true;
        t += stepSize;
    }
    if (t<finish && trans>=.015)
        distantClouds(ray,finish,jitter,scatter,t,sum,trans,moment,weight);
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

