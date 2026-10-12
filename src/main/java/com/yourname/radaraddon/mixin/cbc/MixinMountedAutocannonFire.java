package com.yourname.radaraddon.mixin.cbc;

import java.lang.reflect.Method;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;

/**
 * 织进 CBC 后禁止硬引用 radaraddon（CNF）。叠炮惩罚走 ClassLoader 反射。
 */
@Mixin(value = MountedAutocannonContraption.class, remap = false)
public abstract class MixinMountedAutocannonFire {

	@Unique
	private static boolean radar$resolved;
	@Unique
	private static Method radar$push;
	@Unique
	private static Method radar$pop;
	@Unique
	private static Method radar$spread;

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
					target = "Lrbasamoyai/createbigcannons/munitions/autocannon/AbstractAutocannonProjectile;m_6686_(DDDFF)V",
					remap = false
			),
			remap = false,
			require = 0
	)
	private void radaraddon$stackSpread(
			AbstractAutocannonProjectile proj,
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
	}

	@Unique
	private static void radar$resolve() {
		if (radar$resolved) {
			return;
		}
		radar$resolved = true;
		try {
			Class<?> pen = Class.forName("com.yourname.radaraddon.cannon.CannonStackPenalty", true, radar$cl());
			radar$push = pen.getMethod("pushPoce", PitchOrientedContraptionEntity.class);
			radar$pop = pen.getMethod("popPoce");
			radar$spread = pen.getMethod("extraSpreadFromPoce", PitchOrientedContraptionEntity.class);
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
