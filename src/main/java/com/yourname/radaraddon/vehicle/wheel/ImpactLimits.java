package com.yourname.radaraddon.vehicle.wheel;

/** kg, m/s, degrees. Shared by the offline evaluator and the server config. */
public record ImpactLimits(double maxMass, double spike, double normal, double crash, double bellyCrash,
		double bankSink, double upsetSpeed, double pitch, double roll, double bellyPitch, double bellyRoll,
		double upsetPitch, double upsetRoll) {
	static double sweepLength(double speed) {
		return Math.max(.45, speed * .05 * 1.35);
	}

	WheelVec incoming(WheelVec prev, WheelVec curr) {
		return curr.sub(prev).length() > spike ? prev : curr;
	}

	public static final ImpactLimits DEFAULT = new ImpactLimits(500_000, 25, 6, 12, 10, 4, 15, 20, 25, 15, 20, 45, 60);
}
