package com.yourname.radaraddon.ai.acm;

import java.util.Map;

/**
 * Optional shipped / world-local difficulty tiers ({@code tiers.json}): one {@link AcmGenome} each for rookie,
 * veteran and ace. Pure, top-level.
 *
 * <p>Priority (see {@link #choose}): train-current {@code <world>/radaraddon/acm/train-current.tiers.json}
 * &gt; world file {@code <world>/radaraddon/acm/tiers.json} &gt; jar resource
 * {@code data/radaraddon/acm/tiers.json} &gt; none (personas stay generated from ship id + tier, the pre-training
 * behaviour). With a book installed, {@code /radar_acm tier rookie|veteran|ace} use that genome with a small
 * per-ship jitter; {@code mixed} samples the three per ship (30 / 50 / 20 %, same split as AcmPersona.generate).
 *
 * <p>File format: {@code {"version":1,"source":"...","rookie":{genome},"veteran":{genome},"ace":{genome}}};
 * genome objects use AcmGenome.NAMES, missing fields take the default, values are clamped. At least one tier
 * must be present; a missing tier falls back to the nearest present one.
 */
public final class AcmTierBook {
	public static final String JAR_RESOURCE = "/data/radaraddon/acm/tiers.json";
	public static final String WORLD_RELATIVE = "radaraddon/acm/tiers.json";
	/** Training auto-export; preferred over WORLD_RELATIVE so a user-edited fox3/tiers.json is not overwritten. */
	public static final String TRAIN_CURRENT_RELATIVE = "radaraddon/acm/train-current.tiers.json";
	public static final String SOURCE_WORLD = "world";
	public static final String SOURCE_JAR = "jar";
	public static final String SOURCE_TRAIN = "train-current";
	/** Per-ship persona jitter, fraction of each field's range. */
	public static final double JITTER = 0.06;
	public static final String[] TIER_KEYS = {"rookie", "veteran", "ace"};

	private static volatile AcmTierBook current;
	private static volatile int version;

	private final AcmGenome[] tiers;
	public final String source;
	public final String note;

	private AcmTierBook(AcmGenome[] tiers, String source, String note) {
		this.tiers = tiers;
		this.source = source == null ? "" : source;
		this.note = note == null ? "" : note;
	}

	public static AcmTierBook of(AcmGenome rookie, AcmGenome veteran, AcmGenome ace, String source) {
		AcmGenome[] t = {
				rookie == null ? null : rookie.withTier(AcmTier.ROOKIE, "rookie"),
				veteran == null ? null : veteran.withTier(AcmTier.VETERAN, "veteran"),
				ace == null ? null : ace.withTier(AcmTier.ACE, "ace")};
		if (t[0] == null && t[1] == null && t[2] == null) throw new IllegalArgumentException("no tier");
		return new AcmTierBook(t, source, "");
	}

	/** Parses a tiers.json text. Throws IllegalArgumentException on bad JSON or when no tier is present. */
	public static AcmTierBook parse(String json, String source) {
		Object root = AcmJson.parse(json);
		if (!(root instanceof Map)) throw new IllegalArgumentException("tiers.json root must be an object");
		Map<?, ?> m = (Map<?, ?>) root;
		AcmGenome[] t = new AcmGenome[3];
		int found = 0;
		for (int i = 0; i < 3; i++) {
			Object o = m.get(TIER_KEYS[i]);
			if (o == null) continue;
			if (!(o instanceof Map)) throw new IllegalArgumentException(TIER_KEYS[i] + " must be an object");
			t[i] = AcmGenome.fromMap((Map<?, ?>) o, i, TIER_KEYS[i]);
			found++;
		}
		if (found == 0) throw new IllegalArgumentException("tiers.json has no rookie/veteran/ace");
		Object note = m.get("source");
		return new AcmTierBook(t, source, note instanceof String ? (String) note : "");
	}

	/**
	 * World text first, then jar text; null text = file absent. A file that fails to parse is reported in
	 * {@code log} and skipped (falls through to the next source). Returns null when neither gives a book.
	 */
	public static AcmTierBook choose(String worldJson, String jarJson, StringBuilder log) {
		return choose(null, worldJson, jarJson, log);
	}

	/** train-current first, then world tiers.json, then jar. Null text = file absent. */
	public static AcmTierBook choose(String trainJson, String worldJson, String jarJson, StringBuilder log) {
		if (trainJson != null) {
			try {
				return parse(trainJson, SOURCE_TRAIN);
			} catch (RuntimeException e) {
				if (log != null) log.append("train-current ignored: ").append(e.getMessage()).append('\n');
			}
		}
		if (worldJson != null) {
			try {
				return parse(worldJson, SOURCE_WORLD);
			} catch (RuntimeException e) {
				if (log != null) log.append("world tiers.json ignored: ").append(e.getMessage()).append('\n');
			}
		}
		if (jarJson != null) {
			try {
				return parse(jarJson, SOURCE_JAR);
			} catch (RuntimeException e) {
				if (log != null) log.append("jar tiers.json ignored: ").append(e.getMessage()).append('\n');
			}
		}
		return null;
	}

	/** Installs (or clears with null) the server-wide book; bumps {@link #version} so cached genomes refresh. */
	public static void install(AcmTierBook book) {
		current = book;
		version++;
	}

	public static AcmTierBook current() {
		return current;
	}

	public static int version() {
		return version;
	}

	public boolean has(int tier) {
		return tier >= 0 && tier < 3 && tiers[tier] != null;
	}

	/** The tier's genome, or the nearest present tier (ties go up). */
	public AcmGenome tier(int tier) {
		int t = tier < 0 || tier > 2 ? AcmTier.VETERAN : tier;
		if (tiers[t] != null) return tiers[t];
		for (int d = 1; d < 3; d++) {
			if (t + d <= 2 && tiers[t + d] != null) return tiers[t + d];
			if (t - d >= 0 && tiers[t - d] != null) return tiers[t - d];
		}
		throw new IllegalStateException("empty tier book");
	}

	/** Tier a ship flies under {@code mixed}: deterministic per ship id, 30 % rookie / 50 % veteran / 20 % ace. */
	public static int mixedTier(long shipId) {
		double r = AcmGenome.unit(AcmGenome.mix(shipId * 0xD1B54A32D192ED03L + 0x5DEECE66DL), 3);
		return r < 0.3 ? AcmTier.ROOKIE : (r < 0.8 ? AcmTier.VETERAN : AcmTier.ACE);
	}

	/** Genome for one ship under the server tier (jittered per ship; tier tag = the tier actually flown). */
	public AcmGenome forShip(long shipId, int serverTier) {
		int t = AcmTier.clamp(serverTier);
		if (t == AcmTier.MIXED) t = mixedTier(shipId);
		AcmGenome g = tier(t);
		return g.jitter(shipId, JITTER).withTier(g.tier, g.label);
	}

	public String toJson() {
		return toJson(tiers[0], tiers[1], tiers[2], note.isEmpty() ? source : note);
	}

	/** tiers.json text (null tiers omitted). */
	public static String toJson(AcmGenome rookie, AcmGenome veteran, AcmGenome ace, String sourceNote) {
		StringBuilder b = new StringBuilder("{\n  \"version\": 1,\n  \"source\": ");
		b.append(AcmJson.quote(sourceNote == null ? "" : sourceNote));
		AcmGenome[] t = {rookie, veteran, ace};
		for (int i = 0; i < 3; i++) {
			if (t[i] == null) continue;
			b.append(",\n  \"").append(TIER_KEYS[i]).append("\": ").append(t[i].toJson());
		}
		return b.append("\n}\n").toString();
	}

	public String describe() {
		StringBuilder b = new StringBuilder(source);
		b.append('[');
		for (int i = 0; i < 3; i++) {
			if (i > 0) b.append(',');
			b.append(tiers[i] == null ? "-" : TIER_KEYS[i]);
		}
		b.append(']');
		if (!note.isEmpty()) b.append(' ').append(note);
		return b.toString();
	}
}
