package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.limb.LimbRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/** LIMB-11 (client, mod bus): the station's screen and the control helmet's keys. Top-level class. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class LimbStationClientSetup {
	private LimbStationClientSetup() {}

	@SubscribeEvent
	public static void onClientSetup(FMLClientSetupEvent e) {
		e.enqueueWork(() -> MenuScreens.register(LimbRegistry.STATION_MENU.get(), LimbStationScreen::new));
	}

	@SubscribeEvent
	public static void onKeys(RegisterKeyMappingsEvent e) {
		e.register(LimbFootInput.STUDIO);
		for (KeyMapping k : LimbHelmetKeys.KEYS) {
			e.register(k);
		}
	}
}
