package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-11: smoke screens on the field (pure; one per world, shared by every AI tank and by the bench's armed targets). A screen is what the
 * tank's smoke grenade launchers throw (doctrine: a salvo lands a wall some 25–30 m in front of the turret toward the threat and blinds
 * it for tens of seconds — masking a halted vehicle and covering a withdrawal): {@code smokePuffs} spheres of {@code smokeRadius} across
 * the bearing at {@code smokeDist}, {@code smokeSpacing} apart, centred {@code smokeLift} over the ground, gone after {@code smokeLife}
 * ticks. A line of sight through any live sphere is blocked ({@link #blocks}); the game side wraps its block ray with it
 * ({@link GroundSmokeSight}), the bench does the same for its own sense and for the armed targets' fire. Top-level class, no Minecraft types.
 */
public final class GroundSmokeField {
	public static final int MAX = 48;
	private final double[] cx = new double[MAX], cy = new double[MAX], cz = new double[MAX], r = new double[MAX];
	private final long[] until = new long[MAX];
	private int n;
	/** Current tick (set once per tick by the owner); spheres with {@code until < now} are ignored. */
	public long now;
	/** Report: screens laid, line checks that a sphere blocked. */
	public long screens, blockedRays;

	public void setTick(long t) {
		now = t;
	}

	/** One sphere (the oldest replaced when full). */
	public void add(double x, double y, double z, double radius, long untilTick) {
		int slot = -1, oldest = -1;
		for (int i = 0; i < n && slot < 0; i++) {
			if (until[i] < now) slot = i;
			else if (oldest < 0 || until[i] < until[oldest]) oldest = i;
		}
		if (slot < 0) slot = n < MAX ? n++ : oldest;
		cx[slot] = x;
		cy[slot] = y;
		cz[slot] = z;
		r[slot] = radius;
		until[slot] = untilTick;
	}

	/**
	 * Lays one screen from a hull at (x, z) whose ground is {@code groundY}, toward nav heading {@code heading} (0 = +Z); the puff ground
	 * heights come from {@code sight} where it knows them (a screen on a slope), else {@code groundY}. Returns the puff count.
	 */
	public int screen(GroundSight sight, double x, double groundY, double z, double heading, GroundTacRules rules) {
		double fx = Math.sin(heading), fz = Math.cos(heading);
		double rx = fz, rz = -fx;
		int k = Math.max(1, rules.smokePuffs);
		for (int i = 0; i < k; i++) {
			double off = (i - (k - 1) * 0.5) * rules.smokeSpacing;
			double px = x + fx * rules.smokeDist + rx * off, pz = z + fz * rules.smokeDist + rz * off;
			double g = sight == null ? Double.NaN : sight.ground(px, pz);
			if (Double.isNaN(g)) g = groundY;
			add(px, g + rules.smokeLift, pz, rules.smokeRadius, now + rules.smokeLife);
		}
		screens++;
		return k;
	}

	/** True when the segment a → b passes through a live sphere. */
	public boolean blocks(double ax, double ay, double az, double bx, double by, double bz) {
		double dx = bx - ax, dy = by - ay, dz = bz - az, l2 = dx * dx + dy * dy + dz * dz;
		for (int i = 0; i < n; i++) {
			if (until[i] < now) continue;
			double px = cx[i] - ax, py = cy[i] - ay, pz = cz[i] - az;
			double t = l2 < 1.0e-9 ? 0.0 : (px * dx + py * dy + pz * dz) / l2;
			t = t < 0.0 ? 0.0 : t > 1.0 ? 1.0 : t;
			double ex = px - dx * t, ey = py - dy * t, ez = pz - dz * t;
			if (ex * ex + ey * ey + ez * ez < r[i] * r[i]) {
				blockedRays++;
				return true;
			}
		}
		return false;
	}

	/** Live spheres. */
	public int live() {
		int c = 0;
		for (int i = 0; i < n; i++) if (until[i] >= now) c++;
		return c;
	}

	/** Expiry tick of sphere slot i ({@code i < count()}); the FX side re-emits particles on slots with {@code until(i) >= now}. */
	public long until(int i) {
		return i < n ? until[i] : -1;
	}

	public int count() {
		return n;
	}

	public double x(int i) {
		return cx[i];
	}

	public double y(int i) {
		return cy[i];
	}

	public double z(int i) {
		return cz[i];
	}

	public double radius(int i) {
		return r[i];
	}

	public void clear() {
		n = 0;
	}
}
