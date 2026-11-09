package com.yourname.radaraddon.campaign.soldier;

/**
 * PL-016 S8 performance budget: at most {@link #PER_TICK} path searches a server tick across all soldiers (vanilla
 * GroundPathNavigation searches synchronously), and each soldier re-plans less often the farther the nearest player is; past
 * {@link #ASLEEP} blocks the soldier does not think at all (it still counts in its sector). Target looks follow the same falloff.
 * Server thread only. Pure Java, top-level; the static counter is reset by {@link #clear} on level unload.
 */
public final class SoldierPathBudget {
    public static final int PER_TICK = 4;
    /** SOLDIER-2: cells all reach floods (SoldierReach) may visit in one tick, and cover searches (SoldierCover.find) a tick. */
    public static final int FLOOD_PER_TICK = 2000, COVER_PER_TICK = 3;
    public static final double NEAR = 48, MID = 96, ASLEEP = 160;
    private static long tick = Long.MIN_VALUE;
    private static int used, floodUsed, coverUsed;

    private SoldierPathBudget() {}

    /** Takes one path search for this tick; false when the tick's budget is spent (try again next tick). */
    public static boolean take(long now) {
        roll(now);
        if (used >= PER_TICK) return false;
        used++;
        return true;
    }

    private static void roll(long now) {
        if (now != tick) { tick = now; used = 0; floodUsed = 0; coverUsed = 0; }
    }

    /** Cells a reach flood may visit now (0: the tick's flood budget is spent); the caller reports what it used with {@link #usedFlood}. */
    public static int flood(long now, int want) {
        roll(now);
        return Math.max(0, Math.min(want, FLOOD_PER_TICK - floodUsed));
    }

    public static void usedFlood(long now, int cells) {
        roll(now);
        floodUsed += Math.max(0, cells);
    }

    /** Takes one cover search for this tick; false when the tick's are spent. */
    public static boolean cover(long now) {
        roll(now);
        if (coverUsed >= COVER_PER_TICK) return false;
        coverUsed++;
        return true;
    }

    /** Ticks between path searches toward a moving goal, by distance to the nearest player. */
    public static int repath(double nearestPlayer) {
        return nearestPlayer < NEAR ? 20 : nearestPlayer < MID ? 40 : 100;
    }

    /** Ticks between target looks (line-of-sight rays and target pick), by distance to the nearest player. */
    public static int look(double nearestPlayer) {
        return nearestPlayer < NEAR ? 5 : nearestPlayer < MID ? 10 : 20;
    }

    /** Too far from every player to think this tick. */
    public static boolean asleep(double nearestPlayer) {
        return nearestPlayer > ASLEEP;
    }

    public static void clear() {
        tick = Long.MIN_VALUE;
        used = 0;
        floodUsed = 0;
        coverUsed = 0;
    }
}
