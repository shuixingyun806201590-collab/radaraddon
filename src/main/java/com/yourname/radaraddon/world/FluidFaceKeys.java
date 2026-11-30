package com.yourname.radaraddon.world;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Four immutable recent keys for each direction. No world, block position, shape, or wall result is stored. */
public final class FluidFaceKeys {
    static final int WAYS = 4;
    private static final int FACES = Direction.values().length;
    private static final boolean TRACE = Boolean.getBoolean("hse.transitionDiagnostics");
    private static final ThreadLocal<FluidFaceKeys> RECENT = new ThreadLocal<>();
    private final BlockState[] from = new BlockState[FACES * WAYS], to = new BlockState[FACES * WAYS];
    private final Block.BlockStatePairKey[] keys = new Block.BlockStatePairKey[FACES * WAYS];
    private final int[] next = new int[FACES];
    private long hits, misses;

    public static Block.BlockStatePairKey key(BlockState a, BlockState b, Direction face) {
        if (!RiderChunkGate.onServerThread() || face == null || a == null || b == null) return new Block.BlockStatePairKey(a, b, face);
        FluidFaceKeys cache = RECENT.get();
        if (cache == null) { cache = new FluidFaceKeys(); RECENT.set(cache); }
        return cache.recent(a, b, face);
    }

    Block.BlockStatePairKey recent(BlockState a, BlockState b, Direction face) {
        int d = face.ordinal(), start = d * WAYS;
        for (int i = start; i < start + WAYS; i++) {
            if (from[i] == a && to[i] == b) {
                if (TRACE) hits++;
                return keys[i];
            }
        }
        int i = start + (next[d]++ & (WAYS - 1));
        from[i] = a;
        to[i] = b;
        if (TRACE) misses++;
        return keys[i] = new Block.BlockStatePairKey(a, b, face);
    }

    static void stop() {
        FluidFaceKeys cache = RECENT.get();
        if (TRACE && cache != null)
            RadarAddonMod.LOGGER.info("[FluidFaceKeys] server key reuses={} allocations={}", cache.hits, cache.misses);
        RECENT.remove();
    }
}
