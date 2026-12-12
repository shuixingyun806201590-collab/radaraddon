package com.yourname.radaraddon.ai.ground.ifv;

import net.minecraft.world.phys.Vec3;

/** A bounded observation, never a licence to read a hidden target's current coordinates. Server thread only. */
public final class GroundIfvContact {
    public static final int VISUAL_TICKS = 80, HEARD_TICKS = 40, BURST_PERIOD = 30, BURST_TICKS = 12;
    private String key;
    private Vec3 point;
    private long observedAt = Long.MIN_VALUE;
    private int lifetime;

    public void see(long now, String targetKey, Vec3 seen) {
        if (!valid(targetKey, seen)) { clear(); return; }
        key = targetKey;
        point = seen;
        observedAt = now;
        lifetime = VISUAL_TICKS;
    }

    /** Re-reading the same sound must not extend its lifetime or overwrite newer visual evidence. */
    public boolean hear(long now, String targetKey, Vec3 heard, long heardAt) {
        if (!valid(targetKey, heard) || heardAt > now || now - heardAt >= HEARD_TICKS) return false;
        if (key != null && now < observedAt) clear();
        if (targetKey.equals(key) && heardAt <= observedAt) return false;
        key = targetKey;
        point = heard;
        observedAt = heardAt;
        lifetime = HEARD_TICKS;
        return true;
    }

    public Vec3 point(long now, String targetKey) {
        if (key == null || now < observedAt || now - observedAt >= lifetime) { clear(); return null; }
        return key.equals(targetKey) ? point : null;
    }

    /** Two short native-cadence rounds followed by a pause; a new genuine observation starts a new burst window. */
    public boolean suppressNow(long now, String targetKey) {
        return point(now, targetKey) != null && (now - observedAt) % BURST_PERIOD < BURST_TICKS;
    }

    public void clear() {
        key = null;
        point = null;
        observedAt = Long.MIN_VALUE;
        lifetime = 0;
    }

    private static boolean valid(String key, Vec3 point) {
        return key != null && !key.isEmpty() && point != null && Double.isFinite(point.x)
                && Double.isFinite(point.y) && Double.isFinite(point.z)
                && Math.abs(point.x) < 27_000_000 && Math.abs(point.z) < 27_000_000;
    }
}
