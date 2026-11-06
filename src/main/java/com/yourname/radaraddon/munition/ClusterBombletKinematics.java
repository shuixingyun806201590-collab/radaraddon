package com.yourname.radaraddon.munition;

/**
 * Cluster bomblet flight constants, one source for ClusterSubOps.advance (the server's logical bomblets, user 11-05: they fall
 * and go off on contact) and the NB-1 bombsight / CCIP pattern-centre solve. A bomblet leaves the canister's burst point (plus
 * 0..BURST_DY up, uniform: mean BURST_DY / 2) with the canister's velocity (capped at SPEED_CAP blocks/tick, vertical at most
 * VY_START); each tick vy = max(VY_MIN, vy - GRAVITY), it moves by (vx, vy, vz), then vx and vz are multiplied by DAMP.
 * Pure; top-level class.
 */
public final class ClusterBombletKinematics {
    public static final double GRAVITY = .05, DAMP = .99, VY_MIN = -4.0, VY_START = -.1, BURST_DY = 1.4, SPEED_CAP = 8.0;
    public static final int MAX_AGE = 1200;

    private ClusterBombletKinematics() {}
}
