package com.yourname.radaraddon.hullwalk;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Shared hull walking (PA-1 card 3.1, K5, K6, K8; CREW-P1b card 3.1, R1, R16): a route through a hull, A* over
 * {@link ShipCells}. Pure, top-level.
 * <ul>
 *   <li>Walked cells have a floor under them; with {@link ShipRouteOptions#exterior} off (paratroopers) they must also be cabin
 *       cells under a roof, so the roof top and the ground around the hull are never walked. Ladder cells above the bottom one
 *       are entered only by climbing. Starts and goals are exceptions: outside stations (K8), a seat goal, a seat start
 *       (leaving).</li>
 *   <li>Moves: 4 horizontal neighbours (no diagonals); one-cell step up (head room over the current cell) or down (room for the
 *       body over the lower cell); straight up / down a ladder (or an open hatch on top of one); with the crew options also a
 *       scripted climb of 2..maxVault cells ({@link #VAULT}), a drop of 2..maxDrop ({@link #DROP}), and straight through a
 *       wooden trapdoor hatch without a ladder ({@link #HATCH_DOWN} / {@link #HATCH_UP}).</li>
 *   <li>Doors and trapdoors are passable; the step says one must be opened first ({@link ShipRouteStep#opens}).</li>
 *   <li>A seat goal is entered from the cell before it: a horizontal move = stand there and sit; a hatch move = drop into the seat
 *       (R1). Costs never go below 0.75 per cell of Manhattan distance (the heuristic), so routes are shortest (R16).</li>
 *   <li>The search stops after {@code maxNodes} expansions: no route (K6 budget).</li>
 * </ul>
 */
public final class ShipRoute {
    private ShipRoute() {}

    public static final int WALK = 0, STEP_UP = 1, STEP_DOWN = 2, CLIMB_UP = 3, CLIMB_DOWN = 4, VAULT = 5, DROP = 6,
            HATCH_DOWN = 7, HATCH_UP = 8;
    static final double COST_WALK = 1, COST_STEP = 1.5, COST_CLIMB = 2, COST_DOOR = 1;
    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    public static String actionName(int a) {
        switch (a) {
            case STEP_UP: return "^";
            case STEP_DOWN: return "v";
            case CLIMB_UP: return "L^";
            case CLIMB_DOWN: return "Lv";
            case VAULT: return "V^";
            case DROP: return "Dv";
            case HATCH_DOWN: return "Hv";
            case HATCH_UP: return "H^";
            default: return "";
        }
    }

    /** Scripted (not walked) moves: the MC side moves the body itself (climb animation / hatch). */
    public static boolean scripted(int action) {
        return action == VAULT || action == HATCH_DOWN || action == HATCH_UP;
    }

    /** Something to stand on: a full block, or (crew) a closed wooden hatch. */
    static boolean floorAt(ShipCells c, ShipRouteOptions o, int x, int y, int z) {
        return c.floor(x, y, z) || o.hatches && c.at(x, y, z) == ShipCells.TRAPDOOR;
    }

    /** A cell walked into on foot: body room, a floor under it, and (paratroopers) under a roof. */
    static boolean walkable(ShipCells c, ShipRouteOptions o, int x, int y, int z) {
        return c.passable(x, y, z) && c.passable(x, y + 1, z) && floorAt(c, o, x, y - 1, z) && (o.exterior || c.roofed(x, y, z));
    }

    static boolean isGoal(Set<Long> goals, int x, int y, int z) {
        return goals.contains(ShipCells.key(x, y, z));
    }

    /** A walked cell, or a goal (an outside station, or a seat). */
    static boolean enterable(ShipCells c, ShipRouteOptions o, int x, int y, int z, Set<Long> goals) {
        if (isGoal(goals, x, y, z)) {
            if (c.at(x, y, z) == ShipCells.SEAT) return !o.seatHeadroom || c.passable(x, y + 1, z);
            return c.passable(x, y, z) && c.passable(x, y + 1, z);
        }
        return walkable(c, o, x, y, z);
    }

    /** Entered by climbing: a ladder / hatch cell, or a walked cell (the bottom of a ladder, or the goal). */
    static boolean climbInto(ShipCells c, ShipRouteOptions o, int x, int y, int z, Set<Long> goals) {
        return c.climbable(x, y, z) && (o.exterior ? c.standable(x, y, z) : c.inside(x, y, z)) || enterable(c, o, x, y, z, goals);
    }

    private static boolean columnFree(ShipCells c, int x, int z, int y0, int y1) {
        for (int y = y0; y <= y1; y++) if (!c.passable(x, y, z)) return false;
        return true;
    }

    /** Free and no hatch in it: a climb or a drop never goes through a trapdoor (only HATCH_DOWN / HATCH_UP do, opening it). */
    private static boolean clearNoHatch(ShipCells c, int x, int z, int y0, int y1) {
        for (int y = y0; y <= y1; y++) if (!c.passable(x, y, z) || c.at(x, y, z) == ShipCells.TRAPDOOR) return false;
        return true;
    }

    /** Paratrooper semantics, one start and one goal (cell list including both, or null). */
    public static List<ShipRouteStep> find(ShipCells c, int[] from, int[] goal, int maxNodes) {
        return find(c, from, goal, maxNodes, ShipRouteOptions.PARA);
    }

    public static List<ShipRouteStep> find(ShipCells c, int[] from, int[] goal, int maxNodes, ShipRouteOptions o) {
        if (from == null || goal == null) return null;
        List<int[]> s = new ArrayList<>();
        s.add(from);
        List<int[]> g = new ArrayList<>();
        g.add(goal);
        return search(c, s, null, g, maxNodes, o);
    }

    /**
     * Multi-source / multi-goal search (CREW-P1b 3.1): from any start (with an optional initial cost each, e.g. the walk to that
     * station) to any goal. A start must have room for the body, or be a seat (leaving it).
     */
    public static List<ShipRouteStep> search(ShipCells c, List<int[]> starts, double[] startCost, List<int[]> goalCells, int maxNodes,
                                             ShipRouteOptions o) {
        if (c == null || starts == null || goalCells == null || goalCells.isEmpty() || maxNodes <= 0 || o == null) return null;
        Set<Long> goals = new HashSet<>();
        for (int[] g : goalCells) goals.add(ShipCells.key(g[0], g[1], g[2]));
        Map<Long, Double> g = new HashMap<>();
        Map<Long, long[]> came = new HashMap<>();          // key -> {previous key, action, opens}
        Map<Long, int[]> pos = new HashMap<>();
        Set<Long> startKeys = new HashSet<>();
        // {f as raw bits (f >= 0, so the bit order is the numeric order), cell key}: keys are 63-bit, a double would lose them
        PriorityQueue<long[]> open = new PriorityQueue<>((a, b) -> Long.compare(a[0], b[0]));
        for (int i = 0; i < starts.size(); i++) {
            int[] s = starts.get(i);
            if (s == null) continue;
            boolean seat = c.at(s[0], s[1], s[2]) == ShipCells.SEAT;
            if (!seat && (!c.passable(s[0], s[1], s[2]) || !c.passable(s[0], s[1] + 1, s[2]))) continue;
            long k = ShipCells.key(s[0], s[1], s[2]);
            double g0 = startCost == null || i >= startCost.length ? 0 : Math.max(0, startCost[i]);
            Double old = g.get(k);
            if (old != null && old <= g0) continue;
            g.put(k, g0);
            pos.put(k, s.clone());
            startKeys.add(k);
            open.add(new long[]{Double.doubleToLongBits(g0 + h(s, goalCells)), k});
        }
        int expanded = 0;
        while (!open.isEmpty()) {
            long[] top = open.poll();
            long k = top[1];
            int[] n = pos.get(k);
            double gn = g.get(k);
            if (Double.longBitsToDouble(top[0]) > gn + h(n, goalCells) + 1e-9) continue;   // stale entry
            if (goals.contains(k)) return build(c, came, pos, startKeys, k);
            if (++expanded > maxNodes) return null;
            int x = n[0], y = n[1], z = n[2];
            boolean inSeat = c.at(x, y, z) == ShipCells.SEAT;
            for (int[] d : DIRS) {
                int nx = x + d[0], nz = z + d[1];
                if (enterable(c, o, nx, y, nz, goals)) relax(c, open, g, came, pos, k, gn, nx, y, nz, WALK, COST_WALK, false, goalCells);
                if (inSeat) continue;                                               // out of a seat: level only
                if (c.passable(x, y + 2, z) && enterable(c, o, nx, y + 1, nz, goals))
                    relax(c, open, g, came, pos, k, gn, nx, y + 1, nz, STEP_UP, COST_STEP, false, goalCells);
                if (c.passable(nx, y + 1, nz) && enterable(c, o, nx, y - 1, nz, goals))
                    relax(c, open, g, came, pos, k, gn, nx, y - 1, nz, STEP_DOWN, COST_STEP, false, goalCells);
                for (int v = 2; v <= o.maxVault; v++)
                    if (clearNoHatch(c, x, z, y + 1, y + v + 1) && clearNoHatch(c, nx, nz, y + v + 1, y + v + 1)
                            && c.at(nx, y + v, nz) != ShipCells.TRAPDOOR && enterable(c, o, nx, y + v, nz, goals))
                        relax(c, open, g, came, pos, k, gn, nx, y + v, nz, VAULT, 1 + 0.75 * v, false, goalCells);
                for (int v = 2; v <= o.maxDrop; v++)
                    if (clearNoHatch(c, nx, nz, y - v + 1, y + 1) && enterable(c, o, nx, y - v, nz, goals))
                        relax(c, open, g, came, pos, k, gn, nx, y - v, nz, DROP, 1 + 0.75 * v, false, goalCells);
            }
            if (!inSeat) {
                // ladders (and an open hatch on top of one): up into a ladder or cabin cell; down into a ladder cell
                if (c.climbable(x, y, z) && c.passable(x, y + 2, z) && c.passable(x, y + 1, z) && climbInto(c, o, x, y + 1, z, goals))
                    relax(c, open, g, came, pos, k, gn, x, y + 1, z, CLIMB_UP, COST_CLIMB, false, goalCells);
                if (c.climbable(x, y - 1, z) && climbInto(c, o, x, y - 1, z, goals))
                    relax(c, open, g, came, pos, k, gn, x, y - 1, z, CLIMB_DOWN, COST_CLIMB, false, goalCells);
            }
            if (o.hatches) {
                // standing on a hatch: through it, 2..3 cells down (into a seat, or onto a floor)
                if (!inSeat && c.at(x, y - 1, z) == ShipCells.TRAPDOOR)
                    for (int ty = y - 2; ty >= y - 3; ty--)
                        if (columnFree(c, x, z, ty + 1, y - 1) && enterable(c, o, x, ty, z, goals))
                            relax(c, open, g, came, pos, k, gn, x, ty, z, HATCH_DOWN, y - ty, true, goalCells);
                // under a hatch (also from a seat): up through it onto the hatch, 2..3 cells up
                for (int ty = y + 2; ty <= y + 3; ty++)
                    if (c.at(x, ty - 1, z) == ShipCells.TRAPDOOR && columnFree(c, x, z, y + 1, ty + 1) && enterable(c, o, x, ty, z, goals))
                        relax(c, open, g, came, pos, k, gn, x, ty, z, HATCH_UP, ty - y, true, goalCells);
            }
        }
        return null;
    }

    /** Admissible: every move costs at least 0.75 per unit of Manhattan distance it covers; nearest goal. */
    static double h(int[] a, List<int[]> goals) {
        double best = Double.POSITIVE_INFINITY;
        for (int[] b : goals) best = Math.min(best, h(a, b));
        return best;
    }

    static double h(int[] a, int[] b) {
        return 0.75 * (Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) + Math.abs(a[2] - b[2]));
    }

    private static void relax(ShipCells c, PriorityQueue<long[]> open, Map<Long, Double> g, Map<Long, long[]> came,
                              Map<Long, int[]> pos, long from, double gFrom, int x, int y, int z, int action, double cost,
                              boolean forceOpen, List<int[]> goals) {
        boolean opens = forceOpen || c.needsOpening(x, y, z);
        double ng = gFrom + cost + (opens ? COST_DOOR : 0);
        long k = ShipCells.key(x, y, z);
        Double old = g.get(k);
        if (old != null && old <= ng) return;
        g.put(k, ng);
        came.put(k, new long[]{from, action, opens ? 1 : 0});
        int[] p = {x, y, z};
        pos.put(k, p);
        open.add(new long[]{Double.doubleToLongBits(ng + h(p, goals)), k});
    }

    private static List<ShipRouteStep> build(ShipCells c, Map<Long, long[]> came, Map<Long, int[]> pos, Set<Long> starts, long end) {
        List<ShipRouteStep> out = new ArrayList<>();
        long k = end;
        while (!starts.contains(k)) {
            long[] cf = came.get(k);
            int[] p = pos.get(k);
            out.add(new ShipRouteStep(p[0], p[1], p[2], (int) cf[1], cf[2] == 1));
            k = cf[0];
        }
        int[] s = pos.get(k);
        out.add(new ShipRouteStep(s[0], s[1], s[2], WALK, c.needsOpening(s[0], s[1], s[2])));
        Collections.reverse(out);
        return out;
    }

    /** The cost of a route as the search counts it (R16 tests: the multi-start route is the cheapest single-start one). */
    public static double cost(List<ShipRouteStep> r) {
        if (r == null) return Double.POSITIVE_INFINITY;
        double sum = 0;
        for (int i = 1; i < r.size(); i++) {
            ShipRouteStep a = r.get(i - 1), b = r.get(i);
            int dy = Math.abs(b.y - a.y);
            double c;
            switch (b.action) {
                case STEP_UP: case STEP_DOWN: c = COST_STEP; break;
                case CLIMB_UP: case CLIMB_DOWN: c = COST_CLIMB; break;
                case VAULT: case DROP: c = 1 + 0.75 * dy; break;
                case HATCH_DOWN: case HATCH_UP: c = dy; break;
                default: c = COST_WALK;
            }
            sum += c + (b.opens ? COST_DOOR : 0);
        }
        return sum;
    }

    /** Route length in cells walked (for "innermost seat first", K7). */
    public static int length(List<ShipRouteStep> r) {
        return r == null ? Integer.MAX_VALUE : r.size() - 1;
    }

    /** The goal cells of a seat for {@link #search}: the seat itself (R1: a route ends by sitting from the cell before it). */
    public static List<int[]> seatGoal(int[] seat) {
        List<int[]> l = new ArrayList<>();
        l.add(seat.clone());
        return l;
    }
}
