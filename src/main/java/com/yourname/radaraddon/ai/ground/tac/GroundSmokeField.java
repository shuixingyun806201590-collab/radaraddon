package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-11: smoke screens on the field (pure; the bench's model of the mod's smoke clouds). A screen is what the tank's smoke grenade
 * launchers throw (doctrine: a salvo lands a wall some 25–30 m in front of the turret toward the threat — masking a halted vehicle and
 * covering a withdrawal): {@code smokePuffs} clouds across the bearing at {@code smokeDist}, {@code smokeSpacing} apart. Each cloud is
 * the game's {@code OpticalSmokeVolume} (user 11-02: the AI throws the mod's own smoke grenades, {@code SmokelauncherammogoEntity}):
 * it bursts {@code smokeDelay} ticks after the launch, centred {@code smokeLift} over the ground, grows from 25 % to {@code smokeRadius}
 * over {@link #grow} ticks, fades over the last {@link #fade}, lives {@code smokeLife}; a line's optical depth is the chord inside times
 * {@link #coeff} (visible band), summed over clouds, and the line is blocked when exp(−depth) &lt; {@link #block} ({@link #blocks}).
 * In the game the AI asks the real field ({@code GroundOpticalSight} → {@code OpticalObscurants.transmission}); the bench uses this one
 * for its own sense and for the armed targets' fire. Top-level class, no Minecraft types.
 */
public final class GroundSmokeField {
	public static final int MAX = 48;
	/** The game cloud's growth / fade (ticks), visible-band extinction per metre and the transmission under which a line is blocked. */
	public double grow = 60.0, fade = 40.0, coeff = 0.45, block = 0.1;
	private final double[] cx = new double[MAX], cy = new double[MAX], cz = new double[MAX], r = new double[MAX];
	private final long[] born = new long[MAX], until = new long[MAX];
	private int n;
	/** Current tick (set once per tick by the owner); spheres with {@code until < now} are ignored. */
	public long now;
	/** Report: screens laid, line checks that a sphere blocked. */
	public long screens, blockedRays;

	public void setTick(long t) {
		now = t;
	}

	/** One cloud bursting at {@code bornTick} (the oldest replaced when full). */
	public void add(double x, double y, double z, double radius, long bornTick, long untilTick) {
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
		born[slot] = bornTick;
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
			add(px, g + rules.smokeLift, pz, rules.smokeRadius, now + rules.smokeDelay, now + rules.smokeDelay + rules.smokeLife);
		}
		screens++;
		return k;
	}

	/** True when the clouds cut the segment a → b to under {@link #block} transmission (the game's OpticalSmokeVolume depth). */
	public boolean blocks(double ax, double ay, double az, double bx, double by, double bz) {
		double dx = bx - ax, dy = by - ay, dz = bz - az, len = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (len < 1.0e-9) return false;
		double nx = dx / len, ny = dy / len, nz = dz / len, depth = 0.0, limit = -Math.log(block);
		for (int i = 0; i < n; i++) {
			if (now < born[i] || now >= until[i]) continue;
			double rad = r[i] * Math.min(1.0, 0.25 + (now - born[i]) / grow);
			double f = Math.min(1.0, (until[i] - now) / fade);
			double rx = ax - cx[i], ry = ay - cy[i], rz = az - cz[i];
			double proj = rx * nx + ry * ny + rz * nz, disc = proj * proj - (rx * rx + ry * ry + rz * rz) + rad * rad;
			if (disc <= 0.0) continue;
			double root = Math.sqrt(disc);
			double inside = Math.max(0.0, Math.min(len, -proj + root) - Math.max(0.0, -proj - root));
			depth += inside * coeff * f;
			if (depth > limit) {
				blockedRays++;
				return true;
			}
		}
		return false;
	}

	/** Live spheres. */
	public int live() {
		int c = 0;
		for (int i = 0; i < n; i++) if (until[i] > now) c++;
		return c;
	}

	/** Burst tick of cloud slot i ({@code i < count()}). */
	public long born(int i) {
		return i < n ? born[i] : -1;
	}

	/** Expiry tick of cloud slot i ({@code i < count()}). */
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
