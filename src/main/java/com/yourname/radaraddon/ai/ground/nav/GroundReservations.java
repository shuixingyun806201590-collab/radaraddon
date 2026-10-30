package com.yourname.radaraddon.ai.ground.nav;

/**
 * Position reservations of the AI vehicles of one world (PL-007 L4 "位置预约防互撞"): each vehicle publishes, after every local
 * decision, the trajectory it chose as samples {@code dt} seconds apart from the tick of the decision; the local layer of every other
 * vehicle reads them through {@link #posAt} when it checks a candidate against a FRIEND contact, so two tanks never plan through the same
 * place at the same time. Beyond the last sample a vehicle is assumed to stop there. Slots are the contact ids (0..{@code capacity}-1).
 */
public final class GroundReservations {
	public static final int SAMPLES = 24;
	public final int capacity;
	private final double[] sx, sz;
	private final long[] tick;
	private final double[] dt;
	private final int[] count, priority;
	private final boolean[] active;
	/** Route-ahead corridor per slot: up to PATH points along the vehicle's intended path, and its heading. */
	public static final int PATH = 12;
	private final double[] pathX, pathZ, heading;
	private final int[] pathCount;

	public GroundReservations(int capacity) {
		this.capacity = capacity;
		sx = new double[capacity * SAMPLES];
		sz = new double[capacity * SAMPLES];
		tick = new long[capacity];
		dt = new double[capacity];
		count = new int[capacity];
		priority = new int[capacity];
		active = new boolean[capacity];
		pathX = new double[capacity * PATH];
		pathZ = new double[capacity * PATH];
		heading = new double[capacity];
		pathCount = new int[capacity];
	}

	/** Publishes the vehicle's intended path ahead (≤ PATH points) and its heading; lower-priority vehicles keep out of it when closing. */
	public void publishPath(int id, double h, double[] xs, double[] zs, int n) {
		if (id < 0 || id >= capacity) return;
		if (n > PATH) n = PATH;
		System.arraycopy(xs, 0, pathX, id * PATH, n);
		System.arraycopy(zs, 0, pathZ, id * PATH, n);
		heading[id] = h;
		pathCount[id] = n;
	}

	public double heading(int id) {
		return heading[id];
	}

	/** True when (x, z) is within radius of any published path point of slot id. */
	public boolean pathNear(int id, double x, double z, double radius) {
		if (id < 0 || id >= capacity) return false;
		int n = pathCount[id], base = id * PATH;
		double r2 = radius * radius;
		for (int i = 0; i < n; i++) {
			double dx = pathX[base + i] - x, dz = pathZ[base + i] - z;
			if (dx * dx + dz * dz < r2) return true;
		}
		return false;
	}

	/** Publishes {@code n} samples (≤ SAMPLES) for slot {@code id} decided at {@code atTick}. */
	public void publish(int id, int prio, long atTick, double stepSeconds, double[] xs, double[] zs, int n) {
		if (id < 0 || id >= capacity) return;
		if (n > SAMPLES) n = SAMPLES;
		System.arraycopy(xs, 0, sx, id * SAMPLES, n);
		System.arraycopy(zs, 0, sz, id * SAMPLES, n);
		tick[id] = atTick;
		dt[id] = stepSeconds;
		count[id] = n;
		priority[id] = prio;
		active[id] = n > 0;
	}

	public void release(int id) {
		if (id >= 0 && id < capacity) {
			active[id] = false;
			pathCount[id] = 0;
		}
	}

	public boolean active(int id) {
		return id >= 0 && id < capacity && active[id];
	}

	public int priority(int id) {
		return priority[id];
	}

	/**
	 * Reserved position of slot {@code id} at {@code seconds} after {@code nowTick} into out[0..1]; false when the slot is empty or stale
	 * (older than 3 s).
	 */
	public boolean posAt(int id, long nowTick, double seconds, double[] out) {
		if (!active(id)) return false;
		double age = (nowTick - tick[id]) * 0.05;
		if (age > 3.0) return false;
		double t = (age + seconds) / dt[id];
		int n = count[id], base = id * SAMPLES;
		if (t <= 0.0) {
			out[0] = sx[base];
			out[1] = sz[base];
			return true;
		}
		int i = (int) t;
		if (i >= n - 1) {
			out[0] = sx[base + n - 1];
			out[1] = sz[base + n - 1];
			return true;
		}
		double f = t - i;
		out[0] = sx[base + i] + (sx[base + i + 1] - sx[base + i]) * f;
		out[1] = sz[base + i] + (sz[base + i + 1] - sz[base + i]) * f;
		return true;
	}
}
