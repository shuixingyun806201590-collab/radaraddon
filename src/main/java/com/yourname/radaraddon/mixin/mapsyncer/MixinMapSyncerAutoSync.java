package com.yourname.radaraddon.mixin.mapsyncer;

import java.lang.reflect.Method;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.mapsyncer.client.AutoSyncManager", remap = false)
public abstract class MixinMapSyncerAutoSync {

	@Inject(method = "shouldAutoSync", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private static void radaraddon$gateAuto(long serverGenTime, int intervalMinutes, CallbackInfoReturnable<Boolean> cir) {
		if (!radaraddon$autoJoin()) {
			cir.setReturnValue(false);
		}
	}

	@Unique
	private static boolean radaraddon$autoJoin() {
		try {
			Method m = Class.forName("com.yourname.radaraddon.mapsyncer.MapSyncerBandwidth", true, radaraddon$cl())
					.getMethod("autoSyncOnJoin");
			return Boolean.TRUE.equals(m.invoke(null));
		} catch (Throwable t) {
			return false;
		}
	}

	@Unique
	private static ClassLoader radaraddon$cl() {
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
