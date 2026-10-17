package com.yourname.radaraddon.mixin.vs;

import com.yourname.radaraddon.vs2.PhysicsLoadGovernor;
import com.yourname.radaraddon.vs2.ShipForceLedger;
import com.yourname.radaraddon.vs2.ShipQosManager;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.yourname.radaraddon.vs2.PhysicsLoad;

/**
 * VS GameTickForceApplier：仅丢弃非法力 + 极致削峰 + 账本。
 * 不因 QoS FROZEN 取消（休眠只靠 setStatic）。
 */
@Mixin(targets = "org.valkyrienskies.mod.common.util.GameTickForceApplier", remap = false)
public abstract class MixinGameTickForceApplier {

    @Inject(method = "applyInvariantForce", at = @At("HEAD"), cancellable = true, remap = false)
    private void radar$forceHead(Vector3dc force, CallbackInfo ci) {
        if (reject(force)) {
            ci.cancel();
            return;
        }
        ShipForceLedger.beginJavaSample();
    }

    @Inject(method = "applyInvariantForce", at = @At("RETURN"), remap = false)
    private void radar$forceRet(Vector3dc force, CallbackInfo ci) {
        double mag = force == null ? 0 : force.length();
        ShipForceLedger.endJavaSampleForce(shipId(), mag);
    }

    @Inject(method = "applyInvariantTorque", at = @At("HEAD"), cancellable = true, remap = false)
    private void radar$torqueHead(Vector3dc torque, CallbackInfo ci) {
        if (reject(torque)) {
            ci.cancel();
            return;
        }
        ShipForceLedger.beginJavaSample();
    }

    @Inject(method = "applyInvariantTorque", at = @At("RETURN"), remap = false)
    private void radar$torqueRet(Vector3dc torque, CallbackInfo ci) {
        double mag = torque == null ? 0 : torque.length();
        ShipForceLedger.endJavaSampleTorque(shipId(), mag);
    }

    @ModifyVariable(method = "applyInvariantForce", at = @At("HEAD"), argsOnly = true, remap = false)
    private Vector3dc radar$scaleForce(Vector3dc force) {
        return scale(force);
    }

    @ModifyVariable(method = "applyInvariantTorque", at = @At("HEAD"), argsOnly = true, remap = false)
    private Vector3dc radar$scaleTorque(Vector3dc torque) {
        return scale(torque);
    }

    private boolean reject(Vector3dc v) {
        long id = shipId();
        if (ShipQosManager.shouldBlockForces(id)) return true;
        if (v == null) return true;
        double mag = v.length();
        if (!Double.isFinite(v.x()) || !Double.isFinite(v.y()) || !Double.isFinite(v.z())
                || ShipQosManager.isForceMagnitudeInvalid(mag)) {
            return true;
        }
        double mass = 0.0;
        try {
            Object ship = ShipForceLedger.shipOfApplier(this);
            if (ship != null) {
                Object raw = ship.getClass().getMethod("getMass").invoke(ship);
                if (raw instanceof Number n) {
                    mass = n.doubleValue();
                }
            }
        } catch (Throwable ignored) {
        }
        boolean runaway = ShipQosManager.isRunawayForce(mag, mass);
        // #region agent log
        if (runaway || mag >= 1.0e6) {
            try {
                com.yourname.radaraddon.debug.SessionCrashProbe.emitThrottled(
                        "gtfa-" + id + (runaway ? "-inv" : "-big"), 4, 20, "B",
                        "MixinGameTickForceApplier.reject", runaway ? "zeroed" : "pass",
                        "{\"id\":" + id + ",\"mag\":" + mag + ",\"runaway\":" + runaway
                                + ",\"mass\":" + mass + "}");
            } catch (Throwable ignored) {
            }
        }
        // #endregion
        return runaway;
    }

    private long shipId() {
        return ShipForceLedger.shipIdOfApplier(this);
    }

    private Vector3dc scale(Vector3dc v) {
        if (v == null) return new Vector3d();
        long id = shipId();
        if (!PhysicsLoadGovernor.isExtremeMode()) return v;
        if (PhysicsLoadGovernor.load() == PhysicsLoad.OK) return v;
        if (!PhysicsLoadGovernor.allowForceThisTick(this, id)) {
            return new Vector3d();
        }
        double s = PhysicsLoadGovernor.inducerScale(id);
        if (s >= 0.999) return v;
        return new Vector3d(v.x() * s, v.y() * s, v.z() * s);
    }
}
