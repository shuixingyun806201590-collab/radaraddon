package com.yourname.radaraddon.worldgen.zone;

import com.mojang.logging.LogUtils;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignZoneSpec;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

/**
 * TERR-1: tabulates the zone's signed distance before any chunk is generated (after ZONE-1 read or wrote the zone file at
 * HIGHEST priority of the same event), clears it when the server stops.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class ZoneTerrainEvents {
	private static final Logger LOG = LogUtils.getLogger();

	private ZoneTerrainEvents() {}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onAboutToStart(ServerAboutToStartEvent event) {
		ZoneTerrain.set(null);
		CampaignZoneSpec.Spec spec = CampaignZoneSpec.current();
		if (spec == null) {
			LOG.info("[TERR1] no campaign zone: terrain pack (if enabled) stays vanilla");
			return;
		}
		long t0 = System.nanoTime();
		ZoneDistanceTable t = ZoneDistanceTable.build(spec.xs(), spec.zs(), spec::signedDistance);
		ZoneTerrain.set(t);
		LOG.info("[TERR1] {} in {} ms", t, (System.nanoTime() - t0) / 1_000_000);
	}

	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent event) {
		ZoneTerrain.set(null);
	}
}
