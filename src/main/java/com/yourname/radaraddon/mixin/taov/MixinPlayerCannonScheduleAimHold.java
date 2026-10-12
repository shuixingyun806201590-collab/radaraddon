package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.blocks.cannon_control.player_cannon_control.PlayerCannonControllerBlockEntity;
import com.verr1.taov.util.VariableTicker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Method;

/**
 * 炮镜认领期间：不从玩家视线更新 targetYaw/Pitch，整链其它炮自然停住。
 * 织进 taov 后禁止硬引用 radaraddon（CNF），全部走 ModList ClassLoader 反射。
 */
@Mixin(value = PlayerCannonControllerBlockEntity.class, remap = false)
public abstract class MixinPlayerCannonScheduleAimHold {

    @Unique
    private static boolean radar$resolved;
    @Unique
    private static Method radar$naval;
    @Unique
    private static Method radar$tele;
    @Unique
    private static Method radar$fcr;
    @Unique
    private static Method radar$scope;

    @Inject(method = "scheduleAim", at = @At("HEAD"), cancellable = true, remap = false)
    private void radar$skipOrReplaceAim(VariableTicker.TickCallback callback, CallbackInfo ci) {
        PlayerCannonControllerBlockEntity self = (PlayerCannonControllerBlockEntity) (Object) this;
        radar$resolve();
        if (radar$call(radar$naval, self, callback)) {
            ci.cancel();
            return;
        }
        if (radar$call(radar$tele, self, callback)) {
            ci.cancel();
            return;
        }
        if (radar$call(radar$fcr, self, callback)) {
            ci.cancel();
            return;
        }
        if (radar$skipScope(self)) {
            callback.setCooldownTicks(2);
            ci.cancel();
        }
    }

    @Unique
    private static void radar$resolve() {
        if (radar$resolved) return;
        radar$resolved = true;
        try {
            ClassLoader cl = radar$addonLoader();
            Class<?> naval = Class.forName("com.yourname.radaraddon.navalfc.NavalFcSlewBridge", true, cl);
            radar$naval = naval.getMethod("tryApplyScheduleAim", Object.class, Object.class);
            Class<?> tele = Class.forName("com.yourname.radaraddon.cannon.BatteryTelescopeBridge", true, cl);
            radar$tele = tele.getMethod("tryApplyScheduleAim", Object.class, Object.class);
            Class<?> fcr = Class.forName("com.yourname.radaraddon.cannon.FcrAaSlewBridge", true, cl);
            radar$fcr = fcr.getMethod("tryApplyScheduleAim", Object.class, Object.class);
            Class<?> scope = Class.forName("com.yourname.radaraddon.cannon.ScopeTaovBridge", true, cl);
            radar$scope = scope.getMethod("shouldSkipScheduleAim", Object.class);
        } catch (Throwable ignored) {
        }
    }

    @Unique
    private static ClassLoader radar$addonLoader() {
        ClassLoader cl = null;
        try {
            Object inst = net.minecraftforge.fml.ModList.get()
                    .getModContainerById("radaraddon")
                    .map(net.minecraftforge.fml.ModContainer::getMod)
                    .orElse(null);
            if (inst != null) cl = inst.getClass().getClassLoader();
        } catch (Throwable ignored) {
        }
        return cl != null ? cl : Thread.currentThread().getContextClassLoader();
    }

    @Unique
    private static boolean radar$call(Method m, Object self, Object callback) {
        if (m == null) return false;
        try {
            Object r = m.invoke(null, self, callback);
            return r instanceof Boolean b && b;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Unique
    private static boolean radar$skipScope(Object self) {
        if (radar$scope == null) return false;
        try {
            Object r = radar$scope.invoke(null, self);
            return r instanceof Boolean b && b;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
