package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;

/**
 * Time budget for one campaign tick (user 10-25 "技术突破类型的优化"; hitch 10-25: campaign ticks up to 2.6 s when node placement,
 * materialization and sighting landed on the same 20-tick boundary). The light per-tick work always runs; each heavy operation
 * (laying a node, materializing a hull, filling the TAOV pool) asks take() first: past BUDGET_NS it waits for the next round, but
 * one heavy operation per tick always goes, so nothing starves. A tick over SLOW_LOG_NS logs where its time went. Top-level class.
 */
final class CampaignBudget {
    private CampaignBudget() {}

    static final long BUDGET_NS = 6_000_000L, SLOW_LOG_NS = 50_000_000L, LOG_GAP = 600;
    static final int COMBAT = 0, THREATS = 1, UNITS = 2, ANIMATE = 3, WRECK = 4, BASES = 5, NODES = 6, FRONT = 7, INTRUDERS = 8,
            SCHEDULE = 9, INTEL = 10, RAIDS = 11, REWARDS = 12, POOL = 13;
    static final String[] PART = {"combat", "threats", "units", "pallet", "wreck", "bases", "nodes", "front", "intruders", "schedule",
            "intel", "raids", "rewards", "pool"};
    private static final long[] SPENT = new long[PART.length];
    private static long start, lastLog = Long.MIN_VALUE / 2;
    private static boolean heavyDone, spiked;
    private static int deferred, holdTicks;

    private static boolean recovering;
    private static CampaignTickPace owner; // timing state only, no world reference

    static void begin(CampaignTickPace pace) {
        if (pace != owner) {
            holdTicks = 0;
            lastLog = Long.MIN_VALUE / 2;
            owner = pace;
        }
        begin(pace.begin(System.nanoTime()));
    }

    static void begin() { begin(false); }

    static void begin(boolean catchingUp) {
        recovering = catchingUp;
        start = System.nanoTime();
        java.util.Arrays.fill(SPENT, 0);
        heavyDone = false;
        spiked = false;
        deferred = 0;
        if (holdTicks > 0) holdTicks--;
    }

    /** Charges the time since {@code since} to a part; returns now. */
    static long mark(int part, long since) {
        long now = System.nanoTime();
        SPENT[part] += now - since;
        return now;
    }

    static long remaining() {
        return recovering || spiked || holdTicks > 0 ? 0 : Math.max(0, BUDGET_NS - (System.nanoTime() - start));
    }

    static boolean room() {
        return !recovering && !spiked && holdTicks == 0 && System.nanoTime() - start < BUDGET_NS;
    }

    /** May a heavy operation run now: inside the budget, or the first one this tick. False counts it as deferred. */
    static boolean take() {
        if (holdTicks > 0) { // PERF2-S: catch-up ticks after a big TAOV spawn
            deferred++;
            return false;
        }
        if (heavyDone && !room()) {
            deferred++;
            return false;
        }
        heavyDone = true;
        return true;
    }

    /** Nothing heavy ran this tick and there is room: optional work (pool warm-up) only then. */
    static boolean idle() {
        return holdTicks == 0 && !heavyDone && room();
    }

    static boolean catchingUp() { return recovering || spiked || holdTicks > 0; }

    /** Nothing heavy has run yet this tick (the light per-tick work does not count) and no catch-up hold: a big spawn may go (CampaignSpawnPace). */
    static boolean fresh() {
        return !recovering && holdTicks == 0 && !heavyDone && !spiked;
    }

    /**
     * PERF2-S: a heavy TAOV spawn just ran. The rest of this tick's heavy work waits, and so does the next {@code ticks} ticks' (the
     * server runs them back to back to catch up; heavy work there only deepens the lag).
     */
    static void spike(int ticks) {
        heavyDone = true;
        spiked = true;
        holdTicks = Math.max(holdTicks, ticks + 1); // begin() decrements before checking the next tick.
    }

    static void end(long clock) {
        long total = System.nanoTime() - start;
        if (total < SLOW_LOG_NS || clock - lastLog < LOG_GAP) return;
        lastLog = clock;
        StringBuilder b = new StringBuilder();
        Integer[] order = new Integer[PART.length];
        for (int i = 0; i < order.length; i++) order[i] = i;
        java.util.Arrays.sort(order, new CampaignBudgetOrder(SPENT));
        for (int i : order) {
            if (SPENT[i] < 1_000_000L) break;
            if (b.length() > 0) b.append(", ");
            b.append(PART[i]).append(' ').append(SPENT[i] / 1_000_000L).append(" ms");
        }
        RadarAddonMod.LOGGER.warn("Campaign tick {} ms: {} (heavy work deferred this tick: {})", total / 1_000_000L, b, deferred);
    }
}
