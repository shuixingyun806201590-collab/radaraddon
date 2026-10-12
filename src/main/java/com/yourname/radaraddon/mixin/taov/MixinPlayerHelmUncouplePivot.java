package com.yourname.radaraddon.mixin.taov;

import com.verr1.controlcraft.foundation.vsapi.PhysShipWrapper;
import com.verr1.taov.foundation.vs.attachments.PlayerHelmForceInducer;
import com.verr1.taov.foundation.vs.contexts.LogicalPlayerHelm;
import com.verr1.taov.util.TaovMinecraftUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.lang.reflect.Method;

/**
 * TAOV 原版：舵效 = pivot × min(1, |fwdVel|/coupleRatio)，零航速几乎不能转。
 * 仅当本舰放了悬停转向器时才取消速度耦合。
 * 织进 taov 后禁止硬引用 radaraddon（CNF），走 ModList ClassLoader 反射。
 */
@Mixin(value = PlayerHelmForceInducer.class, remap = false)
public abstract class MixinPlayerHelmUncouplePivot {

    @Unique
    private static boolean radar$resolved;
    @Unique
    private static Method radar$allows;

    @Redirect(
            method = "playerHelmControl",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/verr1/taov/util/TaovMinecraftUtils;computeCoupled(DDD)D"
            ),
            remap = false,
            require = 0
    )
    private static double radar$uncouplePivot(double fwd, double pvt, double coupledRatio,
                                              PhysShipWrapper ship, LogicalPlayerHelm context) {
        try {
            radar$resolve();
            if (radar$allows != null && Boolean.TRUE.equals(radar$allows.invoke(null, ship))) {
                return pvt;
            }
        } catch (Throwable ignored) {
        }
        return TaovMinecraftUtils.computeCoupled(fwd, pvt, coupledRatio);
    }

    @Unique
    private static void radar$resolve() {
        if (radar$resolved) return;
        radar$resolved = true;
        try {
            radar$allows = Class.forName("com.yourname.radaraddon.ship.HoverYawPresence", true, radar$cl())
                    .getMethod("allows", Object.class);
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
