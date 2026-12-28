#version 150
uniform mat4 InvAir;
uniform vec4 AirParams;
uniform vec3 AirFog;
uniform vec3 AirSun;
uniform vec3 PlanetGeo; // camera XZ in million blocks, enabled
uniform vec2 AirPlanet; // curvature coefficient, flat-region start (blocks)
uniform vec4 OuterCloud;
uniform vec3 OuterCloudLight;
uniform sampler2D MacroMap;
uniform float MacroSea;
uniform vec4 MacroMapParams; // camera relative to map origin, inverse extent, inner radius
in vec2 ndc;
out vec4 fragColor;

// Low-cost curved exponential atmosphere. Match the artistic horizon dip,
// rather than assuming the rendered planet uses the real Earth's radius.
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

float cloudHash(vec2 c) {
    c = mod(c, 64.0);
    return fract(sin(dot(c, vec2(127.1, 311.7))) * 43758.5453);
}
float cloudValueQ(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    return mix(mix(cloudHash(i), cloudHash(i + vec2(1.0, 0.0)), f.x), mix(cloudHash(i + vec2(0.0, 1.0)), cloudHash(i + vec2(1.0, 1.0)), f.x), f.y);
}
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
        oldCover = smoothstep(0.44, 0.60, n);
    }
    if (highAir <= 0.0) return oldCover;
    // 24 km weather systems, 8 km groups, 3 km cloud banks, 1.5 km details.
    vec2 highW = w + CloudMacroOffset;
    float macro = cloudPeriodic(highW / 24000.0 + vec2(9.0,23.0), 128.0);
    float group = cloudPeriodic(highW / 8000.0 + vec2(31.0,7.0), 384.0);
    float bank = cloudPeriodic(highW / 3000.0, 1024.0);
    float detail = cloudPeriodic(highW / 1500.0 + vec2(17.0,5.0), 2048.0);
    float density = 0.42*macro + 0.32*group + 0.19*bank + 0.07*detail;
    float cluster = smoothstep(0.48,0.66,density) * smoothstep(0.30,0.55,macro);
    return mix(oldCover, cluster, highAir);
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
    if (cap <= params.w) return base;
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

vec3 solarLayer(vec3 ray, vec3 sun, float h, float dip, float dry) {
    float d = dot(ray,sun);
    // Keep the legacy square orientation on the normal solar orbit.
    // A pole direction parallel to Z has no XY tangent; select a safe
    // orthogonal axis there. Bound the projection even on back-facing
    // fragments so neighbouring derivative lanes remain finite.
    vec3 axis = abs(sun.z) > 0.9999 ? vec3(0.0,1.0,0.0) : vec3(0.0,0.0,1.0);
    vec3 side = normalize(cross(axis,sun));
    vec3 up = cross(sun,side);
    vec2 uv = vec2(dot(ray,side),dot(ray,up))/max(d,0.25);
    float edge = max(abs(uv.x),abs(uv.y));
    float aa = clamp(fwidth(edge),0.001,0.008);
    float core = 1.0-smoothstep(0.037-aa,0.037+aa,edge);
    float rr = length(uv);
    float inner = exp(-rr*rr/0.0032);
    float outer = exp(-rr*rr/0.025);
    vec2 a = abs(uv);
    // Analytic pixel footprint: keep narrow rays stable during camera roll
    // and FOV changes rather than aliasing into square bloom bands.
    float px = clamp(max(length(dFdx(uv)),length(dFdy(uv))),0.0001,0.015);
    float mainW = max(0.0045,px*0.75), diagW = max(0.006,px);
    float primary = exp(-min(a.x,a.y)/mainW-rr/0.135) * (0.0045/mainW);
    float secondary = exp(-abs(a.x-a.y)/diagW-rr/0.082) * (0.006/diagW);
    float rays = (0.47*primary+0.21*secondary)*smoothstep(0.025,0.055,rr);
    float sunAlt = asin(clamp(sun.y,-1.0,1.0));
    float sunAbove = sunAlt+dip;
    // The limb can retain a long optical column even high above the
    // atmosphere. Use it to color and narrow the diffuse halo, rather
    // than making the sun uniformly orange or blue at a fixed height.
    float air = 1.0-exp(-0.12*airColumn(h,dip,sunAlt));
    float halo = (0.30+0.18*air)*inner+(0.022+0.073*air)*outer;
    float rayAbove = asin(clamp(ray.y,-1.0,1.0))+dip;
    // Clip the disc per ray. Do not fade the whole square when its centre
    // touches the tangent; the upper part remains visible as it sets.
    float horizonAA = clamp(fwidth(rayAbove),0.0005,0.006);
    float unoccluded = smoothstep(-horizonAA,horizonAA,rayAbove);
    float haloVisible = smoothstep(-0.095,0.02,sunAbove);
    float amount = smoothstep(0.75,0.85,d)*unoccluded*dry;
    float warm = air*(1.0-smoothstep(0.02,0.42,sunAbove));
    vec3 tint = mix(vec3(0.98,0.98,1.0),vec3(1.0,0.64,0.30),warm);
    vec3 coreTint = mix(vec3(1.0),vec3(1.0,0.91,0.72),warm*0.65);
    // Directional rays are analytic, bounded and have no ring/flare texture.
    return amount*(coreTint*core+tint*(1.0-core)*clamp((halo+rays)*haloVisible,0.0,1.0));
}

float airDither(vec2 p) {
    vec2 q = mod(floor(p),4.0);
    float x = q.x, y = q.y;
    float lo = mod(x,2.0)*2.0+mod(x+y,2.0);
    float hi = floor(x/2.0)*2.0+mod(floor(x/2.0)+floor(y/2.0),2.0);
    return ((4.0*lo+hi+0.5)/16.0-0.5)/255.0;
}
void main() {
    vec4 q = InvAir * vec4(ndc, 0.0, 1.0);
    float len2 = dot(q.xyz, q.xyz);
    if (!(len2 > 1e-12)) discard;
    vec3 ray = q.xyz * inversesqrt(len2) * (q.w < 0.0 ? -1.0 : 1.0);
    float elev = asin(clamp(ray.y, -1.0, 1.0));
    float above = elev + AirParams.y;
    float h = max(0.0, AirParams.x), dry = AirParams.w;
    float sunLen2 = dot(AirSun,AirSun);
    vec3 sun = sunLen2 > 1e-12 ? AirSun*inversesqrt(sunLen2) : vec3(0.0,-1.0,0.0);
    vec3 c = atmosphereColour(h, AirParams.y, elev, AirFog, ray, sun, dry);
    vec3 surfaceFog = mix(c,AirFog,smoothstep(0.12,0.50,sun.y));
    c = planetSurface(c,surfaceFog,ray,sun,h,AirParams.y,elev,AirPlanet.x,AirPlanet.y);
    c = macroSurface(c,surfaceFog,ray,sun,h,AirParams.y,AirPlanet.x,AirPlanet.y);
    c = outerCloudColour(c, surfaceFog, ray, AirPlanet.x, AirPlanet.y, OuterCloud, OuterCloudLight);
    vec3 solar = solarLayer(ray,sun,h,AirParams.y,dry);
    c = c+(1.0-c)*solar;
    float a = AirParams.z * atmosphereOpacity(elev,AirParams.y,sun.y);
    c += vec3(airDither(gl_FragCoord.xy)*smoothstep(0.015,0.08,max(c.r,max(c.g,c.b)))*(1.0-max(solar.r,max(solar.g,solar.b))));
    fragColor = vec4(clamp(c, 0.0, 1.0), clamp(a, 0.0, 1.0));
}
