package com.yourname.radaraddon.mixin.perf;

import com.yourname.radaraddon.ai.AiPilotClientWork;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Do not retain a fake network listener in vanilla entity audiences. Independent of VS ship watchers. */
@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class MixinAiPilotEntityAudience {
    @Shadow public abstract void removePlayer(ServerPlayer player);
    @Inject(method = "updatePlayer(Lnet/minecraft/server/level/ServerPlayer;)V", at = @At("HEAD"), cancellable = true, require = 1)
    private void radar$headlessAudience(ServerPlayer player, CallbackInfo ci) {
        if (!AiPilotClientWork.headless(player)) return;
        // Also clear a pre-existing pairing through vanilla's own unpair path; never leave stale seenBy entries.
        removePlayer(player);
        ci.cancel();
    }
}
