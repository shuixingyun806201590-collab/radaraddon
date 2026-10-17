package com.yourname.radaraddon.ai.acm.train;

/**
 * Seeded SplitMix64 RNG for ACM training (reproducible across JVMs; no java.util.Random state to persist:
 * every generation re-derives its RNG from (run seed, generation)). Pure, top-level.
 */
public final class AcmRng {
	private long state;
	private double spare = Double.NaN;

	public AcmRng(long seed) {
		this.state = seed;
	}

	/** RNG for one generation's breeding step: same run seed + generation = same children. */
	public static AcmRng forGeneration(long runSeed, int generation) {
		return new AcmRng(mix(runSeed * 0x9E3779B97F4A7C15L + generation * 0xC2B2AE3D27D4EB4FL + 0x165667B19E3779F9L));
	}

	public long nextLong() {
		state += 0x9E3779B97F4A7C15L;
		return mix(state);
	}

	/** [0,1). */
	public double nextDouble() {
		return (nextLong() >>> 11) * 0x1.0p-53;
	}

	/** [0,n). */
	public int nextInt(int n) {
		if (n <= 1) return 0;
		return (int) Math.floorMod(nextLong(), (long) n);
	}

	/** Standard normal (Box-Muller, pairs cached). */
	public double nextGaussian() {
		if (spare == spare) {
			double s = spare;
			spare = Double.NaN;
			return s;
		}
		double u1 = nextDouble();
		double u2 = nextDouble();
		if (u1 < 1.0e-300) u1 = 1.0e-300;
		double r = Math.sqrt(-2.0 * Math.log(u1));
		spare = r * Math.sin(2.0 * Math.PI * u2);
		return r * Math.cos(2.0 * Math.PI * u2);
	}

	static long mix(long z) {
		z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
		z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
		return z ^ (z >>> 31);
	}
}
