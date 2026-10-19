package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.vs.IPhysObject;
import com.verr1.taov.foundation.vs.attachments.AIAirForceInducer;
import com.verr1.taov.foundation.vs.contexts.LogicalAir;
import org.joml.Quaterniondc;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;

import java.lang.reflect.Method;

/**
 * TAOV AI 飞控 {@code wm()} 按前向速度把偏航上限打成 0，直升机零速就不能原地转。
 * 有 AI 直升机在飞时取消这条飞机包线。织进 taov 后禁止硬引用 radaraddon。
 */
@Mixin(value = AIAirForceInducer.class, remap = false)
public abstract class MixinAIAirHoverYaw {

    @Unique
    private static boolean radar$resolved;
    @Unique
    private static Method radar$any;
    @Unique
    private static Method radar$note;
    @Unique
    private static Method radar$emit;
    @Unique
    private static Method radar$emitThrottled;
    @Unique
    private static boolean radar$probeOn;

    @Redirect(
            method = "aiAirControlLinear",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/verr1/taov/foundation/vs/attachments/AIAirForceInducer;wm(Lorg/joml/Vector3dc;Lorg/joml/Vector3dc;Lorg/joml/Quaterniondc;Lcom/verr1/taov/foundation/ai/context/air/IAirParamsContext;)D"
            ),
            remap = false,
            require = 0
    )
    private static double radar$heliHoverOmega(Vector3dc vel, Vector3dc omega, Quaterniondc s2w,
                                               IAirParamsContext params) {
        double orig = AIAirForceInducer.wm(vel, omega, s2w, params);
        double used = orig;
        try {
            radar$resolve();
            if (radar$any != null && Boolean.TRUE.equals(radar$any.invoke(null))) {
                double pitch = params.maxPitchOmega();
                double yaw = params.maxYawOmega();
                used = Math.hypot(pitch, yaw);
            }
            if (radar$note != null) {
                radar$note.invoke(null, orig, used);
            }
        } catch (Throwable ignored) {
        }
        return used;
    }

    // #region agent log
    @Inject(method = "aiAirCrash", at = @At("HEAD"), remap = false, require = 0)
    private static void radar$enterCrash(IPhysObject obj, LogicalAir air, CallbackInfo ci) {
        radar$resolve();
        if (!radar$probeOn) return;
        radar$snapshot("A", "AIAirForceInducer.aiAirCrash", "enter-crash", obj, 4, 8);
    }

    @Inject(method = "aiAirControlLinear", at = @At("HEAD"), remap = false, require = 0)
    private static void radar$enterControl(IPhysObject obj, LogicalAir air, CallbackInfo ci) {
        // 探针关时（发布默认）每个控制拍不做质量/速度判断，也不拼 JSON、不反射调用。
        radar$resolve();
        if (!radar$probeOn) return;
        if (radar$looksBroken(obj)) {
            radar$snapshot("A", "AIAirForceInducer.aiAirControlLinear", "enter-control", obj, 6, 20);
        }
    }

    // #endregion

    @Unique
    private static boolean radar$looksBroken(IPhysObject obj) {
        if (obj == null) {
            return false;
        }
        try {
            if (obj.getMass() < 12000.0) {
                return true;
            }
            Vector3dc vel = obj.getVelocity();
            if (vel != null && vel.lengthSquared() > 6400.0) {
                return true;
            }
            ShipTransform tf = obj.getTransform();
            Vector3dc p = tf == null ? null : tf.getPositionInWorld();
            return p != null && (Math.abs(p.x()) > 8000.0 || Math.abs(p.y()) > 2000.0 || Math.abs(p.z()) > 8000.0
                    || !Double.isFinite(p.x()) || !Double.isFinite(p.y()) || !Double.isFinite(p.z()));
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Unique
    private static void radar$snapshot(String hyp, String loc, String msg, IPhysObject obj, int keep, int every) {
        try {
            long id = obj == null ? 0L : obj.getId();
            double mass = obj == null ? 0.0 : obj.getMass();
            Vector3dc vel = obj == null ? null : obj.getVelocity();
            ShipTransform tf = obj == null ? null : obj.getTransform();
            Vector3dc p = tf == null ? null : tf.getPositionInWorld();
            radar$probeThrottled("snap-" + msg + "-" + id, keep, every, hyp, loc, msg,
                    "{\"id\":" + id + ",\"mass\":" + mass
                            + ",\"x\":" + (p == null ? 0 : p.x())
                            + ",\"y\":" + (p == null ? 0 : p.y())
                            + ",\"z\":" + (p == null ? 0 : p.z())
                            + ",\"vx\":" + (vel == null ? 0 : vel.x())
                            + ",\"vy\":" + (vel == null ? 0 : vel.y())
                            + ",\"vz\":" + (vel == null ? 0 : vel.z()) + "}");
        } catch (Throwable ignored) {
        }
    }

    @Unique
    private static void radar$probeThrottled(String key, int keep, int every, String hyp, String loc, String msg, String data) {
        try {
            radar$resolve();
            if (radar$emitThrottled != null) {
                radar$emitThrottled.invoke(null, key, keep, every, hyp, loc, msg, data);
            }
        } catch (Throwable ignored) {
        }
    }

    @Unique
    private static void radar$resolve() {
        if (radar$resolved) {
            return;
        }
        radar$resolved = true;
        try {
            Class<?> clz = Class.forName("com.yourname.radaraddon.ship.HeliAirHover", true, radar$cl());
            radar$any = clz.getMethod("anyLive");
            radar$note = clz.getMethod("noteOmega", double.class, double.class);
        } catch (Throwable ignored) {
        }
        try {
            Class<?> probe = Class.forName("com.yourname.radaraddon.debug.SessionCrashProbe", true, radar$cl());
            radar$emit = probe.getMethod("emit", String.class, String.class, String.class, String.class);
            radar$emitThrottled = probe.getMethod("emitThrottled", String.class, int.class, int.class,
                    String.class, String.class, String.class, String.class);
            radar$probeOn = probe.getField("ON").getBoolean(null);
        } catch (Throwable ignored) {
        }
    }

    @Unique
    private static ClassLoader radar$cl() {
        try {
            Object inst = net.minecraftforge.fml.ModList.get()
                    .getModContainerById("radaraddon")
                    .map(net.minecraftforge.fml.ModContainer::getMod)
                    .orElse(null);
            if (inst != null) {
                return inst.getClass().getClassLoader();
            }
        } catch (Throwable ignored) {
        }
        return Thread.currentThread().getContextClassLoader();
    }
}
