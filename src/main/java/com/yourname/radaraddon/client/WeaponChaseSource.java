package com.yourname.radaraddon.client;

/**
 * WCAM-2 (user 11-05: weapon camera "来回抽搐", round drawn off to the lower right): which source the weapon camera chases this
 * frame - the client copy of the round or the fresh server pose. The 10-22 rule handed the camera to the server pose whenever
 * the client copy was more than 8 blocks off, decided per frame. A fast round's client copy normally trails the server pose by
 * about that much, so the camera flipped source every few frames, and while it sat on the server pose the model the player
 * sees (the client copy) was 8+ blocks off the crosshair - ~30 deg off-centre at an 11-block chase distance.
 * Now the camera stays on what is drawn: the client copy, unless it is clearly stuck or lost (over 64 blocks off - the 10-22
 * "view stays at the launch point" case still switches within a few ticks at missile speed). It returns only after 0.5 s on
 * the server pose and 0.25 s continuously under 24 blocks. No client copy / no fresh server pose resets the latch.
 * Pure state, no Minecraft types (offline tested).
 */
public final class WeaponChaseSource {
    public static final int NONE = 0, CLIENT = 1, SERVER = 2;
    /** Squared drift (blocks²) that hands the camera to the server pose / back to the client copy. */
    public static final double ENTER2 = 64.0 * 64.0, EXIT2 = 24.0 * 24.0;
    public static final long HOLD_NS = 500_000_000L, CALM_NS = 250_000_000L;

    private boolean drifted;
    private long driftSinceNs, calmSinceNs;
    private int last = NONE;
    private boolean switched;

    /**
     * @param client      a live client copy of the round exists
     * @param serverFresh the newest server pose is fresh (under 400 ms old)
     * @param hasServer   a server pose exists at all
     * @param drift2      squared distance client copy to dead-reckoned server pose (ignored unless both exist)
     */
    public int select(long nowNs, boolean client, boolean serverFresh, boolean hasServer, double drift2) {
        int pick;
        if (client && serverFresh && hasServer) {
            if (!drifted) {
                if (drift2 > ENTER2) { drifted = true; driftSinceNs = nowNs; calmSinceNs = 0L; }
            } else if (drift2 < EXIT2) {
                if (calmSinceNs == 0L) calmSinceNs = nowNs;
                if (nowNs - driftSinceNs >= HOLD_NS && nowNs - calmSinceNs >= CALM_NS) { drifted = false; calmSinceNs = 0L; }
            } else {
                calmSinceNs = 0L;
            }
            pick = drifted ? SERVER : CLIENT;
        } else {
            drifted = false;
            calmSinceNs = 0L;
            pick = client ? CLIENT : hasServer ? SERVER : NONE;
        }
        switched = last != NONE && pick != NONE && pick != last;
        if (pick != NONE) last = pick;
        return pick;
    }

    /** The source changed this frame (client copy <-> server pose of the same round): glide, do not jump. */
    public boolean switched() {
        return switched;
    }

    /** How many server pose periods (2 ticks each) this arrival interval spans: 1 normally, 2+ after a lost pose (max 5). */
    public static int periods(long intervalNs, long baseNs) {
        return (int) Math.max(1L, Math.min(5L, Math.round(intervalNs / (double) Math.max(1L, baseNs))));
    }

    /** Pose period estimate (EMA 0.3, 40-500 ms); only fed with single-period intervals. */
    public static long nextBase(long baseNs, long intervalNs) {
        return Math.max(40_000_000L, Math.min(500_000_000L, (long) (baseNs * .7 + intervalNs * .3)));
    }

    public void reset() {
        drifted = false;
        driftSinceNs = calmSinceNs = 0L;
        last = NONE;
        switched = false;
    }
}
