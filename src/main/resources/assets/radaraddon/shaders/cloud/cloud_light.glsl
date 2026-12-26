// One light model for the eye ray, silhouette recovery and transparent prefixes.
// The shadow atlas is the already-complete front generation. Merely including it
// does not require a new texture unit or a pass for the prefix/cache programs.
#include "ground_shadow.glsl"

vec3 cloudSunTint(float altitude) {
    return mix(vec3(1.00,0.48,0.24), vec3(1.00,0.975,0.93), smoothstep(0.015,0.38,altitude));
}

vec3 rainLighting() {
    float twilight = smoothstep(-0.06,0.04,Sun.y) * (1.0-smoothstep(0.04,0.32,Sun.y));
    vec3 rain = mix(CloudLight*vec3(0.36,0.42,0.50),SkyLight,0.42);
    return rain + CloudLight * vec3(0.11,0.044,0.009)*twilight;
}

float phase(float cosine, float g) {
    return (1.0-g*g) / pow(max(1.0+g*g-2.0*g*cosine,0.001),1.5);
}

// Two broader, less directional lobes retain light in the shadowed core. This
// approximates successive scattering orders using a single path to the sun.
// Keep this independent of noise and density so distant clouds can use it too.
vec3 cloudRadiance(float altitude, float storm, float d, float scatter, float shadow) {
    float h = clamp((altitude-210.0)/mix(840.0,2540.0,storm),0.0,1.0);
    // High cloud tops catch the sinking sun a little longer than their bases.
    float solar = Sun.y + 0.054*sqrt(clamp(altitude/3200.0,0.0,1.0));
    float daylight = smoothstep(-0.075,0.09,solar);
    vec3 tint = cloudSunTint(solar);
    float sunset = 1.0-smoothstep(0.03,0.32,solar);

    vec3 through = exp(-shadow*vec3(0.073,0.023,0.006));
    float powder = 1.0-exp(-d*25.0);
    float forward = smoothstep(0.75,5.9,scatter);
    float thinEdge = 1.0-smoothstep(0.012,0.14,d);

    // Cool diffuse light from above, plus a weak warm ground return at the
    // base. Thunderheads absorb more skylight and have a darker underside.
    vec3 sky = mix(vec3(0.072,0.105,0.161),vec3(0.200,0.246,0.318),h);
    sky *= (1.0-0.57*storm)*(0.78+0.22*powder);
    vec3 bounce = vec3(0.044,0.037,0.032)*(1.0-h)*(1.0-0.7*storm);
    vec3 fill = sky*(0.46+daylight*0.54) + bounce*daylight;
    float crown = smoothstep(0.08,0.88,h);
    float direct = through.x*(0.45+1.12*scatter)*(0.60+0.40*powder)*(0.60+0.71*crown);
    float diffuse = (through.y*(0.21+0.06*scatter)+through.z*0.13)*(0.41+0.59*crown);
    vec3 energy = fill + daylight*(tint*direct + mix(tint,vec3(1.0),0.20)*diffuse);
    // Compress the cloud interior before introducing the forward-scattering
    // fringe. Saturating the interior first erases the silhouette of the sun.
    vec3 colour = 1.115*pow(energy/(energy+0.38),vec3(0.70));
    float rim = forward*thinEdge*through.y;
    colour *= mix(vec3(1.0),tint,daylight*sunset*(0.17+0.40*through.y));
    colour += daylight*tint*rim*0.18;
    return CloudLight*colour;
}

// Sample-space soot absorption. Tint incoming skylight at the scattering point,
// not by the observer's dose. Sun visibility stays spatial even in a dense core.
void falloutScattering(vec3 point, float d, float shadow, inout vec3 light, inout vec3 sky) {
    float weight = falloutWeight(point);
    if (weight <= .001) return;
    float cover = smoothstep(.0,.20,weight);
    float daylight = smoothstep(-.075,.09,Sun.y);
    float depth = 1.0-exp(-d*6.1-shadow*.023);
    float rim = (1.0-depth)*(.64+.36*(1.0-weight));
    float height = smoothstep(90.0,470.0,point.y-SeaLevel);
    vec3 floorLight = vec3(.055,.050,.046);
    vec3 amber = vec3(.39,.264,.118)*rim;
    vec3 lead = vec3(.29,.32,.38)*exp(-.79*depth);
    vec3 scatter = light*lead + CloudLight*amber*daylight;
    scatter += floorLight + vec3(.068,.058,.053)*daylight*height;
    // Diffuse ground return through the thinner parts of the scud. The cool
    // leeward folds and suspended amber dust survive after direct sun fades.
    float fold = smoothstep(.20,.86,weight) * (1.0-smoothstep(0.0,.43,d));
    float bounce = (1.0-height)*fold;
    scatter += mix(vec3(.228,.183,.140),vec3(.33,.26,.164),daylight)*bounce;
    scatter += (1.0-daylight)*mix(vec3(.088,.116,.163),vec3(.145,.119,.075),height)*rim;
    light = mix(light,scatter,cover);
    vec3 dust = max(floorLight,SkyLight*vec3(.49,.39,.30));
    sky = mix(sky,dust,cover);
}

// One small cache per view ray. In sustained fog the lighting envelope
// changes much more slowly than extinction. Never share across pixels,
// frames, silhouette re-traces or a change of cloud structure.
vec3 cloudLighting(vec3 point,vec4 weather,float stormVariation,float d,
                   float scatter,float distance,inout vec3 cache) {
    if (distance>=cache.x || abs(cache.y-d)>.16 || (d<.09)!=(cache.y<.09)) {
        float shadow=0.0;
        if (point.y<175.0 && d<.09 && GroundShadowReady!=0 && Sun.y>.08) {
            // Low mist receives the same filtered sunlight as the ground.
            vec2 projected=point.xz-Sun.xz*((point.y-GroundShadowHeights.x)/Sun.y);
            vec2 center=(projected+GroundShadowBounds.xy)/GroundShadowBounds.z;
            float inside=1.0-smoothstep(.75,1.0,max(abs(center.x),abs(center.y)));
            vec2 coord=shadowUv(center);
            float light=textureLod(GroundShadowMap,vec2(coord.x,coord.y/GroundShadowLayout.y),0.0).r;
            shadow=mix(28.0, -log(max(.012,light))*40.0, inside*GroundShadowBounds.w);
        } else {
            float offset=16.0, stride=48.0, mass=32.0;
            for (int s=0; s<SunSamples; ++s) {
                vec3 p=point+Sun*offset;
                if (p.y>3340.0 || p.y<SeaLevel-12.0) break;
                vec2 extras=vec2(stormVariation,regionalRain(weather.xy));
                vec4 local=weather;
                if(s>=3 || weather.z>.001) local=weatherAt(p,extras);
                // The shadow cone cannot resolve fine ice fibres or a second
                // terrain lookup. Use the same macro shape as the far tier.
                float occlusion=distantSkyForms(p,local,extras.x);
                if(p.y<1030.0) occlusion=max(occlusion,frontalCloud(p,local,extras.y,false));
                shadow+=disturbedCloud(p,occlusion,false)*mass;
                offset+=stride; stride*=2.0; mass*=2.0;
            }
        }
        cache=vec3(distance+mix(37.0,92.0,smoothstep(1500.0,7900.0,distance)),d,shadow);
    }
    float shadow=cache.z;
    vec3 light = cloudRadiance(point.y,weather.z,d,scatter,shadow);
    vec3 sky = SkyLight;
    falloutScattering(point,d,shadow,light,sky);
    light += vec3(1.0,0.86,0.66)*impulseAt(point).y + stormLighting(point);
    return mix(light,sky,1.0-exp(-distance*0.000055));
}

// A cheap altitude/density column for the skyline, without any secondary
// ray or texture read. Keep local flashes at both sides of the LOD blend.
vec3 farCloudLight(vec3 point, vec4 weather, float d, float scatter, float distance) {
    float height = smoothstep(230.0,mix(1120.0,2860.0,weather.z),point.y);
    float shadow = (1.0-height)*(26.0+weather.z*110.0) + min(d,1.0)*32.0;
    vec3 light = cloudRadiance(point.y,weather.z,d,scatter,shadow);
    vec3 sky = SkyLight;
    falloutScattering(point,d,shadow,light,sky);
    if (StormCount != 0) light += stormLighting(point);
    if (ImpulseCount != 0) light += vec3(1.0,0.86,0.66)*impulseAt(point).y;
    float haze = 1.0-exp(-min(distance,12000.0)*0.000055-max(0.0,distance-12000.0)*0.000023);
    return mix(light,sky,haze);
}

float beamTransmission(vec2 at) {
    vec2 uv = shadowUv(at);
    return textureLod(GroundShadowMap, vec2(uv.x,uv.y/GroundShadowLayout.y),0.0).r;
}

// Additive radiance per block in the lower atmosphere. Project each sample
// back along sunlight onto the lowest receiver plane; the bright parts line
// up with breaks in the same cloud cover that shadows the surface. Nearby
// transmission must be lower than at the centre. Evenly translucent stratus
// and fully clear air contribute no shafts, even with half-float rounding.
vec3 shaftLight(vec3 point, vec3 ray, float distance, vec4 weather) {
    if (GroundShadowReady == 0 || Sun.y <= 0.08 || distance >= 3200.0
            || point.y >= 780.0 || point.y < GroundShadowHeights.x) return vec3(0.0);
    vec2 projected = point.xz-Sun.xz*((point.y-GroundShadowHeights.x)/Sun.y);
    vec2 at = (projected+GroundShadowBounds.xy)/GroundShadowBounds.z;
    float edge = max(abs(at.x),abs(at.y));
    if (edge >= 0.72) return vec3(0.0);
    float direct = beamTransmission(at);
    if (direct <= 0.015) return vec3(0.0);
    vec2 side = vec2(-Sun.z,Sun.x)*inversesqrt(max(0.04,dot(Sun.xz,Sun.xz)));
    vec2 delta = side * (192.0/GroundShadowBounds.z);
    float surrounding = 0.5*(beamTransmission(at-delta)+beamTransmission(at+delta));
    float contrast = max(0.0,direct-surrounding-0.0005);
    float amplitude = direct * contrast * GroundShadowBounds.w;
    amplitude *= smoothstep(0.08,0.20,Sun.y)*(1.0-smoothstep(0.50,0.72,edge));
    amplitude *= smoothstep(22.0,110.0,distance)*(1.0-smoothstep(1600.0,3200.0,distance));
    amplitude *= (1.0-smoothstep(240.0,780.0,point.y))*(0.48+0.52*weather.y);
    float forward = max(0.0,dot(ray,Sun));
    return CloudLight*cloudSunTint(Sun.y)*amplitude*(0.000060+0.000170*forward*forward);
}
