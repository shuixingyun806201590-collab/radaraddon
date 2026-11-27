package com.yourname.radaraddon.world;

import net.minecraft.world.phys.HitResult;

/** Access to the existing virtual Projectile.onHit method. */
public interface ChunkFreeHitAccess {
    void radaraddon$chunkFreeHit(HitResult hit);
}
