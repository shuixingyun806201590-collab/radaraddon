package com.yourname.radaraddon.munition.stress;

/** Exclusive state buckets plus a separate virtual tally. */
public record MunitionStatCounts(int total, int k0, int k1, int k2, int k3, int k4, int k5,
        int flying, int waitTerrain, int waitEvent, int dud, int virtual) {}
