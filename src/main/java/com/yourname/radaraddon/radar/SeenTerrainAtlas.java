package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.RadarSeaMask;
import com.yourname.radaraddon.sensor.SeenTerrainSlice;
import com.yourname.radaraddon.sensor.SensorHeightGrid;
import com.yourname.radaraddon.sensor.SensorMath;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shallow PVP terrain memory: write only <strong>loaded</strong> heightmap columns.
 * Never-seen / never-loaded stays unknown (kernel treats as sea). No {@code getBaseHeight}.
 * <p>
 * Design notes (game + history, not a full EM solver):
 * <ul>
 *   <li>War Thunder search: contacts appear when the scanner points at them; hills hide.</li>
 *   <li>DCS Phase 2: detection is per dwell, not a continuous omnidirectional God-ray.</li>
 *   <li>JHU APL TEMPER: per-azimuth terrain as knife-edges; unknown slices are not invented.</li>
 *   <li>Chain Home vs CHL: floodlight vs rotating searchlight; low-level nap-of-earth works
 *       because the terrain the <em>player</em> is in is loaded and therefore recorded.</li>
 * </ul>
 */
public final class SeenTerrainAtlas {
    public static final int CELL = SensorHeightGrid.CELL;
    /** ~2 min after last loaded sample. */
    public static final int TTL_TICKS = 2400;
    public static final int MAX_CELLS = 49152;
    /** Disk around a player/ship: nearby ridges that actually hide that contact. */
    public static final int STAMP_RADIUS = 64;

    private static final ConcurrentHashMap<Long, ConcurrentHashMap<Long, int[]>> BY_DIM =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, Integer> GEN = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, Integer> FROZEN_GEN = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, SeenTerrainSlice> FROZEN = new ConcurrentHashMap<>();

    private SeenTerrainAtlas() {}

    private static void markDirty(long dimKey) {
        GEN.merge(dimKey, 1, (a, b) -> a + 1);
    }

    public static long dimKey(@Nullable Level level) {
        if (level == null) return 0L;
        return level.dimension().location().hashCode() & 0xFFFFFFFFL;
    }

    public static void remember(long dimKey, double x, double z, int height, long tick) {
        if (height == Integer.MIN_VALUE) return;
        long ck = SeenTerrainSlice.pack(
                SensorMath.floorDiv((int) Math.floor(x), CELL),
                SensorMath.floorDiv((int) Math.floor(z), CELL));
        ConcurrentHashMap<Long, int[]> map = BY_DIM.computeIfAbsent(dimKey, d -> new ConcurrentHashMap<>());
        int[] prev = map.get(ck);
        if (prev != null && prev[0] == height) {
            prev[1] = (int) tick;
            return;
        }
        map.put(ck, new int[]{height, (int) tick});
        markDirty(dimKey);
        if (map.size() > MAX_CELLS) prune(dimKey, tick);
    }

    public static int peek(long dimKey, double x, double z) {
        ConcurrentHashMap<Long, int[]> map = BY_DIM.get(dimKey);
        if (map == null || map.isEmpty()) return Integer.MIN_VALUE;
        long ck = SeenTerrainSlice.pack(
                SensorMath.floorDiv((int) Math.floor(x), CELL),
                SensorMath.floorDiv((int) Math.floor(z), CELL));
        int[] slot = map.get(ck);
        if (slot == null) return Integer.MIN_VALUE;
        return slot[0];
    }

    public static void stampAround(ServerLevel sl, double x, double z, int sea, long tick) {
        if (sl == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        if (Math.abs(x) > 1_000_000.0 || Math.abs(z) > 1_000_000.0) return;
        int cell = CELL;
        int half = Math.max(2, STAMP_RADIUS / cell);
        int ocx = SensorMath.floorDiv((int) Math.floor(x), cell);
        int ocz = SensorMath.floorDiv((int) Math.floor(z), cell);
        long dim = dimKey(sl);
        ConcurrentHashMap<Long, int[]> map = BY_DIM.computeIfAbsent(dim, d -> new ConcurrentHashMap<>());
        for (int iz = -half; iz <= half; iz++) {
            for (int ix = -half; ix <= half; ix++) {
                int gx = (ocx + ix) * cell + 4;
                int gz = (ocz + iz) * cell + 4;
                long ck = SeenTerrainSlice.pack(ocx + ix, ocz + iz);
                int[] slot = map.get(ck);
                if (slot != null && tick - (slot[1] & 0xFFFFFFFFL) < 40) continue;
                int y = RadarTerrainLos.sampleLoadedHeight(sl, gx, gz, sea);
                if (y == Integer.MIN_VALUE || y <= sea + 1) continue;
                remember(dim, gx, gz, y, tick);
            }
        }
    }

    /** Players and live ships load their own chunks — stamp those volumes only. */
    public static void stampOccupants(ServerLevel sl) {
        if (sl == null || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        long gt = sl.getGameTime();
        int n = 0;
        for (ServerPlayer p : sl.players()) {
            if (p == null || p.level() != sl) continue;
            Vec3 pos = p.position();
            int sea = RadarSeaMask.seaLevel(sl, pos);
            stampAround(sl, pos.x, pos.z, sea, gt);
            n++;
            if (n >= 32) break;
        }
        int ships = 0;
        for (VsShipCache.CachedShip ship : VsShipCache.all(sl)) {
            if (ship == null || ship.pos() == null) continue;
            Vec3 pos = ship.pos();
            int sea = RadarSeaMask.seaLevel(sl, pos);
            stampAround(sl, pos.x, pos.z, sea, gt);
            if (++ships >= 24) break;
        }
        prune(dimKey(sl), gt);
    }

    /**
     * Nearby recorded land columns for OP world overlay. Never invents unseen cells.
     */
    public static void collectNear(long dimKey, double x, double z, int radiusBlocks, int max,
                                   java.util.function.Consumer<float[]> out) {
        if (out == null || max <= 0) return;
        ConcurrentHashMap<Long, int[]> map = BY_DIM.get(dimKey);
        if (map == null || map.isEmpty()) return;
        int cell = CELL;
        int half = Math.max(2, radiusBlocks / cell);
        int ocx = SensorMath.floorDiv((int) Math.floor(x), cell);
        int ocz = SensorMath.floorDiv((int) Math.floor(z), cell);
        int n = 0;
        for (int iz = -half; iz <= half && n < max; iz++) {
            for (int ix = -half; ix <= half && n < max; ix++) {
                long ck = SeenTerrainSlice.pack(ocx + ix, ocz + iz);
                int[] slot = map.get(ck);
                if (slot == null) continue;
                float wx = (ocx + ix) * cell + 4;
                float wz = (ocz + iz) * cell + 4;
                out.accept(new float[]{wx, slot[0], wz});
                n++;
            }
        }
    }

    public static SeenTerrainSlice freeze(long dimKey) {
        int g = GEN.getOrDefault(dimKey, 0);
        Integer fg = FROZEN_GEN.get(dimKey);
        SeenTerrainSlice cached = FROZEN.get(dimKey);
        if (cached != null && fg != null && fg == g) return cached;
        SeenTerrainSlice built = rebuildFreeze(dimKey);
        FROZEN.put(dimKey, built);
        FROZEN_GEN.put(dimKey, g);
        return built;
    }

    private static SeenTerrainSlice rebuildFreeze(long dimKey) {
        ConcurrentHashMap<Long, int[]> map = BY_DIM.get(dimKey);
        if (map == null || map.isEmpty()) return SeenTerrainSlice.EMPTY;
        // Same slice as before, built with a primitive sort: the boxed long[] rows and comparator sort were ~0.5% of
        // the server thread (spark 10-21), rebuilt whenever a radar stamped a new cell.
        // PERF-2 (spark XdITLvbybL, 5hSba3Tk3z: up to 5% of the busy server thread): heights are taken in the same pass
        // as the keys and sorted along with them. Looking each sorted key up again was the cost: pack(cx, cz) hashes to
        // about cx ^ cz as a Long, so the map's bins are long tree chains.
        long[] packed = new long[map.size()];
        short[] heights = new short[packed.length];
        int n = 0;
        for (Map.Entry<Long, int[]> e : map.entrySet()) {
            int[] slot = e.getValue();
            if (slot == null || n == packed.length) continue;
            packed[n] = e.getKey();
            heights[n++] = (short) Math.max(1, Math.min(65535, (slot[0] & 0xFFFF) + 1));
        }
        if (n == 0) return SeenTerrainSlice.EMPTY;
        long[] keys = java.util.Arrays.copyOf(packed, n);
        short[] h = java.util.Arrays.copyOf(heights, n);
        SeenTerrainSort.sort(keys, h, n);
        return new SeenTerrainSlice(keys, h);
    }

    public static void forgetAll() {
        BY_DIM.clear();
        GEN.clear();
        FROZEN_GEN.clear();
        FROZEN.clear();
    }

    private static void prune(long dimKey, long tick) {
        ConcurrentHashMap<Long, int[]> map = BY_DIM.get(dimKey);
        if (map == null) return;
        int before = map.size();
        map.entrySet().removeIf(e -> {
            int[] slot = e.getValue();
            return slot == null || tick - (slot[1] & 0xFFFFFFFFL) > TTL_TICKS;
        });
        if (map.size() != before) markDirty(dimKey);
        if (map.size() <= MAX_CELLS) return;
        ArrayList<Map.Entry<Long, int[]>> all = new ArrayList<>(map.entrySet());
        all.sort(Comparator.comparingInt(e -> e.getValue() != null ? e.getValue()[1] : 0));
        int drop = map.size() - MAX_CELLS + MAX_CELLS / 8;
        for (int i = 0; i < drop && i < all.size(); i++) {
            map.remove(all.get(i).getKey());
        }
        markDirty(dimKey);
    }
}
