package com.yourname.radaraddon.munition.terrain;

/** Confidence is separate from hit/miss: missing terrain must never become an exact miss. */
public enum TerrainConfidence {
    EXACT,
    APPROXIMATE,
    UNKNOWN
}
