package com.yourname.radaraddon.worldgen.continent;

import com.mojang.logging.LogUtils;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignZoneSpec;
import com.yourname.radaraddon.worldgen.zone.ZoneTerrain;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * TERR-2 (card 3.1): the continent guide for a world with the TERR-2 pack enabled, ready before any chunk is generated. Runs at
 * server start after ZONE-1 (HIGHEST, zone file) and TERR-1 (HIGH, distance table). Reads {@code data/radaraddon_continent.bin};
 * without it builds the guide (stage 1), samples the ground at each river cell once with the overworld generator and a
 * RandomState of its own (levels do not exist yet; the guide without rivers is live meanwhile), sets the water levels, writes the
 * installs the guide, then writes the file (a failed write only warns: the build is deterministic). The file is never rewritten;
 * an unreadable one is rebuilt in memory (ERROR); one of another version leaves the zone on TERR-1 shaping (ERROR).
 * <p>Cleared at the start of the next server start, not on stop (like TERR-1: generation threads may outlive the stop).
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class ContinentTerrainEvents {
	private static final Logger LOG = LogUtils.getLogger();
	public static final String FILE = "radaraddon_continent.bin";
	static final long SLOW_MS = 10_000;

	private ContinentTerrainEvents() {}

	@SubscribeEvent(priority = EventPriority.NORMAL)
	public static void onAboutToStart(ServerAboutToStartEvent event) {
		ContinentTerrain.set(null);
		MinecraftServer server = event.getServer();
		var enabled = server.getWorldData().getDataConfiguration().dataPacks().getEnabled();
		if (!enabled.contains(ContinentTerrainSetup.PACK_ID)) return;
		if (enabled.contains(com.yourname.radaraddon.worldgen.zone.ZoneTerrainSetup.PACK_ID)) {
			// review must-do 1: both override continents/erosion/offset; with TERR-1's on top the shape would be TERR-1's and the
			// channels TERR-2's. Refuse: no guide (the continent roles then fall back to TERR-1 shaping, no river cut).
			LOG.error("[TERR2] both {} and {} are enabled in this world; disable one of them. No continent guide installed", ContinentTerrainSetup.PACK_ID,
					com.yourname.radaraddon.worldgen.zone.ZoneTerrainSetup.PACK_ID);
			return;
		}
		CampaignZoneSpec.Spec spec = CampaignZoneSpec.current();
		if (spec == null || ZoneTerrain.table() == null) {
			LOG.warn("[TERR2] continent pack enabled but no campaign zone table: terrain stays vanilla");
			return;
		}
		Path file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(FILE);
		boolean exists = Files.isRegularFile(file);
		if (exists) {
			try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
				ContinentGuide g = ContinentGuide.read(in);
				if (g == null) {
					// review must-do 2: a world built by another guide version must not mix algorithms; this build cannot read it
					LOG.error("[TERR2] {} is another guide version than {} (file kept). No continent guide: chunks generated from now on "
							+ "in this world's zone use TERR-1 shaping and will not match the ones generated before (a visible seam)", file, ContinentGuide.VERSION);
					return;
				}
				if (!g.matches(spec.seed, spec.xs(), spec.zs()))
					LOG.warn("[TERR2] {} was built for another zone polygon; the file is kept and used", file);
				ContinentTerrain.set(g);
				LOG.info("[TERR2] read {}", g);
				return;
			} catch (Exception e) {
				// review must-do 2: unreadable file: rebuild the same guide in memory from seed + polygon (deterministic), keep the file
				LOG.error("[TERR2] {} unreadable ({}); rebuilding the guide in memory from the seed and the zone, the file is not overwritten", file, e.toString());
			}
		}
		ContinentGuide g;
		long t0 = System.nanoTime();
		try {
			g = build(server.registryAccess(), spec.seed, spec.xs(), spec.zs());
		} catch (Exception e) {
			ContinentTerrain.set(null);
			LOG.error("[TERR2] continent guide not built; the zone uses TERR-1 shaping", e);
			return;
		}
		if (g == null) { ContinentTerrain.set(null); return; }
		long ms = (System.nanoTime() - t0) / 1_000_000;
		ContinentTerrain.set(g);                                    // installed first: a failed write must not change the terrain
		if (ms > SLOW_MS) LOG.warn("[TERR2] built {} in {} ms (slow)", g, ms);
		else LOG.info("[TERR2] built {} in {} ms", g, ms);
		if (exists) return;
		try {
			Files.createDirectories(file.getParent());
			Path tmp = file.resolveSibling(FILE + ".tmp");
			try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp)))) {
				g.write(o);
			}
			Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (Exception e) {
			LOG.warn("[TERR2] could not write {} ({}); the guide is in use and is rebuilt identically at the next start", file, e.toString());
		}
	}

	/** Builds the guide with the world's overworld generator (null when the overworld is not a noise generator). */
	static ContinentGuide build(RegistryAccess ra, long seed, double[] xs, double[] zs) {
		LevelStem stem = ra.registryOrThrow(Registries.LEVEL_STEM).get(LevelStem.OVERWORLD);
		ChunkGenerator cg = stem == null ? null : stem.generator();
		if (!(cg instanceof NoiseBasedChunkGenerator gen)) {
			LOG.warn("[TERR2] the overworld is not a noise generator: no continent guide");
			return null;
		}
		NoiseGeneratorSettings ns = gen.generatorSettings().value();
		RandomState rs = RandomState.create(ns, ra.lookupOrThrow(Registries.NOISE), seed);
		LevelHeightAccessor h = LevelHeightAccessor.create(ns.noiseSettings().minY(), ns.noiseSettings().height());
		return ContinentGuideBuilder.buildAll(seed, xs, zs, (x, z) -> gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, h, rs) - 1);
	}

}
