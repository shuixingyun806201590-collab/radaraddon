package com.yourname.radaraddon.vehicle.wheel;

import java.util.Arrays;

/** One sample per server tick. History is world velocity BEFORE contact, never the rebound. */
public final class AircraftImpactEvaluator {
	public static final int WARMUP = 80, SPIKE_IMMUNITY = 50, COOLDOWN = 20, AIR_TICKS = 15;
	private final WheelVec[] history = new WheelVec[6];
	private final double[] normal = new double[6], speed = new double[6];
	private int next, count, immunity = WARMUP, airborne;
	private boolean high, armed, severeSlide;
	private double sink;

	public boolean armed() { return armed; }
	public boolean severeSlide() { return severeSlide; }
	public double sink() { return sink; }
	public int immunity() { return immunity; }

	private void disarm() {
		next = count = airborne = 0;
		high = armed = false;
	}

	public void reset() {
		immunity = WARMUP;
		sink = 0;
		severeSlide = false;
		disarm();
	}

	// A length or a normalized projection exactly at a threshold can round one ulp above it.
	private static boolean above(double value, double limit) {
		return value > Math.nextUp(limit);
	}

	/** Ground velocity is evaluated at contact, in the same frame for the entire history. */
	public AircraftImpact step(ImpactLimits limits, WheelVec prev, WheelVec curr, WheelVec groundNormal,
			WheelVec groundVelocity, double pitchDeg, double rollDeg, boolean weightOnWheels, boolean hullContact,
			boolean gearDeployed, boolean hasActivePilotOrAi, boolean eligibleAirframe, double aglMeters,
			double massKg, double dtSeconds) {
		sink = 0;
		severeSlide = false;
		if (prev == null || curr == null || !prev.finite() || !curr.finite() || !Double.isFinite(aglMeters)
				|| !Double.isFinite(pitchDeg) || !Double.isFinite(rollDeg) || !(dtSeconds > 0 && dtSeconds <= 0.1)) {
			reset();
			return AircraftImpact.NONE;
		}
		// A rebound is evidence of contact. Only an unexplained airborne discontinuity resets the history.
		if (!weightOnWheels && !hullContact && above(curr.sub(prev).length(), limits.spike())) {
			disarm();
			immunity = Math.max(immunity, SPIKE_IMMUNITY);
			return AircraftImpact.NONE;
		}
		if (immunity > 0) {
			immunity--;
			return AircraftImpact.NONE;
		}
		if (!hasActivePilotOrAi || !eligibleAirframe || !(massKg > 0 && massKg <= limits.maxMass())) {
			disarm();
			return AircraftImpact.NONE;
		}
		if (!weightOnWheels && !hullContact) {
			history[next] = curr;
			next = (next + 1) % history.length;
			count = Math.min(count + 1, history.length);
			high |= aglMeters > 3;
			airborne = Math.min(AIR_TICKS, airborne + 1);
			armed = high && airborne >= AIR_TICKS;
			return AircraftImpact.NONE;
		}
		boolean evaluate = armed && count == history.length;
		disarm(); // Consume every contact edge, including a rejected or unloaded one.
		if (!evaluate || groundNormal == null || !groundNormal.finite() || groundNormal.length() < 1e-6
				|| groundVelocity == null || !groundVelocity.finite()) return AircraftImpact.NONE;
		WheelVec n = groundNormal.normalize(WheelVec.UP);
		for (int i = 0; i < history.length; i++) {
			WheelVec relative = history[i].sub(groundVelocity);
			normal[i] = -relative.dot(n);
			speed[i] = relative.length();
		}
		Arrays.sort(normal);
		Arrays.sort(speed);
		sink = Math.max(0, (normal[2] + normal[3]) / 2);
		double total = (speed[2] + speed[3]) / 2;
		double pitch = Math.abs(pitchDeg), roll = Math.abs(rollDeg);
		boolean upset = above(pitch, limits.upsetPitch()) || above(roll, limits.upsetRoll());
		if (above(sink, gearDeployed ? limits.crash() : limits.bellyCrash()) || (upset && above(total, limits.upsetSpeed()))) {
			immunity = COOLDOWN;
			return AircraftImpact.CRASH;
		}
		if (!gearDeployed) {
			immunity = COOLDOWN;
			severeSlide = above(sink, limits.normal()) || above(pitch, limits.bellyPitch()) || above(roll, limits.bellyRoll());
			// Even an awkward belly arrival below the crash gates must not produce a fireball.
			return AircraftImpact.BELLY_SLIDE;
		}
		boolean banked = above(roll, limits.roll()) && !above(roll, limits.upsetRoll());
		if (above(sink, limits.normal()) || (above(sink, limits.bankSink()) && banked)) {
			immunity = COOLDOWN;
			return AircraftImpact.HARD_LANDING_DAMAGE;
		}
		// Outside the normal attitude envelope, never infer damage from attitude alone at low speed.
		return above(pitch, limits.pitch()) || above(roll, limits.roll()) ? AircraftImpact.NONE : AircraftImpact.NORMAL_LANDING;
	}
}
