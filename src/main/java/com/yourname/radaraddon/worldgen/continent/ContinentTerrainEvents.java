package com.yourname.radaraddon.worldgen.continent;

import com.mojang.logging.LogUtils;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignZoneSpec;
import com.yourname.radaraddon.worldgen.zone.ZoneTerrain;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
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
 * RandomState of its own (levels do not exist yet; the guide without rivers is live meanwhile), sets the water levels,
 * installs the guide, then writes the file (a failed write only warns: the build is deterministic). The file is never rewritten;
 * an unreadable one is rebuilt in memory (ERROR). A different guide version/polygon, or a failed build, stops startup before
 * any chunk can be generated with a different algorithm. Old generated chunks are never rewritten.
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
			// channels TERR-2's. Refuse before world generation instead of silently changing the world's terrain.
			throw new IllegalStateException("Both campaign terrain packs are enabled; choose TERR-1 or TERR-2 before loading this world");
		}
		LevelStem stem = server.registryAccess().registryOrThrow(Registries.LEVEL_STEM).get(LevelStem.OVERWORLD);
		if (stem == null || !(stem.generator() instanceof NoiseBasedChunkGenerator generator)) {
			// The higher-priority zone event already published disabled inputs for this unsupported generator. Do not
			// read a saved guide or leave river/fill features using another world's state in a superflat/custom world.
			return;
		}
		if (!ContinentRouterReview.containsFinal(generator.generatorSettings().value().noiseRouter().finalDensity())) {
			// A custom noise preset can ignore minecraft:overworld, or a higher-priority data pack can replace its router.
			// Without the river-cut density the water/fill features would modify unrelated terrain: deactivate together.
			ZoneTerrain.set(null);
			ContinentTerrain.set(null);
			TerrainWorldSnapshot.publish(server, server.getWorldData().worldGenOptions().seed(), null, null);
			LOG.warn("[TERR2] not applicable: overworld router does not contain the continent final density; preserving its terrain and disabling continent features");
			return;
		}
		CampaignZoneSpec.Spec spec = CampaignZoneSpec.current();
		if (spec == null || ZoneTerrain.table() == null) {
			throw new IllegalStateException("Continent terrain pack is enabled but its campaign zone table is not ready");
		}
		Path file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(FILE);
		boolean exists = Files.isRegularFile(file);
		if (exists) {
			ContinentGuide loaded = null;
			boolean readable = false;
			try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
				loaded = ContinentGuide.read(in);
				readable = true;
			} catch (Exception e) {
				// review must-do 2: unreadable file: rebuild the same guide in memory from seed + polygon (deterministic), keep the file
				LOG.error("[TERR2] {} unreadable ({}); rebuilding the guide in memory from the seed and the zone, the file is not overwritten", file, e.toString());
			}
			if (readable) {
				if (loaded == null)
					throw new IllegalStateException("Continent guide " + file + " uses an unsupported version (expected "
							+ ContinentGuide.VERSION + "); file preserved and world generation stopped");
				if (!loaded.matches(spec.seed, spec.xs(), spec.zs()))
					throw new IllegalStateException("Continent guide " + file
							+ " belongs to a different seed or zone polygon; both files preserved and world generation stopped");
				publish(server, spec, loaded);
				LOG.info("[TERR2] read {}", loaded);
				return;
			}
		}
		ContinentGuide g;
		long t0 = System.nanoTime();
		try {
			g = build(server.registryAccess(), spec.seed, spec.xs(), spec.zs());
		} catch (Exception e) {
			ContinentTerrain.set(null);
			throw new IllegalStateException("Continent guide could not be built; world generation stopped instead of changing terrain algorithms", e);
		}
		if (g == null) throw new IllegalStateException("Continent guide was not built for the selected overworld generator");
		long ms = (System.nanoTime() - t0) / 1_000_000;
		publish(server, spec, g);                                  // installed first: a failed write must not change the terrain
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

	private static void publish(MinecraftServer server, CampaignZoneSpec.Spec spec, ContinentGuide guide) {
		ContinentTerrain.set(guide);
		TerrainWorldSnapshot.publish(server, server.getWorldData().worldGenOptions().seed(), ZoneTerrain.table(), guide,
				spec.xs(), spec.zs());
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

