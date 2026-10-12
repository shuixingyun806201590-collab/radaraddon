package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.unstable.data.schematic.AIServerSchematics;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Method;

/**
 * CAI 加载示意图后注入 jar 内置蓝图。织进 taov 禁止硬引用 radaraddon。
 */
@Mixin(value = AIServerSchematics.class, remap = false)
public abstract class MixinAIServerSchematics {

	@Unique
	private static boolean radarBundled$resolved;
	@Unique
	private static Method radarBundled$inject;

	@Inject(method = "loadSchematics", at = @At("RETURN"), remap = false, require = 0)
	private void radaraddon$injectBundled(MinecraftServer server, CallbackInfo ci) {
		try {
			radarBundled$bind();
			if (radarBundled$inject != null) {
				radarBundled$inject.invoke(null, this);
			}
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static void radarBundled$bind() {
		if (radarBundled$resolved) {
			return;
		}
		radarBundled$resolved = true;
		try {
			Class<?> clz = Class.forName("com.yourname.radaraddon.deadlystrike.DsBundledAiSchematics",
					true, radarBundled$cl());
			radarBundled$inject = clz.getMethod("inject", Object.class);
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static ClassLoader radarBundled$cl() {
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
