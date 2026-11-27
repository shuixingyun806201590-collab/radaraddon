package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.world.ChunkFreeHitAccess;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Projectile.class)
public abstract class MixinProjectileChunkFreeHitMoj implements ChunkFreeHitAccess {
    @Override @Invoker(value="onHit", remap=false)
    public abstract void radaraddon$chunkFreeHit(HitResult hit);
}
