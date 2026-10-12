package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.blocks.ai_manager.AIManagerBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Method;

/**
 * CAI 飞机：禁止 expireDistance=550 过远 OUT_OF_RANGE 收回池。
 * 织进 taov 禁止硬引用 radaraddon，走 ClassLoader 反射。
 */
@Mixin(value = AIManagerBlockEntity.class, remap = false)
public abstract class MixinAIManagerFarKeep {

	@Unique
	private static boolean radarFar$resolved;
	@Unique
	private static Method radarFar$keep;

	@Inject(method = "hasPlayersAround", at = @At("HEAD"), cancellable = true, remap = false)
	private void radar$airAlwaysHasPlayers(CallbackInfoReturnable<Boolean> cir) {
		if (radarFar$keep()) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "evaluateDiscardCondition", at = @At("RETURN"), remap = false)
	private void radar$airResetNoPlayer(CallbackInfo ci) {
		if (!radarFar$keep()) return;
		try {
			var f = this.getClass().getDeclaredField("noPlayerCounts");
			f.setAccessible(true);
			f.setInt(this, 0);
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private boolean radarFar$keep() {
		try {
			radarFar$bind();
			if (radarFar$keep == null) return false;
			Object r = radarFar$keep.invoke(null, this);
			return r instanceof Boolean b && b;
		} catch (Throwable ignored) {
			return false;
		}
	}

	@Unique
	private static void radarFar$bind() {
		if (radarFar$resolved) return;
		radarFar$resolved = true;
		try {
			Class<?> clz = Class.forName("com.yourname.radaraddon.ai.AiFarKeep", true, radarFar$cl());
			radarFar$keep = clz.getMethod("keepFromManager", Object.class);
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static ClassLoader radarFar$cl() {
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
