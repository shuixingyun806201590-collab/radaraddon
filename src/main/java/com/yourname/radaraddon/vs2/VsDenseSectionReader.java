package com.yourname.radaraddon.vs2;

import net.minecraft.world.level.block.state.BlockState;
import org.valkyrienskies.core.apigame.world.chunks.BlockType;
import org.valkyrienskies.mod.common.BlockStateInfo;

import java.util.IdentityHashMap;
import java.util.function.Consumer;

/**
 * Reads a section in storage order (PalettedContainer.getAll: index k is x = k&15, z = (k>>4)&15, y = k>>8) into VS's voxel order
 * (x, y, z), one BlockStateInfo lookup per distinct state. Top-level class (chunk load path, no lambdas).
 */
final class VsDenseSectionReader implements Consumer<BlockState> {
    private final BlockStateInfo.Cache cache;
    private final BlockType air;
    private final BlockType[] types;
    private final IdentityHashMap<BlockState, BlockType> memo = new IdentityHashMap<>();
    private BlockState last;
    private BlockType lastType;
    private int k;
    Throwable error;

    VsDenseSectionReader(BlockStateInfo.Cache cache, BlockType air, BlockType[] types) {
        this.cache = cache;
        this.air = air;
        this.types = types;
        this.lastType = air;
    }

    @Override
    public void accept(BlockState state) {
        int index = k++;
        if (index >= 4096 || error != null) return;
        if (state != last) {
            BlockType t = memo.get(state);
            if (t == null) {
                try {
                    t = VsDenseTerrainFast.typeOf(cache, state, air);
                } catch (Throwable e) {
                    error = e;
                    return;
                }
                memo.put(state, t);
            }
            last = state;
            lastType = t;
        }
        int x = index & 15, z = (index >> 4) & 15, y = index >> 8;
        types[(x << 8) | (y << 4) | z] = lastType;
    }

    int count() { return k; }
}
