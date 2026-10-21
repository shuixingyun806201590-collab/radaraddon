package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.joml.Vector3ic;
import org.valkyrienskies.core.apigame.world.chunks.BlockType;
import org.valkyrienskies.core.apigame.world.chunks.TerrainUpdate;
import org.valkyrienskies.mod.common.BlockStateInfo;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

import javax.annotation.Nullable;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.IdentityHashMap;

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
            BlockType[] types = new BlockType[4096];
            // No all-air shortcut: cave/void air still go through VS's own provider, exactly as VS does.
            IdentityHashMap<BlockState, BlockType> memo = new IdentityHashMap<>();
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
                                t = typeOf(cache, state, air);
                                memo.put(state, t);
                            }
                            last = state;
                            lastType = t;
                        }
                        types[i++] = lastType;
                    }
                }
            }
            if (verified < VERIFY_SECTIONS && !matchesOriginal(section, cache, air, types)) {
                enabled = false;
                RadarAddonMod.LOGGER.warn("[VsDenseTerrainFast] differs from VS at section {} {} {}; using VS's own code",
                        chunkPos.x(), chunkPos.y(), chunkPos.z());
                return null;
            }
            i = 0;
            for (int x = 0; x < 16; x++) {
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        out.addBlock(x, y, z, types[i++]);
                    }
                }
            }
            return out.build();
        } catch (Throwable t) {
            enabled = false;
            RadarAddonMod.LOGGER.warn("[VsDenseTerrainFast] disabled, VS's own code takes over", t);
            return null;
        }
    }

    /** The original per-voxel lookup, for the first sections only. */
    private static boolean matchesOriginal(LevelChunkSection section, BlockStateInfo.Cache cache, BlockType air,
                                           BlockType[] types) throws Throwable {
        verified++;
        int i = 0;
        for (int x = 0; x < 16; x++) {
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    if (typeOf(cache, section.getBlockState(x, y, z), air) != types[i++]) return false;
                }
            }
        }
        return true;
    }

    /** VS: {@code cache.get(state)?.second ?: air}. */
    private static BlockType typeOf(BlockStateInfo.Cache cache, BlockState state, BlockType air) throws Throwable {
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
