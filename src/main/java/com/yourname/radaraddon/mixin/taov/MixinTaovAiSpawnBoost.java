package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.workers.ShipGenerator;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.lang.reflect.Method;

/**
 * TAOV 刷怪只加频，不降低。缩短 generationGap / 降低 playersPerAI。
 * 织进 taov 后禁止硬引用 radaraddon（CNF），走 ModList ClassLoader 反射。
 */
@Mixin(value = ShipGenerator.class, remap = false)
public abstract class MixinTaovAiSpawnBoost {

	@Unique
	private static Method radar$gapM;
	@Unique
	private static Method radar$playersM;

	@Redirect(method = "onServerTick",
			at = @At(value = "FIELD", opcode = Opcodes.GETSTATIC,
					target = "Lcom/verr1/taov/workers/ShipGenerator;generationGap:I"),
			remap = false, require = 0)
	private static int radaraddon$boostGap() {
		int base = ShipGenerator.generationGap;
		try {
			Object r = radar$gapMethod().invoke(null, base);
			if (r instanceof Integer i) return i;
		} catch (Throwable ignored) {
		}
		return base;
	}

	@Redirect(method = "onServerTick",
			at = @At(value = "FIELD", opcode = Opcodes.GETSTATIC,
					target = "Lcom/verr1/taov/workers/ShipGenerator;playersPerAI:I"),
			remap = false, require = 0)
	private static int radaraddon$morePlayers() {
		int base = ShipGenerator.playersPerAI;
		try {
			Object r = radar$playersMethod().invoke(null, base);
			if (r instanceof Integer i) return i;
		} catch (Throwable ignored) {
		}
		return base;
	}

	@Unique
	private static Method radar$gapMethod() throws Exception {
		if (radar$gapM == null) {
			radar$gapM = radar$ops().getMethod("effectiveGenerationGap", int.class);
		}
		return radar$gapM;
	}

	@Unique
	private static Method radar$playersMethod() throws Exception {
		if (radar$playersM == null) {
			radar$playersM = radar$ops().getMethod("effectivePlayersPerAi", int.class);
		}
		return radar$playersM;
	}

	@Unique
	private static Class<?> radar$ops() throws Exception {
		return Class.forName("com.yourname.radaraddon.ops.ServerOpsControl", true, radar$cl());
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
