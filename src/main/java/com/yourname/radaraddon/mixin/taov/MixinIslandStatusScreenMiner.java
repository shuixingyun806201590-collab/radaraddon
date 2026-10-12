package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.foundation.data.islands.buildings.BuildingData;
import com.verr1.taov.foundation.data.islands.buildings.MinerBuildingData;
import com.verr1.taov.foundation.island.gui.IslandStatusScreen;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Method;

@Mixin(value = IslandStatusScreen.class, remap = false)
public abstract class MixinIslandStatusScreenMiner {

	@Unique
	private static boolean radar$resolved;
	@Unique
	private static Method radar$displayName;

	@Inject(method = "minerBuildingStatus", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private static void radar$customMineName(GuiGraphics g, BuildingData building, int x, int rowY, Font font, CallbackInfo ci) {
		String name = radar$name(building);
		if (name == null || name.isBlank()) return;
		if (!(building instanceof MinerBuildingData miner)) return;
		IslandStatusScreen.commonBuildingStatus(g, building, x, rowY, font);
		g.drawString(font, Component.translatable("screen.taov_core.island_screen.miner.type", Component.literal(name)),
				x + 35, rowY + 60, 2368548, false);
		g.drawString(font, Component.translatable("screen.taov_core.island_screen.miner.richness",
						String.format("%.2f", miner.richness)),
				x + 35, rowY + 75, 2368548, false);
		ci.cancel();
	}

	@Unique
	private static String radar$name(Object building) {
		try {
			if (!radar$resolved) {
				radar$resolved = true;
				radar$displayName = radar$hook().getMethod("displayNameObj", Object.class);
			}
			if (radar$displayName == null) return "";
			Object v = radar$displayName.invoke(null, building);
			return v instanceof String s ? s : "";
		} catch (Throwable t) {
			return "";
		}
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
