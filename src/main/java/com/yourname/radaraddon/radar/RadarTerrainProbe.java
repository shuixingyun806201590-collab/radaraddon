package com.yourname.radaraddon.radar;

/** Top-level LOS probe. Nested on RadarTerrainLos would CNF on tick paths. */
public final class RadarTerrainProbe {
    public final float clarity;
    public final float excess;

    public RadarTerrainProbe(float clarity, float excess) {
        this.clarity = clarity;
        this.excess = excess;
    }

    public float clarity() {
        return clarity;
    }

    public float excess() {
        return excess;
    }
}
