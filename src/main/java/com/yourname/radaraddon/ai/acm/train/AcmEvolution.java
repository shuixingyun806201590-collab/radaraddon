package com.yourname.radaraddon.ai.acm.train;

import com.yourname.radaraddon.ai.acm.AcmGenome;

import java.util.ArrayList;
import java.util.List;

/**
 * (mu+lambda)-style evolution over {@link AcmGenome}: the top {@link #elites} candidates survive unchanged (and are
 * re-scored next generation on that generation's shared seeds, so a lucky score does not stick); the rest are
 * children of tournament-picked parents from the top half: uniform crossover + gaussian mutation inside bounds.
 * Only fields listed in the mask are bred; the others stay as in the first parent. Pure, top-level.
 */
public final class AcmEvolution {
	/** Mutation sigma, fraction of each field's range. */
	public static final double SIGMA = 0.10;
	/** Per-field mutation probability. */
	public static final double RATE = 0.30;
	/** Generation-0 spread around the seed genome. */
	public static final double INIT_SIGMA = 0.15;

	private AcmEvolution() {
	}

	/** Every genome field. */
	public static int[] allFields() {
		int[] m = new int[AcmGenome.COUNT];
		for (int i = 0; i < m.length; i++) m[i] = i;
		return m;
	}

	public static int elites(int population) {
		return Math.max(1, population / 4);
	}

	/** Generation 0: the seed genome itself plus mutated copies of it. */
	public static List<AcmGenome> initial(AcmGenome seed, int population, AcmRng rng, int[] mask) {
		List<AcmGenome> out = new ArrayList<AcmGenome>();
		AcmGenome base = seed == null ? AcmGenome.defaults() : seed;
		out.add(base.withTier(base.tier, "g0c0"));
		while (out.size() < population) {
			out.add(mutate(base, rng, mask, INIT_SIGMA, 1.0, "g0c" + out.size()));
		}
		return out;
	}

	/** Indices sorted by fitness, best first (stable: ties keep population order). */
	public static int[] order(double[] fitness) {
		int n = fitness.length;
		Integer[] idx = new Integer[n];
		for (int i = 0; i < n; i++) idx[i] = Integer.valueOf(i);
		for (int i = 1; i < n; i++) {
			Integer cur = idx[i];
			int j = i - 1;
			while (j >= 0 && better(fitness, cur.intValue(), idx[j].intValue())) {
				idx[j + 1] = idx[j];
				j--;
			}
			idx[j + 1] = cur;
		}
		int[] out = new int[n];
		for (int i = 0; i < n; i++) out[i] = idx[i].intValue();
		return out;
	}

	private static boolean better(double[] f, int a, int b) {
		double fa = Double.isNaN(f[a]) ? Double.NEGATIVE_INFINITY : f[a];
		double fb = Double.isNaN(f[b]) ? Double.NEGATIVE_INFINITY : f[b];
		return fa > fb;
	}

	/** Next generation of the same size from a scored one. */
	public static List<AcmGenome> next(List<AcmGenome> population, double[] fitness, int nextGeneration, AcmRng rng,
			int[] mask) {
		int n = population.size();
		int[] ord = order(fitness);
		int keep = Math.min(elites(n), n);
		List<AcmGenome> out = new ArrayList<AcmGenome>();
		for (int i = 0; i < keep; i++) {
			AcmGenome e = population.get(ord[i]);
			out.add(e.withTier(e.tier, "g" + nextGeneration + "c" + i + "(elite)"));
		}
		int pool = Math.max(2, (n + 1) / 2);
		while (out.size() < n) {
			AcmGenome a = population.get(ord[tournament(pool, fitness, ord, rng)]);
			AcmGenome b = population.get(ord[tournament(pool, fitness, ord, rng)]);
			AcmGenome child = crossover(a, b, rng, mask);
			out.add(mutate(child, rng, mask, SIGMA, RATE, "g" + nextGeneration + "c" + out.size()));
		}
		return out;
	}

	/** Binary tournament inside the top {@code pool} ranks; returns a rank. */
	static int tournament(int pool, double[] fitness, int[] ord, AcmRng rng) {
		int p = Math.min(pool, ord.length);
		int x = rng.nextInt(p);
		int y = rng.nextInt(p);
		return x < y ? x : y;
	}

	private static boolean sameAs(double[] v, AcmGenome g) {
		for (int i = 0; i < v.length; i++) {
			if (Double.compare(v[i], g.get(i)) != 0) return false;
		}
		return true;
	}

	/** Uniform crossover on the masked fields; other fields from {@code a}. */
	public static AcmGenome crossover(AcmGenome a, AcmGenome b, AcmRng rng, int[] mask) {
		double[] v = a.values();
		for (int i : mask) {
			if (rng.nextDouble() < 0.5) v[i] = b.get(i);
		}
		return AcmGenome.of(v, a.tier, a.label);
	}

	/**
	 * Gaussian mutation: each masked field with probability {@code rate} moves by N(0, sigma * range), clamped to
	 * bounds. At least one masked field always moves.
	 */
	public static AcmGenome mutate(AcmGenome g, AcmRng rng, int[] mask, double sigma, double rate, String label) {
		double[] v = g.values();
		boolean any = false;
		for (int i : mask) {
			if (rng.nextDouble() < rate) {
				v[i] = AcmGenome.clampField(i, v[i] + rng.nextGaussian() * sigma * (AcmGenome.MAX[i] - AcmGenome.MIN[i]));
				any = true;
			}
		}
		// Guarantee movement: a draw clamped back onto a bound (or a skipped round) tries another field.
		for (int tries = 0; tries < 16 && mask.length > 0 && (!any || sameAs(v, g)); tries++) {
			int i = mask[rng.nextInt(mask.length)];
			v[i] = AcmGenome.clampField(i, v[i] + rng.nextGaussian() * sigma * (AcmGenome.MAX[i] - AcmGenome.MIN[i]));
			any = true;
		}
		return AcmGenome.of(v, g.tier, label);
	}
}
