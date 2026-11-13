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

	/** GV-21: the solution lies past the gun's elevation / depression limit from where the hull stands (it should move). */
	/** GV-21: where the round leaves the barrel (world), null when unknown (the planner then estimates it from the ground). */
	/** GV-21: one coaxial MG round at the aim point now (the game: a hitscan from beside the muzzle); true when it went. */
	default boolean coax(double[] worldPos, double[] velMps, double radius, double sigmaDeg, float damage, double range) {
		return false;
	}

	/** GV-21: the next round loaded is HE (true) or AP (false). */
	default void loadHe(boolean he) {
	}

	default double[] muzzleWorld() {
		return null;
	}

	default boolean limited() {
		return false;
	}

	/** GV-14: where the barrel points now (nav heading, 0 = +Z, π/2 = +X); NaN = unknown (the gunner's sight looks along it). */
	default double heading() {
		return Double.NaN;
	}

	// ---- GV-15 missiles (the IFV's heavy RCWS; a gun without them keeps the defaults) ----

	/** Missiles aboard (0 = none / no launcher). */
	default int missiles() {
		return 0;
	}

	/** A missile can be started now: aboard, the launcher idle and not cooling down after a failed lock. */
	default boolean missileReady() {
		return false;
	}

	/** A missile job owns the barrel: aiming, locking or guiding one in flight. */
	default boolean missileBusy() {
		return false;
	}

	/**
	 * Called every tick instead of {@link #aimAt} while a missile is wanted or busy: aims straight at the target, locks it (the port's own
	 * rules: e.g. a ship lock along the barrel must be {@code targetId}), launches, then keeps guiding. True on the tick a missile left.
	 */
	default boolean missile(double[] worldPos, double radius, long targetId) {
		return false;
	}
}
