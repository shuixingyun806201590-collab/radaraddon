package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.foundation.vs.attachments.FloaterAttachment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ServerShip;

/**
 * TAOV {@code FloaterAttachment.applyForces} 只在 floaterCount 变化时写一次 buoyantFactor。
 * 组船瞬间 mass=0 会算出 Inf/NaN，再把 lastFloaterCount 锁死，船被托在水面上。
 * mass 未就绪时跳过，等惯性质量出来后再算。
 */
@Mixin(value = FloaterAttachment.class, remap = false)
public abstract class MixinTaovFloaterZeroMass {

    @Inject(method = "applyForces", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void radar$skipZeroMass(PhysShip physShip, CallbackInfo ci) {
        ServerShip ship = ((FloaterAttachment) (Object) this).ship;
        if (ship == null) return;
        try {
            double mass = ship.getInertiaData().getMass();
            if (!(mass > 1.0) || Double.isNaN(mass) || Double.isInfinite(mass)) {
                ci.cancel();
            }
        } catch (Throwable ignored) {
        }
    }
}
