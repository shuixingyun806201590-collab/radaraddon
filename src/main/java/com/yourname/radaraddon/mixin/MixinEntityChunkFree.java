package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.world.ChunkFreeAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class MixinEntityChunkFree implements ChunkFreeAccess {
    @Unique private boolean radaraddon$chunkFree;
    @Unique private boolean radaraddon$chunkFreeTicketless;

    @Override public boolean radaraddon$isChunkFree() { return radaraddon$chunkFree; }
    @Override public void radaraddon$setChunkFree(boolean v) { radaraddon$chunkFree = v; }
    @Override public boolean radaraddon$isChunkFreeTicketless() { return radaraddon$chunkFreeTicketless; }
    @Override public void radaraddon$setChunkFreeTicketless(boolean v) { radaraddon$chunkFreeTicketless = v; }

    @Inject(method = {"isAlwaysTicking()Z", "m_142389_()Z"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void radaraddon$chunkFreeAlways(CallbackInfoReturnable<Boolean> cir) {
        if (radaraddon$chunkFree) cir.setReturnValue(true);
    }

    @Inject(method = {"shouldBeSaved()Z", "m_142391_()Z"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void radaraddon$chunkFreeSave(CallbackInfoReturnable<Boolean> cir) {
        if (!radaraddon$chunkFree) return;
        Entity e = (Entity)(Object)this;
        if (e.level() instanceof ServerLevel sl && sl.getChunkSource().getChunkNow(e.getBlockX() >> 4, e.getBlockZ() >> 4) == null)
            cir.setReturnValue(false);
    }
}
