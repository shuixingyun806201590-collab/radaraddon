package com.yourname.radaraddon.mixin.vs;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * VS unwatch 即使不 {@code shouldUnload} 也会 {@code ServerPlayer.untrackChunk}，
 * 客户端丢掉那一格船坞网格。玩家还在看船时拦住 forget。
 */
@Mixin(value = ServerPlayer.class, priority = 2000)
public abstract class MixinServerPlayerShipYardUntrackGuard {

    @Inject(
            method = {"untrackChunk", "m_9088_"},
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void radaraddon$keepShipYardTrack(ChunkPos pos, CallbackInfo ci) {
        if (pos == null) return;
        ServerPlayer self = (ServerPlayer) (Object) this;
        boolean keep = VS2ReflectionHelper.shouldKeepShipyardChunkForViewer(
                self.serverLevel(), pos.x, pos.z, self.getX(), self.getY(), self.getZ());
        if (keep) {
            ci.cancel();
        }
    }
}
