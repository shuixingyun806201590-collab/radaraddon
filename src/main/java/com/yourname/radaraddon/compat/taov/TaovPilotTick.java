package com.yourname.radaraddon.compat.taov;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ship.TaovStepWatch;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * S0 lease upkeep (TaovPilotAuthority): once a second, hulls whose expiring owner stopped steering go back to TAOV as they were
 * before the takeover; every 10 s, leases of hulls that no longer exist are dropped. Cleared on server stop. Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TaovPilotTick {
	static final long SWEEP_EVERY = 20, GONE_EVERY = 200;

	private TaovPilotTick() {
	}

	@SubscribeEvent
	public static void onLevelTick(TickEvent.LevelTickEvent e) {
		if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel l)) return;
		long now = l.getGameTime();
		if (now % SWEEP_EVERY != 0 || !VS2ReflectionHelper.isLiveMinecraftLevel(l)) return;
		String world = TaovAirFlightBridge.worldKey(l);
		for (TaovPilotLease lease : TaovPilotAuthority.expired(world, now)) {
			Object ship = VS2ReflectionHelper.getLoadedShipById(l, lease.shipId);
			if (ship == null) continue;
			// SH-1: a warship's helm goes back to its naval navigator, an aircraft's flight to ai_air
			if (lease.owner == TaovPilotOwner.SHIP) TaovHelmBridge.restoreExpired(l, ship, lease);
			else TaovAirFlightBridge.restoreExpired(l, ship, lease);
		}
		if (now % GONE_EVERY != 0) return;
		for (TaovPilotLease lease : TaovPilotAuthority.leases(world)) {
			if (VS2ReflectionHelper.getLoadedShipById(l, lease.shipId) == null && VS2ReflectionHelper.getShipById(l, lease.shipId) == null) {
				TaovPilotAuthority.forget(world, lease.shipId, now, "船已不在");
			}
		}
	}

	@SubscribeEvent
	public static void onStop(ServerStoppingEvent e) {
		TaovPilotAuthority.clear();
		TaovStepWatch.clear();
	}
}
