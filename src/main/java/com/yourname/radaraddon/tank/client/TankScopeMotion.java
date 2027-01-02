package com.yourname.radaraddon.tank.client;

/**
 * Smooth critically damped camera glide + HUD fade for tank gunner sight (modeled on {@code FlightPhotoMotion}).
 * Supports BOTH hold-Shift (hold to zoom in, release to return) AND tap-Shift (short press toggles latched sight).
 */
public final class TankScopeMotion {

	private static final double TRANSITION_NANOS = 420_000_000.0;
	private static final double DAMPING_NANOS = 55_000_000.0;
	private static final double END = response(TRANSITION_NANOS / DAMPING_NANOS);
	private static final long TAP_MAX_NANOS = 240_000_000L;

	private long pressedAt, transitionAt;
	private boolean holding, latched, wasLatched, engaged;
	private double startBlend;

	public void reset() {
		holding = latched = wasLatched = engaged = false;
		pressedAt = transitionAt = 0L;
		startBlend = 0.0;
	}

	/** Update from Shift key physical hold state (called each client tick). */
	public void updateHold(boolean held, long now) {
		if (held && !holding) {
			holding = true;
			pressedAt = now;
			wasLatched = latched;
			setEngaged(true, now);
		} else if (!held && holding) {
			holding = false;
			if (now - pressedAt < TAP_MAX_NANOS) {
				latched = !wasLatched;
				setEngaged(latched, now);
			} else {
				latched = false;
				setEngaged(false, now);
			}
		}
	}

	/** Explicit tap toggle (e.g. T optic key). */
	public void toggleTap(long now) {
		holding = false;
		latched = !engaged;
		setEngaged(latched, now);
	}

	public void forceEngaged(boolean on, long now) {
		holding = false;
		latched = on;
		setEngaged(on, now);
	}

	private void setEngaged(boolean on, long now) {
		if (engaged == on) {
			return;
		}
		startBlend = blend(now);
		engaged = on;
		transitionAt = now;
	}

	public boolean engaged() {
		return engaged;
	}

	public double blend(long now) {
		long elapsed = now - transitionAt;
		if (elapsed <= 0L) {
			return startBlend;
		}
		if (elapsed >= TRANSITION_NANOS) {
			return engaged ? 1.0 : 0.0;
		}
		double u = response(elapsed / DAMPING_NANOS) / END;
		return startBlend + ((engaged ? 1.0 : 0.0) - startBlend) * u;
	}

	private static double response(double t) {
		return 1.0 - (1.0 + t) * Math.exp(-t);
	}
}
