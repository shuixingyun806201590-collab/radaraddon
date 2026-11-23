package com.yourname.radaraddon.worldgen.zone;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * TERR-0: where the zone is for the running server. The world's {@code data/radaraddon_zone_terrain.json} is read once
 * before any chunk is generated (ServerAboutToStartEvent, see {@link ZoneTerrainEvents}) into an immutable shape held in a
 * volatile field; density functions read it while computing, never at construction (they are built before the world loads).
 * No file = no zone: the blend then returns the outer (vanilla) terrain everywhere.
 * <p>File: {@code {"a":[x,z],"b":[x,z],"c":[x,z],"band":128}} (band optional).
 */
public final class ZoneTerrain {
	public static final String FILE = "radaraddon_zone_terrain.json";

	private static volatile ZoneTerrainShape current;

	private ZoneTerrain() {}

	public static ZoneTerrainShape current() {
		return current;
	}

	public static void set(ZoneTerrainShape shape) {
		current = shape;
	}

	/** Surface rule test: in the zone when the weight is at least 0.5. */
	public static boolean inZone(int x, int z) {
		ZoneTerrainShape s = current;
		if (s == null) return false;
		return s.weight(x, z, s.band(ZoneTerrainShape.DEFAULT_BAND)) >= 0.5;
	}

	/** Reads the zone file; null when it is missing. Throws on a malformed file (the caller logs and runs without a zone). */
	public static ZoneTerrainShape read(Path file) throws Exception {
		if (!Files.isRegularFile(file)) return null;
		JsonObject o;
		try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			o = JsonParser.parseReader(r).getAsJsonObject();
		}
		double[] a = corner(o, "a"), b = corner(o, "b"), c = corner(o, "c");
		double band = o.has("band") ? o.get("band").getAsDouble() : Double.NaN;
		if (!Double.isNaN(band) && (band < 1.0 || band > 4096.0)) throw new IllegalArgumentException("band out of range: " + band);
		return new ZoneTerrainShape(a[0], a[1], b[0], b[1], c[0], c[1], band);
	}

	private static double[] corner(JsonObject o, String key) {
		JsonArray p = o.getAsJsonArray(key);
		if (p == null || p.size() != 2) throw new IllegalArgumentException("corner " + key + " must be [x, z]");
		return new double[]{p.get(0).getAsDouble(), p.get(1).getAsDouble()};
	}
}
