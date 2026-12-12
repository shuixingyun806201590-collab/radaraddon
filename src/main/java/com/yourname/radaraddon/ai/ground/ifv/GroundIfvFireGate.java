package com.yourname.radaraddon.ai.ground.ifv;

/** Continuous, current-tick visual confirmation. Pure Java; no remembered target can authorize a later shot. */
public final class GroundIfvFireGate {
    public static final int ACQUIRE_TICKS = 10;
    private String key;
    private long visibleSince = Long.MIN_VALUE;
    private long observedAt = Long.MIN_VALUE;
    private long firedAt = Long.MIN_VALUE;

    /** A missing tick, target change, invalid target or blocked sight restarts acquisition. */
    public boolean observe(long tick, String candidate, boolean valid, boolean visible) {
        if (!valid || !visible || candidate == null || candidate.isEmpty()) {
            clear();
            return false;
        }
        if (!candidate.equals(key) || observedAt == Long.MIN_VALUE || tick < observedAt || tick - observedAt > 1) {
            key = candidate;
            visibleSince = tick;
            firedAt = Long.MIN_VALUE;
        }
        observedAt = tick;
        return tick - visibleSince >= ACQUIRE_TICKS && tick != firedAt;
    }

    /** All volatile conditions are checked again immediately before invoking the native weapon. */
    public boolean mayFire(long tick, String candidate, boolean valid, boolean visible, boolean laneClear, boolean weaponReady) {
        return valid && visible && laneClear && weaponReady && candidate != null && candidate.equals(key)
                && observedAt == tick && tick >= visibleSince && tick - visibleSince >= ACQUIRE_TICKS && firedAt != tick;
    }

    public void fired(long tick) {
        firedAt = tick;
    }

    public void clear() {
        key = null;
        visibleSince = Long.MIN_VALUE;
        observedAt = Long.MIN_VALUE;
        firedAt = Long.MIN_VALUE;
    }
}
