package com.yourname.radaraddon.mixin.mapsyncer;

import java.lang.reflect.Method;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 原逻辑按「每秒包数 × 包长」一次灌 1MB，限速形同虚设。改成一次最多一个包。
 */
@Pseudo
@Mixin(targets = "com.mapsyncer.server.ServerSyncHandlerLogic", remap = false)
public abstract class MixinMapSyncerBatchSize {

	@Inject(method = "getBatchThreshold", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
	private static void radaraddon$onePacket(CallbackInfoReturnable<Integer> cir) {
		Integer boxed = cir.getReturnValue();
		int v = boxed == null ? 0 : boxed.intValue();
		Integer pkt = radaraddon$clamp(v);
		if (pkt != null) {
			cir.setReturnValue(pkt);
		} else if (v > 65536) {
			cir.setReturnValue(65536);
		}
	}

	@Inject(method = "getMaxPacketSize", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
	private static void radaraddon$pkt(CallbackInfoReturnable<Integer> cir) {
		Integer boxed = cir.getReturnValue();
		int v = boxed == null ? 0 : boxed.intValue();
		Integer pkt = radaraddon$clamp(v);
		if (pkt != null) {
			cir.setReturnValue(pkt);
		}
	}

	@Unique
	private static Integer radaraddon$clamp(int v) {
		try {
			Method m = Class.forName("com.yourname.radaraddon.mapsyncer.MapSyncerBandwidth", true, radaraddon$cl())
					.getMethod("clampPacketBytes", int.class);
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
