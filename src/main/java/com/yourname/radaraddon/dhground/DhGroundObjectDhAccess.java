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
import net.minecraft.world.level.block.Blocks;

/** Optional DH 3.2/3.4 public read API. No dependency on a DH implementation, database or private field. */
public final class DhGroundObjectDhAccess {
    private static DhGroundObjectDhAccess instance;
    private static boolean resolved;
    private static volatile String status = "unresolved";
    private static final AtomicLong warnedAt = new AtomicLong(Long.MIN_VALUE);
    private volatile DhGroundObjectDhPage pages;
    private volatile boolean checkedPage;
    private final Method isAir;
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
        isAir = Class.forName(p + "interfaces.block.IDhApiBlockStateWrapper").getMethod("isAir");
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

    // Forge DH's explicit AIR singleton wraps null. Null without an explicit air
    // marker is still unknown and must not suppress the real terrain underneath.
    BlockState blockState(Object wrapper) throws ReflectiveOperationException {
        if (wrapper == null) return null;
        Object value = unwrap.invoke(wrapper);
        if (value instanceof BlockState block) return block;
        return value == null && Boolean.TRUE.equals(isAir.invoke(wrapper)) ? Blocks.AIR.defaultBlockState() : null;
    }

    // DH 2.4.5-b can end the sky run one block above the exclusive MC build limit.
    // Clip that explicit air only. Bad heights, missing spans and overflow of solids still fail.
    static int terrainTop(int top, int max, BlockState state) {
        return top == max + 1 && state.isAir() ? max : top;
    }

    private synchronized void resolvePage() {
        if (checkedPage) return;
        try { pages = new DhGroundObjectDhPage(); }
        catch (ReflectiveOperationException | RuntimeException | LinkageError unsupported) {
            status = "public-only:" + unsupported.getClass().getSimpleName();
        }
        checkedPage = true;
    }

    public static String pageStatus() {
        var api = instance;
        var page = api == null ? null : api.pages;
        return page == null ? " publicOnly" : " pages=" + page.pages.sum() + " missing=" + page.incomplete.sum()
                + " invalid=" + page.invalid.sum() + " skyTrim=" + page.trimmed.sum()
                + " grow=" + DhGroundObjectRunReader.expanded.sum() + " dense=" + DhGroundObjectRunReader.dense.sum();
    }

    /** Same single-owner worker and soft cache lifetime as readBatch. Never opens SQLite. */
    public DhGroundObjectRoof roof(DhGroundObjectDhContext ctx, long page) throws ReflectiveOperationException {
        if (ctx == null || ctx.access() != this || ctx.minY() < Short.MIN_VALUE || ctx.maxY() > Short.MAX_VALUE)
            return null;
        Object cache = createCache.invoke(ctx.repository());
        if (cache == null) return null;
        try {
            if (!checkedPage) resolvePage();
            var reader = pages;
            return reader != null && reader.supports(cache) ? reader.roof(ctx, cache, page) : null;
        } finally { clearCache.invoke(cache); }
    }

    public boolean canReadRoofs() { return !checkedPage || pages != null; }

    public DhGroundObjectChunk read(DhGroundObjectDhContext context, int cx, int cz, long revision) throws Exception {
        var result = readBatch(context, List.of(DhGroundObjectChunk.key(cx, cz)), revision);
        return result.isEmpty() ? null : result.get(0);
    }

    /** DH 2.4.5-b removes keys while iterating its cache on clear. A cache must own at
     * most one 64-block page, even on the public fallback and for negative coordinates. */
    public List<DhGroundObjectChunk> readBatch(DhGroundObjectDhContext context, List<Long> keys, long revision) throws Exception {
        if (context == null || context.access() != this || keys.isEmpty()) return List.of();
        List<DhGroundObjectChunk> complete = new ArrayList<>(keys.size());
        for (int start = 0; start < keys.size() && !Thread.currentThread().isInterrupted();) {
            long key = keys.get(start);
            int x = DhGroundObjectChunk.x(key) >> 2, z = DhGroundObjectChunk.z(key) >> 2;
            int end = start + 1;
            while (end < keys.size() && (DhGroundObjectChunk.x(keys.get(end)) >> 2) == x
                    && (DhGroundObjectChunk.z(keys.get(end)) >> 2) == z) end++;
            Object cache = createCache.invoke(context.repository());
            if (cache == null) break;
            try {
                if (!checkedPage && cache.getClass().getName().equals(
                        "com.seibel.distanthorizons.core.api.external.methods.data.DhApiTerrainDataCache")) resolvePage();
                var page = pages;
                boolean packed = page != null && page.supports(cache);
                int before = complete.size();
                if (packed) {
                    try { page.read(context, cache, keys.subList(start, end), revision, complete); }
                    catch (ReflectiveOperationException | RuntimeException | LinkageError changed) {
                        if (Thread.currentThread().isInterrupted()) break;
                        complete.subList(before, complete.size()).clear();
                        pages = null;
                        packed = false;
                        problem("packed-page-fallback", changed);
                    }
                }
                if (!packed) for (int i = start; i < end && !Thread.currentThread().isInterrupted(); i++) {
                    long k = keys.get(i);
                    var chunk = readCached(context, DhGroundObjectChunk.x(k), DhGroundObjectChunk.z(k), revision, cache);
                    if (chunk != null) complete.add(chunk);
                }
            } finally { clearCache.invoke(cache); }
            start = end;
        }
        return List.copyOf(complete);
    }

    @SuppressWarnings("unchecked")
    private DhGroundObjectChunk readCached(DhGroundObjectDhContext context, int cx, int cz, long revision, Object cache) throws Exception {
        Object result = readChunk.invoke(context.repository(), context.wrapper(), cx, cz, cache);
        if (result == null || !success.getBoolean(result)) return null;
        Object data = payload.get(result);
        if (data == null || !data.getClass().isArray() || Array.getLength(data) != 16) return null;
        List<DhGroundObjectColumnData>[] columns = (List<DhGroundObjectColumnData>[]) new List<?>[256];
        Object[] biomes = new Object[16];
        for (int x = 0; x < 16; x++) {
            Object row = Array.get(data, x);
            if (row == null || !row.getClass().isArray() || Array.getLength(row) != 16) return null;
            for (int z = 0; z < 16; z++) {
                Object column = Array.get(row, z);
                if (column == null || !column.getClass().isArray()) return null;
                int count = Array.getLength(column);
                if (count == 0 || count > Math.min(4096, context.maxY() - context.minY() + 2)) return null;
                List<DhGroundObjectColumnData> points = new ArrayList<>(count);
                int tintY = Integer.MIN_VALUE;
                boolean ceilingAir = false;
                for (int i = 0; i < count; i++) {
                    Object point = Array.get(column, i);
                    if (point == null || detail.getByte(point) != 0) return null;
                    // Official 3.2.0-b / 3.4.0 implementation already adds level.getMinHeight().
                    // API point Y is absolute; adding minY again corrupts negative-Y worlds.
                    int lo = bottom.getInt(point), hi = top.getInt(point);
                    if (lo < context.minY() || lo >= hi) return null;
                    BlockState blockState = blockState(state.get(point));
                    if (blockState == null) return null;
                    if (hi > context.maxY()) {
                        if (ceilingAir) return null;
                        ceilingAir = true;
                        hi = terrainTop(hi, context.maxY(), blockState);
                        if (hi > context.maxY()) return null;
                    }
                    int skyLight = sky.getInt(point), blockLight = block.getInt(point);
                    if (skyLight < 0 || skyLight > 15 || blockLight < 0 || blockLight > 15) return null;
                    if (lo == hi) continue; // one air cell entirely outside the build range
                    points.add(new DhGroundObjectColumnData(lo, hi, blockState, skyLight, blockLight));
                    if ((x & 3) == 2 && (z & 3) == 2 && !blockState.isAir() && hi >= tintY) {
                        biomes[(x >> 2) * 4 + (z >> 2)] = biome.get(point);
                        tintY = hi;
                    }
                }
                points.sort(Comparator.comparingInt(DhGroundObjectColumnData::bottom));
                int previous = context.minY();
                for (DhGroundObjectColumnData run : points) {
                    // A hole inside a returned column is unknown, not implicit air. Sky above its highest run is known.
                    if (run.bottom() != previous) return null;
                    previous = run.top();
                }
                if (ceilingAir && previous != context.maxY()) return null;
                columns[x * 16 + z] = points;
            }
        }
        return convert(context, cx, cz, revision, columns, biomes);
    }

    DhGroundObjectChunk convert(DhGroundObjectDhContext context, int cx, int cz, long revision,
            List<DhGroundObjectColumnData>[] columns, Object[] biomes) throws ReflectiveOperationException {
        int[] grass = new int[16], foliage = new int[16], water = new int[16];
        byte[] grassKinds = new byte[16], foliageKinds = new byte[16];
        Arrays.fill(grass, MapColor.GRASS.col); Arrays.fill(foliage, FoliageColor.getDefaultColor()); Arrays.fill(water, MapColor.WATER.col);
        Arrays.fill(grassKinds, (byte) DhGroundObjectMaterial.GRASS); Arrays.fill(foliageKinds, (byte) DhGroundObjectMaterial.FOLIAGE);
        for (int i = 0; i < biomes.length; i++) {
            if (biomes[i] == null) continue;
            Object value = unwrap.invoke(biomes[i]);
            if (value instanceof Holder<?> holder) value = holder.value();
            if (!(value instanceof Biome tint)) continue;
            int x = (i >> 2) * 4 + 2, z = (i & 3) * 4 + 2;
            var captured = DhGroundObjectBiomeTint.capture(tint, cx * 16.0 + x, cz * 16.0 + z);
            grass[i] = captured.grass(); foliage[i] = captured.foliage(); water[i] = captured.water();
            grassKinds[i] = (byte) captured.grassKind(); foliageKinds[i] = (byte) captured.foliageKind();
        }
        return DhGroundObjectRunReader.read(cx, cz, context.minY(), context.maxY(), revision,
                columns, grass, foliage, water, context.skyLight(), grassKinds, foliageKinds);
    }
}
