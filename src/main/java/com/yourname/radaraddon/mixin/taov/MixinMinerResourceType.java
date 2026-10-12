package com.yourname.radaraddon.mixin.taov;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Method;

@Mixin(targets = "com.verr1.taov.foundation.data.islands.buildings.MinerResourceType", remap = false)
public abstract class MixinMinerResourceType {

	@Unique
	private static boolean radar$resolved;
	@Unique
	private static Method radar$consume;

	@Inject(method = "getMine", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
	private void radar$vaultKey(CallbackInfoReturnable<String> cir) {
		try {
			if (!radar$resolved) {
				radar$resolved = true;
				radar$consume = radar$hook().getMethod("consumeVaultKeyObj", String.class);
			}
			if (radar$consume == null) return;
			Object key = radar$consume.invoke(null, cir.getReturnValue());
			if (key instanceof String s && !s.isBlank()) {
				cir.setReturnValue(s);
			}
		} catch (Throwable ignored) {}
	}

	@Unique
	private static Class<?> radar$hook() throws Exception {
		ClassLoader cl = null;
		try {
			Object inst = net.minecraftforge.fml.ModList.get()
					.getModContainerById("radaraddon")
					.map(net.minecraftforge.fml.ModContainer::getMod)
					.orElse(null);
			if (inst != null) cl = inst.getClass().getClassLoader();
		} catch (Throwable ignored) {}
		if (cl == null) cl = Thread.currentThread().getContextClassLoader();
		return Class.forName("com.yourname.radaraddon.island.IslandMineHook", true, cl);
	}
}
