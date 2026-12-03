package com.yourname.radaraddon.mixin.controlcraft;

import com.verr1.controlcraft.foundation.vsapi.PhysShipWrapper;
import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import com.yourname.radaraddon.vs2.PhysicsLoadGovernor;
import com.yourname.radaraddon.vs2.ShipForceLedger;
import com.yourname.radaraddon.vs2.ShipQosManager;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.yourname.radaraddon.vs2.PhysicsLoad;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 控制学施力：削峰 + 每船施力账本 + Java 侧纳秒采样。
 */
@Mixin(value = PhysShipWrapper.class, remap = false)
public abstract class MixinPhysShipWrapperForceScale {

    /** 物理线程热路径：getId 只解析一次（不再每次施力 getMethod 2~3 次）。 */
    @Unique
    private static volatile Method radar$getId;
    @Unique
    private static volatile boolean radar$noGetId;

    /** No new implementation-class link in ControlCraft's transformed class; physics reads an expiring test lease. */
    @Unique
    private static volatile MethodHandle radar$testFlightLease;
    @Unique
    private static volatile boolean radar$testFlightLookupDone;
    @Unique
    private static final AtomicBoolean radar$testFlightBridgeWarned = new AtomicBoolean();

    @Inject(method = "applyInvariantForce", at = @At("HEAD"), remap = false)
    private void radar$forceHead(Vector3dc force, CallbackInfo ci) {
        ShipForceLedger.beginJavaSample();
    }

    @Inject(method = "applyInvariantForce", at = @At("RETURN"), remap = false)
    private void radar$forceRet(Vector3dc force, CallbackInfo ci) {
        double mag = force == null ? 0 : force.length();
        ShipForceLedger.endJavaSampleForce(shipId(), mag);
    }

    @Inject(method = "applyInvariantTorque", at = @At("HEAD"), remap = false)
    private void radar$torqueHead(Vector3dc torque, CallbackInfo ci) {
        ShipForceLedger.beginJavaSample();
    }

    @Inject(method = "applyInvariantTorque", at = @At("RETURN"), remap = false)
    private void radar$torqueRet(Vector3dc torque, CallbackInfo ci) {
        double mag = torque == null ? 0 : torque.length();
        ShipForceLedger.endJavaSampleTorque(shipId(), mag);
    }

    @Inject(method = "applyInvariantForceToPos", at = @At("HEAD"), remap = false)
    private void radar$forcePosHead(Vector3dc force, Vector3dc pos, CallbackInfo ci) {
        ShipForceLedger.beginJavaSample();
    }

    @Inject(method = "applyInvariantForceToPos", at = @At("RETURN"), remap = false)
    private void radar$forcePosRet(Vector3dc force, Vector3dc pos, CallbackInfo ci) {
        double mag = force == null ? 0 : force.length();
        ShipForceLedger.endJavaSampleForce(shipId(), mag);
    }

    @Inject(method = "applyRotDependentInvariantForce", at = @At("HEAD"), remap = false)
    private void radar$rotForceHead(Vector3dc force, CallbackInfo ci) {
        ShipForceLedger.beginJavaSample();
    }

    @Inject(method = "applyRotDependentInvariantForce", at = @At("RETURN"), remap = false)
    private void radar$rotForceRet(Vector3dc force, CallbackInfo ci) {
        double mag = force == null ? 0 : force.length();
        ShipForceLedger.endJavaSampleForce(shipId(), mag);
    }

    @Inject(method = "applyRotDependentForceToPos", at = @At("HEAD"), remap = false)
    private void radar$rotForcePosHead(Vector3dc force, Vector3dc pos, CallbackInfo ci) {
        ShipForceLedger.beginJavaSample();
    }

    @Inject(method = "applyRotDependentForceToPos", at = @At("RETURN"), remap = false)
    private void radar$rotForcePosRet(Vector3dc force, Vector3dc pos, CallbackInfo ci) {
        double mag = force == null ? 0 : force.length();
        ShipForceLedger.endJavaSampleForce(shipId(), mag);
    }

    @ModifyVariable(method = "applyInvariantForce", at = @At("HEAD"), argsOnly = true, remap = false)
    private Vector3dc radar$scaleForce(Vector3dc force) {
        return scale(force);
    }

    @ModifyVariable(method = "applyInvariantTorque", at = @At("HEAD"), argsOnly = true, remap = false)
    private Vector3dc radar$scaleTorque(Vector3dc torque) {
        return scale(torque, true);
    }

    @ModifyVariable(method = "applyRotDependentInvariantForce", at = @At("HEAD"), argsOnly = true, remap = false)
    private Vector3dc radar$scaleRotDepForce(Vector3dc force) {
        return scale(force);
    }

    @ModifyVariable(method = "applyInvariantForceToPos", at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false)
    private Vector3dc radar$scaleForceToPos(Vector3dc force) {
        return scale(force);
    }

    @ModifyVariable(method = "applyRotDependentForceToPos", at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false)
    private Vector3dc radar$scaleRotDepForceToPos(Vector3dc force) {
        return scale(force);
    }

    private long shipId() {
        if (radar$noGetId) return 0L;
        try {
            Method m = radar$getId;
            if (m == null || !m.getDeclaringClass().isInstance(this)) {
                try {
                    m = this.getClass().getMethod("getId");
                } catch (NoSuchMethodException e) {
                    radar$noGetId = true;
                    return 0L;
                }
                radar$getId = m;
            }
            Object id = m.invoke(this);
            if (id instanceof Number n) return n.longValue();
        } catch (Throwable ignored) {}
        return 0L;
    }

    private Vector3dc scale(Vector3dc v) {
        return scale(v, false);
    }

    @Unique
    private static boolean radar$hasTestFlightLease(long shipId) {
        if (shipId <= 0) return false;
        if (!radar$testFlightLookupDone) radar$resolveTestFlightLease();
        MethodHandle lease = radar$testFlightLease;
        if (lease == null) return false;
        try {
            return (boolean) lease.invokeExact(shipId);
        } catch (Throwable failure) {
            radar$testFlightLease = null;
            radar$reportTestFlightBridgeFailure(failure);
            return false;
        }
    }

    @Unique
    private static void radar$resolveTestFlightLease() {
        synchronized (PhysShipWrapper.class) {
            if (radar$testFlightLookupDone) return;
            try {
                Class<?> facade = Class.forName("com.yourname.radaraddon.vs2.VsPhysics", false,
                        PhysShipWrapper.class.getClassLoader());
                radar$testFlightLease = MethodHandles.publicLookup().findStatic(facade, "testFlightActive",
                        MethodType.methodType(boolean.class, long.class));
            } catch (ReflectiveOperationException | LinkageError | RuntimeException failure) {
                radar$reportTestFlightBridgeFailure(failure);
            } finally {
                radar$testFlightLookupDone = true;
            }
        }
    }

    @Unique
    private static void radar$reportTestFlightBridgeFailure(Throwable failure) {
        if (radar$testFlightBridgeWarned.compareAndSet(false, true)) {
            org.slf4j.LoggerFactory.getLogger("radaraddon").warn(
                    "[RadarFly] ControlCraft test-flight lease bridge failed; normal ControlCraft forces remain enabled",
                    failure);
        }
    }

    /** Torque is N·m, not N: the per-mass runaway cap is for forces only (big ships lost all turning torque). */
    private Vector3dc scale(Vector3dc v, boolean torque) {
        if (v == null) return new Vector3d();
        double mag = v.length();
        double mass = 0.0;
        boolean lethal = false;
        try {
            PhysShipWrapper self = (PhysShipWrapper) (Object) this;
            mass = self.getMass();
            var tf = self.getTransform();
            var p = tf == null ? null : tf.getPositionInWorld();
            lethal = p != null && FarCoordEntityGuard.isLethalWorldPos(p.x(), p.y(), p.z());
        } catch (Throwable ignored) {
        }
        boolean runaway = lethal || ShipQosManager.isRunawayForce(mag, torque ? 0.0 : mass);
        boolean invalid = !Double.isFinite(v.x()) || !Double.isFinite(v.y()) || !Double.isFinite(v.z())
                || ShipQosManager.isForceMagnitudeInvalid(mag) || runaway;
        // #region agent log
        if (com.yourname.radaraddon.debug.SessionCrashProbe.ON && (invalid || mag >= 1.0e6)) {
            try {
                com.yourname.radaraddon.debug.SessionCrashProbe.emitThrottled(
                        "wrap-" + shipId() + (invalid ? "-inv" : "-big"), 8, 16, "B",
                        "MixinPhysShipWrapperForceScale.scale", invalid ? "zeroed" : "pass",
                        "{\"id\":" + shipId() + ",\"mag\":" + mag + ",\"invalid\":" + invalid
                                + ",\"runaway\":" + runaway + ",\"lethal\":" + lethal
                                + ",\"mass\":" + mass + ",\"cap\":" + ShipQosManager.RUNAWAY_FORCE_MAG + "}");
            } catch (Throwable ignored) {
            }
        }
        // #endregion
        if (invalid) {
            return new Vector3d();
        }
        long id = shipId();
        // An explicit /radar_fly lease temporarily owns this hull's drive. Covers anchors, jets, props, flaps and
        // spatial controllers using this wrapper; expiration/off immediately restores their original force path.
        // Kinematic constraints and setStatic/setPoseVel do not use this path and are never rewritten here.
        if (radar$hasTestFlightLease(id)) return new Vector3d();
        // 控制学推力同样唤醒自动冻船，避免「推进器转、船不动」。
        // 这里在 VS 物理线程：ensureAwakeForControl 只排队，服务端 tick 再真正解冻/清 static
        if (id > 0 && v.lengthSquared() > 1.0) {
            ShipQosManager.ensureAwakeForControl(id);
        }
        if (ShipQosManager.shouldBlockForces(id)) return new Vector3d();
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
