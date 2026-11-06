package com.yourname.radaraddon.campaign.siege;

/**
 * PL-016 S3 → S5: the siege director's call for defending tanks in one town ({@link SiegeTankBoard#order}). {@code target} is the
 * sector to counterattack (the director's {@code frontTarget}); -1 = the opening garrison, spread over the sectors the enemy holds.
 * Pure Java, top-level (project rule for data types).
 */
public final class SiegeTankOrder {
    public final int zone, count, target;
    /** Campaign clock (ticks) when S3 queued it: the board drops it {@link SiegeTankBoard#ORDER_TTL} later if no tank took it. */
    public final long queuedAt;

    public SiegeTankOrder(int zone, int count, int target, long queuedAt) {
        this.zone = zone;
        this.count = count;
        this.target = target;
        this.queuedAt = queuedAt;
    }

    @Override
    public String toString() {
        return "zone " + zone + " tanks x" + count + (target >= 0 ? " -> sector " + target : " garrison");
    }
}
