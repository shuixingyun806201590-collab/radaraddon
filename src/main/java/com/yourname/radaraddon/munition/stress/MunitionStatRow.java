package com.yourname.radaraddon.munition.stress;

/** One logical round reduced to the flags the status line counts. */
public record MunitionStatRow(int kind, boolean virtual, boolean waitingTerrain, boolean pendingImpact, boolean dud) {}
