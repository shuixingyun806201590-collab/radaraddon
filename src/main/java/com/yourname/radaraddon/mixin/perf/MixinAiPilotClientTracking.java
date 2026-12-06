package com.yourname.radaraddon.mixin.perf;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.yourname.radaraddon.ai.AiPilotClientWork;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.objects.ObjectCollection;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Minecraft 1.20.1: first viewDistance read in move is AFTER all player/ticket bookkeeping.
 * Do not cancel move: VS/C2ME and other tail hooks must still run. TAOV already cancels
 * updateChunkTracking for these pilots; shrink the otherwise wasted caller loop instead.
 */
@Mixin(ChunkMap.class)
public abstract class MixinAiPilotClientTracking {
    @ModifyExpressionValue(method = "m_140184_(Lnet/minecraft/server/level/ServerPlayer;)V", remap = false,
        at = @At(value = "FIELD", target = "Lnet/minecraft/server/level/ChunkMap;f_140126_:I", ordinal = 0, remap = false), require = 1)
    private int radar$pilotSendRadius(int radius, ServerPlayer player) {
        return AiPilotClientWork.sendLoopRadius(radius, player);
    }
    @WrapOperation(method = "m_140184_(Lnet/minecraft/server/level/ServerPlayer;)V", remap = false,
        at = @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/ints/Int2ObjectMap;values()Lit/unimi/dsi/fastutil/objects/ObjectCollection;", remap = false), require = 1)
    private ObjectCollection<?> radar$pilotObserverCandidates(Int2ObjectMap<?> trackers,
            Operation<ObjectCollection<?>> original, ServerPlayer player) {
        return AiPilotClientWork.headless(player) ? AiPilotClientWork.selfTracker(trackers, player) : original.call(trackers);
    }
}
