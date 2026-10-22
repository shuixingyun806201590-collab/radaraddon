package com.yourname.radaraddon.eo;

import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Stand-in for terrain the server has neither loaded nor saved (seen only as Distant Horizons LOD, or still being
 * read). The world generator's surface height (water counts as surface) on an 8-block grid: above it the ray goes
 * on, at or below it the column reads as solid ground. No chunk is loaded or generated.
 * A per-tick budget keeps a first 5 km ray from stalling the server; an exhausted budget stays UNKNOWN for now.
 */
final class OpticalTerrainEstimate {
    // Generator heights are noise evaluations: 96 a tick per pod was ~1.2% of the server thread (spark 10-21); the cache
    // fills over a few ticks instead (unknown columns read as terrain_pending meanwhile).
    static final int NONE = Integer.MIN_VALUE, GRID = 8, BUDGET_PER_TICK = 24, MAX_CACHE = 16384;
    private static final Map<ServerLevel, OpticalTerrainEstimate> LEVELS = new IdentityHashMap<>();
    private final LinkedHashMap<Long, Integer> heights = new LinkedHashMap<>(256, .75f, true);
    private long budgetTick = Long.MIN_VALUE;
    private int budget;
    private boolean failed;
    /** A ray walks many cells of one 8x8 column in a row: answer those without the access-ordered map. */
    private long lastKey = Long.MIN_VALUE;
    private int lastHeight;
    private OpticalTerrainEstimate() {}

    static void clear(ServerLevel level) { LEVELS.remove(level); }
    static void clearAll() { LEVELS.clear(); }

    /** Estimated surface height of the column, or {@link #NONE} when not available (yet). */
    static int surface(ServerLevel level, int x, int z) {
        return LEVELS.computeIfAbsent(level, unused -> new OpticalTerrainEstimate()).height(level, x, z);
    }

    private int height(ServerLevel level, int x, int z) {
        if (failed) return NONE;
        int gx = Math.floorDiv(x, GRID), gz = Math.floorDiv(z, GRID);
        long key = ((long) gx << 32) ^ (gz & 0xffffffffL);
        if (key == lastKey) return lastHeight;
        Integer known = heights.get(key);
        if (known != null) { lastKey = key; lastHeight = known; return known; }
        long now = level.getGameTime();
        if (budgetTick != now) { budgetTick = now; budget = BUDGET_PER_TICK; }
        if (budget <= 0) return NONE;
        budget--;
        int h;
        try {
            var source = level.getChunkSource();
            h = source.getGenerator().getBaseHeight(gx * GRID + GRID / 2, gz * GRID + GRID / 2,
                    Heightmap.Types.WORLD_SURFACE_WG, level, source.randomState());
        } catch (RuntimeException e) {
            // A generator that cannot answer off-chunk: keep the old UNKNOWN behaviour for this level.
            failed = true;
            return NONE;
        }
        heights.put(key, h);
        lastKey = key;
        lastHeight = h;
        while (heights.size() > MAX_CACHE) heights.remove(heights.keySet().iterator().next());
        return h;
    }
}
