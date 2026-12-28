#version 330 core
#include "pack_ray.glsl"
#include "cloud_wind.glsl"
#include "storm_light.glsl"
in vec2 uv;
out vec4 field;
uniform sampler3D Shape;
uniform vec4 Wind;
uniform vec2 MacroWind;
uniform sampler3D Noise;
uniform vec3 Sun;
uniform vec2 WeatherPhase, StormWeatherPhase, RainSlant;
uniform float WeatherEvolution, SeaLevel;
uniform int RainEnabled;
#define BodyPhase Wind.xy
#include "regional_field.glsl"
#include "disturbance.glsl"
#include "rain_body.glsl"

// Matching Cumulus' cloud_forms.glsl normalizedShape and cellular erosion.
// Fixed world-space periods and Y shear keep all samples coherent in flight.
float body(vec3 coord, float lod) {
    vec4 n = textureLod(Shape, coord, lod);
    float cells = dot(n.gba, vec3(.625,.25,.125));
    return (n.r + 1.0 - cells) / (2.0 - cells);
}

// Front-to-back optical integration. X and Y hold premultiplied ambient and
// sheet light, Z opacity. The fourth channel is reserved for the depth guide.
void integrate(inout vec3 result, vec3 ray, float reach, float rain, bool high) {
    if (reach <= 64.0) return;
    float base = high ? deckTop(rain) : Climate.w;
    float top = high ? Climate.w + 2590.0 : deckTop(rain);
    vec2 segment = slab(base, top, ray.y, reach);
    if (segment.y <= segment.x || result.z > .998) return;
    int steps = high ? 7 : 13;
    float height = top - base;
    float above = max(Climate.x, 0.0);
    float horizon = min(58000.0, 17600.0 + 3.5*above);
    // Near-biased sampling at grazing angles, stable from frame to frame.
    float span = min(segment.y-segment.x, horizon);
    float curve = .85*smoothstep(2300.0, 12000.0, span);
    float solar = clamp(Climate.y, -1.0, 1.0);
    vec3 lightDir = vec3(.022, .012+.022*max(0.0, solar), -.013);
    for (int i = 0; i < 13; ++i) {
        if (i >= steps || result.z > .998) break;
        float a = float(i)/float(steps), b = float(i+1)/float(steps);
        float ds = span*(b-a)*mix(1.0, b+a, curve);
        float t = segment.x + span*mix(a, a*a, curve) + .5*ds;
        vec3 p = vec3(0.0, CameraHeight, 0.0) + t*ray;
        float moisture=rain, floorY=base;
        // Connect the low deck to the storm *there*, even from a dry viewpoint.
        // No extra weather probes in the upper deck or beyond the storm range.
        if (RainEnabled!=0 && !high && t<4400.0) {
            vec2 extra;
            vec4 w=weatherAt(p,extra);
            float zone=1.0-smoothstep(3100.0,4400.0,t);
            moisture=mix(rain,extra.y*rainSource(p,rainBase(w)),zone);
            floorY=mix(base,rainBase(w),extra.y*zone);
        }
        float h = clamp((p.y-floorY)/height, 0.0, 1.0);
        float envelope = smoothstep(0.0,.20,h)*(1.0-smoothstep(.49,1.0,h));
        vec2 wind = p.xz + layerOffset(p.y);
        vec2 horizontal = wind/8000.0 + Wind.xy;
        if (high) horizontal = vec2(horizontal.y,-horizontal.x) + vec2(.19,.71);
        vec2 macroUV = wind / 24000.0 + MacroWind;
        float growth = smoothstep(.815,.954,body(vec3(macroUV.x, .22 + p.y/26000.0, macroUV.y),.5));
        vec3 q = vec3(horizontal.x, p.y/(high ? 9100.0 : 9400.0), horizontal.y);
        float lod = min(2.7, .74*log2(max(1.0, (ds+t*.003)/115.0)));
        float shape = body(q,lod);
        float threshold = (high ? .919 : .895) + .135*(1.0-envelope) - (high ? .030 : .081)*moisture
                        + .125*(.56-growth) + .045*smoothstep(.40,.95,h);
        float amount = shape - threshold;
        // Fine lobes erode only an occupied cell. Use the filtered mean at distance.
        if (amount > -.032 && t < 10000.0) {
            vec2 detail = wind/1800.0 + Wind.zw;
            float erosion = dot(textureLod(Shape, vec3(detail.x,p.y/1320.0,detail.y), lod+.35).gba,
                                vec3(.625,.25,.125));
            amount += .105*(erosion-.71)*(1.0-smoothstep(3800.0,10000.0,t));
        }
        float density = smoothstep(.0, .080, amount)*envelope;
        if (!high) density = mix(density, .36*envelope + .64*density, moisture*moisture);
        float flash = StormCount == 0 ? 0.0 : stormLighting(p).b;
        if (density < .0001 && flash < .001) continue;
        float radial = length(p.xz);
        float fade = (1.0-smoothstep(.29*horizon,horizon,radial)) * exp(-2.3*radial/horizon);
        float optical = (density*(high ? .0018 : .0064) + flash*.002) * ds * fade;
        float alpha = (1.0-result.z)*(1.0-exp(-min(optical, 12.0)))*smoothstep(64.0,130.0,reach);
        // Directional optical gradient at the sampled position, not a
        // camera-above/below test. The cloud underside therefore stays shaded.
        float shade = smoothstep(.845, .978, body(q+lightDir,lod));
        float light = mix(.61,1.06,h) + .25*(1.0-shade) - .15*density;
        light *= 1.0 - moisture*mix(.50,.16,h);
        result += alpha*vec3(light, 1.65*flash, 1.0);
    }
}

// Integrate the finite air column before (looking up) or after (looking
// down) the decks. A quadratic interval partition gives extra steps at
// the near end, without screen-space jitter or a separate history pass.
void downdraft(inout vec3 result, vec3 ray, float reach) {
    if (RainEnabled==0 || result.z>.998 || reach<=24.0) return;
    vec2 segment = slab(SeaLevel-12.0,435.0,ray.y,min(3800.0,reach));
    float from = max(segment.x,24.0);
    if (segment.y<=from) return;
    float span = segment.y-from;
    float hitY = CameraHeight+ray.y*reach;
    float curvature=.88*smoothstep(160.0,2000.0,span);
    // 4 short-ray steps and up to 12 on the horizon. Interpolate the
    // final interval instead of changing all step locations at once.
    float count=4.0+8.0*smoothstep(0.0,3300.0,span);
    for (int i=0; i<12; ++i) {
        if (float(i)>=count || result.z>.998) break;
        float a=float(i)/count, b=min(1.0,float(i+1)/count);
        float ds=span*(b-a)*mix(1.0,a+b,curvature);
        float t=from+span*mix(a,a*a,curvature)+.5*ds;
        vec3 p=vec3(0.0,CameraHeight,0.0)+ray*t;
        vec2 extra;
        vec4 weather=weatherAt(p,extra);
        float base=rainBase(weather), rain=extra.y;
        if (rain<=.001 || p.y>=base+115.0) continue;
        // No pack-side chunk/height probes. Blend the sea datum into the
        // actual depth hit only in the last metres before a land or water hit.
        float surface=rainFloor(vec4(0.0),hitY,reach-t);
        float k=rainBody(p,weather,rain,t,surface)*(1.0-smoothstep(base,base+115.0,p.y));
        k*=rainSource(p,base)*(1.0-smoothstep(2600.0,3800.0,t));
        float alpha=(1.0-result.z)*(1.0-exp(-k*ds));
        float glow=StormCount>0 ? stormLighting(p).b : 0.0;
        result+=alpha*vec3(rainShade(ray,rain),.84*glow,1.0);
    }
}

void main() {
    vec3 ray;
    float reach;
    field = vec4(0.0);
    if (!packRay(uv,ray,reach)) return;
    vec3 result = vec3(0.0);
    float rain = clamp(Climate.z,0.0,1.0);
    // The upper deck comes first when looking down. A camera inside a
    // volume integrates from the eye, including a ray parallel to the deck.
    // In the transition at cloud base both media can be present. Swapping
    // two opaque layers at ray.y == 0 would paint a horizontal seam in flight.
    // Trace each interval once and mix their premultiplied front-to-back
    // orders only for grazing rays inside this overlap.
    float lowWeight=smoothstep(170.0,235.0,CameraHeight);
    float overhead=1.0-smoothstep(340.0,435.0,CameraHeight);
    float rainFirst=mix(1.0,smoothstep(-.105,.105,ray.y),lowWeight)*overhead;
    vec3 overlap=vec3(0.0);
    downdraft(overlap,ray,reach);
    if (rainFirst==1.0) result=overlap;
    integrate(result,ray,reach,rain,ray.y < 0.0);
    integrate(result,ray,reach,rain,ray.y >= 0.0);
    if (rainFirst<1.0) {
        result.xy=result.xy*(1.0-overlap.z*rainFirst)+overlap.xy*(1.0-result.z*(1.0-rainFirst));
        result.z+=(1.0-result.z)*overlap.z;
    }
    result.z+=(1.0-result.z)*rainShadow(vec3(0.0,CameraHeight,0.0)+ray*reach,reach);
    if (!any(isnan(result)) && !any(isinf(result))) field = vec4(result,reach);
}
