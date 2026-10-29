package com.yourname.radaraddon.mixin.cbc;

import java.lang.reflect.Method;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.munitions.autocannon.flak.FlakExplosion;
import rbasamoyai.createbigcannons.remix.CustomExplosion;

/** 只替换客户端 spawnParticles；服务端爆炸/破坏/冲量完全保留。 */
@Mixin(value = FlakExplosion.class, remap = false)
public abstract class MixinFlakImpactVisual extends CustomExplosion.Impl {
    // CBC declares level on Impl, not on FlakExplosion. A shadow on the leaf
    // target fails Mixin preprocessing; use the real inherited field instead.
    protected MixinFlakImpactVisual(Level level, net.minecraft.world.entity.Entity source,
            net.minecraft.world.damagesource.DamageSource damageSource,
            net.minecraft.world.level.ExplosionDamageCalculator calculator,
            double x, double y, double z, float size, boolean fire,
            Level.ExplosionInteraction interaction) {
        super(level, source, damageSource, calculator, x, y, z, size, fire, interaction);
    }
    @Unique private static Method radar$visual;
    @Unique private static boolean radar$looked, radar$warned;

    @Inject(method = "spawnParticles", at = @At("HEAD"), cancellable = true, remap = false)
    private void radar$flak(CallbackInfo ci) {
        if (!level.isClientSide) return;
        try {
            if (!radar$looked) {
                radar$looked = true;
                Object mod = net.minecraftforge.fml.ModList.get().getModContainerById("radaraddon").orElseThrow().getMod();
                radar$visual = Class.forName("com.yourname.radaraddon.client.StrafeImpactFx", true, mod.getClass().getClassLoader())
                        .getMethod("flak", Level.class, Object.class);
            }
            if (radar$visual != null && Boolean.TRUE.equals(radar$visual.invoke(null, level, this))) ci.cancel();
        } catch (ReflectiveOperationException | RuntimeException ex) {
            if (!radar$warned) {
                radar$warned = true;
                org.slf4j.LoggerFactory.getLogger("radaraddon").warn("[StrafeFX] 榴弹显示桥接失败，保留CBC原显示", ex);
            }
        }
    }
}
