package com.yourname.radaraddon.guidance;

/**
 * 对地/对海过靶。离架、爬升、贴海和攻顶整形不判错过；
 * 末段要同时满足连续远离、后向角和转不回来，避免单 tick 误判。
 */
public final class SurfacePass {

    public static final int LAUNCH_GRACE_TICKS = 12;
    public static final double TERMINAL_RANGE = 120.0;
    public static final int RECEDE_TICKS = 4;
    public static final double RECEDE_PAD = 1.5;
    public static final double REAR_RAD = Math.toRadians(100.0);
    public static final double RADIUS_RATIO = 1.05;

    private SurfacePass() {}

    public static void advance(SurfacePassSnap snap, long token, int age, boolean shaping, boolean lock,
                               long targetId, double dist, double rearRad, double speedBpt, double latAccel) {
        advance(snap, token, age, shaping, lock, targetId, dist, rearRad, speedBpt, latAccel, false);
    }

    public static void advance(SurfacePassSnap snap, long token, int age, boolean shaping, boolean lock,
                               long targetId, double dist, double rearRad, double speedBpt, double latAccel,
                               boolean strictPass) {
        if (snap == null || !Double.isFinite(dist)) return;
        if (snap.stamp == token) return;
        boolean consecutive = token == snap.stamp + 1;
        snap.stamp = token;
        double previous = snap.previousDist;
        snap.previousDist = dist;
        if (snap.phase == SurfacePassSnap.MISSED
                || (strictPass && snap.targetId != 0 && targetId != 0 && snap.targetId != targetId)) {
            if (targetId == 0L || targetId == snap.targetId) return;
            snap.phase = SurfacePassSnap.MID;
            snap.minDist = -1.0;
            snap.recede = 0;
            snap.targetId = targetId;
        }
        if (targetId != 0L) snap.targetId = targetId;
        if (snap.phase == SurfacePassSnap.MID) {
            if (shaping || !lock || age < LAUNCH_GRACE_TICKS || dist < 0.0) {
                snap.recede = 0;
                return;
            }
            if (dist > TERMINAL_RANGE) return;
            snap.phase = SurfacePassSnap.TERMINAL;
            snap.minDist = dist;
            snap.recede = 0;
            return;
        }
        if (snap.minDist < 0.0 || dist + 0.25 < snap.minDist) {
            snap.minDist = dist;
            snap.recede = 0;
        } else if (strictPass && (!lock || !consecutive || dist <= previous || dist <= snap.minDist + RECEDE_PAD)) {
            snap.recede = 0;
        } else if (dist > snap.minDist + RECEDE_PAD) {
            snap.recede++;
        }
        double vBps = Math.max(0.0, speedBpt) * 20.0;
        double radius = latAccel > 1.0 ? (vBps * vBps) / latAccel : 1.0e9;
        double rearGate = strictPass ? Math.toRadians(90.0) : REAR_RAD;
        if (snap.recede >= RECEDE_TICKS && rearRad > rearGate && radius > Math.max(dist, 0.0) * RADIUS_RATIO) {
            snap.phase = SurfacePassSnap.MISSED;
        }
    }
}
