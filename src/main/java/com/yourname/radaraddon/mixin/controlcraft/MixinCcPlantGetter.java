package com.yourname.radaraddon.mixin.controlcraft;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 把螺旋桨挂进控制学 Cimulink {@code PlantGetter}，端口与喷气相同。
 * 禁止硬引用 radaraddon 游戏类。
 */
@Pseudo
@Mixin(targets = "com.verr1.controlcraft.foundation.cimulink.game.PlantGetter", remap = false)
public abstract class MixinCcPlantGetter {

    @Inject(method = "get", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private static void radar$rotorPlant(ServerLevel level, BlockPos pos, CallbackInfoReturnable<?> cir) {
        if (cir.getReturnValue() != null) return;
        try {
            Object plant = Class.forName("com.yourname.radaraddon.compat.cc.HeliRotorCcBridge")
                    .getMethod("tryPlant", Object.class, Object.class)
                    .invoke(null, level, pos);
            if (plant != null) {
                @SuppressWarnings({"rawtypes", "unchecked"})
                CallbackInfoReturnable raw = cir;
                raw.setReturnValue(plant);
                return;
            }
            Object tel = Class.forName("com.yourname.radaraddon.compat.cc.OrdinanceTelCcBridge")
                    .getMethod("tryPlant", Object.class, Object.class)
                    .invoke(null, level, pos);
            if (tel != null) {
                @SuppressWarnings({"rawtypes", "unchecked"})
                CallbackInfoReturnable raw = cir;
                raw.setReturnValue(tel);
            }
        } catch (Throwable ignored) {
        }
    }
}
