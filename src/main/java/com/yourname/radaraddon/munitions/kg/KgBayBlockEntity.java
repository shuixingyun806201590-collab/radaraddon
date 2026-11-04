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
    /** Client renderer: AMMO last seen (-1 = not yet) and game time each slot was released (-1 = unknown / loaded). */
    private int seenAmmo = -1;
    private final long[] releasedAt = {-1, -1, -1, -1, -1, -1};

    public KgBayBlockEntity(BlockPos pos, BlockState state) {
        super(KgBombRegistry.BAY_BE.get(), pos, state);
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
        return new AABB(worldPosition).inflate(2.5);
    }
}
