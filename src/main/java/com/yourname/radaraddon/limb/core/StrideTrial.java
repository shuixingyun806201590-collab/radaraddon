package com.yourname.radaraddon.limb.core;

/** Local bounds for one of the nine stance offsets. Not retained between planner calls. */
final class StrideTrial {
	final double out;
	final double[] neutral;
	double a, b, aHi = 4.0, bHi = 4.0;

	StrideTrial(double out, double[] neutral) {
		this.out = out;
		this.neutral = neutral;
	}

	double lower() { return Math.min(a, b) + 0.02 * out; }
	double upper() { return Math.min(aHi, bHi) + 0.02 * out; }
}
