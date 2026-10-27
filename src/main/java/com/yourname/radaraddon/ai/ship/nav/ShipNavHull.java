package com.yourname.radaraddon.ai.ship.nav;

import com.yourname.radaraddon.ai.ship.ShipHelmModel;

/**
 * What the navigation needs to know about one hull: its bounding radius and draft (m), cruise speed (m/s), the pivot the brain may
 * command, the astern speed it may order, and the helm constants ({@link ShipHelmModel}, parameters only, never stepped here) from which
 * the turning and stopping ability are derived.
 * <ul>
 * <li>{@link #turnRadius()}: the helm model's steady yaw rate is {@code 0.8 * pivot * min(1, v / 20)}, so below 20 m/s the radius is
 * {@code 25 / pivotMax} whatever the speed (83 m at pivot 0.3, 208 m at TAOV's saved 0.12) and grows with speed above 20 m/s; the route
 * planner fillets corners with the radius at cruise speed, the largest the ship will use.</li>
 * <li>{@link #stopDistance(double)} / {@link #brakeDistance(double, double)} integrate the thrust smoothing (rate {@code accRate},
 * limit {@code maxAcc}): xgetl's 1.5 m/s² cap and 4.5 s time constant make a crash stop from 10 m/s about 34 m and a coast-down to
 * half speed about 60 m, which is why the follower brakes early and the guard looks that far ahead.</li>
 * <li>{@code margin} is the planning clearance added to the radius (10 m: one map cell plus the helm's lag at cruise); the mutation
 * demonstration in the test zeroes it.</li>
 * </ul>
 */
public final class ShipNavHull {
	public final ShipHelmModel helm;
	public double radius = 20, draft = 8, cruise = 10, pivotMax = 0.3, reverse = 4, margin = 10;

	public ShipNavHull(ShipHelmModel helm) {
		this.helm = helm;
	}

	/** xgetl: TAOV saved helm limits, cruise 10 m/s, draft 8 (card section 2), pivot 0.3 as SH-1 will command it. */
	public static ShipNavHull xgetl(double radius) {
		ShipNavHull h = new ShipNavHull(ShipHelmModel.xgetl());
		h.radius = radius;
		return h;
	}

	/** Planning clearance: hull radius plus margin. */
	public double clearance() {
		return radius + margin;
	}

	/** Largest steady yaw rate (rad/s) available at speed v (at least the rate at 1 m/s so a slow ship still gets a turn order). */
	public double yawMax(double v) {
		double s = Math.abs(v) < 1.0 ? 1.0 : Math.abs(v);
		return helm.steadyYawRate(pivotMax, s);
	}

	/** Steady turn radius at cruise speed: the widest arc the hull draws on its own route. */
	public double turnRadius() {
		double w = helm.steadyYawRate(pivotMax, cruise);
		return w < 1.0e-6 ? 1.0e6 : cruise / w;
	}

	/** Pivot order that holds yaw rate w at speed v, clamped to the allowed pivot. */
	public double pivotFor(double w, double v) {
		double s = Math.abs(v) < 1.0 ? 1.0 : Math.abs(v);
		return ShipNavMath.clampAbs(helm.pivotFor(w, s), pivotMax);
	}

	/** Distance (m) to come to rest from speed v with full astern ordered (the helm's thrust smoothing integrated at 0.1 s). */
	public double stopDistance(double v) {
		return runDown(v, -reverse, 0.0);
	}

	/** Distance (m) to slow from v0 to v1 (v1 < v0) with thrust v1 ordered, i.e. without going astern. */
	public double brakeDistance(double v0, double v1) {
		if (v1 >= v0) return 0.0;
		return runDown(v0, v1, v1 + 0.15);
	}

	private double runDown(double v, double order, double until) {
		double lerp = v, d = 0.0, dt = 0.1;
		for (int i = 0; i < 1200 && v > until; i++) {
			lerp += ShipNavMath.clampAbs(helm.accRate * (order - lerp), helm.maxAcc) * dt;
			v += helm.fwdThrustDrive * (lerp - v) * dt;
			if (v < 0.0) v = 0.0;
			d += v * dt;
		}
		return d;
	}
}
