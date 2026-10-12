package com.yourname.radaraddon.mixin.taov;

import com.verr1.controlcraft.foundation.vsapi.PhysShipWrapper;
import com.verr1.taov.foundation.vs.attachments.PlayerHelmForceInducer;
import com.verr1.taov.foundation.vs.contexts.LogicalPlayerHelm;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.lang.reflect.Method;

/**
 * 有驾驶台陀螺目标时：把 TAOV 战舰舵的 rot_stab 目标 up 换成我们的目标，
 * 仍走 TAOV 原推力/偏航/阻尼，避免与总线力矩对打。
 * <p>
 * shipId 用反射读取，避免编译期依赖 VS {@code Ship} 接口。
 * TAOV 0.7.17 把 {@code target_up} 从 {@code Vector3dc} 改成 {@code Vector3d}，
 * {@code angle} 变成 invokevirtual；两套 Redirect 都 {@code require = 0}，避免进世界 FATAL。
 * 织进 taov 后禁止硬引用 radaraddon（CNF），走 ModList ClassLoader 反射。
 */
@Mixin(value = PlayerHelmForceInducer.class, remap = false)
public abstract class MixinPlayerHelmGyroTarget {

    @Unique
    private static boolean radar$resolved;
    @Unique
    private static Method radar$peek;

    @Redirect(
            method = "playerHelmControl",
            at = @At(
                    value = "INVOKE",
                    target = "Lorg/joml/Vector3dc;cross(Lorg/joml/Vector3dc;Lorg/joml/Vector3d;)Lorg/joml/Vector3d;"
            ),
            remap = false,
            require = 0
    )
    private static Vector3d radar$crossWithGyroTarget(Vector3dc upWc, Vector3dc targetUpWc, Vector3d dest,
                                                      PhysShipWrapper ship, LogicalPlayerHelm context) {
        return upWc.cross(resolveTargetUp(targetUpWc, ship), dest);
    }

    /** TAOV ≤0.7.2：target_up 是 Vector3dc，angle 走 invokeinterface。 */
    @Redirect(
            method = "playerHelmControl",
            at = @At(
                    value = "INVOKE",
                    target = "Lorg/joml/Vector3dc;angle(Lorg/joml/Vector3dc;)D"
            ),
            remap = false,
            require = 0
    )
    private static double radar$angleWithGyroTargetIfc(Vector3dc targetUpWc, Vector3dc upWc,
                                                       PhysShipWrapper ship, LogicalPlayerHelm context) {
        return resolveTargetUp(targetUpWc, ship).angle(upWc);
    }

    /**
     * TAOV 0.7.17：target_up 改成 Vector3d，angle 走 invokevirtual。
     * 仍按 Vector3dc.angle 注入会 0/1 FATAL，进世界时 VS 反序列化舵附件即崩。
     */
    @Redirect(
            method = "playerHelmControl",
            at = @At(
                    value = "INVOKE",
                    target = "Lorg/joml/Vector3d;angle(Lorg/joml/Vector3dc;)D"
            ),
            remap = false,
            require = 0
    )
    private static double radar$angleWithGyroTargetV3d(Vector3d targetUpWc, Vector3dc upWc,
                                                       PhysShipWrapper ship, LogicalPlayerHelm context) {
        return resolveTargetUp(targetUpWc, ship).angle(upWc);
    }

    private static Vector3dc resolveTargetUp(Vector3dc original, PhysShipWrapper ship) {
        if (ship == null || original == null) return original;
        try {
            long shipId = ((Number) ship.getClass().getMethod("getId").invoke(ship)).longValue();
            radar$resolve();
            if (radar$peek == null) return original;
            Object g = radar$peek.invoke(null, shipId);
            if (g == null) return original;
            Object active = g.getClass().getMethod("active").invoke(g);
            if (!(active instanceof Boolean b) || !b) return original;
            double x = ((Number) g.getClass().getMethod("x").invoke(g)).doubleValue();
            double y = ((Number) g.getClass().getMethod("y").invoke(g)).doubleValue();
            double z = ((Number) g.getClass().getMethod("z").invoke(g)).doubleValue();
            return new Vector3d(x, y, z);
        } catch (Throwable t) {
            return original;
        }
    }

    @Unique
    private static void radar$resolve() {
        if (radar$resolved) return;
        radar$resolved = true;
        try {
            radar$peek = Class.forName("com.yourname.radaraddon.ship.AirshipForceBus", true, radar$cl())
                    .getMethod("peekGyroTarget", long.class);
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
