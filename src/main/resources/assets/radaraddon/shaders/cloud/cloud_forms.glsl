// Wind phases wrap in world coordinates. Only integer harmonics of a wrapped phase
// are safe here: stretching the coordinates by a weather value makes clouds jump
// every time the camera crosses a period. Use weather to change the envelope instead.
float formCells(vec4 n) { return dot(n.gba, vec3(0.625, 0.25, 0.125)); }
float normalizedShape(vec4 n) {
    float cells = formCells(n);
    return (n.r + 1.0 - cells) / (2.0 - cells);
}
float formVolume(vec2 uv, float y) {
    return normalizedShape(textureLod(Shape, vec3(uv.x, y, uv.y), 0.0));
}

// Inputs to body/deck shape sampling are already sheared. Undo that offset
// only for the camera-distance weight. At the marcher's 8.2 km hand-off the
// fine samples are exactly their proxy means, with no second density evaluation.
float formDetailWeight(vec3 sheared) {
    vec3 delta = sheared - Camera;
    delta.xz -= layerOffset(sheared.y);
    return 1.0 - smoothstep(5700.0 * 5700.0, 8200.0 * 8200.0, dot(delta, delta));
}
bool cloudBodyCouldContribute(float h, float cover, bool storm) {
    // Reject only outside the maximum condensation envelope. Patch relief and
    // erosion both vary continuously within that support.
    return cover > 0.001 && h > 0.0 && h < 1.0;
}
float cloudPatch(vec2 xz, vec2 largePhase, vec2 smallPhase) {
    return smoothNoise(vec3(xz/48000.0 + largePhase, 0.41)).r * 0.70
         + smoothNoise(vec3(xz/20000.0 + smallPhase, 0.61)).g * 0.30;
}

// A single sloping plume from base to anvil. Keep the condenser, threshold and
// the two sampled coordinates in sync with StormCloudFootprint.density.
// The storm *region* remains 4x wider. Harmonic 4 restores a ~1.25 km updraft
// scale inside it. No separate pancake hovering above the middle of the cloud.
float stormThreshold(float h, float cover, float growth) {
    float foot = 0.19 * (1.0 - smoothstep(0.0, 0.15, h));
    float waist = 0.028 * smoothstep(0.16, 0.53, h);
    float fan = smoothstep(0.56, 0.82, h);
    // Calvus grows a rounded crown; mature cells spread into a downwind incus.
    // A vigorous core can overshoot the spreading shelf by a few hundred blocks.
    float maturity = smoothstep(0.42, 0.96, cover);
    float lid = smoothstep(0.56 + 0.23 * growth, 0.91 + 0.09 * growth, h);
    return 0.850 + 0.145 * (1.0 - cover) + 0.061 * (0.5 - growth)
            + foot + waist + 0.245 * lid - 0.077 * maturity * fan;
}

float cloudBody(vec3 q, vec3 scale, float h, float cover, float patchAmount, bool storm, bool detail) {
    if (!cloudBodyCouldContribute(h, cover, storm)) return 0.0;
    vec3 sheared = q;
    float growth = smoothstep(0.22, 0.78, patchAmount);
    float threshold;
    vec2 bodyUV, fineUV;
    if (storm) {
        float tilt = (q.y - 230.0) / 2800.0;
        float fan = smoothstep(0.56, 0.86, tilt);
        q.xz += vec2(175.0, 61.0) * tilt + vec2(294.0, 92.0) * fan;
        bodyUV = (q.xz / scale.xz + StormBodyPhase) * 4.0;
        fineUV = (q.xz / 7200.0 + StormDetailPhase) * 3.0;
        threshold = stormThreshold(h, cover, growth);
    } else {
        // Cumulus fractus -> humilis -> mediocris -> congestus. The lifted
        // condensation level varies by patch; towers grow out of shared bases.
        float crest = 0.69 + 0.30 * growth;
        threshold = 0.868 + 0.149 * (1.0 - cover) + 0.082 * (0.5 - growth)
                  + 0.19 * (1.0 - smoothstep(0.0, 0.15, h))
                  + 0.185 * smoothstep(0.48 * crest, crest, h);
        q.xz += vec2(42.0, 20.0) * h;
        bodyUV = q.xz / scale.xz + BodyPhase;
        fineUV = q.xz / 900.0 + DetailPhase;
    }
    if (threshold >= 1.0) return 0.0;
    vec4 envelope=textureLod(Shape,vec3(bodyUV.x,q.y/scale.y,bodyUV.y),0.);
    float surplus = normalizedShape(envelope) - threshold;
    // Moist thermals have a wide pedestal and clusters of rounded turrets.
    // Retain the storm witness and the old low condensation boundary.
    if(!storm){
        // A broad lower mantle splits into buoyant heads rather than a
        // vertically stretched noise texture. One extra lookup, including
        // in the shadow field, supplies smoothly joined mid-sized lobes.
        float tower=smoothstep(.24,.72,growth)*smoothstep(.34,.92,cover);
        vec3 cell=vec3(bodyUV.x,q.y/scale.y,bodyUV.y);
        vec4 heads=textureLod(Shape,cell*3.+.068*envelope.gba,0.);
        float base=normalizedShape(envelope);
        float cushion=mix(base,.68+.335*envelope.g,.34);
        float lobes=(heads.g-.68)*.137+(heads.b-.68)*.044;
        float buoyancy=tower*smoothstep(.14,.47,h)*(1.-smoothstep(.67,.97,h));
        surplus=cushion-threshold+.042*buoyancy+lobes+.014*smoothstep(.17,.45,h);
    }
    // The GBA cellular channels retain rounded lobes and undercut their seams.
    // Distant and shadow samples omit this fetch in favour of the mean erosion.
    if (surplus <= 0.0) return 0.0;
    float cells = 0.70;
    if (detail) {
        float fy = q.y / (storm ? 2150.0 : 1080.0);
        float fine = formCells(textureLod(Shape, vec3(fineUV.x, fy, fineUV.y), 0.0));
        float detailWeight=formDetailWeight(sheared);
        if(!storm && detailWeight>.01){
            vec3 edge=vec3(fineUV.x,fy,fineUV.y);
            vec4 lobes=textureLod(Shape,edge*2.+envelope.gba*.092,0.);
            fine+=.39*(lobes.g-.67)+.14*(lobes.b-.67);
        }
        cells = mix(cells, fine, detailWeight);
    }
    float body = max(0.0, surplus - (1.0 - cells) * (storm ? 0.087 : 0.058));
    return min(1.0, body * 9.0) * smoothstep(0.001, 0.16, cover);
}

float stormForm(vec3 p, float storm, float stormVariation, bool detail) {
    float h = (p.y - 120.0 - 220.0 * stormVariation) / 2800.0;
    if (!cloudBodyCouldContribute(h, storm, true)) return 0.0;
    // The large-scale moisture supply is columnar, the actual plume is sheared.
    float amount = cloudPatch(p.xz / STORM_HORIZONTAL_SCALE, StormPatchLargePhase, StormPatchSmallPhase);
    p.xz += layerOffset(p.y);
    return cloudBody(p, vec3(40000.0, 12500.0, 40000.0), h, storm, amount, true, detail);
}

// Low, stable air. The same wet layer grades from separate rolls to a nearly
// continuous stratus sheet and a much deeper rain deck under saturation.
float lowDeck(vec3 p, vec4 w, float base, float stable, bool detail) {
    float wet = smoothstep(0.53, 0.88, w.y) * stable * (1.0 - w.z);
    if (wet < 0.001 || p.y < base + 40.0 || p.y > base + 800.0) return 0.0;
    float rain = smoothstep(0.49, 0.78, w.x);
    float rolls = 1.0 - smoothstep(0.25, 0.56, w.x);
    vec2 uv = p.xz / 24000.0 + StratusPhase;
    vec4 broad = textureLod(Shape, vec3(uv.x, p.y / 3200.0, uv.y), 0.0);
    float floorY = base + 46.0 + 170.0 * smoothstep(0.42, 0.94, broad.g);
    float h = (p.y - floorY) / (173.0 + 156.0 * w.y + 195.0 * rain + 45.0 * broad.b);
    if (h <= 0.0 || h >= 1.0) return 0.0;
    float crests = detail ? mix(0.89, formVolume(uv * vec2(5.0, 6.0), p.y / 3500.0), formDetailWeight(p)) : 0.89;
    float sheet = mix(normalizedShape(broad), crests, 0.23 + 0.56 * rolls);
    // Open stratocumulus streets, closed cellular ridges, smooth stratus and nimbostratus.
    float veil = smoothstep(0.871, 0.962, sheet + 0.066 * rain - 0.031 * rolls);
    return wet * veil * smoothstep(0.0, 0.23, h) * (1.0 - smoothstep(0.38, 1.0, h))
        * mix(0.215, 0.53, rain);
}

// Mid-level moisture forms a translucent altostratus veil, rows of isolated
// altocumulus flocks or castellanus turrets above a narrow common base.
float midDeck(vec3 p, vec4 w, bool detail) {
    float wet = smoothstep(0.57, 0.95, w.y) * smoothstep(0.34, 0.76, w.w) * (1.0 - w.z);
    if (wet < 0.001 || p.y < 1290.0 || p.y > 2240.0) return 0.0;
    float towers = smoothstep(0.62, 0.91, w.w);
    float veil = smoothstep(0.65, 0.97, w.x) * (1.0 - towers);
    vec2 uv = p.xz / 24000.0 + StratusPhase;
    vec4 sheet = textureLod(Shape, vec3(uv.x + 0.19, p.y / 5600.0, uv.y + 0.41), 0.0);
    float broad = normalizedShape(sheet);
    float floorY = 1300.0 + 105.0 * w.w + 300.0 * smoothstep(0.45, 0.94, sheet.g);
    float h = (p.y - floorY) / (174.0 + 245.0 * towers + 125.0 * veil + 60.0 * sheet.b);
    if (h <= 0.0 || h >= 1.0) return 0.0;
    float small = detail ? mix(0.89, formVolume(uv * vec2(5.0, 7.0), p.y / 4200.0), formDetailWeight(p)) : 0.89;
    float body = mix(small, broad, 0.39 + 0.31 * veil);
    float edge = 0.915 - 0.044 * veil - 0.017 * towers;
    float lobes = smoothstep(edge, edge + 0.048, body);
    return wet * lobes * smoothstep(0.0, 0.17, h) * (1.0 - smoothstep(0.23, 1.0, h))
           * (0.066 + 0.17 * towers);
}

// High ice canopy. Fine filaments curl back under the fall streaks, spread
// into a translucent veil in damp air, or break up into little rippled scales.
float iceDeck(vec3 p, vec4 w, bool detail) {
    float h = (p.y - 2920.0 - 100.0 * w.w) / 320.0;
    if (h <= 0.0 || h >= 1.0) return 0.0;
    float wet = (1.0 - w.z * 0.85) * smoothstep(0.33, 0.78, w.y);
    if (wet < 0.001) return 0.0;
    float veil = smoothstep(0.55, 0.87, w.x) * (1.0 - w.w);
    float ripples = smoothstep(0.56, 0.87, w.w);
    vec2 hook = vec2(135.0, -70.0) * (1.0 - h) * (1.0 - h);
    vec2 uv = (p.xz + hook) / vec2(28000.0, 6000.0) + CirrusPhase;
    // Harmonically remap the existing wind periods to 7 km x 6 km.
    // Reducing the fall streak also stops the cloud tail from being pulled
    // across three successive high-altitude cells.
    uv.x*=4.;
    float filament = formVolume(uv, p.y / 4700.0);
    float fine = detail ? mix(0.89, formVolume(uv * vec2(3.0, 3.0), p.y / 2250.0), formDetailWeight(p)) : 0.89;
    float ice = mix(filament, fine, 0.16 + 0.46 * ripples);
    float edge = 0.924 + 0.011 * ripples - 0.055 * veil;
    return wet * smoothstep(edge, edge + 0.059, ice) * smoothstep(0.0, 0.22, h)
            * (1.0 - smoothstep(0.53, 1.0, h)) * (0.016 - 0.009 * veil);
}

float nonStormForms(vec3 p, vec4 weather, bool detail) {
    if (p.y <= 180.0 || p.y >= 3340.0) return 0.0;
    p.xz += layerOffset(p.y);
    if (p.y >= 2920.0) return iceDeck(p, weather, detail);
    float d = midDeck(p, weather, detail);
    float base = 180.0 + weather.w * 140.0;
    if (p.y <= base || p.y >= base + 1450.0) return d;
    float stable = 1.0 - smoothstep(0.28, 0.63, weather.w);
    d = max(d, lowDeck(p, weather, base, stable, detail));
    float cover = smoothstep(0.21, 0.65, weather.x) * (1.0 - 0.41 * stable * weather.y);
    float depth = 1040.0 + 410.0 * smoothstep(0.16, 0.67, weather.w);
    float h = (p.y - base) / depth;
    if (cloudBodyCouldContribute(h, cover, false)) {
        float amount = cloudPatch(p.xz, PatchLargePhase, PatchSmallPhase);
        d = max(d, cloudBody(p, vec3(8000.0, 7800.0, 8000.0), h, cover, amount, false, detail));
    }
    return d;
}
float skyForms(vec3 p, vec4 weather, float stormVariation, bool detail) {
    return max(nonStormForms(p, weather, detail), stormForm(p, weather.z, stormVariation, detail));
}

// Same base periods and sheared coordinates across the hand-off. No fine
// erosion, secondary flocks or detail texture reads in the far integrator.
float distantSkyForms(vec3 p, vec4 weather, float stormVariation) {
    return skyForms(p, weather, stormVariation, false);
}
