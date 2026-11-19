package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** LIMB-11: the control HUD's state to helmet wearers every few server ticks (LimbStation#tick); the settings table emptied when the server stops. Top-level class. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class LimbStationEvents {
	private LimbStationEvents() {}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent e) {
		if (e.phase != TickEvent.Phase.END || e.getServer() == null) {
			return;
		}
		try {
			LimbStation.tick(e.getServer());
		} catch (RuntimeException ex) {
			RadarAddonMod.LOGGER.error("[limb station] state to helmet wearers failed", ex);   // a HUD's state, not the server tick
		}
	}

	@SubscribeEvent
	public static void onServerStopped(net.minecraftforge.event.server.ServerStoppedEvent e) {
		LimbStation.clear();
	}
}
