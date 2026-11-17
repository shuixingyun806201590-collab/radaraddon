package com.yourname.radaraddon.hullwalk;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Shared hull walking (PA-1; crew boarding) (card 3.1, K5, K6, K8): the route a carrier follows through a hull, A* over {@link ShipCells}. Pure, top-level.
 * <ul>
 *   <li>Walked cells are cabin cells with a floor under them; ladder cells above the bottom one are entered only by climbing.
 *       Cabin cells ({@link ShipCells#inside}): the roof top and the ground around the hull are never walked.
 *       The start and the goal are exceptions: they may be outside stations (K8) or, for the goal, a seat cell.</li>
 *   <li>Moves: 4 horizontal neighbours (no diagonals); one-cell step up (head room over the current cell) or down (room for
 *       the body over the lower cell); straight up / down a ladder.</li>
 *   <li>Doors and trapdoors are passable; the step says it must be opened first ({@link ShipRouteStep#opens}).</li>
 *   <li>The search stops after {@code maxNodes} expansions: no route (K6 budget).</li>
 * </ul>
 */
public final class ShipRoute {
    private ShipRoute() {}

    public static final int WALK = 0, STEP_UP = 1, STEP_DOWN = 2, CLIMB_UP = 3, CLIMB_DOWN = 4;
    static final double COST_WALK = 1, COST_STEP = 1.5, COST_CLIMB = 2, COST_DOOR = 1;
    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    public static String actionName(int a) {
        switch (a) {
            case STEP_UP: return "^";
            case STEP_DOWN: return "v";
            case CLIMB_UP: return "L^";
            case CLIMB_DOWN: return "Lv";
            default: return "";
        }
    }

    /** A walked cell, or the goal (an outside station or a seat may be the goal), or a passable cell that is the goal. */
    static boolean enterable(ShipCells c, int x, int y, int z, int[] goal) {
        if (goal[0] == x && goal[1] == y && goal[2] == z) {
            if (c.at(x, y, z) == ShipCells.SEAT) return c.passable(x, y + 1, z);
            return c.passable(x, y, z) && c.passable(x, y + 1, z);
        }
        return c.inside(x, y, z) && c.floor(x, y - 1, z);   // walked into on foot: a floor under it (mid-ladder only by climbing)
    }

    /** Entered by climbing: a ladder / hatch cell, or a walked cell (the bottom of a ladder, or the goal). */
    static boolean climbInto(ShipCells c, int x, int y, int z, int[] goal) {
        return c.climbable(x, y, z) && c.inside(x, y, z) || enterable(c, x, y, z, goal);
    }

    /** The cells from {@code from} to {@code goal} (both included), or null when there is none within {@code maxNodes}. */
    public static List<ShipRouteStep> find(ShipCells c, int[] from, int[] goal, int maxNodes) {
        if (c == null || from == null || goal == null || maxNodes <= 0) return null;
        if (!c.passable(from[0], from[1], from[2]) || !c.passable(from[0], from[1] + 1, from[2])) return null;
        long start = ShipCells.key(from[0], from[1], from[2]), end = ShipCells.key(goal[0], goal[1], goal[2]);
        Map<Long, Double> g = new HashMap<>();
        Map<Long, long[]> came = new HashMap<>();          // key -> {previous key, action, opens}
        Map<Long, int[]> pos = new HashMap<>();
        // {f as raw bits (f >= 0, so the bit order is the numeric order), cell key}: keys are 63-bit, a double would lose them
        PriorityQueue<long[]> open = new PriorityQueue<>((a, b) -> Long.compare(a[0], b[0]));
        g.put(start, 0.0);
        pos.put(start, from.clone());
        open.add(new long[]{Double.doubleToLongBits(h(from, goal)), start});
        int expanded = 0;
        while (!open.isEmpty()) {
            long[] top = open.poll();
            long k = top[1];
            int[] n = pos.get(k);
            double gn = g.get(k);
            if (Double.longBitsToDouble(top[0]) > gn + h(n, goal) + 1e-9) continue;   // stale entry
            if (k == end) return build(c, came, pos, start, end);
            if (++expanded > maxNodes) return null;
            int x = n[0], y = n[1], z = n[2];
            for (int[] d : DIRS) {
                int nx = x + d[0], nz = z + d[1];
                if (enterable(c, nx, y, nz, goal)) relax(c, open, g, came, pos, k, gn, nx, y, nz, WALK, COST_WALK, goal);
                if (c.passable(x, y + 2, z) && enterable(c, nx, y + 1, nz, goal))
                    relax(c, open, g, came, pos, k, gn, nx, y + 1, nz, STEP_UP, COST_STEP, goal);
                if (c.passable(nx, y + 1, nz) && enterable(c, nx, y - 1, nz, goal))
                    relax(c, open, g, came, pos, k, gn, nx, y - 1, nz, STEP_DOWN, COST_STEP, goal);
            }
            // ladders (and an open hatch on top of one): up into a ladder or cabin cell; down into a ladder cell
            if (c.climbable(x, y, z) && c.passable(x, y + 2, z) && c.passable(x, y + 1, z)
                    && climbInto(c, x, y + 1, z, goal))
                relax(c, open, g, came, pos, k, gn, x, y + 1, z, CLIMB_UP, COST_CLIMB, goal);
            if (c.climbable(x, y - 1, z) && climbInto(c, x, y - 1, z, goal))
                relax(c, open, g, came, pos, k, gn, x, y - 1, z, CLIMB_DOWN, COST_CLIMB, goal);
        }
        return null;
    }

    /** Admissible: every move costs at least 0.75 per unit of Manhattan distance it covers. */
    static double h(int[] a, int[] b) {
        return 0.75 * (Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) + Math.abs(a[2] - b[2]));
    }

    private static void relax(ShipCells c, PriorityQueue<long[]> open, Map<Long, Double> g, Map<Long, long[]> came,
                              Map<Long, int[]> pos, long from, double gFrom, int x, int y, int z, int action, double cost, int[] goal) {
        boolean opens = c.needsOpening(x, y, z);
        double ng = gFrom + cost + (opens ? COST_DOOR : 0);
        long k = ShipCells.key(x, y, z);
        Double old = g.get(k);
        if (old != null && old <= ng) return;
        g.put(k, ng);
        came.put(k, new long[]{from, action, opens ? 1 : 0});
        int[] p = {x, y, z};
        pos.put(k, p);
        open.add(new long[]{Double.doubleToLongBits(ng + h(p, goal)), k});
    }

    private static List<ShipRouteStep> build(ShipCells c, Map<Long, long[]> came, Map<Long, int[]> pos, long start, long end) {
        List<ShipRouteStep> out = new ArrayList<>();
        long k = end;
        while (k != start) {
            long[] cf = came.get(k);
            int[] p = pos.get(k);
            out.add(new ShipRouteStep(p[0], p[1], p[2], (int) cf[1], cf[2] == 1));
            k = cf[0];
        }
        int[] s = pos.get(start);
        out.add(new ShipRouteStep(s[0], s[1], s[2], WALK, c.needsOpening(s[0], s[1], s[2])));
        Collections.reverse(out);
        return out;
    }

    /** Route length in cells walked (for "innermost seat first", K7). */
    public static int length(List<ShipRouteStep> r) {
        return r == null ? Integer.MAX_VALUE : r.size() - 1;
    }
}
