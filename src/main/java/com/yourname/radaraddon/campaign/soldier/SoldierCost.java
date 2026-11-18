package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.RadarAddonMod;

/**
 * SOLDIER-4B3 (card 3.7): the debug cost line - every second (harness, -Dradaraddon.soldier.debug=true) the soldier goals' mean
 * and longest tick (ns) and the cover / firing-position cells looked at: "[Soldier] cost goalNs <mean>/<max> coverCells <n>".
 * Counted only with the debug switch on. Server thread only. Top-level class (tick path).
 */
public final class SoldierCost {
    private static long second = Long.MIN_VALUE, total, max;
    private static int ticks, cells, denied;

    private SoldierCost() {}

    public static void goal(long now, long ns) {
        roll(now);
        total += ns;
        ticks++;
        if (ns > max) max = ns;
    }

    public static void cells(long now, int n) {
        if (!SoldierMob.DEBUG) return;   // counted only with the debug switch on (review S8)
        roll(now);
        cells += n;
    }

    /** SOLDIER-ANIM-P: a peek's per-tick look refused by the ray budget. */
    public static void peekDenied(long now) {
        if (!SoldierMob.DEBUG) return;
        roll(now);
        denied++;
    }

    private static void roll(long now) {
        long sec = now / 20;
        if (sec == second) return;
        if (second != Long.MIN_VALUE && ticks > 0)
            RadarAddonMod.LOGGER.info("[Soldier] cost goalNs {}/{} coverCells {} peekLookDenied {}", total / ticks, max, cells, denied);
        second = sec;
        total = 0;
        max = 0;
        ticks = 0;
        cells = 0;
        denied = 0;
    }
}
