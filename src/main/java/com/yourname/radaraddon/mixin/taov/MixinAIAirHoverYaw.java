package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.vs.attachments.AIAirForceInducer;
import org.joml.Quaterniondc;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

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
