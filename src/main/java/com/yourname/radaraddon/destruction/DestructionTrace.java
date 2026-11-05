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
        return line(id, x, y, z, power, rays, shipDomains, droppedShips, dosed, shipDosed, filtered, stale, broken,
                shipBroken, ticks, 0, 0, 0, 0);
    }

    public static String line(String id, double x, double y, double z, double power, int rays, String shipDomains,
                              String droppedShips, int dosed, int shipDosed, int filtered, int stale, int broken,
                              int shipBroken, long ticks, double peak, double peakToughness, double jet, int sub) {
        return line(id, x, y, z, power, rays, shipDomains, droppedShips, dosed, shipDosed, filtered, stale, broken,
                shipBroken, ticks, peak, peakToughness, jet, sub, 0, 0);
    }

    /**
     * {@code peak}/{@code peakToughness}: the strongest dose on any cell and that block's CBC toughness (it breaks
     * at 10x). {@code sub}: cells dosed but under half a crack stage, not committed. A ground blast whose cells
     * were all {@code sub} is still reported (as no-dose, with its peak), so "only cracks" can be diagnosed.
     * {@code bfRadius}/{@code bfK}: the backface effect (OP-01) radius and factor; radius 0 prints {@code bf=-}.
     */
    public static String line(String id, double x, double y, double z, double power, int rays, String shipDomains,
                              String droppedShips, int dosed, int shipDosed, int filtered, int stale, int broken,
                              int shipBroken, long ticks, double peak, double peakToughness, double jet, int sub,
                              double bfRadius, double bfK) {
        return line(id, x, y, z, power, rays, shipDomains, droppedShips, dosed, shipDosed, filtered, stale, broken,
                shipBroken, ticks, peak, peakToughness, jet, sub, bfRadius, bfK, "");
    }

    /**
     * {@code bfWhy}: why a backface candidate (sourced, power >= 13) did not trigger ({@code through}, {@code thick},
     * {@code liquid}, {@code unbreakable}, {@code weak}, {@code noincident}, ...). A candidate that triggered or met a stack
     * always gets a line, ground blasts included, so the effect can be checked from the log; {@code nostack}
     * (an air burst) does not force one.
     */
    public static String line(String id, double x, double y, double z, double power, int rays, String shipDomains,
                              String droppedShips, int dosed, int shipDosed, int filtered, int stale, int broken,
                              int shipBroken, long ticks, double peak, double peakToughness, double jet, int sub,
                              double bfRadius, double bfK, String bfWhy) {
        return line(id, x, y, z, power, rays, shipDomains, droppedShips, dosed, shipDosed, filtered, stale, broken,
                shipBroken, ticks, peak, peakToughness, jet, sub, bfRadius, bfK, bfWhy, "");
    }

    /**
     * TC-1 {@code goneShips}: ships of this blast that no longer existed when the job sampled or committed them (sunk /
     * recycled by the TAOV pool in the tick between submit and the first job step, log 11-02). A blast that broke nothing
     * on a ship because the ship was gone is verdict {@code ship-gone}, not {@code no-dose}, and lists {@code gone=[..]}.
     */
    public static String line(String id, double x, double y, double z, double power, int rays, String shipDomains,
                              String droppedShips, int dosed, int shipDosed, int filtered, int stale, int broken,
                              int shipBroken, long ticks, double peak, double peakToughness, double jet, int sub,
                              double bfRadius, double bfK, String bfWhy, String goneShips) {
        String goneList = goneShips == null ? "" : goneShips;
        boolean ship = !shipDomains.isEmpty() || !droppedShips.isEmpty() || shipDosed > 0;
        String why = bfWhy == null ? "" : bfWhy;
        boolean backface = bfRadius > 0 || !why.isEmpty() && !"nostack".equals(why);
        if (!ship && !backface && (dosed == 0 && sub == 0 || broken > 0)) return null;
        String verdict;
        if (!droppedShips.isEmpty() && shipDomains.isEmpty()) verdict = "ship-dropped";
        else if (!goneList.isEmpty() && shipBroken == 0) verdict = "ship-gone";
        else if (dosed == 0) verdict = "no-dose";
        else if (filtered >= dosed) verdict = "all-filtered";
        else if (broken == 0) verdict = "below-break";
        else if (ship && shipBroken == 0) verdict = "ship-unbroken";
        else verdict = "ok";
        return String.format(Locale.ROOT,
                "[weapon-destruction] blast %s at %.1f %.1f %.1f power=%.1f rays=%d jet=%.0f ships=[%s] dropped=[%s] dosed=%d shipDosed=%d filtered=%d stale=%d broken=%d shipBroken=%d peak=%.0f/T%.1f sub=%d bf=%s ticks=%d -> %s",
                id, x, y, z, power, rays, jet, shipDomains, droppedShips, dosed, shipDosed, filtered, stale, broken, shipBroken, peak, peakToughness, sub,
                bfRadius > 0 ? String.format(Locale.ROOT, "%.2f/%.2f", bfRadius, bfK) : why.isEmpty() ? "-" : "-:" + why, ticks, verdict)
                .replace(" ticks=", goneList.isEmpty() ? " ticks=" : " gone=[" + goneList + "] ticks=");
    }

    /**
     * FX-02: the incident direction and what the collision snapshot gave ({@code face}, {@code vel}, {@code none}),
     * inserted before {@code ticks=} so the verdict stays last. Null stays null.
     */
    public static String withImpact(String line, boolean hasIncident, double ix, double iy, double iz, String snap) {
        if (line == null) return null;
        String add = (hasIncident ? String.format(Locale.ROOT, " inc=%.2f,%.2f,%.2f", ix, iy, iz) : " inc=-")
                + " snap=" + (snap == null || snap.isEmpty() ? "none" : snap);
        int at = line.lastIndexOf(" ticks=");
        return at < 0 ? line + add : line.substring(0, at) + add + line.substring(at);
    }
}
