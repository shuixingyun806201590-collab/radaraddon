package com.yourname.radaraddon.munition.stress;

import java.util.UUID;

/** One unterminated logical round as read from SavedData. Generation is not an equality key. */
public record MunitionSaveRow(String dim, UUID id, int kind, long generation,
        double px, double py, double pz, double vx, double vy, double vz,
        double elapsed, double fuel, int dudTicks, boolean pendingImpact) {}
