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
 * <p>File: {@code {"points":[[x,z],...],"band":256}} (band optional; TERR-0's {@code "a","b","c"} triangle still reads).
 * When the sample pack is on and the file is missing, the zone comes from {@link ZoneTerrainLayout} and is written here.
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
		double band = o.has("band") ? o.get("band").getAsDouble() : Double.NaN;
		if (!Double.isNaN(band) && (band < 1.0 || band > 4096.0)) throw new IllegalArgumentException("band out of range: " + band);
		if (o.has("points")) {
			JsonArray pts = o.getAsJsonArray("points");
			double[] xs = new double[pts.size()], zs = new double[pts.size()];
			for (int i = 0; i < pts.size(); i++) {
				JsonArray q = pts.get(i).getAsJsonArray();
				xs[i] = q.get(0).getAsDouble(); zs[i] = q.get(1).getAsDouble();
			}
			return new ZoneTerrainShape(xs, zs, band);
		}
		double[] a = corner(o, "a"), b = corner(o, "b"), c = corner(o, "c");
		return new ZoneTerrainShape(a[0], a[1], b[0], b[1], c[0], c[1], band);
	}

	/** Writes the zone file (points and band), creating the data folder. */
	public static void write(Path file, ZoneTerrainShape s, double band) throws Exception {
		JsonObject o = new JsonObject();
		JsonArray pts = new JsonArray();
		for (int i = 0; i < s.size(); i++) {
			JsonArray q = new JsonArray();
			q.add(s.x(i)); q.add(s.z(i));
			pts.add(q);
		}
		o.add("points", pts);
		o.addProperty("band", band);
		Files.createDirectories(file.getParent());
		Files.writeString(file, o + "\n", StandardCharsets.UTF_8);
	}

	private static double[] corner(JsonObject o, String key) {
		JsonArray p = o.getAsJsonArray(key);
		if (p == null || p.size() != 2) throw new IllegalArgumentException("corner " + key + " must be [x, z]");
		return new double[]{p.get(0).getAsDouble(), p.get(1).getAsDouble()};
	}
}
