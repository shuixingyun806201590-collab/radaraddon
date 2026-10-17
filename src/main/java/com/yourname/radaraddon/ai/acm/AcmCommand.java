package com.yourname.radaraddon.ai.acm;

/**
 * ACM shared contract: what the brain wants this tick. FighterAirPilot applies the direction/speed through
 * TaovAirFlightBridge.tickTakeover (speed converted with {@link AcmUnits#toTaovSpeed}, the actuator boundary),
 * the fire request through the real rack path and the decoy request through the real rack dispensers only.
 * {@link #speed} is blocks/TICK everywhere, including commands returned by an {@link AcmManeuverHook}
 * (AcmManeuverBrain converts from its internal blocks/second at its own entry/exit). Immutable top-level class.
 */
public final class AcmCommand {
	public static final int DECOY_NONE = 0;
	public static final int DECOY_CHAFF = 1;
	public static final int DECOY_FLARE = 2;
	public static final int DECOY_BOTH = 3;

	/** Unit desired world direction. */
	public final double dx;
	public final double dy;
	public final double dz;
	/** Blocks/TICK (AcmUnits contract). TAOV wants blocks/second: AcmUnits.toTaovSpeed. */
	public final double speed;
	public final boolean fire;
	public final long fireTarget;
	/** 0 none, 1 chaff, 2 flare, 3 both. */
	public final int decoy;
	/** Short label for logging. */
	public final String mode;

	public AcmCommand(double dx, double dy, double dz, double speed, boolean fire, long fireTarget, int decoy,
			String mode) {
		this.dx = dx;
		this.dy = dy;
		this.dz = dz;
		this.speed = speed;
		this.fire = fire;
		this.fireTarget = fireTarget;
		this.decoy = decoy;
		this.mode = mode == null ? "" : mode;
	}

	/** Same command with a new direction/speed (normalised); fire/decoy/mode kept. */
	public AcmCommand steer(double ndx, double ndy, double ndz, double nspeed) {
		double l = Math.sqrt(ndx * ndx + ndy * ndy + ndz * ndz);
		if (!(l > 1.0e-9) || !Double.isFinite(l)) return this;
		return new AcmCommand(ndx / l, ndy / l, ndz / l, nspeed, fire, fireTarget, decoy, mode);
	}

	public boolean finite() {
		return Double.isFinite(dx) && Double.isFinite(dy) && Double.isFinite(dz) && Double.isFinite(speed)
				&& (dx * dx + dy * dy + dz * dz) > 1.0e-9;
	}
}
