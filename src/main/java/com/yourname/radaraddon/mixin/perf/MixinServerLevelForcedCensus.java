package com.yourname.radaraddon.mixin.perf;

import com.yourname.radaraddon.world.ChunkTicketCensus;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * PERF-4 census: who forces chunks from now on. ServerLevel's forced-chunk call with add = true is the only source of vanilla
 * FORCED tickets (the /forceload command or a mod; kept in ForcedChunksSavedData across restarts). Samples the calling class within
 * the census budget; observes only, never cancels. Off with the census (-Dradaraddon.chunkCensus=false).
 * Woven into vanilla: may hard-reference radaraddon. No inner classes.
 */
@Mixin(ServerLevel.class)
public abstract class MixinServerLevelForcedCensus {

    @Inject(method = {"setChunkForced(IIZ)Z", "m_8602_(IIZ)Z"}, at = @At("HEAD"), remap = false, require = 0)
    private void radaraddon$forcedHead(int x, int z, boolean add, CallbackInfoReturnable<Boolean> cir) {
        if (add && ChunkTicketCensus.enabled()) ChunkTicketCensus.noteForcedCall();
    }
}
