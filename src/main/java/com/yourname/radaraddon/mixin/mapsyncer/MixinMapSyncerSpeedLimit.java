package com.yourname.radaraddon.mixin.mapsyncer;

import java.lang.reflect.Method;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.mapsyncer.platform.impl.ForgeLegacyPlatform", remap = false)
public abstract class MixinMapSyncerSpeedLimit {

	@Inject(method = "getSyncSpeedLimitKBps", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
	private void radaraddon$clampKbps(CallbackInfoReturnable<Integer> cir) {
		Integer boxed = cir.getReturnValue();
		int v = boxed == null ? 0 : boxed.intValue();
		Integer clamped = radaraddon$clamp("clampSendKBps", v);
		if (clamped != null) {
			cir.setReturnValue(clamped);
		} else if (v <= 0) {
			cir.setReturnValue(128);
		}
	}

	@Inject(method = "getMaxSyncPacketSize", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
	private void radaraddon$clampPkt(CallbackInfoReturnable<Integer> cir) {
		Integer boxed = cir.getReturnValue();
		int v = boxed == null ? 0 : boxed.intValue();
		Integer clamped = radaraddon$clamp("clampPacketBytes", v);
		if (clamped != null) {
			cir.setReturnValue(clamped);
		}
	}

	@Unique
	private static Integer radaraddon$clamp(String method, int v) {
		try {
			Method m = Class.forName("com.yourname.radaraddon.mapsyncer.MapSyncerBandwidth", true, radaraddon$cl())
					.getMethod(method, int.class);
			Object r = m.invoke(null, v);
			if (r instanceof Number n) {
				return n.intValue();
			}
		} catch (Throwable ignored) {
		}
		return null;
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
