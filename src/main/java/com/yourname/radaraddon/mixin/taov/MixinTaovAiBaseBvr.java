package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.blocks.TaovAIBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Method;

/**
 * 无 {@code bvr_air_brain} 的 AI 飞机走雷达 BVR。织进 taov 禁止硬引用 radaraddon。
 */
@Mixin(value = TaovAIBase.class, remap = false)
public abstract class MixinTaovAiBaseBvr {

	@Unique
	private static boolean radar$resolved;
	@Unique
	private static Method radar$tick;

	@Inject(method = "tickServer", at = @At("HEAD"), remap = false, require = 0)
	private void radar$ghostBvr(CallbackInfo ci) {
		try {
			radar$resolve();
			if (radar$tick != null) radar$tick.invoke(null, this);
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static void radar$resolve() {
		if (radar$resolved) return;
		radar$resolved = true;
		try {
			ClassLoader cl = radar$cl();
			Class<?> ghost = Class.forName("com.yourname.radaraddon.ai.BvrAirGhost", true, cl);
			radar$tick = ghost.getMethod("tickFromAiBase", Object.class);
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
