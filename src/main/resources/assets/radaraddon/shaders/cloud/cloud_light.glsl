// One light model for the eye ray, silhouette recovery and transparent prefixes.
// The shadow atlas is the already-complete front generation. Merely including it
// does not require a new texture unit or a pass for the prefix/cache programs.
#include "ground_shadow.glsl"

float clampLight(float x){return clamp(x,0.,1.);}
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
    // Opposite the sun a thicker crown stays lit long after its base
    // has turned indigo. Avoid multiplying the whole sky by one orange tint.
    float openSun=exp(-shadow*.062);
    float reach=smoothstep(-.06,.145,solar);
    float evening=1.-smoothstep(.09,.38,solar);
    float energyAtEdge=clampLight(.21*crown+.71*openSun+.17*through.y);
    vec3 shade=mix(vec3(.38,.41,.55),vec3(.57,.63,.81),.17+.83*crown);
    vec3 alabaster=mix(shade,vec3(1.015,.996,.955),energyAtEdge);
    vec3 amber=mix(vec3(.265,.29,.41),vec3(.97,.61,.31),clampLight(.47*through.y+.36*crown));
    amber=mix(amber,vec3(1.058,.818,.354),energyAtEdge*reach);
    vec3 sculpt=mix(alabaster,amber,evening);
    sculpt*=1.-.33*storm*(1.-.72*crown);
    float rimBounce=powder*(1.-through.x)*through.z;
    sculpt+=vec3(.102,.089,.081)*rimBounce*(1.-evening);
    sculpt*=1.-.12*(1.-powder)*(1.-forward);
    float strength=daylight*(.77+.18*evening)*smoothstep(165.,370.,altitude);
    colour=mix(colour,sculpt,strength)+tint*rim*.075*daylight;
    // Vanilla has already coloured and dimmed CloudLight at sunset. Recover
    // the lit crowns only, keeping storm and night attenuation in the base.
    vec3 twilight=mix(CloudLight,sqrt(max(CloudLight,vec3(0.))),
            daylight*evening*(.33+.58*energyAtEdge)*(1.-.7*storm));
    return twilight*colour;
}

// One small cache per view ray. In sustained fog the lighting envelope
// changes much more slowly than extinction. Never share across pixels,
// frames, silhouette re-traces or a change of cloud structure.
vec3 cloudLighting(vec3 point,vec4 weather,float stormVariation,float d,
                   float scatter,float distance,inout vec3 cache) {
    if (distance>=cache.x || abs(cache.y-d)>.245 || (d<.09)!=(cache.y<.09)) {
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
            // Keep the last fine-tier tap near the same illuminated lobe as
            // balanced. Extending the cone darkens the whole lit face at dusk.
            float offset=16., stride=SunSamples>=4?27.:45., mass=SunSamples>=4?24.:34.;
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
                shadow+=occlusion*mass;
                if(shadow>210.)break;
                offset+=stride; stride*=SunSamples<4?3.2:2.; mass*=SunSamples<4?2.9:1.86;
            }
        }
        cache=vec3(distance+mix(55.0,135.0,smoothstep(1500.0,7900.0,distance)),d,shadow);
    }
    float shadow=cache.z;
    vec3 light = cloudRadiance(point.y,weather.z,d,scatter,shadow);
    light += vec3(1.0,0.86,0.66)*impulseAt(point).y + stormLighting(point);
    return mix(light,SkyLight,1.0-exp(-distance*0.000031));
}

// A cheap altitude/density column for the skyline, without any secondary
// ray or texture read. Keep local flashes at both sides of the LOD blend.
vec3 farCloudLight(vec3 point, vec4 weather, float d, float scatter, float distance) {
    float height = smoothstep(230.0,mix(1120.0,2860.0,weather.z),point.y);
    float shadow = (1.0-height)*(26.0+weather.z*110.0) + min(d,1.0)*32.0;
    vec3 light = cloudRadiance(point.y,weather.z,d,scatter,shadow);
    if (StormCount != 0) light += stormLighting(point);
    if (ImpulseCount != 0) light += vec3(1.0,0.86,0.66)*impulseAt(point).y;
    float haze = 1.0-exp(-min(distance,12000.0)*0.000055-max(0.0,distance-12000.0)*0.000023);
    return mix(light,SkyLight,haze);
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
