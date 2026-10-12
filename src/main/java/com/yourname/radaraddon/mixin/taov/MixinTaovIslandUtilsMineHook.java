package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.buildings.BuildingData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Method;

/**
 * {@code @Inject} 方法会被织进 {@code taov_core} 模块。硬引用 {@code IslandMineHook}
 * 会在专用模块 ClassLoader 下 ClassNotFoundException 并崩服 tick。
 */
@Mixin(targets = "com.verr1.taov.util.TaovIslandUtils", remap = false)
public abstract class MixinTaovIslandUtilsMineHook {

	@Unique
	private static boolean radar$resolved;
	@Unique
	private static Method radar$rememberBoost;

	@Inject(
			method = "boostBuildingWithBM(Lcom/verr1/taov/foundation/data/islands/buildings/BuildingData;Lcom/verr1/taov/foundation/data/islands/TaovIslandStatsData;I)V",
			at = @At("HEAD"),
			remap = false,
			require = 0
	)
	private static void radar$rememberMine(BuildingData building, TaovIslandStatsData island, int buildingCount, CallbackInfo ci) {
		try {
			if (!radar$resolved) {
				radar$resolved = true;
				radar$rememberBoost = radar$hook().getMethod("rememberBoostObj", Object.class);
			}
			if (radar$rememberBoost != null) radar$rememberBoost.invoke(null, building);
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
