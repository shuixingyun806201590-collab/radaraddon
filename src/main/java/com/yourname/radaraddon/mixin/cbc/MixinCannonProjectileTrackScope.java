package com.yourname.radaraddon.mixin.cbc;

import java.lang.reflect.Method;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;

/**
 * TR-5 R1 所有 CBC 弹丸（含 CBCMS 等自己重写穿甲的子类）tick 期间标记"弹丸在动方块"，履带格的 setBlock 由
 * {@code MixinTrackShellGuard} 拦。反射找 TrackShellScope（CBC 侧不硬引 radaraddon）。
 */
@Mixin(value = AbstractCannonProjectile.class, remap = false)
public abstract class MixinCannonProjectileTrackScope {
    @Unique
    private static volatile Method radar$enter, radar$exit;
    @Unique
    private static volatile boolean radar$looked;

    @Inject(method = {"tick", "m_8119_"}, at = @At("HEAD"), remap = false, require = 0)
    private void radaraddon$trackScopeEnter(CallbackInfo ci) {
        radar$call(true, (Entity) (Object) this);
    }

    @Inject(method = {"tick", "m_8119_"}, at = @At("RETURN"), remap = false, require = 0)
    private void radaraddon$trackScopeExit(CallbackInfo ci) {
        radar$call(false, null);
    }

    @Unique
    private static void radar$call(boolean enter, Entity self) {
        if (!radar$looked) {
            Method a = null, b = null;
            try {
                ClassLoader cl = Thread.currentThread().getContextClassLoader();
                try {
                    Object inst = net.minecraftforge.fml.ModList.get().getModContainerById("radaraddon")
                            .map(net.minecraftforge.fml.ModContainer::getMod).orElse(null);
                    if (inst != null) cl = inst.getClass().getClassLoader();
                } catch (Throwable ignored) {}
                Class<?> c = Class.forName("com.yourname.radaraddon.vehicle.wheel.TrackShellScope", true, cl);
                a = c.getMethod("enter", Entity.class);
                b = c.getMethod("exit");
            } catch (Throwable ignored) {}
            radar$enter = a;
            radar$exit = b;
            radar$looked = true;
        }
        try {
            if (enter) {
                if (radar$enter != null) radar$enter.invoke(null, self);
            } else if (radar$exit != null) {
                radar$exit.invoke(null);
            }
        } catch (Throwable ignored) {}
    }
}
