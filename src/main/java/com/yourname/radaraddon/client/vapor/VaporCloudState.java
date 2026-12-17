package com.yourname.radaraddon.client.vapor;

/**
 * Client-thread transition between worker-produced condensation clouds. Render sampling is allocation-free and uses the
 * same double partial-tick clock as the aircraft's rendering. A running transition is materialised only if a newer result
 * arrives before it finishes; ordinary four-tick updates retain their immutable predecessor without copying its grid.
 */
public final class VaporCloudState {
	public static final double TRANSITION_TICKS = 4.0;
	private VaporAeroResult result;
	private VaporCloudField from, to = VaporCloudField.empty();
	private double started;
	private boolean fadingOut;

	/**
	 * Accept a completed worker result at the current displayed tick (world tick minus one). Repeated acceptance of the
	 * same object does not restart interpolation. A changed part, scan origin, aero frame or grid fades in from clear air;
	 * density from a different coordinate system must never be reinterpreted as the new aircraft's cloud.
	 */
	public void accept(VaporAeroResult next, double shownTick) {
		if (next == null || !Double.isFinite(shownTick) || !validAxes(next)) { clear(); return; }
		if (next == result) return;
		VaporCloudField target = next.cloudField;
		if (target.nx < 2 || target.ny < 2 || target.nz < 2) { clear(); return; }
		boolean compatible = result != null && shownTick >= started && result.mainKey == next.mainKey
				&& result.mainVersion == next.mainVersion && sameAxes(result, next) && to.sameGrid(target);
		from = compatible ? VaporCloudField.blended(from, to, blend(shownTick)) : null;
		to = target;
		result = next;
		started = shownTick;
		fadingOut = false;
	}

	/**
	 * Stop condensation smoothly when the conditions no longer submit aero jobs. Retain the source result identity, so
	 * repeatedly accepting that stale result cannot resurrect its last nonzero cloud. Repeated fade requests are harmless;
	 * a genuinely new worker result may subsequently transition back in through {@link #accept}.
	 */
	public void fadeOut(double shownTick) {
		if (result == null || fadingOut) return;
		if (!Double.isFinite(shownTick)) { clear(); return; }
		from = VaporCloudField.blended(from, to, blend(shownTick));
		to = to.cleared();
		started = shownTick;
		fadingOut = true;
	}

	/** Target grid and bounds; it may have zero density while the previous cloud is still fading out. */
	public VaporCloudField field() { return to; }
	public VaporAeroResult result() { return result; }

	/** Smooth interpolation weight, calculated before any conversion to float. */
	public double blend(double shownTick) {
		if (result == null || !Double.isFinite(shownTick)) return 0;
		double u = Math.max(0, Math.min(1, (shownTick - started) / TRANSITION_TICKS));
		return u * u * (3 - 2 * u);
	}

	/** Trilinear spatial sampling plus continuous temporal interpolation, all in the current aero frame. */
	public float sample(double x, double y, double z, double shownTick) {
		if (result == null || !Double.isFinite(shownTick)) return 0;
		return sampleBlended(x, y, z, blend(shownTick));
	}

	/** One draw shares the same blend weight for density and shadow rays. */
	float sampleBlended(double x, double y, double z, double a) {
		float before = a >= 1 || from == null ? 0 : from.sample(x, y, z);
		float after = a <= 0 ? 0 : to.sample(x, y, z);
		return (float) (before * (1 - a) + after * a);
	}

	/** Unlike field().isEmpty(), this retains a previous nonzero cloud throughout a transition to clear air. */
	public boolean visible(double shownTick) {
		if (result == null || !Double.isFinite(shownTick)) return false;
		double a = blend(shownTick);
		return a < 1 && from != null && !from.isEmpty() || a > 0 && !to.isEmpty();
	}

	/** Forget all fields on world/aircraft removal or invalid frame; no resource survives the aircraft. */
	public void clear() {
		result = null;
		from = null;
		to = VaporCloudField.empty();
		started = 0;
		fadingOut = false;
	}

	private static boolean validAxes(VaporAeroResult r) {
		return validAxis(r.ex) && validAxis(r.ey) && validAxis(r.ez)
				&& Math.abs(dot(r.ex, r.ey)) < 1e-3 && Math.abs(dot(r.ey, r.ez)) < 1e-3
				&& Math.abs(dot(r.ez, r.ex)) < 1e-3;
	}

	private static boolean validAxis(double[] axis) {
		return axis != null && axis.length == 3 && Double.isFinite(axis[0]) && Double.isFinite(axis[1])
				&& Double.isFinite(axis[2]) && Math.abs(dot(axis, axis) - 1) < 1e-3;
	}

	private static boolean sameAxes(VaporAeroResult a, VaporAeroResult b) {
		for (int i = 0; i < 3; i++) if (Math.abs(a.ex[i] - b.ex[i]) > 1e-6 || Math.abs(a.ey[i] - b.ey[i]) > 1e-6
				|| Math.abs(a.ez[i] - b.ez[i]) > 1e-6) return false;
		return true;
	}

	private static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }
}
