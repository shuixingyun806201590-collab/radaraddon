package com.yourname.radaraddon.mixin.cbc;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.MagazineBlockEntity;
import com.yourname.radaraddon.magazine.MagazineDiagLog;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;

/**
 * 在机炮计算穿甲时拦截：弹药库只吃 HP，不进 CBC partial 破块。
 */
@Mixin(value = AbstractAutocannonProjectile.class, remap = false)
public abstract class MixinAbstractAutocannonProjectile {

    @Inject(method = "calculateBlockPenetration", at = @At("HEAD"), remap = false)
    private void radaraddon$ourFxEnter(
            ProjectileContext projectileContext,
            BlockState state,
            BlockHitResult blockHitResult,
            CallbackInfoReturnable<AbstractCannonProjectile.ImpactResult> cir
    ) {
        com.yourname.radaraddon.munitions.WeaponFxGate.enterOurFx((AbstractAutocannonProjectile) (Object) this);
    }

    @Inject(method = "calculateBlockPenetration", at = @At("RETURN"), remap = false)
    private void radaraddon$ourFxLeave(
            ProjectileContext projectileContext,
            BlockState state,
            BlockHitResult blockHitResult,
            CallbackInfoReturnable<AbstractCannonProjectile.ImpactResult> cir
    ) {
        com.yourname.radaraddon.munitions.WeaponFxGate.leaveOurFx((AbstractAutocannonProjectile) (Object) this);
    }

    @Inject(method = "calculateBlockPenetration", at = @At("HEAD"), cancellable = true, remap = false)
    private void radaraddon$magazineHit(
            ProjectileContext projectileContext,
            BlockState state,
            BlockHitResult blockHitResult,
            CallbackInfoReturnable<AbstractCannonProjectile.ImpactResult> cir
    ) {
        if (state == null || blockHitResult == null) return;
        AbstractAutocannonProjectile self = (AbstractAutocannonProjectile) (Object) this;
        if (!self.level().isClientSide && radar$consumePanel(state, self.level(), blockHitResult.getBlockPos())) {
            com.yourname.radaraddon.munitions.WeaponFxGate.leaveOurFx(self);
            cir.setReturnValue(new AbstractCannonProjectile.ImpactResult(
                    AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP, true));
            return;
        }
        // 战役节点部件：按弹速扣血、记功，弹停下；不进 CBC partial 破块（攒满会抹掉部件方块，整件秒杀且没人记功）。
        if (!self.level().isClientSide && radar$campaignKinetic(self, blockHitResult.getBlockPos(), false)) {
            com.yourname.radaraddon.munitions.WeaponFxGate.leaveOurFx(self); // cancelling here skips the RETURN hook
            cir.setReturnValue(new AbstractCannonProjectile.ImpactResult(
                    AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP, true));
            return;
        }
        // TR-4 履带格：机炮穿甲弹扣履带耐久、照常穿过去（方块不拆）；榴弹 / 机枪 / 防空弹不伤履带、停下
        int track = self.level().isClientSide ? 0 : radar$trackHit(self, blockHitResult.getBlockPos(), blockHitResult.getLocation());
        if (track != 0) {
            com.yourname.radaraddon.munitions.WeaponFxGate.leaveOurFx(self); // cancelling here skips the RETURN hook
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
            cir.setReturnValue(new AbstractCannonProjectile.ImpactResult(
                    AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP, false));
            return;
        }

        double speed = self.getDeltaMovement().length();
        int dmg = Math.max(4, (int) Math.ceil(speed * 3.0));
        if (level instanceof ServerLevel sl) {
            MagazineDiagLog.event(sl, "HURT",
                    "cbc_auto prep dmg=" + dmg
                            + " speed=" + String.format("%.2f", speed)
                            + " hit=" + pos);
        }
        c.applyDamage(dmg, "cbc_auto@" + pos);

        cir.setReturnValue(new AbstractCannonProjectile.ImpactResult(
                AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP, false));
    }

    /** TR-4 履带命中（反射找 TrackArmorBridge.cbc，CBC 侧不硬引 radaraddon）：0 不是履带 / 1 穿甲穿过 / 2 不伤、停下。 */
    @Unique
    private static volatile java.lang.reflect.Method radar$trackHitM;
    @Unique
    private static volatile boolean radar$trackLooked;

    @Unique
    private static int radar$trackHit(net.minecraft.world.entity.Entity self, BlockPos pos, net.minecraft.world.phys.Vec3 at) {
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
                        .getMethod("cbc", net.minecraft.world.entity.Entity.class, BlockPos.class, net.minecraft.world.phys.Vec3.class, boolean.class);
            } catch (Throwable ignored) {}
            radar$trackHitM = m;
            radar$trackLooked = true;
        }
        java.lang.reflect.Method m = radar$trackHitM;
        if (m == null) return 0;
        try {
            Object r = m.invoke(null, self, pos, at, false);
            return r instanceof Integer i ? i : 0;
        } catch (Throwable ignored) {
            return 0;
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
