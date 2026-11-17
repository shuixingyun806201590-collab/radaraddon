import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * PA-0 S7 prototype (tools only, no Minecraft types; card PA-0 3 S7, review F7 / R14): find the jump doors of a hull from a
 * snapshot of its blocks in ship-local cells.
 * <p>
 * Cell codes: '#' solid, 'D' door (passable for the search), 'L' ladder (passable), '.' other non-colliding block; missing = air.
 * <ul>
 *   <li>standable: the cell and the one above are not solid, the one below is solid (or a ladder is in the cell);</li>
 *   <li>inside: standable and something solid above within the hull height (a roof or a lintel) - the roof top is not inside;</li>
 *   <li>exit: an inside cell with a horizontal neighbour that is open two high, has no floor under it and nothing solid
 *       above it up to the hull top (open sky = outside the hull). Windows (wall at foot height), floor holes (the cell beyond
 *       is under the roof) and the roof top (not inside) are not exits;</li>
 *   <li>usable exit: reachable over standable cabin cells (between floor and roof level) from the inside cell nearest a
 *       static-line anchor, and within the line length of that anchor; the nearest usable exit is the jump door. A roofless
 *       cabin still reaches a door that has a lintel; its open top is never an exit.</li>
 * </ul>
 */
public final class ShipExitFinder {
    final Map<Long, Character> cells = new HashMap<>();
    int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;

    static long key(int x, int y, int z) {
        return ((long) (x + 512) << 40) | ((long) (y + 512) << 20) | (z + 512);
    }

    public void put(int x, int y, int z, char c) {
        cells.put(key(x, y, z), c);
        minX = Math.min(minX, x); minY = Math.min(minY, y); minZ = Math.min(minZ, z);
        maxX = Math.max(maxX, x); maxY = Math.max(maxY, y); maxZ = Math.max(maxZ, z);
    }

    char at(int x, int y, int z) {
        Character c = cells.get(key(x, y, z));
        return c == null ? ' ' : c;
    }

    boolean solid(int x, int y, int z) {
        return at(x, y, z) == '#';
    }

    boolean standable(int x, int y, int z) {
        return !solid(x, y, z) && !solid(x, y + 1, z) && (solid(x, y - 1, z) || at(x, y, z) == 'L');
    }

    boolean inside(int x, int y, int z) {
        if (!standable(x, y, z)) return false;
        for (int yy = y + 2; yy <= maxY; yy++) if (solid(x, yy, z)) return true;
        return false;
    }

    boolean outsideOpening(int x, int y, int z) {
        if (solid(x, y, z) || solid(x, y + 1, z) || solid(x, y - 1, z)) return false;
        for (int yy = y + 2; yy <= maxY; yy++) if (solid(x, yy, z)) return false;
        return true;
    }

    /** One candidate exit: the inside cell, the direction out, and its distance to the nearest anchor. */
    public record Exit(int x, int y, int z, int dx, int dz, double toAnchor, boolean usable) {}

    public List<Exit> exits(List<double[]> anchors, double lineLength) {
        // reachable inside/standable cells from the floor cells under every anchor
        Set<Long> reach = new HashSet<>();
        ArrayDeque<int[]> q = new ArrayDeque<>();
        for (double[] a : anchors) {
            // start from the inside cell nearest the anchor (the anchor may hang over a floor hole)
            int[] best = null;
            double bd = Double.POSITIVE_INFINITY;
            for (int x = minX; x <= maxX; x++) for (int y = minY; y <= maxY; y++) for (int z = minZ; z <= maxZ; z++) {
                if (!inside(x, y, z)) continue;
                double d = Math.pow(x + 0.5 - a[0], 2) + Math.pow(y + 0.5 - a[1], 2) + Math.pow(z + 0.5 - a[2], 2);
                if (d < bd) { bd = d; best = new int[]{x, y, z}; }
            }
            if (best != null && reach.add(key(best[0], best[1], best[2]))) q.add(best);
        }
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!q.isEmpty()) {
            int[] c = q.poll();
            for (int[] d : dirs) for (int dy = -1; dy <= 1; dy++) {
                int x = c[0] + d[0], y = c[1] + dy, z = c[2] + d[1];
                // walkable cabin cells: standable between floor and roof level (the roof top, at maxY + 1, is never walked)
                if (y <= minY || y >= maxY || !standable(x, y, z) || !reach.add(key(x, y, z))) continue;
                q.add(new int[]{x, y, z});
            }
            // ladders: straight up / down
            for (int dy : new int[]{-1, 1}) {
                int y = c[1] + dy;
                if (at(c[0], y, c[2]) == 'L' && reach.add(key(c[0], y, c[2]))) q.add(new int[]{c[0], y, c[2]});
            }
        }
        List<Exit> out = new ArrayList<>();
        for (int x = minX; x <= maxX; x++) for (int y = minY; y <= maxY; y++) for (int z = minZ; z <= maxZ; z++) {
            if (!inside(x, y, z)) continue;
            for (int[] d : dirs) {
                if (!outsideOpening(x + d[0], y, z + d[1])) continue;
                double best = Double.POSITIVE_INFINITY;
                for (double[] a : anchors) best = Math.min(best, Math.sqrt(Math.pow(x + 0.5 - a[0], 2) + Math.pow(y + 0.5 - a[1], 2) + Math.pow(z + 0.5 - a[2], 2)));
                out.add(new Exit(x, y, z, d[0], d[1], best, reach.contains(key(x, y, z)) && best <= lineLength));
            }
        }
        out.sort((a, b) -> Double.compare(a.toAnchor(), b.toAnchor()));
        return out;
    }

    /** The jump door: nearest usable exit, or null (no static line / none in reach -> do not jump, tell the player). */
    public Exit jumpDoor(List<double[]> anchors, double lineLength) {
        for (Exit e : exits(anchors, lineLength)) if (e.usable()) return e;
        return null;
    }
}
