package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * LIMB-11: the control HUD's state to helmet wearers every few server ticks (LimbStation#tick); the settings table emptied
 * when the server stops. LIMB-12: each crawling hull's plan every tick (LimbCrawl#tickAll); the crawls dropped when the
 * server stops. LIMB-13: the tactical view to each open station screen (LimbStationView#tick). Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class LimbStationEvents {
	private LimbStationEvents() {}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent e) {
		if (e.phase == TickEvent.Phase.START && e.getServer()!=null) StalkerUnit.tick(e.getServer());
		if (e.phase != TickEvent.Phase.END || e.getServer() == null) {
			return;
		}
		try {
			LimbCrawl.tickAll(e.getServer());
		} catch (RuntimeException ex) {
			RadarAddonMod.LOGGER.error("[limb crawl] a crawling hull's tick failed", ex);   // logged with its stack, not swallowed silently
		}
		try {
			LimbStation.tick(e.getServer());
		} catch (RuntimeException ex) {
			RadarAddonMod.LOGGER.error("[limb station] state to helmet wearers failed", ex);   // a HUD's state, not the server tick
		}
		try {
			LimbStationView.tick(e.getServer());
		} catch (RuntimeException ex) {
			RadarAddonMod.LOGGER.error("[limb station] tactical view to an open screen failed", ex);   // a screen's page, not the server tick
		}
	}

	@SubscribeEvent
	public static void onServerStopped(net.minecraftforge.event.server.ServerStoppedEvent e) {
		StalkerUnit.clear();
        StalkerCore.clear();
		LimbStation.clear();
		LimbCrawl.clear();
	}
}
