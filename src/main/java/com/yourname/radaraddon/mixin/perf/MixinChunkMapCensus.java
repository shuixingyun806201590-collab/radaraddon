package com.yourname.radaraddon.mixin.perf;

import com.yourname.radaraddon.world.ChunkTicketCensus;
import com.yourname.radaraddon.world.ChunkTicketCoverage;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * CZ-3 census: counts holder level changes (every change the ticket tracker settles lands here) and new holders.
 * Observes only. Woven into vanilla: may hard-reference radaraddon. No inner classes.
 */
@Mixin(ChunkMap.class)
public abstract class MixinChunkMapCensus {

    @Inject(method = {"updateChunkScheduling(JILnet/minecraft/server/level/ChunkHolder;I)Lnet/minecraft/server/level/ChunkHolder;",
            "m_140176_(JILnet/minecraft/server/level/ChunkHolder;I)Lnet/minecraft/server/level/ChunkHolder;"},
            at = @At("HEAD"), remap = false, require = 0)
    private void radaraddon$noteSchedule(long pos, int newLevel, ChunkHolder holder, int oldLevel, CallbackInfoReturnable<ChunkHolder> cir) {
        if (ChunkTicketCensus.enabled()) ChunkTicketCensus.noteSchedule(holder == null && newLevel <= ChunkTicketCoverage.MAX_LEVEL);
    }
}
