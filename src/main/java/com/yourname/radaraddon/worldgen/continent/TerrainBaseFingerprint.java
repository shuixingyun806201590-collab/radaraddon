package com.yourname.radaraddon.worldgen.continent;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Map;
import java.util.TreeMap;

/** Stable startup-only identity for the original modpack terrain behind the regional overlay. */
public final class TerrainBaseFingerprint {
	private TerrainBaseFingerprint() {}

	/** Zero means identity could not be established: disk prediction is disabled, while native terrain still works. */
	public static long compute(RegistryAccess registries, ResourceManager resources,
			NoiseGeneratorSettings original, BiomeSource biomes) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, registries);
			add(digest, "radaraddon-original-terrain-v1");
			add(digest, encoded(NoiseGeneratorSettings.DIRECT_CODEC, original, ops));
			add(digest, encoded(BiomeSource.CODEC, biomes, ops));
			// Reference IDs alone miss a modpack replacing minecraft:overworld/continents under the same key. Hash the
			// effective registry payloads too, including changes made by code before ServerAboutToStart.
			registry(digest, registries.registryOrThrow(Registries.DENSITY_FUNCTION), DensityFunction.DIRECT_CODEC, ops);
			registry(digest, registries.registryOrThrow(Registries.NOISE), NormalNoise.NoiseParameters.DIRECT_CODEC, ops);
			try (var packs = resources.listPacks()) { packs.forEachOrdered(pack -> add(digest, pack.packId())); }
			TreeMap<String, Resource> effective = new TreeMap<>();
			for (String directory : new String[]{"worldgen", "dimension", "dimension_type", "forge"}) {
				resources.listResources(directory, id -> id.getPath().endsWith(".json"))
						.forEach((id, resource) -> effective.put(id.toString(), resource));
			}
			byte[] buffer = new byte[8192];
			for (Map.Entry<String, Resource> entry : effective.entrySet()) {
				add(digest, entry.getKey());
				MessageDigest file = MessageDigest.getInstance("SHA-256");
				try (InputStream in = entry.getValue().open()) {
					int size;
					while ((size = in.read(buffer)) != -1) file.update(buffer, 0, size);
				}
				digest.update(file.digest());
			}
			long result = ByteBuffer.wrap(digest.digest()).getLong();
			return result == 0L ? 1L : result;
		} catch (Exception failure) {
			LogUtils.getLogger().warn("[TERR2] original terrain fingerprint unavailable; disabling persistent predictions: {}", failure.toString());
			return 0L;
		}
	}

	private static <T> void registry(MessageDigest digest, Registry<T> registry, Codec<T> codec,
			RegistryOps<JsonElement> ops) {
		ArrayList<ResourceLocation> ids = new ArrayList<>(registry.keySet());
		ids.sort(Comparator.comparing(ResourceLocation::toString));
		for (ResourceLocation id : ids) {
			add(digest, id.toString());
			add(digest, encoded(codec, registry.get(id), ops));
		}
	}

	private static <T> String encoded(Codec<T> codec, T value, RegistryOps<JsonElement> ops) {
		JsonElement json = codec.encodeStart(ops, value).getOrThrow(false, message -> {
			throw new IllegalStateException("Cannot fingerprint original terrain: " + message);
		});
		return canonical(json).toString();
	}

	private static JsonElement canonical(JsonElement json) {
		if (json.isJsonObject()) {
			JsonObject result = new JsonObject();
			TreeMap<String, JsonElement> sorted = new TreeMap<>();
			json.getAsJsonObject().entrySet().forEach(entry -> sorted.put(entry.getKey(), entry.getValue()));
			sorted.forEach((key, value) -> result.add(key, canonical(value)));
			return result;
		}
		if (json.isJsonArray()) {
			JsonArray result = new JsonArray();
			json.getAsJsonArray().forEach(value -> result.add(canonical(value)));
			return result;
		}
		return json;
	}

	private static void add(MessageDigest digest, String value) {
		byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
		digest.update(ByteBuffer.allocate(4).putInt(bytes.length).array());
		digest.update(bytes);
	}
}
