package com.yourname.radaraddon.worldgen.zone;

import com.mojang.logging.LogUtils;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignZoneSpec;
import com.yourname.radaraddon.worldgen.continent.ContinentTerrain;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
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
		MinecraftServer server = event.getServer();
		long seed = server.getWorldData().worldGenOptions().seed();
		TerrainWorldSnapshot.begin(server, seed);
		ZoneTerrain.set(null);
		ContinentTerrain.set(null);
		LevelStem originalOverworld = server.registryAccess().registryOrThrow(Registries.LEVEL_STEM).get(LevelStem.OVERWORLD);
		if (originalOverworld != null && originalOverworld.generator() instanceof NoiseBasedChunkGenerator generator)
			com.yourname.radaraddon.worldgen.continent.ContinentWorldOverlay.clear(generator);
		var enabled = server.getWorldData().getDataConfiguration().dataPacks().getEnabled();
		// TERR-2: its continent pack needs the same table
		boolean legacy = enabled.contains(TerrainPackPolicy.LEGACY);
		boolean continent = enabled.contains(TerrainPackPolicy.CONTINENT);
		if (legacy && continent)
			throw new IllegalStateException("Both RadarAddon terrain packs are selected; choose TERR-1 or TERR-2 before generating chunks");
		if (!legacy && !continent) {
			TerrainWorldSnapshot.publish(server, seed, null, null);
			LOG.info("[TERRAIN] no campaign terrain pack selected; preserving the world's generator");
			return;
		}
		LevelStem overworld = server.registryAccess().registryOrThrow(Registries.LEVEL_STEM).get(LevelStem.OVERWORLD);
		if (overworld == null || !(overworld.generator() instanceof NoiseBasedChunkGenerator)) {
			TerrainWorldSnapshot.publish(server, seed, null, null);
			LOG.warn("[TERRAIN] not applicable: overworld is not a noise generator; preserving its terrain and disabling campaign terrain features");
			return;
		}
		CampaignZoneSpec.Spec spec = CampaignZoneSpec.current();
		if (spec == null) {
			throw new IllegalStateException("Campaign terrain pack is selected but its zone was not initialized before world generation");
		}
		long t0 = System.nanoTime();
		ZoneDistanceTable t;
		try {
			t = ZoneDistanceTable.build(spec.xs(), spec.zs(), spec::signedDistance);
		} catch (IllegalStateException tooBig) {
			throw new IllegalStateException("Campaign terrain distance table could not be prepared; no chunks have been generated", tooBig);
		}
		long ms = (System.nanoTime() - t0) / 1_000_000;
		ZoneTerrain.set(t);
		if (ms > SLOW_MS) LOG.warn("[TERR1] {} took {} ms to build", t, ms);
		else LOG.info("[TERR1] {} in {} ms", t, ms);
		if (legacy) TerrainWorldSnapshot.publish(server, seed, t, null, spec.xs(), spec.zs());
	}

	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent event) {
		// Keep raw generator inputs for native workers which may be winding down. Bound sampling jobs retain their own
		// immutable inputs, while invalidation prevents any late job from publishing into a stopped/new world.
		TerrainWorldSnapshot.end(event.getServer());
	}
}

