package com.yourname.radaraddon.dhground;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Worker-only, optional accelerator for DH 2.4.5-b. Ask the normal public API for one
 * column, then borrow that cache's 64x64 source until the cache owner clears it.
 * Do not retain a pooled source, write it, close it twice or open the database.
 */
final class DhGroundObjectDhPage {
    private static final String CORE = "com.seibel.distanthorizons.core.";
    private final Class<?> cacheClass;
    private final Method get, encode, pos, column, state, biome, probe;
    private final Field mapping;
    final LongAdder pages = new LongAdder(), incomplete = new LongAdder(), invalid = new LongAdder();
    final LongAdder trimmed = new LongAdder();

    DhGroundObjectDhPage() throws ReflectiveOperationException {
        cacheClass = Class.forName(CORE + "api.external.methods.data.DhApiTerrainDataCache");
        Class<?> source = Class.forName(CORE + "dataObjects.fullData.sources.FullDataSourceV2");
        Class<?> palette = Class.forName(CORE + "dataObjects.fullData.FullDataPointIdMap");
        Class<?> repo = Class.forName("com.seibel.distanthorizons.api.interfaces.data.IDhApiTerrainDataRepo");
        Class<?> level = Class.forName("com.seibel.distanthorizons.api.interfaces.world.IDhApiLevelWrapper");
        Class<?> cache = Class.forName("com.seibel.distanthorizons.api.interfaces.data.IDhApiTerrainDataCache");
        probe = repo.getMethod("getColumnDataAtBlockPos", level, int.class, int.class, cache);
        get = cacheClass.getMethod("get", long.class);
        encode = Class.forName(CORE + "pos.DhSectionPos").getMethod("encode", byte.class, int.class, int.class);
        pos = source.getMethod("getPos");
        column = source.getMethod("getColumnAtRelPos", int.class, int.class);
        mapping = source.getField("mapping");
        state = palette.getMethod("getBlockStateWrapper", int.class);
        biome = palette.getMethod("getBiomeWrapper", int.class);
        // Refuse a changed packed layout instead of silently changing Y, sky or block light.
        var pack = Class.forName(CORE + "util.FullDataPointUtil").getMethod("encode",
                int.class, int.class, int.class, byte.class, byte.class);
        long known = (long) pack.invoke(null, 17, 13, 81, (byte) 7, (byte) 11);
        if (source.getField("WIDTH").getInt(null) != 64
                || known != (17L | 13L << 32 | 81L << 44 | 7L << 60 | 11L << 56))
            throw new NoSuchFieldException("DH packed terrain layout");
    }

    boolean supports(Object cache) { return cacheClass.isInstance(cache); }

    DhGroundObjectRoof roof(DhGroundObjectDhContext ctx, Object cache, long page) throws ReflectiveOperationException {
        int x = DhGroundObjectChunk.x(page), z = DhGroundObjectChunk.z(page);
        long id = (long) encode.invoke(null, (byte)6, x, z);
        probe.invoke(ctx.repository(), ctx.wrapper(), x << 6, z << 6, cache);
        Object source = get.invoke(cache, id);
        if (source == null || (long)pos.invoke(source) != id) return null;
        Object names = mapping.get(source);
        var roof = new DhGroundObjectRoof(page, ctx.minY());
        var materials = new it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap();
        DhGroundObjectRoof.Palette palette = k -> ctx.access().blockState(state.invoke(names, k));
        for (int cell = 0; cell < 16; cell++) {
            if (Thread.currentThread().isInterrupted()) return null;
            boolean valid = true;
            for (int i = 0; i < 256; i++) {
                int u = (cell >> 2) * 16 + (i >> 4), v = (cell & 3) * 16 + (i & 15);
                var data = (LongArrayList)column.invoke(source, u, v);
                if (!roof.column(u * 64 + v, data, ctx.maxY(), palette, materials)) {
                    valid = false;
                    break;
                }
            }
            if (valid) roof.mask |= 1 << cell;
        }
        return roof.mask == 0 ? null : roof;
    }

    void read(DhGroundObjectDhContext ctx, Object cache, List<Long> keys, long revision,
              List<DhGroundObjectChunk> complete) throws ReflectiveOperationException {
        int x = DhGroundObjectChunk.x(keys.get(0)), z = DhGroundObjectChunk.z(keys.get(0));
        long id = (long) encode.invoke(null, (byte) 6, x >> 2, z >> 2);
        probe.invoke(ctx.repository(), ctx.wrapper(), x << 4, z << 4, cache);
        Object source = get.invoke(cache, id);
        pages.increment();
        if (source == null || (long) pos.invoke(source) != id) {
            incomplete.add(keys.size());
            return;
        }
        Object palette = mapping.get(source);
        var blocks = new Int2ObjectOpenHashMap<BlockState>();
        for (long key : keys) {
            if (Thread.currentThread().isInterrupted()) break;
            int cx = DhGroundObjectChunk.x(key), cz = DhGroundObjectChunk.z(key);
            if ((cx >> 2) != (x >> 2) || (cz >> 2) != (z >> 2)) throw new IllegalArgumentException("Mixed DH pages");
            var chunk = decode(ctx, cx, cz, revision, source, palette, blocks);
            if (chunk != null) complete.add(chunk);
        }
    }

    @SuppressWarnings("unchecked")
    private DhGroundObjectChunk decode(DhGroundObjectDhContext ctx, int cx, int cz, long revision,
            Object source, Object palette, Int2ObjectOpenHashMap<BlockState> blocks) throws ReflectiveOperationException {
        int ox = (cx & 3) << 4, oz = (cz & 3) << 4;
        List<DhGroundObjectColumnData>[] columns = null;
        Object[] biomes = null;
        LongArrayList lastData = null;
        int lastSurface = -1;
        for (int col = 0; col < 256; col++) {
            int x = col >> 4, z = col & 15;
            var data = (LongArrayList) column.invoke(source, ox + x, oz + z);
            if (data == null || data.isEmpty()) { incomplete.increment(); return null; }
            if (data.size() > ctx.maxY() - ctx.minY() + 1) { invalid.increment(); return null; }
            if (columns == null) {
                columns = (List<DhGroundObjectColumnData>[]) new List<?>[256];
                biomes = new Object[16];
            }
            // Palette ids, heights AND both lights must match. The decoded
            // runs are immutable, and biome tint is still sampled per cell.
            // Never retain a borrowed DH list beyond this worker call.
            if (lastData != null && data.equals(lastData)) {
                columns[col] = columns[col - 1];
                if ((x & 3) == 2 && (z & 3) == 2 && lastSurface >= 0)
                    biomes[(x >> 2) * 4 + (z >> 2)] = biome.invoke(palette, lastSurface);
                continue;
            }
            int count = data.size(), previous = ctx.minY(), surfaceId = -1;
            var runs = new DhGroundObjectColumnData[count];
            boolean descending = (data.getLong(0) >>> 44 & 4095) != 0;
            for (int i = 0; i < count; i++) {
                long point = data.getLong(descending ? count - i - 1 : i);
                int lo = ctx.minY() + ((int)(point >>> 44) & 4095);
                int hi = lo + ((int)(point >>> 32) & 4095);
                if (lo != previous || hi <= lo) { invalid.increment(); return null; }
                int id = (int) point & Integer.MAX_VALUE;
                BlockState block = blocks.get(id);
                if (block == null) {
                    block = ctx.access().blockState(state.invoke(palette, id));
                    if (block == null) { invalid.increment(); return null; }
                    blocks.put(id, block);
                }
                if (hi > ctx.maxY()) {
                    hi = DhGroundObjectDhAccess.terrainTop(hi, ctx.maxY(), block);
                    if (i != count - 1 || hi > ctx.maxY()) { invalid.increment(); return null; }
                    if (col == 0) trimmed.increment();
                    if (lo == hi) {
                        runs = Arrays.copyOf(runs, i); // ceiling-only air, after a complete column
                        break;
                    }
                }
                if (!block.isAir()) surfaceId = id;
                runs[i] = new DhGroundObjectColumnData(lo, hi, block, (int)(point >>> 56) & 15, (int)(point >>> 60));
                previous = hi;
            }
            if ((x & 3) == 2 && (z & 3) == 2 && surfaceId >= 0)
                biomes[(x >> 2) * 4 + (z >> 2)] = biome.invoke(palette, surfaceId);
            columns[col] = Arrays.asList(runs);
            lastData = data;
            lastSurface = surfaceId;
        }
        return ctx.access().convert(ctx, cx, cz, revision, columns, biomes);
    }
}
