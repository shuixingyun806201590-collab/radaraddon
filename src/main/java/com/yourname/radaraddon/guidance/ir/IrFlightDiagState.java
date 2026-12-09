package com.yourname.radaraddon.guidance.ir;

/** Bounded diagnostic snapshot. No entity, level, vector, ship or seeker references are retained. */
public final class IrFlightDiagState {
    final long shot;
    int mode, snapshotAge = -1, kinematicsAge = -1;
    int lastLogAge = Integer.MIN_VALUE, lastDeclinedAge = Integer.MIN_VALUE;
    String waitingReason = "", seekerState = "unknown", heatKey = "unknown", observedHeatKey = "unknown";
    boolean locked;
    long cueShip, fuzeShip, observedAt = Long.MIN_VALUE, lastTrackAt = Long.MIN_VALUE;
    double observedRange = Double.NaN, speedBps = Double.NaN, axisVelocityDeg = Double.NaN, minHull = Double.NaN;

    IrFlightDiagState(long shot) {
        this.shot = shot;
    }
}
