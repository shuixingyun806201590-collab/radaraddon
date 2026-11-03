package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-4 → GV-3: the gunnery as the tactical layer uses it ({@code GroundGunnery.aimAt / hold / ready / fire / ammo / aimError / blockReason};
 * the game adapter {@code GroundTacUnit} wraps the real one after {@code GroundGunRegistry.external(ship, true)}). Top-level interface so the
 * pure tactics compile without the fire-control solver's Vec3.
 */
public interface GroundGunPort {
	void aimAt(double[] worldPos, double[] velMps, double radius);

	void hold();

	boolean ready();

	boolean fire();

	int ammo();

	double aimError();

	String blockReason();

	/** GV-14: where the barrel points now (nav heading, 0 = +Z, π/2 = +X); NaN = unknown (the gunner's sight looks along it). */
	default double heading() {
		return Double.NaN;
	}
}
