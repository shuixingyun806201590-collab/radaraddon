package com.yourname.radaraddon.mixin.cbc;

import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.CreateBigCannons;

/**
 * CBC {@link CreateBigCannons#handleCustomExplosion} 爆炸兼容钩子。
 * 当前 Forge 版会发 {@code ExplosionEvent.Detonate}；旧版未发事件时才按爆炸中心补扣。
 * <p>
 * 这里只处理本模组弹药库 HP、近炸打掉本模组导弹、战区禁拆方块；
 * 不改 CBC/CBCMS 炮弹自己的爆炸外观、粒子、音效。
 */
@Mixin(value = CreateBigCannons.class, remap = false)
public class MixinCreateBigCannonsHandleCustomExplosion {

    @Unique
    private static boolean radaraddon$hookWarned;

    @Inject(
            method = "handleCustomExplosion",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Explosion;explode()V",
                    shift = At.Shift.AFTER,
                    remap = false
            ),
            remap = false,
            require = 0
    )
    private static void radaraddon$protectCalculatedBlocksMojmap(Level level, Explosion explosion, CallbackInfo ci) {
        radaraddon$invoke("afterExplodeCalculated", level, explosion);
    }

    @Inject(
            method = "handleCustomExplosion",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Explosion;m_46061_()V",
                    shift = At.Shift.AFTER,
                    remap = false
            ),
            remap = false,
            require = 0
    )
    private static void radaraddon$protectCalculatedBlocksSrg(Level level, Explosion explosion, CallbackInfo ci) {
        radaraddon$invoke("afterExplodeCalculated", level, explosion);
    }

    @Inject(method = "handleCustomExplosion", at = @At("TAIL"), remap = false, require = 0)
    private static void radaraddon$magazineFromCbcExplosion(Level level, Explosion explosion, CallbackInfo ci) {
        radaraddon$invoke("afterHandled", level, explosion);
    }

    @Unique
    private static void radaraddon$invoke(String method, Level level, Explosion explosion) {
        try {
            Class<?> hooks = Class.forName("com.yourname.radaraddon.strike.CbcExplosionHooks", true,
                    radaraddon$classLoader());
            hooks.getMethod(method, Level.class, Explosion.class).invoke(null, level, explosion);
        } catch (Throwable t) {
            if (!radaraddon$hookWarned) {
                radaraddon$hookWarned = true;
                CreateBigCannons.LOGGER.warn("[radaraddon] CBC explosion compatibility hook failed", t);
            }
        }
    }

    @Unique
    private static ClassLoader radaraddon$classLoader() {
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
