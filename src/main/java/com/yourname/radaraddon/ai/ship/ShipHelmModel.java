package com.yourname.radaraddon.ai.ship;

/**
 * A TAOV {@code ai_helm} hull on flat water, for the ship AI's offline simulations and tests (SH-1). Pure: no Minecraft types.
 * <p>Port of TAOV 0.7.21 {@code AIHelmForceInducer.aiHelmControl} + {@code HelmControlContext.update} (research branch
 * {@code research/taov-controlcraft-ai-20261025}, decompiled source): every physics step (TAOV steps at 60 Hz, ts = 0.01667)
 * <ul>
 * <li>the commands are smoothed: {@code lerpedThrust += clamp(accRate * (thrust - lerpedThrust), +-maxAcc) * ts}, the same for pivot with
 * the angular rate and limit;</li>
 * <li>forward force {@code fwdThrustDrive * (lerpedThrust - vFwd) * mass}: the hull runs at the smoothed thrust, so thrust is a target
 * forward speed (m/s);</li>
 * <li>yaw torque {@code rotPivotDrive * (coupled - wy) * I + rotDamp * wy * I}, {@code coupled = lerpedPivot * min(1, |vFwd| /
 * fwdCoupleRatio)}: pivot is a target yaw rate (rad/s) that only bites at speed (none dead in the water);</li>
 * <li>sideways drift is damped by {@code fwdDamp} (negative), the hull is held upright (not modelled: flat).</li>
 * </ul>
 * Heading convention: {@code heading = atan2(fwd.x, fwd.z)}; a positive pivot (ship-frame +y rate) turns +Z toward +X, i.e. raises the
 * heading. Whether the live hull agrees is checked at takeover (ShipHelmBridge measures the sign). Defaults are TAOV's
 * {@code HelmControlProperty}; a blueprint may carry its own (xgetl: cruise max acceleration 1.5, max angular acceleration 1.2).
 */
public final class ShipHelmModel {
	public static final double TS = 1.0 / 60.0;
	/** HelmControlProperty defaults. */
	public double rotDamp = -10, rotPivotDrive = 40, fwdThrustDrive = 40, fwdDamp = -6, fwdCoupleRatio = 20;
	public double accRate = 0.22, maxAcc = 12, angAccRate = 5, maxAngAcc = 2.8;

	/** State: position (x, z), heading (rad), forward and sideways speed (m/s), yaw rate (rad/s), the smoothed commands. */
	public double x, z, heading, vFwd, vSide, wy, lerpedThrust, lerpedPivot;

	public ShipHelmModel() {
	}

	/** xgetl's saved helm limits (cruise_max_acc 1.5, cruise_max_omega 1.2). */
	public static ShipHelmModel xgetl() {
		ShipHelmModel m = new ShipHelmModel();
		m.maxAcc = 1.5;
		m.maxAngAcc = 1.2;
		return m;
	}

	/** One physics step with the helm commands thrust (target forward speed) and pivot (target yaw rate). */
	public void step(double thrust, double pivot) {
		lerpedThrust += clamp(accRate * (thrust - lerpedThrust), maxAcc) * TS;
		lerpedPivot += clamp(angAccRate * (pivot - lerpedPivot), maxAngAcc) * TS;
		if (Double.isNaN(lerpedThrust)) lerpedThrust = 0;
		if (Double.isNaN(lerpedPivot)) lerpedPivot = 0;
		double coupled = lerpedPivot * Math.min(1.0, Math.abs(vFwd / fwdCoupleRatio));
		// per unit mass / inertia: the drives act on the error, the damps on the rate
		wy += (rotPivotDrive * (coupled - wy) + rotDamp * wy) * TS;
		vFwd += fwdThrustDrive * (lerpedThrust - vFwd) * TS;
		vSide += fwdDamp * vSide * TS;
		// the world velocity carries through the turn (forward = (sin h, cos h), side = (cos h, -sin h)); the side damp takes the slip out
		double s = Math.sin(heading), c = Math.cos(heading);
		double vx = s * vFwd + c * vSide, vz = c * vFwd - s * vSide;
		heading += wy * TS;
		s = Math.sin(heading);
		c = Math.cos(heading);
		vFwd = vx * s + vz * c;
		vSide = vx * c - vz * s;
		x += vx * TS;
		z += vz * TS;
	}

	/** One game tick (three physics steps at 60 Hz, as VS steps a 20 Hz tick). */
	public void tick(double thrust, double pivot) {
		for (int i = 0; i < 3; i++) step(thrust, pivot);
	}

	/** The steady yaw rate a pivot command gives at forward speed v: the drive balances the damp. */
	public double steadyYawRate(double pivot, double v) {
		double coupled = pivot * Math.min(1.0, Math.abs(v / fwdCoupleRatio));
		return rotPivotDrive * coupled / (rotPivotDrive - rotDamp);
	}

	/** The pivot command that holds yaw rate w at forward speed v (NaN-free; huge when v ~ 0, the caller clamps). */
	public double pivotFor(double w, double v) {
		double k = Math.min(1.0, Math.abs(v / fwdCoupleRatio));
		return w * (rotPivotDrive - rotDamp) / rotPivotDrive / Math.max(k, 1.0e-3);
	}

	static double clamp(double v, double lim) {
		return v > lim ? lim : v < -lim ? -lim : v;
	}
}
