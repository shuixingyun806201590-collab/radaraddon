package com.yourname.radaraddon.mixin.cbc;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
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
 * 织进 CBC 后禁止硬引用 radaraddon（CNF）。叠炮/巨炮走 ClassLoader 反射。
 */
@Mixin(value = MountedBigCannonContraption.class, remap = false)
public abstract class MixinMountedBigCannonFire {

	@Unique
	private static boolean radar$resolved;
	@Unique
	private static Method radar$push;
	@Unique
	private static Method radar$pop;
	@Unique
	private static Method radar$spread;
	@Unique
	private static Method radar$naval;
	@Unique
	private static Method radar$fx;
	@Unique
	private static Integer radar$safeStress;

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
		try {
			radar$resolve();
			if (radar$spread != null) {
				Object v = radar$spread.invoke(null, poce);
				if (v instanceof Number n) {
					extra = n.floatValue();
				}
			}
		} catch (Throwable ignored) {
		}
		proj.shoot(x, y, z, vel, inacc + extra);
		try {
			if (radar$fx != null) {
				radar$fx.invoke(null, sl, poce, (MountedBigCannonContraption) (Object) this, proj);
			}
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static void radar$resolve() {
		if (radar$resolved) {
			return;
		}
		radar$resolved = true;
		ClassLoader cl = radar$cl();
		try {
			Class<?> pen = Class.forName("com.yourname.radaraddon.cannon.CannonStackPenalty", true, cl);
			radar$push = pen.getMethod("pushPoce", PitchOrientedContraptionEntity.class);
			radar$pop = pen.getMethod("popPoce");
			radar$spread = pen.getMethod("extraSpreadFromPoce", PitchOrientedContraptionEntity.class);
		} catch (Throwable ignored) {
		}
		try {
			// 只有整门炮身全是巨炮方块才给巨炮安全药量；混装（CBC 钢管 + 巨炮闩）保持 CBC 原值。
			radar$naval = Class.forName("com.yourname.radaraddon.cannon.naval.NavalCannonIds", true, cl)
					.getMethod("isAllNavalCannon", MountedBigCannonContraption.class);
		} catch (Throwable ignored) {
		}
		try {
			Field f = Class.forName("com.yourname.radaraddon.cannon.naval.NavalCannonStrength", true, cl)
					.getField("MAX_SAFE_STRESS");
			Object v = f.get(null);
			if (v instanceof Number n) {
				radar$safeStress = n.intValue();
			}
		} catch (Throwable ignored) {
		}
		try {
			radar$fx = Class.forName("com.yourname.radaraddon.cannon.naval.NavalCannonFireFx", true, cl)
					.getMethod("onProjectileShot", ServerLevel.class, PitchOrientedContraptionEntity.class,
							MountedBigCannonContraption.class, Entity.class);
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
