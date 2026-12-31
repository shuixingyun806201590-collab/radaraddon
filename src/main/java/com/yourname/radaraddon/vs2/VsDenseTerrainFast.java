package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.world.RiderChunkGate;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.util.BitStorage;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.joml.Vector3ic;
import org.valkyrienskies.core.apigame.world.chunks.BlockType;
import org.valkyrienskies.core.apigame.world.chunks.TerrainUpdate;
import org.valkyrienskies.mod.common.BlockStateInfo;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

import javax.annotation.Nullable;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;

/**
 * VS 2.3.0-beta.10 {@code VSGameUtilsKt.toDenseVoxelUpdate}, same result with fewer lookups (spark 10-21: VS chunk
 * load ~2% of the server thread, half of it BlockStateInfo cache lookups). VS asks BlockStateInfo for every one of the
 * 4096 voxels; a section holds a handful of distinct states, so each distinct state is asked once per section
 * (identity memo, plus the previous state for runs). Same voxel order, same air fallback.
 * <p>
 * Self-check: the first {@link #VERIFY_SECTIONS} sections are also built the original way and compared voxel by voxel;
 * any difference logs once and turns this off for the session. Off switch: {@code -Dradaraddon.vsDenseFast=false}.
 * Top-level class (chunk load path).
 */
public final class VsDenseTerrainFast {
    private VsDenseTerrainFast() {}

    static final int VERIFY_SECTIONS = 64;
    private static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("radaraddon.vsDenseFast"));
    private static volatile int verified;
    private static MethodHandle cacheGet, pairSecond;
    private static boolean linked;

    /** The update, or null to let VS run its own code (disabled, or the bridge to VS is unavailable). */
    @Nullable
    public static TerrainUpdate build(LevelChunkSection section, Vector3ic chunkPos) {
        if (!enabled || section == null || chunkPos == null || !link()) return null;
        try {
            BlockStateInfo.Cache cache = BlockStateInfo.INSTANCE.getCache();
            BlockType air = VSGameUtilsKt.getVsCore().getBlockTypes().getAir();
            TerrainUpdate.Builder out = VSGameUtilsKt.getVsCore()
                    .newDenseTerrainUpdateBuilder(chunkPos.x(), chunkPos.y(), chunkPos.z());
            return convert(section, chunkPos, cache, air, out, RiderChunkGate.onServerThread());
        } catch (Throwable t) {
            enabled = false;
            RadarAddonMod.LOGGER.warn("[VsDenseTerrainFast] disabled, VS's own code takes over", t);
            return null;
        }
    }

    static TerrainUpdate convert(LevelChunkSection section, Vector3ic chunkPos, BlockStateInfo.Cache cache,
                                 BlockType air, TerrainUpdate.Builder out, boolean serverThread) throws Throwable {
        BlockType[] types = null;
        try {
            // No all-air shortcut: cave/void air still go through VS's own provider, exactly as VS does. A section whose palette holds
            // one state (open air, open water: most of a column) is that state's type throughout; the rest reads the packed palette ids
            // straight from the section's storage, one lookup per id (hitch 10-25: the 4096 single-voxel reads were 30 % of this mod's
            // server samples, ticks up to 2.2 s on chunk loads). PalettedContainer.getAll was tried first: it reports each distinct
            // state once, not each voxel (10-25 log "section read 7 voxels"; the count check turned the fast path off, terrain stayed right).
            BlockState first = section.getBlockState(0, 0, 0);
            boolean raw = false;
            BlockType uniform = null;
            if (!section.getStates().maybeHas(new VsDenseOther(first))) {
                uniform = typeOfMemo(cache, first, air);
            } else {
                types = serverThread ? VsDenseScratch.take() : new BlockType[4096];
                if (!(raw = readRaw(section.getStates(), cache, air, types))) {
                    readVoxels(section, cache, air, types);
                }
            }
            if (verified < VERIFY_SECTIONS && !matchesOriginal(section, cache, air, types, uniform)) {
                if (raw) {
                    rawOk = false; // the storage read alone goes; the per-voxel read below was verified before
                    RadarAddonMod.LOGGER.warn("[VsDenseTerrainFast] storage read differs from VS at section {} {} {}; per-voxel read from now on",
                            chunkPos.x(), chunkPos.y(), chunkPos.z());
                    readVoxels(section, cache, air, types);
                    verified--;
                }
                if (!matchesOriginal(section, cache, air, types, uniform)) {
                    enabled = false;
                    RadarAddonMod.LOGGER.warn("[VsDenseTerrainFast] differs from VS at section {} {} {}; using VS's own code",
                            chunkPos.x(), chunkPos.y(), chunkPos.z());
                    return null;
                }
            }
            // Verify the unmodified conversion, then simplify only the scratch output.
            if (serverThread) types = GiantVoxels.simplify(section, chunkPos, types, uniform, air);
            int i = 0;
            for (int x = 0; x < 16; x++) {
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        out.addBlock(x, y, z, types == null ? uniform : types[i++]);
                    }
                }
            }
            return out.build();
        } finally {
            if (serverThread && types != null) VsDenseScratch.giveBack(types);
        }
    }

    /** Per voxel, one BlockStateInfo lookup per distinct state (identity memo plus the previous state for runs). */
    private static void readVoxels(LevelChunkSection section, BlockStateInfo.Cache cache, BlockType air, BlockType[] types) throws Throwable {
        java.util.IdentityHashMap<BlockState, BlockType> memo = new java.util.IdentityHashMap<>();
        BlockState last = null;
        BlockType lastType = air;
        int i = 0;
        for (int x = 0; x < 16; x++) {
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    BlockState state = section.getBlockState(x, y, z);
                    if (state != last) {
                        BlockType t = memo.get(state);
                        if (t == null) {
                            t = typeOfMemo(cache, state, air);
                            memo.put(state, t);
                        }
                        last = state;
                        lastType = t;
                    }
                    types[i++] = lastType;
                }
            }
        }
    }

    private static volatile boolean rawOk = true;
    private static boolean rawLinked;
    private static Field dataField, storageField, paletteField;

    /**
     * The section's packed ids (BitStorage, index = y<<8 | z<<4 | x as PalettedContainer.Strategy.SECTION_STATES) into VS's x-outer,
     * z-inner order, one lookup per palette id. False when the storage cannot be reached (then the per-voxel read runs).
     */
    @SuppressWarnings("unchecked")
    private static boolean readRaw(PalettedContainer<BlockState> states, BlockStateInfo.Cache cache, BlockType air, BlockType[] types) throws Throwable {
        if (!rawOk || !linkRaw(states)) return false;
        Object data = dataField.get(states);
        if (data == null) return false;
        BitStorage storage = (BitStorage) storageField.get(data);
        Palette<BlockState> palette = (Palette<BlockState>) paletteField.get(data);
        if (storage == null || palette == null || storage.getSize() != 4096) return false;
        BlockType[] byId = new BlockType[Math.max(1, palette.getSize())];
        for (int k = 0; k < 4096; k++) {
            int id = storage.get(k);
            BlockType t = id >= 0 && id < byId.length ? byId[id] : null;
            if (t == null) {
                t = typeOfMemo(cache, palette.valueFor(id), air);
                if (id >= 0 && id < byId.length) byId[id] = t;
            }
            types[((k & 15) << 8) | ((k >> 8) << 4) | ((k >> 4) & 15)] = t;
        }
        return true;
    }

    /** PalettedContainer's data record and its storage / palette fields, found by type (runtime member names are SRG). */
    private static synchronized boolean linkRaw(PalettedContainer<?> states) {
        if (rawLinked) return dataField != null;
        rawLinked = true;
        try {
            for (Field f : PalettedContainer.class.getDeclaredFields()) {
                if (f.getType().getName().endsWith("PalettedContainer$Data")) { dataField = f; break; }
            }
            if (dataField == null) return false;
            dataField.setAccessible(true);
            for (Field f : dataField.getType().getDeclaredFields()) {
                if (BitStorage.class.isAssignableFrom(f.getType())) storageField = f;
                else if (Palette.class.isAssignableFrom(f.getType())) paletteField = f;
            }
            if (storageField == null || paletteField == null) { dataField = null; return false; }
            storageField.setAccessible(true);
            paletteField.setAccessible(true);
            return true;
        } catch (Throwable t) {
            dataField = null;
            RadarAddonMod.LOGGER.warn("[VsDenseTerrainFast] section storage unreachable, per-voxel read stays: {}", t.toString());
            return false;
        }
    }

    /** The original per-voxel lookup, for the first sections only. */
    private static boolean matchesOriginal(LevelChunkSection section, BlockStateInfo.Cache cache, BlockType air,
                                           BlockType[] types, BlockType uniform) throws Throwable {
        verified++;
        int i = 0;
        for (int x = 0; x < 16; x++) {
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    if (typeOf(cache, section.getBlockState(x, y, z), air) != (types == null ? uniform : types[i++])) return false;
                }
            }
        }
        return true;
    }

    /**
     * {@link #typeOf} remembered across sections (hitch 10-25: VS's cache lookup was a quarter of this path, once per palette id per
     * section). A state's type only changes when VS builds a new cache (tag/datapack reload): a different cache object clears it.
     */
    private static final java.util.concurrent.ConcurrentHashMap<BlockState, BlockType> TYPES = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile Object typesFor;

    static BlockType typeOfMemo(BlockStateInfo.Cache cache, BlockState state, BlockType air) throws Throwable {
        if (typesFor != cache) {
            TYPES.clear();
            typesFor = cache;
        }
        BlockType t = TYPES.get(state);
        if (t == null) {
            t = typeOf(cache, state, air);
            if (TYPES.size() < 65536) TYPES.put(state, t);
        }
        return t;
    }

    /** VS: {@code cache.get(state)?.second ?: air}. */
    static BlockType typeOf(BlockStateInfo.Cache cache, BlockState state, BlockType air) throws Throwable {
        Object pair = cacheGet.invoke(cache, state);
        Object second = pair == null ? null : pairSecond.invoke(pair);
        return second instanceof BlockType t ? t : air;
    }

    /** kotlin.Pair is not on our compile path: bind Cache.get and Pair.getSecond once. */
    private static synchronized boolean link() {
        if (linked) return cacheGet != null && pairSecond != null;
        linked = true;
        try {
            Class<?> pair = Class.forName("kotlin.Pair", false, BlockStateInfo.class.getClassLoader());
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            cacheGet = lookup.findVirtual(BlockStateInfo.Cache.class, "get", MethodType.methodType(pair, BlockState.class))
                    .asType(MethodType.methodType(Object.class, BlockStateInfo.Cache.class, BlockState.class));
            pairSecond = lookup.findVirtual(pair, "getSecond", MethodType.methodType(Object.class))
                    .asType(MethodType.methodType(Object.class, Object.class));
            return true;
        } catch (Throwable t) {
            cacheGet = null;
            pairSecond = null;
            RadarAddonMod.LOGGER.warn("[VsDenseTerrainFast] VS bridge unavailable, VS's own code stays", t);
            return false;
        }
    }
}
