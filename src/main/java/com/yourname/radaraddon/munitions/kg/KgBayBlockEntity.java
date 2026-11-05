package com.yourname.radaraddon.munitions.kg;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Bay block entity: carries the rack's Forge data (RackTune pitch) and the renderer's release clock. Nothing is saved;
 * after a reload empty slots are drawn retracted. Release times are client-side bookkeeping from AMMO changes.
 */
public class KgBayBlockEntity extends BlockEntity {
    /** Server: last redstone level, so one pulse drops one round. */
    boolean powered;
    boolean broken;
    boolean reserving;
    long nextFireTick;
    /** Client renderer: AMMO last seen (-1 = not yet) and game time each slot was released (-1 = unknown / loaded). */
    private int seenAmmo = -1;
    private final long[] releasedAt = {-1, -1, -1, -1, -1, -1};

    public KgBayBlockEntity(BlockPos pos, BlockState state) {
        super(KgBombRegistry.BAY_BE.get(), pos, state);
    }

    @Override public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide()) level.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
    }

    /** Updates the release clock for the current AMMO; returns the slot-load mask. */
    public int track(int ammo, long now) {
        if (seenAmmo >= 0 && ammo < seenAmmo) {
            for (int s = KgDrop.firstLoaded(seenAmmo); s < KgDrop.firstLoaded(ammo); s++) releasedAt[s] = now;
        }
        seenAmmo = ammo;
        int mask = 0;
        for (int s = 0; s < KgBayBlock.CAPACITY; s++) {
            if (s >= KgDrop.firstLoaded(ammo)) {
                mask |= 1 << s;
                releasedAt[s] = -1;
            }
        }
        return mask;
    }

    /** Ticks since slot s was released; a long time for slots empty since load (drawn fully retracted). */
    public float age(int slot, long now, float partial) {
        long t = releasedAt[slot];
        return t < 0 ? 1000f : (now - t) + partial;
    }

    @Override
    public AABB getRenderBoundingBox() {
        BlockPos[] cells = KgBayBlock.footprint(worldPosition, getBlockState().getValue(KgBayBlock.FACING));
        return new AABB(cells[0]).minmax(new AABB(cells[cells.length - 1]));
    }
}
