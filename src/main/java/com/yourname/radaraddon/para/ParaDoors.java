package com.yourname.radaraddon.para;

import com.yourname.radaraddon.hullwalk.ShipCells;
import com.yourname.radaraddon.hullwalk.ShipEntries;
import com.yourname.radaraddon.hullwalk.ShipEntry;
import com.yourname.radaraddon.hullwalk.ShipRoute;
import com.yourname.radaraddon.hullwalk.ShipRouteOptions;

import java.util.ArrayList;
import java.util.List;

/**
 * PA-2 (card 3.1, R14, review 8.1 H2 / M6 / L3): the jump door of a hull snapshot, pure (offline tests run this class).
 * A door counts when
 * <ol>
 * <li>its sill (pack height) is within the static line's length ({@link #LINE}) of a cable cell;</li>
 * <li>it is reached along a PARA route from a hook cell (the standable cabin cell under a cable cell);</li>
 * <li>the way out is clear ({@link #clearBehind}): from the outside cell back along the flight (aft) to the end of the hull,
 * from head height down to {@link #SWEEP_DOWN} under the sill, the cell and its neighbours across the flight - a wing,
 * tailplane or fin there would hit the jumper (he drifts 6 blocks aft at 40 m/s before his line arms:
 * tools/ai/para/pa2_exit_numbers.txt).</li>
 * </ol>
 * Of those the one nearest a cable. Cockpit gaps, bomb bays and open tops fail 1 or 2. Top-level.
 */
public final class ParaDoors {
    private ParaDoors() {}

    public static final int OK = 0, NO_CABLE = 1, NO_DOOR = 2, TOO_FAR = 3, NO_ROUTE = 4, NO_CLEARANCE = 5;
    /** The static line's length (StaticLineMath.LINE; not read from parachute/* to keep this class pure). */
    public static final double LINE = 4.5;
    /** The pack sits this high over the feet (StaticLineHooks.PACK_UP is about this). */
    public static final double PACK_UP = 1.0;
    public static final int SWEEP_DOWN = 6;
    /** A hook cell is looked for at most this far under a cable cell. */
    public static final int HOOK_DOWN = 4;

    public static String why(int code) {
        return switch (code) {
            case OK -> "ok";
            case NO_CABLE -> "no static line cable";
            case NO_DOOR -> "no way out of the hull";
            case TOO_FAR -> "no door within the static line's reach";
            case NO_ROUTE -> "no door reached from the cable";
            case NO_CLEARANCE -> "the way out is blocked behind the door";
            default -> "?";
        };
    }

    /**
     * @param cables cable cells (snapshot-local); {@code aftX / aftZ}: the flight's aft direction as a grid step (one of the
     *               four), see {@link #aft}
     */
    public static ParaDoorPick pick(ShipCells c, List<int[]> cables, int aftX, int aftZ, int maxNodes) {
        if (c == null || cables == null || cables.isEmpty()) return new ParaDoorPick(NO_CABLE, null, null, Double.NaN);
        List<int[]> hooks = new ArrayList<>();
        for (int[] cb : cables) {
            int[] h = hookUnder(c, cb);
            if (h != null) hooks.add(h);
        }
        List<ShipEntry> entries = ShipEntries.find(c);
        if (entries.isEmpty()) return new ParaDoorPick(NO_DOOR, null, null, Double.NaN);
        int worst = TOO_FAR;
        ParaDoorPick best = null;
        for (ShipEntry e : entries) {
            double d = cableDist(e, cables);
            if (!(d <= LINE)) continue;
            if (!clearBehind(c, e, aftX, aftZ)) {
                worst = Math.max(worst, NO_CLEARANCE);
                continue;
            }
            int[] hook = reachedFrom(c, hooks, e, maxNodes);
            if (hook == null) {
                worst = Math.max(worst, NO_ROUTE);
                continue;
            }
            if (best == null || d < best.cableDist) best = new ParaDoorPick(OK, e, hook, d);
        }
        return best != null ? best : new ParaDoorPick(worst, null, null, Double.NaN);
    }

    /** The flight's aft direction as a grid step: minus the heading's larger horizontal component (x wins a tie). */
    public static int[] aft(double headX, double headZ) {
        if (!(Math.abs(headX) + Math.abs(headZ) > 1e-9)) return new int[]{0, 0};
        return Math.abs(headX) >= Math.abs(headZ) ? new int[]{headX > 0 ? -1 : 1, 0} : new int[]{0, headZ > 0 ? -1 : 1};
    }

    /** Pack (sill + PACK_UP) to the nearest cable cell centre. */
    static double cableDist(ShipEntry e, List<int[]> cables) {
        double px = e.x + 0.5, py = e.y + PACK_UP, pz = e.z + 0.5, best = Double.POSITIVE_INFINITY;
        for (int[] cb : cables) {
            double dx = cb[0] + 0.5 - px, dy = cb[1] + 0.5 - py, dz = cb[2] + 0.5 - pz;
            best = Math.min(best, Math.sqrt(dx * dx + dy * dy + dz * dz));
        }
        return best;
    }

    /** The standable cabin cell under a cable cell (at most HOOK_DOWN down), or null. */
    static int[] hookUnder(ShipCells c, int[] cb) {
        for (int dy = 1; dy <= HOOK_DOWN; dy++) {
            int y = cb[1] - dy;
            if (c.inside(cb[0], y, cb[2])) return new int[]{cb[0], y, cb[2]};
            if (c.blocks(cb[0], y, cb[2])) return null;
        }
        return null;
    }

    static int[] reachedFrom(ShipCells c, List<int[]> hooks, ShipEntry e, int maxNodes) {
        int[] in = e.inside();
        List<int[]> goal = new ArrayList<>();
        goal.add(in);
        for (int[] h : hooks) {
            if (h[0] == in[0] && h[1] == in[1] && h[2] == in[2]) return h;
            List<int[]> start = new ArrayList<>();
            start.add(h);
            if (ShipRoute.search(c, start, null, goal, maxNodes, ShipRouteOptions.PARA) != null) return h;
        }
        return null;
    }

    /**
     * The way out of door {@code e} is clear: from its outside cell back along {@code (aftX, aftZ)} until past the hull, head
     * height down to SWEEP_DOWN under the sill, across the flight ±1 (a side door: the outside cell and one further out -
     * the hull wall itself is not in the way).
     */
    public static boolean clearBehind(ShipCells c, ShipEntry e, int aftX, int aftZ) {
        if (aftX == 0 && aftZ == 0) return true;                             // no flight: nothing drifts
        int sx = e.x + e.dx, sy = e.y, sz = e.z + e.dz;
        int lx = -aftZ, lz = aftX;                                           // across the flight
        int[] lat;
        if (e.dx == lx && e.dz == lz) lat = new int[]{0, 1};                 // a side door opening to +across
        else if (e.dx == -lx && e.dz == -lz) lat = new int[]{0, -1};         // a side door opening to -across
        else lat = new int[]{-1, 0, 1};
        for (int k = 0; ; k++) {
            int bx = sx + aftX * k, bz = sz + aftZ * k;
            if (bx < c.minX() - 1 || bx > c.maxX() + 1 || bz < c.minZ() - 1 || bz > c.maxZ() + 1) return true;
            for (int l : lat)
                for (int dy = 1; dy >= -SWEEP_DOWN; dy--)
                    if (c.blocks(bx + lx * l, sy + dy, bz + lz * l)) return false;
        }
    }
}
