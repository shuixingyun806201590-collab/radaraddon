package com.yourname.radaraddon.mixin.perf;

import com.yourname.radaraddon.ai.AiPilotTickets;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * PERF-3 (CZ-3 plan A): TAOV pilots of our own AI hulls are skipped like spectators that do not generate chunks, so they hold
 * no view-distance tickets (AiPilotTickets). Woven into vanilla: may hard-reference radaraddon. No inner classes.
 */
@Mixin(ChunkMap.class)
public abstract class MixinChunkMapSkipAiPilot {

    @Inject(method = {"skipPlayer(Lnet/minecraft/server/level/ServerPlayer;)Z", "m_140329_(Lnet/minecraft/server/level/ServerPlayer;)Z"},
            at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void radaraddon$skipAiPilot(ServerPlayer player, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() && AiPilotTickets.skip(player)) cir.setReturnValue(true);
    }
}
