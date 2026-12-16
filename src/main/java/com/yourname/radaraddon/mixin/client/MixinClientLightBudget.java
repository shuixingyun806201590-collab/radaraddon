package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.debug.CombatPerfProbe;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.yourname.radaraddon.client.perf.FrameCostLog;
import com.yourname.radaraddon.client.perf.RenderPacing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ClientLevel.class, remap = false)
abstract class MixinClientLightBudget {
    @Unique private long radaraddon$entityTickStart;

    @Inject(method = {"tickEntities", "m_104804_"}, at = @At("HEAD"), remap = false, require = 0)
    private void radaraddon$beginEntities(CallbackInfo ci) {
        radaraddon$entityTickStart = System.nanoTime();
    }

    @Inject(method = {"tickEntities", "m_104804_"}, at = @At("RETURN"), remap = false, require = 0)
    private void radaraddon$endEntities(CallbackInfo ci) {
        if (radaraddon$entityTickStart == 0) return;
        long now = System.nanoTime();
        com.yourname.radaraddon.world.TerrainPacing.entities(now - radaraddon$entityTickStart);
        RenderPacing.entities(now - radaraddon$entityTickStart, now);
        FrameCostLog.entities(now - radaraddon$entityTickStart);
        CombatPerfProbe.end(CombatPerfProbe.CLIENT_ENTITY_NS, radaraddon$entityTickStart);
        radaraddon$entityTickStart = 0;
    }

    @Unique private long radaraddon$started;
    @Unique private int radaraddon$size;
    @Unique private int radaraddon$done;

    @ModifyExpressionValue(method = {"pollLightUpdates", "m_194141_"}, remap = false, require = 0,
            at = @At(value = "INVOKE", target = "Ljava/util/Deque;size()I", remap = false))
    private int radaraddon$startLight(int size) {
        radaraddon$started = 0;
        if (size > 0) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == (Object) this && mc.player != null && !mc.isPaused() && mc.isSameThread()) {
                radaraddon$size = size;
                radaraddon$done = 0;
                radaraddon$started = System.nanoTime();
            }
        }
        return size;
    }

    // Stop before dequeue. No Runnable is removed, replaced or rescheduled.
    @Inject(method = {"pollLightUpdates", "m_194141_"}, remap = false, require = 0, cancellable = true,
            at = @At(value = "INVOKE", target = "Ljava/util/Deque;poll()Ljava/lang/Object;", remap = false))
    private void radaraddon$beforeLight(CallbackInfo ci) {
        if (radaraddon$started == 0) return;
        if (RenderPacing.yieldLight(radaraddon$size, radaraddon$done, System.nanoTime() - radaraddon$started)) {
            radaraddon$finishLight(true);
            ci.cancel();
        } else {
            radaraddon$done++;
        }
    }

    @Inject(method = {"pollLightUpdates", "m_194141_"}, at = @At("RETURN"), remap = false, require = 0)
    private void radaraddon$endLight(CallbackInfo ci) {
        radaraddon$finishLight(false);
    }

    @Unique private void radaraddon$finishLight(boolean deferred) {
        if (radaraddon$started == 0) return;
        FrameCostLog.light(System.nanoTime() - radaraddon$started, radaraddon$size, deferred);
        radaraddon$started = 0;
    }
}
