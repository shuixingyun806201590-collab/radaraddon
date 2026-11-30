package com.yourname.radaraddon.mixin.dh;

import java.util.concurrent.locks.ReentrantLock;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Redirect;

/** DH 2.4.5 repeatedly constructs all the empty sections of a facade just to read its upgrade status. */
@Pseudo
@Mixin(targets = "loaderCommon.forge.com.seibel.distanthorizons.common.wrappers.worldGeneration.mimicObject.DhLitWorldGenRegion", remap = false)
abstract class MixinDhRegionWriteCheck {
    @Shadow @Final private ReentrantLock getChunkLock;

    @Shadow private ChunkAccess getChunkAccess(int x, int z, ChunkStatus status, boolean create) {
        throw new AssertionError();
    }

    @Unique private ImposterProtoChunk radaraddon$writeCheckCenter;

    @Redirect(method = "m_180807_", at = @At(value = "INVOKE", target =
            "LloaderCommon/forge/com/seibel/distanthorizons/common/wrappers/worldGeneration/mimicObject/DhLitWorldGenRegion;m_6325_(II)Lnet/minecraft/world/level/chunk/ChunkAccess;"))
    private ChunkAccess radaraddon$lookupWriteCheckCenter(@Coerce Object region, int x, int z) {
        getChunkLock.lock();
        try {
            ChunkAccess center = getChunkAccess(x, z, ChunkStatus.EMPTY, true);
            if (!(center instanceof LevelChunk full)) return center;
            // This particular caller only reads the facade. The public getChunk path still returns a fresh one.
            if (radaraddon$writeCheckCenter == null || radaraddon$writeCheckCenter.getWrapped() != full) {
                radaraddon$writeCheckCenter = new ImposterProtoChunk(full, false);
            }
            return radaraddon$writeCheckCenter;
        } finally {
            getChunkLock.unlock();
        }
    }
}
