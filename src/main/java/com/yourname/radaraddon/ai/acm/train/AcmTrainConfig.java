package com.yourname.radaraddon.ai.acm.train;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Arguments of {@code /radar_acm train <blueUnit> <redUnit> 1v1|2v2 <generations> <roundsPerCandidate>
 * [population=8] [seed]}. Immutable, pure, top-level.
 */
public final class AcmTrainConfig {
	public static final int DEFAULT_POPULATION = 8;
	public static final long DEFAULT_SEED = 1001L;
	public static final int MAX_GENERATIONS = 1000;
	public static final int MAX_ROUNDS = 100;
	public static final int MIN_POPULATION = 2;
	public static final int MAX_POPULATION = 64;

	public final String runId;
	public final String blueUnit;
	public final String redUnit;
	/** Craft per side: 1 (1v1) or 2 (2v2). */
	public final int perSide;
	public final int generations;
	public final int roundsPerCandidate;
	public final int population;
	public final long seed;

	public AcmTrainConfig(String runId, String blueUnit, String redUnit, int perSide, int generations,
			int roundsPerCandidate, int population, long seed) {
		if (perSide != 1 && perSide != 2) throw new IllegalArgumentException("mode must be 1v1 or 2v2");
		if (generations < 1 || generations > MAX_GENERATIONS) throw new IllegalArgumentException("generations 1.." + MAX_GENERATIONS);
		if (roundsPerCandidate < 1 || roundsPerCandidate > MAX_ROUNDS) throw new IllegalArgumentException("roundsPerCandidate 1.." + MAX_ROUNDS);
		if (population < MIN_POPULATION || population > MAX_POPULATION) {
			throw new IllegalArgumentException("population " + MIN_POPULATION + ".." + MAX_POPULATION);
		}
		if (!validUnit(blueUnit) || !validUnit(redUnit)) throw new IllegalArgumentException("bad unit name");
		this.runId = runId == null ? "" : runId;
		this.blueUnit = blueUnit;
		this.redUnit = redUnit;
		this.perSide = perSide;
		this.generations = generations;
		this.roundsPerCandidate = roundsPerCandidate;
		this.population = population;
		this.seed = seed;
	}

	/** Parses the command tail; runId is supplied by the caller (timestamp based). */
	public static AcmTrainConfig parse(String rest, String runId) {
		String[] t = rest == null || rest.trim().isEmpty() ? new String[0] : rest.trim().split("\\s+");
		if (t.length < 5 || t.length > 7) {
			throw new IllegalArgumentException(
					"usage: train <blueUnit> <redUnit> 1v1|2v2 <generations> <roundsPerCandidate> [population] [seed]");
		}
		int per = perSide(t[2]);
		int gens = intArg(t[3], "generations");
		int rounds = intArg(t[4], "roundsPerCandidate");
		int pop = t.length > 5 ? intArg(t[5], "population") : DEFAULT_POPULATION;
		long seed = DEFAULT_SEED;
		if (t.length > 6) {
			try {
				seed = Long.parseLong(t[6]);
			} catch (NumberFormatException e) {
				throw new IllegalArgumentException("bad seed: " + t[6]);
			}
		}
		return new AcmTrainConfig(runId, t[0], t[1], per, gens, rounds, pop, seed);
	}

	public static int perSide(String mode) {
		String m = mode == null ? "" : mode.trim().toLowerCase(Locale.ROOT);
		if (m.equals("1v1")) return 1;
		if (m.equals("2v2")) return 2;
		throw new IllegalArgumentException("mode must be 1v1 or 2v2 (got '" + mode + "')");
	}

	/** One unit name per side, no count (the mode gives the count). */
	public static boolean validUnit(String u) {
		if (u == null || u.isEmpty()) return false;
		for (int i = 0; i < u.length(); i++) {
			char c = u.charAt(i);
			if (Character.isWhitespace(c) || c == ';' || c == '*' || c == ',' || c == '=') return false;
		}
		return true;
	}

	private static int intArg(String s, String what) {
		try {
			return Integer.parseInt(s);
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException("bad " + what + ": " + s);
		}
	}

	public String mode() {
		return perSide + "v" + perSide;
	}

	/** Valid rounds a full run needs (ABORT retries come on top). */
	public long plannedRounds() {
		return (long) generations * population * roundsPerCandidate;
	}

	public Map<String, Object> toMap() {
		Map<String, Object> m = new LinkedHashMap<String, Object>();
		m.put("runId", runId);
		m.put("blueUnit", blueUnit);
		m.put("redUnit", redUnit);
		m.put("mode", mode());
		m.put("generations", Integer.valueOf(generations));
		m.put("roundsPerCandidate", Integer.valueOf(roundsPerCandidate));
		m.put("population", Integer.valueOf(population));
		m.put("seed", Long.valueOf(seed));
		return m;
	}

	public static AcmTrainConfig fromMap(Map<?, ?> m) {
		return new AcmTrainConfig(str(m, "runId"), str(m, "blueUnit"), str(m, "redUnit"), perSide(str(m, "mode")),
				num(m, "generations"), num(m, "roundsPerCandidate"), num(m, "population"), (long) dnum(m, "seed"));
	}

	private static String str(Map<?, ?> m, String k) {
		Object o = m.get(k);
		return o == null ? "" : o.toString();
	}

	private static int num(Map<?, ?> m, String k) {
		return (int) Math.round(dnum(m, k));
	}

	private static double dnum(Map<?, ?> m, String k) {
		Object o = m.get(k);
		if (!(o instanceof Number)) throw new IllegalArgumentException("run.json missing " + k);
		return ((Number) o).doubleValue();
	}
}
