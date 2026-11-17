package com.yourname.radaraddon.hullwalk;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Shared hull walking (CREW-P1b card 3.2 "one at a time", R3; code review 8.2 C1): which cells a walker must hold to take each
 * step of its route, and which it lets go once it stands on a later cell. Keys are {@link ShipCells#key}. Pure, top-level.
 * <ul>
 *   <li>a door / hatch the step passes ({@link #doorCells});</li>
 *   <li>the cell the body goes to - so the entry (first cell on the hull) takes one climber at a time, nobody drops onto
 *       somebody in a hatch's landing cell, and two people waiting for one door never share the cell before it (container
 *       door3 run 11-17: they pushed each other there and one stalled into a re-plan);</li>
 *   <li>the step BEFORE a hatch move: that hatch too - standing on a hatch (or under it) is already "at" it (C1 2: the next one
 *       used to walk onto an open hatch while the first was still going through).</li>
 * </ul>
 * A cell is held until the walker stands on a cell whose own step no longer needs it ({@link #release}).
 */
public final class HullLocks {
    private HullLocks() {}

    public static boolean hatchMove(int action) {
        return action == ShipRoute.HATCH_DOWN || action == ShipRoute.HATCH_UP;
    }

    /** Door / hatch cells a move passes: the body's two cells at the target, and for hatch moves the whole column. */
    public static long[] doorCells(ShipCells c, ShipRouteStep a, ShipRouteStep b) {
        List<Long> out = new ArrayList<>();
        int y0 = Math.min(a.y, b.y), y1 = Math.max(a.y, b.y) + 1;
        boolean column = hatchMove(b.action);
        for (int y = column ? y0 : b.y; y <= (column ? y1 : b.y + 1); y++) {
            char ch = c.at(b.x, y, b.z);
            if (ch != ShipCells.DOOR && ch != ShipCells.TRAPDOOR) continue;
            int yy = ch == ShipCells.DOOR && c.at(b.x, y - 1, b.z) == ShipCells.DOOR ? y - 1 : y;   // a door by its lower half
            long k = ShipCells.key(b.x, yy, b.z);
            if (!out.contains(k)) out.add(k);
        }
        long[] r = new long[out.size()];
        for (int i = 0; i < r.length; i++) r[i] = out.get(i);
        return r;
    }

    /** Cells to hold for step k (1..n-1) of the route. */
    public static Map<Integer, long[]> locks(ShipCells c, List<ShipRouteStep> r, boolean exit) {
        Map<Integer, long[]> out = new HashMap<>();
        for (int k = 1; k < r.size(); k++) {
            Set<Long> s = new HashSet<>();
            for (long d : doorCells(c, r.get(k - 1), r.get(k))) s.add(d);
            ShipRouteStep b = r.get(k);
            s.add(ShipCells.key(b.x, b.y, b.z));
            if (k + 1 < r.size() && hatchMove(r.get(k + 1).action)) for (long d : doorCells(c, b, r.get(k + 1))) s.add(d);
            if (s.isEmpty()) continue;
            long[] a = new long[s.size()];
            int i = 0;
            for (long x : s) a[i++] = x;
            out.put(k, a);
        }
        return out;
    }

    /** Standing on route cell {@code here}: the held cells no step from {@code here} on still needs. */
    public static Set<Long> release(Set<Long> held, Map<Integer, long[]> locks, int here) {
        Set<Long> keep = new HashSet<>();
        for (Map.Entry<Integer, long[]> e : locks.entrySet()) if (e.getKey() >= here) for (long x : e.getValue()) keep.add(x);
        Set<Long> out = new HashSet<>();
        for (long h : held) if (!keep.contains(h)) out.add(h);
        return out;
    }
}
