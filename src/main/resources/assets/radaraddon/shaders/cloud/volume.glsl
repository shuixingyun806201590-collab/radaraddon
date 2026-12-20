// Shared by the interleaved trace and exact silhouette rescue; output is premultiplied.
uniform sampler3D Noise, Shape;
uniform mat4 InverseView;
uniform vec3 Camera, Sun, CloudLight, SkyLight;
uniform float SeaLevel, WeatherEvolution;
uniform vec2 RainSlant;
uniform vec4 Cyclone; // camera-relative xz, condensation, phase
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
    float age=fract(3.0*(.17+WeatherEvolution)+front.a);
    float life=smoothstep(.02,.20,age)*(1.-smoothstep(.38,.96,age));
    float storm = smoothstep(STORM_FORMATION_START, STORM_FORMATION_FULL, front.r+.09*life-.065);
    stormExtras = vec2(front.b, max(regionalRain(field.rg), storm * regionalRain(vec2(1.,front.g))));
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
#include "terrain_weather.glsl"
#include "rain_front.glsl"

// The condensation deck is part of the same density field used by light,
// shadow, the transparent prefix and the silhouette recovery pass.
float cloudMedium(vec3 p, vec4 w, vec2 extras, bool detail) {
    vec2 bounds=weatherHeightBounds();
    if (p.y<=bounds.x || p.y>=bounds.y) return 0.0;
    float d = detail ? skyForms(p,w,extras.x,true) : distantSkyForms(p,w,extras.x);
    if (p.y<1030.0) d=max(d,frontalCloud(p,w,extras.y,detail));
    if (p.y<650.0) d=max(d,terrainWeather(p,w,detail));
    float h = (p.y - (SeaLevel - 12.0))/112.0;
    if (h>0.0 && h<1.0) {
        float humidity=smoothstep(.62,.82,w.y)*(1.0-.7*w.z);
        d=max(d,humidity*.021*smoothstep(0.0,.12,h)*(1.0-smoothstep(.25,1.0,h)));
    }
    // Rotating wall cloud and a tapered, wandering condensation funnel.
    // Keep the expensive helical detail inside the narrow active column.
    if(Cyclone.z>.025 && p.y<720. && p.y>=SeaLevel-2.) {
        vec2 radial=p.xz-Cyclone.xy;
        if(dot(radial,radial)<1200.*1200.) {
            float h=clamp((p.y-SeaLevel)/240.,0.,1.);
            float f=Cyclone.w;
            radial-=vec2(38.*h+16.*sin(f+5.*h),15.*sin(f-3.*h)+46.*h*h);
            float r=length(radial);
            float angle=atan(radial.y,radial.x+.001)-f+2.*h;
            float wall=smoothstep(105.,330.,p.y)*(1.-smoothstep(430.,700.,p.y));
            float spiral=sin(3.*angle+.016*r);
            float flare=1.-smoothstep(.0,.19,h);
            float radius=(18.+148.*h*h*h+22.*flare+6.*spiral+3.*sin(f+angle*7.))*Cyclone.z;
            float arms=wall*(1.-smoothstep(180.,920.,r))*(.6+.4*spiral);
            float skirt=1.-smoothstep(.58,1.16,r/max(4.,radius));
            float grain=textureLod(Shape,vec3(radial*.0025+vec2(cos(f),sin(f))*.08,h-.1*sin(f)),0.).g;
            float filament=(1.-smoothstep(.72,1.65,r/max(4.,radius)))*smoothstep(-.24,.97,sin(angle*5.+h*12.+grain*9.));
            float funnel=(.86*skirt+.36*filament)*smoothstep(1.-Cyclone.z-.17,1.-Cyclone.z+.09,h+.07)*(1.-smoothstep(490.,690.,p.y));
            float spray=flare*(1.-smoothstep(20.,105.,r))*smoothstep(.14,.6,grain);
            d=max(d,Cyclone.z*(.32+.95*grain)*(.84*funnel+.17*arms+.19*spray));
        }
    }
    return d>0.0 ? clamp(d*impulseAt(p).x,0.0,1.0) : 0.0;
}

float density(vec3 p,vec4 weather,float stormVariation,bool detail) {
    float rain = regionalRain(weather.xy);
    if (p.y<1030.0 && weather.z>rain) {
        vec4 front=smoothNoise(vec3(p.xz/(96000.0*STORM_HORIZONTAL_SCALE)+StormWeatherPhase,
                                   0.17+WeatherEvolution));
        rain=max(rain,weather.z*regionalRain(vec2(1.,front.g)));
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
    return rain*curtain*mix(.65,1.45,smoothstep(.20,.90,rain))*source*below*smoothstep(24.0,96.0,distance)*mix(.00012,.00035,weather.z);
}
#include "cloud_light.glsl"
#include "cloud_distance.glsl"

vec4 traceCloudPrepared(vec3 ray, float scene, vec2 samplePixel, out float mean) {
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
    // A ray is revisited only once per lattice cycle. A new random offset
    // each visit makes small wisps blink even when the medium is stationary.
    float jitter = mix(.5, float(seed & 0x00ffffffu) / 16777216.0, .45);
    float t = start;
    bool searching = true;
    int emptySteps = 0;
    float scatter = 0.8 * phase(dot(ray, Sun), 0.55) + 0.2 * phase(dot(ray, Sun), -0.20);
    // No hidden second sky pass. One ordered ray, one moment, one actual depth
    // limit across vanilla, DH and the terrain mesh, even at the far transition.
    float shaftStart=t;
    float coarse=SunSamples>=4?1.:SunSamples==3?1.43:1.7;
    vec3 shadowCache=vec3(-1.0);
    for (int i = 0; i < 192; ++i) {
        if (t >= min(finish, CLOUD_DETAIL_END) || trans < 0.015) break;
        float fineStep = clamp(6.0 + t * 0.008, 6.0, 48.0);
        float stepGain=mix(1.,coarse,smoothstep(80.,760.,t));
        fineStep*=searching ? stepGain : mix(1.,stepGain,.52);
        // Shallow fog and drizzle have a slow extinction gradient. Keep the
        // first metres and every cloud boundary at full sampling density.
        if (!searching && t<shadowCache.x && shadowCache.y>0.0 && shadowCache.y<.08)
            fineStep+=smoothstep(28.0,135.0,t)*(SunSamples>=4?9.:21.);
        float stepSize = min(min(finish,CLOUD_DETAIL_END) - t, fineStep * (searching ? 4.0 : 1.0));
        // Narrow discovery jitter when the step exceeds a wisp.
        float sampleT = t + stepSize * mix(.5,jitter,searching?.065:mix(.32,.14,smoothstep(1650.,6150.,t)));
        vec3 point = Camera + ray * sampleT;
        vec2 stormExtras;
        vec4 weather = weatherAt(point, stormExtras);
        float d = cloudMedium(point,weather,stormExtras, sampleT < 8200.0);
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
            vec3 cloudLight=cloudK>0.0?litCloud(point,weather,stormExtras.x,d,scatter,sampleT,shadowCache):vec3(0);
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

vec4 traceCloud(vec2 sampleUV, vec2 samplePixel, out float mean, out float scene) {
    vec3 eyeRay = cloudEyeRay(sampleUV);
    vec3 ray = normalize(mat3(InverseView) * eyeRay);
    // All terrain beyond the integration range is equivalent to sky. Keep metadata in ray
    // distance too, so a thin distant horizon does not reject every upsampling neighbour.
    // The compositor already has this distance; its rescue calls the prepared entry
    // directly instead of reading the three depth sources and inverting the ray again.
    scene = cloudSceneDistance(sampleUV, eyeRay);
    return traceCloudPrepared(ray, scene, samplePixel, mean);
}

