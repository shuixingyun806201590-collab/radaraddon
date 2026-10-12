package com.yourname.radaraddon.mixin.create;

import com.simibubi.create.content.kinetics.RotationPropagator;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Method;

/**
 * 拦住「同轴隔空传动」：Create 原版轴连接不看距离，船上会把不相连的动能并成一张网。
 * 织进 Create 后禁止硬引用 radaraddon（CNF），走 ModList ClassLoader 反射。
 */
@Mixin(value = RotationPropagator.class, remap = false)
public abstract class MixinRotationPropagatorNoWifi {

	@Unique
	private static Method radar$filter;

	@Inject(method = "getRotationSpeedModifier", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
	private static void radaraddon$blockAirShafts(KineticBlockEntity from, KineticBlockEntity to,
			CallbackInfoReturnable<Float> cir) {
		if (from == null || to == null) {
			return;
		}
		Float v = cir.getReturnValue();
		if (v == null || v.floatValue() == 0.0F) {
			return;
		}
		try {
			if (radar$filter == null) {
				radar$filter = Class.forName(
						"com.yourname.radaraddon.compat.create.CreateKineticMixinBridge",
						true, radar$cl())
						.getMethod("filterRotationSpeedModifier", Object.class, Object.class, float.class);
			}
			Object r = radar$filter.invoke(null, from, to, v.floatValue());
			if (r instanceof Float f && f.floatValue() == 0.0F) {
				cir.setReturnValue(0.0F);
			}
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
