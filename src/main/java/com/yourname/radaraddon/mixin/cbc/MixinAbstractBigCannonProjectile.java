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
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;

import java.lang.reflect.Method;

/**
 * CBC 大口径火炮命中弹药库：只扣 HP，不按穿甲直接抹块。
 * <p>
 * 机炮已有 {@link MixinAbstractAutocannonProjectile}；大炮弹走本类，
 * 且 HE 的 {@code ShellExplosion} 不触发 Forge {@code ExplosionEvent.Detonate}。
 */
@Mixin(value = AbstractBigCannonProjectile.class, remap = false)
public abstract class MixinAbstractBigCannonProjectile {

    private static Method DETONATE_POS;

    @Inject(method = "calculateBlockPenetration", at = @At("HEAD"), remap = false)
    private void radaraddon$ourFxEnter(
            ProjectileContext projectileContext,
            BlockState state,
            BlockHitResult blockHitResult,
            CallbackInfoReturnable<AbstractCannonProjectile.ImpactResult> cir
    ) {
        com.yourname.radaraddon.munitions.WeaponFxGate.enterOurFx((AbstractBigCannonProjectile) (Object) this);
    }

    @Inject(method = "calculateBlockPenetration", at = @At("RETURN"), remap = false)
    private void radaraddon$ourFxLeave(
            ProjectileContext projectileContext,
            BlockState state,
            BlockHitResult blockHitResult,
            CallbackInfoReturnable<AbstractCannonProjectile.ImpactResult> cir
    ) {
        com.yourname.radaraddon.munitions.WeaponFxGate.leaveOurFx((AbstractBigCannonProjectile) (Object) this);
    }

    @Inject(method = "calculateBlockPenetration", at = @At("HEAD"), cancellable = true, remap = false)
    private void radaraddon$magazineHit(
            ProjectileContext projectileContext,
            BlockState state,
            BlockHitResult blockHitResult,
            CallbackInfoReturnable<AbstractCannonProjectile.ImpactResult> cir
    ) {
        AbstractBigCannonProjectile self = (AbstractBigCannonProjectile) (Object) this;
        com.yourname.radaraddon.munitions.WeaponFxGate.enterOurFx(self);
        if (state == null || blockHitResult == null) return;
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
        // 大炮弹比机炮重：基础更高，随速度放大
        int dmg = Math.max(40, (int) Math.ceil(speed * 8.0));
        if (level instanceof ServerLevel sl) {
            MagazineDiagLog.event(sl, "HURT",
                    "cbc_big prep dmg=" + dmg
                            + " speed=" + String.format("%.2f", speed)
                            + " hit=" + pos
                            + " ent=" + self.getClass().getSimpleName());
        }
        c.applyDamage(dmg, "cbc_big@" + pos + " " + self.getClass().getSimpleName());

        // 取消穿透会跳过 Fuzed.onImpact；对爆破弹补一次 detonate（爆炸钩子再扣血）
        if (isExplosiveShell(self)) {
            tryDetonateAt(self, blockHitResult.getLocation());
        }

        cir.setReturnValue(new AbstractCannonProjectile.ImpactResult(
                AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP, false));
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
        try {
            if (DETONATE_POS == null) {
                Class<?> c = self.getClass();
                while (c != null && c != Object.class) {
                    for (Method m : c.getDeclaredMethods()) {
                        if (!m.getName().equals("detonate") || m.getParameterCount() != 1) continue;
                        if (Position.class.isAssignableFrom(m.getParameterTypes()[0])) {
                            m.setAccessible(true);
                            DETONATE_POS = m;
                            break;
                        }
                    }
                    if (DETONATE_POS != null) break;
                    c = c.getSuperclass();
                }
            }
            if (DETONATE_POS != null) {
                DETONATE_POS.invoke(self, hit);
            }
        } catch (Throwable t) {
            MagazineDiagLog.anomaly("CBC", "big shell detonate failed: " + t.getMessage());
        }
    }
}
