package com.yourname.radaraddon.dhground;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.atomic.AtomicLong;
import com.yourname.radaraddon.RadarAddonMod;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.FoliageColor;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.block.state.BlockState;

/** Optional DH 3.2/3.4 public read API. No dependency on a DH implementation, database or private field. */
public final class DhGroundObjectDhAccess {
    private static DhGroundObjectDhAccess instance;
    private static boolean resolved;
    private static volatile String status = "unresolved";
    private static final AtomicLong warnedAt = new AtomicLong(Long.MIN_VALUE);
    private final Field terrainRepo, worldProxy, success, payload, bottom, top, state, biome, sky, block, detail;
    private final Method levels, unwrap, minHeight, maxHeight, hasSky, readChunk, createCache, clearCache;

    private DhGroundObjectDhAccess() throws ReflectiveOperationException {
        String p = "com.seibel.distanthorizons.api.";
        Class<?> delayed = Class.forName(p + "DhApi$Delayed");
        Class<?> repo = Class.forName(p + "interfaces.data.IDhApiTerrainDataRepo");
        Class<?> world = Class.forName(p + "interfaces.world.IDhApiWorldProxy");
        Class<?> level = Class.forName(p + "interfaces.world.IDhApiLevelWrapper");
        Class<?> cache = Class.forName(p + "interfaces.data.IDhApiTerrainDataCache");
        Class<?> result = Class.forName(p + "objects.DhApiResult");
        Class<?> point = Class.forName(p + "objects.data.DhApiTerrainDataPoint");
        terrainRepo = delayed.getField("terrainRepo"); worldProxy = delayed.getField("worldProxy");
        levels = world.getMethod("getAllLoadedLevelWrappers");
        unwrap = Class.forName(p + "interfaces.IDhApiUnsafeWrapper").getMethod("getWrappedMcObject");
        minHeight = level.getMethod("getMinHeight"); maxHeight = level.getMethod("getMaxHeight"); hasSky = level.getMethod("hasSkyLight");
        readChunk = repo.getMethod("getAllTerrainDataAtChunkPos", level, int.class, int.class, cache);
        createCache = repo.getMethod("createSoftCache"); clearCache = cache.getMethod("clear");
        success = result.getField("success"); payload = result.getField("payload");
        bottom = point.getField("bottomYBlockPos"); top = point.getField("topYBlockPos");
        state = point.getField("blockStateWrapper"); biome = point.getField("biomeWrapper");
        sky = point.getField("skyLightLevel"); block = point.getField("blockLightLevel"); detail = point.getField("detailLevel");
    }

    public static synchronized DhGroundObjectDhAccess optional() {
        if (!resolved) {
            resolved = true;
            try { instance = new DhGroundObjectDhAccess(); status = "public-api-ready"; }
            catch (ClassNotFoundException absent) { status = "DH-not-installed"; }
            catch (ReflectiveOperationException | LinkageError unsupported) {
                problem("unsupported-public-api", unsupported);
            }
        }
        return instance;
    }
    public static String status() { return status; }
    private static void problem(String phase, Throwable failure) {
        Throwable cause = failure instanceof InvocationTargetException && failure.getCause() != null ? failure.getCause() : failure;
        status = phase + ":" + cause.getClass().getSimpleName();
        long now = System.nanoTime(), previous = warnedAt.get();
        if ((previous == Long.MIN_VALUE || now - previous > 10_000_000_000L) && warnedAt.compareAndSet(previous, now))
            RadarAddonMod.LOGGER.warn("FarMesh DH public read API unavailable during " + phase, cause);
    }

    /** Owner-thread metadata only; actual terrain reads run exclusively in a bounded worker. */
    public DhGroundObjectDhContext select(Object expectedWorld, Object alternateWorld, int minY, int maxY) {
        if (expectedWorld == null || minY >= maxY) return null;
        try {
            Object repository = terrainRepo.get(null), proxy = worldProxy.get(null);
            if (repository == null || proxy == null) return null;
            Object candidates = levels.invoke(proxy);
            if (!(candidates instanceof Iterable<?> iterable)) return null;
            DhGroundObjectDhContext alternate = null;
            int checked = 0;
            for (Object wrapper : iterable) {
                if (++checked > 64) break;
                if (wrapper == null) continue;
                Object wrapped = unwrap.invoke(wrapper);
                if (wrapped != expectedWorld && (alternateWorld == null || wrapped != alternateWorld)) continue;
                // Forge DH 2.4.5-b delegates getMaxHeight() to Level.getHeight() (384 in the
                // overworld). Other wrappers supply the exclusive Y bound (320). The live
                // Level's bounds stay authoritative and API datapoint coordinates are absolute.
                int reported = ((Number) maxHeight.invoke(wrapper)).intValue();
                if (((Number) minHeight.invoke(wrapper)).intValue() != minY
                        || (reported != maxY && reported != maxY - minY)) continue;
                DhGroundObjectDhContext found = new DhGroundObjectDhContext(this, repository, wrapper, expectedWorld,
                        minY, maxY, Boolean.TRUE.equals(hasSky.invoke(wrapper)));
                if (wrapped == expectedWorld) return found;
                alternate = found;
            }
            return alternate;
        } catch (ReflectiveOperationException | RuntimeException changed) {
            problem("world-unavailable", changed); return null;
        }
    }

    /** A non-empty complete 16x16 array is required: missing DH columns must never become empty coverage. */
    public DhGroundObjectChunk read(DhGroundObjectDhContext context, int cx, int cz, long revision) throws Exception {
        if (context == null || context.access() != this) return null;
        Object cache = createCache.invoke(context.repository());
        if (cache == null) return null;
        try { return readCached(context, cx, cz, revision, cache); }
        finally { clearCache.invoke(cache); }
    }

    /** Cache belongs to this worker batch only. Adjacent reads can reuse the same DH section. */
    public List<DhGroundObjectChunk> readBatch(DhGroundObjectDhContext context, List<Long> keys, long revision) throws Exception {
        if (context == null || context.access() != this || keys.isEmpty()) return List.of();
        Object cache = createCache.invoke(context.repository());
        if (cache == null) return List.of();
        try {
            List<DhGroundObjectChunk> complete = new ArrayList<>(keys.size());
            for (long key : keys) {
                if (Thread.currentThread().isInterrupted()) break;
                var chunk = readCached(context, DhGroundObjectChunk.x(key), DhGroundObjectChunk.z(key), revision, cache);
                if (chunk != null) complete.add(chunk);
            }
            return List.copyOf(complete);
        } finally { clearCache.invoke(cache); }
    }

    @SuppressWarnings("unchecked")
    private DhGroundObjectChunk readCached(DhGroundObjectDhContext context, int cx, int cz, long revision, Object cache) throws Exception {
        Object result = readChunk.invoke(context.repository(), context.wrapper(), cx, cz, cache);
        if (result == null || !success.getBoolean(result)) return null;
        Object data = payload.get(result);
        if (data == null || !data.getClass().isArray() || Array.getLength(data) != 16) return null;
        List<DhGroundObjectColumnData>[] columns = (List<DhGroundObjectColumnData>[]) new List<?>[256];
        int[] grass = new int[16], foliage = new int[16], water = new int[16];
        byte[] grassKinds = new byte[16], foliageKinds = new byte[16];
        Arrays.fill(grass, MapColor.GRASS.col); Arrays.fill(foliage, FoliageColor.getDefaultColor()); Arrays.fill(water, MapColor.WATER.col);
        Arrays.fill(grassKinds, (byte) DhGroundObjectMaterial.GRASS); Arrays.fill(foliageKinds, (byte) DhGroundObjectMaterial.FOLIAGE);
        for (int x = 0; x < 16; x++) {
            Object row = Array.get(data, x);
            if (row == null || !row.getClass().isArray() || Array.getLength(row) != 16) return null;
            for (int z = 0; z < 16; z++) {
                Object column = Array.get(row, z);
                if (column == null || !column.getClass().isArray()) return null;
                int count = Array.getLength(column);
                if (count == 0 || count > Math.min(4096, context.maxY() - context.minY() + 2)) return null;
                List<DhGroundObjectColumnData> points = new ArrayList<>(count);
                Biome tint = null; int tintY = Integer.MIN_VALUE;
                for (int i = 0; i < count; i++) {
                    Object point = Array.get(column, i);
                    if (point == null || detail.getByte(point) != 0) return null;
                    // Official 3.2.0-b / 3.4.0 implementation already adds level.getMinHeight().
                    // API point Y is absolute; adding minY again corrupts negative-Y worlds.
                    int lo = bottom.getInt(point), hi = top.getInt(point);
                    if (lo < context.minY() || hi > context.maxY() || lo >= hi) return null;
                    Object blockWrapper = state.get(point);
                    if (blockWrapper == null || !(unwrap.invoke(blockWrapper) instanceof BlockState blockState)) return null;
                    int skyLight = sky.getInt(point), blockLight = block.getInt(point);
                    if (skyLight < 0 || skyLight > 15 || blockLight < 0 || blockLight > 15) return null;
                    points.add(new DhGroundObjectColumnData(lo, hi, blockState, skyLight, blockLight));
                    if ((x & 3) == 2 && (z & 3) == 2 && !blockState.isAir() && hi >= tintY) {
                        Object biomeWrapper = biome.get(point);
                        Object value = biomeWrapper == null ? null : unwrap.invoke(biomeWrapper);
                        if (value instanceof Holder<?> holder) value = holder.value();
                        if (value instanceof Biome b) { tint = b; tintY = hi; }
                    }
                }
                points.sort(Comparator.comparingInt(DhGroundObjectColumnData::bottom));
                int previous = context.minY();
                for (DhGroundObjectColumnData run : points) {
                    // A hole inside a returned column is unknown, not implicit air. Sky above its highest run is known.
                    if (run.bottom() != previous) return null;
                    previous = run.top();
                }
                columns[x * 16 + z] = points;
                if ((x & 3) == 2 && (z & 3) == 2 && tint != null) {
                    int index = (x >> 2) * 4 + (z >> 2);
                    DhGroundObjectBiomeTint captured = DhGroundObjectBiomeTint.capture(tint, cx * 16.0 + x, cz * 16.0 + z);
                    grass[index] = captured.grass(); foliage[index] = captured.foliage(); water[index] = captured.water();
                    grassKinds[index] = (byte) captured.grassKind(); foliageKinds[index] = (byte) captured.foliageKind();
                }
            }
        }
        return DhGroundObjectRunReader.read(cx, cz, context.minY(), context.maxY(), revision,
                columns, grass, foliage, water, context.skyLight(), grassKinds, foliageKinds);
    }
}
