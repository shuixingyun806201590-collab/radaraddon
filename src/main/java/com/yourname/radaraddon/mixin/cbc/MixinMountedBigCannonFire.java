package com.yourname.radaraddon.mixin.cbc;

import java.lang.reflect.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;

/**
 * 织进 CBC 后禁止硬引用 radaraddon（CNF）。叠炮/巨炮只反射 {@code NavalCbcBridge} 一个类；
 * 解析失败（模组还没构造完等）5 秒后重试，期间按 CBC 原逻辑。
 */
@Mixin(value = MountedBigCannonContraption.class, remap = false)
public abstract class MixinMountedBigCannonFire {

	@Unique
	private static volatile boolean radar$resolved;
	@Unique
	private static volatile long radar$retryAt;
	@Unique
	private static volatile Method radar$push;

	@Unique
	private static volatile Method radar$giantMount;

	// Restrict the long-barrel exception to the exact AI mount during its native shot.
	@Redirect(method = "fireShot", at = @At(value = "INVOKE",
			target = "Lrbasamoyai/createbigcannons/munitions/big_cannon/AbstractBigCannonProjectile;canSquib()Z",
			remap = false), remap = false, require = 0)
	private boolean radaraddon$giantBarrel(AbstractBigCannonProjectile projectile, ServerLevel level,
											PitchOrientedContraptionEntity mount) {
		if (!projectile.canSquib()) return false;
		try {
			Method method = radar$giantMount;
			if (method == null) {
				Class<?> bridge = Class.forName("com.yourname.radaraddon.ai.ground.gun.GroundGunLaunch", true, radar$cl());
				radar$giantMount = method = bridge.getMethod("giantMount", PitchOrientedContraptionEntity.class);
			}
			return !Boolean.TRUE.equals(method.invoke(null, mount));
		} catch (ReflectiveOperationException | LinkageError unavailable) {
			return true;
		}
	}
	@Unique
	private static volatile Method radar$pop;
	@Unique
	private static volatile Method radar$spread;
	@Unique
	private static volatile Method radar$naval;
	@Unique
	private static volatile Method radar$muzzle;
	@Unique
	private static volatile Method radar$fx;
	@Unique
	private static volatile Integer radar$safeStress;
	@Unique
	private static volatile Method radar$hulls;

	/** NG-P0/N4：CBC 只收炮轴上的一条线；成功组装后把巨炮截面占位补进 contraption（随俯仰/回转）。 */
	@Inject(method = "assemble", at = @At("RETURN"), remap = false, require = 0)
	private void radaraddon$navalHulls(Level level, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
		if (!Boolean.TRUE.equals(cir.getReturnValue())) {
			return;
		}
		try {
			radar$resolve();
			if (radar$hulls != null) {
				radar$hulls.invoke(null, (MountedBigCannonContraption) (Object) this, level, pos);
			}
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "getMaxSafeCharges", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radaraddon$navalSafeCharges(CallbackInfoReturnable<Integer> cir) {
		try {
			radar$resolve();
			if (radar$naval == null || radar$safeStress == null) {
				return;
			}
			MountedBigCannonContraption self = (MountedBigCannonContraption) (Object) this;
			if (Boolean.TRUE.equals(radar$naval.invoke(null, self))) {
				cir.setReturnValue(radar$safeStress);
			}
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "fireShot", at = @At("HEAD"), remap = false, require = 0)
	private void radaraddon$pushPoce(ServerLevel sl, PitchOrientedContraptionEntity poce, CallbackInfo ci) {
		try {
			radar$resolve();
			if (radar$push != null) {
				radar$push.invoke(null, poce);
			}
		} catch (Throwable ignored) {
		}
	}

	@Inject(method = "fireShot", at = @At("RETURN"), remap = false, require = 0)
	private void radaraddon$popPoce(ServerLevel sl, PitchOrientedContraptionEntity poce, CallbackInfo ci) {
		try {
			radar$resolve();
			if (radar$pop != null) {
				radar$pop.invoke(null);
			}
		} catch (Throwable ignored) {
		}
	}

	@Redirect(
			method = "fireShot",
			at = @At(
					value = "INVOKE",
					target = "Lrbasamoyai/createbigcannons/munitions/big_cannon/AbstractBigCannonProjectile;m_6686_(DDDFF)V",
					remap = false
			),
			remap = false,
			require = 0
	)
	private void radaraddon$stackSpread(
			AbstractBigCannonProjectile proj,
			double x,
			double y,
			double z,
			float vel,
			float inacc,
			ServerLevel sl,
			PitchOrientedContraptionEntity poce
	) {
		float extra = 0.0f;
		float muzzle = vel;
		try {
			radar$resolve();
			if (radar$spread != null) {
				Object v = radar$spread.invoke(null, poce);
				if (v instanceof Number n) {
					extra = n.floatValue();
				}
			}
			if (radar$muzzle != null) {
				Object v = radar$muzzle.invoke(null, proj, vel);
				if (v instanceof Number n && Float.isFinite(n.floatValue()) && n.floatValue() > 0.0f) {
					muzzle = n.floatValue();
				}
			}
		} catch (Throwable ignored) {
		}
		proj.shoot(x, y, z, muzzle, inacc + extra);
		try {
			if (radar$fx != null) {
				radar$fx.invoke(null, sl, poce, (MountedBigCannonContraption) (Object) this, proj, vel);
			}
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static void radar$resolve() {
		if (radar$resolved) {
			return;
		}
		long now = System.nanoTime();
		if (now < radar$retryAt) {
			return;
		}
		radar$retryAt = now + 5_000_000_000L;
		try {
			Class<?> bridge = Class.forName("com.yourname.radaraddon.cannon.naval.NavalCbcBridge", true, radar$cl());
			radar$push = bridge.getMethod("pushPoce", PitchOrientedContraptionEntity.class);
			radar$pop = bridge.getMethod("popPoce");
			radar$spread = bridge.getMethod("extraSpreadFromPoce", PitchOrientedContraptionEntity.class);
			// 只有整门炮身全是巨炮方块才给巨炮安全药量；混装（CBC 钢管 + 巨炮闩）保持 CBC 原值。
			radar$naval = bridge.getMethod("isAllNavalCannon", MountedBigCannonContraption.class);
			Object v = bridge.getMethod("maxSafeStress").invoke(null);
			radar$safeStress = v instanceof Number n ? n.intValue() : null;
			radar$muzzle = bridge.getMethod("muzzleVelocity", Entity.class, float.class);
			radar$fx = bridge.getMethod("onProjectileShot", ServerLevel.class, PitchOrientedContraptionEntity.class,
					MountedBigCannonContraption.class, Entity.class, float.class);
			radar$hulls = bridge.getMethod("addHulls", MountedBigCannonContraption.class, Level.class, BlockPos.class);
			radar$resolved = radar$safeStress != null;
		} catch (Throwable ignored) {
			radar$resolved = false;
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
