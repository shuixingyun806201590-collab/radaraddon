package com.yourname.radaraddon.ai.ground;

/**
 * Capability table of one AI tracked vehicle (PL-007 section 6 interface contract; the single source of truth for both the drive layer
 * L1 and the navigation layers L2–L4). <b>Owned by GV-1 (branch feat/gv1-drive)</b>, which identifies the real numbers with the
 * WheelVehicleSolver closed loop.
 * <p><b>TODO(GV-1): this file is GV-2's placeholder.</b> When merging feat/gv1-drive, keep GV-1's version; GV-2 (ai/ground/nav) only
 * calls the methods below with the signatures and units as written here (registered in PL-007 section 6). Placeholder numbers come from
 * the TR-3 / TR-4 cards: 30° ramp climbed at the default acceleration, one-block step assist, 15° side slope tested, 2 m/s² default
 * acceleration, a 7 x 3.5 m hull.
 * <p>Units: metres, seconds, radians. Heading convention of the nav package: {@code atan2(dx, dz)}, forward = (sin h, cos h);
 * curvature is positive when the heading increases.
 */
public final class GroundModel {
	/** Top ground speed per gear (gear 0 = reverse, 1..gears forward); the nav layers use {@link #maxSpeed()} for planning. */
	public final double[] gearSpeeds;
	/** Acceleration (m/s²) the drive can hold on flat ground, and the braking deceleration (m/s²). */
	public final double accel, brakeDecel;
	/** Yaw rate (rad/s) of a pivot turn at standstill; {@link #pivotRate(double)} reduces it with speed. */
	public final double pivotRateStill;
	/** Steepest grade climbed straight up (deg), highest step driven over (blocks), steepest side slope driven along (deg). */
	public final double maxClimbSlopeDeg, maxStepBlocks, maxSideSlopeDeg;
	/** Deepest water driven through (blocks of water above the floor). */
	public final double fordDepth;
	/** Hull box (m): length along the heading, width across, height above the ground. */
	public final double length, width, height;
	/** Lateral acceleration (m/s²) the hull is allowed in a turn: {@link #turnRadius(double)} is {@code v² / lateralAccel}. */
	public final double lateralAccel;

	public GroundModel(double[] gearSpeeds, double accel, double brakeDecel, double pivotRateStill, double maxClimbSlopeDeg,
			double maxStepBlocks, double maxSideSlopeDeg, double fordDepth, double length, double width, double height, double lateralAccel) {
		this.gearSpeeds = gearSpeeds;
		this.accel = accel;
		this.brakeDecel = brakeDecel;
		this.pivotRateStill = pivotRateStill;
		this.maxClimbSlopeDeg = maxClimbSlopeDeg;
		this.maxStepBlocks = maxStepBlocks;
		this.maxSideSlopeDeg = maxSideSlopeDeg;
		this.fordDepth = fordDepth;
		this.length = length;
		this.width = width;
		this.height = height;
		this.lateralAccel = lateralAccel;
	}

	/**
	 * TODO(GV-1): placeholder numbers until the drive layer's identification lands (TR-3: 30° ramp, 1-block step, 2 m/s²; TR-4: 15° side
	 * slope tested, 20° assumed as the limit; reverse 4 m/s, top gear 12 m/s; pivot 0.6 rad/s per TR-1's skid steer).
	 */
	public static GroundModel placeholder() {
		return new GroundModel(new double[] { 4.0, 2.0, 3.5, 5.5, 8.0, 10.0, 12.0 }, 2.0, 4.0, 0.6, 31.0, 1.0, 20.0, 1.0, 7.0, 3.5, 2.6, 2.5);
	}

	/** Top speed of a gear (0 = reverse). */
	public double maxSpeed(int gear) {
		if (gear < 0) gear = 0;
		if (gear >= gearSpeeds.length) gear = gearSpeeds.length - 1;
		return gearSpeeds[gear];
	}

	/** Top forward speed (highest gear). */
	public double maxSpeed() {
		return gearSpeeds[gearSpeeds.length - 1];
	}

	/** Top reverse speed (positive number). */
	public double maxReverse() {
		return gearSpeeds[0];
	}

	/** Yaw rate available at ground speed v (m/s): the pivot rate at standstill, falling to a third of it at top speed. */
	public double pivotRate(double speed) {
		double v = Math.abs(speed), top = maxSpeed();
		double f = top <= 0.0 ? 1.0 : 1.0 - 0.667 * Math.min(1.0, v / top);
		return pivotRateStill * f;
	}

	/** Smallest turn radius (m) at ground speed v: 0 at standstill (pivot), else bounded by the lateral acceleration and the yaw rate. */
	public double turnRadius(double speed) {
		double v = Math.abs(speed);
		if (v < 0.05) return 0.0;
		double rLat = v * v / lateralAccel;
		double rYaw = v / Math.max(1.0e-6, pivotRate(v));
		return Math.max(rLat, rYaw);
	}

	public double tanClimb() {
		return Math.tan(Math.toRadians(maxClimbSlopeDeg));
	}

	public double tanSide() {
		return Math.tan(Math.toRadians(maxSideSlopeDeg));
	}
}
