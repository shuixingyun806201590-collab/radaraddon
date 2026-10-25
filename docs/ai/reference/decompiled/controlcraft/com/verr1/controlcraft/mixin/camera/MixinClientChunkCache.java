/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  javax.annotation.Nullable
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.multiplayer.ClientChunkCache
 *  net.minecraft.client.multiplayer.ClientChunkCache$Storage
 *  net.minecraft.client.multiplayer.ClientLevel
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Position
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.network.FriendlyByteBuf
 *  net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData$BlockEntityTagOutput
 *  net.minecraft.server.level.ChunkMap
 *  net.minecraft.world.level.ChunkPos
 *  net.minecraft.world.level.chunk.ChunkStatus
 *  net.minecraft.world.level.chunk.LevelChunk
 *  net.minecraft.world.phys.Vec3
 *  org.spongepowered.asm.mixin.Final
 *  org.spongepowered.asm.mixin.Mixin
 *  org.spongepowered.asm.mixin.Shadow
 *  org.spongepowered.asm.mixin.injection.At
 *  org.spongepowered.asm.mixin.injection.Inject
 *  org.spongepowered.asm.mixin.injection.callback.CallbackInfo
 *  org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable
 */
package com.verr1.controlcraft.mixin.camera;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.config.BlockPropertyConfig;
import com.verr1.controlcraft.foundation.camera.CameraClientChunkCacheExtension;
import com.verr1.controlcraft.foundation.managers.ClientCameraManager;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Position;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value={ClientChunkCache.class})
public abstract class MixinClientChunkCache {
    @Shadow
    ClientChunkCache.Storage f_104410_;
    @Shadow
    @Final
    ClientLevel f_104411_;

    private static boolean isValidChunk(@Nullable LevelChunk p_104439_, int x, int z) {
        if (p_104439_ == null) {
            return false;
        }
        ChunkPos chunkpos = p_104439_.m_7697_();
        return chunkpos.f_45578_ == x && chunkpos.f_45579_ == z;
    }

    @Inject(method={"replaceWithPacketData"}, at={@At(value="HEAD")}, cancellable=true)
    private void onReplaceWithPacketData(int x, int z, FriendlyByteBuf buffer, CompoundTag chunkTag, Consumer<ClientboundLevelChunkPacketData.BlockEntityTagOutput> tagOutputConsumer, CallbackInfoReturnable<LevelChunk> cir) {
        if (!BlockPropertyConfig._ALWAYS_ADD_CAMERA_CHUNK && ClientCameraManager.getLinkedCamera() == null) {
            return;
        }
        int renderDistance = (Integer)Minecraft.m_91087_().f_91066_.m_231984_().m_231551_();
        ChunkPos pos = new ChunkPos(x, z);
        boolean isInPlayerRange = this.f_104410_.m_104500_(x, z);
        if (!isInPlayerRange) {
            boolean shouldAddChunk = BlockPropertyConfig._ALWAYS_ADD_CAMERA_CHUNK;
            Vec3 cameraPos = ClientCameraManager.getLinkOrQueryCameraWorldPosition();
            if (cameraPos == null) {
                return;
            }
            ChunkPos cPos = new ChunkPos(BlockPos.m_274446_((Position)cameraPos));
            if (ChunkMap.m_200878_((int)pos.f_45578_, (int)pos.f_45579_, (int)cPos.f_45578_, (int)cPos.f_45579_, (int)(2 * renderDistance + 1))) {
                shouldAddChunk = true;
            } else {
                ControlCraft.LOGGER.debug("Chunk: {} {} Not In View Range: cam: {}", new Object[]{x, z, new ChunkPos(BlockPos.m_274446_((Position)cameraPos))});
            }
            if (shouldAddChunk) {
                LevelChunk newChunk = CameraClientChunkCacheExtension.replaceWithPacketData(this.f_104411_, x, z, new FriendlyByteBuf(buffer.copy()), chunkTag, tagOutputConsumer);
                cir.setReturnValue((Object)newChunk);
            }
        }
    }

    @Inject(method={"drop"}, at={@At(value="HEAD")})
    private void drop(int x, int z, CallbackInfo ci) {
        ChunkPos pos = new ChunkPos(x, z);
        int renderDistance = (Integer)Minecraft.m_91087_().f_91066_.m_231984_().m_231551_();
        Vec3 cameraPos = ClientCameraManager.getLinkOrQueryCameraWorldPosition();
        if (cameraPos == null) {
            return;
        }
        CameraClientChunkCacheExtension.drop(this.f_104411_, pos);
    }

    @Inject(method={"getChunk(IILnet/minecraft/world/level/chunk/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/LevelChunk;"}, at={@At(value="TAIL")}, cancellable=true)
    private void getChunk(int x, int z, ChunkStatus requiredStatus, boolean requireChunk, CallbackInfoReturnable<LevelChunk> cir) {
        LevelChunk levelchunk;
        if (this.f_104410_.m_104500_(x, z) && MixinClientChunkCache.isValidChunk(levelchunk = this.f_104410_.m_104479_(this.f_104410_.m_104481_(x, z)), x, z)) {
            return;
        }
        LevelChunk chunk = CameraClientChunkCacheExtension.getChunk(x, z);
        if (chunk != null) {
            cir.setReturnValue((Object)chunk);
        }
    }
}

