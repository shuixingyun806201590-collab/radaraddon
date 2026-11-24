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
 * file and installs the guide. The file is never rewritten: a file of another version keeps its world on TERR-1 shaping.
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
		if (!server.getWorldData().getDataConfiguration().dataPacks().getEnabled().contains(ContinentTerrainSetup.PACK_ID)) return;
		CampaignZoneSpec.Spec spec = CampaignZoneSpec.current();
		if (spec == null || ZoneTerrain.table() == null) {
			LOG.warn("[TERR2] continent pack enabled but no campaign zone table: terrain stays vanilla");
			return;
		}
		Path file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(FILE);
		try {
			if (Files.isRegularFile(file)) {
				ContinentGuide g;
				try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
					g = ContinentGuide.read(in);
				}
				if (g == null) {
					LOG.warn("[TERR2] {} is another guide version than {}: kept as is; this world's zone uses TERR-1 shaping", file, ContinentGuide.VERSION);
					return;
				}
				if (!g.matches(spec.seed, spec.xs(), spec.zs()))
					LOG.warn("[TERR2] {} was built for another zone polygon; the file is kept and used", file);
				ContinentTerrain.set(g);
				LOG.info("[TERR2] read {}", g);
				return;
			}
			long t0 = System.nanoTime();
			ContinentGuide g = build(server.registryAccess(), spec.seed, spec.xs(), spec.zs());
			if (g == null) return;
			long ms = (System.nanoTime() - t0) / 1_000_000;
			Files.createDirectories(file.getParent());
			Path tmp = file.resolveSibling(FILE + ".tmp");
			try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp)))) {
				g.write(o);
			}
			Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			ContinentTerrain.set(g);
			if (ms > SLOW_MS) LOG.warn("[TERR2] built {} in {} ms (slow)", g, ms);
			else LOG.info("[TERR2] built {} in {} ms", g, ms);
		} catch (Exception e) {
			ContinentTerrain.set(null);
			LOG.error("[TERR2] continent guide not available; the zone uses TERR-1 shaping", e);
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
