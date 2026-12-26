package com.yourname.radaraddon.mixin.cbc;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;

import java.lang.reflect.Method;

/**
 * CBC / 机炮弹可打中飞行导弹航弹：放宽 canHitEntity，命中后按当量累伤并空中引爆。
 * <p>
 * CBC {@code canHitEntity} 会直接拒绝 {@code Projectile}，1.20.1 运行时是 {@code m_5603_}。
 * 织进 CBC 后禁止硬引用 radaraddon（CNF），走 ClassLoader 反射。
 * <p>
 * 不要在 {@code tick} 里调 {@code tryCbcSweep}：CBC 刚 {@code setPosRaw} 完再
 * {@code Level.getEntities} 会被 VS 把弹体拖进船坞。线段兜底走 LevelTick END。
 */
@Mixin(value = AbstractCannonProjectile.class, remap = false)
public abstract class MixinAbstractCannonProjectileMunition {

    @Unique
    private static boolean radar$resolved;
    @Unique
    private static java.util.function.BiPredicate<Entity,Entity> radar$s50Permit;
    @Unique
    private static Method radar$canBeStruck;
    @Unique
    private static Method radar$applyHits;
    @Unique
    private static Method radar$isBig;
    @Unique
    private static Method radar$sameLauncher;
    @Unique
    private static Float radar$autoHits;
    @Unique
    private static Float radar$bigHits;

    @Inject(method = "m_5603_", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void radaraddon$canHitMunitionSrg(Entity other, CallbackInfoReturnable<Boolean> cir) {
        radaraddon$canHitMunition(other, cir);
    }

    @Inject(method = "canHitEntity", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void radaraddon$canHitMunitionMoj(Entity other, CallbackInfoReturnable<Boolean> cir) {
        radaraddon$canHitMunition(other, cir);
    }

    @Inject(method = "onHitEntity", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void radaraddon$hitMunition(Entity entity, ProjectileContext ctx, CallbackInfoReturnable<Boolean> cir) {
        Entity projectile=(Entity)(Object)this;
        if (entity instanceof net.minecraft.world.entity.LivingEntity && projectile.getTags().contains("radar_s50_auto")) {
            radar$resolve();
            // Reject before native knockback or damage. Leave block hits and ordinary shells alone.
            if (radar$s50Permit==null || !radar$s50Permit.test(projectile,entity)) cir.setReturnValue(false);
            return;
        }
        try {
            radar$resolve();
            if (radar$canBeStruck == null || !Boolean.TRUE.equals(radar$canBeStruck.invoke(null, entity))) {
                return;
            }
            Entity self = (Entity) (Object) this;
            if (radar$sameLauncher != null && Boolean.TRUE.equals(radar$sameLauncher.invoke(null, self, entity))) {
                return;
            }
            float dmg = radar$autoHits != null ? radar$autoHits : 4.0f;
            if (radar$isBig != null && Boolean.TRUE.equals(radar$isBig.invoke(null, self)) && radar$bigHits != null) {
                dmg = radar$bigHits;
            }
            if (radar$applyHits != null) {
                radar$applyHits.invoke(null, entity, dmg, true, self);
            }
            cir.setReturnValue(true);
        } catch (Throwable ignored) {
        }
    }

    @Unique
    private void radaraddon$canHitMunition(Entity other, CallbackInfoReturnable<Boolean> cir) {
        try {
            radar$resolve();
            if (radar$canBeStruck != null && Boolean.TRUE.equals(radar$canBeStruck.invoke(null, other))) {
                // a shell never strikes a munition from its own launcher (MunitionAirburst.sameLauncher, user 10-25)
                boolean own = radar$sameLauncher != null && Boolean.TRUE.equals(radar$sameLauncher.invoke(null, (Entity) (Object) this, other));
                cir.setReturnValue(!own);
            }
        } catch (Throwable ignored) {
        }
    }

    @Unique
    @SuppressWarnings("unchecked")
    private static void radar$resolve() {
        if (radar$resolved) {
            return;
        }
        radar$resolved = true;
        ClassLoader cl = radar$cl();
        try {
            Object permit=Class.forName("com.yourname.radaraddon.limb.StalkerShot",true,cl)
                    .getField("MAY_HIT").get(null);
            radar$s50Permit=(java.util.function.BiPredicate<Entity,Entity>)permit;
        } catch (ReflectiveOperationException | LinkageError ex) {
            com.mojang.logging.LogUtils.getLogger().error("[S50] CBC target check unavailable",ex);
        }
        try {
            Class<?> burst = Class.forName("com.yourname.radaraddon.combat.MunitionAirburst", true, cl);
            radar$canBeStruck = burst.getMethod("canBeStruck", Entity.class);
            radar$applyHits = burst.getMethod("applyHits", Entity.class, float.class, boolean.class, Entity.class);
            radar$sameLauncher = burst.getMethod("sameLauncher", Entity.class, Entity.class);
        } catch (Throwable ignored) {
        }
        try {
            Class<?> hits = Class.forName("com.yourname.radaraddon.magazine.MagazineCbcProjectileHits", true, cl);
            radar$isBig = hits.getMethod("isBigCannonProjectile", Entity.class);
        } catch (Throwable ignored) {
        }
        try {
            Class<?> cfg = Class.forName("com.yourname.radaraddon.combat.CombatRangeConfig", true, cl);
            Object auto = cfg.getField("AIRBURST_AUTO_HITS").get(null);
            Object big = cfg.getField("AIRBURST_BIG_HITS").get(null);
            if (auto instanceof Number n) {
                radar$autoHits = n.floatValue();
            }
            if (big instanceof Number n) {
                radar$bigHits = n.floatValue();
            }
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
