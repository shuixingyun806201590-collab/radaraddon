package com.yourname.radaraddon.crew;

import java.util.List;

/**
 * CREW-P1 card 3.3: the seat entity's self check, the only "seat is gone" rule that VS ship assembly cannot fool (VS clears the
 * source cell with onRemove(isMoving=false), so onRemove cannot tell a move from a removal). Pure.
 * <ul>
 * <li>footing PRESENT (our seat with the same id under the seat entity) -> keep, misses reset;</li>
 * <li>footing UNLOADED -> keep, misses unchanged (a chunk not ready is not a missing seat);</li>
 * <li>footing ABSENT -> the nearest same-id seat elsewhere that has no seat entity on it and lies within the threshold of the
 *     reference point -> move there; none -> one more miss; {@link CrewRules#SEAT_MISSES_TO_DIE} in a row -> die.</li>
 * </ul>
 */
public final class CrewSeatCheck {
    private CrewSeatCheck() {}

    public static final int PRESENT = 0, ABSENT = 1, UNLOADED = 2;
    public static final int KEEP = 0, MOVE = 1, MISS = 2, DIE = 3;

    /** A same-id seat found loaded elsewhere: its world point and whether a seat entity already sits on it. */
    public record Candidate(double[] world, boolean taken) {}

    /** action; target = candidate index for MOVE; misses = the new consecutive miss count. */
    public record Result(int action, int target, int misses) {}

    public static Result check(int footing, List<Candidate> candidates, double[] reference, double threshold, int misses) {
        if (footing == PRESENT) return new Result(KEEP, -1, 0);
        if (footing == UNLOADED) return new Result(KEEP, -1, misses);
        int best = -1;
        double bestD = Double.POSITIVE_INFINITY;
        if (candidates != null && CrewRules.inWorld(reference)) {
            for (int i = 0; i < candidates.size(); i++) {
                Candidate c = candidates.get(i);
                if (c == null || c.taken() || !CrewRules.inWorld(c.world())) continue;
                double d = CrewRules.dist(c.world(), reference);
                if (d <= threshold && d < bestD) {
                    best = i;
                    bestD = d;
                }
            }
        }
        if (best >= 0) return new Result(MOVE, best, 0);
        int m = misses + 1;
        return new Result(m >= CrewRules.SEAT_MISSES_TO_DIE ? DIE : MISS, -1, m);
    }
}
