package com.yourname.radaraddon.mixin.cbc;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.MagazineBlockEntity;
import com.yourname.radaraddon.magazine.MagazineDiagLog;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Position;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.FuzedBigCannonProjectile;

import java.lang.reflect.Method;

/**
 * CBC 大口径火炮命中弹药库：只扣 HP，不按穿甲直接抹块。
 * <p>
 * 机炮已有 {@link MixinAbstractAutocannonProjectile}；大炮弹走本类，
 * 且 HE 的 {@code ShellExplosion} 不触发 Forge {@code ExplosionEvent.Detonate}。
 */
@Mixin(value = AbstractBigCannonProjectile.class, remap = false)
public abstract class MixinAbstractBigCannonProjectile {

    /** {@code FuzedBigCannonProjectile#detonate(Position)}：公共基类上解析一次，按虚调用分派到各子类。 */
    private static volatile Method DETONATE_POS;
    private static volatile boolean DETONATE_LOOKED;

    /**
     * 唯一的 HEAD：先置本发弹的弱火门（置位、不计数），弹药库分支取消前先复位；
     * 正常走完由 RETURN 复位。另一个织入在 RETURN 取消时，下一发进 HEAD 会重新置位。
     */
    @Inject(method = "calculateBlockPenetration", at = @At("HEAD"), cancellable = true, remap = false)
    private void radaraddon$magazineHit(
            ProjectileContext projectileContext,
            BlockState state,
            BlockHitResult blockHitResult,
            CallbackInfoReturnable<AbstractCannonProjectile.ImpactResult> cir
    ) {
        AbstractBigCannonProjectile self = (AbstractBigCannonProjectile) (Object) this;
        com.yourname.radaraddon.munitions.WeaponFxGate.beginBigShellContact(self);
        if (state == null || blockHitResult == null) return;
        // TC-2 rule 1: our shell passes its own launch ship (and that ship's airframe group) untouched, like a track cell.
        if (!self.level().isClientSide && radar$ownHullPass(self, blockHitResult.getBlockPos())) {
            com.yourname.radaraddon.munitions.WeaponFxGate.endBigShellContact();
            cir.setReturnValue(new AbstractCannonProjectile.ImpactResult(
                    AbstractCannonProjectile.ImpactResult.KinematicOutcome.PENETRATE, false));
            return;
        }
        if (!self.level().isClientSide && radar$consumePanel(state, self.level(), blockHitResult.getBlockPos())) {
            com.yourname.radaraddon.munitions.WeaponFxGate.endBigShellContact();
            cir.setReturnValue(new AbstractCannonProjectile.ImpactResult(
                    AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP, true));
            return;
        }
        // 战役节点部件：按弹速扣部件血、记功；炮弹停在部件上，不让 CBC 直接抹掉部件方块（那样整件秒杀且没人记功）。
        if (!self.level().isClientSide && radar$campaignKinetic(self, blockHitResult.getBlockPos(), true)) {
            try {
                if (isExplosiveShell(self)) tryDetonateAt(self, blockHitResult.getLocation());
            } finally {
                com.yourname.radaraddon.munitions.WeaponFxGate.endBigShellContact();
            }
            cir.setReturnValue(new AbstractCannonProjectile.ImpactResult(
                    AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP, true));
            return;
        }
        // TR-4 履带格：穿甲弹扣履带耐久、照常穿过去（方块不拆）；别的弹不伤履带、停下（高爆照常起爆，爆炸另有履带保护）
        int track = self.level().isClientSide ? 0 : radar$trackHit(self, blockHitResult.getBlockPos(), blockHitResult.getLocation(), true);
        if (track != 0) {
            try {
                if (track == 2 && isExplosiveShell(self)) tryDetonateAt(self, blockHitResult.getLocation());
            } finally {
                com.yourname.radaraddon.munitions.WeaponFxGate.endBigShellContact();
            }
            cir.setReturnValue(new AbstractCannonProjectile.ImpactResult(track == 1
                    ? AbstractCannonProjectile.ImpactResult.KinematicOutcome.PENETRATE
                    : AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP, track != 1));
            return;
        }
        if (!state.is(RadarAddonMod.AMMO_MAGAZINE.get())) return;

        Level level = self.level();
        if (level == null || level.isClientSide) return;

        BlockPos pos = blockHitResult.getBlockPos();
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof MagazineBlockEntity mag)) return;
        MagazineBlockEntity c = mag.getController();
        if (c == null || c.isDetonated()) {
            com.yourname.radaraddon.munitions.WeaponFxGate.endBigShellContact();
            cir.setReturnValue(new AbstractCannonProjectile.ImpactResult(
                    AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP, false));
            return;
        }

        double speed = self.getDeltaMovement().length();
        // 大炮弹比机炮重：基础更高，随速度放大
        int dmg = Math.max(40, (int) Math.ceil(speed * 8.0));
        if (level instanceof ServerLevel sl) {
            MagazineDiagLog.event(sl, "HURT",
                    "cbc_big prep dmg=" + dmg
                            + " speed=" + String.format("%.2f", speed)
                            + " hit=" + pos
                            + " ent=" + self.getClass().getSimpleName());
        }
        try {
            c.applyDamage(dmg, "cbc_big@" + pos + " " + self.getClass().getSimpleName());

            // 取消穿透会跳过 Fuzed.onImpact；对爆破弹补一次 detonate（爆炸钩子再扣血）
            if (isExplosiveShell(self)) {
                tryDetonateAt(self, blockHitResult.getLocation());
            }
        } finally {
            com.yourname.radaraddon.munitions.WeaponFxGate.endBigShellContact();
        }

        cir.setReturnValue(new AbstractCannonProjectile.ImpactResult(
                AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP, false));
    }

    @Inject(method = "calculateBlockPenetration", at = @At("RETURN"), remap = false)
    private void radaraddon$ourFxLeave(
            ProjectileContext projectileContext,
            BlockState state,
            BlockHitResult blockHitResult,
            CallbackInfoReturnable<AbstractCannonProjectile.ImpactResult> cir
    ) {
        com.yourname.radaraddon.munitions.WeaponFxGate.endBigShellContact();
    }

    private static boolean isExplosiveShell(AbstractBigCannonProjectile self) {
        String n = self.getClass().getName().toLowerCase();
		return n.contains("he_shell")
				|| n.contains("navalhe")
				|| n.contains("navalheshell")
				|| n.contains("shrapnel")
                || n.contains("fluid_shell")
                || n.contains("smoke_shell")
                || n.contains("drop_mortar_shell");
    }

    private static void tryDetonateAt(AbstractBigCannonProjectile self, Vec3 hit) {
        if (!(self instanceof FuzedBigCannonProjectile)) return;
        try {
            Method m = detonateMethod();
            if (m != null) {
                m.invoke(self, hit);
            }
        } catch (Throwable t) {
            MagazineDiagLog.anomaly("CBC", "big shell detonate failed: " + t);
        }
    }

    /** 只认 CBC 公共基类声明的那个抽象方法；子类/其它类第一次先到也不会把缓存钉在自己类上。 */
    private static Method detonateMethod() {
        if (!DETONATE_LOOKED) {
            Method m = null;
            try {
                m = FuzedBigCannonProjectile.class.getDeclaredMethod("detonate", Position.class);
                m.setAccessible(true);
            } catch (Throwable t) {
                m = null;
            }
            DETONATE_POS = m;
            DETONATE_LOOKED = true;
        }
        return DETONATE_POS;
    }

    /** TR-4 履带命中（反射找 TrackArmorBridge.cbc，CBC 侧不硬引 radaraddon）：0 不是履带 / 1 穿甲穿过 / 2 不伤、停下。 */
    @Unique
    private static volatile java.lang.reflect.Method radar$trackHitM;
    @Unique
    private static volatile boolean radar$trackLooked;

    @Unique
    private static int radar$trackHit(net.minecraft.world.entity.Entity self, BlockPos pos, Vec3 at, boolean big) {
        if (!radar$trackLooked) {
            java.lang.reflect.Method m = null;
            try {
                ClassLoader cl = Thread.currentThread().getContextClassLoader();
                try {
                    Object inst = net.minecraftforge.fml.ModList.get().getModContainerById("radaraddon")
                            .map(net.minecraftforge.fml.ModContainer::getMod).orElse(null);
                    if (inst != null) cl = inst.getClass().getClassLoader();
                } catch (Throwable ignored) {}
                m = Class.forName("com.yourname.radaraddon.vehicle.wheel.TrackArmorBridge", true, cl)
                        .getMethod("cbc", net.minecraft.world.entity.Entity.class, BlockPos.class, Vec3.class, boolean.class);
            } catch (Throwable ignored) {}
            radar$trackHitM = m;
            radar$trackLooked = true;
        }
        java.lang.reflect.Method m = radar$trackHitM;
        if (m == null) return 0;
        try {
            Object r = m.invoke(null, self, pos, at, big);
            return r instanceof Integer i ? i : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    @Unique
    private static volatile java.lang.reflect.Method radar$ownPassM;
    @Unique
    private static volatile boolean radar$ownPassLooked;

    /** TC-2 own-hull pass (reflection: OwnShipCbcBridge.transparent); any failure = old behaviour. */
    @Unique
    private static boolean radar$ownHullPass(net.minecraft.world.entity.Entity self, BlockPos pos) {
        if (!radar$ownPassLooked) {
            java.lang.reflect.Method m = null;
            try {
                ClassLoader cl = Thread.currentThread().getContextClassLoader();
                try {
                    Object inst = net.minecraftforge.fml.ModList.get().getModContainerById("radaraddon")
                            .map(net.minecraftforge.fml.ModContainer::getMod).orElse(null);
                    if (inst != null) cl = inst.getClass().getClassLoader();
                } catch (Throwable ignored) {}
                m = Class.forName("com.yourname.radaraddon.munitions.OwnShipCbcBridge", true, cl)
                        .getMethod("transparent", net.minecraft.world.entity.Entity.class, BlockPos.class);
            } catch (Throwable ignored) {}
            radar$ownPassM = m;
            radar$ownPassLooked = true;
        }
        java.lang.reflect.Method m = radar$ownPassM;
        if (m == null) return false;
        try {
            return Boolean.TRUE.equals(m.invoke(null, self, pos));
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 战役部件命中（反射，CBC 侧不硬引 radaraddon）：返回 true = 已扣部件血，炮弹应停下。 */
    @Unique
    private static volatile java.lang.reflect.Method radar$campaignHit;
    @Unique
    private static volatile boolean radar$campaignLooked;

    @Unique
    private static boolean radar$campaignKinetic(net.minecraft.world.entity.Entity self, BlockPos pos, boolean big) {
        if (!radar$campaignLooked) {
            java.lang.reflect.Method m = null;
            try {
                ClassLoader cl = Thread.currentThread().getContextClassLoader();
                try {
                    Object inst = net.minecraftforge.fml.ModList.get().getModContainerById("radaraddon")
                            .map(net.minecraftforge.fml.ModContainer::getMod).orElse(null);
                    if (inst != null) cl = inst.getClass().getClassLoader();
                } catch (Throwable ignored) {}
                m = Class.forName("com.yourname.radaraddon.campaign.CampaignCbcHits", true, cl)
                        .getMethod("kinetic", net.minecraft.world.entity.Entity.class, BlockPos.class, boolean.class);
            } catch (Throwable ignored) {}
            radar$campaignHit = m;
            radar$campaignLooked = true;
        }
        java.lang.reflect.Method m = radar$campaignHit;
        if (m == null) return false;
        try {
            return Boolean.TRUE.equals(m.invoke(null, self, pos, big));
        } catch (Throwable ignored) {
            return false;
        }
    }

    @org.spongepowered.asm.mixin.Unique
    private static boolean radar$consumePanel(BlockState state, net.minecraft.world.level.Level level, BlockPos pos) {
        Class<?> type = state.getBlock().getClass();
        if (!type.getName().equals("com.yourname.radaraddon.bread.block.SingleUsePanel")) return false;
        try {
            return Boolean.TRUE.equals(type.getMethod("consume", net.minecraft.world.level.Level.class, BlockPos.class)
                    .invoke(null, level, pos));
        } catch (ReflectiveOperationException ex) {
            com.mojang.logging.LogUtils.getLogger().warn("Panel callback failed at {}", pos, ex);
            return false;
        }
    }
}
