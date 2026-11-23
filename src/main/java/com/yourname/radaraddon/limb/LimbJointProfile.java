package com.yourname.radaraddon.limb;

/**
 * LIMB-IK2 P0-B (plan 2026-11-23 §3 P0-B; user 11-23 「机械触手这些需要继续升级」): a tentacle's joints, each with its own angular
 * speed, under an acceleration and jerk limit with a braking distance - they gather speed, cruise at most at the order's
 * speed, start braking where that brings them to rest on the target, and settle, with no step in angular speed (LIMB-14's
 * {@link LimbJointSmooth} went from rest to the speed cap in one tick and ran at the cap's flat edge). The order's speed is
 * a cap, not the speed each tick; the acceleration grows with it ({@link #ACCEL_TIME} to reach it), a joint further out a
 * little gentler ({@link #TIP_ACCEL}: a move runs out along the arm). Units: degrees, seconds; one step is one tick
 * ({@link #DT}). The server and every client run the same one on the same targets (as LimbJointSmooth). Same calls as
 * LimbJointSmooth (LimbBaseBlockEntity picks one by LimbTentacleConfig). Pure; top-level class.
 */
public final class LimbJointProfile implements LimbJointFollower {
	/** One server / client tick (s). */
	public static final double DT = 0.05;
	/** Seconds from rest to the order's speed at the base joint (the acceleration is speed / ACCEL_TIME). */
	public static final double ACCEL_TIME = Double.parseDouble(System.getProperty("limb.ik2.accel", "0.12"));
	/** The tip joint's acceleration against the base joint's (in between: along the arm). */
	public static final double TIP_ACCEL = 0.6;
	/** Seconds for the acceleration to build up from 0 to its limit (the jerk limit is accel / JERK_TIME). */
	public static final double JERK_TIME = Double.parseDouble(System.getProperty("limb.ik2.jerk", "0.06"));
	/** The speed used when the order gives none (deg/s). */
	public static final double SPEED_REF = 150.0;
	/** Braking is planned at this share of the acceleration (the rest is headroom for the jerk limit's ramp: no overshoot). */
	public static final double BRAKE = Double.parseDouble(System.getProperty("limb.ik2.brake", "0.6"));
	/** Near the target the wanted speed falls off with the distance (1/s): it closes in without ringing. */
	public static final double APPROACH = Double.parseDouble(System.getProperty("limb.ik2.approach", "10.0"));
	/** On the target, at rest, within this (degrees; deg/s at a tick). */
	public static final double SETTLE = 0.02;

	/** A missed tick keeps a joint's speed while the servo is within this of the follower (degrees). */
	public static final double RESUME_OFF = 2.0;
	/** The shortest ramp (s), for the fastest orders. */
	public static final double ACCEL_TIME_MIN = 0.10;

	private double[] x, v, a;
	private double jerkTime = JERK_TIME;

	/** Holds {@code n} joints already (else {@link #reset}). */
	public boolean ready(int n) {
		return x != null && x.length == n;
	}

	/** Starts from {@code at} (degrees), at rest. */
	public void reset(double[] at) {
		x = at.clone();
		v = new double[at.length];
		a = new double[at.length];
	}

	/**
	 * Ticks were missed (LIMB-IK2 container run: the client's game time jumped on the server's time sync and the follower
	 * started again at rest - a step in speed every few seconds): from the servo's angles, keeping each joint's speed and
	 * acceleration unless the servo was put more than {@link #RESUME_OFF} away (then that joint at rest).
	 */
	@Override
	public void resume(double[] at) {
		for (int i = 0; i < x.length && i < at.length; i++) {
			if (Math.abs(at[i] - x[i]) > RESUME_OFF) {
				v[i] = 0.0;
				a[i] = 0.0;
			}
			x[i] = at[i];
		}
	}

	/** Joint {@code i} stopped at {@code at} (a limit, an obstacle): there, at rest. */
	public void pin(int i, double at) {
		x[i] = at;
		v[i] = 0.0;
		a[i] = 0.0;
	}

	/** Joint {@code i}'s angular speed now (deg/s). */
	public double speed(int i) {
		return v[i];
	}

	/** Joint {@code i}'s angular acceleration over the last tick (deg/s²). */
	public double accel(int i) {
		return a[i];
	}

	/** Current angles (copy). */
	public double[] values() {
		return x.clone();
	}

	/** One tick toward {@code target} (degrees; missing / NaN: hold), at most {@code speed} deg/s; returns the new angles. */
	public double[] step(double[] target, double speed) {
		int n = x.length;
		double cap = Double.isFinite(speed) && speed > 0.0 ? speed : SPEED_REF;
		// a faster order (a strike) also gathers its speed sooner: the ramp shortens as LimbJointSmooth's time constants did
		double ramp = Math.max(ACCEL_TIME_MIN, ACCEL_TIME * Math.min(1.0, SPEED_REF / cap));
		jerkTime = JERK_TIME * ramp / ACCEL_TIME;
		for (int i = 0; i < n; i++) {
			double to = target != null && i < target.length && Double.isFinite(target[i]) ? target[i] : x[i];
			double k = n <= 1 ? 0.0 : (double) i / (n - 1);
			double acc = cap / ramp * (1.0 + (TIP_ACCEL - 1.0) * k);
			joint(i, to, cap, acc, APPROACH * Math.sqrt(Math.max(1.0, cap / SPEED_REF)));
		}
		return x.clone();
	}

	/**
	 * One joint one tick. The speed it wants: toward the target, at most {@code vmax}, at most what braking at {@code acc}
	 * stops on the target from (sqrt(2 acc d), one tick early: the discrete step brakes after it moved); the acceleration
	 * toward that speed within ±{@code acc}, its change within the jerk limit - except when braking must bite harder than
	 * the jerk limit lets it (then the acceleration the stop needs, still within ±{@code acc}: never past the target).
	 */
	private void joint(int i, double to, double vmax, double acc, double approach) {
		double e = to - x[i];
		if (Math.abs(e) < SETTLE && Math.abs(v[i]) < SETTLE / DT) {
			x[i] = to;
			v[i] = 0.0;
			a[i] = 0.0;
			return;
		}
		double d = Math.max(0.0, Math.abs(e) - Math.abs(v[i]) * DT);
		double want = Math.copySign(Math.min(Math.min(vmax, Math.sqrt(2.0 * acc * BRAKE * d)), approach * Math.abs(e)), e);
		double aim = Math.max(-acc, Math.min(acc, (want - v[i]) / DT));
		double jerk = acc / jerkTime * DT;
		double ai = Math.max(a[i] - jerk, Math.min(a[i] + jerk, aim));
		// braking: moving toward the target with no more room than the stop at full acceleration needs - the stop wins
		boolean toward = v[i] * e > 0.0;
		if (toward && v[i] * v[i] >= 2.0 * acc * BRAKE * Math.abs(e) && Math.abs(aim) > Math.abs(ai) && aim * v[i] < 0.0) {
			ai = aim;
		}
		double nv = v[i] + ai * DT;
		if (Math.abs(nv) > vmax) {
			nv = Math.copySign(vmax, nv);
			ai = (nv - v[i]) / DT;
		}
		double nx = x[i] + 0.5 * (v[i] + nv) * DT;
		a[i] = ai;
		v[i] = nv;
		x[i] = nx;
	}
}
