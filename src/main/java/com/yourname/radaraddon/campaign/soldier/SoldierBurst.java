package com.yourname.radaraddon.campaign.soldier;

/**
 * SOLDIER-4B3 (B2b, user 11-18): one shooter's hits on another soldier added up and dealt at once - the vanilla hurt cooldown
 * (invulnerableTime > 10: only the excess over the last hit counts) no longer eats a burst. One running sum (target, total, hits,
 * first and last hit); due when the burst is over (not for a projectile sum: a Musket ball lands after its burst ended), GAP
 * ticks after the last hit (two sums of one shooter on one target are then at least 11 ticks apart: past the 10-tick cooldown;
 * bursts are at least 16 ticks apart, never merged) or HOLD_MAX after the first; dropped without dealing when STALE (the
 * shooter's goal did not run). Pure Java, top-level.
 */
public final class SoldierBurst {
    public static final int GAP = 11, HOLD_MAX = 40, STALE = 100;
    private int target = -1, hits;
    /**
     * When each target last had a sum dealt (kept GAP ticks): the next sum on that target waits GAP after it (the cooldown is 10
     * ticks) - also when a burst sprays several targets in turn (batch r2: 435 -> 436 -> 434 -> 435 within 6 ticks).
     */
    private final java.util.Map<Integer, Long> dealt = new java.util.HashMap<>();
    private float total;
    private long first, last;
    private boolean projectile;

    public boolean pending() {
        return hits > 0;
    }

    public int target() {
        return pending() ? target : -1;
    }

    /** Adds a hit; true when a sum on another target is pending (take() it first, then add again). */
    public boolean add(int targetId, float dmg, long now, boolean ball) {
        if (pending() && targetId != target) return true;
        if (!pending()) { target = targetId; first = now; total = 0; projectile = false; }
        total += dmg;
        hits++;
        last = now;
        projectile |= ball;
        return false;
    }

    public boolean due(long now, boolean burstOver) {
        if (!pending()) return false;
        // batch r1: a sum dealt by GAP mid-burst and the burst's last hits dealt at its end 2 ticks later fell in the cooldown
        Long at = dealt.get(target);
        if (at != null && now - at < GAP) return false;
        if (burstOver && !projectile) return true;
        return now - last >= GAP || now - first >= HOLD_MAX;
    }

    public boolean stale(long now) {
        return pending() && now - last > STALE;
    }

    /** {target, total, hits}, then cleared and noted as dealt at now; null when nothing is pending. */
    public float[] take(long now) {
        if (!pending()) return null;
        float[] out = {target, total, hits};
        dealt.values().removeIf(t -> now - t >= GAP);
        dealt.put(target, now);
        clear();
        return out;
    }

    public void clear() {
        target = -1;
        hits = 0;
        total = 0;
        projectile = false;
    }
}
