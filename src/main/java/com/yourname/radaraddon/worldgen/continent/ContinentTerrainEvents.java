package com.yourname.radaraddon.worldgen.continent;

import com.mojang.logging.LogUtils;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignZoneSpec;
import com.yourname.radaraddon.worldgen.zone.ZoneTerrain;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.Holder;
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
import java.util.StringJoiner;

/**
 * TERR-2 (card 3.1): the continent guide for a world with the TERR-2 pack enabled, ready before any chunk is generated. Runs at
 * server start after ZONE-1 (HIGHEST, zone file) and TERR-1 (HIGH, distance table). Reads {@code data/radaraddon_continent.bin};
 * without it builds the latest guide (stage 1), samples river and lake sites once with the private versioned generator and a
 * RandomState of its own (levels do not exist yet; the guide without water is live meanwhile), sets the water levels,
 * installs the guide, then writes the file (a failed write only warns: the build is deterministic). The file is never rewritten;
 * a damaged file cannot be rebuilt with a newer algorithm. An unsupported version/polygon, or a failed build, stops startup before
 * any chunk can be generated with a different algorithm. Old generated chunks are never rewritten.
 * <p>Cleared at the start of the next server start, not on stop (like TERR-1: generation threads may outlive the stop).
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class ContinentTerrainEvents {
	private static final Logger LOG = LogUtils.getLogger();
	public static final String FILE = "radaraddon_continent.bin";
	static final long SLOW_MS = 10_000;

	private ContinentTerrainEvents() {}

	private static void logIncompatibleBase(Holder<NoiseGeneratorSettings> original, NoiseGeneratorSettings expected) {
		var actual = original.value();
		var want = expected.noiseSettings();
		var got = actual.noiseSettings();
		var differences = new StringJoiner(", ", "[", "]");
		var fields = new StringJoiner("; ");
		// The key is diagnostic only. compatibleBase accepts matching parameters under other keys too.
		var id = original.unwrapKey().map(key -> key.location().toString()).orElse("<inline>");
		compare(fields, differences, "minY", want.minY(), got.minY());
		compare(fields, differences, "height", want.height(), got.height());
		compare(fields, differences, "noiseSizeHorizontal", want.noiseSizeHorizontal(), got.noiseSizeHorizontal());
		compare(fields, differences, "noiseSizeVertical", want.noiseSizeVertical(), got.noiseSizeVertical());
		compare(fields, differences, "defaultBlock", expected.defaultBlock(), actual.defaultBlock());
		compare(fields, differences, "defaultFluid", expected.defaultFluid(), actual.defaultFluid());
		compare(fields, differences, "seaLevel", expected.seaLevel(), actual.seaLevel());
		compare(fields, differences, "useLegacyRandomSource", expected.useLegacyRandomSource(), actual.useLegacyRandomSource());
		LOG.warn("[TERR2] not applicable: mismatches={} (expected vs actual). Preserving original terrain and disabling continent features. "
				+ "noiseSettingsId expected={} actual={} (reference only, not a rejection criterion); {}",
				differences, NoiseGeneratorSettings.OVERWORLD.location(), id, fields);
	}

	private static void compare(StringJoiner fields, StringJoiner differences, String name, Object expected, Object actual) {
		if (!expected.equals(actual)) differences.add(name);
		fields.add(name + " expected=" + expected + " actual=" + actual);
	}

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
		Holder<NoiseGeneratorSettings> original = ContinentWorldOverlay.originalSettings(generator);
		NoiseGeneratorSettings continent = ContinentWorldOverlay.recipe(server.registryAccess(), ContinentGuide.VERSION).value();
		if (!ContinentRouterReview.containsFinal(continent.noiseRouter().finalDensity()))
			throw new IllegalStateException("The private continent recipe is missing its river density; refusing partial terrain generation");
		if (!ContinentWorldOverlay.compatibleBase(original.value(), continent)) {
			// v2 uses sea 63, overworld cells and water/stone. Never reset an unusual base preset's global scalar settings.
			ZoneTerrain.set(null);
			ContinentTerrain.set(null);
			TerrainWorldSnapshot.publish(server, server.getWorldData().worldGenOptions().seed(), null, null);
			logIncompatibleBase(original, continent);
			return;
		}
		long baseFingerprint = TerrainBaseFingerprint.compute(server.registryAccess(), server.getResourceManager(),
				original.value(), generator.getBiomeSource());
		CampaignZoneSpec.Spec spec = CampaignZoneSpec.current();
		if (spec == null || ZoneTerrain.table() == null) {
			throw new IllegalStateException("Continent terrain pack is enabled but its campaign zone table is not ready");
		}
		Path file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(FILE);
		boolean exists = Files.isRegularFile(file);
		if (exists) {
			ContinentGuide loaded;
			try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
				loaded = ContinentGuide.read(in);
			} catch (Exception e) {
				// The damaged file may contain a v2 guide. Rebuilding with the latest algorithm would silently replace its
				// rivers and generate permanent seams. Preserve it and stop before any chunks are generated.
				throw new IllegalStateException("Continent guide " + file
						+ " is unreadable; file preserved and world generation stopped (no automatic version migration)", e);
			}
			if (loaded == null)
				throw new IllegalStateException("Continent guide " + file + " uses an unsupported version (supported: 2 through "
						+ ContinentGuide.VERSION + "); file preserved and world generation stopped");
			if (!loaded.matches(spec.seed, spec.xs(), spec.zs()))
				throw new IllegalStateException("Continent guide " + file
						+ " belongs to a different seed or zone polygon; both files preserved and world generation stopped");
			NoiseGeneratorSettings savedRecipe = ContinentWorldOverlay.recipe(server.registryAccess(), loaded.version).value();
			if (!ContinentRouterReview.containsFinal(savedRecipe.noiseRouter().finalDensity()))
				throw new IllegalStateException("Saved continent recipe is missing its water density; refusing partial generation");
			publish(server, spec, loaded, generator, original.value(), savedRecipe, baseFingerprint);
			LOG.info("[TERR2] read {}", loaded);
			return;
		}
		ContinentGuide g;
		long t0 = System.nanoTime();
		try {
			// A missing guide alone is not proof of a fresh world. An existing vanilla
			// or legacy save can enable the continent pack after it was first played.
			int version = server.getWorldData().overworldData().isInitialized() ? 4 : ContinentGuide.VERSION;
			g = build(server.registryAccess(), spec.seed, spec.xs(), spec.zs(), version);
		} catch (Exception e) {
			ContinentTerrain.set(null);
			throw new IllegalStateException("Continent guide could not be built; world generation stopped instead of changing terrain algorithms", e);
		}
		if (g == null) throw new IllegalStateException("Continent guide was not built for the selected overworld generator");
		long ms = (System.nanoTime() - t0) / 1_000_000;
		// Publish only after persisting v5. A silent fallback to v4 after a failed
		// first save would make the outside sea and slopes disappear on restart.
		if (ms > SLOW_MS) LOG.warn("[TERR2] built {} in {} ms (slow)", g, ms);
		else LOG.info("[TERR2] built {} in {} ms", g, ms);
		try {
			Files.createDirectories(file.getParent());
			Path tmp = file.resolveSibling(FILE + ".tmp");
			try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp)))) {
				g.write(o);
			}
			Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (Exception e) {
			if (g.version >= ContinentGuide.TERRACES)
				throw new IllegalStateException("Cannot persist new continent version before generation", e);
			LOG.warn("[TERR2] could not write {} ({}); the guide is in use and is rebuilt identically at the next start", file, e.toString());
		}
		publish(server, spec, g, generator, original.value(), continent, baseFingerprint);
	}

	private static void publish(MinecraftServer server, CampaignZoneSpec.Spec spec, ContinentGuide guide,
			NoiseBasedChunkGenerator generator, NoiseGeneratorSettings original, NoiseGeneratorSettings continent, long fingerprint) {
		ContinentTerrain.set(guide);
		long seed = server.getWorldData().worldGenOptions().seed();
		TerrainWorldSnapshot.publish(server, seed, ZoneTerrain.table(), guide, spec.xs(), spec.zs(), fingerprint);
		TerrainWorldSnapshot snapshot = TerrainWorldSnapshot.capture(server, seed);
		ContinentTransitionSampler sampler = new ContinentTransitionSampler(original, continent, generator.getBiomeSource(),
				server.registryAccess().lookupOrThrow(Registries.NOISE), seed, snapshot);
		ContinentWorldOverlay.install(generator, continent, sampler);
		LOG.info("[TERR2] installed regional continent; original settings={}, full until {} blocks outside zone, original beyond {}; base fingerprint={}",
				ContinentWorldOverlay.originalSettings(generator).unwrapKey().map(key -> key.location().toString()).orElse("inline"),
				ContinentRegion.INNER + snapshot.oceanWidth(), ContinentRegion.OUTER + snapshot.oceanWidth(), Long.toUnsignedString(fingerprint, 16));
	}

	/** New guides use the latest private recipe, independently of the modpack's surrounding island densities. */
	static ContinentGuide build(RegistryAccess ra, long seed, double[] xs, double[] zs) {
		return build(ra, seed, xs, zs, ContinentGuide.VERSION);
	}

	private static ContinentGuide build(RegistryAccess ra, long seed, double[] xs, double[] zs, int version) {
		LevelStem stem = ra.registryOrThrow(Registries.LEVEL_STEM).get(LevelStem.OVERWORLD);
		ChunkGenerator cg = stem == null ? null : stem.generator();
		if (!(cg instanceof NoiseBasedChunkGenerator gen)) {
			LOG.warn("[TERR2] the overworld is not a noise generator: no continent guide");
			return null;
		}
		Holder<NoiseGeneratorSettings> recipe = ContinentWorldOverlay.recipe(ra, version);
		NoiseGeneratorSettings ns = recipe.value();
		NoiseBasedChunkGenerator inner = new NoiseBasedChunkGenerator(gen.getBiomeSource(), recipe);
		RandomState rs = RandomState.create(ns, ra.lookupOrThrow(Registries.NOISE), seed);
		LevelHeightAccessor h = LevelHeightAccessor.create(ns.noiseSettings().minY(), ns.noiseSettings().height());
		return ContinentGuideBuilder.buildAll(seed, xs, zs, (x, z) -> inner.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, h, rs) - 1, version);
	}

}

