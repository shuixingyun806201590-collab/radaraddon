// Shared below-cloud medium. XZ is relative to the eye, Y is world height.
// Both paths get moisture from weatherAt(), never from rain at the observer.
float rainBase(vec4 weather) { return 180.0 + weather.w*140.0; }

// Matching RegionalWeatherAccess.sample: evaluate the bounded pressure
// history at the source, not at the camera or on an arbitrary ground tile.
float rainSource(vec3 p, float base) {
    if (ImpulseCount==0) return 1.0;
    return min(1.0,impulseAt(vec3(p.x,base+300.0,p.z)).x);
}

// Recover ground height from the same preweighted terrain lattice as low
// fog. Beyond it, fade in the actual depth hit only near its location. A
// distant mountain must not lift the downdraft over the intervening ocean.
float rainFloor(vec4 site, float hitY, float toHit) {
    float local = max(0.0,site.x - site.w*SeaLevel);
    float hit = clamp(hitY-SeaLevel,0.0,285.0)*(1.0-smoothstep(5.0,175.0,toHit));
    return SeaLevel + max(local,hit);
}

// Metric extinction (1/block). The downdraft spreads into the thin edges
// of the same front: no misplaced drops or independent dry weather cells.
float rainBody(vec3 p, vec4 weather, float rain, float r, float surface) {
    float base = rainBase(weather);
    vec2 tilted = p.xz - RainSlant*(p.y-base);
    // Smooth, advected ~250 m billows, with slower vertical decorrelation.
    // Never stretch the high-frequency near-drop noise into vertical rails.
    vec2 q = tilted/8000.0 + BodyPhase;
    vec2 swell = smoothNoise(vec3(q, .41 + p.y/6800.0)).rg;
    float above = p.y - surface;
    float foot = 1.0 - smoothstep(1.5, 31.0+14.0*swell.y, above);
    float wet = smoothstep(.14,.96,rain);
    float spread = rain + foot*(1.0-rain)*smoothstep(.01,.52,rain)*.48;
    float core = mix(.00018,.0028,wet) + .00084*wet*weather.z;
    float opacity = spread * (core + .00122*foot*smoothstep(.10,.72,spread));
    // At grazing angles the near rain owns the first metres. Strong local
    // columns close the remaining gap more quickly than a tenuous fringe.
    float nearWeight = smoothstep(mix(30.0,24.0,wet),mix(60.0,46.0,wet),r);
    return opacity * nearWeight * mix(.64,1.36,swell.x)
         * smoothstep(SeaLevel-12.0,SeaLevel-1.0,p.y);
}

// A broad forward Mie lobe, filtered out by multiple scattering in the core.
// Analytic scale is shared between display-space pack and linear cloud light.
float rainShade(vec3 ray, float rain) {
    float facing = max(0.0, dot(ray,Sun));
    float phaseTerm = inversesqrt(1.4225 - 1.30*facing);
    float fringe = (1.0 - smoothstep(.14,.76,rain))*smoothstep(-.08,.22,Sun.y);
    return mix(.72,.315,smoothstep(.10,.92,rain))
         + .023*fringe*phaseTerm*phaseTerm*phaseTerm;
}

// Shadow *behind* the volume on the nearest valid depth only, equally for
// land and water. No dimming on nearby gear, sky or the orbital panorama.
float rainShadow(vec3 surface, float r) {
    if (RainEnabled == 0 || r < 38.0 || r > 3800.0 || surface.y > 365.0 || Sun.y < -.08) return 0.0;
    vec2 extra;
    vec4 w = weatherAt(surface,extra);
    return .245*smoothstep(.15,.9,extra.y*rainSource(surface,rainBase(w)))*smoothstep(-.08,.22,Sun.y)
        * (1.0-smoothstep(rainBase(w),rainBase(w)+45.0,surface.y))
        * smoothstep(38.0,145.0,r)*(1.0-smoothstep(2650.0,3800.0,r));
}
