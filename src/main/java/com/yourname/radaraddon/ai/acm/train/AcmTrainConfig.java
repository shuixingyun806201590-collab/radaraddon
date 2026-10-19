package com.yourname.radaraddon.ai.acm.train;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Arguments of {@code /radar_acm train}. Immutable, pure, top-level.
 * <ul>
 *   <li>Main: {@code train start <blue> <red> 1v1|2v2|3v3|mix [rounds] [population] [seed]} — runs until
 *       {@code train stop}. {@code start} always mixes 1v1/2v2/3v3 per round (like opening range).</li>
 *   <li>Old: {@code train <blue> <red> 1v1|2v2|3v3|mix <generations> <rounds> [population] [seed]}.
 *       Explicit 1v1/2v2/3v3 locks that size; mix/auto randomizes. 0 gens = until stop.</li>
 * </ul>
 */
public final class AcmTrainConfig {
	public static final int DEFAULT_POPULATION = 8;
	public static final int DEFAULT_ROUNDS = 4;
	public static final long DEFAULT_SEED = 1001L;
	public static final int MAX_GENERATIONS = 1000;
	public static final int MAX_ROUNDS = 100;
	public static final int MIN_POPULATION = 2;
	public static final int MAX_POPULATION = 64;

	public final String runId;
	public final String blueUnit;
	public final String redUnit;
	/** Craft per side when locked; 3 (max spawn) when {@link #modeMix}. */
	public final int perSide;
	/** True: each round picks 1v1/2v2/3v3 from its seed. */
	public final boolean modeMix;
	public final int generations;
	public final int roundsPerCandidate;
	public final int population;
	public final long seed;

	public AcmTrainConfig(String runId, String blueUnit, String redUnit, int perSide, int generations,
			int roundsPerCandidate, int population, long seed) {
		this(runId, blueUnit, redUnit, perSide, generations, roundsPerCandidate, population, seed, false);
	}

	public AcmTrainConfig(String runId, String blueUnit, String redUnit, int perSide, int generations,
			int roundsPerCandidate, int population, long seed, boolean modeMix) {
		if (perSide < 1 || perSide > 3) throw new IllegalArgumentException("mode must be 1v1, 2v2, 3v3 or mix");
		if (generations < 0 || generations > MAX_GENERATIONS) {
			throw new IllegalArgumentException("generations 0.." + MAX_GENERATIONS + " (0 = until stop)");
		}
		if (roundsPerCandidate < 1 || roundsPerCandidate > MAX_ROUNDS) throw new IllegalArgumentException("roundsPerCandidate 1.." + MAX_ROUNDS);
		if (population < MIN_POPULATION || population > MAX_POPULATION) {
			throw new IllegalArgumentException("population " + MIN_POPULATION + ".." + MAX_POPULATION);
		}
		if (!validUnit(blueUnit) || !validUnit(redUnit)) throw new IllegalArgumentException("bad unit name");
		this.runId = runId == null ? "" : runId;
		this.blueUnit = blueUnit;
		this.redUnit = redUnit;
		this.modeMix = modeMix;
		this.perSide = modeMix ? 3 : perSide;
		this.generations = generations;
		this.roundsPerCandidate = roundsPerCandidate;
		this.population = population;
		this.seed = seed;
	}

	/** Parses the command tail; runId is supplied by the caller (timestamp based). */
	public static AcmTrainConfig parse(String rest, String runId) {
		String[] t = rest == null || rest.trim().isEmpty() ? new String[0] : rest.trim().split("\\s+");
		int i = 0;
		boolean start = t.length > 0 && "start".equalsIgnoreCase(t[0]);
		if (start) i = 1;
		if (t.length - i < 3) throw new IllegalArgumentException(usage());
		int token = modeToken(t[i + 2]);
		boolean mix = start || token == 0;
		int per = token == 0 ? 3 : token;
		int a = i + 3;
		int left = t.length - a;
		int gens;
		int rounds;
		int pop = DEFAULT_POPULATION;
		long seed = DEFAULT_SEED;
		if (start) {
			gens = 0;
			if (left >= 1 && "0".equals(t[a])) {
				a++;
				left--;
			}
			if (left > 3) throw new IllegalArgumentException(usage());
			rounds = left >= 1 ? intArg(t[a], "roundsPerCandidate") : DEFAULT_ROUNDS;
			if (left >= 2) pop = intArg(t[a + 1], "population");
			if (left >= 3) seed = longArg(t[a + 2]);
		} else {
			if (left < 2 || left > 4) throw new IllegalArgumentException(usage());
			gens = intArg(t[a], "generations");
			rounds = intArg(t[a + 1], "roundsPerCandidate");
			if (left >= 3) pop = intArg(t[a + 2], "population");
			if (left >= 4) seed = longArg(t[a + 3]);
		}
		return new AcmTrainConfig(runId, t[i], t[i + 1], per, gens, rounds, pop, seed, mix).balanced();
	}

    /** New runs need both sides against each opponent: champion pair, then legacy pair. */
    public AcmTrainConfig balanced() {
        int rounds = Math.max(4, ((roundsPerCandidate + 3) / 4) * 4);
        return rounds == roundsPerCandidate ? this : new AcmTrainConfig(runId, blueUnit, redUnit,
                perSide, generations, rounds, population, seed, modeMix);
    }

	private static String usage() {
		return "usage: train start <blue> <red> 1v1|2v2|3v3|mix [rounds] [population] [seed]"
				+ " | train <blue> <red> 1v1|2v2|3v3|mix <generations> <rounds> [population] [seed] (0 gens = until stop)";
	}

	private static long longArg(String s) {
		try {
			return Long.parseLong(s);
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException("bad seed: " + s);
		}
	}

	/** generations == 0: keep running until {@code train stop}. */
	public boolean infinite() {
		return generations <= 0;
	}

	/**
	 * 1 / 2 / 3 = lock that size; 0 = mix. {@code start} forces mix after this.
	 */
	public static int modeToken(String mode) {
		String m = mode == null ? "" : mode.trim().toLowerCase(Locale.ROOT);
		if (m.equals("mix") || m.equals("auto")) return 0;
		if (m.equals("1v1")) return 1;
		if (m.equals("2v2")) return 2;
		if (m.equals("3v3")) return 3;
		throw new IllegalArgumentException("mode must be 1v1, 2v2, 3v3 or mix (got '" + mode + "')");
	}

	public static int perSide(String mode) {
		int t = modeToken(mode);
		if (t == 0) throw new IllegalArgumentException("mode must be 1v1, 2v2 or 3v3 (got '" + mode + "')");
		return t;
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
		return modeMix ? "mix" : perSide + "v" + perSide;
	}

	/** Scene spawn count (3 when mixing so a later 3v3 round fits). */
	public int spawnPerSide() {
		return modeMix ? 3 : perSide;
	}

	/** Valid rounds a full finite run needs (ABORT retries come on top). Infinite → 1 (driven sessions stop via nextPlan). */
	public long plannedRounds() {
		if (infinite()) return 1L;
		return (long) generations * population * roundsPerCandidate;
	}

	public Map<String, Object> toMap() {
		Map<String, Object> m = new LinkedHashMap<String, Object>();
		m.put("runId", runId);
		m.put("blueUnit", blueUnit);
		m.put("redUnit", redUnit);
		m.put("mode", mode());
		m.put("modeMix", Boolean.valueOf(modeMix));
		m.put("generations", Integer.valueOf(generations));
		m.put("roundsPerCandidate", Integer.valueOf(roundsPerCandidate));
		m.put("population", Integer.valueOf(population));
		m.put("seed", Long.valueOf(seed));
		return m;
	}

	public static AcmTrainConfig fromMap(Map<?, ?> m) {
		String mode = str(m, "mode");
		boolean mix = "mix".equalsIgnoreCase(mode) || "auto".equalsIgnoreCase(mode);
		Object flag = m.get("modeMix");
		if (flag instanceof Boolean) mix = ((Boolean) flag).booleanValue();
		int per = mix ? 3 : perSide(mode);
		return new AcmTrainConfig(str(m, "runId"), str(m, "blueUnit"), str(m, "redUnit"), per,
				num(m, "generations"), num(m, "roundsPerCandidate"), num(m, "population"), (long) dnum(m, "seed"), mix);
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
