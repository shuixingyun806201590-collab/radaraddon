package com.yourname.radaraddon.worldgen.zone;

import com.mojang.logging.LogUtils;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignZoneSpec;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

/**
 * TERR-1: tabulates the zone's signed distance before any chunk is generated (after ZONE-1 read or wrote the zone file at
 * HIGHEST priority of the same event), only for a world that has the terrain pack enabled (Fable review 11-24 ①: ZONE-1 writes
 * a zone file for every world; without the pack there is nothing to build and {@code in_zone} stays false).
 * <p>The table is cleared at the start of the next server start, not when the server stops (review ③): world-gen threads that
 * outlive the stop (Distant Horizons and the like) would otherwise read no table and generate vanilla terrain.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class ZoneTerrainEvents {
	private static final Logger LOG = LogUtils.getLogger();
	/** Build time above which a WARN is logged (review ②). */
	static final long SLOW_MS = 5000;

	private ZoneTerrainEvents() {}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onAboutToStart(ServerAboutToStartEvent event) {
		ZoneTerrain.set(null);
		var enabled = event.getServer().getWorldData().getDataConfiguration().dataPacks().getEnabled();
		// TERR-2: its continent pack needs the same table
		boolean packOn = enabled.contains(ZoneTerrainSetup.PACK_ID)
				|| enabled.contains(com.yourname.radaraddon.worldgen.continent.ContinentTerrainSetup.PACK_ID);
		if (!packOn) return;
		CampaignZoneSpec.Spec spec = CampaignZoneSpec.current();
		if (spec == null) {
			LOG.warn("[TERR1] terrain pack enabled but no campaign zone: terrain stays vanilla");
			return;
		}
		long t0 = System.nanoTime();
		ZoneDistanceTable t;
		try {
			t = ZoneDistanceTable.build(spec.xs(), spec.zs(), spec::signedDistance);
		} catch (IllegalStateException tooBig) {
			LOG.error("[TERR1] zone distance table not built ({}); terrain stays vanilla", tooBig.getMessage());
			return;
		}
		long ms = (System.nanoTime() - t0) / 1_000_000;
		ZoneTerrain.set(t);
		if (ms > SLOW_MS) LOG.warn("[TERR1] {} took {} ms to build", t, ms);
		else LOG.info("[TERR1] {} in {} ms", t, ms);
	}
}
