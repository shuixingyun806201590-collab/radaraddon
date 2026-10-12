package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.experimental_naval.weapon.big_cannon.ExperimentalBigCannonControllerBlockEntity;
import com.verr1.taov.util.VariableTicker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Method;

/**
 * 实验海军主炮：毒气中 AI 船瞄准大幅跑偏（与 {@code AIBigCannon} 同一套偏移）。
 * 织进 taov 后禁止硬引用 radaraddon（CNF），走 ModList ClassLoader 反射。
 */
@Mixin(value = ExperimentalBigCannonControllerBlockEntity.class, remap = false)
public abstract class MixinExperimentalBigCannonGasAim {

	@Unique
	private static boolean radar$resolved;
	@Unique
	private static Method radar$perturb;

	@Inject(method = "scheduleAim", at = @At("RETURN"), remap = false, require = 0)
	private void radar$gasAim(VariableTicker.TickCallback callback, CallbackInfo ci) {
		long id = -1L;
		try {
			Object raw = this.getClass().getMethod("getShipOrGroundID").invoke(this);
			if (raw instanceof Number n) {
				id = n.longValue();
			}
		} catch (Throwable ignored) {
		}
		try {
			radar$resolve();
			if (radar$perturb != null) {
				radar$perturb.invoke(null, this, id);
			}
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static void radar$resolve() {
		if (radar$resolved) return;
		radar$resolved = true;
		try {
			radar$perturb = Class.forName("com.yourname.radaraddon.munitions.AiGasBlind", true, radar$cl())
					.getMethod("perturbCannonAim", Object.class, long.class);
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
