package com.yourname.radaraddon.limb;

/**
 * LIMB-14 (user 11-19 「全都是直接瞬移的 不像是每个关节在运动」「这个动画效果太刻意了 很像是预制的」): a tentacle's joints follow
 * their targets each as a critically damped spring (SmoothDamp, Game Programming Gems 4 §1.10: no overshoot, stable at any
 * step), never faster than the order's speed - they gather speed and ease in instead of turning at one speed and stopping
 * dead, and a joint further out answers a little later (its time constant grows toward the tip), so a move runs out along
 * the arm. The server and every client run the same one on the same targets (LimbJointsPacket carries the speed), so the
 * drawn arm is the one that collides. Pure; top-level class.
 */
public final class LimbJointSmooth implements LimbJointFollower {
	/** Time constants (s): the base joint, the tip joint, at the order speed {@link #SPEED_REF}; faster orders shorten them. */
	public static final double T_BASE = 0.10, T_TIP = 0.22, SPEED_REF = 150.0, T_MIN = 0.04;
	/** One server / client tick (s). */
	public static final double DT = 0.05;

	private double[] x, v;

	/** Holds {@code n} joints already (else {@link #reset}). */
	public boolean ready(int n) {
		return x != null && x.length == n;
	}

	/** Starts from {@code at} (degrees), at rest. */
	public void reset(double[] at) {
		x = at.clone();
		v = new double[at.length];
	}

	/** Joint {@code i} stopped at {@code at} (a limit, an obstacle): there, at rest. */
	public void pin(int i, double at) {
		x[i] = at;
		v[i] = 0.0;
	}

	/** Joint {@code i}'s speed now (deg/s). */
	public double speed(int i) {
		return v[i];
	}

	/** Current angles (copy). */
	public double[] values() {
		return x.clone();
	}

	/** One tick toward {@code target} (degrees; missing / NaN: hold), at most {@code speed} deg/s; returns the new angles. */
	public double[] step(double[] target, double speed) {
		int n = x.length;
		double cap = Double.isFinite(speed) && speed > 0.0 ? speed : SPEED_REF;
		double scale = cap > SPEED_REF ? SPEED_REF / cap : 1.0;
		for (int i = 0; i < n; i++) {
			double to = target != null && i < target.length && Double.isFinite(target[i]) ? target[i] : x[i];
			double k = n <= 1 ? 0.0 : (double) i / (n - 1);
			double t = Math.max(T_MIN, (T_BASE + (T_TIP - T_BASE) * k) * scale);
			damp(i, to, t, cap);
		}
		return x.clone();
	}

	private void damp(int i, double to, double smoothTime, double maxSpeed) {
		double omega = 2.0 / smoothTime;
		double w = omega * DT;
		double exp = 1.0 / (1.0 + w + 0.48 * w * w + 0.235 * w * w * w);
		double max = maxSpeed * smoothTime;
		double change = Math.max(-max, Math.min(max, x[i] - to));
		double goal = x[i] - change;
		double temp = (v[i] + omega * change) * DT;
		double nv = (v[i] - omega * temp) * exp;
		double out = goal + (change + temp) * exp;
		if (to - x[i] > 0.0 == out > to) {
			// past the target: onto it, at rest
			out = to;
			nv = 0.0;
		}
		// never faster than the order's speed
		double lim = maxSpeed * DT;
		if (Math.abs(out - x[i]) > lim) {
			out = x[i] + Math.copySign(lim, out - x[i]);
			nv = Math.copySign(Math.min(Math.abs(nv), maxSpeed), nv);
		}
		v[i] = nv;
		x[i] = out;
	}
}
