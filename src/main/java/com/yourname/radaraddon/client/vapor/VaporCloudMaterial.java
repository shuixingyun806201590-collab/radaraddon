package com.yourname.radaraddon.client.vapor;

/** Small, periodic 3-D material for the condensation cloud. No world coordinates, textures or render-thread resources. */
public final class VaporCloudMaterial {
	/** Every advected octave returns to the same lattice after this many ticks (640 seconds). */
	public static final double PERIOD_TICKS = 12_800;
	private static final int SIZE = 32, MASK = SIZE - 1;
	private static final float[] NOISE = makeNoise();

	private VaporCloudMaterial() {}

	/** Bounded double clock; do not convert the unbounded world tick to float. */
	public static double phase(double shownTick) {
		if (!Double.isFinite(shownTick)) return 0;
		double t = shownTick % PERIOD_TICKS;
		return (t < 0 ? t + PERIOD_TICKS : t) / 20.0;
	}

	/**
	 * Broad billows eroded into smaller wisps. All octaves use integer frequency multiples of a tileable 32-cell lattice;
	 * x/y/z advection advances exactly 1024/-32/64 cells per period. Noise is attached to the aircraft, not the camera.
	 */
	public static float density(float envelope, double x, double y, double z, double scale, double seconds) {
		if (!(envelope > 0) || !Double.isFinite(x + y + z + scale + seconds)) return 0;
		double size = Math.max(.65, scale * .16);
		double qx = x * .62 / size + seconds * 1.6;
		double qy = y * 1.15 / size - seconds * .05;
		double qz = z * .82 / size + seconds * .1;
		double broad = noise(qx, qy, qz);
		double detail = .62 * broad + .26 * noise(qx * 2 + 7, qy * 2 + 11, qz * 2 + 3)
				+ .12 * noise(qx * 4 + 17, qy * 4 + 5, qz * 4 + 13);
		// Erode mostly the outskirts. A continuous dense core joins the wings across the fuselage.
		double erosion = smooth((detail + .32 * envelope - .23) / .49);
		return (float) (envelope * (.72 + .28 * broad) * (.22 + .78 * erosion));
	}

	/** Trilinear smooth value noise. The periodic table is generated once and has no per-frame allocations. */
	public static double noise(double x, double y, double z) {
		if (!Double.isFinite(x + y + z)) return 0;
		x = wrap(x); y = wrap(y); z = wrap(z);
		int ix = (int) x, iy = (int) y, iz = (int) z;
		double fx = smooth(x - ix), fy = smooth(y - iy), fz = smooth(z - iz);
		double a = mix(at(ix, iy, iz), at(ix + 1, iy, iz), fx);
		double b = mix(at(ix, iy + 1, iz), at(ix + 1, iy + 1, iz), fx);
		double c = mix(at(ix, iy, iz + 1), at(ix + 1, iy, iz + 1), fx);
		double d = mix(at(ix, iy + 1, iz + 1), at(ix + 1, iy + 1, iz + 1), fx);
		return mix(mix(a, b, fy), mix(c, d, fy), fz);
	}

	private static double wrap(double x) { double t = x % SIZE; return t < 0 ? t + SIZE : t; }
	private static double at(int x, int y, int z) { return NOISE[((z & MASK) * SIZE + (y & MASK)) * SIZE + (x & MASK)]; }
	private static double mix(double a, double b, double t) { return a + (b - a) * t; }
	private static double smooth(double t) { t = Math.max(0, Math.min(1, t)); return t * t * (3 - 2 * t); }
	private static float[] makeNoise() {
		float[] a = new float[SIZE * SIZE * SIZE];
		for (int i = 0; i < a.length; i++) {
			int h = i * 374761393 + 0x51f15e;
			h = (h ^ (h >>> 13)) * 1274126177;
			a[i] = ((h ^ (h >>> 16)) & 0xffff) / 65535f;
		}
		return a;
	}
}
