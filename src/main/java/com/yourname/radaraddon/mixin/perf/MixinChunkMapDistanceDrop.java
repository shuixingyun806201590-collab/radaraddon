package com.yourname.radaraddon.mixin.perf;

import com.yourname.radaraddon.world.ChunkDropFast;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.DistanceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.Executor;

/**
 * PERF-1: ChunkMap.DistanceManager.isChunkToRemove answers false without c2me's boxed toDrop set when no holder, or a holder
 * at a loaded level, makes that certain ({@link ChunkDropFast}). Extends DistanceManager only to call its protected
 * getChunk; the constructor is never used. Woven into vanilla: may hard-reference radaraddon. No inner classes.
 */
@Mixin(targets = "net.minecraft.server.level.ChunkMap$DistanceManager")
public abstract class MixinChunkMapDistanceDrop extends DistanceManager {

    @Unique
    private boolean radaraddon$checking;
    @Unique
    private long radaraddon$checkPos;

    protected MixinChunkMapDistanceDrop(Executor worker, Executor main) {
        super(worker, main);
    }

    @Inject(method = {"isChunkToRemove(J)Z", "m_7009_(J)Z"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void radaraddon$notQueued(long pos, CallbackInfoReturnable<Boolean> cir) {
        if (!ChunkDropFast.enabled()) return;
        ChunkHolder holder = this.getChunk(pos);
        if (holder != null && !ChunkLevel.isLoaded(holder.getTicketLevel())) return; // past MAX_LEVEL: may be queued, ask the set
        if (ChunkDropFast.checkNow()) {
            radaraddon$checking = true;
            radaraddon$checkPos = pos;
            return;
        }
        cir.setReturnValue(false);
    }

    @Inject(method = {"isChunkToRemove(J)Z", "m_7009_(J)Z"}, at = @At("RETURN"), remap = false, require = 0)
    private void radaraddon$compareQueued(long pos, CallbackInfoReturnable<Boolean> cir) {
        if (!radaraddon$checking) return;
        radaraddon$checking = false;
        if (pos != radaraddon$checkPos || !cir.getReturnValueZ()) return;
        ChunkHolder holder = this.getChunk(pos);
        ChunkDropFast.mismatch(pos, holder == null ? -1 : holder.getTicketLevel());
    }
}
