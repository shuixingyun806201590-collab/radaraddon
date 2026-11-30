package com.yourname.radaraddon.mixin.dh;

import java.util.concurrent.locks.ReentrantLock;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.WorldGenRegion;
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

@Pseudo
@Mixin(targets = "loaderCommon.forge.com.seibel.distanthorizons.common.wrappers.worldGeneration.mimicObject.DhLitWorldGenRegion", remap = false)
abstract class MixinDhRegionReadQueries {
    @Shadow @Final private ReentrantLock getChunkLock;

    @Shadow private ChunkAccess getChunkAccess(int x, int z, ChunkStatus status, boolean create) {
        throw new AssertionError();
    }

    @Unique private ImposterProtoChunk radaraddon$lastReadChunk;

    @Unique
    private ChunkAccess radaraddon$readChunk(int x, int z) {
        getChunkLock.lock();
        try {
            ChunkAccess source = getChunkAccess(x, z, ChunkStatus.EMPTY, true);
            if (!(source instanceof LevelChunk full)) return source;
            if (radaraddon$lastReadChunk == null || radaraddon$lastReadChunk.getWrapped() != full) {
                radaraddon$lastReadChunk = new ImposterProtoChunk(full, false);
            }
            return radaraddon$lastReadChunk;
        } finally {
            getChunkLock.unlock();
        }
    }

    // Overrides only the protected lookup installed by MixinWorldGenRegionHeightRead.
    // The parent still performs its actual height query and converts local coordinates.
    protected ChunkAccess radaraddon$chunkForHeightRead(WorldGenRegion region, int x, int z, Operation<ChunkAccess> original) {
        return radaraddon$readChunk(x, z);
    }

    // The return value is consumed only by getBlockState in the same method. Never published by getChunk.
    @Redirect(method = "m_8055_", at = @At(value = "INVOKE", target =
            "LloaderCommon/forge/com/seibel/distanthorizons/common/wrappers/worldGeneration/mimicObject/DhLitWorldGenRegion;m_6325_(II)Lnet/minecraft/world/level/chunk/ChunkAccess;"))
    private ChunkAccess radaraddon$readBlockChunk(@Coerce Object region, int x, int z) {
        return radaraddon$readChunk(x, z);
    }
}
