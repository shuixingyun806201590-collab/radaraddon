package com.yourname.radaraddon.mixin.perf;

import com.yourname.radaraddon.ai.AiPilotClientWork;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerEntity;
import org.spongepowered.asm.mixin.Final;
import java.util.Set;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Do not retain a fake network listener in vanilla entity audiences. Independent of VS ship watchers. */
@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class MixinAiPilotEntityAudience {
    @Shadow(aliases = "f_140475_", remap = false) @Final private Set<?> seenBy;
    @Shadow(aliases = "f_140471_", remap = false) @Final private ServerEntity serverEntity;
    @Inject(method = {"updatePlayer(Lnet/minecraft/server/level/ServerPlayer;)V", "m_140497_(Lnet/minecraft/server/level/ServerPlayer;)V"}, at = @At("HEAD"), cancellable = true, remap = false, require = 1)
    private void radar$headlessAudience(ServerPlayer player, CallbackInfo ci) {
        if (!AiPilotClientWork.headless(player)) return;
        // Also clear a pre-existing pairing through vanilla's own unpair path; never leave stale seenBy entries.
        if (seenBy.remove(player.connection)) serverEntity.removePairing(player);
        ci.cancel();
    }
}
