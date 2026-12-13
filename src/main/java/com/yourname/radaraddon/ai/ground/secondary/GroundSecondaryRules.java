package com.yourname.radaraddon.ai.ground.secondary;

import com.yourname.radaraddon.ai.ground.tac.GroundTrack;

/** The secondary guns use an already acquired infantry contact; shared/heard/stale contacts never authorize a shot. */
public final class GroundSecondaryRules {
    public static final int SCAN_PERIOD = 20;
    public static final int SERVICES_PER_TICK = 4;
    public static final double AIM_TOLERANCE = .75;
    private GroundSecondaryRules() {}

    public static boolean target(GroundTrack t, long aimId, boolean wanted, long now, int losAge, int vanishAge) {
        int age = Math.max(1, losAge);
        return wanted && t != null && t.used && t.id == aimId && t.kind == GroundTrack.FOOT && !t.shared && !t.heard
                && t.losState == GroundTrack.LOS_CLEAR && fresh(now, t.losTick, age) && fresh(now, t.seenTick, age)
                && fresh(now, t.lastSeen, Math.max(1, vanishAge))
                && Double.isFinite(t.x) && Double.isFinite(t.y) && Double.isFinite(t.z)
                && Double.isFinite(t.vx) && Double.isFinite(t.vy) && Double.isFinite(t.vz);
    }

    public static boolean fresh(long now, long then, int maxAge) {
        return then != Long.MIN_VALUE && now >= then && now - then >= 0 && now - then <= maxAge;
    }

    public static boolean cooled(long now, long last, int interval) {
        return last == Long.MIN_VALUE || now >= last && now - last >= Math.max(1, interval);
    }
}
