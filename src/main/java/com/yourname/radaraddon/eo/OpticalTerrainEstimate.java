package com.yourname.radaraddon.eo;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.IdentityHashMap;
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
    static final int NONE = Integer.MIN_VALUE, GRID = 16, BUDGET_PER_TICK = 6, MAX_CACHE = 16384;
    private static final long BUDGET_NANOS_PER_TICK = 500_000L;
    private static final Map<ServerLevel, OpticalTerrainEstimate> LEVELS = new IdentityHashMap<>();
    private final Long2IntOpenHashMap heights = new Long2IntOpenHashMap(256);
    private long budgetTick = Long.MIN_VALUE;
    private int budget;
    private long budgetNanos;
    private boolean failed;
    /** A ray walks many cells of one grid column in a row: answer those without probing the map. */
    private long lastKey = Long.MIN_VALUE;
    private int lastHeight;
    private OpticalTerrainEstimate() {
        heights.defaultReturnValue(NONE);
    }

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
        int known = heights.get(key);
        if (known != NONE) { lastKey = key; lastHeight = known; return known; }
        long now = level.getGameTime();
        if (budgetTick != now) { budgetTick = now; budget = BUDGET_PER_TICK; budgetNanos = BUDGET_NANOS_PER_TICK; }
        if (budget <= 0 || budgetNanos <= 0L) return NONE;
        budget--;
        long t0 = System.nanoTime();
        int h;
        try {
            var source = level.getChunkSource();
            h = source.getGenerator().getBaseHeight(gx * GRID + GRID / 2, gz * GRID + GRID / 2,
                    Heightmap.Types.WORLD_SURFACE_WG, level, source.randomState());
        } catch (RuntimeException e) {
            // A generator that cannot answer off-chunk: keep the old UNKNOWN behaviour for this level.
            failed = true;
            return NONE;
        } finally {
            budgetNanos -= Math.max(0L, System.nanoTime() - t0);
        }
        if (heights.size() >= MAX_CACHE) heights.clear();
        heights.put(key, h);
        lastKey = key;
        lastHeight = h;
        return h;
    }
}
