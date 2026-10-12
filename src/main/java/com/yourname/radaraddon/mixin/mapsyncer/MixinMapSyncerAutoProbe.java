package com.yourname.radaraddon.mixin.mapsyncer;

import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1.0.3 进服 2 秒无条件 {@code sync all}，弱网进不去。默认取消；带宽文件开了才放行。
 * 织进 mapsyncer 禁止硬引用 radaraddon。
 */
@Pseudo
@Mixin(targets = "com.mapsyncer.client.SyncResumeHelper", remap = false)
public abstract class MixinMapSyncerAutoProbe {

	@Inject(method = "sendAutoProbe", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private static void radaraddon$gateProbe(Minecraft mc, CallbackInfo ci) {
		if (!radaraddon$autoJoin()) {
			ci.cancel();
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
