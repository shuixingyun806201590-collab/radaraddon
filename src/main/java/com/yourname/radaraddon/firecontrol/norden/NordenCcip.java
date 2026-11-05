package com.yourname.radaraddon.firecontrol.norden;

import com.yourname.radaraddon.munition.ClusterBombletKinematics;

/**
 * CCIP-1: impact point of a rack bomb released now from the airborne HUD (user 11-03: "做一个和战争雷霆差不多的CCIP").
 * The HUD's fire key sends AirborneRackFirePacket; the server runs it from its task queue between two ticks, so the bomb is
 * added before the entity loop ({@link NordenBallistics#PHASE_BEFORE_ENTITIES}: it ticks that same tick and gets the
 * level-END launch no-clip gravity from age 1), with the VS snapshot of the tick that just ended. Same release state and fall as
 * NordenBallistics.onGround otherwise. Pure; top-level class.
 */
public final class NordenCcip {
    /** Release phase of a HUD (packet) release. */
    public static final int PHASE = NordenBallistics.PHASE_BEFORE_ENTITIES;

    private NordenCcip() {}

    /** Where a bomb released now lands on the ground; null when it never does. See NordenBallistics.onGround for the arguments. */
    public static NordenImpact releaseNow(double[] spawn, double[] platform, double[] down, double[] hang, double k0, NordenGround ground,
            double fallback, boolean[] estimated) {
        return releaseNow(spawn, platform, down, hang, k0, ground, fallback, estimated, 0);
    }

    /** burstAge > 0: a cluster canister, stopped where it opens in the air (or the ground if it gets there first). See {@link #effect}. */
    public static NordenImpact releaseNow(double[] spawn, double[] platform, double[] down, double[] hang, double k0, NordenGround ground,
            double fallback, boolean[] estimated, int burstAge) {
        return NordenBallistics.onGround(spawn, platform, down, hang, k0, ground, fallback, PHASE, estimated, burstAge);
    }

    /** CLU-1: as above with the canister's height of burst (blocks above ground; 0 = timer). */
    public static NordenImpact releaseNow(double[] spawn, double[] platform, double[] down, double[] hang, double k0, NordenGround ground,
            double fallback, boolean[] estimated, int burstAge, int hob) {
        return NordenBallistics.onGround(spawn, platform, down, hang, k0, ground, fallback, PHASE, estimated, burstAge, hob);
    }

    /**
     * Where the bomb's effect lands: the impact itself, or for a canister that opened in the air ({@link NordenImpact#burst}) the
     * centre of its bomblet pattern on the ground ({@link #bombletCentre}; the middle bomblet gets no HOB throw). Bombsight and
     * CCIP both aim at this point.
     */
    public static NordenImpact effect(NordenImpact canister, NordenGround ground, double fallback, boolean[] estimated) {
        if (canister == null || !canister.burst) return canister;
        return bombletCentre(canister, ground, fallback, estimated);
    }

    /**
     * Ground landing of the middle bomblet of a cluster burst (ClusterSubOps since 11-05: bomblets inherit the canister's velocity,
     * fall as ClusterBombletKinematics says and go off on contact; their square pattern lands around this point). burst = the
     * canister's position and velocity after the entity tick it opened in. The first bomblet step comes one tick after the burst.
     * Unknown ground reads as fallback and sets estimated[0]. Null when it does not land within MAX_AGE.
     */
    public static NordenImpact bombletCentre(NordenImpact burst, NordenGround ground, double fallback, boolean[] estimated) {
        double vx = burst.vx, vy = burst.vy, vz = burst.vz;
        double s2 = vx * vx + vy * vy + vz * vz, cap = ClusterBombletKinematics.SPEED_CAP;
        if (s2 > cap * cap) { double k = cap / Math.sqrt(s2); vx *= k; vy *= k; vz *= k; }
        vy = Math.min(ClusterBombletKinematics.VY_START, vy);
        double x = burst.x, y = burst.y + ClusterBombletKinematics.BURST_DY / 2, z = burst.z;
        boolean[] est = {false};
        for (int age = 1; age <= ClusterBombletKinematics.MAX_AGE; age++) {
            vy = Math.max(ClusterBombletKinematics.VY_MIN, vy - ClusterBombletKinematics.GRAVITY);
            double len = Math.max(Math.hypot(vx, vz), Math.abs(vy));
            int n = Math.max(1, (int) Math.ceil(len / NordenBallistics.GROUND_STEP));
            double prev = 0;
            for (int k = 1; k <= n; k++) {
                double f = (double) k / n;
                if (y + vy * f <= at(ground, x + vx * f, z + vz * f, fallback, est)) {
                    double lo = prev, hi = f;
                    for (int it = 0; it < 12; it++) {
                        double m = (lo + hi) / 2;
                        if (y + vy * m <= at(ground, x + vx * m, z + vz * m, fallback, est)) hi = m; else lo = m;
                    }
                    if (estimated != null && estimated.length > 0) estimated[0] |= est[0];
                    return new NordenImpact(x + vx * hi, y + vy * hi, z + vz * hi, burst.ticks + age, vx, vy, vz, false);
                }
                prev = f;
            }
            x += vx; y += vy; z += vz;
            vx *= ClusterBombletKinematics.DAMP;
            vz *= ClusterBombletKinematics.DAMP;
        }
        if (estimated != null && estimated.length > 0) estimated[0] |= est[0];
        return null;
    }

    private static double at(NordenGround g, double x, double z, double fallback, boolean[] est) {
        double h = g.at(x, z);
        if (Double.isNaN(h)) { est[0] = true; return fallback; }
        return h;
    }
}
