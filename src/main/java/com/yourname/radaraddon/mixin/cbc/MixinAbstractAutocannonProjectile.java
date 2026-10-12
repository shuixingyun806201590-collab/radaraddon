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
        if (!state.is(RadarAddonMod.AMMO_MAGAZINE.get())) return;

        AbstractAutocannonProjectile self = (AbstractAutocannonProjectile) (Object) this;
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
}
