package com.yourname.radaraddon.guidance;

/**
 * 空空/舰空过靶。离架、整形和冷投不判错过。
 * 连续后向并已经拉开之后，同一目标不再给回头舵令，过载表不变。
 */
public final class AamPass {

    public static final int LAUNCH_GRACE_TICKS = 12;
    public static final int RECEDE_TICKS = 4;
    public static final double OPEN_PAD = 6.0;
    public static final double REAR_RAD = Math.toRadians(100.0);
    public static final double MIN_APPROACH = 6.0;
    public static final double MAX_APPROACH = 48.0;

    private AamPass() {}

    public static void advance(AamPassSnap snap, long token, int age, boolean shaping, boolean lock,
                               long targetId, double dist, double rearRad) {
        if (snap == null || !Double.isFinite(dist)) return;
        boolean switched = targetId != 0L && snap.targetId != 0L && targetId != snap.targetId;
        if (switched) {
            snap.phase = AamPassSnap.APPROACH;
            snap.minDist = -1.0;
            snap.recede = 0;
            snap.targetId = targetId;
            snap.stamp = Long.MIN_VALUE;
        }
        if (snap.stamp == token) return;
        snap.stamp = token;
        if (snap.phase == AamPassSnap.MISSED && (targetId == 0L || targetId == snap.targetId)) return;
        if (targetId != 0L) snap.targetId = targetId;
        if (shaping || !lock || age < LAUNCH_GRACE_TICKS) {
            snap.recede = 0;
            return;
        }
        if (snap.minDist < 0.0 || dist + 0.25 < snap.minDist) {
            snap.minDist = dist;
            snap.recede = 0;
            return;
        }
        boolean band = snap.minDist > MIN_APPROACH && snap.minDist < MAX_APPROACH;
        if (band && dist > snap.minDist + OPEN_PAD && rearRad > REAR_RAD) snap.recede++;
        else snap.recede = 0;
        if (snap.recede >= RECEDE_TICKS) snap.phase = AamPassSnap.MISSED;
    }
}
