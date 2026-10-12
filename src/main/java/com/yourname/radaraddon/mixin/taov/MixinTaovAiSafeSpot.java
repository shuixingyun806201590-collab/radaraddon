package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.foundation.data.TaovSafeSpotStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Method;

/**
 * TAOV AI spawn skip also consults our standalone deny-zone circles.
 * 织进 taov 后禁止硬引用 radaraddon（CNF），走 ModList ClassLoader 反射。
 */
@Mixin(targets = "com.verr1.taov.util.TaovAISpawningUtils", remap = false)
public abstract class MixinTaovAiSafeSpot {

	@Unique
	private static boolean radar$resolved;
	@Unique
	private static Method radar$protectedM;

	@Inject(method = "isInSafeSpot", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
	private static void radar$denyZone(ServerLevel level, BlockPos pos, TaovSafeSpotStorage storage, boolean ignoreSafeSpot,
			CallbackInfoReturnable<Boolean> cir) {
		if (ignoreSafeSpot) return;
		if (cir.getReturnValue() != null && cir.getReturnValue()) return;
		if (level == null || pos == null) return;
		try {
			radar$resolve();
			if (radar$protectedM == null) return;
			Object r = radar$protectedM.invoke(null, level, pos);
			if (Boolean.TRUE.equals(r)) {
				cir.setReturnValue(true);
			}
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static void radar$resolve() {
		if (radar$resolved) return;
		radar$resolved = true;
		try {
			radar$protectedM = Class.forName("com.yourname.radaraddon.harbor.AiDenyZoneStorage", true, radar$cl())
					.getMethod("isProtected", ServerLevel.class, BlockPos.class);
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
