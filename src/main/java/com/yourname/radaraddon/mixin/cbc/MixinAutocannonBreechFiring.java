package com.yourname.radaraddon.mixin.cbc;

import java.lang.reflect.Method;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.cannons.autocannon.breech.AbstractAutocannonBreechBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * 织进 CBC 后禁止硬引用 radaraddon（CNF）。叠炮装填走 ClassLoader 反射。
 */
@Mixin(value = AbstractAutocannonBreechBlockEntity.class, remap = false)
public abstract class MixinAutocannonBreechFiring {

	@Shadow
	private int firingCooldown;

	@Unique
	private static boolean radar$resolved;
	@Unique
	private static Method radar$peek;
	@Unique
	private static Method radar$scale;

	@Inject(method = "handleFiring", at = @At("RETURN"), remap = false, require = 0)
	private void radaraddon$stackFireCd(CallbackInfo ci) {
		if (this.firingCooldown <= 0) {
			return;
		}
		try {
			radar$resolve();
			if (radar$peek == null || radar$scale == null) {
				return;
			}
			Object poce = radar$peek.invoke(null);
			Object scaled = radar$scale.invoke(null, poce, this.firingCooldown);
			if (scaled instanceof Number n) {
				this.firingCooldown = n.intValue();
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
		try {
			Class<?> pen = Class.forName("com.yourname.radaraddon.cannon.CannonStackPenalty", true, radar$cl());
			radar$peek = pen.getMethod("peekPoce");
			radar$scale = pen.getMethod("scaleReloadFromPoce", PitchOrientedContraptionEntity.class, int.class);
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
