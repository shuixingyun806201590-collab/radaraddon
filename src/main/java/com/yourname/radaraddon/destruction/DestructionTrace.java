package com.yourname.radaraddon.destruction;

import java.util.Locale;

/**
 * One log line per blast that touched a ship or broke nothing it dosed. Ordinary ground blasts that break
 * blocks stay silent. "Bomb hit the ship, nothing broke" then says which stage stopped it: a ship that never got
 * a domain, cells dosed but filtered by a protection listener, dose below CBC's break line, or no dose at all.
 * Pure formatting so the decision is testable without a world.
 */
public final class DestructionTrace {
    private DestructionTrace() {}

    /** @return the line to log, or null when this blast is not worth a line */
    public static String line(String id, double x, double y, double z, double power, int rays, String shipDomains,
                              String droppedShips, int dosed, int shipDosed, int filtered, int stale, int broken,
                              int shipBroken, long ticks) {
        boolean ship = !shipDomains.isEmpty() || !droppedShips.isEmpty() || shipDosed > 0;
        if (!ship && (dosed == 0 || broken > 0)) return null;
        String verdict;
        if (!droppedShips.isEmpty() && shipDomains.isEmpty()) verdict = "ship-dropped";
        else if (dosed == 0) verdict = "no-dose";
        else if (filtered >= dosed) verdict = "all-filtered";
        else if (broken == 0) verdict = "below-break";
        else if (ship && shipBroken == 0) verdict = "ship-unbroken";
        else verdict = "ok";
        return String.format(Locale.ROOT,
                "[weapon-destruction] blast %s at %.1f %.1f %.1f power=%.1f rays=%d ships=[%s] dropped=[%s] dosed=%d shipDosed=%d filtered=%d stale=%d broken=%d shipBroken=%d ticks=%d -> %s",
                id, x, y, z, power, rays, shipDomains, droppedShips, dosed, shipDosed, filtered, stale, broken, shipBroken, ticks, verdict);
    }
}
