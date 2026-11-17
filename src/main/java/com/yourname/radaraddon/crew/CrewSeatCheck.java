package com.yourname.radaraddon.crew;

import java.util.List;

/**
 * CREW-P1 card 3.3: the seat entity's self check, the only "seat is gone" rule that VS ship assembly cannot fool (VS clears the
 * source cell with onRemove(isMoving=false), so onRemove cannot tell a move from a removal). Pure.
 * <ul>
 * <li>footing PRESENT (our seat with the same id under the seat entity) -> keep, misses reset;</li>
 * <li>footing UNLOADED -> keep, misses unchanged (a chunk not ready is not a missing seat);</li>
 * <li>ship gone ({@code goneAt >= 0}: the VS deleteShip hook fired, card 3.3b; or footing ORPHAN = the seat is at a shipyard
 *     position whose ship no longer exists, the polling fallback) -> the same-id search (a disassembly that put the blocks back
 *     in the world) -> MOVE; none yet and within {@link CrewRules#SHIP_GONE_GRACE_TICKS} -> WAIT (no miss counted); after that
 *     -> STAND: every rider gets off alive at the last known world point. A deleted ship never kills (r4 review 1);</li>
 * <li>footing ABSENT -> the nearest same-id seat elsewhere that has no seat entity on it and lies within the threshold of the
 *     reference point -> move there; none -> one more miss; {@link CrewRules#SEAT_MISSES_TO_DIE} in a row -> die.</li>
 * </ul>
 */
public final class CrewSeatCheck {
    private CrewSeatCheck() {}

    public static final int PRESENT = 0, ABSENT = 1, UNLOADED = 2, ORPHAN = 3;
    public static final int KEEP = 0, MOVE = 1, MISS = 2, DIE = 3, STAND = 4, WAIT = 5;

    /** Without the ship-gone state (no deletion seen). */
    public static CrewSeatVerdict check(int footing, List<CrewSeatCandidate> candidates, double[] reference, double threshold, int misses) {
        return check(footing, candidates, reference, threshold, misses, 0, -1);
    }

    public static CrewSeatVerdict check(int footing, List<CrewSeatCandidate> candidates, double[] reference, double threshold, int misses,
                               long now, long goneAt) {
        if (footing == ORPHAN && goneAt < 0) goneAt = now;
        boolean gone = goneAt >= 0;
        if (footing == PRESENT) return new CrewSeatVerdict(KEEP, -1, 0, -1);
        if (footing == UNLOADED && !gone) return new CrewSeatVerdict(KEEP, -1, misses, -1);
        int best = -1;
        double bestD = Double.POSITIVE_INFINITY;
        if (candidates != null && CrewRules.inWorld(reference)) {
            for (int i = 0; i < candidates.size(); i++) {
                CrewSeatCandidate c = candidates.get(i);
                if (c == null || c.taken() || !CrewRules.inWorld(c.world())) continue;
                double d = CrewRules.dist(c.world(), reference);
                if (d <= threshold && d < bestD) {
                    best = i;
                    bestD = d;
                }
            }
        }
        if (best >= 0) return new CrewSeatVerdict(MOVE, best, 0, -1);
        if (gone) {
            if (now - goneAt < CrewRules.SHIP_GONE_GRACE_TICKS) return new CrewSeatVerdict(WAIT, -1, 0, goneAt);
            return new CrewSeatVerdict(STAND, -1, 0, goneAt);
        }
        int m = misses + 1;
        return new CrewSeatVerdict(m >= CrewRules.SEAT_MISSES_TO_DIE ? DIE : MISS, -1, m, -1);
    }

    /**
     * Code review 1: the extra checks right after the seat block left its cell without a "moving" flag (VS assembly looks exactly
     * like that). They only look for where the seat went: a MOVE (or the ship-gone verdicts) is taken, a miss is not counted and
     * never kills - the ordinary interval check keeps that job, so a slow VS placement cannot cost two misses in two ticks.
     */
    public static CrewSeatVerdict probe(int footing, List<CrewSeatCandidate> candidates, double[] reference, double threshold, int misses,
                                        long now, long goneAt) {
        CrewSeatVerdict v = check(footing, candidates, reference, threshold, misses, now, goneAt);
        if (v.action() == MISS || v.action() == DIE) return new CrewSeatVerdict(KEEP, -1, misses, goneAt);
        return v;
    }
}
