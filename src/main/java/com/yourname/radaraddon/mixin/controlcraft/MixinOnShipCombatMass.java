package com.yourname.radaraddon.mixin.controlcraft;

import com.verr1.controlcraft.content.blocks.OnShipBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Method;

/**
 * TAOV AI 血条/坠机看 {@code mass()}（飞机 {@code AiPlaneBase.tickHealth} 是 VS 质量比，
 * 不是 {@code AIManagerBlockEntity} 的 Redirect）。织进 ControlCraft 后禁止硬引用 radaraddon。
 */
@Mixin(value = OnShipBlockEntity.class, remap = false)
public abstract class MixinOnShipCombatMass {

	@Shadow
	public abstract long getShipOrGroundID();

	@Unique
	private static boolean radar$resolved;
	@Unique
	private static Method radar$hasDebit;
	@Unique
	private static Method radar$effectiveMass;

	@Inject(method = "mass", at = @At("RETURN"), cancellable = true, remap = false)
	private void radar$overlayAiMass(CallbackInfoReturnable<Double> cir) {
		try {
			radar$resolve();
			if (radar$hasDebit == null || radar$effectiveMass == null) {
				return;
			}
			long id = this.getShipOrGroundID();
			if (id <= 0L) {
				return;
			}
			if (!Boolean.TRUE.equals(radar$hasDebit.invoke(null, id))) {
				return;
			}
			double vs = cir.getReturnValueD();
			Object raw = radar$effectiveMass.invoke(null, id, vs);
			if (raw instanceof Number n) {
				cir.setReturnValue(n.doubleValue());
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
			Class<?> mass = Class.forName("com.yourname.radaraddon.munitions.AiCombatMass", true, radar$cl());
			radar$hasDebit = mass.getMethod("hasDebit", long.class);
			radar$effectiveMass = mass.getMethod("effectiveMass", long.class, double.class);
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
