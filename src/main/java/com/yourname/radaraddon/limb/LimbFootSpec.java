package com.yourname.radaraddon.limb;

/**
 * LIMB-3: one leg's foot as the server's main thread hands it to the ship's physics thread (immutable; a new one every
 * server tick). The physics thread cannot read the world: the ground comes along, sampled here (heights of the 3 x 3
 * block columns around the foot, world y of the top of the highest solid block within reach, NaN = none / not loaded;
 * R3b: (2·{@link #reach} + 1)² columns when fast, see {@link #window}).
 * <ul>
 *   <li>{@code prev} / {@code now}: the foot centre (shipyard) at the tick before and this tick; the physics thread moves
 *       the foot from one to the other over the next {@link #TICK_SECONDS} of physics steps, then holds it there.</li>
 *   <li>{@code nanos}: System.nanoTime when published; the physics thread drops a foot older than
 *       {@link #STALE_NANOS} (the base stopped publishing: unloaded, broken, put back).</li>
 *   <li>R2 {@code groundRef}: the ground (world y) this leg stands on or will land on, {@code along}: its hip's place along
 *       the walk (walk frame, LimbWalkPlan#along) - the other legs of the ship read them back on the main thread
 *       ({@code VsFootInducer#groundAlong}) for the slope the body follows (LimbAdapt#plane); NaN = none.</li>
 * </ul>
 * Pure (no game classes). Top-level class.
 */
public final class LimbFootSpec {
	public static final double TICK_SECONDS = 0.05;
	public static final long STALE_NANOS = 250_000_000L;

	public final long key;
	public final double[] prev, now;
	public final double radius;
	/** World block column of the grid's centre. */
	public final int cx, cz;
	/** Ground heights, row major: index (dz + reach) * side + (dx + reach), side = 2 * reach + 1. */
	private final double[] ground;
	/**
	 * R3b (user 11-17 「他最快必须跑到80km/h」): how many columns the grid reaches out from its centre (1: the 3 x 3 of R2; a
	 * grid of another size than a square of an odd side: 1). The server centres the grid on the foot where its pose of the
	 * ship puts it; the physics thread sees the ship some steps further on: real client, from ~19 m/s a planted foot was
	 * a column or more off the 3 x 3 (157 times in 8 s of sprinting), had no ground under it and the body sank and went
	 * over - every run at 18.6-19 m/s. A faster walker publishes a wider grid (LimbBaseBlockEntity) and the physics thread
	 * takes the 3 x 3 around where the foot is ({@link #window}).
	 */
	public final int reach;
	private final int side;
	public final long nanos;
	public final double groundRef, along;

	public LimbFootSpec(long key, double[] prev, double[] now, double radius, int cx, int cz, double[] ground, long nanos) {
		this(key, prev, now, radius, cx, cz, ground, nanos, Double.NaN, Double.NaN);
	}

	public LimbFootSpec(long key, double[] prev, double[] now, double radius, int cx, int cz, double[] ground, long nanos, double groundRef,
			double along) {
		this.key = key;
		this.prev = prev.clone();
		this.now = now.clone();
		this.radius = radius;
		this.cx = cx;
		this.cz = cz;
		this.ground = ground.clone();
		int n = (int) Math.round(Math.sqrt(ground.length));
		boolean square = n >= 3 && n % 2 == 1 && n * n == ground.length;
		this.side = square ? n : 3;
		this.reach = square ? (n - 1) / 2 : 1;
		this.nanos = nanos;
		this.groundRef = groundRef;
		this.along = along;
	}

	/** Ground height (world y) under world x / z; NaN off the grid or where there is none. */
	public double groundAt(double x, double z) {
		int dx = (int) Math.floor(x) - cx, dz = (int) Math.floor(z) - cz;
		if (dx < -reach || dx > reach || dz < -reach || dz > reach || ground.length < side * side) {
			return Double.NaN;
		}
		return ground[(dz + reach) * side + dx + reach];
	}

	/** R2: the 3 x 3 column tops (row major, (dz + 1) * 3 + (dx + 1) around cx / cz; a copy). */
	public double[] tops() {
		return window(cx, cz);
	}

	/** R3b: the 3 x 3 column tops around column (fx, fz) (row major as {@link #tops}; NaN past the grid). */
	public double[] window(int fx, int fz) {
		double[] w = new double[9];
		for (int dz = -1; dz <= 1; dz++) {
			for (int dx = -1; dx <= 1; dx++) {
				w[(dz + 1) * 3 + dx + 1] = groundAt(fx + dx + 0.5, fz + dz + 0.5);
			}
		}
		return w;
	}

	/** R3b: the column the physics takes the foot's 3 x 3 around - the centre, or the foot's own when it is off the centre's 3 x 3. */
	public static int[] windowAt(int cx, int cz, double x, double z) {
		int fx = (int) Math.floor(x), fz = (int) Math.floor(z);
		boolean off = Math.abs(fx - cx) > 1 || Math.abs(fz - cz) > 1;
		return off ? new int[] {fx, fz} : new int[] {cx, cz};
	}

	/** Foot centre (shipyard) {@code seconds} after publication: from prev to now over one tick, then held. */
	public double[] at(double seconds) {
		double a = Math.max(0.0, Math.min(1.0, seconds / TICK_SECONDS));
		return new double[] {prev[0] + (now[0] - prev[0]) * a, prev[1] + (now[1] - prev[1]) * a, prev[2] + (now[2] - prev[2]) * a};
	}

	/** Foot velocity (shipyard, blocks/s) {@code seconds} after publication: prev → now over one tick, then still. */
	public double[] velocity(double seconds) {
		if (seconds > TICK_SECONDS + 1.0e-6) {
			return new double[3];
		}
		return new double[] {(now[0] - prev[0]) / TICK_SECONDS, (now[1] - prev[1]) / TICK_SECONDS, (now[2] - prev[2]) / TICK_SECONDS};
	}
}
