package com.yourname.radaraddon.hullwalk;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared hull walking (PA-1; crew boarding) (card 3.1; from the PA-0 prototype {@code tools/ai/para/ShipExitFinder}): the ways into a hull. An entry is a cabin cell
 * ({@link ShipCells#inside}) with a horizontal neighbour that is open to the outside ({@link ShipCells#outsideOpening}: two cells
 * free, no floor under it, nothing solid above it). Windows (wall at foot height), floor holes and the roof top are not entries.
 * Whether there is ground under the station is a world question: the MC side checks it. Pure, top-level.
 */
public final class ShipEntries {
    private ShipEntries() {}

    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    public static List<ShipEntry> find(ShipCells c) {
        List<ShipEntry> out = new ArrayList<>();
        if (c == null || c.isEmpty()) return out;
        for (int x = c.minX(); x <= c.maxX(); x++)
            for (int y = c.minY(); y <= c.maxY(); y++)
                for (int z = c.minZ(); z <= c.maxZ(); z++) {
                    if (!c.inside(x, y, z)) continue;
                    for (int[] d : DIRS) if (c.outsideOpening(x + d[0], y, z + d[1])) out.add(new ShipEntry(x, y, z, d[0], d[1]));
                }
        return out;
    }

    /**
     * CREW-P1b (card 3.1): stations on the ground beside a vehicle (ship-local feet cells at {@code groundY}, the level the hull's
     * lowest blocks rest on): free for a body, not standing on the hull, next to a hull column. The MC side checks the world
     * ground under each (within one cell) before using it.
     */
    public static List<int[]> boardingPoints(ShipCells c, int groundY, ShipRouteOptions o) {
        List<int[]> out = new ArrayList<>();
        if (c == null || c.isEmpty()) return out;
        for (int x = c.minX() - 1; x <= c.maxX() + 1; x++)
            for (int z = c.minZ() - 1; z <= c.maxZ() + 1; z++) {
                if (!c.passable(x, groundY, z) || !c.passable(x, groundY + 1, z) || ShipRoute.floorAt(c, o, x, groundY - 1, z)) continue;
                boolean beside = false;
                for (int[] d : DIRS) {
                    for (int y = groundY - 1; y <= c.maxY() && !beside; y++) if (c.at(x + d[0], y, z + d[1]) != ShipCells.AIR) beside = true;
                }
                // not under the hull either (an overhang right above the head is fine; a hull cell in the station column is not)
                if (beside) out.add(new int[]{x, groundY, z});
            }
        return out;
    }
}
