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
 * 只对正在脉冲的那艘直升机取消这条飞机包线（按当前控制拍的船号，HEAD 记下）；其他飞机不变。
 * 织进 taov 后禁止硬引用 radaraddon。
 */
@Mixin(value = AIAirForceInducer.class, remap = false)
public abstract class MixinAIAirHoverYaw {

    @Unique
    private static boolean radar$resolved;
    @Unique
    private static Method radar$allowsId;
    /** 当前物理线程正在算的船号（aiAirControlLinear HEAD 写，wm 重定向读）。 */
    @Unique
    private static final ThreadLocal<long[]> radar$ship = new ThreadLocal<>();
    @Unique
    private static Method radar$note;
    @Unique
    private static Method radar$skipped;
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
            if (radar$allowsId != null && Boolean.TRUE.equals(radar$allowsId.invoke(null, radar$current()))) {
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

    /** TAOV 整步不施力（excessive force / torque 两行 warn）：按船计数（TaovStepWatch）。 */
    @Inject(method = "aiAirControlLinear", at = @At(value = "INVOKE", target = "Lorg/slf4j/Logger;warn(Ljava/lang/String;)V"),
            remap = false, require = 0)
    private static void radar$stepDropped(IPhysObject obj, LogicalAir air, CallbackInfo ci) {
        try {
            radar$resolve();
            if (radar$skipped != null) {
                radar$skipped.invoke(null, radar$current());
            }
        } catch (Throwable ignored) {
        }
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
        long[] slot = radar$ship.get();
        if (slot == null) {
            slot = new long[1];
            radar$ship.set(slot);
        }
        slot[0] = radar$idOf(obj);
        // 探针关时（发布默认）每个控制拍不做质量/速度判断，也不拼 JSON、不反射调用。
        radar$resolve();
        if (!radar$probeOn) return;
        if (radar$looksBroken(obj)) {
            radar$snapshot("A", "AIAirForceInducer.aiAirControlLinear", "enter-control", obj, 6, 20);
        }
    }

    // #endregion

    @Unique
    private static long radar$current() {
        long[] slot = radar$ship.get();
        return slot == null ? 0L : slot[0];
    }

    @Unique
    private static long radar$idOf(IPhysObject obj) {
        try {
            return obj == null ? 0L : obj.getId();
        } catch (Throwable ignored) {
            return 0L;
        }
    }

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
            radar$allowsId = clz.getMethod("allowsId", long.class);
            radar$note = clz.getMethod("noteOmega", double.class, double.class);
        } catch (Throwable ignored) {
        }
        try {
            radar$skipped = Class.forName("com.yourname.radaraddon.ship.TaovStepWatch", true, radar$cl()).getMethod("skipped", long.class);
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
