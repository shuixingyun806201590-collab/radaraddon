// Eye-relative XZ and absolute world Y, as in the weather and shadow traces.
uniform int FalloutCount;
uniform vec4 FalloutCells[32]; // relative XZ, radius, campaign decay
uniform vec4 FalloutBounds;

// x = radial support for suspended dust, y = weather modification over twice
// the radius. The CPU AABB encloses the original discs, not the outer decks.
vec2 falloutCover(vec3 p) {
    if (FalloutCount == 0 || p.y <= SeaLevel - 10.0 || p.y >= 1280.0) return vec2(0.0);
    vec2 pad = .5 * (FalloutBounds.zw - FalloutBounds.xy);
    if (any(lessThan(p.xz, FalloutBounds.xy - pad)) ||
        any(greaterThan(p.xz, FalloutBounds.zw + pad))) return vec2(0.0);
    vec2 cover = vec2(0.0);
    for (int i=0; i<FalloutCount; ++i) {
        vec4 cell = FalloutCells[i];
        float r = length(p.xz - cell.xy) / cell.z;
        // Overlapping plumes must not multiply the extinction or the deck offset.
        cover = max(cover,cell.w * (1.0 - smoothstep(vec2(0.0),vec2(1.0,2.0),vec2(r))));
    }
    cover.y *= 1.0 - smoothstep(480.0,1280.0,p.y);
    return cover;
}

// Displace the existing condensation surface, including its cellular structure.
// Leave the mid/high decks, rain field and storm strength alone.
float falloutSky(vec3 p, vec4 w, float variation, float cover, bool detail) {
    if (cover > 0.0) {
        float sag = cover * smoothstep(SeaLevel+12.0,SeaLevel+112.0,p.y);
        p.y += sag * (54.0 + 38.0*w.w);
        w.x += (1.0-w.x) * .43 * sag;
        w.y += (1.0-w.y) * .25 * sag;
    }
    return skyForms(p,w,variation,detail);
}

// Preserve the blast front, moving aperture and its condensation rim.
float disturbedCloud(vec3 p, float ambient, float dust) {
    if (ImpulseCount == 0) return ambient + dust;
    vec2 column;
    float pressure = impulseAt(p,column).x;
    return clamp((ambient*pressure + dust) * (1.0-column.x) + column.y, 0.0, 1.0);
}
