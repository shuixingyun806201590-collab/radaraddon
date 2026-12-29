package com.yourname.radaraddon.campaign.soldier;

/**
 * SOLDIER-2 (user 11-09: "卡住检测"): a soldier that wants to move but has not covered {@link #MIN_MOVE} blocks in
 * {@link #WINDOW} ticks asks for another path (REPATH); {@link #RESCUE_AFTER} of those within {@link #RESCUE_SPAN} ticks ask for
 * a rescue (the goal checks it is shut in and has it placed again). Moving well resets it. Pure Java, top-level; one per soldier.
 */
public final class SoldierStuck {
    public static final int WINDOW = 100, RESCUE_SPAN = 600, RESCUE_AFTER = 3;
    public static final double MIN_MOVE = 1.0;
    public static final int OK = 0, REPATH = 1, RESCUE = 2;
    private double ax, az;
    private long since = Long.MIN_VALUE, firstRepath = Long.MIN_VALUE;
    private int repaths;

    void clear() {
        repaths = 0;
        firstRepath = since = Long.MIN_VALUE;
    }

    boolean stalled(long now, int ticks) {
        return since != Long.MIN_VALUE && now - since >= ticks;
    }

    /** One look (any cadence): position, game tick, whether the brain wants the soldier to move now. */
    public int update(double x, double z, long now, boolean wantsMove) {
        if (!wantsMove || since == Long.MIN_VALUE || Math.hypot(x - ax, z - az) >= MIN_MOVE) {
            if (since != Long.MIN_VALUE && Math.hypot(x - ax, z - az) >= MIN_MOVE && now - firstRepath > RESCUE_SPAN) repaths = 0;
            ax = x;
            az = z;
            since = now;
            return OK;
        }
        if (now - since < WINDOW) return OK;
        ax = x;
        az = z;
        since = now;
        if (repaths == 0 || now - firstRepath > RESCUE_SPAN) { firstRepath = now; repaths = 0; }
        repaths++;
        if (repaths >= RESCUE_AFTER) { repaths = 0; return RESCUE; }
        return REPATH;
    }
}
