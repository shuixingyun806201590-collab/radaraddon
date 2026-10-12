package com.yourname.radaraddon.mixin.vs;

import com.yourname.radaraddon.vs2.PhysicsIslandTelemetry;
import com.yourname.radaraddon.vs2.PhysicsLoadGovernor;
import com.yourname.radaraddon.vs2.PhysicsThreadBooster;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 施力队列刷入 native（applyQueuedForces）：
 * bodyId↔shipId 绑定；仅非法隔离 / 极致热诱导稀释时跳过 flush。
 * 不因 FROZEN 跳过（否则 GUI 出力、船不动，且 VMod/浮力仍正常）。
 */
@Mixin(targets = "org.valkyrienskies.core.impl.game.ships.PhysShipImpl", remap = false)
public abstract class MixinPhysShipApplyQueuedForces {

    @Inject(method = "applyQueuedForces", at = @At("HEAD"), cancellable = true, remap = false)
    private void radar$forceFlush(CallbackInfo ci) {
        PhysicsThreadBooster.applyToCurrentThread();
        PhysicsIslandTelemetry.recordForceFlush();
        long shipId = 0;
        int bodyId = -1;
        try {
            Object self = this;
            try {
                Object id = self.getClass().getMethod("getId").invoke(self);
                if (id instanceof Number n) shipId = n.longValue();
            } catch (Throwable ignored) {}
            try {
                Object body = self.getClass().getMethod("getRigidBodyReference").invoke(self);
                if (body != null) {
                    Object bid = body.getClass().getMethod("getPhysicsBodyId").invoke(body);
                    if (bid instanceof Number n) bodyId = n.intValue();
                }
            } catch (Throwable ignored) {}
            if (shipId > 0 && bodyId >= 0) {
                PhysicsIslandTelemetry.bindBody(bodyId, shipId);
            }
        } catch (Throwable ignored) {}

        if (PhysicsLoadGovernor.shouldSkipForceFlush(shipId)) {
            ci.cancel();
        }
    }
}
